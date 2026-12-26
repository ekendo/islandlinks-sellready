#!/usr/bin/env bash
set -euo pipefail

sdk="${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
manager="$sdk/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$manager" ]]; then
    tools_dir="$(mktemp -d)"
    trap 'rm -rf "$tools_dir"' EXIT
    curl -fsSL --retry 3 https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip -o "$tools_dir/sdk.zip"
    sha256sum "$tools_dir/sdk.zip"
    unzip -q "$tools_dir/sdk.zip" -d "$tools_dir"
    manager="$tools_dir/cmdline-tools/bin/sdkmanager"
fi

# sdkmanager closes stdin once all prompts have been handled.
set +o pipefail
yes | "$manager" --sdk_root="$sdk" --licenses >/dev/null
set -o pipefail
"$manager" --sdk_root="$sdk" 'platforms;android-35' 'build-tools;35.0.0' platform-tools
cat "$sdk/platforms/android-35/source.properties" "$sdk/build-tools/35.0.0/source.properties"
