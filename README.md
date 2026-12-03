# gitstray

<img src="logo.svg" width="96" alt="gitstray logo">

Before you wipe a laptop or reinstall: which of your git repos hold work that exists only on this machine?

One Java file. No build, no dependencies, needs Java 11+ and git.

```
$ java Gitstray.java ~/code
/home/me/code/notes
  - 2 uncommitted files
  - no remote: every commit exists only here
/home/me/code/api
  - 3 commits on no remote: feat-login (3)
  - 1 stash
2 of 14 repos hold work that exists only here
```

## What counts as stray

- uncommitted or untracked files
- commits reachable from a local branch but from no remote-tracking branch (listed per branch)
- a repo with no remote at all
- stashes

A repo with none of these is not listed (use `--all` to list it as ok).

## Usage

```
java Gitstray.java [--depth N] [--json] [--all] [DIR...]
```

- `DIR` one or more folders to scan. Default: current folder.
- `--depth N` how many folder levels to search for repos. Default 3. Once a repo is found, its inside is not searched. Hidden folders and `node_modules` are skipped.
- `--json` machine-readable output.
- Exit code: 0 nothing stray, 1 stray work found, 2 usage error.

It is read-only: it runs `git status`, `git remote`, `git rev-list`, `git for-each-ref` and `git stash list`, and never fetches, pushes or edits anything.

## Limits

- It compares against your last fetched remote-tracking branches. It does not fetch, so a commit someone else already pushed from another clone still counts as "no remote" until you `git fetch`. It can also say a commit is safe when the remote has since lost it.
- Ignored files (`.gitignore`) are not reported. Submodules and worktrees are not inspected separately.
- Having a remote is not the same as having a backup: it only shows the commit reached some remote.
- Tested with git on Linux only.

## Alternatives

[multi-git-status (mgitstatus)](https://github.com/fboender/multi-git-status), [git-statuses](https://github.com/bircni/git-statuses), [reposcan](https://reposcan.mabd.dev/). They do the same kind of scan with more options. gitstray is for a single drop-in file with a "would I lose this?" answer, in Java.

## Test

```
sh test.sh
```

Licensed under the GNU Lesser General Public License v3.0 or later (see [COPYING](COPYING) for GPL-3.0 and [COPYING.lesser](COPYING.lesser) for LGPL-3.0). Copyright (c) 2026 shamilhabeebnelli.
