# Run from a checkout with JDK 21 and Android SDK 37.
$ErrorActionPreference = 'Stop'
$localWork = Join-Path $PSScriptRoot '..\..\work'
$jdk = if (Test-Path $localWork) {
    @('jdk21*', 'jdk17*') | ForEach-Object {
        Get-ChildItem -Path $localWork -Directory -Filter $_ -ErrorAction SilentlyContinue |
            Sort-Object Name -Descending |
            Where-Object { Test-Path (Join-Path $_.FullName 'bin\java.exe') }
    } | Select-Object -First 1
} else { $null }
if (!$env:JAVA_HOME -and $jdk) {
    $env:JAVA_HOME = $jdk.FullName
    $env:GRADLE_USER_HOME = Join-Path $localWork 'gradlehome'
    $env:ANDROID_USER_HOME = Join-Path $localWork 'androiduser'
}
if (!$env:ANDROID_HOME) {
    $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android\Sdk'
}
$platform = @('android-37.0','android-37') | Where-Object { Test-Path "$env:ANDROID_HOME\platforms\$_\android.jar" } | Select-Object -First 1
if (!$platform) {
    throw 'Install SDK Platform 37 or set ANDROID_HOME.'
}
Push-Location $PSScriptRoot
try {
    & .\gradlew.bat --offline --no-daemon clean :core:test :app:assembleDebug :app:lintDebug :app:assembleRelease :app:lintRelease :app:bundleRelease
    if ($LASTEXITCODE) { throw "Gradle failed ($LASTEXITCODE)" }
    $apk = 'app\build\outputs\apk\debug\app-debug.apk'
    $bundle = 'app\build\outputs\bundle\release\app-release.aab'
    $buildTools = (Get-ChildItem -LiteralPath "$env:ANDROID_HOME\build-tools" -Directory | Sort-Object Name -Descending | Select-Object -First 1).FullName
    if (!$buildTools) { throw 'Install Android SDK Build-Tools.' }
    & "$buildTools\apksigner.bat" verify --verbose $apk
    if ($LASTEXITCODE) { throw 'APK signature verification failed' }
    & "$buildTools\zipalign.exe" -c -P 16 4 $apk
    if ($LASTEXITCODE) { throw 'APK alignment check failed' }
    $signedRelease = "app/build/outputs/apk/release/app-release.apk"
    if (Test-Path $signedRelease) { Write-Host "Signed release built. Check it with: .\Check-AndroidRelease.ps1 -Apk $signedRelease -CertificateSha256 <your release cert SHA-256>" }
    else { & "$PSScriptRoot/Check-AndroidRelease.ps1" -Apk "app/build/outputs/apk/release/app-release-unsigned.apk" -InspectUnsigned }
    $permissions = & "$buildTools\aapt.exe" dump permissions $apk
    if ($LASTEXITCODE) { throw 'Cannot read APK permissions' }
    # Allow-list: INTERNET (optional sign-in + update check, docs/NETWORK.md) and the
    # signature-level receiver permission AndroidX adds. Anything else fails the build.
    $allowed = @('android.permission.INTERNET', 'dev.nexcut.studio.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION')
    $requested = $permissions | Select-String -Pattern "uses-permission: name='([^']+)'" | ForEach-Object { $_.Matches[0].Groups[1].Value }
    $unexpected = $requested | Where-Object { $_ -notin $allowed }
    if ($unexpected) { throw "Unexpected permissions: $($unexpected -join ', ')" }
    $permissions
    Get-FileHash -Algorithm SHA256 -LiteralPath $apk,$bundle
} finally {
    Pop-Location
}
