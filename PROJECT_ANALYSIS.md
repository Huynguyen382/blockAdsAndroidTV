# Tài liệu Phân tích Yêu cầu & Chỉ dẫn Triển khai: Ứng dụng Chặn Quảng cáo YouTube trên Android TV

> **Mục đích tài liệu:** Đây là tài liệu đặc tả kỹ thuật, kiến trúc và bộ chỉ dẫn chuẩn (AI-ready blueprint) dành cho dự án **BlockAdsTV** — ứng dụng xem YouTube không quảng cáo trên Android TV / Google TV. Bạn có thể cung cấp trực tiếp file này làm ngữ cảnh gốc (context) cho các công cụ AI lập trình để triển khai từng bước chính xác, tránh các sai lầm kỹ thuật phổ biến.

---

## 1. Tổng quan Dự án & Mục tiêu (Project Overview & Goals)

### 1.1. Bối cảnh vấn đề
Ứng dụng YouTube chính thức trên Android TV / Google TV hiển thị mật độ quảng cáo ngày càng dày đặc (pre-roll kép không thể bỏ qua, mid-roll ngắt quãng video dài, quảng cáo trên trang chủ và bảng đề xuất), gây gián đoạn trải nghiệm xem trên màn hình lớn. Các trình chặn quảng cáo cấp mạng (Pi-hole, AdGuard DNS, NextDNS, Blokada/VPN cục bộ) không thể chặn được quảng cáo YouTube do cơ chế phân phối cùng tên miền và mã hóa đầu cuối.

### 1.2. Mục tiêu cốt lõi
- **Chặn triệt để quảng cáo video:** Loại bỏ quảng cáo đầu video (pre-roll), giữa video (mid-roll), cuối video (post-roll), kể cả các quảng cáo dạng không cho nhấn Skip.
- **Ẩn quảng cáo giao diện:** Loại bỏ thẻ quảng cáo trên Home feed, kết quả tìm kiếm, danh sách "Up Next", và banner quảng cáo.
- **Tích hợp SponsorBlock (Tùy chọn bật/tắt):** Tự động bỏ qua các đoạn tài trợ, giới thiệu (intro), kết thúc (outro), kêu gọi đăng ký (self-promo/interaction) dựa trên dữ liệu cộng đồng.
- **Trải nghiệm 100% điều khiển TV (Remote D-Pad UX):** Vận hành mượt mà bằng phím điều hướng (Lên/Xuống/Trái/Phải/OK/Back/Media keys), không cần chuột hay màn hình cảm ứng.
- **Không yêu cầu Root & Dễ cài đặt:** Đóng gói dưới dạng file `.apk` chuẩn Android TV (Leanback), có thể sideload qua ADB hoặc trình quản lý file trên Android TV 7.0 – 15+.

### 1.3. Mục tiêu phi chức năng (Performance & Quality)
- **Tối ưu RAM cho TV cấu hình thấp:** Hoạt động ổn định trên các TV Box/Smart TV phổ thông có RAM 1.5GB – 2GB, tránh rò rỉ bộ nhớ khi phát video liên tục nhiều giờ.
- **Khởi động nhanh & Phát mượt 1080p/4K:** Tận dụng giải mã phần cứng (Hardware Decoding / Widevine / MediaCodec) của hệ thống.
- **Bảo mật & Riêng tư:** Không thu thập telemetry, không gửi dữ liệu cá nhân ra bên ngoài (trừ prefix hash 4 ký tự khi gọi API SponsorBlock nếu người dùng bật tính năng này).

---

## 2. Thực tế Kỹ thuật & Những "Cái bẫy" AI Hay Gặp (Technical Reality & Critical Pitfalls)

> [!CAUTION]
> Khi giao việc "làm app chặn quảng cáo YouTube" cho AI mà không kèm chỉ dẫn, AI rất hay chọn **Local VPN / DNS Sinkhole** hoặc **MITM Proxy**. Cả hai hướng này đều **THẤT BẠI** trên Android TV thực tế.

### 2.1. Tại sao chặn theo DNS / Local VPN / File `hosts` THẤT BẠI với YouTube?
1. **Cùng nguồn phân phối (Same-Origin CDN):** YouTube phục vụ cả video nội dung lẫn video quảng cáo từ cùng cụm máy chủ `*.googlevideo.com`. Nếu chặn domain này bằng DNS/VPN, video thật cũng không phát được.
2. **Mã hóa HTTPS / QUIC (HTTP/3) & Certificate Pinning:** Toàn bộ lưu lượng API (InnerTube) của app YouTube chính thức được mã hóa và khóa chứng chỉ (SSL Pinning). Trên thiết bị Android TV không root, ứng dụng ngoài không thể giải mã hoặc can thiệp gói tin của app YouTube gốc bằng `VpnService`.
3. **Chỉ thị bắt buộc cho AI:** **TUYỆT ĐỐI KHÔNG** thiết kế hay tạo code liên quan đến `VpnService`, DNS blocker, local proxy giải mã TLS hay sửa file `/etc/hosts`.

### 2.2. Thực tế về Anti-Bot của YouTube & Quảng cáo SSAI
1. **Rào cản của Extractor thuần (Native/Reverse-Engineered API):** Nếu tự viết client gọi thẳng API stream như `NewPipeExtractor`, YouTube liên tục áp dụng kiểm tra **PoToken (Proof of Origin Token)**, **BotGuard**, chữ ký mã hóa (signature deciphering) và giới hạn băng thông tham số `n` (`n`-parameter throttling) khiến video lỗi `403 Forbidden` hoặc load rất chậm nếu không có lớp cập nhật liên tục.
2. **SSAI (Server-Side Ad Insertion):** YouTube đang thử nghiệm chèn quảng cáo trực tiếp vào luồng video từ phía máy chủ (khiến việc lọc JSON không bắt được 100% ở một số vùng/tài khoản). Do đó, hệ thống cần có **lớp dự phòng (Fallback Layer)** ở phía player (tự động tắt tiếng + tua nhanh/skip nếu phát hiện trạng thái quảng cáo đang chạy).

### 2.3. Ràng buộc đặc thù của nền tảng Android TV
- **Không có màn hình cảm ứng:** Phải khai báo `<uses-feature android:name="android.hardware.touchscreen" android:required="false" />`.
- **Launcher riêng biệt:** Activity chính phải có intent-filter `android.intent.category.LEANBACK_LAUNCHER` và khai báo `android:banner` (`320x180dp`) trong `AndroidManifest.xml`, nếu không app sẽ không hiện trên màn hình chính của Android TV.
- **Điều hướng hoàn toàn bằng `KeyEvent`:** Mọi dialog cài đặt, nút bấm native hoặc thành phần web đều phải nhận focus D-Pad rõ ràng.
- **Android System WebView & User-Agent:** Trang `https://www.youtube.com/tv` (giao diện TV Leanback web chính thức của YouTube) kiểm tra rất chặt `User-Agent`. Nếu dùng UA mặc định của Android WebView/Mobile, YouTube sẽ chuyển hướng sang bản mobile (`m.youtube.com`) hoặc báo trình duyệt không được hỗ trợ. Phải giả lập (spoof) UA của Smart TV / Tizen / Cobalt / Android TV WebView được YouTube TV chấp nhận, đồng thời đảm bảo WebView hỗ trợ MSE/EME và hardware video decoding.

