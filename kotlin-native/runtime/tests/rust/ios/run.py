#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Alternate two on-device runtimes with identical inputs and collect only benchmark lines."""

import argparse
import json
import os
import plistlib
import subprocess
import tempfile
import time


def device(*args):
    return subprocess.check_output(["xcrun", "devicectl", "device"] + list(args), text=True, stderr=subprocess.STDOUT)


def package(build, runtime):
    return os.path.join(build, runtime, "RuntimeBench.app")


def capture(device_id, bundle, seed, rate, prime):
    output = device("process", "launch", "--timeout", "60", "--console", "-d", device_id,
                    bundle, "--", "-seed", str(seed), "-rate", str(rate), "-prime", "YES" if prime else "NO")
    data = [line for line in output.splitlines() if line.startswith(("KNBEGIN ", "KNFRAME ", "KNGC ", "KNEND"))]
    if not data or data[-1] != "KNEND" or len(data) != 796:
        raise RuntimeError("Incomplete trace. Last console lines\n" + output[-1200:])
    header = data[0].split()
    if int(header[1]) != seed or int(header[8]) != rate or bool(int(header[9])) != prime:
        raise RuntimeError("Incorrect benchmark configuration")
    # Ten or so cards fit on screen. Reject an empty scene or accidental
    # full-dataset composition even if checksums and timing look plausible.
    if not 0 < int(header[10]) < 128:
        raise RuntimeError("Unexpected peak number of composed rows " + header[10])
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("build")
    parser.add_argument("device")
    parser.add_argument("output")
    parser.add_argument("--pairs", type=int, default=8)
    parser.add_argument("--seed", type=int, default=2026)
    parser.add_argument("--rate", type=int, choices=[60, 120], default=60)
    parser.add_argument("--prime", action="store_true", help="Replay all scenes once before warmup")
    parser.add_argument("--rust-first", action="store_true", help="Reverse launch order for every pair")
    parser.add_argument("--reinstall", action="store_true", help="Install before every launch, even for consecutive runs of the same runtime")
    parser.add_argument("--installed", action="store_true", help="Continue with your existing benchmark installation")
    args = parser.parse_args()
    if args.pairs < 1:
        parser.error("Provide at least one pair")
    variants = ["rust", "cpp"] if args.rust_first else ["cpp", "rust"]
    bundles = set()
    for runtime in variants:
        with open(os.path.join(package(args.build, runtime), "Info.plist"), "rb") as file:
            bundles.add(plistlib.load(file)["CFBundleIdentifier"])
    if len(bundles) != 1:
        parser.error("Use a single dedicated benchmark bundle ID")
    bundle = bundles.pop()
    with tempfile.TemporaryDirectory() as work:
        result = os.path.join(work, "apps.json")
        device("info", "apps", "--device", args.device, "--timeout", "20",
               "--filter", "bundleIdentifier == '" + bundle + "'", "--json-output", result)
        with open(result) as file:
            if json.load(file)["result"]["apps"] and not args.installed:
                parser.error("Bundle ID in use. Supply a fresh development profile or explicitly resume your benchmark.")
    os.makedirs(args.output, exist_ok=True)
    current = None
    for i in range(args.pairs):
        seed = args.seed + i
        checksums = []
        for runtime in variants[::1 if i % 2 == 0 else -1]:
            path = os.path.join(args.output, str(seed) + "-" + runtime + ".trace")
            if os.path.exists(path):
                parser.error("Output already exists " + path)
            print("Starting", seed, runtime, flush=True)
            if args.reinstall or runtime != current:
                device("install", "app", "--timeout", "60", "-d", args.device, package(args.build, runtime))
                current = runtime
            data = capture(args.device, bundle, seed, args.rate, args.prime)
            with open(path, "x") as file:
                file.write("\n".join(data) + "\n")
            checksums.append([line.split()[4] for line in data[1:-2]] + [data[0].split()[7]])
            print("Finished", seed, runtime, "observed GC events", len(json.loads(data[-2][5:])), flush=True)
            time.sleep(1)
        if checksums[0] != checksums[1]:
            raise RuntimeError("Mismatched workload for seed " + str(seed))


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.output[-1500:])
