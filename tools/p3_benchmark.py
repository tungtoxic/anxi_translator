"""Report fixture truth, capture alignment and renderer update quality from a P3 run."""
import argparse
from bisect import bisect_right
from collections import defaultdict
import csv
import json
import math
from pathlib import Path


def read_csv(path):
    with path.open(newline="", encoding="utf-8") as source:
        return list(csv.DictReader(source))


def distribution(values):
    if not values:
        return {}
    ordered = sorted(values)

    def percentile(fraction):
        return round(ordered[max(0, math.ceil(len(ordered) * fraction) - 1)], 3)

    return {
        "samples": len(values),
        "p50": percentile(0.50),
        "p95": percentile(0.95),
        "max": percentile(1.0),
    }


class FixtureTruth:
    def __init__(self, rows):
        self.rows = defaultdict(list)
        self.indices = {}
        for row in rows:
            self.rows[row["id"]].append(row)
            if "fixture_draw_index" in row:
                self.indices[(row["id"], row["fixture_draw_index"])] = row
        self.times = {
            block: [int(row["truth_ns"]) for row in records]
            for block, records in self.rows.items()
        }

    def source_frame(self, row):
        source = self.indices.get((row["id"], row.get("fixture_draw_index")))
        if source is None:
            return None
        # Ignore a possible modular collision or a row from a different benchmark.
        delay = int(row["image_ns"]) - int(source["truth_ns"])
        if not -20_000_000 <= delay <= 500_000_000:
            return None
        return source

    def at(self, block, timestamp):
        times = self.times[block]
        index = bisect_right(times, timestamp) - 1
        if index < 0 or index + 1 >= len(times):
            return None
        before = self.rows[block][index]
        after = self.rows[block][index + 1]
        fraction = (timestamp - times[index]) / (times[index + 1] - times[index])
        return {
            "phase": before["phase"],
            **{
                key: float(before[key]) + fraction * (float(after[key]) - float(before[key]))
                for key in ("left", "top", "right", "bottom", "visible_fraction")
            },
        }


def distance(row, truth):
    dx = (float(row["left"]) + float(row["right"]) - truth["left"] - truth["right"]) / 2
    dy = (float(row["top"]) + float(row["bottom"]) - truth["top"] - truth["bottom"]) / 2
    return math.hypot(dx, dy)


