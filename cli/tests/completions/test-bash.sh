#!/usr/bin/env bash
# Checks that the bash completion script completes caupain options and their values.
#
# Usage: test-bash.sh [completion-script]
# Without argument, the completion installed on the system is loaded through bash-completion, as it
# is in an interactive shell.

set -u

if [[ $# -gt 0 ]]; then
  # shellcheck disable=SC1090
  source "$1"
else
  # shellcheck disable=SC1091
  source /usr/share/bash-completion/bash_completion
  if declare -F _comp_load >/dev/null; then
    _comp_load caupain
  else
    __load_completion caupain
  fi
fi

completion_function=$(complete -p caupain 2>/dev/null | sed -n 's/.*-F \([^ ]*\).*/\1/p')
if [[ -z $completion_function ]]; then
  echo "FAIL: no completion registered for caupain" >&2
  exit 1
fi

failures=0

# Usage: check <expected candidate> <words...>
# The last word is the one being completed
check() {
  local expected=$1
  shift
  COMP_WORDS=("$@")
  COMP_CWORD=$((${#COMP_WORDS[@]} - 1))
  COMP_LINE="${COMP_WORDS[*]}"
  COMP_POINT=${#COMP_LINE}
  COMPREPLY=()
  "$completion_function" caupain "${COMP_WORDS[COMP_CWORD]}" "${COMP_WORDS[COMP_CWORD - 1]}"
  local candidate
  for candidate in "${COMPREPLY[@]}"; do
    if [[ $candidate == "$expected" ]]; then
      echo "OK: '${COMP_LINE}' completes to '$expected'"
      return
    fi
  done
  echo "FAIL: '${COMP_LINE}' doesn't complete to '$expected' (got: ${COMPREPLY[*]})" >&2
  failures=$((failures + 1))
}

check --output-type caupain --output-t
check html caupain --output-type ''
check rc caupain --gradle-stability-level r

exit $((failures > 0))
