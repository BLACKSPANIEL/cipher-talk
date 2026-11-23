# Builds the static Cipher Talk UI preview APK without Gradle.
#
#   pwsh apps/android/preview/build.ps1
#   pwsh apps/android/preview/build.ps1 -Install
#
# The script uses only the Android SDK build-tools and the JDK, so it works on
# machines without network access or a Gradle cache. The real Android client
# (Stage 8) will use Gradle; this preview is intentionally dependency-free.

param(
    [switch]$Install
)

$ErrorActionPreference = 'Stop'
Set-ExecutionPolicy -Scope Process -ExecutionPolicy Bypass -Force | Out-Null
if (Test-Path 'E:\toolchains\env.ps1') { . 'E:\toolchains\env.ps1' }

$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk) { $sdk = 'E:\toolchains\android-sdk' }

$buildTools = Join-Path $sdk 'build-tools\35.0.0'
$androidJar = Join-Path $sdk 'platforms\android-35\android.jar'
$aapt2 = Join-Path $buildTools 'aapt2.exe'
$zipalign = Join-Path $buildTools 'zipalign.exe'
$apksigner = Join-Path $buildTools 'apksigner.bat'
$d8 = Join-Path $buildTools 'd8.bat'

foreach ($tool in @($androidJar, $aapt2, $zipalign, $apksigner, $d8)) {
    if (-not (Test-Path $tool)) { throw "missing Android tool: $tool" }
}

$javac = (Get-Command javac -ErrorAction Stop).Source
$jar = (Get-Command jar -ErrorAction Stop).Source
$keytool = (Get-Command keytool -ErrorAction Stop).Source

$root = $PSScriptRoot
$repo = (Resolve-Path (Join-Path $root '..\..\..')).Path
$build = Join-Path $root 'build'
$dist = Join-Path $repo 'dist'

if (Test-Path $build) { Remove-Item -Recurse -Force $build }
New-Item -ItemType Directory -Force -Path $build, (Join-Path $build 'gen'), (Join-Path $build 'classes'), (Join-Path $build 'dex'), $dist | Out-Null

Write-Host '=== compile resources ===' -ForegroundColor Cyan
& $aapt2 compile --dir (Join-Path $root 'res') -o (Join-Path $build 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Host '=== link resources ===' -ForegroundColor Cyan
& $aapt2 link `
    -o (Join-Path $build 'base.apk') `
    -I $androidJar `
    --manifest (Join-Path $root 'AndroidManifest.xml') `
    --java (Join-Path $build 'gen') `
    --min-sdk-version 26 `
    --target-sdk-version 35 `
    (Join-Path $build 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Host '=== compile Java ===' -ForegroundColor Cyan
$sources = @(
    (Join-Path $build 'gen\talk\cipher\preview\R.java'),
    (Join-Path $root 'src\talk\cipher\preview\MainActivity.java')
)
& $javac -encoding UTF-8 -source 11 -target 11 -Xlint:-options `
    -classpath $androidJar -d (Join-Path $build 'classes') $sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }

Write-Host '=== dex ===' -ForegroundColor Cyan
& $jar --create --file (Join-Path $build 'classes.jar') -C (Join-Path $build 'classes') .
if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
& $d8 --lib $androidJar --min-api 26 --output (Join-Path $build 'dex') (Join-Path $build 'classes.jar')
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Write-Host '=== package ===' -ForegroundColor Cyan
Copy-Item (Join-Path $build 'base.apk') (Join-Path $build 'unsigned.apk')
& $jar --update --file (Join-Path $build 'unsigned.apk') -C (Join-Path $build 'dex') classes.dex
if ($LASTEXITCODE -ne 0) { throw 'could not add classes.dex' }

& $zipalign -f 4 (Join-Path $build 'unsigned.apk') (Join-Path $build 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Host '=== sign ===' -ForegroundColor Cyan
$keystore = Join-Path $build 'debug.keystore'
& $keytool -genkeypair -keystore $keystore -storepass android -keypass android `
    -alias androiddebugkey -dname 'CN=Android Debug,O=Android,C=US' `
    -keyalg RSA -keysize 2048 -validity 10000 -noprompt | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'keytool failed' }

$out = Join-Path $dist 'cipher-talk-preview.apk'
& $apksigner sign --ks $keystore --ks-pass pass:android --key-pass pass:android `
    --out $out (Join-Path $build 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }

& $apksigner verify --verbose --print-certs $out
if ($LASTEXITCODE -ne 0) { throw 'APK verification failed' }

$size = [math]::Round((Get-Item $out).Length / 1KB, 1)
Write-Host "`nAPK: $out ($size KiB)" -ForegroundColor Green

if ($Install) {
    $adb = Join-Path $sdk 'platform-tools\adb.exe'
    & $adb install -r $out
    if ($LASTEXITCODE -ne 0) { throw 'adb install failed' }
}