---

## 3. Phân tích & So sánh các Phương án Kiến trúc (Architecture Decision Matrix)

Để giải quyết bài toán trên Android TV không root, có 4 hướng tiếp cận chính:

| Tiêu chí | Phương án 1 (Khuyên dùng): Hybrid WebView (`youtube.com/tv`) + Document-Start JS Patcher | Phương án 2 (Nâng cao): Native Android TV Client (`Compose TV` + `Media3 ExoPlayer`) | Phương án 3 (Phụ trợ): Companion App dùng `AccessibilityService` Auto-Skip | Phương án 4 (Loại bỏ): Local VPN / DNS Adblocker |
| :--- | :--- | :--- | :--- | :--- |
| **Mô hình tham chiếu** | Kiến trúc kiểu *TizenTube / WebView TV Wrapper* | Kiến trúc kiểu *SmartTube* | Tool hỗ trợ nhấn Skip tự động | Blokada / AdGuard DNS |
| **Hiệu quả chặn quảng cáo** | **Rất cao (95–99%)** — Chặn tận gốc payload InnerTube + DOM/SSAI fallback | **Tuyệt đối (99–100%)** — Chỉ tải stream video thuần | **Trung bình (~50%)** — Chỉ tắt tiếng và bấm Skip khi nút Skip hiện ra | **Không hiệu quả (0–5%)** với video ads YouTube |
| **Độ phức tạp khi dùng AI code** | **Vừa phải (Khả thi cao)** — Code Kotlin gọn, logic chặn nằm ở JS dễ sửa | **Rất cao** — Phải tự dựng toàn bộ UI TV, PoToken, ExoPlayer DASH/HLS | **Thấp** — Chỉ đọc node giao diện và gửi action click | Không khả thi về mặt kỹ thuật |
| **Chi phí bảo trì lâu dài** | **Thấp – Trung bình** — Chỉ cập nhật script JS khi YouTube đổi cấu trúc JSON | **Rất cao** — Hỏng liên tục khi YouTube đổi PoToken/Cipher | **Thấp** — Dễ hỏng nhẹ nếu YouTube đổi ID nút Skip | Không áp dụng |
| **Đăng nhập Google & Đồng bộ** | **Có sẵn (Tự nhiên)** qua cookie/session WebView | Phức tạp (cần OAuth TV Device Flow / quản lý token) | Dùng trực tiếp app YouTube chính thức | Không liên quan |
| **Mức tiêu thụ RAM (TV 2GB)** | **Trung bình** (~250–450MB do chạy Chromium WebView) | **Thấp** (~120–220MB) | **Rất thấp** (chạy nền nhẹ) | Không áp dụng |
| **Hỗ trợ 4K / HDR / Codec** | Phụ thuộc System WebView của TV (thường hỗ trợ VP9/AV1 1080p–4K tốt trên Android 9+) | **Tối ưu nhất** (tùy chọn thủ công VP9/AV1/HDR10 qua MediaCodec) | Phụ thuộc app YouTube chính thức | Không áp dụng |

### Kết luận lựa chọn kiến trúc
- **Chọn Phương án 1 (Hybrid WebView Client + Document-Start JS InnerTube Patcher)** làm **kiến trúc chính thức** cho dự án này. Lý do:
  1. Tận dụng ngay giao diện chuẩn TV 10-foot UI (`youtube.com/tv`), tìm kiếm giọng nói/bàn phím TV, lịch sử xem, kênh đăng ký và cơ chế phát video có sẵn của YouTube.
  2. Tỷ lệ thành công khi phối hợp với AI lập trình là cao nhất: không phải viết lại bộ giải mã stream PoToken phức tạp hay hàng chục màn hình Leanback UI.
  3. Khả năng bảo trì linh hoạt: các bản vá chặn quảng cáo tách riêng thành file JS trong `assets/js/`, cập nhật nhanh mà không cần đập đi xây lại lõi app.
- *(Ghi chú: Mục 6 vẫn tóm tắt blueprint dự phòng cho Phương án 2 và 3 nếu sau này bạn muốn mở rộng hoặc làm thêm bản nhẹ.)*

---

## 4. Đặc tả Yêu cầu Chi tiết (Functional & Non-Functional Requirements)

### 4.1. Yêu cầu Chức năng (Functional Requirements)

| Mã | Tên yêu cầu | Mô tả chi tiết |
| :--- | :--- | :--- |
| `FR-01` | **Chặn quảng cáo Video (InnerTube Patching + Fallback)** | Can thiệp các phản hồi JSON từ API `/youtubei/v1/player` và `/youtubei/v1/next` trước khi trình phát đọc được; loại bỏ các khóa quảng cáo (`adPlacements`, `playerAds`, `adSlots`, `adBreakParams`, `adBreakHeartbeatParams`). Bổ sung lớp fallback theo dõi `<video>` và DOM: nếu phát hiện trạng thái ad đang phát (ví dụ SSAI), tự động `muted = true` và tua đến cuối đoạn ad hoặc kích hoạt nút Skip ngay lập tức. |
| `FR-02` | **Ẩn quảng cáo Giao diện (Feed & UI Ads)** | Làm sạch dữ liệu trả về từ `/youtubei/v1/browse` và `/youtubei/v1/search` bằng cách đệ quy loại bỏ các node/renderer quảng cáo (`adSlotRenderer`, `promotedSparklesWebRenderer`, `displayAdRenderer`, `statementBannerRenderer`, `actionCompanionAdRenderer`, masthead ad). Kết hợp CSS ẩn các phần tử quảng cáo còn sót trên DOM. |
| `FR-03` | **Tích hợp SponsorBlock** | Khi phát hiện `videoId` mới đang phát, gọi API SponsorBlock (`https://sponsor.ajay.app/api/skipSegments/{sha256Prefix}`) qua Native Bridge (tránh lỗi CORS) với 4 ký tự đầu của mã băm SHA-256 của `videoId`. Tự động tua qua các phân đoạn thuộc danh mục người dùng đã bật (`sponsor`, `intro`, `outro`, `selfpromo`, `interaction`, `music_offtopic`) và hiển thị thông báo Toast góc màn hình không gây cản trở (ví dụ: *"Đã bỏ qua đoạn tài trợ"*). |
| `FR-04` | **Điều hướng Remote TV đầy đủ** | Ánh xạ chính xác các phím điều khiển TV (`DPAD_UP`, `DPAD_DOWN`, `DPAD_LEFT`, `DPAD_RIGHT`, `DPAD_CENTER`, `ENTER`, `MEDIA_PLAY_PAUSE`, `MEDIA_FAST_FORWARD`, `MEDIA_REWIND`). Xử lý phím `BACK`: nếu đang ở dialog cài đặt -> đóng dialog; nếu WebView có thể quay lại -> gửi phím Escape/Back vào trang TV web; nếu đang ở màn hình gốc -> hiện xác nhận thoát ứng dụng ("Nhấn Back lần nữa để thoát"). |
| `FR-05` | **Đăng nhập Google & Lưu phiên (Tùy chọn)** | Cho phép người dùng đăng nhập tài khoản Google thông qua `CookieManager` và `WebStorage` được bật lưu trữ bền vững, giữ nguyên danh sách kênh đăng ký, Watch Later và đề xuất cá nhân. |
| `FR-06` | **Giao diện Cài đặt Native (Settings Overlay)** | Mở bằng phím `KEYCODE_MENU`, nút màu trên remote, hoặc nhấn giữ phím `BACK` (long-press `BACK` ~800ms). Cho phép bật/tắt: Chặn quảng cáo, SponsorBlock, từng danh mục SponsorBlock, hiển thị Toast thông báo, gợi ý độ phân giải/codec (nếu hỗ trợ), xem log debug, và xóa cache/cookies. |
| `FR-07` | **Tiện ích phát video trên TV (Playback QoL)** | Giữ màn hình luôn sáng (`WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON`) khi video đang phát; quản lý `AudioFocus` chuẩn Android; tự động tạm dừng phát hoặc giải phóng tài nguyên phù hợp khi ứng dụng vào nền (`onPause` / `onStop`). |

