Add new incremental compilation scenarios to `compiler/incremental-compilation-impl/testData`, not here.
The tests of the incremental compiler read their data from there, see `TestGeneratorForICTests.kt`.

This folder stays for the JPS tests of this repository and of the IntelliJ repository, which gets it in the
`kotlin-jps-plugin-testdata-for-ide` artifact.

`IncrementalTestDataCopyTest` fails when a folder with a scenario is added here and not there.
If only the JPS tests need the scenario, add its folder to `notCopied` in that test.
