#!/usr/bin/env zsh
# Checks that the zsh completion script completes caupain options and their values.
#
# Usage: test-zsh.zsh [completion-script]
# With an argument, the script is tested both when sourced and when autoloaded from $fpath under
# the name _caupain. Without argument, the completion installed on the system is autoloaded from
# the default $fpath, as it is in an interactive shell.
#
# zsh only completes from its line editor, so the completion is triggered by pressing tab in an
# interactive zsh running in a pseudo-terminal, which prints the candidates it gets.

zmodload zsh/zpty || exit 1

typeset -g work_dir=$(mktemp -d)
trap 'rm -rf $work_dir' EXIT

typeset -gi failures=0

# Usage: complete_line <setup> <line>
# Prints the candidates offered when pressing tab at the end of <line>, one per line
complete_line() {
  local setup=$1 line=$2 output
  zpty -d test 2>/dev/null
  zpty test zsh -f -i
  zpty -w test "PS1='' PS2=''; unsetopt zle_bracketed_paste; setopt no_beep"
  zpty -w test "$setup"
  # Record every candidate added to the completion list, then exit after the first completion so
  # the command line is never run. Markers are split so that the echo of these commands doesn't
  # match them
  zpty -w test '
compadd() {
  if [[ ${@[(I)-[OAD]*]} -gt 0 ]]; then builtin compadd "$@"; return; fi
  local -a hits
  builtin compadd -A hits "$@"
  local hit
  for hit in $hits; do print -r -- "CANDI""DATE:$hit"; done
  builtin compadd "$@"
}
end_of_completion() { print -r -- "END_OF_""COMPLETION"; exit }
comppostfuncs=(end_of_completion)
bindkey "^I" complete-word
print -r -- REA""DY'
  zpty -r test output '*READY*' || return 1
  zpty -n -w test "$line"$'\t'
  # Blocks until the completion is done
  zpty -r test output '*END_OF_COMPLETION*' || return 1
  zpty -d test
  # The first candidate can be printed on the same line as the command line
  print -r -- ${(F)${(M)${(f)output//$'\r'/}:#*CANDIDATE:*}##*CANDIDATE:}
}

# Usage: check <mode> <setup> <expected candidate> <line>
check() {
  local mode=$1 setup=$2 expected=$3 line=$4
  local -a candidates=(${(f)"$(complete_line "$setup" "$line")"})
  if (( ${candidates[(Ie)$expected]} )); then
    print -r -- "OK ($mode): '$line' completes to '$expected'"
  else
    print -ru2 -- "FAIL ($mode): '$line' doesn't complete to '$expected' (got: $candidates)"
    (( failures++ ))
  fi
}

check_all() {
  local mode=$1 setup=$2
  check $mode $setup --output-type 'caupain --output-t'
  check $mode $setup html 'caupain --output-type '
  check $mode $setup rc 'caupain --gradle-stability-level r'
}

compinit_setup="autoload -Uz compinit && compinit -u -d $work_dir/zcompdump"

if (( $# > 0 )); then
  script=${1:A}
  check_all sourced "$compinit_setup; source ${(q)script}"
  mkdir -p $work_dir/functions
  cp $script $work_dir/functions/_caupain
  check_all autoloaded "fpath=($work_dir/functions \$fpath); $compinit_setup"
else
  check_all installed $compinit_setup
fi

exit $(( failures > 0 ))
