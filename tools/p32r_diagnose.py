"""Break down recorded Mode F error by fusion path and check jumps."""

import argparse
from collections import defaultdict
import json
from pathlib import Path

from p3_benchmark import FixtureTruth, distance, distribution, read_csv
from p3_latency import frames_from, read_draws


def diagnose(run):
    truth = FixtureTruth(read_csv(run / "ground-truth.csv"))
    frames = frames_from(read_csv(run / "predictions.csv"))
    render = run / "render.csv"
    draws, _ = read_draws(render, "DUAL_2D_RECOVERY", frames)
    reasons = {int(row["draw_ns"]): row["fusion"] for row in read_csv(render)}
    phase_start = {}
    for row in truth.rows["title"]:
        phase_start.setdefault(row["phase"], int(row["truth_ns"]))
    by_reason = defaultdict(list)
    stale = defaultdict(list)
    recovered = defaultdict(list)
    possible_swaps = 0
    for now, key, shown, moved, shift in draws:
        for name in shown - {"title"}:
            actual = truth.at(name, now)
            if not actual or actual["visible_fraction"] < .4:
                continue
            row = frames[key][name]
            dx, dy = shift if name in moved else (0.0, 0.0)
            bounds = {edge: float(row[edge]) + offset for edge, offset in
                      (("left", dx), ("top", dy), ("right", dx), ("bottom", dy))}
            error = distance(bounds, actual)
            phase = actual["phase"]
            if phase == "moderate":
                by_reason[reasons[now]].append(error)
            if error > 12:
                possible_swaps += any(
                    (other := truth.at(other_id, now)) and other["visible_fraction"] >= .4 and
                    distance(bounds, other) <= 12
                    for other_id in truth.rows if other_id not in (name, "title")
                )
            if phase.startswith("jump-"):
                elapsed = (now - phase_start[phase]) / 1e6
                (stale if error > 12 else recovered)[phase].append(elapsed)
    return {
        "possible_other_block": possible_swaps,
        "moderate_fusion": {reason: distribution(errors) for reason, errors in sorted(by_reason.items())},
        "jumps": {phase: {
            "stale_samples": len(stale[phase]),
            "last_stale_ms": round(max(stale[phase]), 3) if stale[phase] else None,
            "first_correct_ms": round(min(recovered[phase]), 3) if recovered[phase] else None,
        } for phase in phase_start if phase.startswith("jump-")},
    }


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("runs", type=Path, nargs="+")
    args = parser.parse_args()
    print(json.dumps({run.name: diagnose(run) for run in args.runs}, indent=2))
