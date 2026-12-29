# 泸州电视直播（平板横屏版）

[![Android CI](https://github.com/EA1973/luzhou-tv/actions/workflows/android-ci.yml/badge.svg)](https://github.com/EA1973/luzhou-tv/actions/workflows/android-ci.yml)

个人自制的 Android 平板直播播放器，锁定横屏、左侧频道栏 + 右侧大画面，播放「酒城e通」首页→新闻→看电视 栏目对应的两路 HLS 直播。

## 下载安装

最新安装包：<https://github.com/EA1973/luzhou-tv/releases/latest>

- 适用 Android 7.0 及以上（minSdk 24），平板横屏
- 直接安装覆盖即可，签名固定，可跨版本升级

## 频道源

| 频道 | 标识 | 地址 |
| --- | --- | --- |
| 新闻综合频道 | LZTV-1 | `https://m3u8channel.luzhoubs.com/nmip-media/channellive/channel106011/playlist.m3u8` |
| 科教生活频道 | LZTV-3 | `https://m3u8channel.luzhoubs.com/nmip-media/channellive/channel103074/playlist.m3u8` |

地址来源：CMS 栏目 `100347`（看电视）两条 live 内容 → `POST https://api.luzhoubs.com/cms/public/components` 的 `lives[0].m3u8_url`。

### 换源不用重新打包

频道列表同时存在两处：代码里的兜底（`Channel.defaultChannels()`）和仓库根目录的 [`channels.json`](channels.json)。App 启动时会从下面的地址拉一次配置，成功就用它覆盖内置列表，失败（离线、JSON 写错、地址变了）静默回落到内置列表，不影响播放：

- `https://cdn.jsdelivr.net/gh/EA1973/luzhou-tv@main/channels.json`
- `https://raw.githubusercontent.com/EA1973/luzhou-tv/main/channels.json`

改 `channels.json` 后直接 commit/push 到 `main`，App 下次启动自动生效（CDN 有缓存，最多几分钟；App 每次请求都带时间戳绕过缓存）。格式：

```json
{ "channels": [
  { "name": "频道名", "url": "https://.../playlist.m3u8", "tag": "LZTV-1", "desc": "一句说明" }
] }
```

`name` 和 `url` 必填，`tag`/`desc` 可省；最多 12 个频道，重复地址自动忽略；也接受顶层直接是数组。当前正在播的频道如果还在新列表里就不会被打断，被删掉才切到第一个。验证是否生效：`adb logcat -s RemoteChannels`。

## 功能

- 强制横屏 + 全屏沉浸（隐藏状态栏/导航栏），窗口常亮
- 左侧频道卡片切换，选中高亮；「隐藏侧栏」可全屏看画面，左侧悬浮「频道」按钮恢复
- 侧栏自动收起：展开后 10 秒无操作自动隐藏；期间只要在侧栏上点击/滑动/按方向键，时长再顺延 5 秒
- 播放控制器（进度条/暂停键）4 秒无操作自动隐藏，触摸画面可再次唤出
- 播放内核 ExoPlayer(media3 1.4.1) + HLS，硬件解码
- 断流自动重连：最多 4 次、间隔 3 秒，可手动「重新连接」
- 画面比例循环：适应 / 铺满(ZOOM) / 拉伸(FILL)，选择会记住，下次打开不重置
- 键盘/遥控：← → 切频道，Menu 或 H 键收起侧栏
- 频道列表可远程覆盖：启动时读仓库里的 `channels.json`，换源不用重新打包

## 工程结构

```
luzhou-tv/
├── build.gradle            # AGP 8.7.3，仓库走阿里云镜像
├── settings.gradle
├── gradle.properties
├── gradlew / gradlew.bat   # Gradle Wrapper，无需本机预装 Gradle
├── build.ps1               # 一键打包脚本（路径自动探测，不写死盘符）
├── .github/workflows/android-ci.yml  # CI：每次提交自动编译校验
├── channels.json           # 远程频道配置，换源/加频道改这里，不用重打包
├── keystore/luzhoutv.jks   # 自签名库（不入库，口令见 keystore.properties）
├── keystore.properties.template  # 签名配置模板，复制为 keystore.properties 后填口令
├── local.properties.template     # SDK 路径模板，复制为 local.properties 后改路径
└── app/
    ├── build.gradle        # compileSdk 35 / minSdk 24 / targetSdk 34
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/luzhoutv/player/{MainActivity,Channel,RemoteChannels}.java
        └── res/{layout,values,drawable,mipmap-*}
```

## 构建

### 0. 先在本地补两份配置（不入库）

签名口令和 SDK 路径属于本机私密信息，仓库里只提供 `.template` 模板，克隆后需自己生成：

```powershell
Copy-Item keystore.properties.template keystore.properties   # 再把口令改成本机的
Copy-Item local.properties.template   local.properties       # 再把 sdk.dir 改成本机 SDK 路径
```

- `keystore.properties`：`storeFile / storePassword / keyAlias / keyPassword`，缺失时 Gradle 会跳过签名，打出来的 `app-release.apk` 是未签名包。
- `local.properties`：只写 `sdk.dir`；也可以不建此文件，改用环境变量 `ANDROID_HOME` / `ANDROID_SDK_ROOT`。
- 签名库 `keystore/luzhoutv.jks` 同样不入库，需要单独备份；**换签名库会导致已装应用无法覆盖升级**。

### 1. 打包

环境要求：JDK 17 + Android SDK（platform 35、build-tools 35.0.0）。Gradle 由仓库自带的 Wrapper 提供，**不需要预装**。

一条命令即可（脚本会自动识别 `JAVA_HOME`、`ANDROID_HOME`、`local.properties`，并优先使用 `gradlew`）：

```powershell
.\build.ps1
```

也可以手动执行：

```powershell
# Windows
.\gradlew.bat assembleRelease
# macOS / Linux
./gradlew assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`（已用 keystore 签名，v1+v2）。

### 2. 持续集成

`.github/workflows/android-ci.yml` 在每次 push 到 `main`、以及每个 PR 时，会在 GitHub 的 Ubuntu 机器上执行 `assembleDebug`：只需要 JDK 17 和仓库自带的 Wrapper，不需要签名库，用来拦住「提交后才发现编译不过」这类问题（例如之前 `setControllerVisibilityListener` 重载歧义）。CI 产物为未签名 debug 包，仅用于校验。

## 说明

- 个人使用，非官方应用；节目版权归泸州融媒，请勿二次分发或商用。
- 未接入 EPG 节目单、回看、投屏；如需可在此基础上扩展。
- 频道列表优先用远程 `channels.json`，代码里的两条只是兜底；源站若更换 channel ID 或加防盗链，改 `channels.json` 即可，不用重新打包。