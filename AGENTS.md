---
project: Kotlin
languages: [Kotlin, Java]
build-system: Gradle
repository: monorepo
---

# Guidelines for Kotlin Development

## Project Guidelines

**CRITICAL: [guidelines.md](./.ai/guidelines.md) MUST be followed at all times.**

# Kengine Kotlin fork

This is Kengine's fork of JetBrains Kotlin:
https://github.com/kennycason/kengine-kotlin. The `kengine/consoles` branch unifies
Nintendo Switch (`switch_arm64`) and Nintendo 64 (`n64_mips32`) compiler,
toolchain, and runtime support. Preserve and validate both targets during
upstream upgrades.

The sibling `../kengine` repository consumes this compiler from opt-in console
tasks. Its `kengine-kotlin/` directory contains setup/build helpers, and its
`kengine-kotlin/local.properties` selects the compiler distribution for both
consoles. Normal desktop builds use the published Kotlin Gradle plugin.

Keep this fork's upstream base aligned with Kengine's `gradle/libs.versions.toml`
and buildSrc Kotlin Gradle plugin dependencies. Do not replace upstream compiler
bootstrap pins with the release version merely to make the version strings
match. Rebuild and check the compiler version before claiming an existing
`kotlin-native/dist` contains an upgraded compiler.
