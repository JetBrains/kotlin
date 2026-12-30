#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license

"""
Downloads, patches, builds and packages libffi distributions for Kotlin/Native.

Supported targets, source URLs, and platform-specific pre-build hooks (see the
`hooks/` directory) are declared in `manifests.py`:

    python3 package.py                          # build for the current host
    python3 package.py --target windows-x86-64  # build for Windows x64 with MSVC
    python3 package.py --list-targets           # show all supported targets

The resulting distribution archive (`.tar.gz`, or `.zip` for Windows targets)
and its SHA256 checksum are written to `--output-dir` (the current directory by
default).
"""

import argparse
import hashlib
import os
import platform
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request
from pathlib import Path

from manifests import SOURCES, TARGETS

MSVC_X64_C_SOURCES = [
    "src/prep_cif.c",
    "src/types.c",
    "src/raw_api.c",
    "src/java_raw_api.c",
    "src/closures.c",
    "src/x86/ffiw64.c",
]

MSVC_X64_ASM_SOURCE = "src/x86/win64_intel.S"


def run(command, cwd: Path, env=None):
    print(f"+ {' '.join(map(str, command))}")
    subprocess.run(list(map(str, command)), cwd=cwd, env=env, check=True)


def download(url, destination: Path):
    print(f"Downloading {url} to {destination}")
    destination.parent.mkdir(parents=True, exist_ok=True)
    urllib.request.urlretrieve(url, destination)


def detect_host_target():
    machine = platform.machine().lower()
    arch = {
        "x86_64": "x86-64",
        "amd64": "x86-64",
        "arm64": "arm64",
        "aarch64": "arm64",
    }.get(machine)
    if arch is None:
        sys.exit(f"Unsupported host machine: {machine}")
    if sys.platform == "darwin":
        return f"macos-{arch}"
    if sys.platform == "linux":
        return f"linux-{arch}"
    if sys.platform == "win32":
        return f"windows-{arch}"
    sys.exit(f"Unsupported host platform: {sys.platform}. Please pass --target explicitly.")


def fetch_sources(target, work_dir: Path) -> dict:
    version = target["version"]
    source = SOURCES[version]
    archive_path = work_dir / f"libffi-{version}.tar.gz"
    download(source["url"], archive_path)
    print(f"Extracting {archive_path} into {work_dir}")
    with tarfile.open(archive_path, "r:*") as archive:
        if hasattr(tarfile, "data_filter"):
            archive.extractall(work_dir, filter="data")
        else:
            archive.extractall(work_dir)
    if not (work_dir / source["directory"]).is_dir():
        sys.exit(f"Unexpected libffi archive layout: {source['directory']} does not exist")
    return source


def run_hook(hook, source_dir: Path):
    # Resolve against the script location: `__file__` may be relative (e.g. Python 3.8).
    hook_path = Path(__file__).resolve().parent / hook
    print(f"Running pre-build hook: {hook_path}")
    run(["sh", hook_path], cwd=source_dir)


def regenerate_configure(source_dir: Path):
    if (source_dir / "autogen.sh").exists():
        run(["./autogen.sh"], cwd=source_dir)
    else:
        run(["autoreconf", "-f", "-i"], cwd=source_dir)


def disable_docs(source_dir: Path) -> bool:
    makefile_am = source_dir / "Makefile.am"
    lines = makefile_am.read_text().splitlines(keepends=True)
    kept = [line for line in lines if not line.startswith("info_TEXINFOS")]
    if len(kept) == len(lines):
        return False
    makefile_am.write_text("".join(kept))
    return True


def build_and_install_autotools(target, source_dir: Path, distribution_dir: Path):
    disable_docs(source_dir)
    # Sources fetched as a git tag archive have no pre-generated `configure`
    # script; hooks that edit `configure.ac` regenerate it themselves.
    if not (source_dir / "configure").is_file():
        regenerate_configure(source_dir)
    run(
        [
            "./configure",
            f"--prefix={distribution_dir}",
            "--disable-builddir",
            "--disable-docs",
            "--enable-shared=no",
        ],
        cwd=source_dir,
    )
    run(["make", f"-j{os.cpu_count()}"], cwd=source_dir)
    run(["make", "install"], cwd=source_dir)
    normalize_install(target, distribution_dir)


def normalize_install(target, distribution_dir: Path):
    # libffi up to 3.2.1 installs headers into `lib/libffi-<version>/include`
    # instead of a plain `include`; move them where Kotlin/Native expects them.
    version = target["version"]
    nested_include = distribution_dir / "lib" / f"libffi-{version}" / "include"
    if nested_include.is_dir() and not (distribution_dir / "include").is_dir():
        shutil.move(str(nested_include), distribution_dir / "include")
    shutil.rmtree(distribution_dir / "lib" / f"libffi-{version}", ignore_errors=True)
    shutil.rmtree(distribution_dir / "lib" / "pkgconfig", ignore_errors=True)
    shutil.rmtree(distribution_dir / "share", ignore_errors=True)


