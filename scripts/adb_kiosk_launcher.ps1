<#
.SYNOPSIS
  Cai dat Rotiss Kiosk Launcher (com.rotiss.kiosk), quan ly quyen Home/Launcher va khoi dong nhanh qua ADB.
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\adb_kiosk_launcher.ps1 -DeviceIp 172.31.98.70 -Action install
  powershell -ExecutionPolicy Bypass -File .\scripts\adb_kiosk_launcher.ps1 -DeviceIp 172.31.98.70 -Action set-home
  powershell -ExecutionPolicy Bypass -File .\scripts\adb_kiosk_launcher.ps1 -DeviceIp 172.31.98.70 -Action restore-stock-launcher
#>
param(
    [string]$DeviceIp = "172.31.98.70",
    [int]$Port = 5555,
    [string]$AdbPath = "adb",
    [ValidateSet("install", "start", "set-home", "restore-stock-launcher", "screenshot", "status")]
    [string]$Action = "install"
)

$Target = "${DeviceIp}:${Port}"
$RootDir = Split-Path -Parent $PSScriptRoot
$ApkPath = Join-Path $RootDir "android\build\RotissKiosk.apk"

& $AdbPath connect $DeviceIp | Out-Host

switch ($Action) {
    "install" {
        if (-not (Test-Path $ApkPath)) {
            Write-Host "Chua co APK, dang build tu android\build.ps1..."
            powershell -ExecutionPolicy Bypass -File (Join-Path $RootDir "android\build.ps1")
            if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
        }
        & $AdbPath -s $Target install -r $ApkPath
        & $AdbPath -s $Target shell am start -n com.rotiss.kiosk/.MainActivity
    }
    "start" {
        & $AdbPath -s $Target shell am start -n com.rotiss.kiosk/.MainActivity
    }
    "set-home" {
        # Dat Rotiss Kiosk lam man hinh Home mac dinh tren Android 4.2.2 bang cach tat Launcher goc neu can
        & $AdbPath -s $Target shell pm enable com.rotiss.kiosk
        & $AdbPath -s $Target shell am start -a android.intent.action.MAIN -c android.intent.category.HOME -n com.rotiss.kiosk/.MainActivity
        Write-Host "Meo: Neu Android hoi chon Launcher, hay chon 'Rotiss Kiosk -> Luon chon'."
        Write-Host "Hoac chay thu cong de tat han Launcher3: adb -s $Target shell pm disable com.android.launcher3"
    }
    "restore-stock-launcher" {
        & $AdbPath -s $Target shell pm enable com.android.launcher3
        & $AdbPath -s $Target shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
    }
    "screenshot" {
        $outPng = Join-Path $RootDir "data\device_screenshot.png"
        & $AdbPath -s $Target shell screencap -p /sdcard/rotiss_screen.png
        & $AdbPath -s $Target pull /sdcard/rotiss_screen.png $outPng
        Write-Host "Da luu anh man hinh tai: $outPng"
    }
    "status" {
        Write-Host "--- Kiosk service & ping ---"
        Invoke-RestMethod "http://${DeviceIp}:8766/ping" | ConvertTo-Json
        & $AdbPath -s $Target shell dumpsys meminfo com.rotiss.kiosk
    }
}
