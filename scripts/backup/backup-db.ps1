param(
    [string]$DbHost = "127.0.0.1",
    [int]$Port = 5432,
    [string]$Database = "saavan",
    [string]$User = "saavan_backup",
    [string]$OutDir = "C:\SaavanBackups\db",
    [int]$KeepDays = 30
)
# Requires: pg_dump and openssl in PATH, PGPASSWORD for saavan_backup, SAAVAN_BACKUP_KEY set.
# Produces: <db>-<timestamp>.dump.enc and .sha256. Never stores the key on disk.

$ErrorActionPreference = "Stop"

if (-not $env:PGPASSWORD) { throw "Set PGPASSWORD for the backup role first." }
if (-not $env:SAAVAN_BACKUP_KEY) { throw "Set SAAVAN_BACKUP_KEY first." }

New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"
$raw = Join-Path $OutDir "$Database-$stamp.dump"
$enc = "$raw.enc"
$keyFile = Join-Path $env:TEMP "saavan-backup-key.tmp"

try {
    & pg_dump -h $DbHost -p $Port -U $User -Fc -f $raw $Database
    if ($LASTEXITCODE -ne 0) { throw "pg_dump failed with exit code $LASTEXITCODE" }

    [IO.File]::WriteAllText($keyFile, $env:SAAVAN_BACKUP_KEY)
    & openssl enc -aes-256-cbc -pbkdf2 -salt -in $raw -out $enc -pass "file:$keyFile"
    if ($LASTEXITCODE -ne 0) { throw "encryption failed with exit code $LASTEXITCODE" }
}
finally {
    Remove-Item $keyFile -Force -ErrorAction SilentlyContinue
    Remove-Item $raw -Force -ErrorAction SilentlyContinue
}

$hash = (Get-FileHash -Algorithm SHA256 $enc).Hash.ToLower()
"$hash  $(Split-Path -Leaf $enc)" | Out-File "$enc.sha256" -Encoding ascii

Get-ChildItem $OutDir -Filter "*.enc" |
    Where-Object { $_.LastWriteTime -lt (Get-Date).AddDays(-$KeepDays) } |
    ForEach-Object {
        Remove-Item "$($_.FullName).sha256" -Force -ErrorAction SilentlyContinue
        Remove-Item $_.FullName -Force
    }

Write-Host "Backup OK: $enc"
