<h1 align="center">AstralParty-XingShu-Android（星枢手机版）</h1>

<h3 align="center">《吉星派对 / Astral Party》安卓端独立 Compose 纯启动器</h3>

<p align="center">
  <strong>桌面端 / 网页版主仓库：<a href="https://github.com/Breezecaresses/AstralParty-XingShu">AstralParty-XingShu</a> &nbsp;|&nbsp; QQ 群：<code>1080908767</code> &nbsp;|&nbsp; <a href="https://discord.gg/dxVS6ZF393">Discord</a></strong>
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
  <a href="https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/assets/launcher-runtime/android-releases/v0.4.5/XingShu_Android_0.4.5.apk">⚡ 国内高速直链下载 v0.4.5 APK</a> ·
  <a href="https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/assets/launcher-runtime/android-releases/v0.4.5/XingShu_Android_0.4.5.zip">国内直链整合包 ZIP</a> ·
  <a href="https://github.com/Breezecaresses/AstralParty-XingShu-Android/releases/latest">GitHub Releases</a> ·
  <a href="https://github.com/Breezecaresses/AstralParty-XingShu">🖥️ 返回电脑端主仓库</a> ·
  <a href="https://astralparty-xingshu.lanxichaxu.cn/xingshu-hub/">🌐 在线网页工坊</a> ·
  <a href="README.md">English</a> · <a href="README_CN.md">简体中文</a>
</p>

> [!IMPORTANT]
> 本仓库专为 **安卓手机版（PE）** 独立维护与高频迭代；**Windows 桌面端启动器（Tauri/Rust）** 与 **在线网页版** 请前往主仓库 **[Breezecaresses/AstralParty-XingShu](https://github.com/Breezecaresses/AstralParty-XingShu)**。

---

## 核心特性

- **卡牌/立绘模组多路径热重载与安装体验加固 + 艾玛发牌小眼睛隐藏（v0.4.5 / `preview9.17`）**：修复安卓 `modimg/` 与 `custom_cards/` 多路径外部存储回退、FUSE 递归扫描与切回前台实时重绘；强化未授权仅缓存拦截提醒、安装重启指引、「立绘替换」关闭依赖提醒、全端双平台包误写 PC 资源防护与工坊卡片「详情」跳转；「角色专属」新增樱羽艾玛发牌页面原生小眼睛隐藏，并同步修复 `BallGiftBox` 安卓 IL2CPP 崩溃与高倍速出牌停顿/磁盘卡顿问题。
- **原生支持星枢精细皮肤包（`skin_pack`）与弹窗/OPPO 更新安装修复（v0.4.2 / `preview9.13`）**：修复部分机型更新弹窗无法滚动、按钮被遮挡的问题，并将应用内自更新升级为系统 `PackageInstaller.Session` 流式提交（解决 OPPO/ColorOS 误报「安装包已损坏」并内置浏览器直下兜底）；同时原生支持 `xingshu/skins/` PC+PE 通用精细皮肤包安装管理，配套 `1.0.0-android-preview9.13` 上线 **SkinEngine** 精细皮肤框架与移动端零卡顿音频/显存/特效重构。
- **电脑版星枢 Hub 1:1 移动移植架构（v0.4.2–v0.4.5）**：完整移植桌面端「纸 / 夜」4 主标签结构（`主页 / 模组 / 数据 / 工具` + 独立二级页面栈 + 平板侧边导航轨）、全套官方实心矢量图标、常驻暗色底部启动坞与统一双账号/设置顶栏。
- **应用内反馈中心、一键脱敏诊断包与统一版本检查（v0.4.1 / 安卓 PR #2）**：应用内直接读写与电脑端/网页端共享的反馈清单，支持管理员直连回复、按账号隔离草稿、一键导出自动脱敏诊断 ZIP、`xingshu://feedback` 局内直达及更清晰的游戏版本自检。
- **纯净启动 + 独立核心框架热更新**：不侵入修改游戏签名；接入 Root / 无线调试 ADB / Shizuku 后一键安装与校验 **`1.0.0-android-preview9.17`**，支持无损还原官方原版、跨小热修与多渠道的智能局内直连热更新。
- **47 项官方功能模块、极速 0ms 开关与模组方案预设**：主页固定格位模组棋盘、支持全部/已启/未启筛选与移动端口语化条列说明（含社区 PR #1 精华合并）、多套模组方案一键保存/切换与撤销；新增 `FastModuleShell` + 0ms 乐观批写队列，彻底消除旧版开关卡顿。
- **数据中心、离线 4 册图鉴与游戏外观（自定义大厅背景 + 自定义手牌）**：内置免二次登录同步双账号的官方数据 WebView（回放分析 / 全服统计 / 玩家战绩 UID 查询 / 星枢主页），离线 38 角色 / 79 卡牌 / 100 筹码 / 30 地图图鉴；「游戏外观」升级双标签，新增手机端完整 **自定义手牌** 编辑器与原版/自定义对比裁剪。
- **实时工坊与角色表情回应**：内置星枢模组工坊全屏详情页（适配 `.xspkg`、社区 `.dll` 插件与 `modimg/` 贴图包）、星枢平台账号登录/注册、网页授权前台秒级同步与 436 枚角色贴图表情回应。

---

## 目录结构

```text
AstralParty-XingShu-Android/
├── AndroidInstaller/                 # Kotlin + Jetpack Compose M3 安卓启动器工程
│   ├── app/                          # UI、Shizuku/ADB 引擎、工坊与游戏自定义客户端
│   └── localadb/                     # 本机无线 / USB ADB 配对与通信库
├── XingShu-Dev/                      # 游戏内 C# Unity 运行时源码（安卓兼容性校验）
│   ├── src/XingShu.Runtime/
│   └── tools/
├── tools/                            # 安卓运行库打包、APK 构建签名与更新清单工具
├── docs/
│   ├── guides/ANDROID_PHONE_INSTALL.md
│   └── records/RELEASE_0.2.1.md
└── LICENSE
```

---

## 本地构建

- 环境要求：JDK 17+、Android SDK（`compileSdk 35` / `build-tools 35.0.0`）、Gradle 8.9、Python 3.x。

```powershell
python tools/build_android_installer.py --help
```

详细手机端安装与还原说明请参阅 [ANDROID_PHONE_INSTALL.md](docs/guides/ANDROID_PHONE_INSTALL.md)。

---

## 免责声明与许可条款

- 本仓库与主仓库共同遵循 [AstralParty-XingShu 许可与合理使用条款](LICENSE)。
- 仓库内不包含任何游戏专有 DLL、原版商业资源、签名密钥库或账号凭据。
