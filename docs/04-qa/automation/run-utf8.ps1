# =============================================================================
# run-utf8.ps1 -- ASCII-only launcher for the G4 test scripts (PowerShell 5.1 safe)
#
# WHY: the test scripts are UTF-8 *without BOM* (project rule: no BOM, see P-17).
#      Windows PowerShell 5.1 reads BOM-less files as ANSI/GBK, which corrupts
#      Chinese literals and breaks parsing. PowerShell 7 reads UTF-8 correctly
#      but is not installed on this machine.
#      This launcher is ASCII only, so 5.1 parses it fine; it then decodes the
#      target script as UTF-8, pins $PSScriptRoot, and runs it in-memory.
#
# USAGE (parameters as a name=value list; credentials never live in files):
#   powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-utf8.ps1 `
#       -Script run-smoke.ps1 -Params "PlatformUser=admin;PlatformPassword=***"
#
#   powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\run-utf8.ps1 `
#       -Script run-security.ps1 `
#       -Params "PlatformUser=admin;PlatformPassword=***;TenantAUser=a_admin;TenantAPassword=***"
#
#   Switches: write the bare name, e.g. -Params "Perf" or -Params "IncludeUserDisable"
#   Note: values must not contain ';' or '=' (passwords in this project do not).
# Exit code = exit code of the target script (0 pass / 1 fail / 2 env-blocked).
# =============================================================================
#requires -Version 5.1
[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Script,
    [string]$Params = ''
)

$ErrorActionPreference = 'Stop'

$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$path = if ([System.IO.Path]::IsPathRooted($Script)) { $Script } else { Join-Path $dir $Script }
if (-not (Test-Path -LiteralPath $path)) { throw "Target script not found: $path" }

# 1) decode target script as UTF-8 (BOM-less) and pin $PSScriptRoot
$text = [System.Text.Encoding]::UTF8.GetString([System.IO.File]::ReadAllBytes($path))
$quotedDir = "'" + $dir.Replace("'", "''") + "'"
$text = $text -replace '\$PSScriptRoot', $quotedDir

# 2) build parameter hashtable from "name=value;name=value" (bare name => switch)
$ht = @{}
$trimmed = ([string]$Params).Trim()
if ($trimmed) {
    foreach ($part in ($trimmed -split ';')) {
        $item = $part.Trim()
        if (-not $item) { continue }
        $idx = $item.IndexOf('=')
        if ($idx -lt 0) { $ht[$item] = $true }
        else { $ht[$item.Substring(0, $idx).Trim()] = $item.Substring($idx + 1) }
    }
}

$sb = [scriptblock]::Create($text)

Write-Host ("[launcher] host PS {0} ({1}) -> {2}  params={3}" -f `
    $PSVersionTable.PSVersion, $PSVersionTable.PSEdition, (Split-Path -Leaf $path), (($ht.Keys | Sort-Object) -join ',')) `
    -ForegroundColor DarkGray

& $sb @ht
$code = if ($null -ne $LASTEXITCODE) { $LASTEXITCODE } else { 0 }
exit $code
