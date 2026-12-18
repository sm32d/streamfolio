<#
  Builds a signed release APK and AAB and verifies them.
  Usage:  .\release.ps1 [-KeystorePath <path>] [-KeyAlias <alias>]
  Passwords are typed at a hidden prompt (or taken from STREAMFOLIO_KEYSTORE_PASSWORD / STREAMFOLIO_KEY_PASSWORD).
  They are passed to Gradle through process environment variables only and are never written to disk.
  Output: release-out\streamfolio_v<versionName>.apk and .aab
#>
param(
    [string]$KeystorePath = $env:STREAMFOLIO_KEYSTORE_PATH,
    [string]$KeyAlias = $env:STREAMFOLIO_KEY_ALIAS,
    # SHA-256 prefix of the certificate that signs published releases (v1.5.1 APK starts C2:C5:6D).
    [string]$ExpectedCertPrefix = "c2c56d"
)
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

function ConvertTo-PlainText([securestring]$s) {
    $b = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($s)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($b) } finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b) }
}

# Optional defaults from the git-ignored keystore.properties (keystorePath, keyAlias); passwords are never read from it here.
$props = @{}
if (Test-Path keystore.properties) {
    Get-Content keystore.properties | ForEach-Object { if ($_ -match '^\s*([^#=]+?)\s*=\s*(.*)$') { $props[$Matches[1]] = $Matches[2] } }
}
if (-not $KeystorePath) { $KeystorePath = $props['keystorePath'] }
if (-not $KeyAlias) { $KeyAlias = $props['keyAlias'] }
if (-not $KeystorePath) { $KeystorePath = Read-Host "Keystore path" }
if (-not (Test-Path $KeystorePath)) { throw "Keystore not found: $KeystorePath" }
if (-not $KeyAlias) { $KeyAlias = Read-Host "Key alias" }
if (-not $env:STREAMFOLIO_KEYSTORE_PASSWORD) {
    $env:STREAMFOLIO_KEYSTORE_PASSWORD = ConvertTo-PlainText (Read-Host "Keystore password" -AsSecureString)
}
if (-not $env:STREAMFOLIO_KEY_PASSWORD) {
    $kp = ConvertTo-PlainText (Read-Host "Key password (Enter = same as keystore password)" -AsSecureString)
    $env:STREAMFOLIO_KEY_PASSWORD = if ($kp) { $kp } else { $env:STREAMFOLIO_KEYSTORE_PASSWORD }
}
$env:STREAMFOLIO_KEYSTORE_PATH = (Resolve-Path $KeystorePath).Path
$env:STREAMFOLIO_KEY_ALIAS = $KeyAlias

$versionName = ([regex]::Match((Get-Content app\build.gradle.kts -Raw), 'versionName\s*=\s*"([^"]+)"')).Groups[1].Value
Write-Host "Building StreamFolio $versionName ..." -ForegroundColor Cyan
try {
    & .\gradlew.bat assembleRelease bundleRelease
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
} finally {
    Remove-Item Env:STREAMFOLIO_KEYSTORE_PASSWORD, Env:STREAMFOLIO_KEY_PASSWORD -ErrorAction SilentlyContinue
}

$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bt = Get-ChildItem "$sdk\build-tools" -Directory | Sort-Object { [version]($_.Name -replace '[^\d\.].*$','') } | Select-Object -Last 1
$apkSigner = Join-Path $bt.FullName "apksigner.bat"

$apk = "app\build\outputs\apk\release\app-release.apk"
$aab = "app\build\outputs\bundle\release\app-release.aab"
if (-not (Test-Path $apk)) { throw "Signed APK not found (unsigned output means signing values were not picked up): $apk" }

Write-Host "Verifying APK signature ..." -ForegroundColor Cyan
$certs = & $apkSigner verify --verbose --print-certs $apk
$certs | Select-String "Verified using|SHA-256" | ForEach-Object { $_.Line }
$digest = ($certs | Select-String "certificate SHA-256 digest: (\w+)" | Select-Object -First 1).Matches.Groups[1].Value
if (-not $digest.StartsWith($ExpectedCertPrefix, [StringComparison]::OrdinalIgnoreCase)) {
    throw "Certificate $digest does not start with $ExpectedCertPrefix. This is NOT the key used for earlier releases; do not publish."
}

New-Item -ItemType Directory -Force release-out | Out-Null
Copy-Item $apk "release-out\streamfolio_v$versionName.apk" -Force
Copy-Item $aab "release-out\streamfolio_v$versionName.aab" -Force
Write-Host "`nDone. Signed with the expected key:" -ForegroundColor Green
Get-ChildItem release-out | ForEach-Object { "  {0}  ({1:N1} MB)" -f $_.FullName, ($_.Length / 1MB) }
Write-Host "Attach both files to the GitHub release; upload the .aab to Play Console."
