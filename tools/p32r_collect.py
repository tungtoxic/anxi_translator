"""Collect one completed Pixel 8 tracking run without recording video."""

import argparse
import csv
import io
import os
from pathlib import Path
import subprocess
import sys

from p3_benchmark import read_csv


APP = "com.anxitranslator.vn.anxi_translator"
FIXTURE = "com.anxitranslator.vn.overlayfixture"


def collect(args):
    def adb(*command):
        return subprocess.check_output((args.adb, "-s", args.serial, *command))

    def private_file(package, name):
        return adb("exec-out", "run-as", package, "cat", name)

    session = adb("shell", "run-as", APP, "ls", "-t", "files/p3-evidence").decode().splitlines()[0].strip()
    base = f"files/p3-evidence/{session}"
    truth = private_file(FIXTURE, "files/p3-2-ground-truth.csv" if args.planar else "files/p3-ground-truth.csv")
    rows = list(csv.DictReader(io.StringIO(truth.decode())))
    if not rows or rows[-1]["phase"] not in ("settled", "final-stop", "jump-xy") or any(
        None in row or None in row.values() for row in rows
    ) or [row["id"] for row in rows[-5:]] != [
        "title", "paragraph-1", "paragraph-2", "paragraph-3", "paragraph-4"
    ]:
        raise ValueError("The fixture did not finish the requested run")
    first = int(rows[0]["truth_ns"])
    last = int(rows[-1]["truth_ns"])
    phases = {row["phase"] for row in rows}
    minimum_seconds = 4.8 if "jump-xy" in phases else 8.8 if "acceleration" in phases else 9.7 if args.planar else 11.4
    if last - first < minimum_seconds * 1e9:
        raise ValueError("Ground truth is shorter than the fixture sequence")
    if any(other.read_bytes() == truth for other in args.output.parent.glob("*/ground-truth.csv")):
        raise ValueError("Ground truth already collected")
    files = {"ground-truth.csv": truth}
    for name, clock in (("predictions.csv", "image_ns"), ("render.csv", "draw_ns"), ("fast-motion.csv", "reference_ns")):
        records = list(csv.reader(io.StringIO(private_file(APP, f"{base}/{name}").decode())))
        header = records[0]
        index = header.index(clock)
        kept = [row for row in records[1:] if len(row) == len(header)
                and first - 350_000_000 <= int(row[index]) <= last + 350_000_000]
        if not kept:
            raise ValueError(f"No {name} records in this run")
        output = io.StringIO()
        csv.writer(output, lineterminator="\n").writerows([header, *kept])
        files[name] = output.getvalue().encode()
    args.output.mkdir(parents=True, exist_ok=False)
    for name, data in files.items():
        (args.output / name).write_bytes(data)
    tools = Path(__file__).resolve().parent
    truth_path = args.output / "ground-truth.csv"
    predictions = args.output / "predictions.csv"
    for name, script, extra in (
        ("tracker-summary.json", "p3_benchmark.py", ()),
        ("latency-summary.json", "p3_latency.py", (
            "--render", args.output / "render.csv", "--fast", args.output / "fast-motion.csv",
            "--mode", args.mode, "--transition-ms", "200",
        )),
    ):
        (args.output / name).write_bytes(subprocess.check_output(
            (sys.executable, tools / script, truth_path, predictions, *extra)))
    if not read_csv(predictions):
        raise ValueError("No precise updates in this run")
    pid = adb("shell", "pidof", APP).decode().split()[0]
    host = subprocess.check_output(("powershell", "-NoProfile", "-Command",
        "(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory")).decode().strip() if os.name == "nt" else ""
    info = [f"session {session}", f"host available KiB after run {host}", "CPU snapshot after run",
            adb("shell", "top", "-b", "-n", "1", "-p", pid).decode(),
            adb("shell", "dumpsys", "meminfo", APP).decode()]
    (args.output / "environment.txt").write_bytes(
        ("\n".join(line.rstrip() for line in "\n".join(info).splitlines()) + "\n").encode())
    print(f"{args.output} ({len(rows)} ground-truth rows)")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", default="emulator-5554")
    parser.add_argument("--mode", required=True)
    parser.add_argument("--planar", action="store_true")
    collect(parser.parse_args())
