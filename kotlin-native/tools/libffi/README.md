# libffi Build Infrastructure

[package.py](package.py) automates downloading, patching, building and packing
of libffi distributions used by Kotlin/Native. Target definitions, source URLs,
and platform-specific pre-build hooks are declared in [manifests.py](manifests.py).

### Requirements
* [Python 3](https://www.python.org/)
* Linux / macOS: a C toolchain (`gcc`/`clang`), `make`, `patch`, plus `autoconf`, `automake` and `libtool` when regenerating `configure`
* Windows: Visual Studio Build Tools (x64 C++ toolset providing `cl.exe`, `ml64.exe`, and `lib.exe`)

### Pre-build hooks

Hooks are plain shell scripts from the [hooks/](hooks/) directory. `package.py` runs
the hooks listed by the target inside the extracted libffi sources directory,
before configuring, so a hook is free to apply patches, edit files or do
anything else the platform requires.

To add support for a new platform quirk:
1. add a self-contained script to `hooks/`;
2. list it under `"hooks"` for the affected target in [manifests.py](manifests.py).

### Usage

Build libffi for the current host and pack it into the current directory:
```
python3 package.py
```

On Windows, `package.py` detects `VsDevCmd.bat` automatically via `vswhere` (or
accepts `--vsdevcmd <path>`):
```
python package.py
```

Check `python3 package.py -h` for more options, e.g.:
* `--target` selects the target to build for (`--list-targets` shows them all).
* `--build-number` sets the build number suffix on the distribution name (defaults to `local`; TeamCity passes `%system.build.number%`).
* `--output-dir` changes where the archive and its SHA256 are written.
* `--no-pack` keeps the installed distribution directory instead of archiving it.
* `--keep-work-dir` keeps the temporary build directory for inspection.
* `--vsdevcmd` sets an explicit path to Visual Studio `VsDevCmd.bat` on Windows.

### Supported targets

Distributions are named `libffi-<version>-<arch>-<os>-<build_number>` and referenced via
`kotlin.native.libffi.*` in `gradle.properties`. Archives are `.tar.gz`, except for
Windows, which is `.zip` (the format the Kotlin/Native dependency downloader requests
on Windows hosts).

| Target           | libffi version | Distribution name                    | Archive | Hooks                            |
|------------------|----------------|--------------------------------------|---------|----------------------------------|
| `macos-arm64`    | 3.3            | `libffi-3.3-aarch64-macos-<build>`   | tar.gz  | `hooks/macos-arm64-support.sh`   |
| `linux-x86-64`   | 3.2.1          | `libffi-3.2.1-x86_64-linux-<build>`  | tar.gz  | —                                |
| `linux-arm64`    | 3.2.1          | `libffi-3.2.1-aarch64-linux-<build>` | tar.gz  | —                                |
| `windows-x86-64` | 3.3            | `libffi-3.3-x86_64-windows-<build>`  | zip     | —                                |

### Docker

Dockerfiles do not clone or patch libffi themselves: they only install the
build dependencies, copy `package.py` and `manifests.py`, and run `package.py`
to pull and build libffi from GitHub.

#### Linux

Build libffi for the container architecture (x86-64 or arm64):
```shell
docker build -t kotlin-libffi-builder --file images/linux/Dockerfile .
docker run --rm -it -v <HOST_PATH>:/output kotlin-libffi-builder
```

#### Windows

> [!WARNING]
> Windows containers support is experimental

If your host machine is Windows, you can use a Windows Docker container to build libffi for Windows x64:
```shell
docker build -t kotlin-libffi-builder --file images/windows/Dockerfile .
docker run --rm -it -v <HOST_PATH>:C:\output kotlin-libffi-builder
```
