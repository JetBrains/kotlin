#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license

"""
Builds and installs a static libffi distribution for Windows x64 using MSVC
(`cl.exe`, `ml64.exe`, and `lib.exe`).

Used by `package.py` for targets with `"toolchain": "msvc"`, and can also be
invoked directly against an extracted libffi source directory:

    python3 toolchains/msvc.py --source-dir <src> --output-dir <dist> --version 3.3
"""

import argparse
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path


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
    cl = tools["cl.exe"]
    ml64 = tools["ml64.exe"]
    lib = tools["lib.exe"]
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


def sanity_check_msvc(distribution_dir: Path):
    distribution_dir = Path(distribution_dir)
    static_library = distribution_dir / "lib" / "libffi.lib"
    ffi_header = distribution_dir / "include" / "ffi.h"
    ffitarget_header = distribution_dir / "include" / "ffitarget.h"
    for required in (static_library, ffi_header, ffitarget_header):
        if not required.is_file():
            sys.exit(f"Sanity check failed: {required} is missing")
    if "#define FFI_BUILDING" not in ffi_header.read_text():
        sys.exit(f"Sanity check failed: {ffi_header} does not define FFI_BUILDING")
    if b"___chkstk_ms" in static_library.read_bytes():
        sys.exit(f"Sanity check failed: {static_library} references MinGW symbol ___chkstk_ms")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Build and install libffi for Windows x64 using MSVC")
    parser.add_argument("--source-dir", type=Path, required=True,
                        help="Path to the extracted libffi source directory")
    parser.add_argument("--output-dir", type=Path, required=True,
                        help="Destination directory where lib/ and include/ will be installed")
    parser.add_argument("--version", type=str, required=True,
                        help="libffi version string written into generated headers (e.g. 3.3)")
    parser.add_argument("--vsdevcmd", type=str, default=None,
                        help="Path to Visual Studio VsDevCmd.bat (detected via vswhere by default)")
    parser.add_argument("--skip-sanity-check", action="store_true",
                        help="Skip post-install sanity checks")
    return parser


def main():
    args = build_parser().parse_args()
    build_and_install_msvc(args.version, args.source_dir, args.output_dir, args.vsdevcmd)
    if not args.skip_sanity_check:
        sanity_check_msvc(args.output_dir)


if __name__ == "__main__":
    main()