### 4.2. Yêu cầu Phi chức năng (Non-Functional Requirements)

| Mã | Hạng mục | Tiêu chuẩn áp dụng |
| :--- | :--- | :--- |
| `NFR-01` | **Tương thích Android TV** | `minSdk = 24` (Android 7.0 Nougat), `targetSdk = 35`, hỗ trợ kiến trúc `armeabi-v7a`, `arm64-v8a`, `x86_64` (cho emulator). |
| `NFR-02` | **Hiệu năng trên TV yếu** | Tiền kiểm tra chuỗi (`includes("adPlacements")`, v.v.) trước khi parse/duyệt đệ quy JSON lớn để không làm giật UI khi lướt danh sách trên chip ARM yếu. |
| `NFR-03` | **Chống rò rỉ bộ nhớ (Memory Hygiene)** | Dọn dẹp `WebView` đúng vòng đời (`removeAllViews()`, `destroy()` khi Activity kết thúc), không giữ tham chiếu tĩnh tới `Activity`/`Context`. |
| `NFR-04` | **Tính mô-đun (Modularity)** | Tách riêng các script JS thành các module rõ ràng trong `assets/js/` để dễ cập nhật độc lập khi YouTube thay đổi API hoặc cấu trúc DOM. |
| `NFR-05` | **Kiểm thử tự động** | Có Unit Test cho logic lọc JSON (JS hoặc Kotlin parser test), logic băm SHA-256 & parse JSON SponsorBlock, và ánh xạ `KeyEvent`. |

---

## 5. Thiết kế Kiến trúc Chi tiết — Phương án Khuyên dùng (Option 1 Blueprint)

### 5.1. Sơ đồ luồng xử lý hệ thống

```mermaid
flowchart TD
    Remote["TV Remote (KeyEvent / D-Pad)"] --> Activity["MainActivity (Kotlin)"]
    Activity -->|"Chuyển phím hoặc mở Settings"| WebView["Custom WebView (youtube.com/tv)"]
    Activity -->|"Long-press BACK / MENU"| SettingsUI["Native Settings Overlay (D-Pad Focusable)"]
    SettingsUI <-->|"Lưu & đọc cấu hình"| DataStore["Jetpack DataStore (Preferences)"]

    WebView -->|"Tải trang với Spoofed Smart TV UA"| Injector["Document-Start JS Injector (WebViewCompat)"]
    Injector -->|"Bơm cấu hình & script trước khi trang chạy"| JSEngine["JS Core Engine"]

    JSEngine --> Patcher["InnerTube Patcher (Hook fetch / XHR / JSON.parse)"]
    JSEngine --> Fallback["Player & DOM Fallback (Mute / Auto-Skip SSAI)"]
    JSEngine --> SBController["SponsorBlock Controller (Theo dõi videoId & currentTime)"]

    SBController <-->|"Native Bridge (@JavascriptInterface)"| Bridge["AndroidBridge (Kotlin)"]
    DataStore -->|"Đồng bộ Config JSON vào JS"| Bridge
    Bridge -->|"SHA-256 Prefix + HTTP GET (Tránh lỗi CORS)"| OkHttp["OkHttp Client"]
    OkHttp -->|"GET /api/skipSegments/{prefix}"| SBApi["SponsorBlock API (sponsor.ajay.app)"]
```

### 5.2. Cấu trúc thư mục dự án đề xuất (Kotlin + Gradle Kotlin DSL)

```text
BlockAdsTV/
├── PROJECT_ANALYSIS.md                 # Tài liệu phân tích & chỉ dẫn này
├── build.gradle.kts                    # Root Gradle config
├── settings.gradle.kts
├── gradle/libs.versions.toml           # Version Catalog chuẩn
└── app/
    ├── build.gradle.kts                # App dependencies (webkit, datastore, okhttp, coroutines, junit)
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml     # Leanback launcher, banner, permissions, hardware features
        │   ├── assets/
        │   │   └── js/
        │   │       ├── config_bridge.js        # Nhận & cập nhật cấu hình từ Android Native
        │   │       ├── innertube_patcher.js    # Hook fetch, XHR, JSON.parse & lọc key quảng cáo
        │   │       ├── ad_dom_fallback.js      # CSS ẩn banner + MutationObserver/Video monitor cho SSAI
        │   │       ├── sponsorblock.js         # Theo dõi videoId, yêu cầu bridge lấy segment & tua video
        │   │       └── toast_overlay.js        # Hiển thị thông báo góc màn hình TV gọn nhẹ
        │   ├── java/com/blockadstv/
        │   │   ├── ui/
        │   │   │   ├── MainActivity.kt         # Host WebView, xử lý KeyEvent, AudioFocus, KeepScreenOn
        │   │   │   └── SettingsDialog.kt       # Màn hình cài đặt Native tối ưu cho D-Pad
        │   │   ├── webview/
        │   │   │   ├── TvWebViewFactory.kt     # Cấu hình WebSettings, UA TV, Cookie, Hardware Accel
        │   │   │   ├── TvWebViewClient.kt      # Xử lý URL nội bộ vs OAuth login, fallback inject
        │   │   │   └── ScriptInjector.kt       # Đóng gói & inject JS via WebViewCompat
        │   │   ├── bridge/
        │   │   │   └── AndroidBridge.kt        # @JavascriptInterface an toàn (SponsorBlock & Config)
        │   │   ├── data/
        │   │   │   ├── SettingsRepository.kt   # Jetpack DataStore quản lý AppSettings
        │   │   │   └── SponsorBlockClient.kt   # OkHttp + SHA-256 4-char prefix + JSON parser
        │   │   └── model/
        │   │       ├── AppSettings.kt
        │   │       └── SponsorSegment.kt
        │   └── res/
        │       ├── drawable/
        │       │   └── tv_banner.png           # Banner bắt buộc 320x180dp cho Android TV Launcher
        │       ├── layout/
        │       │   ├── activity_main.xml
        │       │   └── dialog_settings.xml     # Layout hỗ trợ focusable & selector rõ ràng
        │       └── values/
        │           ├── strings.xml
        │           └── themes.xml              # Theme Leanback / NoActionBar tối ưu màn hình TV
        └── test/java/com/blockadstv/
            ├── SponsorBlockClientTest.kt       # Unit test hash prefix & parse segment JSON
            └── KeyEventHandlerTest.kt          # Unit test ánh xạ phím remote
```

