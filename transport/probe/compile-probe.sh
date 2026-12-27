#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# The probe now lives in the app module and is verified by the AGP build.
# Kept as a pointer; use: ./gradlew :app:assembleDebug
set -eu
cd "$(dirname "$0")/../.."
./gradlew :app:assembleDebug --console=plain 2>&1 | tail -3
