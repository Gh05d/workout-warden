#!/usr/bin/env bash
# Downloads the celebration clips (効果音ラボ) into the Kotlin app's res/raw/. They must NOT
# be committed: the licence allows embedding them in an app but forbids redistributing the
# files, and this repo is public (.gitignore excludes res/raw/cel_*). Without them the app
# still builds — celebrations are silent. Run before a release build.
# Until the Phase 6 cutover the RN app keeps its own copy (scripts/); CuesTest keeps both
# manifests identical.
set -euo pipefail
cd "$(dirname "$0")/.."
DEST=app/src/main/res/raw
MANIFEST=scripts/celebration-sounds.txt
mkdir -p "$DEST"
fail=0
while read -r name url; do
  [[ -z "${name:-}" || "$name" == \#* ]] && continue
  out="$DEST/$name.mp3"
  [[ -s "$out" ]] && continue
  if curl -fsSL --retry 2 -m 30 -e https://soundeffect-lab.info/ -o "$out.tmp" "$url"; then
    mv "$out.tmp" "$out"
    echo "fetched $name"
  else
    rm -f "$out.tmp"
    echo "FAILED $name ($url)" >&2
    fail=1
  fi
done < "$MANIFEST"
exit $fail
