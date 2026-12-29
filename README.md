# 泸州电视直播（平板横屏版）

个人自制的 Android 平板直播播放器，锁定横屏、左侧频道栏 + 右侧大画面，播放「酒城e通」首页→新闻→看电视 栏目对应的两路 HLS 直播。

## 频道源

| 频道 | 标识 | 地址 |
| --- | --- | --- |
| 新闻综合频道 | LZTV-1 | `https://m3u8channel.luzhoubs.com/nmip-media/channellive/channel106011/playlist.m3u8` |
| 科教生活频道 | LZTV-3 | `https://m3u8channel.luzhoubs.com/nmip-media/channellive/channel103074/playlist.m3u8` |

地址来源：CMS 栏目 `100347`（看电视）两条 live 内容 → `POST https://api.luzhoubs.com/cms/public/components` 的 `lives[0].m3u8_url`。

## 功能

- 强制横屏 + 全屏沉浸（隐藏状态栏/导航栏），窗口常亮
- 左侧频道卡片切换，选中高亮；「隐藏侧栏」可全屏看画面，左侧悬浮「频道」按钮恢复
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
├── keystore/luzhoutv.jks   # 自签名（storePass/keyPass: REDACTED, alias: luzhoutv）
└── app/
    ├── build.gradle        # compileSdk 35 / minSdk 24 / targetSdk 34
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/luzhoutv/player/{MainActivity,Channel}.java
        └── res/{layout,values,drawable,mipmap-*}
```

## 构建

依赖本机工具链：JDK 17 `D:\devtools\jdk17`、Android SDK `D:\devtools\android-sdk`、Gradle 8.9 `D:\devtools\gradle`。

```powershell
$env:JAVA_HOME='D:\devtools\jdk17'
$env:ANDROID_HOME='D:\devtools\android-sdk'
$env:ANDROID_SDK_ROOT='D:\devtools\android-sdk'
$env:GRADLE_USER_HOME='D:\devtools\gradle-home'
& 'D:\devtools\gradle\bin\gradle.bat' -p . assembleRelease --no-daemon
```

产物：`app/build/outputs/apk/release/app-release.apk`（已用 keystore 签名，v1+v2）。

## 说明

- 个人使用，非官方应用；节目版权归泸州融媒，请勿二次分发或商用。
- 未接入 EPG 节目单、回看、投屏；如需可在此基础上扩展。
- 修改 `Channel.defaultChannels()` 即可换源或增加频道。