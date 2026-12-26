param(
    [string]$MusicDir = "C:\Saavan\media",
    [string]$OutDir = "C:\SaavanBackups\music",
    [int]$KeepDays = 30
)
# Encrypted backup of the private music folder.
# Requires: tar.exe (built into Windows 10/11/Server 2019+) and openssl in PATH, SAAVAN_BACKUP_KEY set.

$ErrorActionPreference = "Stop"

if (-not (Test-Path $MusicDir)) { throw "Music folder not found: $MusicDir" }
if (-not $env:SAAVAN_BACKUP_KEY) { throw "Set SAAVAN_BACKUP_KEY first." }

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$archive = Join-Path $OutDir "music-$stamp.tar"
$enc = "$archive.enc"
$keyFile = Join-Path $env:TEMP "saavan-music-key.tmp"

try {
    & tar.exe -cf $archive -C $MusicDir .
    if ($LASTEXITCODE -ne 0) { throw "tar failed with exit code $LASTEXITCODE" }

    [IO.File]::WriteAllText($keyFile, $env:SAAVAN_BACKUP_KEY)
    & openssl enc -aes-256-cbc -pbkdf2 -salt -in $archive -out $enc -pass "file:$keyFile"
    if ($LASTEXITCODE -ne 0) { throw "encryption failed with exit code $LASTEXITCODE" }
}
finally {
    Remove-Item $keyFile -Force -ErrorAction SilentlyContinue
    Remove-Item $archive -Force -ErrorAction SilentlyContinue
}

$hash = (Get-FileHash -Algorithm SHA256 $enc).Hash.ToLower()
"$hash  $(Split-Path -Leaf $enc)" | Out-File "$enc.sha256" -Encoding ascii

Get-ChildItem $OutDir -Filter "*.enc" |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-$KeepDays) } |
    ForEach-Object {
        Remove-Item "$($_.FullName).sha256" -Force -ErrorAction SilentlyContinue
        Remove-Item $_.FullName -Force
    }

Write-Host "Music backup OK: $enc"
