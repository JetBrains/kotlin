# Kotlin Project Guide

This file provides guidance for AI agents working with code in this repository.

## Repository Overview

This is the Kotlin programming language repository containing:
- Kotlin compiler (frontend and JVM, JS, WASM, Native backends)
- Compiler plugins (compose, serialization, allopen, noarg, etc.)
- Standard library, kotlin-reflect, kotlin-test
- Build system support (Gradle, Maven, JPS)
- Kotlin Build Tools libraries: build tool independent libraries shared by build tool integrations (KGP, Maven, JPS, kotlin-toolchain, Bazel)
- Kotlin scripting support
- Analysis API

Note: The IntelliJ Kotlin plugin is in a separate repository (JetBrains/intellij-community).

## Build Commands

```bash
# Generate test sources for runners that are *not* generated on demand.
# Mostly required for Analysis API, CLI and some other test runners.
./gradlew generateTests
```

"On demand" means: in modules that generate runners into the build directory (e.g. `compiler/jvm.tests` → `build/tests-gen/`),
runners are regenerated automatically whenever that module's tests are compiled or run.
Running the root `./gradlew generateTests` separately is only needed for modules that keep generated runners in the repository
(those register in the aggregate task), e.g. Analysis API.
 
## Common Pitfalls

- Don't modify `*Generated.java` test files directly - regenerate them with `generateTests` Gradle task

## Diagnostic Messages

When adding, changing, or proofreading compiler diagnostic messages (errors and warnings),
follow the [Diagnostic Message Style Guide](../docs/diagnostic_message_style_guide.md).

## Code Rules

`code-rules.md` files hold rules for the code in their directory and its subdirectories;
the AI code review (`repo/auto-code-review`) checks changes against them.
A rule applies to the files that match its `Applies to:` patterns (`.gitignore` syntax, relative to the directory
of the `code-rules.md`). `@path` lines at the top of a file include the rules from another file
(`@/path` is relative to the repository root).

Before changing or creating a file, read the `code-rules.md` files in its directory and in every parent directory
up to the repository root, including the files they include, and follow the rules that apply to the file.
The `@path` lines are not expanded for you: open every included file, and the files it includes in turn,
before the first edit.

## Areas

**BEFORE running tests, modifying, or investigating code — identify the area and READ its docs.**
If you're working on a YouTrack ticket, check the "Subsystems" field to identify the area.
If you're not sure about the area, ask the user.

