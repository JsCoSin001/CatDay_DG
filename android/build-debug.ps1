param([Parameter(Mandatory=$true)][string]$ServerUrl)
$ErrorActionPreference = 'Stop'
if ($ServerUrl -notmatch '^https://') { throw 'Specify an HTTPS staging server URL.' }
Set-Location $PSScriptRoot
if (!(Test-Path './gradlew.bat')) {
    if (!(Get-Command gradle -ErrorAction SilentlyContinue)) { throw 'Install Gradle 8.9 (or configure Gradle in Android Studio), then run gradle wrapper --gradle-version 8.9.' }
    & gradle wrapper --gradle-version 8.9
    if ($LASTEXITCODE -ne 0) { throw 'Gradle wrapper generation failed.' }
}
& .\gradlew.bat ':app:assembleDebug' "-PCATDAY_SERVER_URL=$ServerUrl"
if ($LASTEXITCODE -ne 0) { throw 'Build failed.' }
Write-Host 'Debug APK: app/build/outputs/apk/debug/app-debug.apk'
