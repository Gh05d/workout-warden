#!/bin/bash
# Release flow: bump the version, fetch the celebration clips, build the release APK,
# commit the version and push. Usage: ./version-update.sh patch|minor|major
# Commits only app/build.gradle.kts (anything else already staged is refused). If a step after
# the bump fails, the bump stays uncommitted: fix the cause and commit it, or
# `git checkout app/build.gradle.kts` before re-running (a re-run bumps again).
set -euo pipefail
cd "$(dirname "$0")"

if [ $# -ne 1 ]; then
  echo -e "\033[1;31m❌ Usage: ./version-update.sh [patch|minor|major]\033[0m"
  exit 1
fi

if ! git diff --cached --quiet; then
  echo -e "\033[1;31m❌ Something is already staged — commit or unstage it first.\033[0m"
  exit 1
fi

VERSION=$(python3 scripts/bump-version.py "$1")
trap 'echo -e "\033[1;31m❌ Failed after the version bump — app/build.gradle.kts is bumped but not committed.\033[0m"' ERR
echo -e "\033[1;34mℹ️  Version $VERSION\033[0m"

bash scripts/fetch-celebration-sounds.sh
./gradlew :app:testReleaseUnitTest :app:assembleRelease

git add app/build.gradle.kts
git commit -m "chore: release $VERSION"
git push

echo -e "\033[1;32m✅ $VERSION built: app/build/outputs/apk/release/app-release.apk\033[0m"