def find_env_path(env: dict) -> str:
    for key, value in env.items():
        if key.upper() == "PATH":
            return value
    return ""


def resolve_msvc_tools(env: dict) -> dict:
    search_path = find_env_path(env)
    return {tool: shutil.which(tool, path=search_path) for tool in ("cl.exe", "ml64.exe", "lib.exe")}


def has_msvc_tools(env: dict) -> bool:
    return all(path is not None for path in resolve_msvc_tools(env).values())


def detect_vsdevcmd(explicit_path=None) -> Path:
    if explicit_path is not None:
        candidate = Path(explicit_path)
        if not candidate.is_file():
            sys.exit(f"VsDevCmd.bat not found at: {candidate}")
        return candidate

    vswhere = shutil.which("vswhere")
    if vswhere is None:
        default_vswhere = (
            Path(os.environ.get("ProgramFiles(x86)", r"C:\Program Files (x86)"))
            / "Microsoft Visual Studio"
            / "Installer"
            / "vswhere.exe"
        )
        if default_vswhere.is_file():
            vswhere = str(default_vswhere)
    if vswhere is None:
        sys.exit("vswhere.exe not found. Install Visual Studio Build Tools or pass --vsdevcmd.")

    install_path = subprocess.check_output(
        [
            vswhere,
            "-latest",
            "-products",
            "*",
            "-requires",
            "Microsoft.VisualStudio.Component.VC.Tools.x86.x64",
            "-property",
            "installationPath",
        ],
        text=True,
    ).strip()
    if not install_path:
        sys.exit("No Visual Studio installation with x64 C++ Build Tools found. Pass --vsdevcmd explicitly.")

    vsdevcmd = Path(install_path) / "Common7" / "Tools" / "VsDevCmd.bat"
    if not vsdevcmd.is_file():
        sys.exit(f"VsDevCmd.bat not found at: {vsdevcmd}")
    return vsdevcmd


def load_msvc_env(explicit_vsdevcmd=None) -> dict:
    current_env = os.environ.copy()
    if explicit_vsdevcmd is None and has_msvc_tools(current_env):
        return current_env

    vsdevcmd = detect_vsdevcmd(explicit_vsdevcmd)
    print(f"Loading MSVC x64 environment from {vsdevcmd}")
    comspec = os.environ.get("COMSPEC", "cmd.exe")
    # Pass a raw command string so Python does not run list2cmdline() and escape
    # inner quotes as `\"`, which cmd.exe does not unescape.
    cmd = f'"{comspec}" /d /s /c "call "{vsdevcmd}" -arch=amd64 -host_arch=amd64 -no_logo 1>&2 && set"'
    output = subprocess.check_output(cmd, text=True)
    env = {}
    for line in output.splitlines():
        if "=" in line:
            key, value = line.split("=", 1)
            if key:
                env[key] = value
    if not has_msvc_tools(env):
        sys.exit("MSVC tools (cl.exe, ml64.exe, lib.exe) were not found after loading VsDevCmd.bat")
    return env


