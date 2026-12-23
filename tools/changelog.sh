#!/bin/sh
# Writes the app's "What's new" list from git history: one block per release, newest first.
#   tools/changelog.sh [version being built]
# Needs the whole history and its tags (releases are tagged v0.x.y).
set -eu
cd "$(dirname "$0")/.."
out=app/src/main/res/raw/changelog.txt
block() { # version, range or commit
    lines=$(git log --pretty=%s "$2" | grep -vE '^(Merge |Pictures only)' | sed 's/^/- /' || true)
    [ -n "$lines" ] || return 0
    day=$(TZ=Asia/Kolkata git log -1 --date=format-local:%Y-%m-%d --pretty=%cd "${2##*..}")
    printf '# %s %s\n%s\n' "$1" "$day" "$lines"
}
tags=$(git tag -l 'v0.*' --merged HEAD | sort -V)
list=""
prev=""
for tag in $tags; do
    range=$tag
    [ -n "$prev" ] && range="$prev..$tag"
    text=$(block "${tag#v}" "$range")
    [ -n "$text" ] && list="$text
$list"
    prev=$tag
done
if [ -n "${1:-}" ]; then
    range=HEAD
    [ -n "$prev" ] && range="$prev..HEAD"
    text=$(block "$1" "$range")
    [ -n "$text" ] && list="$text
$list"
fi
printf '%s' "$list" > "$out"
