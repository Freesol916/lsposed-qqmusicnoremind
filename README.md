# QQ音乐弹窗拦截

<p align="center">
  <a href="https://github.com/Freesol916/lsposed-qqmusicnoremind/releases/latest">
    <img alt="Release" src="https://img.shields.io/github/v/release/Freesol916/lsposed-qqmusicnoremind?style=for-the-badge&labelColor=0d1117&color=00e5ff&logo=github&logoColor=white">
  </a>
  <a href="https://github.com/Freesol916/lsposed-qqmusicnoremind/releases">
    <img alt="Downloads" src="https://img.shields.io/github/downloads/Freesol916/lsposed-qqmusicnoremind/total?style=for-the-badge&labelColor=0d1117&color=39ff88&logo=android&logoColor=white">
  </a>
  <a href="https://github.com/Xposed-Modules-Repo/io.github.freesol916.qqmusicnoremind">
    <img alt="LSPosed" src="https://img.shields.io/badge/LSPosed-API%20102-a855f7?style=for-the-badge&labelColor=0d1117">
  </a>
  <img alt="Target" src="https://img.shields.io/badge/QQ%E9%9F%B3%E4%B9%90-34d399?style=for-the-badge&labelColor=0d1117">
</p>

QQ音乐在移动数据下反复弹「流量提醒」，点「不再提醒」没用，设置里的开关也没用。这个模块直接把弹窗拦掉，同时把「不再提醒」的回调补上，让应用正常进主界面。

## 背景

QQ音乐 20.9.0.8（`com.tencent.qqmusic`）在移动数据下播放时，会反复弹出标题为「流量提醒」的对话框，内容是「使用需消耗流量，为保护你的流量，建议开通免流量」，下面两个按钮：「不再提醒」和「开会员，送流量」。

两个问题：

1. **频次控制失效**。点「不再提醒」后，客户端写入的抑制时间戳等于当前时刻，而不是未来的截止时刻，抑制窗口长度为 0，下一次检测立即又弹。实测 37 秒内连弹 13 次。
2. **阻塞启动流程**。弹窗盖在启动页上并暂停播放，应用进不去主界面。

设置里已有的「流量提醒」开关对它无效，即使关着也照弹。这个弹窗走的是另一条商业化推广路径。

## 功能

- 拦标题为「流量提醒」的 Dialog，不再显示
- 拦之前先主动触发「不再提醒」的点击回调，让业务逻辑走完，避免应用卡在启动页
- 精确标题匹配，不影响其他对话框
- 只作用于 `com.tencent.qqmusic`

## 原理

在 QQ音乐进程内对 `android.app.Dialog` 做三层 hook：

| 层级 | Hook 点 | 作用 |
|---|---|---|
| 1 | `Dialog.show()` 前置 | 遍历 View 树匹配标题，命中则触发按钮回调并阻止显示 |
| 2 | `Dialog.onCreate()` 后置 | 覆盖内容在 `show()` 内部才 inflate 的场景，提前打标记 |
| 3 | `Dialog.show()` 后置 | 兜底，若已显示则立即关闭 |

第一层是主路径。多出来的「触发按钮回调」是因为只阻止显示的话，QQ音乐会一直等用户操作，启动流程照样卡住。

模块不依赖混淆类名，只按标题文案匹配，所以应用内类名改了也不影响。

## 环境

- Android 8.0 及以上（minSdk 26）
- LSPosed（xposedminversion 93）
- QQ音乐（`com.tencent.qqmusic`）

## 安装

1. 安装 APK
2. LSPosed 管理器里启用「QQ音乐弹窗拦截」，作用域勾 **QQ音乐**
3. 强制停止 QQ音乐再打开

作用域绑好之后不需要重启设备。

## 日志

拦截会写 LSPosed 日志，关键字 `NoRemind`：

```
[NoRemind] loaded in com.tencent.qqmusic
[NoRemind] blocked dialog before show, dismissClicked=true
```

看日志：LSPosed 管理器 → 日志 → 搜 `NoRemind`。

## 已知限制

- 拦截条件是标题包含「流量提醒」。官方改文案就得跟一版。
- 界面底部的「流量消耗中」提示是横幅不是 Dialog，不在范围里。
- 如果以后改成 `PopupWindow` 或 `WindowManager.addView` 实现，现在的 hook 点会失效。

## 反馈

开 Issue，附上 `NoRemind` 的日志和 QQ音乐 版本号。

## License

[Apache-2.0](LICENSE)

## 构建

无 Gradle，`build.sh` 直出 APK：

```bash
SDK=/path/to/sdk LIBX_CLASSES=/path/to/libxposed-classes \
KEYSTORE=/path/to/release.jks bash build.sh
```

产物在 `dist/`。

## 源码说明

本仓库是模块源码。LSPosed 官方仓库（`Xposed-Modules-Repo/io.github.freesol916.qqmusicnoremind`）
只放发布产物与说明，源码以这里为准。