def generate_msvc_headers(version: str, source_dir: Path, build_dir: Path) -> Path:
    include_dir = build_dir / "include"
    include_dir.mkdir(parents=True, exist_ok=True)

    shutil.copy2(source_dir / "src" / "x86" / "ffitarget.h", include_dir / "ffitarget.h")

    ffi_h = (source_dir / "include" / "ffi.h.in").read_text()
    substitutions = {
        "@VERSION@": version,
        "@TARGET@": "X86_WIN64",
        "@HAVE_LONG_DOUBLE@": "0",
        "@HAVE_LONG_DOUBLE_VARIANT@": "0",
        "@FFI_EXEC_TRAMPOLINE_TABLE@": "0",
    }
    for placeholder, value in substitutions.items():
        ffi_h = ffi_h.replace(placeholder, value)

    unexpanded = re.findall(r"@[A-Za-z0-9_]+@", ffi_h)
    if unexpanded:
        sys.exit(f"Unexpanded placeholders in ffi.h: {sorted(set(unexpanded))}")

    # Consumers on Windows compile with _MSC_VER defined (e.g. clang -target x86_64-pc-windows-msvc)
    # and link static libffi.lib, so FFI_BUILDING must be defined to disable __declspec(dllimport).
    msc_guard = "#if defined _MSC_VER\n"
    if msc_guard not in ffi_h:
        sys.exit("Unexpected ffi.h.in layout: missing '#if defined _MSC_VER' guard")
    ffi_h = ffi_h.replace(msc_guard, "#define FFI_BUILDING\n\n" + msc_guard, 1)
    (include_dir / "ffi.h").write_text(ffi_h)

    (build_dir / "fficonfig.h").write_text(
        f"""#define HAVE_ALLOCA 1
#define HAVE_INTTYPES_H 1
#define HAVE_MEMCPY 1
#define HAVE_MEMORY_H 1
#define HAVE_STDINT_H 1
#define HAVE_STDLIB_H 1
#define HAVE_STRING_H 1
#define HAVE_SYS_STAT_H 1
#define HAVE_SYS_TYPES_H 1
#define PACKAGE "libffi"
#define PACKAGE_NAME "libffi"
#define PACKAGE_STRING "libffi {version}"
#define PACKAGE_TARNAME "libffi"
#define PACKAGE_VERSION "{version}"
#define SIZEOF_DOUBLE 8
#define SIZEOF_LONG_DOUBLE 8
#define SIZEOF_SIZE_T 8
#define STDC_HEADERS 1
#define VERSION "{version}"
#ifdef LIBFFI_ASM
#define FFI_HIDDEN(name)
#else
#define FFI_HIDDEN
#endif
"""
    )
    return include_dir


def build_and_install_msvc(version: str, source_dir: Path, distribution_dir: Path, explicit_vsdevcmd=None):
    if sys.platform != "win32":
        sys.exit("MSVC targets must be built on Windows")

    source_dir = Path(source_dir).resolve()
    distribution_dir = Path(distribution_dir).resolve()

    env = load_msvc_env(explicit_vsdevcmd)
    tools = resolve_msvc_tools(env)
    cl, ml64, lib = tools["cl.exe"], tools["ml64.exe"], tools["lib.exe"]
    if not all((cl, ml64, lib)):
        sys.exit("MSVC tools (cl.exe, ml64.exe, lib.exe) were not found in PATH")

    build_dir = source_dir / "build-msvc"
    include_dir = generate_msvc_headers(version, source_dir, build_dir)

    include_flags = [
        f"/I{build_dir}",
        f"/I{include_dir}",
        f"/I{source_dir / 'include'}",
        f"/I{source_dir / 'src' / 'x86'}",
    ]
    defines = ["/DFFI_BUILDING", "/DX86_WIN64"]

    objects = []
    for relative_src in MSVC_X64_C_SOURCES:
        src_path = source_dir / relative_src
        obj_path = build_dir / f"{src_path.stem}.obj"
        run(
            [cl, "/nologo", "/c", "/O2", "/MT", "/W3", *defines, *include_flags, f"/Fo{obj_path}", src_path],
            cwd=build_dir,
            env=env,
        )
        objects.append(obj_path)

    asm_src = source_dir / MSVC_X64_ASM_SOURCE
    asm_preprocessed = build_dir / f"{asm_src.stem}.asm"
    asm_obj = build_dir / f"{asm_src.stem}.obj"
    preprocess_cmd = [cl, "/nologo", "/EP", *defines, *include_flags, asm_src]
    print(f"+ {' '.join(map(str, preprocess_cmd))} > {asm_preprocessed}")
    with open(asm_preprocessed, "wb") as out_file:
        subprocess.run(list(map(str, preprocess_cmd)), cwd=build_dir, env=env, stdout=out_file, check=True)
    run([ml64, "/nologo", "/c", f"/Fo{asm_obj}", asm_preprocessed], cwd=build_dir, env=env)
    objects.append(asm_obj)

    lib_dir = distribution_dir / "lib"
    lib_dir.mkdir(parents=True, exist_ok=True)
    run([lib, "/nologo", f"/OUT:{lib_dir / 'libffi.lib'}", *objects], cwd=build_dir, env=env)

    dist_include_dir = distribution_dir / "include"
    dist_include_dir.mkdir(parents=True, exist_ok=True)
    shutil.copy2(include_dir / "ffi.h", dist_include_dir / "ffi.h")
    shutil.copy2(include_dir / "ffitarget.h", dist_include_dir / "ffitarget.h")