def calculate(predictions, truth):
    frames = defaultdict(dict)
    blocks = defaultdict(list)
    for row in predictions:
        image = int(row["image_ns"])
        actual = truth.at(row["id"], image)
        if actual is None:
            continue
        phase = actual["phase"]
        blocks[phase].append((row, actual))
        frames[phase][(row["session"], row["frame"])] = row

    output = {phase: {"frames": 0} for phase in dict.fromkeys(
        row["phase"] for row in truth.rows["title"]
    )}
    for phase, entries in blocks.items():
        frame_rows = list(frames[phase].values())
        moving = [(row, actual) for row, actual in entries if row["id"] != "title"]
        expected = [
            (row, actual) for row, actual in moving if actual["visible_fraction"] >= 0.4
        ]
        shown = [(row, actual) for row, actual in expected if row["shown"] == "true"]
        any_visible = [(row, actual) for row, actual in moving if actual["visible_fraction"] > 0]
        title = [(row, actual) for row, actual in entries if row["id"] == "title"]
        draw_errors = []
        with_prediction = [(row, actual) for row, actual in expected if row["state"] == "TRACKING" and row["left"]]
        exact_source = [(row, truth.source_frame(row)) for row, _ in with_prediction]
        exact_source = [(row, source) for row, source in exact_source if source is not None]
        for row, _ in shown:
            canvas_truth = truth.at(row["id"], int(row["draw_ns"]))
            if canvas_truth and canvas_truth["phase"] == phase:
                draw_errors.append(distance(row, canvas_truth))

        first, last = frame_rows[0], frame_rows[-1]
        seconds = (int(last["image_ns"]) - int(first["image_ns"])) / 1e9
        position_errors = [distance(row, actual) for row, actual in shown]
        known_reacquisition_ms = []
        reentry = {}
        exited = set()
        for row, actual in moving:
            block = row["id"]
            timestamp = int(row["image_ns"])
            if actual["visible_fraction"] < 0.4:
                exited.add(block)
                reentry.pop(block, None)
            elif block in exited:
                reentry.setdefault(block, timestamp)
                if row["shown"] == "true" and distance(row, actual) <= 60:
                    known_reacquisition_ms.append((timestamp - reentry.pop(block)) / 1e6)
                    exited.discard(block)
        offscreen = sum(
            row["shown"] == "true" for row, actual in moving if actual["visible_fraction"] == 0
        )
        output[phase] = {
            "seconds_between_first_and_last_sample": round(seconds, 3),
            "capture_acquired_hz": round((int(last["acquired"]) - int(first["acquired"])) / seconds, 2) if seconds else None,
            "tracking_offered_hz": round((int(last["offered"]) - int(first["offered"])) / seconds, 2) if seconds else None,
            "tracking_reported_hz": round((len(frame_rows) - 1) / seconds, 2) if seconds else None,
            "mailbox_replaced": int(last["replaced"]) - int(first["replaced"]),
            "acquired_skipped_before_offer": (int(last["acquired"]) - int(first["acquired"])) -
                (int(last["offered"]) - int(first["offered"])),
            "frames": len(frame_rows),
            "visible_paragraph_samples": len(any_visible),
            "shown_visible_paragraph_samples": sum(row["shown"] == "true" for row, _ in any_visible),
            "expected_paragraph_samples_at_least_40_pct_visible": len(expected),
            "shown_expected_paragraph_samples": len(shown),
            "tracked_expected_paragraph_samples": len(with_prediction),
            "title_shown": sum(row["shown"] == "true" for row, _ in title),
            "offscreen_shown": offscreen,
            "expected_paragraph_samples_reacquiring": sum(row["state"] == "REACQUIRING" for row, _ in expected),
            "expected_paragraph_samples_lost": sum(row["state"] == "LOST" for row, _ in expected),
            "expected_paragraph_samples_uninitialized": sum(row["state"] == "UNINITIALIZED" for row, _ in expected),
            "expected_paragraph_errors_over_12_px": sum(error > 12 for error in position_errors),
            "suspected_wrong_paragraph_match_over_60_px": sum(error > 60 for error in position_errors),
            "paragraph_position_at_capture_px": distribution(position_errors),
            "paragraph_position_at_exact_fixture_frame_px": distribution([
                distance(row, {key: float(source[key]) for key in ("left", "top", "right", "bottom")})
                for row, source in exact_source
            ]),
            "fixture_draw_to_capture_timestamp_ms": distribution([
                (int(row["image_ns"]) - int(source["truth_ns"])) / 1e6 for row, source in exact_source
            ]),
            "observed_reentry_to_known_render_update_ms": distribution(known_reacquisition_ms),
            "paragraph_position_at_canvas_draw_px": distribution(draw_errors),
            "fixed_title_position_at_capture_px": distribution(
                [distance(row, actual) for row, actual in title if row["shown"] == "true"]
            ),
            "luma_prepare_ms": distribution(
                [int(row["prepare_ns"]) / 1e6 for row in frame_rows if "prepare_ns" in row]
            ),
            "tracking_mailbox_ms": distribution(
                [int(row["mailbox_ns"]) / 1e6 for row in frame_rows if "mailbox_ns" in row]
            ),
            "tracker_processing_ms": distribution([int(row["processing_ns"]) / 1e6 for row in frame_rows]),
            "capture_to_update_ms": distribution(
                [(int(row["update_ns"]) - int(row["image_ns"])) / 1e6 for row in frame_rows]
            ),
            "capture_to_canvas_draw_ms": distribution(
                [(int(row["draw_ns"]) - int(row["image_ns"])) / 1e6 for row in frame_rows if int(row["draw_ns"]) > 0]
            ),
            "capture_to_acquire_ms": distribution(
                [(int(row["acquire_ns"]) - int(row["image_ns"])) / 1e6 for row in frame_rows]
            ),
        }
    return output


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("truth", type=Path)
    parser.add_argument("predictions", type=Path)
    args = parser.parse_args()
    predictions = read_csv(args.predictions)
    truth = FixtureTruth(read_csv(args.truth))
    print(json.dumps(calculate(predictions, truth), indent=2))


if __name__ == "__main__":
    main()