### 5.3. Đặc tả kỹ thuật các thành phần quan trọng (Tránh lỗi AI hay mắc)

#### A. Cấu hình `AndroidManifest.xml` chuẩn Android TV
- Thêm `<uses-permission android:name="android.permission.INTERNET" />` và `ACCESS_NETWORK_STATE`.
- Khai báo features:
  - `<uses-feature android:name="android.hardware.touchscreen" android:required="false" />`
  - `<uses-feature android:name="android.software.leanback" android:required="false" />` *(Đặt `required="false"` để vừa cài được trên Android TV chuẩn, vừa test được trên emulator/máy Android thường; vẫn hiển thị trên TV Launcher nhờ category `LEANBACK_LAUNCHER`).*
- Trên `<application>`: khai báo `android:banner="@drawable/tv_banner"`, `android:hardwareAccelerated="true"`, và `android:usesCleartextTraffic="false"`.
- Trên `MainActivity`: thêm cả `CATEGORY_LEANBACK_LAUNCHER` và `CATEGORY_LAUNCHER`, cố định `android:screenOrientation="landscape"`, và `android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|keyboard|navigation"` để tránh reload lại WebView khi cắm bàn phím/remote Bluetooth.

#### B. Cấu hình `WebView` & Bơm JS trước khi trang chạy (Document-Start Injection)
- **User-Agent Spoofing:** `youtube.com/tv` từ chối hoặc chuyển hướng nếu gặp UA mobile. Cần đặt UA giả lập Smart TV / Android TV được hỗ trợ (ví dụ chuỗi UA kiểu SmartTV Cobalt / Tizen / Chrome Desktop TV tương thích tốt với Chromium WebView hiện tại; **khuyến nghị đặt UA có thể cấu hình/cập nhật dễ dàng trong hằng số hoặc Settings** để linh hoạt khi YouTube thay đổi danh sách UA cho phép).
- **WebSettings bắt buộc:**
  - `javaScriptEnabled = true`
  - `domStorageEnabled = true`
  - `databaseEnabled = true`
  - `mediaPlaybackRequiresUserGesture = false` (bắt buộc để video tự phát khi chọn từ danh sách trên TV)
  - `mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW`
  - Bật `CookieManager.getInstance().setAcceptCookie(true)` và `setAcceptThirdPartyCookies(webView, true)` (cần cho luồng đăng nhập Google).
- **Inject JS đúng thời điểm:**
  - Luôn kiểm tra `WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)` từ `androidx.webkit:webkit`.
  - Nếu được hỗ trợ, gọi `WebViewCompat.addDocumentStartJavaScript(webView, bundledScript, setOf("https://www.youtube.com", "https://youtube.com"))` **trước khi** gọi `webView.loadUrl("https://www.youtube.com/tv")`. Việc chạy ở document-start đảm bảo `window.fetch`, `XMLHttpRequest`, và `JSON.parse` bị hook **trước khi** script của YouTube khởi tạo.
  - Có phương án dự phòng cho máy Android cũ (không hỗ trợ `DOCUMENT_START_SCRIPT`): bơm script ở `onPageStarted` (lưu ý giới hạn và ghi log cảnh báo nếu gặp WebView quá cũ).

#### C. Thiết kế Engine Chặn Quảng cáo JS (`innertube_patcher.js` & `ad_dom_fallback.js`)
1. **Hook đa lớp (3 điểm chặn):**
   - `window.fetch`: Chặn response từ các endpoint `/youtubei/v1/player`, `/youtubei/v1/next`, `/youtubei/v1/browse`, `/youtubei/v1/search`, `/youtubei/v1/reel`. Nếu content-type là JSON, parse -> lọc đệ quy -> tạo `new Response(JSON.stringify(cleaned), ...)` giữ nguyên status/headers.
   - `XMLHttpRequest.prototype`: Hook `open` & `send` / getter `responseText` & `response` cho các endpoint InnerTube trên trường hợp YouTube fallback về XHR.
   - `JSON.parse`: YouTube thường nhúng dữ liệu khởi tạo ban đầu (`ytInitialPlayerResponse`, `ytInitialData`) trực tiếp trong HTML/JS và gọi `JSON.parse(...)`. Hook `JSON.parse` giúp lọc sạch quảng cáo ngay từ lần tải trang đầu tiên.
2. **Tối ưu hiệu năng khi duyệt JSON:**
   - **Bắt buộc tiền kiểm tra (Fast-path check):** Trước khi duyệt đệ quy object, với chuỗi JSON thô hãy kiểm tra nhanh sự tồn tại của các từ khóa (`adPlacements`, `playerAds`, `adSlots`, `adSlotRenderer`, `promotedSparkles`, `displayAdRenderer`). Nếu không chứa từ khóa nào, trả về nguyên bản ngay lập tức để không tốn CPU.
   - **Danh sách khóa cần xóa ở root/player response:** `adPlacements`, `playerAds`, `adSlots`, `adBreakParams`, `adBreakHeartbeatParams`.
   - **Danh sách renderer cần cắt bỏ khỏi mảng/object:** `adSlotRenderer`, `promotedSparklesWebRenderer`, `promotedSparklesTextSearchRenderer`, `displayAdRenderer`, `statementBannerRenderer`, `actionCompanionAdRenderer`, `inFeedAdLayoutRenderer`, `bannerPromoRenderer`, `primetimePromoRenderer`.
3. **Lớp Fallback cho SSAI / Quảng cáo lọt lưới (`ad_dom_fallback.js`):**
   - Dùng `MutationObserver` (debounce nhẹ) hoặc `setInterval` chu kỳ hợp lý (ví dụ 500ms chỉ khi đang có `<video>`) để kiểm tra các dấu hiệu quảng cáo đang phát trên UI TV (class `.ad-showing`, `.ad-interrupting`, nút `.ytp-ad-skip-button`, `.ytp-ad-skip-button-modern`, hoặc badge quảng cáo).
   - Khi phát hiện ad đang phát:
     - Tự động lưu trạng thái mute gốc -> đặt `video.muted = true`.
     - Nếu nút Skip xuất hiện và bấm được -> kích hoạt `.click()`.
     - Nếu là ad không nút Skip hoặc SSAI -> thử đặt `video.currentTime = video.duration - 0.1` (chỉ áp dụng khi đang trong trạng thái `.ad-showing` và `isFinite(video.duration)` để tránh tua nhầm video thật!).
     - Khi hết trạng thái ad -> khôi phục `video.muted` về trạng thái ban đầu của người dùng.

