# Gradle Android lint convention

Convention plugin `gradle-android-lint` that runs [Android Lint](https://developer.android.com/studio/write/lint) on Kotlin Gradle plugin modules
**without the Android Gradle Plugin**.

Lint is launched via `com.android.tools.lint.Main` from `com.android.tools.lint:lint-gradle`, together with the
Gradle-plugin authoring checks from `androidx.lint:lint-gradle`. Because there is no AGP to produce a lint model, the plugin writes a minimal
one from the Gradle source sets.

## Usage

```kotlin
plugins {
    id("gradle-android-lint")
}

gradleAndroidLint {
    // defaults shown
    sourceSetNames.set(listOf("common", "main")) // the last one provides the compile classpath
    baselineFile.set(layout.projectDirectory.file("lint-baseline.xml"))
}
```

## Tasks

- `androidLint` — runs lint, fails on errors that are not in the baseline. Wired into `check`.
  Reports: `build/reports/android-lint/check/lint-results.{html,xml}`.
- `updateAndroidLintBaseline` — re-generates `lint-baseline.xml` from the current state of the sources.

## Custom lint rules

Rules defined in this repository can be added to the `androidLintChecks` dependency scope of the module that is linted.
They can be a project, a published artifact, or plain jars:

```kotlin
dependencies {
    androidLintChecks(project(":my-lint-rules"))
}
```

The rules module has to be a regular lint check library:

- Add `compileOnly(libs.android.lint.api)` dependency.
- Add `Lint-Registry-v2` entry in the jar manifest pointing to the `IssueRegistry` implementation:
  `tasks.jar { manifest.attributes("Lint-Registry-v2" to "org.example.MyRegistry") }`.
- Ensure that module is compiled using JDK 17 - The lint requires JVM 17+.
