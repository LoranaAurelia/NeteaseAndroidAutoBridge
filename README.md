# 网易云音乐 Android Auto 桥接

[![Build](https://github.com/LoranaAurelia/NeteaseAndroidAutoBridge/actions/workflows/build.yml/badge.svg)](https://github.com/LoranaAurelia/NeteaseAndroidAutoBridge/actions/workflows/build.yml) · [构建产物](https://github.com/LoranaAurelia/NeteaseAndroidAutoBridge/actions) · [发布版本](https://github.com/LoranaAurelia/NeteaseAndroidAutoBridge/releases)

实验性 LSPosed 模块。在 Android Auto 分屏中保留导航和媒体分页，在网易云音乐卡片里显示方形封面、播放控制和逐行双语歌词。手机负责播放，不需要打开手机悬浮歌词。与网易云音乐、Google 和车厂均无官方关联。

**[下载正式版 APK](https://github.com/LoranaAurelia/NeteaseAndroidAutoBridge/releases/latest)**。AA 18.2.664664-release 的 Compose 分页已在 DHU 上验证。17.4.663054 仅验证 DEX 静态映射，未测试投屏。新版会尝试识别相同结构，未匹配时跳过自绘。请在停车状态下测试，行驶中不要阅读歌词或调试设备。此实验界面包含滚动文字，未通过 Android Auto 车载应用审核。参见 [Google 车载应用质量规范](https://developer.android.com/docs/quality-guidelines/car-app-quality)。

## 兼容范围

| 项目 | 已验证及限制 |
| --- | --- |
| 环境 | Android 16、Root、兼容传统 Xposed API 82 的 Vector / LSPosed 环境。minSdk 28 仅为安装下限，低版本系统未验证。 |
| Android Auto | 在 Google Desktop Head Unit 2.0 的超宽分屏下测试。1280 × 480 有效画面可用，1920 × 720 无线测试出现过超时。未完成实车长期稳定性验证。 |
| 网易云音乐 | 9.6.20 做过播放和歌词测试。9.5.70、9.6.20 均通过 DEX 静态匹配测试。其他版本不保证兼容。 |
| 功能 | DHU 已观察到方形封面、三组双语歌词、播放控制和长按拖动。真实红心写入、布局换边恢复及升级后的自动重启仍需验证。 |

## 安装与使用

1. 从 Releases 获取已签名 APK，或自行构建。启用模块并选择 **网易云音乐**（`com.netease.cloudmusic`）与 **Android Auto**（`com.google.android.projection.gearhead`）两个作用域。模块自身包名为 `io.github.neteaseaa.bridge`。
2. 断开投屏，重新启动这两个应用的进程。先在手机上播放网易云音乐，再连接 Android Auto。若需要独立桥接入口，车机必须能发现该媒体服务。仅安装 APK 不会自动启用 Hook。
3. 打开导航分屏，切到网易云音乐卡片。点封面或歌名进入歌词页，再点歌词区返回。左右滑动仍由 AA 切换播放器和公共推荐页。
4. 长按进度条约 380 毫秒，放大后水平拖动，松手跳转。短按或按住不动不跳转。红心和拖动取决于网易云会话是否提供对应动作。红心会实际修改收藏。
5. 如遇投屏异常，在框架中停用模块并重启相关应用。不要在行驶中排障。

## 外观与状态

打开模块主页可以预览示例歌词与封面，选择六种按钮与当前句高亮色、系统默认、黑体、宋体或等宽字体、背景配色、字号、句间距和动效。当前句彩色高亮默认开启，同时作用于原文和译文。关闭后两行恢复白色，按钮和进度条仍保留选色。字体由系统提供，部分中文或日文字符可能使用相同的回退字体。预览不发送播放命令。外观同步和状态回报需要 Android 14 或更新系统。刷新时请保持两个目标进程运行。等待回报可能是系统冻结应用或延迟广播，不能据此认定 Hook 失败。“已加载”表示入口已注册，“卡片已挂载”表示 Android View 已附加到窗口，可能包括预加载卡片，并不保证用户正在观看。

“播放卡片”中的“自动切换歌词与封面”默认关闭。开启后，等待歌词、没有可解析的时间轴或仅有常见纯音乐占位文字时显示封面，收到有效歌词后切到歌词页。手动切页会保留到下一首。已有歌词的前奏和间奏不会反复切页。关闭开关后恢复手动模式。Android Auto 投屏进程会在本地缓存最近同步的外观和切换选项，重新挂载卡片时再向模块同步。

卡片重新可见时会重新读取网易云会话。红心为红色实心表示已收藏，白色空心表示未收藏。状态暂缺时最多保留同曲上次结果 5 秒，随后显示灰色空心。按钮整体变暗表示当前会话未提供红心动作。点击后只复查状态，不会自动重发收藏操作。遇到异常，可提前开启诊断日志，停车后查看“AA 红心”和“AA 主题”记录。

## 已知限制与数据处理

- **AA 和网易云的适配相互独立。** AA 侧通过两个媒体 TestTag、构造参数、字段访问及 AndroidView 签名定位内部 Compose 类，仍依赖部分字节码模式和 LiveData 访问方法。首次扫描异步执行，若首屏出现较早可能需要重新连接。AA 缓存与网易云缓存各自独立。网易云侧按 base APK 路径和修改时间缓存 DEX 识别结果。首次安装或 APK 变化后后台扫描，常规启动直接使用缓存。方法改名或结构变化仍可能失配。失败结果也会缓存，避免反复扫描。
- Android 15 及以上，两个入口均识别且缓存写入成功后，会尝试通过重启助手重新启动网易云主进程一次，可能中断播放。系统禁止后台启动时请手动重新打开网易云。未验证所有厂商的后台策略。
- 逐行显示前一句、当前句和后一句。译文依赖源数据和时间戳，无译文时只显示原文。超长歌词可能省略。无歌词时保留卡片。卡片离开界面约 30 秒后会清除歌词模式偏好，不保证跨布局重建或重连保持。
- 在网易云进程内读取播放状态和歌词，原生歌词未及时到达时可能向网易云歌词接口请求当前歌曲 ID。桥接应用在本机缓存播放信息和歌词，模块日志默认关闭。开启后在模块主页显示最近六条，最多保留 16,384 字符，可单独清空。关闭后停止记录，清空不会删除框架日志或识别缓存。部分跨进程广播和导出组件尚未全面校验调用方，建议仅在可信测试设备使用。
- 仓库不包含第三方 APK、反编译产物、密钥、手机日志及真实导航画面。第三方来源及许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。

## 构建

使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0 和随仓库提供的 Gradle 8.10.2 Wrapper。设置 `ANDROID_HOME` 或在本地 `local.properties` 指定 SDK。首次构建需能访问 Google Maven、Maven Central 和 Xposed API 仓库。

```sh
./gradlew :app:assembleDebug :app:assembleRelease
```

Windows 用 `gradlew.bat`。输出位于 `app/build/outputs/apk/`。Release 构建默认未签名。

[Build](.github/workflows/build.yml) 在分支推送、PR 或手动运行时执行歌词检查、构建并上传 Debug 和未签名 Release APK。CI 临时调试签名可能随运行变化，不能保证覆盖安装。DEX 测试只在本地运行，需自行提供合法取得的 APK。

```sh
javac -encoding UTF-8 -d build/checks app/src/main/java/io/github/neteaseaa/bridge/{CardMode,HeartState,LyricParser,CloudDex,AutoDex}.java tests/*.java
java -cp build/checks io.github.neteaseaa.bridge.CardChecks
java -cp build/checks io.github.neteaseaa.bridge.DexChecks /path/to/cloudmusic.apk
java -cp build/checks io.github.neteaseaa.bridge.AutoChecks /path/to/gearhead/base.apk
```

## 发布

从 v0.6.3 开始，GitHub Releases 中的正式版和预发布版共用固定签名。下载版本号更高的 APK 直接覆盖安装，保留模块数据。调试包与自行签名的包通常无法直接升级到官方包。

发布证书 SHA-256 为 `596df3af450dda3ff0c997f2d7a69c68a22680d02a958f8913b56276d67bc364`。用 `apksigner verify --print-certs 文件名.apk` 核对。每次发布的 SHA256SUMS 是该版本 APK 的文件校验值，随版本变化。

[Release](.github/workflows/release.yml) 可在 Actions 中选择分支手动预演，只生成未签名产物。签名在独立任务完成。GitHub 的 `release` 环境仅允许匹配 `v*` 的标签，以下四项保存在环境 Secrets 中。请离线备份原始签名文件和密码。

| Secret | 内容 |
| --- | --- |
| `ANDROID_KEYSTORE_BASE64` | 发布 keystore 的 Base64 内容 |
| `ANDROID_KEYSTORE_PASSWORD` | keystore 密码 |
| `ANDROID_KEY_ALIAS` | 签名别名 |
| `ANDROID_KEY_PASSWORD` | 私钥密码 |

递增 `app/build.gradle` 中的 versionCode 并更新 versionName，提交后推送与版本名完全对应的 `v<versionName>` 标签，例如 `v0.6.3`。含连字符的标签标为预发布。手动运行时若选中标签也会进入发布流程。保留历次发布说明的 `versionCode=数字` 行，工作流会比较所有已发布版本。包名、版本、签名指纹不符或缺少密钥时停止发布。验证通过后上传 APK 与 SHA256SUMS。
