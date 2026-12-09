"""Compare recorded Canvas draws or replay alternatives on captured P3 tracking results."""
import argparse
from bisect import bisect_right
from collections import defaultdict
import json
import math
from pathlib import Path
from statistics import median

from p3_benchmark import FixtureTruth, distance, distribution, read_csv


NANO = 1_000_000_000
MAX_HOLD_NS = 350_000_000
MODES = ("HOLD", "PREDICT", "VSYNC", "DUAL", "DUAL_2D")


def frames_from(rows):
    frames = {}
    for row in rows:
        frames.setdefault((row["session"], row["frame"]), {})[row["id"]] = row
    return frames


def replay(frames, truth_times, mode, refresh_hz):
    """Replay the native estimator using raw tracker output. VSYNC times are simulated."""
    state = {}
    events = []
    refresh = int(NANO / refresh_hz)
    for key, blocks in frames.items():
        sample = next(iter(blocks.values()))
        image, acquire = int(sample["image_ns"]), int(sample["acquire_ns"])
        sane_clock = image > 0 and -2_000_000 <= acquire - image <= 150_000_000
        at = min(image, acquire) if sane_clock else acquire
        positions = {
            name: float(row["top"])
            for name, row in blocks.items()
            if name != "title" and row["state"] == "TRACKING" and row["top"]
            and float(row["confidence"]) >= .80
        }
        state_key = sample["session"], sample["generation"], sample["revision"]
        previous, before, clock, rate = state.get(state_key, ({}, 0, False, 0.0))
        dt = at - before
        shifts = {
            name: y - previous[name] for name, y in positions.items() if name in previous
        } if sane_clock == clock and before and 25_000_000 <= dt <= 135_000_000 else {}
        pivot = median(shifts.values()) if shifts else 0.0
        inliers = {name: dy for name, dy in shifts.items() if abs(dy - pivot) <= 4}
        raw = (sum(inliers.values()) / len(inliers) * NANO / dt
               if len(inliers) >= 2 and len(inliers) * 2 > len(shifts) and abs(pivot) > 2
               else 0.0)
        rate = 0.0 if abs(raw) > 800 or rate * raw < 0 else raw
        state[state_key] = positions, at, sane_clock, rate
        draw = int(sample["draw_ns"])
        if draw:
            events.append((draw, key, at, sane_clock, rate, set(inliers)))
    events.sort()

    draws = []
    for index, (draw, key, at, clock, rate, inliers) in enumerate(events):
        blocks = frames[key]
        shown = {name for name, row in blocks.items() if row["shown"] == "true"}
        times = [draw]
        if mode == "VSYNC" and rate:
            next_draw = events[index + 1][0] if index + 1 < len(events) else draw + MAX_HOLD_NS
            start = bisect_right(truth_times, draw)
            end = bisect_right(truth_times, min(next_draw - 1, at + 105_000_000))
            times.extend(truth_times[start:end])
        for now in times:
            duration = min(105_000_000, max(0, now - at + (2 * refresh if clock else 0)))
            shift = max(-36.0, min(36.0, rate * duration / NANO)) if mode != "HOLD" else 0.0
            draws.append((now, key, shown, inliers & shown if shift else set(), (0.0, shift)))
    return sorted(draws)


def read_draws(path, mode, frames):
    draws = []
    dropped = 0
    for row in read_csv(path):
        if row["mode"] != mode:
            continue
        dropped = max(dropped, int(row["trace_dropped"]))
        key = row["session"], row["frame"]
        if key not in frames:
            continue
        shown = set(filter(None, row["shown_ids"].split("|")))
        shifted = set(filter(None, row["shifted_ids"].split("|")))
        shift = (float(row.get("shift_x") or 0), float(row["shift_y"]))
        if mode in ("DUAL", "DUAL_2D"):
            for axis, component in zip(("x", "y"), shift):
                observed = float(row.get("observed_" + axis) or 0)
                extrapolated = float(row.get("extrapolated_" + axis) or 0)
                if not math.isclose(component, observed + extrapolated, abs_tol=1e-6):
                    raise ValueError("Recorded Canvas offset differs from motion components on " + axis)
        draws.append((int(row["draw_ns"]), key, shown, shifted, shift))
    return sorted(draws), dropped