#### D. Quy tắc BẮT BUỘC cho SponsorBlock Bridge (Tránh lỗi CORS/CSP)
> [!IMPORTANT]
> **Không bao giờ** gọi `fetch("https://sponsor.ajay.app/...")` trực tiếp từ bên trong JS chạy trên origin `https://www.youtube.com`. Chính sách CORS và Content-Security-Policy (CSP) của YouTube sẽ chặn request này.

**Luồng chuẩn bắt buộc:**
1. JS (`sponsorblock.js`) phát hiện `videoId` đang phát (lấy từ `ytInitialPlayerResponse` / URL `/watch?v=` / InnerTube player response) và thông báo cho Kotlin qua `window.AndroidBridge.fetchSponsorSegments(videoId)`.
2. Kotlin (`SponsorBlockClient.kt`) chạy trên coroutine `Dispatchers.IO`:
   - Kiểm tra xem tính năng SponsorBlock có đang bật trong `DataStore` không.
   - Tính mã băm `SHA-256` của `videoId` (dạng hex lowercase) và lấy **4 ký tự đầu tiên** (`prefix`).
   - Gọi `GET https://sponsor.ajay.app/api/skipSegments/{prefix}?categories=[...]` bằng `OkHttp` (timeout ngắn 5s, có User-Agent rõ ràng).
   - Lọc kết quả trả về đúng với `videoID` khớp hoàn toàn và lưu danh sách segment `[startTime, endTime, category, actionType]`.
3. Kotlin đẩy kết quả về JS trên `Main` thread bằng `webView.evaluateJavascript("window.__onSponsorSegments('${videoId}', ${jsonArray})", null)`.
4. JS lắng nghe sự kiện `timeupdate` của phần tử `<video>`: nếu `currentTime` rơi vào `[startTime, endTime - 0.3]` của một segment cần skip và chưa skip đoạn đó trong phiên xem hiện tại -> đặt `video.currentTime = endTime` và hiển thị Toast thông báo qua `toast_overlay.js`.

#### E. Quản lý Remote TV (`KeyEvent`) & Dialog Cài đặt
- **Lắng nghe phím ở `MainActivity.dispatchKeyEvent(event: KeyEvent)`:**
  - `KEYCODE_MENU` (hoặc `KEYCODE_BOOKMARK` / phím màu trên một số remote) -> Mở `SettingsDialog`.
  - Nhấn giữ `KEYCODE_BACK` (`event.repeatCount > 0` hoặc timer ~800ms khi `ACTION_DOWN` chưa nhả) -> Mở `SettingsDialog` (rất hữu ích vì nhiều remote Android TV hiện đại như Chromecast with Google TV không có phím Menu cứng).
  - Nhấn `KEYCODE_BACK` ngắn:
    - Nếu `SettingsDialog` đang mở -> đóng dialog.
    - Nếu không -> truyền sự kiện Back/Escape xuống WebView (hoặc dùng `webView.evaluateJavascript` mô phỏng nút Back trong UI YouTube TV để đóng video/menu đang mở mà không thoát nhầm app). Chỉ khi đang ở trang chủ (`#/` hoặc không lùi được nữa), nhấn Back 2 lần liên tiếp trong 2 giây mới thoát app.
- **Settings Dialog (`SettingsDialog.kt`):**
  - Mọi `Switch` / `CheckBox` / `Button` phải có `android:focusable="true"` và background selector rõ ràng (viền sáng/đổi màu khi focus) để người dùng TV thấy rõ con trỏ đang đứng ở đâu.

---

## 6. Tóm tắt Kiến trúc Dự phòng (Alternative Blueprints)

Phần này dùng để tham khảo nếu bạn muốn AI xây dựng thêm hoặc chuyển hướng sang mô hình khác sau khi thử nghiệm Phương án 1.

### 6.1. Phương án 2: Native Android TV Client (Kiểu SmartTube)
- **Tech Stack:** Kotlin + **Jetpack Compose for TV** (`androidx.tv:tv-material`, `tv-foundation`) + **AndroidX Media3 (`ExoPlayer`)** + thư viện trích xuất stream (tự build InnerTube client hoặc tích hợp `NewPipeExtractor` kèm cơ chế giải mã PoToken/Cipher).
- **Đặc điểm:** Giao diện hoàn toàn native siêu mượt trên TV 1GB–1.5GB RAM, kiểm soát chi tiết codec (VP9/AV1/HDR), tốc độ phát, âm lượng và SponsorBlock tích hợp thẳng vào `ExoPlayer` timeline.
- **Điểm nghẽn cho AI:** Phải tự xử lý thuật toán giải mã chữ ký stream và PoToken thường xuyên thay đổi từ YouTube; khối lượng UI cần tự code lớn (Home, Search, Subscriptions, Channel, Watch, Comments, Settings).

### 6.2. Phương án 3: Companion App dùng `AccessibilityService` (Auto-Skip & Auto-Mute)
- **Tech Stack:** Kotlin + `AccessibilityService` + `AudioManager` + `WindowManager` (tùy chọn).
- **Cơ chế:** Chạy nền theo dõi ứng dụng `com.google.android.youtube.tv` (hoặc `com.google.android.youtube.googletv`). Đọc cây `AccessibilityNodeInfo` trên màn hình để tìm chữ *"Skip Ad" / "Bỏ qua quảng cáo"* và thực hiện `performAction(AccessibilityNodeInfo.ACTION_CLICK)`, đồng thời gọi `AudioManager.adjustStreamVolume` / mute khi phát hiện nhãn *"Ad" / "Quảng cáo" / "Sponsored"*.
- **Giới hạn:** Không xóa được quảng cáo unskippable (người dùng vẫn phải chờ hết 5–15 giây trong im lặng). Một số firmware Android TV (như Google TV rút gọn) tắt hoặc ẩn mục cài đặt Accessibility trong UI chuẩn, buộc phải bật qua lệnh `adb shell settings put secure enabled_accessibility_services ...`.

---

## 7. Lộ trình Triển khai theo Từng Giai đoạn (Phased Implementation Roadmap)

Để AI làm việc hiệu quả và kiểm soát chất lượng từng phần, hãy triển khai theo đúng **6 giai đoạn** sau (không nhảy cóc):

