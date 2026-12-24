#!/bin/bash
# Merges SimpMusic's newest app and core into this repository. Their app only points at a commit of core; we hold its files in core/.
#   scripts/merge-simpmusic.sh [app-commit core-commit]
# Stops at a real conflict: solve it, commit, and run it again.
set -e
cd "$(git rev-parse --show-toplevel)"
[ -z "$(git status --porcelain)" ] || { echo "Commit your changes first"; exit 1; }
APP=$1; CORE=$2
if [ -z "$APP" ]; then
  git fetch --no-tags https://github.com/maxrave-dev/SimpMusic dev; APP=$(git rev-parse FETCH_HEAD)
  CORE=$(git ls-tree "$APP" core | awk '{print $3}')
  git fetch --no-tags https://github.com/maxrave-dev/core "$CORE"
fi
done_with() { git merge-base --is-ancestor "$1" HEAD; }
if ! done_with "$APP"; then
  git merge --no-ff --no-commit "$APP" || true
  # The pointer to core lands beside our folder, as core~<commit>. We never want it.
  git ls-files -u | awk '$1 == "160000"' | cut -f2 | sort -u | while read -r pointer; do git rm -q --cached "$pointer"; rmdir "$pointer" 2>/dev/null || true; done
  git rm -q --cached --ignore-unmatch .gitmodules; rm -f .gitmodules
  [ -z "$(git ls-files -u)" ] || { echo "Solve these, then commit and run this again:"; git diff --name-only --diff-filter=U; exit 1; }
  git commit -qm "Merge SimpMusic ${APP:0:8}"
fi
if ! done_with "$CORE"; then
  git merge --no-ff --no-commit -Xsubtree=core "$CORE" || { echo "Solve these, then commit and run this again:"; git diff --name-only --diff-filter=U; exit 1; }
  git commit -qm "Merge SimpMusic's core ${CORE:0:8}"
fi
echo "Up to date with SimpMusic ${APP:0:8} and core ${CORE:0:8}"
