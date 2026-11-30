# Rotiss Kiosk Studio & Android 4.2.2 Launcher

Hệ thống biến màn hình Android ô tô/đầu rời **ROTISS A3 (Android 4.2.2 / API 17 / AC83xx, độ phân giải 1024×600)** thành bảng thông tin Kiosk để bàn hiện đại, đồng bộ trực tiếp với máy tính Windows qua mạng LAN và bảo vệ màn hình chống lưu ảnh (burn-in).

---

## 1. Kiến trúc tổng thể

```text
┌─────────────────────────────────────────────┐        Wi-Fi LAN (HTTP/JSON)        ┌────────────────────────────────────────────┐
│  Windows PC — Rotiss Studio (:8765)         │  ───────────────────────────────▶   │  Android 4.2.2 Head Unit (:8766)           │
│                                             │   POST /update (layout + assets)    │                                            │
│  • studio/ (Trình thiết kế kéo-thả 1024×600)│   GET  /layout (backup màn hình xe) │  • MainActivity (Home Kiosk Launcher)      │
│  • server/server.py (HTTP + Open-Meteo +    │  ◀───────────────────────────────   │  • KioskHttpService (:8766 /ping, /layout) │
│    Windows Media SMTC + Backup manager)     │   GET /api/media, /api/weather      │  • ClockWidgetView (Flip 3D / Digital /    │
│  • data/layout.json & layout_backups.json   │                                     │    Analog — căn tâm bản lề số 00)          │
└─────────────────────────────────────────────┘                                     │  • WeatherWidgetView (Sun↔Moon thời gian   │
                                                                                    │    thực theo sunrise/sunset + hiệu ứng)     │
                                                                                    │  • LunarMonthView (Lịch tháng Âm/Dương,    │
                                                                                    │    Weekly Arc kính cong + Weekly/Monthly)  │
                                                                                    │  • BackgroundView (Ocean / Starfall /      │
                                                                                    │    Water Blur Live Wallpaper + PixelShift) │
                                                                                    └────────────────────────────────────────────┘
```

---

## 2. Quá trình thực hiện & Nhật ký kỹ thuật

1. **Khảo sát phần cứng & tối ưu hóa màn hình Android 4.2.2 (`ROTISS A3`)**:
   - Kết nối ADB qua Wi-Fi (`<device IP>:5555`), sao lưu danh sách toàn bộ gói cài đặt (`packages-before.txt`, `disabled-before.txt`, `settings-before.txt`).
   - Gỡ bỏ (uninstall) 12 ứng dụng rác / phần mềm nội địa Trung Quốc (`TXZ`, `Kuwo`, `Baidu News`, `Amap`, `QQ`, `EasyConnected NetLink`...) và tắt an toàn (`pm disable`) 11 dịch vụ phần cứng không dùng trên bàn làm việc (`DVD`, `DVR`, `TPMS`, `DualZone`, `IRRemote`, `USBSwitch`...).
   - Giữ lại các dịch vụ lõi và biên dịch trực tiếp app Android thuần Java (`targetSdk 17`, không phụ thuộc thư viện nặng) để tiết kiệm tối đa RAM/CPU trên chip lõi cũ.
   *(Lưu ý mở rộng phần cứng: Radio FM/AM tích hợp trên màn hình Android dùng tuner riêng ~87.5–108 MHz nên không thể học trực tiếp sóng RF 433/315 MHz của công tắc đèn; nếu muốn điều khiển công tắc RF từ màn hình cần dùng cầu nối ESP32 + module thu/phát RF 433 MHz qua USB OTG Serial hoặc Wi-Fi HTTP).*

2. **Xây dựng Studio thiết kế trên PC (`studio/` + `server/server.py`)**:
   - Canvas tỉ lệ chuẩn `1024×600`, bắt điểm đường gióng mép / tâm / đồng kích thước kiểu PowerPoint (**Smart Guides**) khi kéo thả và co giãn từng widget (giữ `Alt` để tắt bắt điểm tạm thời), chỉnh màu nền, độ mờ (`opacity`), độ trong thẻ lật (`flipOpacity`), bo góc, font, cỡ chữ.
   - Đồng bộ trực tiếp bài hát/YouTube đang phát & âm lượng hệ thống trên Windows qua `win_media.ps1` (SMTC) với 2 chiều điều khiển (`Prev`, `Play/Pause`, `Next`, `Vol-`, `Vol+`).
   - Lấy dữ liệu thời tiết, dự báo 8 giờ + 7 ngày & mốc bình minh/hoàng hôn thực từ Open-Meteo qua server PC (và dự phòng trực tiếp HTTP trên Android khi không bật PC).

