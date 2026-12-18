#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Compile and compare the host feedback loops. Console latency percentiles are in microseconds."""

import argparse
import csv
# The runtime driver requires Python 3, even in projects configured for Python 2.
# noinspection PyCompatibility
from concurrent.futures import ThreadPoolExecutor
from itertools import permutations
import os
# noinspection PyCompatibility
from pathlib import Path
# noinspection PyCompatibility
from statistics import median
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
CASES = ("feed_pair", "feed_other", "latin_pair", "wide_pair", "wide_varied", "dense", "burst")


def run(binary, seed, cases, arguments):
    if arguments:
        # Darwin reports ru_maxrss in bytes. Wait for this specific child
        # so the compiler and earlier launches do not contribute to peak RSS.
        with tempfile.TemporaryFile(mode="w+") as output:
            argv = [str(binary), str(seed)] + arguments
            redirect = [(os.POSIX_SPAWN_DUP2, output.fileno(), 1)]
            pid = os.posix_spawn(argv[0], argv, os.environ, file_actions=redirect)
            _, status, usage = os.wait4(pid, 0)
            if status:
                raise subprocess.CalledProcessError(os.waitstatus_to_exitcode(status), argv)
            output.seek(0)
            lines = output.readlines()
    else:
        lines = subprocess.check_output([binary, str(seed)], text=True).splitlines()
    data = {}
    for line in lines:
        fields = line.split()
        data[fields[0]] = {key: int(value) for key, value in (pair.split("=") for pair in fields[1:])}
    if tuple(data) != cases:
        raise RuntimeError("Unexpected benchmark output from " + str(binary))
    if arguments:
        if "stress" in data and data["stress"].get("retained", 16) != int(arguments[1]):
            raise RuntimeError("Retained size mismatch. Rebuild " + str(binary))
        data[cases[0]]["rss"] = usage.ru_maxrss / (1024 * 1024)
        data[cases[0]]["cpu"] = round((usage.ru_utime + usage.ru_stime) * 1e9)
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("out", type=Path, help="directory for the two optimized executables")
    parser.add_argument("--konanc", default=os.environ.get("KONANC", HERE.parents[3] / "dist/bin/konanc"))
    parser.add_argument("--reuse", action="store_true", help="skip compilation and use existing executables")
    parser.add_argument("--reference", type=Path, help="also run a previous Rust executable built from the same sources")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--stress", action="store_true", help="run sustained allocation in separate macOS executables")
    mode.add_argument("--app", choices=("tiles", "catalog"), help="run one macOS application workload per launch")
    mode.add_argument("--futures", choices=("roundtrip", "ready", "poll", "wait"),
                      help="time Kotlin/Native worker futures on macOS")
    mode.add_argument("--handoff", choices=("inline", "split", "burst"), help="measure worker handoffs on macOS")
    mode.add_argument("--threads", choices=("roots", "frames", "alloc", "startup"), help="measure thread state on macOS")
    mode.add_argument("--transfer", choices=("local", "worker", "local-idle", "worker-idle", "local-mixed", "worker-mixed"),
                      help="compare local and cross-thread allocation of large buffers on macOS")
    parser.add_argument("--item-bytes", type=int, choices=(128, 512, 8192), help="stress payload size (default 512)")
    parser.add_argument("--retained-mib", type=int, choices=(1, 6, 16), help="stress ring size in MiB (default 16)")
    parser.add_argument("--rounds", type=int, default=6)
    parser.add_argument("--csv", type=Path, help="save per-process results with timings in nanoseconds")
    args = parser.parse_args()
    if args.rounds < 1:
        parser.error("--rounds must be positive")
    if args.csv and args.csv.exists():
        parser.error("--csv must name a new file")

    scenario = args.app or args.futures or args.handoff or args.threads or args.transfer
    report_cpu = bool(args.futures or args.handoff or args.threads or args.transfer)
    phases = ("dispatch", "return") if args.handoff == "split" else ()
    if (args.stress or scenario) and sys.platform != "darwin":
        parser.error("--stress, --app, --futures, --handoff, --threads and --transfer use macOS peak RSS units")
    if (args.item_bytes or args.retained_mib) and not args.stress:
        parser.error("--item-bytes and --retained-mib require --stress")
    if scenario:
        if args.transfer:
            prefix, sources = "transfer-", [HERE / "Transfers.kt"]
        elif args.threads:
            prefix, sources = "threads-", [HERE / "ThreadState.kt", "-opt-in=kotlin.native.internal.InternalForKotlinNative"]
        elif args.handoff:
            prefix, sources = "handoff-", [HERE / "Handoff.kt"]
        elif args.futures:
            prefix, sources = "futures-", [HERE / "Futures.kt"]
        else:
            prefix, sources = "app-", [HERE / "Applications.kt"]
        cases = (scenario,)
        arguments = [scenario]
        columns = ["active_ns", "rss_mib"]
    elif args.stress:
        prefix, sources, cases = "stress-", [HERE / "Stress.kt"], ("stress",)
        arguments = [str(args.item_bytes or 512), str(args.retained_mib or 16)]
        columns = ["item_bytes", "retained_mib", "mib_per_s", "rss_mib"]
    else:
        prefix, sources, cases = "", [HERE / "Feedback.kt", HERE.parent / "ios/Feed.kt"], CASES
        arguments, columns = [], []
    binaries = {name: args.out.resolve() / (prefix + name + ".kexe") for name in ("cpp", "rust")}
    if args.reference and args.reference.resolve() in binaries.values():
        parser.error("Use a reference executable outside the output pair")
    if not args.reuse:
        args.out.mkdir(parents=True, exist_ok=True)

        def build(name):
            subprocess.run([
                args.konanc, "-opt", "-Xbinary=gc=cms", "-Xbinary=rustRuntime=" + ("true" if name == "rust" else "false"),
            ] + sources + ["-o", binaries[name].with_suffix("")], check=True)

        with ThreadPoolExecutor(max_workers=2) as pool:
            list(pool.map(build, binaries))
    if args.reference:
        binaries["prior"] = args.reference.resolve()

    orders = list(permutations(binaries))
    runs = {name: [] for name in binaries}
    for i in range(args.rounds):
        seed = 2026 + i
        for name in orders[i % len(orders)]:
            runs[name].append(run(binaries[name], seed, cases, arguments))
        for case in cases:
            checks = {(series[-1][case]["samples"], series[-1][case]["checksum"]) for series in runs.values()}
            if len(checks) != 1:
                raise RuntimeError("{} mismatch for seed {}: {}".format(case, seed, checks))

    print("{} rounds per runtime, matching checksums. Medians of per-process statistics in us.".format(args.rounds))
    metrics = ["p50", "p95", "p99"] + (["p999"] if args.stress else []) + ["max"]
    if args.csv:
        phase_keys = [phase + "_" + metric for phase in phases for metric in metrics + ["active"]]
        if report_cpu:
            columns += ["cpu_ns"] + [key + "_ns" for key in phase_keys]
        # Keep I/O out of the measured launches. Preserve order to support
        # paired comparisons and inspection of individual memory outliers.
        with args.csv.open("x", newline="") as output:
            writer = csv.writer(output)
            writer.writerow(["seed", "position", "runtime", "case", "samples", "checksum", "epochs"] +
                            [key + "_ns" for key in metrics] + columns)
            for i in range(args.rounds):
                for position, name in enumerate(orders[i % len(orders)], 1):
                    for case, row in runs[name][i].items():
                        extra = []
                        if scenario:
                            extra = [row["active"], row["rss"]]
                            if report_cpu:
                                extra += [row["cpu"]] + [row[key] for key in phase_keys]
                        elif args.stress:
                            extra = arguments + [row["mibps"], row["rss"]]
                        writer.writerow([2026 + i, position, name, case, row["samples"], row["checksum"], row["epochs"]] +
                                        [row[key] for key in metrics] + extra)
    if args.stress:
        print("Payload {} bytes, 256 KiB batches, 512 MiB measured, {} MiB retained.".format(*arguments))
    extra_header = ""
    if scenario:
        extra_header = " active ms   RSS MiB"
        if report_cpu:
            extra_header += "    CPU ms"
    elif args.stress:
        extra_header = "     MiB/s   RSS MiB"
    print("case          runtime   samples" + "".join("{:>10}".format(key) for key in metrics) +
          "   epochs" + extra_header)
    for case in cases:
        for name, series in runs.items():
            samples = [data[case] for data in series]
            durations = [median(row[key] for row in samples) / 1000 for key in metrics]
            epochs = median(row["epochs"] for row in samples) if scenario or case in ("burst", "stress") else "-"
            extra = ""
            if scenario or args.stress:
                if scenario:
                    extra = "{:10.2f}".format(median(row["active"] for row in samples) / 1e6)
                else:
                    extra = "{:10.1f}".format(median(row["mibps"] for row in samples))
                extra += "{:10.1f}".format(median(row["rss"] for row in samples))
                if report_cpu:
                    extra += "{:10.2f}".format(median(row["cpu"] for row in samples) / 1e6)
            print("{:13} {:8} {:8}".format(case, name, samples[0]["samples"]) +
                  "".join("{:10.2f}".format(us) for us in durations) + "{:>9}".format(epochs) + extra)
            for phase in phases:
                values = [median(row[phase + "_" + key] for row in samples) / 1000 for key in metrics]
                active = median(row[phase + "_active"] for row in samples) / 1e6
                print("{:13} {:8} {:8}".format("  " + phase, name, samples[0]["samples"]) +
                      "".join("{:10.2f}".format(us) for us in values) + "{:19.2f}".format(active))


if __name__ == "__main__":
    main()