def sanity_check(target, distribution_dir: Path):
    is_msvc = target.get("toolchain") == "msvc"
    static_library = distribution_dir / "lib" / ("libffi.lib" if is_msvc else "libffi.a")
    ffi_header = distribution_dir / "include" / "ffi.h"
    ffitarget_header = distribution_dir / "include" / "ffitarget.h"
    for required in (static_library, ffi_header, ffitarget_header):
        if not required.is_file():
            sys.exit(f"Sanity check failed: {required} is missing")
    if is_msvc:
        if "#define FFI_BUILDING" not in ffi_header.read_text():
            sys.exit(f"Sanity check failed: {ffi_header} does not define FFI_BUILDING")
        if b"___chkstk_ms" in static_library.read_bytes():
            sys.exit(f"Sanity check failed: {static_library} references MinGW symbol ___chkstk_ms")


def create_archive(input_directory: Path, output_dir: Path, archive_type: str) -> Path:
    archive_base = output_dir / input_directory.name
    print(f"Creating archive {archive_base}.{archive_type} from {input_directory}")
    archive_format = {"tar.gz": "gztar", "zip": "zip"}.get(archive_type)
    if archive_format is None:
        sys.exit(f"Unsupported archive type: {archive_type}")
    shutil.make_archive(str(archive_base), archive_format, input_directory.parent, input_directory.name)
    return Path(str(archive_base) + f".{archive_type}")


def create_checksum_file(input_path: Path) -> Path:
    checksum = hashlib.sha256()
    with open(input_path, "rb") as input_contents:
        for chunk in iter(lambda: input_contents.read(4096), b""):
            checksum.update(chunk)
    checksum_path = Path(str(input_path) + ".sha256")
    checksum_path.write_text(checksum.hexdigest() + "\n")
    return checksum_path


def distribution_name(target, build_number: str) -> str:
    return f"libffi-{target['version']}-{target['arch']}-{target['os']}-{build_number}"


def build_distribution(target, args):
    work_dir = Path(args.work_dir) if args.work_dir else Path(tempfile.mkdtemp(prefix="libffi-build-"))
    work_dir.mkdir(parents=True, exist_ok=True)
    try:
        source = fetch_sources(target, work_dir)
        source_dir = work_dir / source["directory"]
        for hook in target.get("hooks", []):
            run_hook(hook, source_dir)
        distribution_dir = work_dir / distribution_name(target, args.build_number)
        if target.get("toolchain") == "msvc":
            build_and_install_msvc(target["version"], source_dir, distribution_dir, args.vsdevcmd)
        else:
            build_and_install_autotools(target, source_dir, distribution_dir)
        sanity_check(target, distribution_dir)
        if not args.no_pack:
            output_dir = Path(args.output_dir)
            output_dir.mkdir(parents=True, exist_ok=True)
            archive = create_archive(distribution_dir, output_dir, target.get("archive", "tar.gz"))
            checksum = create_checksum_file(archive)
            print(f"Created {archive} and {checksum}")
        else:
            print(f"libffi distribution is available at {distribution_dir}")
    finally:
        if not args.keep_work_dir and args.work_dir is None:
            print(f"Removing temporary directory: {work_dir}")
            shutil.rmtree(work_dir, ignore_errors=True)


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Build libffi distribution for Kotlin/Native")
    parser.add_argument("--target", type=str, default=None,
                        help="Target to build for (see --list-targets); detected from the host by default")
    parser.add_argument("--build-number", type=str, default="local",
                        help="Build number appended to the distribution name (e.g. TeamCity build number)")
    parser.add_argument("--list-targets", action="store_true",
                        help="List all supported targets and exit")
    parser.add_argument("--output-dir", type=str, default=".",
                        help="Where the distribution archive and its checksum will be placed")
    parser.add_argument("--work-dir", type=str, default=None,
                        help="Directory to build in (a temporary directory by default)")
    parser.add_argument("--keep-work-dir", action="store_true",
                        help="Do not remove the temporary working directory after the build")
    parser.add_argument("--no-pack", action="store_true",
                        help="Do not create the distribution archive and checksum")
    parser.add_argument("--vsdevcmd", type=str, default=None,
                        help="Path to Visual Studio VsDevCmd.bat (detected via vswhere on Windows by default)")
    return parser


def main():
    parser = build_parser()
    args = parser.parse_args()
    if args.list_targets:
        for target_name, target in TARGETS.items():
            dist = distribution_name(target, args.build_number)
            print(f"{target_name}: libffi {target['version']} -> {dist} ({target.get('archive', 'tar.gz')})")
        return
    target_name = args.target if args.target is not None else detect_host_target()
    target = TARGETS.get(target_name)
    if target is None:
        available = ", ".join(TARGETS)
        sys.exit(f"Unknown target: {target_name}. Available targets: {available}")
    dist = distribution_name(target, args.build_number)
    print(f"Building libffi {target['version']} for {target_name} as {dist}")
    build_distribution(target, args)


if __name__ == "__main__":
    main()