def per_phase(truth, draws, frames, transition_ms=None, planar=False):
    draw_times = [row[0] for row in draws]
    totals = defaultdict(lambda: defaultdict(list))
    phase_start = {}
    recovery_samples = defaultdict(list)
    first_moderate_draw = next((draw[0] for draw in draws
        if (actual := truth.at("title", draw[0])) and actual["phase"] == "moderate"), None)
    planar = planar or "scroll_x_px" in truth.rows["title"][0]
    measured_updates = set()
    for row in truth.rows["title"]:
        phase_start.setdefault(row["phase"], int(row["truth_ns"]))

    def observe(now, event, category):
        phase_row = truth.at("title", now)
        if not phase_row:
            return
        phase = phase_row["phase"]
        stats = totals[phase]
        if event:
            draw, key, shown, moved, shift = event
            blocks = frames[key]
        else:
            shown, moved, blocks, shift = set(), set(), {}, (0.0, 0.0)
        eligible = 0
        within_gate = 0
        for block in truth.rows:
            actual = truth.at(block, now)
            if actual is None or actual["visible_fraction"] < .4:
                if block in shown and actual and actual["visible_fraction"] == 0:
                    stats[category + "_shown_offscreen"].append(1)
                continue
            if block != "title":
                stats[category + "_eligible"].append(1)
                eligible += 1
            if block not in shown:
                state = blocks[block]["state"] if block in blocks else "NO_RESULT"
                if block != "title":
                    stats[category + "_missing_" + state.lower()].append(1)
                continue
            row = dict(blocks[block])
            dx, dy = shift if block in moved else (0.0, 0.0)
            for edge, offset in (("left", dx), ("right", dx), ("top", dy), ("bottom", dy)):
                row[edge] = float(row[edge]) + offset
            error = distance(row, actual)
            if block == "title":
                stats[category + "_fixed_title_px"].append(error)
                continue
            stats[category + "_paragraph_px"].append(error)
            x_error = (row["left"] + row["right"] - actual["left"] - actual["right"]) / 2
            y_error = (row["top"] + row["bottom"] - actual["top"] - actual["bottom"]) / 2
            if planar:
                stats[category + "_absolute_x_px"].append(abs(x_error))
                stats[category + "_absolute_y_px"].append(abs(y_error))
                stats[category + "_bounds_px"].append(max(abs(row[edge] - actual[edge])
                    for edge in ("left", "top", "right", "bottom")))
            if transition_ms is not None and category == "canvas" and phase == "moderate":
                is_transition = now - first_moderate_draw < transition_ms * 1_000_000
                stats["canvas_transition_px" if is_transition else "canvas_after_transition_px"].append(error)
            within_gate += error <= 12
            if error > 60:
                stats[category + "_suspected_wrong_match"].append(1)
            if phase.endswith("stop") and now - phase_start[phase] <= 250_000_000:
                stats[category + "_first_250ms_stop_px"].append(error)
                previous = truth.at(block, phase_start[phase] - 120_000_000)
                if previous:
                    direction_x = actual["left"] - previous["left"]
                    direction_y = actual["top"] - previous["top"]
                    magnitude = math.hypot(direction_x, direction_y)
                    if magnitude:
                        ahead = (direction_x * x_error + direction_y * y_error) / magnitude
                        stats[category + "_first_250ms_overshoot_px"].append(max(0.0, ahead))
                        if planar:
                            stats[category + "_first_250ms_stop_x_px"].append(abs(x_error))
                            stats[category + "_first_250ms_stop_y_px"].append(abs(y_error))
        if phase == "reverse" or phase.startswith("reverse-") or phase.endswith("stop"):
            recovery_samples[(phase, category)].append((now, eligible > 0 and within_gate == eligible))

    for draw in draws:
        observe(draw[0], draw, "canvas")
        if actual := truth.at("title", draw[0]):
            stats = totals[actual["phase"]]
            stats["canvas_times"].append(draw[0])
            sample = frames[draw[1]].get("title")
            if sample is not None:
                image = int(sample["image_ns"])
                stats["image_to_canvas_ms"].append((draw[0] - image) / 1e6)
                if source := truth.source_frame(sample):
                    stats["paired_fixture_to_canvas_ms"].append((draw[0] - int(source["truth_ns"])) / 1e6)
                if planar and draw[1] not in measured_updates:
                    stats["capture_to_update_ms"].append((int(sample["update_ns"]) - image) / 1e6)
                    measured_updates.add(draw[1])

    for now in truth.times["title"]:
        index = bisect_right(draw_times, now) - 1
        event = draws[index] if index >= 0 and now - draw_times[index] <= MAX_HOLD_NS else None
        observe(now, event, "held")

    output = {}
    for phase, stats in totals.items():
        times = stats.pop("canvas_times", [])
        span = (times[-1] - times[0]) / NANO if len(times) > 1 else 0
        output[phase] = {"canvas_draws": len(times), "canvas_hz": round((len(times) - 1) / span, 2) if span else 0}
        for key, values in stats.items():
            output[phase][key] = distribution(values) if key.endswith(("_px", "_ms")) else len(values)
        for category in ("canvas", "held"):
            sequence = recovery_samples[(phase, category)]
            transition_limit = phase_start[phase] + 350_000_000
            last_bad = max((i for i, (now, ok) in enumerate(sequence)
                            if now <= transition_limit and not ok), default=-1)
            for index in range(last_bad + 1, len(sequence) - 2):
                if all(ok for _, ok in sequence[index:index + 3]):
                    output[phase][category + "_recovery_to_three_samples_at_12_px_ms"] = round(
                        (sequence[index][0] - phase_start[phase]) / 1e6, 3
                    )
                    break
    return output


