# 考研英语二 · 学习台

内置 2010–2026 年 **153 篇考研英语二真题**，支持交卷后中英对照复盘、离线查词、生词复习和学习统计。

**[在线练习](https://houxinjin774.github.io/English2/) · [下载 Android APK v1.1](https://github.com/houxinjin774/English2/releases/download/v9/English2-android-v1.1.apk) · [v9 发布说明](https://github.com/houxinjin774/English2/releases/tag/v9)**

## 开始使用

- **网页版** 打开学习台，选择题型和年份即可开始练习。Android 上也可以通过 Chrome 或 Edge 的菜单将网页版添加到主屏幕。[打开学习台](https://houxinjin774.github.io/English2/)
- **Android 应用** 在 Android 7.0 或更新版本上下载并打开 `English2-android-v1.1.apk`，按系统提示安装。真题和本地词库随包提供。[查看 GitHub 下载页](https://github.com/houxinjin774/English2/releases/tag/v9)
- **迁移进度** 网页版和 Android 应用各自保存学习记录。换设备或切换安装方式时，在「数据管理」导出 JSON 备份，再到新设备导入。

## 学习功能

- **真题练习** 客观题自动判分，翻译和写作可自评。练习可暂存续做，阅读交卷页可逐段对照原文、译文和答案解析。
- **点词与生词本** 阅读时点击单词可查释义、加入生词本。内置 1,500 条离线释义和 300 条词形映射。
- **学习记录** 学习统计显示练习次数、得分率和近 7 天趋势。学习工具提供每日计划、目标打卡、周报和专注时钟。

## 版本记录

| 版本 | 内容 | 查看 |
| --- | --- | --- |
| v9 | 阅读复盘、答题草稿、离线词典和 Android v1.1 | [发布说明与下载](https://github.com/houxinjin774/English2/releases/tag/v9) |
| v8 融合版 | 加入目标打卡、专注时钟和 PWA | [v8-merged 源码](https://github.com/houxinjin774/English2/tree/v8-merged) |
| v7 独立版 | 真题练习、生词本和学习统计 | [v7-premerge 源码](https://github.com/houxinjin774/English2/tree/v7-premerge) |

`v9` 是仓库版本，`1.1` 是 Android 安装包版本。v9 的变化以最初的 `v8-merged` 为基准。[完整更新记录](CHANGELOG.md)

## 开发与资料

网页版可以直接打开 `kaoyan-english.html`，也可以部署到静态服务器。GitHub Pages 从 `main` 的根目录部署。

| 文件或目录 | 用途 |
| --- | --- |
| `index.html`、`kaoyan-english.html` | 网页入口和学习台，练习数据与离线词库随 HTML 提供 |
| `manifest.json`、`sw.js`、`icon-*.png` | 网页安装、图标和离线缓存 |
| `android/` | [Android 构建与签名说明](android/README.md) |
| `tools/` | [离线词典生成脚本](tools/build-passage-dictionary.py) |

原始真题资料和早期题库快照集中在 `v9` 标签下。[查看题库归档](https://github.com/houxinjin774/English2/tree/v9/papers)

真题来自懒笔记考研英语真题站公开资源。离线释义选自 MIT 许可发布的 ECDICT 数据，许可随 HTML 中的词典一并分发。[真题来源](https://english-exam.lazynote.cn/kaoyan/) · [ECDICT 数据和许可](https://github.com/skywind3000/ECDICT/tree/39cfb9672c0906b63569e0453c2e6abfb9ab182a)
