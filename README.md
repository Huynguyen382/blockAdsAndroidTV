# BlockAdsTV

Ứng dụng xem video trên **Android TV / Google TV** không quảng cáo, sử dụng kiến trúc **Hybrid WebView + Document-Start JS InnerTube Patcher + Native SponsorBlock Bridge** (KHÔNG dùng `VpnService`, KHÔNG DNS sinkhole, KHÔNG MITM proxy).

## Tính năng chính
- **Chặn quảng cáo Video & Giao diện (InnerTube + DOM/SSAI Fallback):** Hook `fetch`, `XMLHttpRequest`, và `JSON.parse` ngay ở thời điểm `document-start` để loại bỏ quảng cáo pre-roll, mid-roll và thẻ quảng cáo trên trang chủ/tìm kiếm, kèm lớp dự phòng tự động tắt tiếng + bỏ qua quảng cáo SSAI an toàn.
- **Tích hợp SponsorBlock (bảo vệ quyền riêng tư):** Gọi API qua `OkHttp` native (tránh lỗi CORS/CSP) chỉ bằng **4 ký tự đầu** của mã băm SHA-256 của `videoId`. Tự động bỏ qua đoạn tài trợ, intro, outro, self-promo, tương tác và đoạn không phải nhạc.
- **Điều khiển 100% bằng Remote TV (D-Pad UX):** Hỗ trợ đầy đủ phím điều hướng, OK/Enter, phím Media, nút Back thông minh (lùi trong app hoặc nhấn 2 lần để thoát), và mở Cài đặt bằng nút `MENU` hoặc nhấn giữ `BACK`.
- **Chuẩn Android TV Leanback:** Khai báo `LEANBACK_LAUNCHER`, banner 320×180, khóa màn hình ngang, tăng tốc phần cứng, `touchscreen required="false"`, giữ màn hình luôn sáng khi phát.

---

## Hướng dẫn cài đặt (Installation Guide)

### Yêu cầu hệ thống
- **Hệ điều hành:** Android TV / Google TV **7.0 (API 24) trở lên**.
- **Không cần Root.**
- **Kết nối mạng:** Internet để phát video và tải dữ liệu SponsorBlock (nếu bật).
- **Khuyến nghị:** Cập nhật **Android System WebView** lên phiên bản mới nhất trên TV để hỗ trợ tốt `DOCUMENT_START_SCRIPT`, codec VP9/AV1 và độ phân giải 1080p/4K.

### Cách 1: Cài qua ADB Wi-Fi (Khuyên dùng)
1. **Bật Tùy chọn nhà phát triển trên TV:**
   - Vào **Cài đặt (Settings)** → **Hệ thống / Thiết bị (System / Device Preferences)** → **Giới thiệu (About)**.
   - Cuộn xuống mục **Số bản dựng (Build)** và bấm **OK liên tục 7 lần** cho đến khi thấy thông báo đã bật Developer Options.
2. **Bật Gỡ lỗi ADB (ADB Debugging):**
   - Quay lại **Tùy chọn nhà phát triển (Developer Options)** → bật **Gỡ lỗi USB / Gỡ lỗi qua mạng (USB Debugging / Network Debugging / Wireless Debugging)**.
3. **Xem địa chỉ IP của TV:**
   - Vào **Cài đặt** → **Mạng & Internet (Network & Internet)** → chọn mạng Wi-Fi/LAN đang kết nối để xem IP (ví dụ: `192.168.1.50`).
4. **Kết nối và cài đặt APK từ máy tính:**
   ```powershell
   adb connect 192.168.1.50:5555
   adb install -r .\app\build\outputs\apk\debug\app-debug.apk
   ```
   *(Lần đầu kết nối, trên màn hình TV sẽ hiện hộp thoại xác nhận gỡ lỗi — chọn **"Luôn cho phép từ máy tính này"** rồi bấm **Cho phép**.)*

### Cách 2: Cài qua USB hoặc ứng dụng Send Files to TV
1. Tải hoặc copy file `app-debug.apk` (hoặc bản release đã ký) vào **USB** hoặc gửi sang TV bằng ứng dụng **Send Files to TV** (cài từ Google Play trên cả điện thoại và TV).
2. Trên TV, mở trình quản lý file (ví dụ: *File Commander*, *Solid Explorer*, hoặc *X-plore*) và chọn file APK để cài.
3. Nếu hệ thống yêu cầu quyền cài đặt, vào **Cài đặt** → **Ứng dụng** → **Bảo mật & hạn chế (Security & Restrictions)** / **Quyền truy cập đặc biệt (Special App Access)** → **Cài đặt ứng dụng không rõ nguồn gốc (Install unknown apps)** và bật cho trình quản lý file bạn đang dùng.
4. Quay lại bấm **Cài đặt (Install)** và mở **BlockAdsTV** từ màn hình chính Android TV.

