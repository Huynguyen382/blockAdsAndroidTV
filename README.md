# BlockAdsTV

Ad-free Android TV / Google TV streaming client built with a **Hybrid WebView + Document-Start JS InnerTube Patcher + Native SponsorBlock Bridge** architecture (no `VpnService`, no DNS sinkhole, no MITM proxy).

## Features
- **Ad Blocking (InnerTube + DOM/SSAI Fallback):** Hooks `fetch`, `XMLHttpRequest`, and `JSON.parse` at document-start to strip video and feed ad payloads, plus a safe DOM/video fallback for SSAI ads.
- **SponsorBlock Integration:** Fetches skip segments via a Kotlin `OkHttp` bridge using only the 4-character SHA-256 hash prefix of `videoId` (avoids CORS/CSP issues).
- **100% TV Remote / D-Pad UX:** Full D-Pad, Enter, Media key, Back (history / double-press exit), and Menu / long-press Back settings overlay support.
- **Android TV Leanback Ready:** Declares `LEANBACK_LAUNCHER`, `320x180` banner, landscape lock, hardware acceleration, and `touchscreen required="false"`.

## Build & Test
```powershell
.\gradlew.bat test
.\gradlew.bat assembleDebug
.\gradlew.bat assembleRelease
```

## Sideload via ADB
```powershell
adb connect <TV_IP>:5555
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

## Project Specs
See [PROJECT_ANALYSIS.md](PROJECT_ANALYSIS.md) for the full architecture blueprint and test checklist.
