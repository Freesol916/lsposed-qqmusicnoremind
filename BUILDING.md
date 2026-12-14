# 构建说明

本模块不用 Gradle，`build.sh` 直接用 build-tools 打 APK。

## 需要的东西

| 项 | 说明 |
|---|---|
| `aapt2` | 编译/链接资源（Debian/Ubuntu 的 `aapt2` 包，或 Android build-tools 里的同名工具） |
| `zipalign` / `apksigner` | 对齐与签名（`apksigner` 也可用 build-tools 版本） |
| JDK | 11 及以上（`javac`、`java`） |
| `android.jar` | 编译用 platform，建议 API 31/32；`-I` 链接用 |
| `d8.jar` | Android build-tools 里的 `lib/d8.jar`（dex 转换，靠 `java -cp` 跑） |
| `libxposed classes` | LibXposed API 102 的 `classes` 目录（`io.github.libxposed.api.*`） |

> 经验：Debian 的 `aapt2 2.19` 只认 API ≤ 32 的 `android.jar`，用 API 36 的会报
> `entry offsets overlap`；所以链接用一个 API 31/32 的 `android.jar`，
> 而 `javac`/`d8` 用更高的（如 android-36）来拿新 API 签名。

## 跑

```bash
SDK=/path/to/sdk \
ANDROID_JAR=$SDK/android-12/android.jar \
JAVAJAR=$SDK/android-36/android.jar \
D8_JAR=$SDK/android-14/lib/d8.jar \
LIBX_CLASSES=/path/to/libxposed/classes \
KEYSTORE=/path/to/your.jks \
./build.sh
```

不指定 `KEYSTORE` 时脚本会自动生成一个测试用的 keystore（`build/dsh.jks`，口令 `dshmodule`）——
**发布请换成你自己的签名**：LSPosed 按签名区分模块，换签名后需要卸载重装。

产物：`dist/compactbanner-<versionName>.apk`。

## 目录

```
module/
  AndroidManifest.xml
  res/values/strings.xml
  src/io/github/freesol916/compactbanner/
    CompactBannerModule.java   # libxposed 入口 + hook
    TestActivity.java          # 自测通知
  META-INF/xposed/
    module.prop                # minApiVersion/targetApiVersion=102, staticScope=true
    java_init.list             # 入口类
    scope.list                 # com.android.systemui
```