### Giai đoạn 1: Khởi tạo Dự án & Cấu hình Android TV Leanback
- **Mục tiêu:** Tạo project Gradle Kotlin DSL sạch sẽ, chạy được màn hình khởi đầu trống trên Android TV Emulator.
- **File trọng tâm:** `settings.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `AndroidManifest.xml`, `themes.xml`, `tv_banner.png`.
- **Tiêu chí hoàn thành (Acceptance Criteria):**
  - Build thành công `./gradlew assembleDebug`.
  - App xuất hiện trên Launcher của Android TV Emulator với banner hợp lệ, không yêu cầu màn hình cảm ứng.

### Giai đoạn 2: Lõi WebView, Giả lập Smart TV User-Agent & Điều hướng D-Pad
- **Mục tiêu:** Tải và hiển thị trọn vẹn giao diện `https://www.youtube.com/tv`, điều khiển được bằng phím mũi tên, OK, Back và phát video bình thường.
- **File trọng tâm:** `TvWebViewFactory.kt`, `TvWebViewClient.kt`, `MainActivity.kt`.
- **Tiêu chí hoàn thành:**
  - Truy cập `youtube.com/tv` không bị redirect sang `m.youtube.com` hay trang báo lỗi trình duyệt.
  - Phím D-Pad di chuyển được giữa các thẻ video, nhấn OK mở được video, nhấn Play/Pause hoạt động, nhấn giữ Back hoặc Menu sẵn sàng mở hook Settings.
  - Video phát có tiếng, có hình, màn hình không bị tự tắt khi xem.

### Giai đoạn 3: Engine JS Chặn Quảng cáo InnerTube & Fallback SSAI
- **Mục tiêu:** Chặn quảng cáo pre-roll, mid-roll, feed ads ngay từ tầng dữ liệu và xử lý fallback nếu có ad lọt qua.
- **File trọng tâm:** `ScriptInjector.kt`, `assets/js/innertube_patcher.js`, `assets/js/ad_dom_fallback.js`.
- **Tiêu chí hoàn thành:**
  - `WebViewCompat.addDocumentStartJavaScript` được gọi trước `loadUrl`.
  - Mở các video dài (>15 phút) và các kênh phổ biến có bật kiếm tiền: không hiển thị quảng cáo đầu video và quảng cáo giữa video.
  - Trang Home và Search không còn thẻ "Sponsored / Được tài trợ".
  - Có thể bật/tắt tính năng chặn quảng cáo theo cấu hình từ bridge.

### Giai đoạn 4: Native Bridge, Tích hợp SponsorBlock & Toast Overlay
- **Mục tiêu:** Kết nối JS <-> Kotlin an toàn để lấy dữ liệu SponsorBlock không bị lỗi CORS, tự động bỏ qua đoạn tài trợ và hiển thị thông báo trên màn hình TV.
- **File trọng tâm:** `AndroidBridge.kt`, `SponsorBlockClient.kt`, `SponsorSegment.kt`, `assets/js/sponsorblock.js`, `assets/js/toast_overlay.js`, `SponsorBlockClientTest.kt`.
- **Tiêu chí hoàn thành:**
  - Gọi API `sponsor.ajay.app` thành công qua `OkHttp` dùng 4 ký tự đầu SHA-256 của `videoId`.
  - Tự động tua qua các đoạn `sponsor`/`intro`/`outro` khi xem video có dữ liệu trên SponsorBlock, kèm Toast nhỏ góc dưới/trên màn hình rồi tự ẩn sau 3 giây.
  - Unit test `SponsorBlockClientTest` pass 100%.

### Giai đoạn 5: Màn hình Cài đặt Native & Lưu trữ Cấu hình
- **Mục tiêu:** Hoàn thiện giao diện cài đặt dễ dùng bằng remote TV và lưu trữ bền vững bằng `DataStore`.
- **File trọng tâm:** `SettingsRepository.kt`, `AppSettings.kt`, `SettingsDialog.kt`, `dialog_settings.xml`, `assets/js/config_bridge.js`.
- **Tiêu chí hoàn thành:**
  - Mở được Settings Dialog bằng `KEYCODE_MENU` hoặc nhấn giữ `BACK` (800ms).
  - Các nút trong dialog có hiệu ứng focus rõ ràng khi bấm D-Pad Lên/Xuống.
  - Thay đổi cài đặt (ví dụ tắt SponsorBlock hoặc tắt một category) có hiệu lực ngay lập tức và được giữ nguyên sau khi tắt mở lại app.
  - Có nút xóa Cache/Cookies để đăng xuất/reset khi cần.

### Giai đoạn 6: Tối ưu Bộ nhớ, Kiểm thử Toàn diện & Đóng gói APK
- **Mục tiêu:** Kiểm tra rò rỉ bộ nhớ, hoàn thiện unit tests, build bản Release APK (ký keystore) và kiểm thử sideload trên TV thật.
- **File trọng tâm:** `proguard-rules.pro`, `KeyEventHandlerTest.kt`, `app/build.gradle.kts` (buildTypes release).
- **Tiêu chí hoàn thành:**
  - `./gradlew test` và `./gradlew assembleRelease` chạy sạch không lỗi.
  - Đã bật ProGuard/R8 an toàn (giữ lại các class/method có `@JavascriptInterface` bằng `@Keep` hoặc rule trong `proguard-rules.pro`!).
  - Cài đặt và chạy ổn định trên thiết bị Android TV thật hoặc Emulator trong ít nhất 30 phút liên tục.

---

## 8. Kế hoạch Kiểm thử & Cài đặt lên Android TV (Testing & Deployment)

### 8.1. Môi trường Phát triển & Debug
- **Android Studio TV Emulator:** Tạo AVD chọn category **TV** -> **Television (1080p)** -> System Image **Android TV API 33 hoặc 34 (x86_64)** có Google APIs.
- **Debug WebView từ máy tính (Quan trọng nhất):**
  - Trong `TvWebViewFactory.kt`, chỉ bật debug ở bản debug:
    ```kotlin
    if (BuildConfig.DEBUG) {
        WebView.setWebContentsDebuggingEnabled(true)
    }
    ```
  - Mở Chrome trên PC, truy cập `chrome://inspect/#devices` -> chọn `inspect` để xem trực tiếp **Console log**, **Network** (kiểm tra response `/youtubei/v1/player` đã bị lọc chưa) và **DOM Elements** bên trong Android TV WebView.

### 8.2. Cài đặt (Sideload) lên Android TV thật qua ADB Wi-Fi
1. Trên Android TV: Vào **Cài đặt (Settings) -> Thiết bị (Device Preferences) -> Giới thiệu (About)** -> nhấn 7 lần vào **Số bản dựng (Build)** để bật Tùy chọn nhà phát triển (Developer Options).
2. Vào **Tùy chọn nhà phát triển** -> bật **Gỡ lỗi qua mạng / ADB Debugging (Network/USB)**.
3. Xem địa chỉ IP của TV (ví dụ `192.168.1.50`), chạy trên máy tính:
   ```powershell
   adb connect 192.168.1.50:5555
   adb install -r .\app\build\outputs\apk\debug\app-debug.apk
   ```
   *(Lưu ý: Khi cài đặt lần đầu, TV sẽ hiện popup hỏi cho phép kết nối gỡ lỗi từ máy tính, chọn "Luôn cho phép").*

