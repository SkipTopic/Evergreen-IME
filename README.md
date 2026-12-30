# 常青输入法（Evergreen IME）

面向老安卓手机（Android 2.0.1 ~ 4.4.4，minSdk 6）的轻量汉语拼音输入法，基于老同文 `osfans/trime-legacy`（Apache License 2.0）改造。应用名 **常青输入法**，包名 `com.skiptopic.evergreen`。

当前进度（2026-12-30）：
- 阶段 0：清理 + 一键构建 + 去掉第三方库、配置改 JSON + 常青风格图标 + 按手绘改成 4 行键盘布局；
- 阶段 1：换成 AOSP 谷歌拼音词库（55,320 条简体词条、按词频排序），支持全拼连续输入、自动切分音节和简拼；
- 阶段 2：设置页重做（界面 / 功能 / 词库 / 语音 / 关于 五组；授权信息改用纯文本控件；长按“中”菜单简化为“全局设定 / 其他输入法”；新增 DeepSeek API Key 填写与“测试语音服务”）；
- 阶段 3：长按空格（语音键）说话 → 松开上传 DeepSeek `/v1/tools/asr` → 识别文字直接上屏（设置里可关；没填 Key 或麦克风不可用会在候选栏提示；短按空格仍是选词/空格）；
- 主题（2026-12-30）：设置 → 主题，内置 6 套预设（默认深色 / 浅色 / 常青绿 / 靛蓝 / 樱花粉 / 纯黑），键盘界面 **15 种颜色全部可单独修改**（键盘背景、按键背景、按键按下、按键边框、按键文字、按键符号、文字阴影、预览气泡背景、预览气泡文字、候选栏背景、候选文字、候选拼音、候选高亮、候选分隔线、候选箭头），支持 24 色调色板 + 自定义 `#RRGGBB` 色值 + 单项恢复默认。
- 性能（2026-12-30）：新增纯 Java 内存拼音索引 `assets/pinyin.idx`（约 1.4MB，由 `tools/build_index.js` 离线生成：全拼排序表 + 汉字池 + 短输入 Top-100 桶），查词不再走 SQLite/Cursor；2.3.7 模拟器实测短拼音查询 1~4ms、候选总耗时 1~43ms（原 SQLite 路径 250~1000ms）；查词移到后台线程（最新请求优先，按键先回显拼音），候选栏/键盘重绘小优化；原 SQLite 路径保留作回退（单字模式/显示拼音等设置时）。
- 后续计划：阶段 4 全模拟器回归、使用说明与收尾。

构建：`powershell -NoProfile -ExecutionPolicy Bypass -File build_low.ps1`（使用本机 JDK 17、SDK build-tools 35 与旧版 aapt1，路径见脚本顶部；语音网络层用 `libs\` 里的 SpongyCastle，由 R8 裁剪，规则在 `r8-rules.pro`）。

## 词库与许可
- 代码底座：`osfans/trime-legacy`，Apache License 2.0（见 `COPYING`，含 libTabe 的 BSD 类许可声明）。
- 汉语拼音词库：AOSP PinyinIME `rawdict_utf16_65105_freq.txt`，Apache License 2.0。
- 语音网络层：SpongyCastle 1.58.0.0（Bouncy Castle License），仅用于纯 Java TLS；语音识别由 DeepSeek API 提供，需用户自行填写 API Key。
- 应用内“开源许可与词库来源”页（设置 → 关于）显示同样的许可说明；完整文本见 `assets/licensing.txt`。

---

以下为老同文原始说明（留作参考）：

同文安卓輸入法平臺/Trime
=====
源於開源的[注音倉頡輸入法]，
參考著名的[Rime]輸入法，
藉助數據庫與正則表達式，
使用安卓的java語言書寫，
旨在保護漢語各地方言，
音碼形碼通用輸入法平臺。

## 歷史
- 最初，TRIME輸入法是寫給[泰如拼音]（thae5 rv2）的，中文名爲“泰如輸入法”。
- 後來，添加了吳語等方言碼表，做成了一個輸入法平臺，更名爲“漢字方言輸入法”。
- 最近，兼容了五筆、兩筆等形碼，在太空衛士、徵羽的建議下，更名爲“同文輸入法平臺”。寓意音碼形碼同臺，方言官話同文。
- 所以，你可以認爲TRIME是Tongwen RIME或是ThaeRvInputMEthod的縮寫。

## 針對方言
- 反查字音
- 輸出拼音
- 模糊音
- 國際音標同音字表
- 支持unicode ext-A/B/C/D大字庫方言正字

## 自定方案
- 參考[碼表格式說明](https://github.com/osfans/trime-tool/blob/master/data/README.md)，編寫自定義方案
- 使用[trime-tool]生成trime.db，放到assests目錄下，重新編譯生成新apk
- 使用[Apktool](http://ibotpeaches.github.io/Apktool/)解包替換trime.db，並打包成新apk
- 從設置中導入trime.db

## 已有功能
- 自定義方案：拼音、注音、音標等。長按漢字鍵，切換方案。短按漢字鍵，切換中英文。
- 自定義鍵盤：全拼、雙拼、字母、音標、漢字等。短按拼音鍵，切換鍵盤。
- 模糊音：尖團、平翹、前後鼻音等。長按拼音鍵，查看方案信息，設置模糊音。
- 詞語輸入：支持簡拼，自動音節切分。短按逗號或'，手動切分音節。
- 詞語聯想：自動根據最後一個字進行聯想。
- 輸出簡體：啓用時，候選字爲繁體，輸出時使用[opencc]轉換爲簡體。
- 輸出拼音：啓用時，自動在輸出的漢字後加括號和注音。
- 反查字音：長按逗號，查詢光標處漢字讀音。

## 將有功能
- [查看或建議新功能](https://github.com/osfans/trime/issues?q=is%3Aopen+is%3Aissue+label%3A%E5%8A%9F%E8%83%BD)

[trime-tool]: https://github.com/osfans/trime-tool/
[opencc]: https://github.com/BYVoid/OpenCC
[Rime]: https://code.google.com/p/rimeime/
[注音倉頡輸入法]: https://code.google.com/p/android-traditional-chinese-ime/
[泰如拼音]: http://tieba.baidu.com/f?kw=%E6%B3%B0%E5%A6%82
