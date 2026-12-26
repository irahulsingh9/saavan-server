$ErrorActionPreference = "Stop"

$serverRoot = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent

if (-not $env:JAVA_HOME) {
    $jdk = "C:\Program Files\Microsoft\jdk-17.0.21.103-hotspot"
    if (Test-Path $jdk) { $env:JAVA_HOME = $jdk }
}
$mavenBin = Join-Path $env:USERPROFILE "tools\apache-maven-3.9.9\bin"
if (Test-Path $mavenBin) {
    $env:Path = "$mavenBin;$env:JAVA_HOME\bin;$env:Path"
}

# Local daily use: dev profile with local DB settings, OTP printed in this window.
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:SAAVAN_SMS_SHOW_OTP = "true"

Set-Location $serverRoot
Write-Host "Saavan server: http://127.0.0.1:8081"
Write-Host "OTP codes will appear in this window. Keep it open."
mvn -pl server-spring spring-boot:run