### 8.3. Checklist Kiểm thử Bắt buộc (Test Cases)
- [ ] **TC-01 (Pre-roll):** Mở 5 video trending/âm nhạc/review công nghệ khác nhau -> không hiện bất kỳ video quảng cáo nào trước khi nội dung chạy.
- [ ] **TC-02 (Mid-roll):** Mở một video dài >20 phút, tua qua các mốc vàng/giữa video -> không bị chèn quảng cáo giữa chừng.
- [ ] **TC-03 (Feed & Search Ads):** Cuộn trang chủ và tìm kiếm từ khóa thương mại (ví dụ "laptop", "hosting", "tai nghe") -> không có thẻ `Sponsored` ở đầu kết quả.
- [ ] **TC-04 (Live & Shorts):** Phát thử livestream và YouTube Shorts -> phát bình thường, không bị script fallback tua nhầm.
- [ ] **TC-05 (SponsorBlock):** Mở video có segment trên SponsorBlock -> tự động tua qua đoạn tài trợ đúng thời điểm và hiện Toast thông báo.
- [ ] **TC-06 (D-Pad & Back):** Thử mọi thao tác chỉ bằng phím mũi tên, Enter và Back; Back từ Settings đóng Settings; Back từ màn hình chính hỏi xác nhận thoát chứ không văng app đột ngột.
- [ ] **TC-07 (Login Persistence):** Đăng nhập tài khoản Google -> tắt hẳn app (`Force Stop`) -> mở lại -> vẫn giữ nguyên trạng thái đã đăng nhập.
- [ ] **TC-08 (Keep Screen On & Memory):** Để video phát liên tục 30 phút -> màn hình TV không bị tắt/screensaver che mất, RAM không tăng vọt gây crash.

---

## 9. Chỉ dẫn & Bộ Prompt Chuẩn để Dùng AI Hoàn thiện Dự án

### 9.1. Bộ Quy tắc Cứng dành cho AI Coding Agent (AI Rules)
Khi làm việc với bất kỳ AI nào (trong IDE hoặc chat), hãy yêu cầu AI tuân thủ tuyệt đối các quy tắc sau:
1. **Không tự ý đổi kiến trúc:** Chỉ triển khai theo Phương án 1 (Hybrid WebView + Document-Start JS Patcher + Kotlin Bridge) trừ khi người dùng yêu cầu khác. **Cấm** viết code `VpnService`, DNS blocker hoặc proxy MITM.
2. **Bảo vệ `@JavascriptInterface` khỏi R8/ProGuard:** Mọi phương thức cầu nối JS-Kotlin phải được đánh dấu `@Keep` và `@JavascriptInterface`, và mọi thao tác gọi `webView.evaluateJavascript` từ Kotlin phải chạy trên Main thread (`runOnUiThread` / `Dispatchers.Main`).
3. **Không gọi API bên thứ 3 trực tiếp từ JS WebView:** Mọi HTTP request tới `sponsor.ajay.app` (hoặc API ngoài YouTube) phải đi qua `AndroidBridge` -> `OkHttp` ở tầng Kotlin để tránh lỗi CORS/CSP.
4. **Hiệu năng WebView:** Khi hook `JSON.parse` hoặc `fetch`, luôn kiểm tra chuỗi thô trước khi duyệt đệ quy; không dùng `MutationObserver` quét `subtree: true` với thao tác nặng trên toàn bộ `document` mà không debounce/kiểm tra điều kiện.
5. **Tôn trọng vòng đời TV & D-Pad:** Mọi thành phần UI native phải focusable bằng D-Pad; không sử dụng thành phần phụ thuộc thao tác vuốt cảm ứng.
6. **Bắt buộc kiểm chứng sau mỗi giai đoạn:** Sau khi viết code cho mỗi phase, AI phải tự chạy lệnh build/test (`./gradlew test`, `./gradlew assembleDebug`) và xác nhận thành công trước khi chuyển phase tiếp theo.

### 9.2. Bộ Prompt Copy-Paste Theo Từng Bước

Bạn có thể copy lần lượt các prompt dưới đây để giao việc cho AI trong thư mục `d:\BlockAdsTV`:

#### Prompt 0 — Nạp ngữ cảnh dự án (Chạy đầu tiên)
> Hãy đọc kỹ file `PROJECT_ANALYSIS.md` trong thư mục dự án. Đây là bản thiết kế kiến trúc và đặc tả chính thức cho dự án **BlockAdsTV** (ứng dụng chặn quảng cáo YouTube trên Android TV theo Phương án 1: Hybrid WebView + Document-Start JS Patcher + SponsorBlock).
> Hãy xác nhận bạn đã hiểu toàn bộ các quy tắc cứng ở Mục 9.1 (đặc biệt là không dùng VPN/DNS, xử lý SponsorBlock qua Native Bridge để tránh CORS, hỗ trợ 100% D-Pad, và dùng ProGuard `@Keep` cho Bridge). Chưa viết code vội — hãy kiểm tra xem máy hiện tại đã có Android SDK / Gradle / JDK chưa và tóm tắt kế hoạch thực hiện Giai đoạn 1.

#### Prompt 1 — Triển khai Giai đoạn 1 (Scaffold & Manifest Android TV)
> Dựa theo `PROJECT_ANALYSIS.md` (Mục 5.2, 5.3.A và Giai đoạn 1), hãy khởi tạo cấu trúc dự án Android Kotlin (Gradle Kotlin DSL + `libs.versions.toml`) trong `d:\BlockAdsTV`.
> Yêu cầu:
> - `minSdk = 24`, `targetSdk = 35`, package `com.blockadstv`.
> - Khai báo đầy đủ `AndroidManifest.xml` cho Android TV (`LEANBACK_LAUNCHER`, `touchscreen required=false`, `leanback required=false`, `android:banner`, `hardwareAccelerated=true`, `screenOrientation=landscape`).
> - Tạo vector/drawable placeholder cho `tv_banner.png` (hoặc XML banner tương thích 320x180dp) và `MainActivity.kt` cơ bản.
> - Chạy `./gradlew assembleDebug` để xác nhận build thành công.

#### Prompt 2 — Triển khai Giai đoạn 2 (WebView Core, TV UA & D-Pad)
> Dựa theo `PROJECT_ANALYSIS.md` (Mục 5.3.B, 5.3.E và Giai đoạn 2), hãy triển khai `TvWebViewFactory.kt`, `TvWebViewClient.kt` và hoàn thiện `MainActivity.kt`:
> - Tải `https://www.youtube.com/tv` với Smart TV User-Agent phù hợp để không bị chuyển hướng sang bản mobile.
> - Bật JavaScript, DOM Storage, Cookie persistence, `mediaPlaybackRequiresUserGesture = false`, `FLAG_KEEP_SCREEN_ON`, và `WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)`.
> - Xử lý `KeyEvent` cho D-Pad, Media keys, phím `BACK` (điều hướng lùi trong YouTube TV hoặc nhấn 2 lần để thoát), và long-press `BACK` (800ms) / `MENU` để gọi hook mở Settings.
> - Dọn dẹp WebView đúng vòng đời ở `onDestroy()`.
> - Chạy `./gradlew assembleDebug` kiểm tra.

