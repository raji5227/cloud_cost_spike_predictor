# Start backend with Gmail delivery
# 1. Copy application-local.properties.example to application-local.properties
# 2. Add your Gmail address and App Password
# 3. Run: .\start.ps1

$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $here

# Spring Boot 3.2 + Lombok: use JDK 17–22 (Java 25 needs extra setup)
$jdk22 = "C:\Program Files\Java\jdk-22"
if (Test-Path $jdk22) {
    $env:JAVA_HOME = $jdk22
    $env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
    Write-Host "Using JAVA_HOME: $env:JAVA_HOME" -ForegroundColor DarkGray
}

$localProps = Join-Path $here "application-local.properties"
$exampleProps = Join-Path $here "application-local.properties.example"

if (-not (Test-Path $localProps)) {
    Write-Host ""
    Write-Host "Gmail setup required" -ForegroundColor Yellow
    Write-Host "Copy application-local.properties.example to application-local.properties"
    Write-Host "Then set spring.mail.username and spring.mail.password (Google App Password)"
    Write-Host ""
    if (Test-Path $exampleProps) {
        Copy-Item $exampleProps $localProps
        Write-Host "Created application-local.properties — edit it with your Gmail details, then run this script again." -ForegroundColor Cyan
        exit 1
    }
}

Write-Host "Starting CloudCost backend on port 9400..." -ForegroundColor Green
mvn spring-boot:run
