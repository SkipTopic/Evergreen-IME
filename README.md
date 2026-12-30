<p align="center"><img src="res/drawable/icon.png" width="112" alt="常青输入法图标"></p>

<h1 align="center">常青输入法（Evergreen IME）</h1>

<p align="center">给老安卓手机用的轻量汉语拼音输入法 · Android 2.0.1 及以上（minSdk 6）</p>

<p align="center">
  <a href="https://github.com/SkipTopic/Evergreen-IME/releases/latest"><img src="https://img.shields.io/github/v/release/SkipTopic/Evergreen-IME?label=release" alt="GitHub release"></a>
  <img src="https://img.shields.io/badge/Android-2.0.1%2B-brightgreen" alt="Android 2.0.1+">
  <img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="Apache-2.0">
</p>

常青输入法（Evergreen IME）是一个面向老安卓设备（Android 2.0.1 ~ 4.4.4）的轻量汉语拼音输入法：纯 Java 实现、不依赖 AndroidX/Kotlin/Compose、没有原生库，安装包约 **4.7MB**，在只有 512MB 内存、单核 CPU 的老手机上也能流畅打字。

它基于老同文 [`osfans/trime-legacy`](https://github.com/osfans/trime-legacy)（Apache License 2.0）改造，包名 `com.skiptopic.evergreen`，应用名 **常青输入法**。

## 下载

- 最新版 Release：https://github.com/SkipTopic/Evergreen-IME/releases/latest
- **v1.0.0 APK**（4,909,684 字节 ≈ 4.68MB）：[Evergreen-IME-1.0.0.apk](https://github.com/SkipTopic/Evergreen-IME/releases/download/v1.0.0/Evergreen-IME-1.0.0.apk)
  - 版本：1.0.0（versionCode 2）
  - 包名：`com.skiptopic.evergreen`
  - 兼容：Android 2.0.1 及以上（minSdk 6 / targetSdk 21，纯 Java，32/64 位通用）
  - SHA-256：`36119A71DD2E6C46E76CEC49BF94A9B63CFF55D246AFCB84CDE10BF704616603`
  - 签名：测试签名（`trime-debug.keystore`）

## 功能

- **键盘**：按手绘布局做的 4 行 26 键（无顶排数字），带长按符号提示、按键预览气泡、震动/按键音开关；底部「符 / 中英 / 逗号 / 语音（空格）/ 句号 / 回车」。
- **汉语拼音输入**：全拼连续输入，自动切分音节（如 `xian` 可出「先 / 西安」），支持简拼（如 `nh` → 你好、女孩…）；候选按词频排序、左右箭头翻页。
- **词库**：AOSP 谷歌拼音 PinyinIME 简体词库（55,320 条词条，Apache-2.0），按词频排序；设置里可查看词库信息、从 SD 卡导入 `.db` 词库（老同文格式）。
- **中 / 英切换**：底部按键一键切换；全键盘字母输入英文、数字、标点与符号页。
- **主题**：设置 → 主题，内置 **6 套预设**（默认深色 / 浅色 / 常青绿 / 靛蓝 / 樱花粉 / 纯黑），键盘界面 **15 种颜色全部可单独修改**（键盘背景、按键背景、按键按下、按键边框、按键文字、按键符号、文字阴影、预览气泡背景、预览气泡文字、候选栏背景、候选文字、候选拼音、候选高亮、候选分隔线、候选箭头），支持 24 色调色板 + 自定义 `#RRGGBB` / `#AARRGGBB` 色值 + 单项恢复默认。
- **设置页**（桌面上的「常青输入法」图标进入，或长按键盘上的「中」→ 全局设定）：
  - **主题**：主题方案 + 15 个颜色项
  - **界面**：震动、按键音、按键预览、显示拼音、候选个数、候选字号、候选最大字数、按键字号
  - **功能**：初始中文、词语联想、只显示单字、输出拼音
  - **词库**：词库信息、导入词库（`.db`）
  - **语音**：启用语音输入、DeepSeek API Key、测试语音服务
  - **关于**：版本、开源许可与词库来源
- **语音输入**（可选，默认开启但需要自己填 DeepSeek API Key）：长按空格（「语音」键）说话 → 松开后上传到 DeepSeek `/v1/tools/asr` → 识别出的文字直接上屏；短按空格仍然是选词 / 空格。没填 Key、麦克风不可用、没听清都会在候选栏提示。
- **轻快**：默认查词走纯 Java 内存拼音索引（约 1.4MB，离线生成在 `assets/pinyin.idx`），不再经过 SQLite / Cursor；后台线程查词，按键先回显拼音，最新输入优先。2.3.7 模拟器实测短拼音查询 1~4ms、候选总耗时约 1~43ms（旧 SQLite 路径为 250~1000ms）。

## 截图

| 常青绿主题 + 候选 | 主题设置（15 种颜色可调） | 主题方案（6 套预设） |
| --- | --- | --- |
| <img src="docs/screenshots/keyboard_evergreen.png" width="240"> | <img src="docs/screenshots/settings_theme.png" width="240"> | <img src="docs/screenshots/theme_presets.png" width="240"> |

## 安装与使用

1. 下载 `Evergreen-IME-1.0.0.apk` 并安装（Android 2.x 上如提示「未知来源」请先允许安装非市场应用）。
2. 打开系统 **设置 → 语言和键盘**（不同机型名称略有差异）→ 勾选启用 **常青输入法** → 在「输入法」里选择 **常青输入法**。
3. 打开任意输入框（浏览器地址栏、短信等）即可打字：
   - 默认启动可能是英文模式，点底部「英」切到「中」即可输入拼音；
   - 输入 `nihao` → 候选「你好 你好啊 你好吗」（点候选或按空格选第一个）；
   - 长按「中」可打开「全局设定 / 其他输入法」；
   - 长按空格（语音键）进入语音输入（需先在设置 → 语音里填 DeepSeek API Key）。
4. 想调整外观：点桌面上的「常青输入法」图标进入设置（或长按键盘「中」→ 全局设定）→ 主题。

## 兼容性

- 最低 Android 2.0.1（API 6），最高面向 Android 4.4.4；纯 Java + 传统 View，不使用 Compose/AndroidX，不依赖 Google Play 服务。
- 已实测：
  - Android **2.0.1** 模拟器（API 6）：安装、中文开关、输入 `nihao`、候选、选词上屏
  - Android **2.3.7** 模拟器（API 10）：输入 `nihao` / `zhongguo` / `nh`、快速连打、选词、退格、中英切换、设置页与主题切换
- 2.1 / 2.2 / 4.x 理论上兼容（同一份纯 Java 代码、minSdk 6），尚未逐一实测；欢迎在 Issue 里反馈机型和结果。
- 老机器注意：T9 功能机键盘 / 全键盘机型均可安装；屏幕建议 320×480 及以上分辨率（当前界面按 320×640 / 320×480 调过）。

## 隐私与权限

- 默认**完全离线**：打字、词库、主题、设置都在本机完成，不联网、不统计、无广告。
- 权限：
  - `VIBRATE`：按键震动（可在设置关闭）
  - `READ_EXTERNAL_STORAGE`：从 SD 卡导入 `.db` 词库（可选功能）
  - `INTERNET`、`RECORD_AUDIO`：仅用于语音输入；只有你打开语音开关、填了 API Key 并长按空格说话时才会录音并上传到 DeepSeek 的语音识别接口 `https://api.deepseek.com/v1/tools/asr`，音频不经过任何第三方服务器，也不保存在本地。
- 语音用的 DeepSeek API Key 只保存在本机应用的私有 SharedPreferences 里（设置页只显示掩码），不会写进日志或上传到别处。语音识别会产生 DeepSeek 的接口费用，请自行在 DeepSeek 开放平台申请 Key。

## 构建

本仓库没有使用 Gradle（老项目保持简单），构建脚本是 `build_low.ps1`（Windows PowerShell）：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File build_low.ps1
```

脚本顶部写死了本机的工具路径（可按你的环境修改）：

- JDK 17（`D:\Android\jdk17`）
- SDK：`platforms\android-19\android.jar`（编译资源）、`thirdparty_2x\sdk\platforms\android-6\android.jar`（编译 Java，minSdk 6）
- `build-tools\35.0.0`（zipalign、apksigner、d8/R8）
- 老版 aapt1（`thirdparty_2x\old-build-tools\aapt.exe`，`--utf16` 让 Android 2.0.1/2.1 能读资源表）
- 签名 keystore：`trime-debug.keystore`（密码 `android`）

产物：`build_low\Evergreen-IME-1.0.0.apk`。

### 重新生成拼音索引

`assets/pinyin.idx` 由 `tools/build_index.js` 从 `assets/trime.db` 离线生成（需要 Node.js 和 `sqlite3` 命令行）：

```bash
cd tools
node build_index.js            # 或 node build_index.js D:\path\to\sqlite3.exe
```

生成内容包括全拼排序表、汉字池与 1~4 字母短输入 Top-100 桶（约 1.4MB，约 12 秒）。改动词库后需要重新生成并重新构建 APK。

## 项目结构

```
AndroidManifest.xml      应用清单（包名 com.skiptopic.evergreen，minSdk 6，版本 1.0.0）
src/com/skiptopic/evergreen/
  TRIME.java             输入法服务（按键处理、后台查词、语音输入）
  Dictionary.java        词典接口（默认走内存索引，保留 SQLite 回退）
  PinyinIndex.java       纯 Java 内存拼音索引（二分 + 短输入桶）
  Keyboard.java / KeyboardView.java / KeyboardTheme.java   键盘与主题
  CandidateView.java / CandidatesContainer.java            候选栏
  ImePreferenceActivity.java / ColorPreference.java        设置页与取色
  VoiceApi.java / VoiceRecorder.java / HttpClient.java 等  语音识别与纯 Java TLS
  DictionaryHelper.java  词库复制/导入
assets/
  pinyin.idx             内存拼音索引（约 1.4MB，未压缩存储）
  trime.db               老同文格式词库（导入/回退/音节表）
  default.json           键盘布局与方案配置
  symbol.ttf             子集化的符号字体
  licensing.txt          开源许可文本
res/                     布局、图片、字符串、主题设置项
libs/                    SpongyCastle 1.58（纯 Java TLS，R8 裁剪）
tools/build_index.js     离线索引生成脚本
build_low.ps1            一键构建脚本
docs/                    截图与老同文原说明
```

## 词库与许可

- 项目代码：**Apache License 2.0**，见 [COPYING](COPYING)（含 libTabe 的 BSD 类许可声明）。
- 代码底座：[`osfans/trime-legacy`](https://github.com/osfans/trime-legacy)（Apache License 2.0），老同文原说明见 [docs/trime-legacy-original-readme.md](docs/trime-legacy-original-readme.md)。
- 汉语拼音词库：AOSP PinyinIME 的 `rawdict_utf16_65105_freq.txt`（Apache License 2.0），取其中 55,320 条简体词条按词频整理为 `assets/pinyin.idx` / `assets/trime.db`。
- 语音网络层：[SpongyCastle 1.58.0.0](https://github.com/rtyley/spongycastle)（Bouncy Castle License），仅用于在 Android 2.x 上提供可用的纯 Java TLS。
- 语音识别服务：[DeepSeek](https://www.deepseek.com/) 的 `/v1/tools/asr` 接口（需用户自备 API Key）。
- 应用内「设置 → 关于 → 开源许可与词库来源」显示同样的许可信息，完整文本见 `assets/licensing.txt`。

## 致谢

- [`osfans/trime-legacy`](https://github.com/osfans/trime-legacy)：常青输入法的代码底座。
- AOSP PinyinIME / 谷歌拼音：汉语拼音词库与输入法设计的参考。
- 老安卓社区：让这些已经停更的系统还能继续被好好使用。

---

## English summary

**Evergreen IME (常青输入法)** is a lightweight Hanyu-Pinyin input method for old Android devices (Android 2.0.1+, minSdk 6), written in plain Java (no AndroidX/Kotlin/Compose, no native code). It is based on `osfans/trime-legacy` (Apache-2.0) and ships a 55,320-entry simplified-Chinese pinyin dictionary (AOSP PinyinIME, Apache-2.0) with a compact in-memory index (~1.4MB) for fast lookups on slow single-core phones. Features: 4-row QWERTY layout, continuous pinyin with automatic syllable segmentation and initials (e.g. `nh` → 你好), Chinese/English switching, 6 theme presets with 15 individually customizable colors, a settings screen, and optional long-press-space voice input via DeepSeek ASR (bring your own API key; the app is otherwise fully offline). Tested on Android 2.0.1 and 2.3.7 emulators. Download the v1.0.0 APK from the [Releases](https://github.com/SkipTopic/Evergreen-IME/releases/latest) page. License: Apache-2.0.
