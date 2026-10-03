#!/bin/bash
# Release flow: bump the version, fetch the celebration clips, build the release APK,
# commit the version and push. Usage: ./version-update.sh patch|minor|major
set -euo pipefail
cd "$(dirname "$0")"

if [ $# -ne 1 ]; then
  echo -e "\033[1;31m❌ Usage: ./version-update.sh [patch|minor|major]\033[0m"
  exit 1
fi

VERSION=$(python3 scripts/bump-version.py "$1")
echo -e "\033[1;34mℹ️  Version $VERSION\033[0m"

bash scripts/fetch-celebration-sounds.sh
./gradlew :app:testReleaseUnitTest :app:assembleRelease

git add app/build.gradle.kts
git commit -m "chore: release $VERSION"
git push

echo -e "\033[1;32m✅ $VERSION built: app/build/outputs/apk/release/app-release.apk\033[0m"
