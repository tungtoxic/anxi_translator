import csv
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from p3_benchmark import FixtureTruth
from p3_latency import per_phase, read_draws


class LatencyTest(unittest.TestCase):
    def test_canvas_reconstruction_applies_both_axes_only_to_shifted_blocks(self):
        title = dict(left=0, top=0, right=10, bottom=10)
        body = dict(left=13, top=24, right=23, bottom=34)
        truth = FixtureTruth([
            dict(bounds, id=block, phase="moderate", truth_ns=time, visible_fraction=1)
            for time in (1_000_000_000, 1_020_000_000)
            for block, bounds in (("title", title), ("body", body))
        ])
        key = ("session", "1")
        frames = {key: {"body": dict(left=10, top=20, right=20, bottom=30)}}
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "render.csv"
            row = dict(mode="DUAL_2D", session=key[0], frame=key[1], draw_ns=1_010_000_000,
                       trace_dropped=0, shown_ids="body", shifted_ids="body", shift_x=3, shift_y=4,
                       observed_x=1, observed_y=3, extrapolated_x=2, extrapolated_y=1)
            with path.open("w", newline="", encoding="utf-8") as file:
                writer = csv.DictWriter(file, fieldnames=row)
                writer.writeheader()
                writer.writerow(row)
            draws, dropped = read_draws(path, "DUAL_2D", frames)
        summary = per_phase(truth, draws, frames, planar=True)["moderate"]
        self.assertEqual(0, dropped)
        self.assertEqual(0.0, summary["canvas_paragraph_px"]["p95"])
        self.assertEqual(1, summary["canvas_eligible"])

    def test_historical_dual_summary_is_unchanged(self):
        tools = Path(__file__).resolve().parent
        run = tools.parent / "docs/evidence/p3-1r2/d-standard-1"
        output = subprocess.check_output([
            sys.executable, str(tools / "p3_latency.py"), str(run / "ground-truth.csv"),
            str(run / "predictions.csv"), "--render", str(run / "render.csv"),
            "--fast", str(run / "fast-motion.csv"), "--mode", "DUAL", "--transition-ms", "200",
        ])
        self.assertEqual(json.loads((run / "latency-summary.json").read_bytes()), json.loads(output))


if __name__ == "__main__":
    unittest.main()
