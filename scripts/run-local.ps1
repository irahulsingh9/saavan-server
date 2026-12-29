$ErrorActionPreference = "Stop"
# Local run helper (Windows PowerShell). Loads .env if present (simple KEY=VALUE lines).
$envFile = Join-Path $PSScriptRoot "..\.env"
if (Test-Path $envFile) {
  Get-Content $envFile | ForEach-Object {
    if ($_ -match '^\s*#' -or $_ -match '^\s*$') { return }
    $k,$v = $_ -split '=',2
    if ($k -and $null -ne $v) { [Environment]::SetEnvironmentVariable($k.Trim(), $v.Trim(), "Process") }
  }
}
Set-Location (Join-Path $PSScriptRoot "..")
mvn -pl server-spring spring-boot:run
