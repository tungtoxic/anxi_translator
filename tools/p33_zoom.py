"""Analyze zoom fixture truth against exact capture and visible Canvas bounds."""

import argparse
from bisect import bisect_right
from collections import defaultdict
import json
from pathlib import Path

from p3_benchmark import FixtureTruth, distance, distribution, read_csv


EDGES = ("left", "top", "right", "bottom")


def summarize(truth_rows, predictions, render):
    truth = FixtureTruth(truth_rows)
    frames = defaultdict(dict)
    draws = []
    samples = defaultdict(lambda: defaultdict(list))
    for row in predictions:
        frame = row["session"], row["frame"]
        frames[frame][row["id"]] = row
        actual = truth.source_frame(row)
        if actual is None or row["id"] == "title" or float(actual["visible_fraction"]) < .4:
            continue
        if row["left"] and row["scale"]:
            add_error(samples[actual["phase"]], "exact", row, actual, float(actual["scale"]))
    for row in render:
        key = row["session"], row["frame"]
        if row["mode"] == "GEOMETRIC_ZOOM" and key in frames:
            draws.append((int(row["draw_ns"]), key, set(filter(None, row["shown_ids"].split("|")))))
    draws.sort()

    def observe(time, event, prefix):
        title = truth.at("title", time)
        if title is None:
            return
        stats = samples[title["phase"]]
        if event is None:
            blocks, shown = {}, set()
        else:
            _, key, shown = event
            blocks = frames[key]
            if prefix == "canvas" and "title" in blocks:
                row = blocks["title"]
                if (row["id"] == "title" and key not in measured):
                    measured.add(key)
                    stats["capture_to_update_ms"].append((int(row["update_ns"]) - int(row["image_ns"])) / 1e6)
                    stats["processing_ms"].append(int(row["processing_ns"]) / 1e6)
        for name in truth.rows:
            actual = truth.at(name, time)
            if actual is None:
                continue
            if name == "title":
                if name in shown:
                    stats[prefix + "_fixed_title_px"].append(distance(blocks[name], actual))
                continue
            if actual["visible_fraction"] <= 0 and name in shown:
                stats[prefix + "_offscreen"].append(1)
            if actual["visible_fraction"] < .4:
                continue
            stats[prefix + "_eligible"].append(1)
            if name in shown:
                seed = truth.rows[name][0]
                base_height = (float(seed["bottom"]) - float(seed["top"])) / float(seed["scale"])
                scale = (actual["bottom"] - actual["top"]) / base_height
                add_error(stats, prefix, blocks[name], actual, scale)
            else:
                stats[prefix + "_missing"].append(1)

    measured = set()
    for draw in draws:
        observe(draw[0], draw, "canvas")
    times = [draw[0] for draw in draws]
    for time in truth.times["title"]:
        index = bisect_right(times, time) - 1
        event = draws[index] if index >= 0 and time - times[index] <= 350_000_000 else None
        observe(time, event, "held")

    return {phase: {key: len(values) if key.endswith(("_eligible", "_offscreen", "_missing"))
                    else distribution(values) for key, values in stats.items()} for phase, stats in samples.items()}


def add_error(stats, prefix, predicted, actual, scale):
    actual = {edge: float(actual[edge]) for edge in EDGES}
    stats[prefix + "_center_px"].append(distance(predicted, actual))
    stats[prefix + "_bounds_px"].append(max(abs(float(predicted[edge]) - actual[edge]) for edge in EDGES))
    stats[prefix + "_scale_error"].append(abs(float(predicted["scale"]) - scale))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("truth", type=Path)
    parser.add_argument("predictions", type=Path)
    parser.add_argument("render", type=Path)
    args = parser.parse_args()
    print(json.dumps(summarize(read_csv(args.truth), read_csv(args.predictions), read_csv(args.render)), indent=2))