3. **Widget Đồng hồ, Thời tiết & Lịch Âm/Dương Việt Nam**:
   - **ClockWidgetView & NewsDetailView**: Đồng hồ lật 3D nửa trên/nửa dưới chia khít đúng tâm chữ số `"00"` dựa trên số đo `Paint.getTextBounds`, hỗ trợ chế độ kính trong suốt/mờ (`0%`–`90%`) để tránh burn-in, và lược bỏ dòng ngày/tháng thừa để nhường không gian cho số giờ lớn. Chạm vào widget Đồng hồ để mở trang **Tin Tức Việt Nam** (VnExpress Mới nhất & Nổi bật dạng tiêu đề + tin vắn 1–2 dòng, dải bộ lọc `#Tag` cỡ lớn dễ chạm, chạm tin mở thẳng bằng trình duyệt mặc định trên PC qua `/api/open_url`, dự phòng HTTP `rss2json` khi PC offline, và **tự đóng sau 30 giây** không thao tác).
   - **WeatherWidgetView & WeatherDetailView**: Tự động chuyển pha Mặt Trời ↔ Mặt Trăng dựa theo giờ `sunriseHour`/`sunsetHour` thực tế trong ngày, kèm hiệu ứng mây, nắng gắt, mưa rơi, giông sét, băng tuyết. Chạm vào widget Thời tiết để mở bảng chi tiết Bento nhẹ (Canvas 1 View duy nhất: dự báo 8 giờ có icon trăng ban đêm, 7 ngày tới, biểu đồ đường cong, độ ẩm/gió/áp suất, bản đồ gió, đổi khu vực nhanh) và **tự động đóng quay về màn hình chính sau 30 giây** không thao tác.
   - **LunarMonthView**: Tính Âm lịch Việt Nam (múi giờ `+7`, thuật toán Hồ Ngọc Đức) ngay trên máy Android. Hỗ trợ 3 kiểu:
     - `month_lunar`: Lịch tháng đủ 7 cột + ngày Âm ở góc.
     - `weekly_arc`: Thiết kế vòm cong 7 ngày quanh hôm nay, dải kính mờ dần ở hai mép, chuyển đổi **Weekly | Monthly**, icon vector trăng khuyết bật/tắt Âm lịch, nhấn `+ Việc mới` để ghi chú nhanh ngay trên màn hình, vùng chạm mở rộng tối ưu cho cảm ứng trên xe.
     - `today_card`: Thẻ Hôm nay cỡ lớn.
     - Tô **đỏ** thứ Bảy (`T7`) và Chủ Nhật (`CN`) đồng nhất ở mọi kiểu lịch.

4. **Hệ thống Theme & Bảo vệ màn hình (`Liquid Glass`, `Neumorph`, `Retro`, `Ocean`)**:
   - Thêm cơ chế chuyển toàn màn hình theo Theme và tùy chọn **Khóa chuẩn Theme** (`themeLocked`).
   - **Tactile Neumorph Light**: Giao diện nổi khối 3D ánh sáng mềm.
   - **Retro Grid Paper LCD**: Phong cách giấy kẻ ô + thanh phân đoạn LCD.
   - **Liquid Glass Prism**: Kiến trúc 2 lớp gồm hình nền mặt nước làm mờ chuyển động nhẹ (`liquid_water_bg.jpg` — Ken Burns chống burn-in) kết hợp lớp kính khúc xạ alpha (`liquid_glass_overlay.png`) dựng sẵn giúp hiển thị mượt mà trên Android 4.2.2 mà không tốn GPU render blur thời gian thực.

