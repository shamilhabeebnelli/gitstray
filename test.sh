#!/bin/sh
# Raw pass/fail tests: sh test.sh   (needs java 11+ and git)
cd "$(dirname "$0")" || exit 2
HERE=$(pwd); fail=0
ck() { if [ "$2" = "$3" ]; then echo "PASS $1"; else echo "FAIL $1: expected [$2] got [$3]"; fail=1; fi; }
G="java $HERE/Gitstray.java"
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@t GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@t
mkdir -p "$W/s"
# each repo is a clone of its own bare origin, pushed once
mk() {
  git init -q --bare "$W/o/$1.git"
  git clone -q "$W/o/$1.git" "$W/s/$1" 2>/dev/null
  ( cd "$W/s/$1" && git checkout -q -b main && echo a > a && git add a && git commit -q -m one && git push -q origin main )
}
mk clean
mk dirty;     ( cd "$W/s/dirty" && echo b >> a )
mk untracked; ( cd "$W/s/untracked" && echo n > new )
mk unpushed;  ( cd "$W/s/unpushed" && git checkout -q -b feat && echo c > c && git add c && git commit -q -m two )
mk stashed;   ( cd "$W/s/stashed" && echo z >> a && git stash -q )
git init -q -b main "$W/s/noremote"; ( cd "$W/s/noremote" && echo a > a && git add a && git commit -q -m one )
mkdir -p "$W/s/a/b/c/d/e"; git init -q -b main "$W/s/a/b/c/d/e/deep"

out=$($G --json "$W/s" 2>/dev/null); rc=$?
ck rc-stray 1 $rc
ck scanned 6 "$(echo "$out" | sed 's/.*"repos_scanned":\([0-9]*\).*/\1/')"
ck stray-count 5 "$(echo "$out" | sed 's/.*"stray":\([0-9]*\),"repos".*/\1/')"
ck clean-not-listed 0 "$(echo "$out" | grep -o '/s/clean"' | wc -l | tr -d ' ')"
ck dirty-found 1 "$(echo "$out" | grep -c '1 uncommitted file')"
ck untracked-found 1 "$(echo "$out" | grep -c '1 untracked file')"
ck unpushed-branch 1 "$(echo "$out" | grep -c 'feat (1)')"
ck noremote 1 "$(echo "$out" | grep -c 'no remote: every commit')"
ck stash 1 "$(echo "$out" | grep -c '1 stash')"
ck deep-skipped-by-default 0 "$(echo "$out" | grep -c 'deep')"
out=$($G --depth 6 --json "$W/s" 2>/dev/null); ck depth6-scanned 7 "$(echo "$out" | sed 's/.*"repos_scanned":\([0-9]*\).*/\1/')"; ck depth6-finds-deep 1 "$(echo "$out" | grep -c 'no remote, no commits')"
out=$($G --all "$W/s" 2>/dev/null); ck all-lists-clean 1 "$(echo "$out" | grep -c '/s/clean')"
$G "$W/s/clean" >/dev/null 2>&1; ck clean-rc 0 $?
$G --bogus >/dev/null 2>&1; ck bad-opt-rc 2 $?
$G /nonexistent >/dev/null 2>&1; ck missing-dir-rc 2 $?
$G --depth x >/dev/null 2>&1; ck bad-depth-rc 2 $?
[ $fail = 0 ] && echo "ALL PASS" || echo "SOME FAILED"
exit $fail
