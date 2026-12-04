# 安卓 APK

可直接安装的 Android v1.1 安装包随 `v9` 发布，适用于 Android 7.0 及以上。[下载 APK](https://github.com/houxinjin774/English2/releases/download/v9/English2-android-v1.1.apk)

原生外壳使用 Android WebView 读取打包时复制的学习台和图标。真题和本地词典随 APK 提供，查找本地未收录的词时可使用联网词典。安卓应用和网页的数据各自保存在本设备内，可以通过「导出备份」「导入备份」迁移。

安卓返回键会优先处理当前弹窗或学习页面。页面通过 `window.english2HandleBack()` 返回 `true` 表示已处理，返回 `false` 时交给安卓处理。

## 构建

需要 Android SDK Platform 35、Build Tools 35.0.0、JDK 17 或更新版本，以及 Bash 和 `zip`。将 `ANDROID_HOME` 指向 SDK 根目录后，在仓库根目录运行：

```bash
bash android/build-apk.sh
```

输出为 `android/build/English2-android.apk`。可以在命令末尾指定其他 APK 路径。没有标准 SDK 布局时，可分别设置 `ANDROID_PLATFORM_JAR` 和 `ANDROID_BUILD_TOOLS`。只安装了 Java 运行环境时，可以使用 `ANDROID_ECJ_JAR` 指向 Eclipse Java 编译器 JAR。

APK 支持 Android 7.0 及以上版本。默认构建使用本机开发签名，密钥位于 `$HOME/.local/share/english2/android-developer.p12`，可用 `ANDROID_DEVELOPER_KEYSTORE` 指定。后续覆盖安装需要同一签名。准备长期分发时，可通过 `ANDROID_KEYSTORE`、`ANDROID_KEY_ALIAS`、`ANDROID_KEYSTORE_PASSWORD` 和可选的 `ANDROID_KEY_PASSWORD` 使用自己的签名密钥。
