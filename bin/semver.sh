#!/bin/sh
# The version of this checkout, MAJOR.MINOR.PATCH+COMMIT, from its commit messages (CLAUDE.md,
# "Versions"). Walking forward along main from 0.0.0, a commit whose message says #major makes
# it (M+1).0.0, one that says #minor M.(m+1).0, any other M.m.(p+1). The commit that started
# versioning says #major, so it is 1.0.0 and the history before it 0.0.N. COMMIT is the
# abbreviated id, -dirty when the tree has changes.
#
#   bin/semver.sh                 prints the version
#   bin/semver.sh FILE            writes semver=<version> to FILE (the build's filter, pom.xml)
#
# Fails, and says why, outside a git checkout or in a shallow clone (its count would be wrong).
set -eu
cd "$(dirname "$0")/.."

if ! git rev-parse --git-dir >/dev/null 2>&1; then
  echo "semver.sh: not a git checkout ($(pwd)); the version is counted from git log" >&2
  exit 1
fi
if [ "$(git rev-parse --is-shallow-repository)" = true ]; then
  echo "semver.sh: a shallow clone; the version needs the whole history (git fetch --unshallow)" >&2
  exit 1
fi

core=$(git log --first-parent --reverse --format='%B%x1e' | awk '
  BEGIN { RS = "\036"; M = 0; m = 0; p = -1 }
  /^[ \t\r\n]*$/ { next }
  /#major([^A-Za-z0-9_]|$)/ { M++; m = 0; p = 0; next }
  /#minor([^A-Za-z0-9_]|$)/ { m++; p = 0; next }
  { p++ }
  END { if (p < 0) p = 0; printf "%d.%d.%d", M, m, p }')

commit=$(git rev-parse --short=7 HEAD)
if git diff --quiet HEAD -- 2>/dev/null; then dirty=""; else dirty="-dirty"; fi
version="$core+$commit$dirty"

if [ $# -ge 1 ]; then
  mkdir -p "$(dirname "$1")"
  printf 'semver=%s\n' "$version" > "$1"
else
  printf '%s\n' "$version"
fi
