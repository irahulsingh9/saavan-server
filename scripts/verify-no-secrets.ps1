param(
  [string] $ApkPath = ''
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$pattern = '(gsk_[A-Za-z0-9]{20,}|sk-proj-[A-Za-z0-9_-]{20,}|AIza[0-9A-Za-z_-]{30,}|xoxb-[0-9A-Za-z-]{20,}|ghp_[A-Za-z0-9]{30,}|AKIA[0-9A-Z]{16})'
$fails = 0

function Check($name, $ok, $detail) {
  if ($ok) { Write-Host "PASS  $name" -ForegroundColor Green }
  else { Write-Host "FAIL  $name :: $detail" -ForegroundColor Red; $script:fails++ }
}

# 1. Working tree (excluding git/build outputs and local secret files)
$files = Get-ChildItem -Path $repo -Recurse -File |
  Where-Object { $_.FullName -notmatch '[/\\]\.git[/\\]|[/\\]target[/\\]|[/\\]build[/\\]|[/\\]\.gradle[/\\]' -and
                 $_.Name -notin @('.env', '.env.local', 'keystore.properties', 'local.properties') -and
                 $_.Extension -notin @('.jar', '.apk', '.jks', '.png', '.jpg', '.mp4', '.wav') }
$treeHits = @()
foreach ($f in $files) {
  $text = Get-Content -Raw -LiteralPath $f.FullName -ErrorAction SilentlyContinue
  if ($text -and $text -match $pattern) { $treeHits += $f.FullName }
}
Check 'No secret tokens in working tree' ($treeHits.Count -eq 0) ($treeHits -join ', ')

# 2. Full git history
Push-Location $repo
try {
  $history = git log --all -p -- . 2>$null | Select-String -Pattern $pattern
  Check 'No secret tokens in git history' (@($history).Count -eq 0) ((@($history) | Select-Object -First 3) -join ' | ')
} finally { Pop-Location }

# 3. Optional APK strings check
if ($ApkPath -and (Test-Path $ApkPath)) {
  $bytes = [IO.File]::ReadAllBytes($ApkPath)
  $text = [Text.Encoding]::GetEncoding(28591).GetString($bytes)
  Check 'No secret tokens in APK' (-not ($text -match $pattern)) 'found token pattern in APK bytes'
} elseif ($ApkPath) {
  Write-Host "INFO  APK not found at $ApkPath (skipped APK scan)"
}

if ($fails -gt 0) { Write-Host "$fails check(s) FAILED" -ForegroundColor Red; exit 1 }
Write-Host 'Secrets scan passed.' -ForegroundColor Green
