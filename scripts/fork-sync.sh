#!/usr/bin/env bash
# Builds a fork's dev branch again: TiviBro's newest main, the fork's own build files, then every branch listed in
# fork-branches.txt, each as one commit.  The push starts the test build (docs/FORK-BUILDS.md).
#   fork-sync.sh                 bring dev up to date
#   fork-sync.sh add NAME        put a branch in, and bring dev up to date
#   fork-sync.sh remove NAME     take a branch out, and bring dev up to date
# Made fresh every time rather than merged into, so a branch that was rebased or taken into TiviBro leaves nothing
# behind.  Works in a folder of its own: the branch you are on and your unsaved changes aren't touched.  A branch that
# doesn't merge cleanly is left out and named at the end.  Needs nothing from the checkout, so it can be piped to bash.
set -euo pipefail

FILES="fork-branches.txt .github/workflows/fork-build.yml .github/workflows/fork-main.yml docs/FORK-BUILDS.md docs/pr-screenshots scripts/fork-stamp.js scripts/fork-sync.sh tests/unit/fork-stamp.test.js"
UPSTREAM="${TIVIBRO_UPSTREAM:-https://github.com/ohmybahgosh/TiviBro.git}"

# Stops when dev holds work that isn't a listed branch or one of the fork's files: making dev again would lose it.
check_strays() {
  local c
  for c in $(git rev-list --first-parent "$OLD" --not "$BASE"); do
    case "$(git log -1 --format=%s "$c")" in "Test branch: "*) continue;; esac
    # shellcheck disable=SC2086
    if [ "$(git rev-list --parents -n 1 "$c" | wc -w)" -gt 2 ] || [ -n "$(git diff --name-only "$c^" "$c" -- . $(printf ':(exclude)%s ' $FILES))" ]; then
      echo "dev has a commit made on it directly, which this would lose:  $(git log -1 --format='%h %s' "$c")" >&2
      echo "Move it to a branch of its own, add that branch, and take the commit off dev." >&2
      exit 1
    fi
  done
}

# Changes the list of branches in the new dev: add NAME or remove NAME.
edit_list() {
  [ -n "$2" ] || { echo "Which branch?  fork-sync.sh $1 NAME" >&2; exit 1; }
  if [ "$1" = add ]; then
    git rev-parse -q --verify "refs/remotes/origin/$2" >/dev/null || { echo "$2 isn't on your fork: push it first" >&2; exit 1; }
    grep -qxF -- "$2" fork-branches.txt || echo "$2" >> fork-branches.txt
  else
    grep -vxF -- "$2" fork-branches.txt > "$TMP/list" || true
    cp "$TMP/list" fork-branches.txt
  fi
}

# Puts one listed branch in as a single commit, with its own commits' names in the message, or says why it was left out.
# Both sides' lines are kept in the changelog, where every branch adds its own at the same place.
merge_branch() {
  local ref="refs/remotes/origin/$1"
  git rev-parse -q --verify "$ref" >/dev/null || { LEFT="$LEFT\n  $1: no longer on your fork"; return; }
  git cherry HEAD "$ref" | grep -q '^+' || { LEFT="$LEFT\n  $1: everything in it is in TiviBro already"; return; }
  if git -c core.attributesFile="$TMP/attributes" merge -q --squash "$ref" >"$TMP/out" 2>&1; then
    git diff --cached --quiet && { LEFT="$LEFT\n  $1: everything in it is in TiviBro already"; return; }
    git commit -q -m "Test branch: $1 ($(git rev-parse --short "$ref"))" -m "$(git log --no-merges --format='- %s' "$BASE..$ref")"
    echo "  $1"
  else
    LEFT="$LEFT\n  $1: doesn't merge cleanly ($(git diff --name-only --diff-filter=U | paste -sd' ')).  Rebase it on TiviBro's main."
    git reset -q --hard          # a squash has no merge to abort
  fi
}

# The whole run, in a temporary worktree.
main() {
  case "${1:-}" in ''|add|remove) ;; *) echo "usage: fork-sync.sh [add NAME | remove NAME]" >&2; exit 1;; esac
  git fetch -q --prune origin '+refs/heads/*:refs/remotes/origin/*'
  git fetch -q "$UPSTREAM" main
  BASE="$(git rev-parse FETCH_HEAD)"; OLD="$(git rev-parse refs/remotes/origin/dev)"; LEFT=""
  check_strays
  TMP="$(mktemp -d)"; trap 'cd /; git --git-dir="$GITDIR" worktree remove --force "$TMP/dev" 2>/dev/null; rm -rf "$TMP"' EXIT
  GITDIR="$(cd "$(git rev-parse --git-common-dir)" && pwd)"
  echo "CHANGELOG.md merge=union" > "$TMP/attributes"
  git worktree add -q --detach "$TMP/dev" "$BASE"
  cd "$TMP/dev"
  # shellcheck disable=SC2086
  git checkout -q "$OLD" -- $FILES
  [ -z "${1:-}" ] || edit_list "$1" "${2:-}"
  git add -A && git commit -q -m "Fork test build files"
  echo "dev: TiviBro main at $(git log -1 --format='%h (%s)' "$BASE"), with"
  while read -r b; do merge_branch "$b"; done < <(grep -vE '^[[:space:]]*(#|$)' fork-branches.txt)
  [ -z "$LEFT" ] || printf "Left out:$LEFT\n"
  if git diff --quiet "$OLD" HEAD; then echo "Nothing new: dev stays as it is."; return; fi
  git push -q --force-with-lease="dev:$OLD" origin HEAD:refs/heads/dev
  echo "Pushed.  The test build has started."
}
main "$@"
