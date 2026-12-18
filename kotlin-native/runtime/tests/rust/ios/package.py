#!/usr/bin/env python3
#  Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
#  Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.

"""Build one host for all selected frameworks and sign for a physical device."""

import argparse
import hashlib
# This standalone driver uses Python 3, even in projects configured for Python 2.
# noinspection PyCompatibility
from pathlib import Path
import plistlib
import shutil
import subprocess
import tempfile


def run(*args):
    subprocess.run(args, check=True)


def output(*args):
    return subprocess.check_output(args)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("build", type=Path, help="directory containing cpp and rust subdirectories")
    parser.add_argument("profile", type=Path, help="development .mobileprovision for a dedicated benchmark ID")
    parser.add_argument("--prior", action="store_true", help="also sign the baseline Rust framework in prior/")
    args = parser.parse_args()
    build = args.build.resolve()
    profile = plistlib.loads(output("security", "cms", "-D", "-i", args.profile))
    entitlements = profile["Entitlements"]
    app_id = entitlements["application-identifier"]
    bundle = app_id.split(".", 1)[1]
    if "*" in app_id or not entitlements.get("get-task-allow") or not profile.get("ProvisionedDevices"):
        parser.error("Use a dedicated iOS development provisioning profile with an explicit bundle identifier.")
    identities = output("security", "find-identity", "-v", "-p", "codesigning").decode()
    candidates = [hashlib.sha1(cert).hexdigest().upper() for cert in profile["DeveloperCertificates"]]
    signer = next((cert for cert in candidates if cert in identities), None)
    if not signer:
        parser.error("The profile has no matching codesigning identity in the local keychain.")
    sdk = output("xcrun", "--sdk", "iphoneos", "--show-sdk-path").decode().strip()
    version = output("xcrun", "--sdk", "iphoneos", "--show-sdk-version").decode().strip()
    info = {
        "CFBundleIdentifier": bundle,
        "CFBundleDisplayName": "Kotlin Bench",
        "CFBundleName": "RuntimeBench",
        "CFBundleExecutable": "RuntimeBench",
        "CFBundlePackageType": "APPL",
        "CFBundleInfoDictionaryVersion": "6.0",
        "CFBundleShortVersionString": "1.0",
        "CFBundleVersion": "1",
        "CFBundleSupportedPlatforms": ["iPhoneOS"],
        "DTPlatformName": "iphoneos",
        "DTPlatformVersion": version,
        "DTSDKName": "iphoneos" + version,
        "LSRequiresIPhoneOS": True,
        "MinimumOSVersion": "16.0",
        "UIDeviceFamily": [1],
        "UIRequiredDeviceCapabilities": ["arm64"],
        "UILaunchScreen": {},
        "UISupportedInterfaceOrientations": ["UIInterfaceOrientationPortrait"],
        "CADisableMinimumFrameDurationOnPhone": True,
        "UIApplicationSceneManifest": {
            "UIApplicationSupportsMultipleScenes": False,
            "UISceneConfigurations": {
                "UIWindowSceneSessionRoleApplication": [{"UISceneDelegateClassName": "Run"}]
            },
        },
    }
    # Keep only application identity. No app groups, keychain groups or debugger entitlement.
    with tempfile.TemporaryDirectory() as work:
        rights = Path(work) / "entitlements.plist"
        rights.write_bytes(plistlib.dumps({
            "application-identifier": app_id,
            "com.apple.developer.team-identifier": profile["TeamIdentifier"][0],
        }))
        host = Path(work) / "RuntimeBench"
        run("xcrun", "clang", "-target", "arm64-apple-ios16.0", "-isysroot", sdk,
            "-O3", "-Wall", "-Werror", "-fobjc-arc", "-F", build / "cpp",
            "-framework", "UIKit", "-framework", "Foundation", "-framework", "QuartzCore",
            "-framework", "Mobile", "-Wl,-rpath,@executable_path/Frameworks",
            Path(__file__).with_name("main.m"), "-o", host)
        variants = ("cpp", "prior", "rust") if args.prior else ("cpp", "rust")
        for runtime in variants:
            base = build / runtime
            app = base / "RuntimeBench.app"
            source = base / "Mobile.framework"
            framework = app / "Frameworks" / source.name
            app.mkdir(exist_ok=True)
            (app / "Info.plist").write_bytes(plistlib.dumps(info))
            shutil.copyfile(args.profile, app / "embedded.mobileprovision")
            shutil.copy2(host, app / "RuntimeBench")
            shutil.copytree(source, framework, dirs_exist_ok=True, ignore=shutil.ignore_patterns("Headers", "Modules"))
            run("codesign", "--force", "--sign", signer, "--timestamp=none", framework)
            run("codesign", "--force", "--sign", signer, "--timestamp=none", "--entitlements", rights, app)
            run("codesign", "--verify", "--deep", "--strict", app)
            print(runtime, "framework bytes", (framework / "Mobile").stat().st_size)


if __name__ == "__main__":
    main()
