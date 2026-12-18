#!/usr/bin/env python3
"""Writes a compiler argument file for LoweringBenchmark from a Gradle log.

Usage: extract-args.py <gradle.log> <module-name> <output.args>

The log has to come from a build that ran the module's compileKotlin task with
-Pkotlin.internal.compiler.arguments.log.level=warning, for example
    ./gradlew :compiler:fir:resolve:compileKotlin --rerun -Pkotlin.internal.compiler.arguments.log.level=warning
and <module-name> is the value of -module-name in it, for example org.jetbrains.kotlin:resolve.
The output directory, compiler plugins, incremental compilation and -Werror are dropped.
"""
import sys


def main():
    log, module, output = sys.argv[1:4]
    found = None
    for line in open(log):
        if "Kotlin compiler args: " not in line:
            continue
        tokens = line.split("Kotlin compiler args: ", 1)[1].strip().split(" ")
        if "-module-name" in tokens and tokens[tokens.index("-module-name") + 1] == module:
            found = tokens
    if found is None:
        sys.exit(f"No compiler arguments for module {module} in {log}")
    result = []
    i = 0
    while i < len(found):
        token = found[i]
        if token == "-d":
            i += 2
            continue
        if token.startswith("-Xplugin=") or token in ("-Xenable-incremental-compilation", "-Werror"):
            i += 1
            continue
        result.append(token)
        i += 1
    with open(output, "w") as out:
        out.write("\n".join(result) + "\n")
    print(f"{output}: {sum(1 for t in result if t.endswith('.kt'))} Kotlin sources")


main()