### Cách 3: Tự build từ mã nguồn
**Yêu cầu máy build:** JDK 17/21, Android SDK (API 35, Build Tools 35.0.0), Node.js 20+ (để chạy unit test JS).

```powershell
# 1. Chạy unit test JS (InnerTube patcher & SponsorBlock logic)
node --test js-tests/innertube_patcher.test.mjs

# 2. Chạy unit test Kotlin/JVM
.\gradlew.bat testDebugUnitTest --no-daemon

# 3. Build APK Debug (dùng để cài thử & debug WebView)
.\gradlew.bat assembleDebug --no-daemon
# File đầu ra: app\build\outputs\apk\debug\app-debug.apk

# 4. Build APK Release (đã bật R8/ProGuard & shrinkResources, unsigned)
.\gradlew.bat assembleRelease --no-daemon
# File đầu ra: app\build\outputs\apk\release\app-release-unsigned.apk
```

---

## Hướng dẫn điều khiển bằng Remote TV

| Phím trên Remote | Chức năng |
| :--- | :--- |
| **D-Pad (Lên / Xuống / Trái / Phải)** | Di chuyển giữa các thẻ video, menu và mục cài đặt |
| **OK / Enter** | Chọn / mở video hoặc bật/tắt tùy chọn trong Cài đặt |
| **Play / Pause / Fast Forward / Rewind** | Điều khiển phát lại video |
| **Back (nhấn ngắn)** | Đóng dialog Cài đặt nếu đang mở; hoặc lùi lại trong giao diện YouTube TV; tại trang chủ, **nhấn Back 2 lần trong 2 giây** để thoát app |
| **Back (nhấn giữ ~800ms)** | Mở màn hình **Cài đặt BlockAdsTV** (hữu ích với remote không có phím Menu như Chromecast with Google TV) |
| **MENU / Bookmark / Nút màu xanh dương** | Mở nhanh màn hình **Cài đặt BlockAdsTV** |

Trong màn hình **Cài đặt**, bạn có thể bật/tắt **Chặn quảng cáo**, **SponsorBlock**, từng danh mục skip (`sponsor`, `intro`, `outro`, `selfpromo`, `interaction`, `music_offtopic`), **Toast thông báo**, hoặc nhấn **Xóa Cache & Cookies** để đặt lại phiên đăng nhập.

---

## Xử lý sự cố thường gặp (Troubleshooting)

- **Không cài được APK ("Ứng dụng bị chặn / không rõ nguồn gốc"):**
  Bật quyền **Install unknown apps** cho trình quản lý file đang dùng (xem Cách 2), hoặc cài qua `adb install -r` (Cách 1).
- **TV không nhận kết nối `adb connect`:**
  - Đảm bảo TV và máy tính đang cùng mạng Wi-Fi/LAN.
  - Kiểm tra lại **Network/Wireless Debugging** đã bật chưa (một số TV đời mới dùng cổng ghép nối ngẫu nhiên với lệnh `adb pair <IP>:<PORT>` rồi mới `adb connect`).
  - Thử tắt/bật lại ADB Debugging trên TV hoặc chạy `adb kill-server; adb start-server`.
- **Debug WebView trực tiếp từ máy tính:**
  Với bản **Debug**, `WebView.setWebContentsDebuggingEnabled(true)` đã được bật tự động. Kết nối ADB rồi mở Chrome trên PC tại địa chỉ:
  ```text
  chrome://inspect/#devices
  ```
  Chọn **inspect** để xem Console log, tab Network (kiểm tra request `/youtubei/v1/player`), và DOM bên trong WebView TV.
- **Video bị lỗi phát, màn hình đen hoặc hiện giao diện mobile:**
  - Mở **Cửa hàng Google Play** trên TV và cập nhật **Android System WebView** lên phiên bản mới nhất, sau đó khởi động lại app.
  - Nếu gặp lỗi phiên đăng nhập cũ hoặc chuyển hướng lạ, mở **Cài đặt** → **Xóa Cache & Cookies**.
- **Không thấy banner BlockAdsTV trên màn hình chính TV:**
  App có `LEANBACK_LAUNCHER` và banner `320×180` chuẩn Android TV. Trên một số launcher tùy biến, hãy mở **Cài đặt** → **Ứng dụng** hoặc mục **Tất cả ứng dụng** để ghim BlockAdsTV ra hàng yêu thích.
