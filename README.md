<h1 align="center">AstralParty-XingShu-Android</h1>

<h3 align="center">Standalone Kotlin / Jetpack Compose Pure Launcher for <em>Astral Party</em> on Android</h3>

<p align="center">
  <strong>Main Desktop &amp; Web Repository: <a href="https://github.com/Breezecaresses/AstralParty-XingShu">AstralParty-XingShu</a> &nbsp;|&nbsp; QQ Group: <code>1080908767</code> &nbsp;|&nbsp; <a href="https://discord.gg/dxVS6ZF393">Discord</a></strong>
</p>

<p align="center">
  <img src="assets/xingshu.svg" width="128" alt="AstralParty-XingShu-Android" />
</p>

<p align="center">
  <a href="https://github.com/Breezecaresses/AstralParty-XingShu-Android/releases"><img src="https://img.shields.io/github/v/release/Breezecaresses/AstralParty-XingShu-Android?include_prereleases&label=android-release&color=3b82f6" alt="Android Release" /></a>
  <img src="https://img.shields.io/badge/Android-Kotlin%20%7C%20Compose%20M3-7f52ff.svg" alt="Kotlin Compose" />
  <img src="https://img.shields.io/badge/Privilege-Shizuku%20%7C%20Wireless%20ADB-10b981.svg" alt="Shizuku Wireless ADB" />
  <img src="https://img.shields.io/badge/Runtime-C%23%20%7C%20Unity%202022.3-purple.svg" alt="C# Unity" />
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Source%20Available-blue.svg" alt="License" /></a>
</p>

<p align="center">
  <a href="https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/assets/launcher-runtime/android-releases/v0.4.6/XingShu_Android_0.4.6.apk">⚡ EdgeOne CDN Direct APK (v0.4.6)</a> ·
  <a href="https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/assets/launcher-runtime/android-releases/v0.4.6/XingShu_Android_0.4.6.zip">Direct Bundle ZIP</a> ·
  <a href="https://github.com/Breezecaresses/AstralParty-XingShu-Android/releases/latest">GitHub Releases</a> ·
  <a href="https://github.com/Breezecaresses/AstralParty-XingShu">🖥️ Main Desktop / Web Repo</a> ·
  <a href="https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/">🌐 Web Workshop</a> ·
  <a href="README.md">English</a> · <a href="README_CN.md">简体中文</a>
</p>

> [!IMPORTANT]
> This repository is dedicated exclusively to **AstralParty-XingShu on Android** for faster mobile-specific iteration and bug fixes. For **Windows Desktop (Tauri / Rust)** and **Web Workshop**, see the main repository **[Breezecaresses/AstralParty-XingShu](https://github.com/Breezecaresses/AstralParty-XingShu)**.

---

## Highlights

- **Card-Mod Multi-Path / Hot-Reload & Install UX Hardening + Emma Hide-UI Eye (v0.4.6 / `preview9.18`)**: Fixes Android `modimg` / `custom_cards` multi-path external-storage resolution, FUSE-safe recursive scanning, diagnostic logging, and foreground focus hot-reload/redraw; adds clear privilege-disconnected cache alerts, restart guidance, `static-portraits` dependency warnings, dual-platform ZIP guard, and Workshop card detail navigation fix; adds Collab Hero **Emma** native-style hide-UI eye toggle under **Hero Tools** (`hero-tools`), fixes `BallGiftBox` Android IL2CPP crash, and eliminates high-speed card-play delay inflation & sync disk I/O stutter.
- **Native Fine Skin Pack (`skin_pack`), Scrollable Dialogs & OPPO ColorOS Self-Update Fix (v0.4.2 / `preview9.13`)**: Fixes dialog scrolling/button clipping on compact screens and upgrades in-app self-update to Android `PackageInstaller.Session` streaming (eliminating ColorOS "corrupted package" false errors, with direct browser download fallback); adds native `xingshu/skins/` universal PC+PE skin pack management paired with `android-preview9.13`'s zero-stutter **SkinEngine** runtime.
- **Desktop XingShu Hub 1:1 Mobile Port (v0.4.2–v0.4.6)**: Rebuilt around the 4-tab Paper/Night architecture (`Home / Mods / Data / Tools` + pushable sub-pages + tablet side rail), custom square-corner vector glyphs, persistent dark bottom launch dock, and unified Settings/Dual-Account top bar.
- **In-App Feedback Center, Redacted Diagnostic ZIP & Unified Version Checks (v0.4.1 / Android PR #2)**: Shared feedback board & admin triage across Desktop, Android and Web, per-account drafts, one-click redacted diagnostic ZIP export, `xingshu://feedback` deep link, and unified post-update game checks.
- **Pure Launcher & Independent Runtime Hot-Updates**: Zero APK repackaging; installs verified core runtime (`android-preview9.18`) via Root, Wireless/USB ADB, or Shizuku with lossless restore and zero-privilege in-game hot updates.
- **47 Official Modules, Zero-Lag Toggling & Mod Presets**: Interactive fixed-slot Home ModBoard, mobile-rewritten plain-language bullet descriptions (integrating PR #1 + 4096-char batch CSV fix), status filters, batch undo, preset save/apply, and `FastModuleShell` + 0ms optimistic coalesced writes.
- **Data Center, Offline 4-Book Codex & Custom Card Art**: Dual-account SSO WebView portal (Replay Analyzer, Global Stats, Player UID Lookup, Account Hub), offline Codex (38 characters, 79 cards, 100 chips, 30 maps), and dual-tab **Game Look** workbench (**Lobby Background** + **Custom Card Art**).
- **Live Workshop & Instant Foreground Web Auth**: Full-screen Workshop mod detail pages with 436 character emote reactions, plus instant `< 0.4s` foreground resume sync after browser authorization.

---

## Build

```powershell
python tools/build_android_installer.py --help
```

See [ANDROID_PHONE_INSTALL.md](docs/guides/ANDROID_PHONE_INSTALL.md) for device setup and troubleshooting, and [LICENSE](LICENSE) for usage terms.
