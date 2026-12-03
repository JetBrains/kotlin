# Kotlin/Native targets generator

[`kotlin-native-targets.yaml`](../kotlin-native-targets.yaml) lists the Kotlin/Native targets and the hosts that can build them. It is the
single source of truth for both. This project reads the file and generates:

| Output                                                                       | Task                                                            |
|------------------------------------------------------------------------------|-----------------------------------------------------------------|
| `native/targets/gen/.../KonanTarget.kt`: the `KonanTarget` objects and lists | `./gradlew :native:kotlin-konan-targets:generateKonanTargets`   |
| `native/utils/gen/.../NativeHostsData.kt`: the host tables of `HostManager`  | `./gradlew :native:kotlin-native-utils:generateNativeHostsData` |

`./gradlew generateSources` runs both tasks. On TeamCity, a generator that would change a file fails the build with
"Re-generation needed!", so commit the regenerated files with the YAML change.

Two consumers read the YAML file directly:

* the Kotlin Gradle plugin DSL generator (`:kotlin-gradle-plugin-dsl-codegen`) takes the test kind of each target from it;
* `KonanTargetConsistency` in `:compiler:arguments` checks the `KonanTarget` argument type against its targets and their deprecation.

## Changing a target or a host

* To add a target, add it to `targets` and to the `links` of every host that can build it, then run `generateSources`.
* To deprecate a target, set `deprecation: warning`, and later `deprecation: error`.
* To drop a host, remove it from `hosts`.

## Why YAML

Only this generator parses the file, at build time, with `jackson-dataformat-yaml`, which the build already uses. Nothing reads it at
runtime, because the data reaches the compiler and the build tools through the generated code.

The parser accepts only strings. YAML reads an unquoted `2.10` as the number 2.1, so the parser rejects it and generation fails.
