# 河南移动 IPTV · Android TV

Android TV 和安卓手机共用的直播客户端，适用于 Android 6.0 及以上。打开应用即可加载 [Elykia093/HA-CMCC-IPTV](https://github.com/Elykia093/HA-CMCC-IPTV) 的 [M3U 订阅](https://elykia093.github.io/HA-CMCC-IPTV/index.m3u)。订阅在线更新，成功加载后在电视本地保存最近一份有效列表。首次使用需要能访问 GitHub Pages。

## 安装与遥控器

从 [GitHub Releases](https://github.com/th2006464/HA-CMCC-IPTV/releases) 下载 APK，通过电视的安装工具安装，或使用 ADB。

```sh
adb install -r ha-cmcc-iptv-tv.apk
```

- 列表内用上下键移动、确认键播放，也可选择「刷新订阅」。
- 全屏时上下键换台，左右键在当前频道的线路间切换。确认或菜单键打开频道列表。
- 首次打开停在频道列表，选台后才开始请求视频流。

## 安卓手机

同一个 APK 可装在安卓手机。手机跟随系统横竖屏设置，通过触屏选台。播放页底部有「频道」「上一台」「下一台」「换线路」四个按钮。电视仍使用遥控器，应用根据设备模式显示对应界面。

## 源列表与分流

仓库保存了一份[上游 M3U 快照](sources/index.m3u)，并提供[逐条线路 CSV](sources/streams.csv)和[分流目标及 DNS 快照](sources/routing.md)。APK 继续读取上游在线订阅。

## 播放网络

上游线路面向河南移动 IPTV 网络。频道列表可以在普通网络上加载，播放需要电视能访问上游 IPTV 地址。家里的转接站完成后，在电视上连接该网络，再选台测试。APK 使用订阅里的原始地址，连接、DNS 和转发由电视所在的网络处理。

## 实现方式

以 REA 查看原电视直播 APK 的 `PlayerActivity.onKeyDown()` 和 `PlayerActivity.G()`，参考其遥控器交互和按频道选线路的方式。此应用独立实现电视启动入口、全屏播放和有焦点状态的频道列表。播放采用 Android 的 `VideoView` 与系统 `MediaPlayer`。频道列表用 `group-title` 分组，同一分组下同名频道的多条 URL 合并为可切换线路。

## 构建

使用 JDK 17 或以上、Android SDK Platform 35 和 Build Tools 35.0.0。

```sh
ANDROID_SDK_ROOT=/path/to/android-sdk bash scripts/build-apk.sh
```

产物为 `build/ha-cmcc-iptv-tv.apk`。首次构建生成本地调试签名，用同一签名构建后续版本才能覆盖安装。
