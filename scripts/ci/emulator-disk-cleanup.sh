#!/usr/bin/env bash
#
# Frees disk on a GitHub-hosted runner so an emulator's userdata image fits.
# This mirrors the cleanup step in .github/workflows/build.yml's migration job:
# the runner image leaves about 7 GB free and an emulator process needs roughly
# 1.2x its userdata size before adb sees the device.
#
# Only unused preinstalled toolchains are removed. Do not remove the X11 or
# graphics libraries: the headless emulator still links libX11.
set -euo pipefail

echo "Disk before cleanup:"
df -h /
sudo rm -rf \
  /usr/share/dotnet \
  /usr/local/share/powershell \
  /usr/local/share/chromium \
  /usr/local/share/boost \
  /opt/ghc \
  /usr/local/.ghcup \
  /usr/share/swift \
  /opt/hostedtoolcache/CodeQL \
  /opt/hostedtoolcache/go \
  /opt/hostedtoolcache/Python \
  /usr/local/lib/android/sdk/ndk
sudo apt-get clean
echo "Disk after cleanup:"
df -h /
