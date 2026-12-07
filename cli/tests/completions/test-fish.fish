#!/usr/bin/env fish
# Checks that the fish completion script completes caupain options and their values.
#
# Usage: fish --no-config test-fish.fish <completion-script>
#    or: XDG_CONFIG_HOME="$(mktemp -d)" fish test-fish.fish
# Without argument, the completion installed on the system is autoloaded from
# $fish_complete_path, as it is in an interactive shell. Don't use --no-config in
# that case: it also skips fish's own config.fish, which sets $fish_complete_path.

if set -q argv[1]
    source $argv[1]; or exit 1
end

set -g failures 0

# Usage: check <expected candidate> <command line>
function check -a expected line
    # Candidates are printed as "<candidate>\t<description>"
    set -l candidates (complete -C "$line" | string replace -r '\t.*' '')
    if contains -- $expected $candidates
        echo "OK: '$line' completes to '$expected'"
    else
        echo "FAIL: '$line' doesn't complete to '$expected' (got: $candidates)" >&2
        set failures (math $failures + 1)
    end
end

check --output-type 'caupain --output-t'
check html 'caupain --output-type '
check rc 'caupain --gradle-stability-level r'

test $failures -eq 0
