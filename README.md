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

## 功能

- 强制横屏 + 全屏沉浸（隐藏状态栏/导航栏），窗口常亮
- 左侧频道卡片切换，选中高亮；「隐藏侧栏」可全屏看画面，左侧悬浮「频道」按钮恢复
- 侧栏自动收起：展开后 10 秒无操作自动隐藏；期间只要在侧栏上点击/滑动/按方向键，时长再顺延 5 秒
- 播放控制器（进度条/暂停键）4 秒无操作自动隐藏，触摸画面可再次唤出
- 播放内核 ExoPlayer(media3 1.4.1) + HLS，硬件解码
- 断流自动重连：最多 4 次、间隔 3 秒，可手动「重新连接」
- 画面比例循环：适应 / 铺满(ZOOM) / 拉伸(FILL)
- 键盘/遥控：← → 切频道，Menu 或 H 键收起侧栏

## 工程结构

```
luzhou-tv/
├── build.gradle            # AGP 8.7.3，仓库走阿里云镜像
├── settings.gradle
├── gradle.properties
├── gradlew / gradlew.bat   # Gradle Wrapper，无需本机预装 Gradle
├── build.ps1               # 一键打包脚本（路径自动探测，不写死盘符）
├── .github/workflows/android-ci.yml  # CI：每次提交自动编译校验
├── keystore/luzhoutv.jks   # 自签名库（不入库，口令见 keystore.properties）
├── keystore.properties.template  # 签名配置模板，复制为 keystore.properties 后填口令
├── local.properties.template     # SDK 路径模板，复制为 local.properties 后改路径
└── app/
    ├── build.gradle        # compileSdk 35 / minSdk 24 / targetSdk 34
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/luzhoutv/player/{MainActivity,Channel}.java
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
- 修改 `Channel.defaultChannels()` 即可换源或增加频道；直播源若更换 channel ID 或加防盗链，需要重新抓包并改这里。