"""Summarize Anxi Perfetto slices and counters within a fixture phase."""

import argparse
import json
from collections import defaultdict
from pathlib import Path

from p3_benchmark import distribution, read_csv


def summarize(trace, ground_truth, phase):
    from perfetto.trace_processor import TraceProcessor

    times = [int(row["truth_ns"]) for row in read_csv(ground_truth)
             if row["phase"] == phase and row["id"] == "title"]
    if not times:
        raise ValueError(f"No fixture timestamps for phase {phase}")
    start, end = min(times), max(times)
    values = defaultdict(list)
    with TraceProcessor(trace=str(trace)) as processor:
        for row in processor.query(f"""
                SELECT name, dur FROM slice
                WHERE name GLOB 'Anxi *' AND ts BETWEEN {start} AND {end} AND dur >= 0
                """):
            values[row.name + " ms"].append(row.dur / 1e6)
        for row in processor.query(f"""
                SELECT track.name, counter.value FROM counter JOIN counter_track track
                ON track.id = counter.track_id
                WHERE track.name GLOB 'Anxi *' AND counter.ts BETWEEN {start} AND {end}
                """):
            values[row.name].append(row.value)
    if not values:
        raise ValueError("No Anxi spans or counters found for this phase")
    return {name: distribution(samples) for name, samples in sorted(values.items())}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("trace", type=Path)
    parser.add_argument("ground_truth", type=Path)
    parser.add_argument("--phase", default="moderate")
    args = parser.parse_args()
    print(json.dumps(summarize(args.trace, args.ground_truth, args.phase), indent=2))
