#!/usr/bin/env bash
# Runs the completion tests of every shell against the scripts in cli/completions.
# Needs bash, zsh, fish and pwsh to be installed.

set -u

tests_dir=$(cd "$(dirname "$0")" && pwd)
completions_dir=$(cd "$tests_dir/../../completions" && pwd)

# PowerShell only uses native completers for commands it can find, so put a stub caupain on the path
stub_dir=$(mktemp -d)
trap 'rm -rf "$stub_dir"' EXIT
printf '#!/bin/sh\n' >"$stub_dir/caupain"
chmod +x "$stub_dir/caupain"
export PATH="$stub_dir:$PATH"

status=0
run() {
  local shell=$1
  shift
  echo "== $shell"
  if ! command -v "$1" >/dev/null; then
    echo "FAIL: $1 is not installed" >&2
    status=1
    return
  fi
  "$@" || status=1
}

run bash bash "$tests_dir/test-bash.sh" "$completions_dir/bash-completion.sh"
run zsh zsh "$tests_dir/test-zsh.zsh" "$completions_dir/zsh-completion.sh"
run fish fish --no-config "$tests_dir/test-fish.fish" "$completions_dir/fish-completion.sh"
run PowerShell pwsh -NoProfile -File "$tests_dir/test-powershell.ps1" -Script "$completions_dir/powershell-completion.ps1"

exit $status
