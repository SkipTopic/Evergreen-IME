# 常青输入法（Evergreen IME）

面向老安卓手机（Android 2.0.1 ~ 4.4.4，minSdk 6）的轻量汉语拼音输入法，基于老同文 `osfans/trime-legacy`（Apache License 2.0）改造。应用名 **常青输入法**，包名 `com.skiptopic.evergreen`。

当前进度（2026-12-30）：
- 阶段 0：清理 + 一键构建 + 去掉第三方库、配置改 JSON + 常青风格图标 + 按手绘改成 4 行键盘布局；
- 阶段 1：换成 AOSP 谷歌拼音词库（55,320 条简体词条、按词频排序），支持全拼连续输入、自动切分音节和简拼。
- 后续计划：设置页重做、长按空格语音输入等。

构建：`powershell -NoProfile -ExecutionPolicy Bypass -File build_low.ps1`（使用本机 JDK 17、SDK build-tools 35 与旧版 aapt1，路径见脚本顶部）。

## 词库与许可
- 代码底座：`osfans/trime-legacy`，Apache License 2.0（见 `COPYING`，含 libTabe 的 BSD 类许可声明）。
- 汉语拼音词库：AOSP PinyinIME `rawdict_utf16_65105_freq.txt`，Apache License 2.0。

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
