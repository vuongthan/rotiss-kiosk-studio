<#
.SYNOPSIS
  Tap lenh ADB sao luu, go (remove) va tat (disable) ung dung thua tren man hinh Android ROTISS A3 (Android 4.2.2 / AC83xx).
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\adb_debloat_rotiss.ps1 -DeviceIp 172.31.98.70
  powershell -ExecutionPolicy Bypass -File .\scripts\adb_debloat_rotiss.ps1 -DeviceIp 172.31.98.70 -Action restore
#>
param(
    [string]$DeviceIp = "172.31.98.70",
    [int]$Port = 5555,
    [string]$AdbPath = "adb",
    [ValidateSet("backup", "debloat", "restore")]
    [string]$Action = "debloat"
)

$Target = "${DeviceIp}:${Port}"
& $AdbPath connect $DeviceIp | Out-Host

# 1. Danh sach ung dung Trung Quoc / rac he thong da go (uninstall / remove)
$RemovePackages = @(
    "cn.kuwo.kwmusiccar",               # Kuwo Music Car
    "com.autonavi.amapauto",            # Amap Auto Navigation
    "com.baidu.news",                   # Baidu News
    "com.clw.recognition",              # Clinkway Speech Recognition
    "com.dualboot.apps.beach",          # Live Wallpaper Beach
    "com.imotor.camera",                # IMCamera
    "com.tencent.android.qqdownloader", # Tencent App Store (Yingyongbao)
    "com.tencent.minihd.qq",            # QQ Mini HD
    "com.txznet.txz",                   # TXZ Voice Core
    "com.txznet.txzsetting",            # TXZ Voice Settings
    "com.visualz.sharkreef_livewallpaper", # Shark Reef Live Wallpaper
    "net.easyconn.netlink"              # EasyConnected NetLink
)

# 2. Danh sach goi he thong da tat an toan bang pm disable (co the pm enable lai bat cu luc nao)
$DisablePackages = @(
    "com.ac83xx.android",               # USBSwitch
    "com.android.dualzone",             # DualZone
    "com.android.email",                # Email
    "com.autochips.dvdplayer",          # DvdPlayer
    "com.autochips.ipodplayer",         # IPodPlayer
    "com.clw.cardvr",                   # DVR
    "com.clw.dvd",                      # DVD
    "com.imotor.dvdplayer",             # DNJDvdPlayer
    "com.imotor.rcctransfer",           # RCCTransfer
    "com.imotor.remoter.ir",            # IRRemote
    "com.imotor.tpms.main"              # TPMS
)

if ($Action -eq "backup") {
    $bkDir = Join-Path $PSScriptRoot "device-backup"
    New-Item -ItemType Directory -Force -Path $bkDir | Out-Null
    & $AdbPath -s $Target shell pm list packages -f | Out-File -Encoding utf8 (Join-Path $bkDir "packages-before.txt")
    & $AdbPath -s $Target shell pm list packages -d | Out-File -Encoding utf8 (Join-Path $bkDir "disabled-before.txt")
    & $AdbPath -s $Target shell settings list secure > (Join-Path $bkDir "settings-secure.txt")
    & $AdbPath -s $Target shell settings list system > (Join-Path $bkDir "settings-system.txt")
    Write-Host "Da sao luu danh sach goi va cai dat tai: $bkDir"
    exit 0
}

if ($Action -eq "debloat") {
    Write-Host "=== [1/2] Dang go (pm uninstall) cac ung dung rac ==="
    foreach ($pkg in $RemovePackages) {
        Write-Host "  -> Removing $pkg"
        & $AdbPath -s $Target shell pm uninstall --user 0 $pkg 2>$null
        if ($LASTEXITCODE -ne 0) {
            & $AdbPath -s $Target uninstall $pkg 2>$null
        }
    }

    Write-Host "=== [2/2] Dang tat (pm disable) cac dich vu/app khong dung ==="
    foreach ($pkg in $DisablePackages) {
        Write-Host "  -> Disabling $pkg"
        & $AdbPath -s $Target shell pm disable $pkg
    }
    Write-Host "Hoan tat debloat cho $Target."
    exit 0
}

if ($Action -eq "restore") {
    Write-Host "=== Bat lai (pm enable) cac goi da disable ==="
    foreach ($pkg in $DisablePackages) {
        Write-Host "  -> Enabling $pkg"
        & $AdbPath -s $Target shell pm enable $pkg
    }
    foreach ($pkg in $RemovePackages) {
        Write-Host "  -> Try reinstall/enable $pkg (neu APK van con trong /system)"
        & $AdbPath -s $Target shell cmd package install-existing $pkg 2>$null
    }
    Write-Host "Hoan tat restore."
}
