#!/bin/sh

# Pre-build hook: Apple Silicon support for libffi 3.3. Based on:
# * https://github.com/libffi/libffi/pull/565
# * https://github.com/libffi/libffi/pull/621
# * https://github.com/libffi/libffi/pull/857

set -eu

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

patch -p1 -i "$SCRIPT_DIR/../patches/libffi-3.3-macos-arm64.patch"
patch -p1 -i "$SCRIPT_DIR/../patches/libffi-3.3-macos-arm64-cfi.patch"

# Regenerate `configure` and autotools scripts from the patched `configure.ac`
# so Apple Silicon and macOS 11+ are recognized.
autoreconf -f -i
