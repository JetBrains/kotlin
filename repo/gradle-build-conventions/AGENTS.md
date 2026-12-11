# Gradle Build Conventions

This directory is a separate Gradle build included by the root one, so root task paths don't find its projects
(`Project not found`). Run its tasks with `-p`:

```bash
./gradlew -p repo/gradle-build-conventions :test-data-manager-convention:checkBuild
```
