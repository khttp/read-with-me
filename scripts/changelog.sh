#!/usr/bin/env bash
# Prints the changelog for commits since the last tag. Extra arguments go to git-cliff.
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."

if command -v git-cliff >/dev/null 2>&1; then
    CLIFF=(git-cliff)
else
    CLIFF=(npx --yes git-cliff@2)
fi
if [[ $# -eq 0 ]]; then
    set -- --unreleased --strip header
fi
"${CLIFF[@]}" --config cliff.toml "$@"
