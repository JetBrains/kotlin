## The Kotlin standard library

This module creates the [standard library for Kotlin](https://kotlinlang.org/api/latest/jvm/stdlib/index.html).

### Code generation

We use code generation to generate some repetitive utility extension functions, e.g. for collection-like types: arrays, strings, `Collection<T>`, `Sequence<T>`, `Map<K, V>` etc.
Those are defined in [templates](../tools/kotlin-stdlib-gen/src/templates) written in a special Kotlin-based DSL.

Generated sources are placed into the `generated` folder and their names are prefixed with an underscore, for example, `generated/_Collections.kt`

To run the code generator, use the following task:

`./gradlew :tools:kotlin-stdlib-gen:run`

### Usage samples

If you want to author samples for the standard library, please head to [the samples readme](samples/ReadMe.md).

### Mutation testing on JVM

The JVM standard library has a `pitest` task. By default it mutates all `kotlin.*` classes and runs the JVM test suite, which is too slow for routine local use.

For a focused run, pass the target classes and tests:

```bash
./gradlew :kotlin-stdlib:pitest \
  -Pkotlin.stdlib.pitest.targetClasses=kotlin.uuid.Uuid \
  -Pkotlin.stdlib.pitest.targetTests=test.uuid.UuidTest
```

Reports are written to `libraries/stdlib/build/reports/pitest/` as HTML and XML.
Use `-Pkotlin.stdlib.pitest.threads=<N>` to run more mutation workers.
Classes generated as `@JvmMultifileClass` facades are skipped automatically; their implementations are mutated in the corresponding part classes.
