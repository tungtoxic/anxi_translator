"""Desktop screening for Candidate O on translated clean fixture pixels."""

import argparse
import json
import math
from pathlib import Path
from time import perf_counter_ns

import cv2
import numpy as np

from p3_benchmark import distribution


def source_image(path):
    image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
    if image is None or image.shape != (2400, 1080):
        raise ValueError("Expected a clean 1080x2400 Planar fixture frame")
    # Exclude the fixed title, timing strip, controls and most calibration markers.
    return cv2.resize(image[390:1450, 170:910], None, fx=.5, fy=.5, interpolation=cv2.INTER_AREA)


def offset(frame, velocity, reverse):
    ticks = frame
    if reverse and frame >= 16:
        ticks = 16 - max(0, frame - 28)
    return np.array(velocity, dtype=np.float32) * (ticks / 60)


def measure(source, velocity, reverse=False):
    previous = source
    previous_position = np.zeros(2, np.float32)
    error, duration = [], []
    invalid = 0
    for frame in range(1, 39):
        position = offset(frame, velocity, reverse)
        transform = np.float32([[1, 0, position[0]], [0, 1, position[1]]])
        current = cv2.warpAffine(source, transform, source.shape[::-1], borderValue=245)
        before = perf_counter_ns()
        points = cv2.goodFeaturesToTrack(previous, 42, .015, 13)
        if points is None:
            vectors = []
        else:
            settings = dict(winSize=(19, 19), maxLevel=2)
            new, valid, _ = cv2.calcOpticalFlowPyrLK(previous, current, points, None, **settings)
            back, reverse_valid, _ = cv2.calcOpticalFlowPyrLK(current, previous, new, None, **settings)
            cycle_error = np.linalg.norm((points - back).reshape(-1, 2), axis=1)
            flattened = new.reshape(-1, 2)
            within = ((flattened >= 4) & (flattened < np.array(source.shape[::-1]) - 4)).all(axis=1)
            good = valid.ravel().astype(bool) & reverse_valid.ravel().astype(bool) & (cycle_error < .75) & within
            vectors = (new - points).reshape(-1, 2)[good]
        if len(vectors) >= 5:
            center = np.median(vectors, axis=0)
            inliers = np.linalg.norm(vectors - center, axis=1) <= 1.5
            if np.count_nonzero(inliers) > len(vectors) / 2:
                measured = np.median(vectors[inliers], axis=0)
                error.append(float(np.linalg.norm(measured - (position - previous_position))) * 2)
            else:
                invalid += 1
        else:
            invalid += 1
        duration.append((perf_counter_ns() - before) / 1e6)
        previous, previous_position = current, position
    return {"screen_error_px": distribution(error), "estimate_ms": distribution(duration),
            "invalid": invalid, "pairs": len(duration)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("image", type=Path)
    args = parser.parse_args()
    source = source_image(args.image)
    cv2.setNumThreads(1)
    data = {"opencv": cv2.__version__, "cv_shape": list(source.shape), "threads": 1}
    for name, velocity, reversal in (
        ("stationary", (0, 0), False), ("horizontal", (-320, 0), False), ("vertical", (0, -320), False),
        ("diagonal", (-320 / math.sqrt(2), -320 / math.sqrt(2)), False), ("reversal", (-265, -115), True),
    ):
        data[name] = measure(source, velocity, reversal)
    data["low_texture"] = measure(np.full_like(source, 245), (-215, -115))
    print(json.dumps(data, indent=2))