5. **Sao lưu & Khôi phục UI (`Backup / Undo / Restore`)**:
   - Tự động chụp bản **trước khi đổi Theme** (`lastPreTheme`) và lưu lịch sử hoàn tác (`Ctrl+Z` / 20 bước) để không mất tùy chỉnh cá nhân khi bấm thử Theme.
   - Cho phép lưu checkpoint lên PC ([data/layout_backups.json](data/layout_backups.json)) và kéo trực tiếp giao diện đang chạy trên màn hình xe qua `GET /layout` (`:8766`).

---

## 3. Tập lệnh ADB: Remove App, Disable App & Kiosk Launcher

Các script đã được đóng gói sẵn trong thư mục [`scripts/`](scripts/):

### 3.1. Gỡ (Remove) & Tắt (Disable) ứng dụng thừa
Xem chi tiết danh sách 12 package remove và 11 package disable trong [`scripts/adb_debloat_rotiss.ps1`](scripts/adb_debloat_rotiss.ps1) (hoặc [`scripts/adb_debloat_rotiss.sh`](scripts/adb_debloat_rotiss.sh)):

```powershell
# 1. Sao lưu danh sách app & settings gốc trước khi thao tác
powershell -ExecutionPolicy Bypass -File .\scripts\adb_debloat_rotiss.ps1 -DeviceIp <device IP> -Action backup

# 2. Thực thi gỡ (pm uninstall) và tắt (pm disable) bloatware
powershell -ExecutionPolicy Bypass -File .\scripts\adb_debloat_rotiss.ps1 -DeviceIp <device IP> -Action debloat

# 3. Bật lại các app đã disable (nếu cần khôi phục)
powershell -ExecutionPolicy Bypass -File .\scripts\adb_debloat_rotiss.ps1 -DeviceIp <device IP> -Action restore
```

Hoặc chạy trực tiếp từng lệnh ADB thủ công:

```bash
# Kết nối ADB Wi-Fi
adb connect <device IP>

# Gỡ ứng dụng rác / app Trung Quốc
adb -s <device IP>:5555 shell pm uninstall --user 0 com.txznet.txz
adb -s <device IP>:5555 shell pm uninstall --user 0 cn.kuwo.kwmusiccar
adb -s <device IP>:5555 shell pm uninstall --user 0 com.baidu.news
adb -s <device IP>:5555 shell pm uninstall --user 0 com.autonavi.amapauto

# Tắt app hệ thống không dùng
adb -s <device IP>:5555 shell pm disable com.clw.dvd
adb -s <device IP>:5555 shell pm disable com.clw.cardvr
adb -s <device IP>:5555 shell pm disable com.imotor.tpms.main
adb -s <device IP>:5555 shell pm disable com.android.dualzone
```

### 3.2. Cài đặt & quản lý Rotiss Kiosk Launcher
```powershell
# Build & cài đặt RotissKiosk.apk + mở Launcher
powershell -ExecutionPolicy Bypass -File .\scripts\adb_kiosk_launcher.ps1 -DeviceIp <device IP> -Action install

# Đặt làm màn hình Home mặc định (tắt Launcher3 gốc nếu cần cố định Kiosk)
powershell -ExecutionPolicy Bypass -File .\scripts\adb_kiosk_launcher.ps1 -DeviceIp <device IP> -Action set-home

# Kiểm tra RAM & trạng thái HTTP service (:8766)
powershell -ExecutionPolicy Bypass -File .\scripts\adb_kiosk_launcher.ps1 -DeviceIp <device IP> -Action status

# Khôi phục Launcher3 mặc định của máy
powershell -ExecutionPolicy Bypass -File .\scripts\adb_kiosk_launcher.ps1 -DeviceIp <device IP> -Action restore-stock-launcher
```

---

## 4. Hướng dẫn chạy trên PC & Build APK

1. **Chạy Web Studio trên Windows**:
   - Mở `start_studio.bat` (hoặc cài tự chạy cùng Windows qua `install_autostart.bat`).
   - Truy cập `http://localhost:8765`, nhập IP thiết bị (`<device IP>`), bấm **Connect**, thiết kế giao diện rồi bấm **UPDATE UI**.
2. **Build lại APK Android** (yêu cầu `.toolchain/` đã cấu hình Android SDK Platform 17/34 & JDK):
   ```powershell
   powershell -ExecutionPolicy Bypass -File .\android\build.ps1
   ```