#### Prompt 3 — Triển khai Giai đoạn 3 (JS Ad-Block Engine)
> Dựa theo `PROJECT_ANALYSIS.md` (Mục 5.3.B, 5.3.C và Giai đoạn 3), hãy triển khai `ScriptInjector.kt` và 2 file JS trong `app/src/main/assets/js/`:
> 1. `innertube_patcher.js`: Hook `window.fetch`, `XMLHttpRequest`, và `JSON.parse` ở thời điểm document-start (`WebViewCompat.addDocumentStartJavaScript` kèm kiểm tra `WebViewFeature.DOCUMENT_START_SCRIPT`). Áp dụng fast-path check chuỗi trước khi duyệt đệ quy để loại bỏ `adPlacements`, `playerAds`, `adSlots`, `adBreakParams`, `adBreakHeartbeatParams` và các renderer quảng cáo trên feed/search.
> 2. `ad_dom_fallback.js`: CSS ẩn các banner quảng cáo còn sót và cơ chế theo dõi trạng thái ad đang phát (kể cả SSAI) để tự động mute + click nút skip hoặc tua qua đoạn ad an toàn, khôi phục mute sau khi hết ad.
> Đảm bảo code JS gọn, chịu lỗi tốt (`try/catch`), không làm crash player của YouTube TV. Sau đó build kiểm tra `./gradlew assembleDebug`.

#### Prompt 4 — Triển khai Giai đoạn 4 (Native Bridge, SponsorBlock & Toast)
> Dựa theo `PROJECT_ANALYSIS.md` (Mục 5.3.D và Giai đoạn 4), hãy triển khai:
> - `SponsorSegment.kt` và `SponsorBlockClient.kt` sử dụng `OkHttp`: băm `videoId` sang SHA-256 hex lowercase, lấy 4 ký tự đầu, gọi `https://sponsor.ajay.app/api/skipSegments/{prefix}`, parse và lọc đúng segment của `videoId`.
> - `AndroidBridge.kt` với `@Keep` và `@JavascriptInterface` để JS yêu cầu lấy segment (chạy trên `Dispatchers.IO`, trả kết quả về `Main` thread qua `evaluateJavascript`).
> - `assets/js/sponsorblock.js` và `assets/js/toast_overlay.js`: Theo dõi `videoId` và `timeupdate`, tự động skip đoạn tài trợ theo danh mục đang bật và hiển thị Toast nhẹ ở góc màn hình TV.
> - Viết `SponsorBlockClientTest.kt` và chạy `./gradlew test` + `./gradlew assembleDebug`.

#### Prompt 5 — Triển khai Giai đoạn 5 (Native Settings Overlay & DataStore)
> Dựa theo `PROJECT_ANALYSIS.md` (Mục 4.1 FR-06, Mục 5.3.E và Giai đoạn 5), hãy triển khai:
> - `AppSettings.kt` và `SettingsRepository.kt` dùng Jetpack `DataStore` Preferences.
> - `assets/js/config_bridge.js` đồng bộ cấu hình từ `AndroidBridge` vào bộ lọc JS ngay khi khởi tạo và mỗi khi người dùng thay đổi cài đặt.
> - `SettingsDialog.kt` + `dialog_settings.xml`: Giao diện cài đặt Dark theme cho TV, hỗ trợ focus D-Pad rõ ràng (bật/tắt AdBlock, bật/tắt SponsorBlock, chọn từng category SponsorBlock, bật/tắt Toast, nút Clear Cache & Cookies).
> - Kết nối thao tác nhấn phím `MENU` hoặc nhấn giữ `BACK` trong `MainActivity` để mở dialog.
> - Chạy `./gradlew test` và `./gradlew assembleDebug`.

#### Prompt 6 — Triển khai Giai đoạn 6 (Tối ưu, Release Build & Hoàn thiện Tài liệu)
> Dựa theo `PROJECT_ANALYSIS.md` (Mục 7 Giai đoạn 6 và Mục 8), hãy rà soát toàn bộ codebase:
> - Bổ sung `proguard-rules.pro` đảm bảo giữ nguyên `AndroidBridge` và các model JSON/DataStore khi bật `isMinifyEnabled = true` cho bản `release`.
> - Bổ sung `KeyEventHandlerTest.kt` (hoặc unit test cho logic xử lý phím Back/Long-press) và kiểm tra rò rỉ bộ nhớ / warning của Lint (`./gradlew lintDebug`).
> - Viết `README.md` ngắn gọn hướng dẫn build APK và cài lên Android TV qua `adb connect`.
> - Chạy `./gradlew test` và `./gradlew assembleRelease` (hoặc `assembleDebug` nếu chưa có keystore) và báo cáo kết quả chi tiết.

---

## 10. Lưu ý Pháp lý, Chính sách & Bảo trì (Legal, Compliance & Maintenance)

### 10.1. Chính sách & Phạm vi sử dụng
- **Không thể phát hành lên Google Play Store:** Ứng dụng can thiệp/chặn quảng cáo trên dịch vụ YouTube vi phạm Điều khoản Dịch vụ của YouTube và Chính sách Nhà phát triển Google Play (mục can thiệp ứng dụng/dịch vụ khác và chặn kiếm tiền của bên thứ ba).
- **Phạm vi dự án:** Chỉ dành cho mục đích **học tập, nghiên cứu kỹ thuật và sử dụng cá nhân trên thiết bị của chính bạn** thông qua cài đặt thủ công (sideload APK).
- **Không nhúng tài sản độc quyền:** Không sao chép logo, biểu tượng hay tên thương hiệu YouTube chính thức làm icon ứng dụng.

### 10.2. Chiến lược Bảo trì khi YouTube thay đổi
1. **Khi YouTube đổi tên trường quảng cáo trong InnerTube JSON:** Chỉ cần kiểm tra JSON từ `/youtubei/v1/player` bằng `chrome://inspect`, bổ sung tên khóa mới vào mảng cấu hình trong `innertube_patcher.js`.
2. **Khi `youtube.com/tv` chặn User-Agent cũ:** Cập nhật chuỗi Smart TV User-Agent trong cấu hình `TvWebViewFactory.kt` (có thể thêm mục chọn/nhập UA trong Settings nâng cao để đổi nhanh không cần build lại).
3. **Khi SSAI tăng cường:** Tinh chỉnh bộ nhận diện DOM/player trong `ad_dom_fallback.js` (theo dõi các thuộc tính mới của `<video>` và overlay quảng cáo trên giao diện TV).