| Area                     | Prefixes               | Location                                                  | Docs                                                                             |
|--------------------------|------------------------|-----------------------------------------------------------|----------------------------------------------------------------------------------|
| Analysis API             | `Ka*`, `KaFir*`, `LL*` | analysis/                                                 | [AGENTS.md](../analysis/AGENTS.md)                                               |
| Backend: JVM             |                        | compiler/ir/backend.jvm/                                  | [AGENTS.md](../compiler/AGENTS.md)                                               |
| Backend: JS              |                        | compiler/ir/backend.js/                                   | [AGENTS.md](../compiler/AGENTS.md)                                               |
| Backend: Native          |                        | kotlin-native/, native/                                   | [AGENTS.md](../compiler/AGENTS.md)                                               |
| Backend: WASM            |                        | compiler/ir/backend.wasm/                                 | [AGENTS.md](../compiler/AGENTS.md)                                               |
| Build Tools API          |                        | compiler/build-tools/                                     | [AGENTS.md](../compiler/build-tools/AGENTS.md)                                   |
| Build Tools Libraries    |                        | build-tools/libraries/                                    | [AGENTS.md](../build-tools/libraries/AGENTS.md)                                  |
| Build conventions        |                        | repo/gradle-build-conventions/                            | [AGENTS.md](../repo/gradle-build-conventions/AGENTS.md)                          |
| Compiler plugins         |                        | plugins/                                                  | —                                                                                |
| Dependency updates       |                        | gradle/                                                   | [ReadMe.md](../ReadMe.md#updating-a-dependency)                                  |
| FIR (K2 frontend)        | `Fir*`                 | compiler/fir/                                             | [AGENTS.md](../compiler/fir/AGENTS.md)                                           |
| IR                       | `Ir*`                  | compiler/ir/                                              | [AGENTS.md](../compiler/AGENTS.md)                                               |
| Kotlin Gradle Plugin     |                        | libraries/tools/kotlin-gradle-plugin/                     | [AGENTS.md](../libraries/tools/kotlin-gradle-plugin/AGENTS.md)                   |
| Kotlin Gradle Plugin API |                        | libraries/tools/kotlin-gradle-plugin-api/                 | [AGENTS.md](../libraries/tools/kotlin-gradle-plugin-api/AGENTS.md)               |
| KGP Integration Tests    |                        | libraries/tools/kotlin-gradle-plugin-integration-tests/   | [AGENTS.md](../libraries/tools/kotlin-gradle-plugin-integration-tests/AGENTS.md) |
| PSI                      | `Kt*`                  | compiler/psi/                                             | [AGENTS.md](../compiler/psi/AGENTS.md)                                           |
| Standard library         |                        | libraries/stdlib/                                         | —                                                                                |
| Test infrastructure      |                        | compiler/test-infrastructure/, compiler/tests-common-new/ | [testing.md](testing.md)                                                         |

> **Adding new area docs:** Create `AGENTS.md`

## Running Individual Tests

**MANDATORY: First check the [Areas](#areas) table above — some areas have specialized test tooling.**

**If in doubt, check if the test infrastructure supports what you want to verify before testing it manually**, e.g., by building
`dist` and running `kotlinc` from a script. It usually does, and unlike a manual check, a test stays in the repository.

Managed test data (most of `analysis/`, `compiler/psi/psi-impl`, and the diagnostic test data of the compiler and its
plugins) is checked and updated only with
`analysis/test-data-manager/test-data-manager check|update --path <dir-or-file>`, never with the commands below;
see [Working with Test Data](../analysis/AGENTS.md#working-with-test-data).

For test data files, get the command from the MCP tool `get_kotlin_test_command` if it is available. It comes with the
Kotlin Compiler DevKit plugin, on the same server as the [JetBrains IDE MCP](#jetbrains-ide-mcp---mandatory-for-the-project-files-and-operations).
Pass it the test data files or directories. It returns `testDataManagerCommand` for managed test data, `gradleArguments` for `./gradlew`
for the rest, or both. Run everything it returns, unchanged.
It selects one standard runner by default; use its `runners` parameter for other backends.

For other tests, or if the tool isn't available, write the command by hand.

Use `-q` (quiet) flag to reduce output noise. Example of commands for areas WITHOUT specialized tooling:

```bash
# Run a specific test class
./gradlew :compiler:jvm.tests:test --tests "org.jetbrains.kotlin.test.runners.codegen.FirLightTreeBlackBoxCodegenTestGenerated" -q

# Run a specific test method
./gradlew :compiler:jvm.tests:test --tests "org.jetbrains.kotlin.test.runners.codegen.FirLightTreeBlackBoxCodegenTestGenerated.testSomeTest"

# Run a group of generated tests: the runners nest classes by test data directory (single quotes because of the `$`)
./gradlew :compiler:jvm.tests:test --tests 'org.jetbrains.kotlin.test.runners.codegen.FirLightTreeBlackBoxCodegenTestGenerated$Box$Enum*' -q

# Update test data files (when format changes)
./gradlew :compiler:jvm.tests:test --tests "org.jetbrains.kotlin.test.runners.ir.FirLightTreeJvmIrTextTestGenerated" -Pkotlin.test.update.test.data=true --continue
```

**Pass full class names to `--tests`, with a wildcard only at the end.** Gradle matches patterns like `'*SomeTestGenerated*Enum*'`
against every class and method of the module before the first test starts. In modules with big generated runners, this can take
more than 10 minutes without any output.

- To find the name of a nested class, search for the test method in the runner under `tests-gen/` or `build/tests-gen/`.
- A filter that matches nothing is ignored silently if another one matches. Check in `build/test-results/` that the expected tests ran.

## Commit Guidelines

**When creating a commit, you MUST read [`commit-guidelines.md`](commit-guidelines.md) first** — do not author or amend a commit without following it. It holds the mandatory rules for commit messages, formatting, subsystem tag prefixes, test commit structure, and MR structure.

## JetBrains IDE MCP - MANDATORY for the project files and operations

**NEVER use these tools:** `Grep`, `Glob`, `Read`, `Edit`, `Write`, `Task(Explore)`.
**ALWAYS use JetBrains MCP equivalents instead.**

**Exception:** for paths outside the project (e.g., `~/.claude/`), use standard tools — MCP only works with project-relative paths.

**NEVER use `execute_terminal_command` tool.**
**ALWAYS use default `Bash` instead.**

Use other similar tools only if it is not possible to use the JetBrains IDE MCP, and you together with the user can't manage to make it work.

### Why MCP over standard tools?

**Synchronization with IDE:**
- Standard tools work with the filesystem directly, MCP works with IDE's view of files
- If a file is open in IDE with unsaved changes, standard `Read` sees the old disk version, while MCP sees current IDE buffer
- Standard `Write`/`Edit` may conflict with IDE's buffer or not be picked up immediately
- MCP changes integrate with IDE's undo history

**IDE capabilities:**
- `search_text` uses IntelliJ indexes — faster than grep on large codebases
- `rename_refactoring` understands code structure and updates all references correctly
- `get_symbol_info` provides type info, documentation, and declarations
- `get_file_problems` runs IntelliJ inspections beyond syntax checking

### MCP server configuration

The JetBrains IDE MCP server can be called as `jetbrains`, `idea`, `my-idea`, `my-idea-dev`, etc.
If there are many options for the JetBrains IDE MCP server, ask the user what MCP server to use.

### Tool mapping

| Instead of      | Use JetBrains MCP                    |
|-----------------|--------------------------------------|
| `Read`          | `read_file`                          |
| `Edit`, `Write` | `apply_patch`, `create_new_file`     |
| `Grep`          | `search_text`, `search_regex`        |
| `Glob`          | `search_file`                        |
| `Task(Explore)` | `list_directory_tree`, `search_text` |

### Additional MCP tools

- **Code analysis**: `get_symbol_info`, `get_file_problems` for understanding code
- **Refactoring**: `rename_refactoring` for symbol renaming (safer than text replacement)
- **Run configurations**: `get_run_configurations()` to discover, or `execute_run_configuration(name="...")` if name is known

### MANDATORY - Verify After Writing Code

Use JetBrains MCP `get_file_problems` with errorsOnly=false to check **source files** for warnings.
FIX any warnings related to the code changes made. You may ignore unrelated warnings.

**Exception:** do not run `get_file_problems` on test data files (e.g. `.kt` files with diagnostic markers like
`<!ERROR_NAME!>`) — they are not valid Kotlin, so inspections only produce bogus results.
Running the corresponding test is the verification for test data.

Run the relevant tests after making changes. Slowness is never a reason to skip. Fix failures before declaring done.

## Working with YouTrack

"KT-XXXXX", where XXXXX is the issue number, is an issue in https://youtrack.jetbrains.com/.
The direct URL for an issue is `https://youtrack.jetbrains.com/issue/KT-XXXXX`.
When accessing youtrack.jetbrains.com, never fetch web pages from such URLs directly.
Use YouTrack MCP if configured.
Otherwise, use `youtrack-cli` skill if configured.
Otherwise, use YouTrack REST API, e.g. with a GET request to
```text
https://youtrack.jetbrains.com/api/issues/KT-XXXXX?fields=fields=summary,description,customFields(name,value(name,login,text))
```
