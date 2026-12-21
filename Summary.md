# Run Summary: PR #10876

- **PR:** [#10876](https://github.com/JetBrains/kotlin/pull/10876) — `[FIR2IR] Publish lazy class symbols after class initialization`
- **Author:** `FeatureSpitter` (`author_association`: `NONE`, external contributor)
- **Result:** `skipped`
- **YouTrack Ticket:** None created (references existing issue [KT-72823](https://youtrack.jetbrains.com/issue/KT-72823) in subsystem `Frontend. FIR2IR`)
- **Reason:** The PR addresses thread-safe publication of lazy class symbols in `compiler/fir/fir2ir/` during parallel JVM code generation (`-Xbackend-threads`) with JVM CLI regression tests (`compiler/testData/cli/jvm/kt72823*`). It is not related to the Kotlin/Native compiler backend.
- **Errors:** None
