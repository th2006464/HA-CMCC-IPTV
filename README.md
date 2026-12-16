# 河南移动 IPTV 实测基线

2026 年 12 月 16 日从电视上的河南 IPTV 客户端提取播放地址，并核对实际鉴权、CDN 重定向和转发路径。测试使用一台可访问河南移动 IPTV 的 Armbian 设备作为出口。

| 文件 | 内容 |
| --- | --- |
| [APK 内置直播 M3U](sources/apk-live.m3u) | 106 个频道，含频道名称和原始频道号 |
| [APK 内置频道表](sources/apk-channels.csv) | 同一批频道的 HTTP 直播、RTP 组播、回看和时移地址 |
| [APK 内置 RTP 组播 M3U](sources/apk-multicast.m3u) | 106 个频道，需能接收运营商 IPTV 组播 |
| [电视实测地址 M3U](sources/live.m3u) | 从电视日志抽取的 7 条直播地址，按源 ID 标记 |
| [直播与回看 CSV](sources/streams.csv) | 7 条直播和 3 条回看地址 |
| [业务接口 CSV](sources/services.csv) | 9 个实际观察到的业务域名、端口及接口 |
| [调查与验证记录](ANALYSIS.md) | 排查过程、鉴权行为、分流范围和复现方法 |
| [V4.1.6H APK](apk/河南移动IPTV_V4.1.6H.apk) | 调查使用的原始样本，版本号 91 |
| [V4.1.8Z APK](apk/河南移动IPTV_V4.1.8Z.apk) | 从测试电视备份的实装 APK，版本号 92 |
| [SHA-256 清单](SHA256SUMS.txt) | APK 和播放清单的完整性校验 |

两份 APK 的包名均为 `com.brlf.tvlivelaunch`。归档含 APK 文件本身，两份 APK 的内置频道表一致。电视日志还记录了 App 实际播放的地址，这些地址可能随线上频道表调整。回看和时移模板需要播放器填写时间。内置频道未逐一实测。

在能访问河南移动 IPTV 的网络环境中，可将 [APK 内置直播 M3U](sources/apk-live.m3u) 导入兼容播放器。下载清单和访问实际媒体源是两条独立的网络路径。使用 `shasum -a 256 -c SHA256SUMS.txt` 校验归档。
