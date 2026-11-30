#!/usr/bin/env bash
# Tap lenh ADB sao luu, go (remove) va tat (disable) app tren ROTISS A3 (Android 4.2.2)
# Su dung: ./adb_debloat_rotiss.sh [IP] [debloat|backup|restore]

DEVICE_IP="${1:-172.31.98.70}"
ACTION="${2:-debloat}"
TARGET="${DEVICE_IP}:5555"

adb connect "${DEVICE_IP}"

REMOVE_PKGS=(
  "cn.kuwo.kwmusiccar"
  "com.autonavi.amapauto"
  "com.baidu.news"
  "com.clw.recognition"
  "com.dualboot.apps.beach"
  "com.imotor.camera"
  "com.tencent.android.qqdownloader"
  "com.tencent.minihd.qq"
  "com.txznet.txz"
  "com.txznet.txzsetting"
  "com.visualz.sharkreef_livewallpaper"
  "net.easyconn.netlink"
)

DISABLE_PKGS=(
  "com.ac83xx.android"
  "com.android.dualzone"
  "com.android.email"
  "com.autochips.dvdplayer"
  "com.autochips.ipodplayer"
  "com.clw.cardvr"
  "com.clw.dvd"
  "com.imotor.dvdplayer"
  "com.imotor.rcctransfer"
  "com.imotor.remoter.ir"
  "com.imotor.tpms.main"
)

case "${ACTION}" in
  backup)
    mkdir -p ./device-backup
    adb -s "${TARGET}" shell pm list packages -f > ./device-backup/packages-before.txt
    adb -s "${TARGET}" shell pm list packages -d > ./device-backup/disabled-before.txt
    echo "Backup saved in ./device-backup/"
    ;;
  debloat)
    for pkg in "${REMOVE_PKGS[@]}"; do
      echo "Removing ${pkg}..."
      adb -s "${TARGET}" shell pm uninstall --user 0 "${pkg}" || adb -s "${TARGET}" uninstall "${pkg}" || true
    done
    for pkg in "${DISABLE_PKGS[@]}"; do
      echo "Disabling ${pkg}..."
      adb -s "${TARGET}" shell pm disable "${pkg}" || true
    done
    ;;
  restore)
    for pkg in "${DISABLE_PKGS[@]}"; do
      echo "Enabling ${pkg}..."
      adb -s "${TARGET}" shell pm enable "${pkg}" || true
    done
    ;;
  *)
    echo "Usage: $0 <device_ip> [debloat|backup|restore]"
    exit 1
    ;;
esac
