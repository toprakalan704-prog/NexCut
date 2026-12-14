# Run from a checkout with JDK 17 and Android SDK 36.
$ErrorActionPreference = 'Stop'
$localWork = Join-Path $PSScriptRoot '..\..\work'
$jdk = Join-Path $localWork 'jdk17.0.21_1'
if (!$env:JAVA_HOME -and (Test-Path "$jdk\bin\java.exe")) {
    $env:JAVA_HOME = (Resolve-Path $jdk).Path
    $env:GRADLE_USER_HOME = Join-Path $localWork 'gradlehome'
    $env:ANDROID_USER_HOME = Join-Path $localWork 'androiduser'
}
if (!$env:ANDROID_HOME) {
    $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}
if (!(Test-Path "$env:ANDROID_HOME\platforms\android-36\android.jar")) {
    throw 'Install SDK Platform 36 or set ANDROID_HOME.'
}
Push-Location $PSScriptRoot
try {
    & .\gradlew.bat --offline --no-daemon clean :core:test :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:bundleRelease
    if ($LASTEXITCODE) { throw "Gradle failed ($LASTEXITCODE)" }
    $apk = 'app\build\outputs\apk\debug\app-debug.apk'
    $bundle = 'app\build\outputs\bundle\release\app-release.aab'
    & "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat" verify --verbose $apk
    if ($LASTEXITCODE) { throw 'APK signature verification failed' }
    & "$env:ANDROID_HOME\build-tools\35.0.0\zipalign.exe" -c -P 16 4 $apk
    if ($LASTEXITCODE) { throw 'APK alignment check failed' }
    & "$PSScriptRoot/Check-AndroidRelease.ps1" -Apk "app/build/outputs/apk/release/app-release-unsigned.apk" -InspectUnsigned
    $permissions = & "$env:ANDROID_HOME\build-tools\35.0.0\aapt.exe" dump permissions $apk
    if ($LASTEXITCODE -or ($permissions -match 'android\.permission\.(INTERNET|ACCESS_NETWORK_STATE)')) {
        throw 'Cannot verify offline manifest'
    }
    $permissions
    Get-FileHash -Algorithm SHA256 -LiteralPath $apk,$bundle
} finally {
    Pop-Location
}
