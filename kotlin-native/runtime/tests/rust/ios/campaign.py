#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Run matched CMS applications on an iPhone. Use a disposable development identifier."""

import argparse
import hashlib
from itertools import permutations
import json
# noinspection PyCompatibility
from pathlib import Path
import plistlib
import subprocess
import tempfile
import time

from run import device, package

VARIANTS = ("cpp", "prior", "rust")
ORDERS = list(permutations(VARIANTS))
LATIN = (("prior", "cpp", "rust"), ("cpp", "rust", "prior"), ("rust", "prior", "cpp"))


def plan(phase):
    orders = LATIN if phase == "energy" else ORDERS
    for i, order in enumerate(orders * (2 if phase == "algorithms" else 1)):
        for position, variant in enumerate(order, 1):
            yield 2026 + i, position, variant


def name(seed, position, variant):
    return "{}-{}-{}.trace".format(seed, position, variant)


def check_build(directory, apps, cycles, resume):
    # A successful digest cannot distinguish two builds of the same workload.
    # Require the same signed driver and framework before reusing a capture.
    config = {"cycles": cycles, "binaries": {}}
    for variant, app in apps.items():
        for binary in ("RuntimeBench", "Frameworks/Mobile.framework/Mobile"):
            config["binaries"][variant + "/" + binary] = hashlib.sha256((app / binary).read_bytes()).hexdigest()
    manifest = directory / "capture.json"
    if manifest.exists():
        if not resume or json.loads(manifest.read_text()) != config:
            raise ValueError("Choose a fresh output directory or resume with identical binaries and cycles")
    elif any(directory.glob("*.trace")):
        raise ValueError("Cannot resume without the original capture manifest")
    else:
        with manifest.open("x") as f:
            json.dump(config, f, sort_keys=True, indent=2)


def capture(args):
    with tempfile.TemporaryDirectory() as work:
        apps = {v: Path(package(args.build, v)) for v in VARIANTS}
        identities = {plistlib.loads((p / "Info.plist").read_bytes())["CFBundleIdentifier"] for p in apps.values()}
        if len(identities) != 1:
            raise ValueError("Use one test-only bundle ID for all three variants")
        bundle = identities.pop()
        info = str(Path(work) / "apps.json")
        device("info", "apps", "--device", args.device, "--timeout", "20",
               "--filter", "bundleIdentifier == '" + bundle + "'", "--json-output", info)
        if json.loads(Path(info).read_text())["result"]["apps"] and not args.installed:
            raise ValueError("ID already in use. Supply a fresh development profile or resume the temporary test.")

    directory = args.output / args.phase
    directory.mkdir(parents=True, exist_ok=True)
    check_build(directory, apps, args.cycles if args.phase == "energy" else 0, args.resume)
    for seed, position, variant in plan(args.phase):
        path = directory / name(seed, position, variant)
        if path.exists():
            if args.resume:
                continue
            raise FileExistsError(path)
        print(args.phase, seed, position, variant, flush=True)
        device("install", "app", "--timeout", "100", "-d", args.device, str(apps[variant]))
        flags = ["-seed", str(seed)]
        if args.phase != "algorithms":
            flags += ["-rate", "120" if args.phase == "high" else "60", "-prime", "NO",
                      "-cycles", str(args.cycles if args.phase == "energy" else 0)]
        output = device("process", "launch", "--timeout", str(90 + args.cycles * 15), "--console",
                        "-d", args.device, bundle, "--", *flags)
        lines = [line for line in output.splitlines() if line.startswith(
            ("KNBEGIN ", "KNFRAME ", "KNGC ", "KNSUSTAIN ", "KNPOWER ", "KNCASE ", "KNEND"))]
        if not lines or lines[-1] != "KNEND" or int(lines[0].split()[1]) != seed:
            raise ValueError("Missing or interrupted run for seed {}".format(seed))
        with path.open("x") as f:
            f.write("\n".join(lines) + "\n")
        if args.phase == "energy":
            print(lines[1], lines[-2], sep="\n", flush=True)
        time.sleep(1)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("build")
    parser.add_argument("device")
    parser.add_argument("output", type=Path)
    parser.add_argument("phase", choices=("energy", "regular", "high", "algorithms"))
    parser.add_argument("--cycles", type=int, default=5, help="measured 720-action cycles after one warmup cycle")
    parser.add_argument("--installed", action="store_true", help="replace only your temporary test installation")
    parser.add_argument("--resume", action="store_true", help="skip previously completed launches")
    args = parser.parse_args()
    if not 1 <= args.cycles <= 60:
        parser.error("Choose between one and 60 cycles")
    capture(args)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        raise SystemExit(error.output[-1500:])
