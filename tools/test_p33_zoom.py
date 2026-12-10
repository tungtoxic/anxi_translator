import unittest

from p33_zoom import summarize


class ZoomReportTest(unittest.TestCase):
    def test_enlarged_bounds_and_missing_block_remain_in_coverage(self):
        truth = []
        for stamp in (100_000_000, 116_000_000, 132_000_000):
            for name in ("title", "first", "second"):
                truth.append(dict(id=name, truth_ns=str(stamp), fixture_draw_index=str(stamp), phase="pan-zoom",
                                  left="10", top="40", right="70", bottom="80",
                                  visible_fraction="1", scale="1" if name == "title" else "1.5"))
        predictions = [dict(id=name, session="s", frame="1", fixture_draw_index="100000000",
                            scale="1.5" if name == "first" else "1", image_ns="105000000",
                            update_ns="111000000", processing_ns="2000000", left="10", top="40",
                            right="70", bottom="80") for name in ("title", "first")]
        render = [dict(session="s", frame="1", mode="GEOMETRIC_ZOOM", draw_ns="116000000",
                       shown_ids="title|first")]
        report = summarize(truth, predictions, render)["pan-zoom"]
        self.assertEqual(2, report["canvas_eligible"])
        self.assertEqual(1, report["canvas_missing"])
        self.assertEqual(0, report["canvas_center_px"]["p95"])
        self.assertEqual(0, report["exact_scale_error"]["p95"])
        self.assertEqual(6, report["capture_to_update_ms"]["p95"])


if __name__ == "__main__":
    unittest.main()
