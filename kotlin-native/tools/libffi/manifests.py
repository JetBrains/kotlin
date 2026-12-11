#!/usr/bin/env python3
#
# Copyright 2010-2026 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license

SOURCES = {
    "3.2.1": {
        "url": "https://github.com/libffi/libffi/archive/refs/tags/v3.2.1.tar.gz",
        "directory": "libffi-3.2.1",
    },
    "3.3": {
        "url": "https://github.com/libffi/libffi/releases/download/v3.3/libffi-3.3.tar.gz",
        "directory": "libffi-3.3",
    },
}

TARGETS = {
    "macos-arm64": {
        "version": "3.3",
        "arch": "aarch64",
        "os": "macos",
        "hooks": ["hooks/macos-arm64-support.sh"],
    },
    "linux-x86-64": {
        "version": "3.2.1",
        "arch": "x86_64",
        "os": "linux",
        "hooks": [],
    },
    "linux-arm64": {
        "version": "3.2.1",
        "arch": "aarch64",
        "os": "linux",
        "hooks": [],
    },
    "mingw-x64": {
        "version": "3.3",
        "arch": "x86_64",
        "os": "windows",
        "hooks": [],
        "configure_host": "x86_64-w64-mingw32",
        "archive": "zip",
    },
}
