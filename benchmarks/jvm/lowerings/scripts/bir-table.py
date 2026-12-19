#!/usr/bin/env python3
"""Tabulates a TSV written by LoweringBenchmark by mode.

Usage: bir-table.py <file.tsv> <warmup-iterations> [name...]
Prints the median ms, the coefficient of variation and the median allocation in MB of every entry in every mode.
The entry RUN is the sum over the run of file lowerings at the end of the phase list that have an implementation on BIR
and the conversions. The entry ISLAND is the same for the lowering that is converted to BIR on its own.
"""
import statistics
import sys
from collections import defaultdict

RUN = [
    "BridgeLowering", "SyntheticAccessorLowering",
    "JvmArgumentNullabilityAssertionsLowering", "ToArrayLowering", "JvmSafeCallChainFoldingLowering", "JvmOptimizationLowering",
    "AdditionalClassAnnotationLowering", "RecordEnclosingMethodsLowering", "TypeOperatorLowering",
    "ReplaceKFunctionInvokeWithFunctionInvoke", "JvmKotlinNothingValueExceptionLowering",
    "MakePropertyDelegateMethodsStaticLowering", "ReplaceNumberToCharCallSitesLowering", "RenameFieldsLowering",
    "FakeLocalVariablesForBytecodeInlinerLowering", "SpecialAccessLowering", "TypeSwitchLowering",
]
CONVERSIONS = ["<bir convert in>", "<bir index build>", "<bir convert out>"]
ISLAND = ["JvmDefaultArgumentStubGenerator"]
ISLAND_CONVERSIONS = ["<bir island convert in>", "<bir island index build>", "<bir island convert out>"]
DEFAULT = ["<total compilation>", "<codegen>", "<all lowerings>", "[module] PerformByIrFilePhase", "RUN"] + CONVERSIONS + RUN + \
          ["ISLAND"] + ISLAND_CONVERSIONS + ISLAND + ["<summary scan>", "<carry scan>"]


def main():
    path, warmup = sys.argv[1], int(sys.argv[2])
    names = sys.argv[3:] or DEFAULT
    data = defaultdict(lambda: defaultdict(dict))  # mode -> iteration -> name -> (nanos, bytes)
    counters = defaultdict(dict)
    modes = []
    for line in open(path):
        iteration, mode, name, nanos, nbytes, count = line.rstrip("\n").split("\t")
        if int(iteration) < warmup:
            continue
        if mode not in modes:
            modes.append(mode)
        if name.startswith("#"):
            counters[mode][name] = int(count)
        else:
            data[mode][int(iteration)][name] = (int(nanos), int(nbytes))

    def series(mode, name, k):
        result = []
        for _, entries in sorted(data[mode].items()):
            if name == "RUN":
                result.append(sum(entries.get(n, (0, 0))[k] for n in RUN + CONVERSIONS))
            elif name == "ISLAND":
                result.append(sum(entries.get(n, (0, 0))[k] for n in ISLAND + ISLAND_CONVERSIONS))
            else:
                result.append(entries.get(name, (0, 0))[k])
        return result

    for index, mode in enumerate(modes):
        print(f"mode {index}: {mode} ({len(data[mode])} measured iterations)")
    print(f"{'entry':46}" + "".join(f"{'mode ' + str(i):>26}" for i in range(len(modes))))
    for name in names:
        row = f"{name:46}"
        for mode in modes:
            ms = [x / 1e6 for x in series(mode, name, 0)]
            mb = [x / 1e6 for x in series(mode, name, 1)]
            cv = statistics.stdev(ms) / statistics.mean(ms) * 100 if len(ms) > 1 and statistics.mean(ms) > 0 else 0.0
            row += f"{statistics.median(ms):9.2f} {cv:4.1f}% {statistics.median(mb):7.1f}MB"
        print(row)
    for mode in modes:
        for name, value in counters[mode].items():
            if name.startswith("#bir"):
                print(f"{mode}: {name[1:]} = {value}")


main()
