param(
    [Parameter(Mandatory = $true)][string]$BackupFile,
    [string]$DbHost = "127.0.0.1",
    [int]$Port = 5432,
    [string]$Database = "saavan",
    [string]$User = "saavan_admin",
    [string]$WorkDir = "C:\SaavanBackups\restore"
)
# Restore an encrypted backup created by backup-db.ps1.
# Requires: openssl, pg_restore in PATH, PGPASSWORD for saavan_admin, SAAVAN_BACKUP_KEY set.

$ErrorActionPreference = "Stop"

if (-not $env:PGPASSWORD) { throw "Set PGPASSWORD for the restore role first." }
if (-not $env:SAAVAN_BACKUP_KEY) { throw "Set SAAVAN_BACKUP_KEY first." }
if (-not (Test-Path $BackupFile)) { throw "Backup file not found: $BackupFile" }

$shaFile = "$BackupFile.sha256"
if (Test-Path $shaFile) {
    $expected = ((Get-Content $shaFile -Raw) -split "\s+")[0].ToLower()
    $actual = (Get-FileHash -Algorithm SHA256 $BackupFile).Hash.ToLower()
    if ($expected -ne $actual) { throw "Checksum mismatch. Backup may be corrupt." }
}

New-Item -ItemType Directory -Force -Path $WorkDir | Out-Null
$raw = Join-Path $WorkDir "restore.dump"
$keyFile = Join-Path $env:TEMP "saavan-restore-key.tmp"

try {
    [IO.File]::WriteAllText($keyFile, $env:SAAVAN_BACKUP_KEY)
    & openssl enc -d -aes-256-cbc -pbkdf2 -in $BackupFile -out $raw -pass "file:$keyFile"
    if ($LASTEXITCODE -ne 0) { throw "decryption failed with exit code $LASTEXITCODE" }
}
finally {
    Remove-Item $keyFile -Force -ErrorAction SilentlyContinue
}

try {
    & pg_restore -h $DbHost -p $Port -U $User -d $Database --clean --if-exists --no-owner -v $raw
    if ($LASTEXITCODE -ne 0) { throw "pg_restore failed with exit code $LASTEXITCODE" }
}
finally {
    Remove-Item $raw -Force -ErrorAction SilentlyContinue
}

Write-Host "Restore finished for database $Database"
