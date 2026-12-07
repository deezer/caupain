# Checks that the PowerShell completion script completes caupain options and their values.
#
# Usage: pwsh -NoProfile -File test-powershell.ps1 [-Script <completion-script>]
# Without script, the one installed by the Chocolatey package is loaded, as documented in the
# README.

param(
    [string]$Script = "$env:ChocolateyInstall\lib\caupain\tools\completions\caupain.ps1"
)

$ErrorActionPreference = 'Stop'

. $Script

$failures = 0

function Test-Completion([string]$Expected, [string]$Line) {
    $candidates = @((TabExpansion2 -inputScript $Line -cursorColumn $Line.Length).CompletionMatches.CompletionText)
    if ($candidates -ccontains $Expected) {
        Write-Output "OK: '$Line' completes to '$Expected'"
    } else {
        Write-Output "FAIL: '$Line' doesn't complete to '$Expected' (got: $($candidates -join ' '))"
        $script:failures++
    }
}

Test-Completion '--output-type' 'caupain --output-t'
Test-Completion 'html' 'caupain --output-type '
Test-Completion 'rc' 'caupain --gradle-stability-level r'

exit [int]($failures -gt 0)
