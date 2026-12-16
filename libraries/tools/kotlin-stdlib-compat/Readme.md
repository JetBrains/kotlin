## Description

Copies of `kotlin-stdlib` declarations that Kotlin build tools need, but that may be missing in the `kotlin-stdlib` version provided at runtime.

This happens when code is compiled against a newer `kotlin-stdlib` as a `compileOnly` dependency, but runs with an older one
([KT-57317](https://youtrack.jetbrains.com/issue/KT-57317)), for example, the one bundled with Gradle.

The module contains:
- `EnumEntries` runtime support API ([KT-48872](https://youtrack.jetbrains.com/issue/KT-48872))
- `nullOutSpilledVariable`, which the embedded `kotlinx-serialization` calls ([KT-92733](https://youtrack.jetbrains.com/issue/KT-92733))
