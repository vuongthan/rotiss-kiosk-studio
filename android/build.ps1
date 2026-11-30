$ErrorActionPreference = "Stop"

$root = $PSScriptRoot
$studioRoot = Split-Path $root -Parent
$sdk = Join-Path $studioRoot ".toolchain\sdk"
$bt = Join-Path $sdk "build-tools\30.0.3"
$androidJar = Join-Path $sdk "platforms\android-17\android.jar"

$jdk = Get-ChildItem "C:\Program Files\Eclipse Adoptium\jdk-17*" | Select-Object -First 1 -ExpandProperty FullName
if (-not $jdk) { throw "Temurin JDK 17 not found" }
$env:JAVA_HOME = $jdk
$env:Path = "$jdk\bin;" + $env:Path

$javac = Join-Path $jdk "bin\javac.exe"
$keytool = Join-Path $jdk "bin\keytool.exe"
$aapt2 = Join-Path $bt "aapt2.exe"
$d8 = Join-Path $bt "d8.bat"
$zipalign = Join-Path $bt "zipalign.exe"
$apksigner = Join-Path $bt "apksigner.bat"

$buildDir = Join-Path $root "build"
$classesDir = Join-Path $buildDir "classes"
$dexDir = Join-Path $buildDir "dex"
if (Test-Path $buildDir) { Remove-Item -Recurse -Force $buildDir }
New-Item -ItemType Directory -Force -Path $classesDir, $dexDir | Out-Null

Write-Host "[1/5] Linking manifest via aapt2..."
$unalignedApk = Join-Path $buildDir "app-unaligned.apk"
$assetsDir = Join-Path $root "assets"
if (Test-Path $assetsDir) {
    & $aapt2 link -o $unalignedApk --manifest (Join-Path $root "AndroidManifest.xml") -I $androidJar -A $assetsDir --min-sdk-version 17 --target-sdk-version 17 --auto-add-overlay
} else {
    & $aapt2 link -o $unalignedApk --manifest (Join-Path $root "AndroidManifest.xml") -I $androidJar --min-sdk-version 17 --target-sdk-version 17 --auto-add-overlay
}

Write-Host "[2/5] Compiling Java sources..."
$javaFiles = Get-ChildItem -Recurse -Path (Join-Path $root "src") -Filter "*.java" | ForEach-Object { $_.FullName }
& $javac -source 1.8 -target 1.8 -encoding UTF-8 -bootclasspath $androidJar -d $classesDir $javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "[3/5] Converting classes to classes.dex via d8..."
$javaExe = Join-Path $jdk "bin\java.exe"
$jarExe = Join-Path $jdk "bin\jar.exe"
$classesJar = Join-Path $buildDir "classes.jar"
& $jarExe -cf $classesJar -C $classesDir .
if ($LASTEXITCODE -ne 0) { throw "jar cf failed" }
& $javaExe -cp (Join-Path $bt "lib\d8.jar") com.android.tools.r8.D8 --min-api 17 --lib $androidJar --output $dexDir $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "[4/5] Adding classes.dex and aligning APK..."
& $jarExe -uf $unalignedApk -C $dexDir classes.dex
if ($LASTEXITCODE -ne 0) { throw "jar uf failed" }

$alignedApk = Join-Path $buildDir "app-aligned.apk"
& $zipalign -f 4 $unalignedApk $alignedApk

Write-Host "[5/5] Signing APK..."
$keystore = Join-Path $root "debug.keystore"
if (-not (Test-Path $keystore)) {
    & $keytool -genkey -v -keystore $keystore -storepass android -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=RotissKiosk,O=Android,C=VN"
}

$finalApk = Join-Path $buildDir "RotissKiosk.apk"
& $apksigner sign --ks $keystore --ks-pass pass:android --key-pass pass:android --v1-signing-enabled true --v2-signing-enabled false --out $finalApk $alignedApk
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

Write-Host "`nAPK built successfully: $finalApk" -ForegroundColor Green
