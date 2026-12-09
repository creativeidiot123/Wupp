<div align="center">

<br/>

<img src="app/src/main/res/drawable/wupp_logo.png" alt="Wupp logo" width="112" />

# Wupp

**A clean WhatsApp companion app for Android with privacy switches, AMOLED design, and native calls.**

<br/>

[![Latest Release](https://img.shields.io/github/v/release/creativeidiot123/Wupp?style=for-the-badge&labelColor=0d1117&color=2BC46D)](https://github.com/creativeidiot123/Wupp/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/creativeidiot123/Wupp/total?style=for-the-badge&labelColor=0d1117&color=1f6feb)](https://github.com/creativeidiot123/Wupp/releases)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&labelColor=0d1117)](https://github.com/creativeidiot123/Wupp/releases/latest)
[![License](https://img.shields.io/github/license/creativeidiot123/Wupp?style=for-the-badge&labelColor=0d1117&color=8957e5)](LICENSE)

<br/>

[**Download**](#download) · [**Screenshots**](#screenshots) · [**Features**](#features) · [**Build**](#for-developers)

</div>

> [!IMPORTANT]
> **Keep official WhatsApp installed.** Wupp links as a companion device, not a replacement. You still need the official app to verify your account, start chats with unknown numbers, and keep your linked session alive.

---

## <a id="screenshots"></a>Screenshots

<div align="center">
  <img src="assets/screenshots/privacy.png" alt="Wupp privacy settings" width="48%" />
  <img src="assets/screenshots/calls.png" alt="Wupp call settings" width="48%" />
</div>

---

## <a id="features"></a>Features

### Privacy
- **Ghost Mode:** Freeze your last seen and stay hidden while online.
- **Hide Ticks & Typing:** Control read ticks, voice-note played ticks, and typing/recording status globally or per chat.
- **Keep Deleted Messages:** Save deleted messages, statuses, and edit history locally.
- **App & Chat Lock:** Lock the app or individual chats, and hide contact names and profile photos inside chats.

### Calls & Media
- **In-App Voice & Video Calls:** Native encrypted calls inside Wupp with a draggable corner self-preview.
- **View-Once Media:** Open and send view-once photos, videos, and voice notes.
- **Better Photos & Voice Notes:** Send multiple photos/videos with captions, pause and resume voice notes, and transcribe audio offline.

### Look & Feel
- **AMOLED & Glass UI:** A pure-black theme with translucent bars and popups.
- **Custom Home Screen:** Choose home layouts, customize colors, and hide tabs you don't use.
- **Stickers:** Create custom stickers and keep favorites saved locally.

### Handy Extras
- **Better Groups:** Mention autocomplete, member quick cards, and group-management helpers.
- **Locations, Contacts & QR:** Map previews, location sharing, contact cards, and QR scanning/sharing.
- **Scheduled Messages & Drafts:** Schedule messages and keep unsent drafts per chat.
- **Multi-Account & Easy Updates:** Switch between accounts and install signed updates inside the app.

---

## <a id="download"></a>Download

[![Download Latest APK](https://img.shields.io/badge/Download_APK-GitHub_Releases-2BC46D?style=for-the-badge&logo=github&logoColor=white)](https://github.com/creativeidiot123/Wupp/releases/latest)

1. Keep official WhatsApp installed and logged in.
2. Download and install the latest APK from [Releases](https://github.com/creativeidiot123/Wupp/releases/latest).
3. Complete setup, then link Wupp from **Linked devices** in official WhatsApp using a QR code or phone link code.

Wupp targets Android 8.0 (API 26) and newer. Most modern phones use the `arm64-v8a` APK; the universal build is available where needed.

---

## Privacy & Safety

Wupp is designed to keep your conversations and data on your device. Review the source code and permissions, and make your own assessment before using any unofficial WhatsApp companion client.

Unofficial companion clients may violate WhatsApp's Terms of Service and can carry a risk of account restrictions. Use at your own risk, and keep the official WhatsApp app installed.

---

## <a id="for-developers"></a>For Developers

- `app/` contains the Kotlin + Jetpack Compose Android application.
- `rustbridge/` contains the Rust JNI bridge.
- The Android application ID is `com.wupp.app`; the minimum SDK is 26.

Build requirements include the Android SDK and NDK, JDK 17+, Gradle, and the Rust Android target for the ABI you are building.

```bash
bash rustbridge/build-android.sh
gradle assembleDebug
```

---

## Disclaimer

Wupp is an independent, source-available app and is not affiliated with or endorsed by WhatsApp LLC or Meta Platforms, Inc. Use of unofficial companion clients may violate WhatsApp's Terms of Service and may result in account restrictions.

## Credits & License

Built with [whatsapp-rust](https://github.com/oxidezap/whatsapp-rust), Jetpack Compose, Material 3, Room, Media3, CameraX, and Coil. See [LICENSE](LICENSE) for licensing terms.
