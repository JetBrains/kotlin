# Verify the Rust runtime properties

Run these commands from the repository root on a supported host. Use a
temporary output directory so binaries, generated inputs and logs stay out
of the source tree. The [runtime guide](../../src/rust/README.md) lists the
toolchain and distribution build steps.

## Deterministic host tests

```sh
out=$(mktemp -d)
lib=kotlin-native/runtime/src/rust/lib.rs
"${RUSTC:-rustc}" --edition=2021 --test "$lib" -o "$out/host"
"$out/host"
"${RUSTC:-rustc}" --edition=2021 --test -O "$lib" -o "$out/optimized"
"$out/optimized"
"$out/optimized" --ignored --exact gc::concurrent::properties::all_three_byte_traces
```

The normal suite starts a fresh generator for each of 256 seeds per
monitor. An assertion failure prints the seed and input bytes. Filter the
test binary with `--exact properties::heap`, `--exact properties::gc` or
`--exact properties::strings` to rerun a single generator.

* The heap model checks zeroing, accounting, survival and finalization
  across two simulated mutators. The ordinary suite also enumerates all
  4,096 length-four histories over a reduced set of eight actions.
* The marking model computes reachability on eight vertices. A trace
  interleaves marking with edge deletion and weak promotion. The ignored
  test enumerates all 16,777,216 three-byte inputs. Longer histories and
  true parallel schedules remain outside that enumeration.
* The string model compares Latin-1 and UTF-16 representations with
  operations on slices of UTF-16 code units, including unpaired surrogates.

## Optional host fuzz runs

The same monitors accept byte inputs through libFuzzer. Set `CLANGXX` to
an LLVM clang++ with the host compiler-rt libFuzzer and AddressSanitizer
libraries. The system Apple clang++ does not ship libFuzzer.

```sh
for target in heap gc strings
do
    bash kotlin-native/runtime/tests/rust/fuzz.sh "$target" "$out" -seed=12345
done
```

The runner defaults to 10,000 executions per target. It keeps generated
inputs in `$out/<target>/corpus` and failing examples in
`$out/<target>/artifacts`. Supply a saved file directly to
`$out/<target>/fuzz` to replay it. The fixtures build their own runtime
objects. The input specifies operations and data, never native addresses.

## Kotlin worker checks

With both runtimes in the distribution, run
`bash kotlin-native/runtime/tests/rust/check.sh`. Its standard mode builds
`RuntimeProperties.kt` with concurrent mark-and-sweep under each runtime
and compares the checksums. The program accepts a starting seed and a
positive number of trace pairs. To check a wider range independently, use the following loop.

```sh
for arm in false true
do
    "${KONANC:-kotlin-native/dist/bin/konanc}" \
        kotlin-native/runtime/tests/rust/RuntimeProperties.kt \
        -opt -Xbinary=gc=cms "-Xbinary=rustRuntime=$arm" -o "$out/$arm"
    "$out/$arm.kexe" 0 128 > "$out/$arm.log"
    grep -qx OK "$out/$arm.log"
done
diff -u "$out/false.log" "$out/true.log"
```

Each trace changes worker halfway through. A separate integer model
checks overlapping moves, payloads and object identity after handoff.
Weak witnesses check the identity of live objects without keeping them
alive. Scheduling and collection timing can differ across executions.