def fast_summary(path, render, truth):
    rows = read_csv(path)
    by_key = {(r["session"], r["generation"], r["revision"], r["frame"]): r for r in rows}
    phases = defaultdict(list)
    for row in rows:
        if observed := truth.at("title", int(row["reference_ns"])):
            phases[observed["phase"]].append(row)
    coverage = defaultdict(int)
    reasons = defaultdict(int)
    for draw in read_csv(render):
        if draw["mode"] not in ("DUAL", "DUAL_2D") or not truth.at("title", int(draw["draw_ns"])):
            continue
        reasons[draw["fusion"]] += 1
        if draw["fast_frame"]:
            key = draw["session"], draw["generation"], draw["revision"], draw["fast_frame"]
            coverage["referenced"] += 1
            coverage["found"] += key in by_key
    output = {}
    for phase, values in phases.items():
        intervals = [(int(r["interval_ns"])) / 1e6 for r in values if int(r["interval_ns"]) > 0]
        elapsed = (int(values[-1]["reference_ns"]) - int(values[0]["reference_ns"])) / NANO
        output[phase] = {
            "count": len(values),
            "hz": round((len(values) - 1) / elapsed, 2) if elapsed > 0 else None,
            "cost_ms": distribution([int(r["cost_ns"]) / 1e6 for r in values]),
            "interval_ms": distribution(intervals),
            "profile_bytes": max(int(r["profile_bytes"]) for r in values),
            "skipped_acquired": sum(int(r["skipped_acquired"]) for r in values),
            "status": {status: sum(r["status"] == status for r in values)
                       for status in sorted({r["status"] for r in values})},
            "trace_dropped": max(int(r["trace_dropped"]) for r in values),
        }
    return {"phases": output, "references": dict(coverage), "fusion_reasons": dict(reasons)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("truth", type=Path)
    parser.add_argument("predictions", type=Path)
    parser.add_argument("--render", type=Path, help="Native render.csv. Omit to run offline replay.")
    parser.add_argument("--fast", type=Path, help="Native fast-motion.csv for Mode D or E.")
    parser.add_argument("--mode", choices=MODES)
    parser.add_argument("--hz", type=float, default=60, help="Refresh rate used only by replay.")
    parser.add_argument("--transition-ms", type=int, help="Split first Canvas samples for diagnosis only.")
    args = parser.parse_args()
    if not math.isfinite(args.hz) or not 24 <= args.hz <= 240:
        parser.error("--hz must be between 24 and 240")
    if not args.render and (args.mode in ("DUAL", "DUAL_2D") or args.fast):
        parser.error("Modes D and E require native Canvas telemetry")
    frames = frames_from(read_csv(args.predictions))
    truth = FixtureTruth(read_csv(args.truth))
    data = {}
    modes = (args.mode,) if args.mode else (MODES if args.render else MODES[:3])
    for mode in modes:
        draws, dropped = (read_draws(args.render, mode, frames) if args.render else
                          (replay(frames, truth.times["title"], mode, args.hz), 0))
        if draws:
            data[mode] = {"trace_dropped": dropped,
                          "phases": per_phase(truth, draws, frames, args.transition_ms, mode == "DUAL_2D")}
    report = {"measurement": "android_canvas" if args.render else "offline_replay", "modes": data}
    if args.fast:
        report["fast_motion"] = fast_summary(args.fast, args.render, truth)
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
