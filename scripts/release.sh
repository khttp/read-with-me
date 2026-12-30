#!/usr/bin/env bash
# Prepares a release: bumps the version, updates CHANGELOG.md, commits, and tags. Does not push.
# Usage: scripts/release.sh 0.4.0
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

version="${1:-}"
if [[ ! "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    echo "Usage: scripts/release.sh MAJOR.MINOR.PATCH" >&2
    exit 1
fi
if [[ -n "$(git status --porcelain)" ]]; then
    echo "Commit or stash your changes first." >&2
    exit 1
fi
if git rev-parse -q --verify "refs/tags/v$version" >/dev/null; then
    echo "Tag v$version already exists." >&2
    exit 1
fi

toml=gradle/libs.versions.toml
code="$(sed -n 's/^appVersionCode = "\(.*\)"/\1/p' "$toml")"
# Changelog first: if it fails, no version has changed.
scripts/changelog.sh --unreleased --tag "v$version" --prepend CHANGELOG.md
# Hand-written notes under "## Unreleased" become part of the new version's section.
sed -i.bak '/^## Unreleased$/d' CHANGELOG.md
rm CHANGELOG.md.bak
sed -i.bak -e "s/^appVersionName = .*/appVersionName = \"$version\"/" \
    -e "s/^appVersionCode = .*/appVersionCode = \"$((code + 1))\"/" "$toml"
rm "$toml.bak"

git add CHANGELOG.md "$toml"
git commit -m "chore(release): v$version"
git tag -a "v$version" -m "Musamer v$version"
echo "Ready. Review the commit, then run: git push --follow-tags"
