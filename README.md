# 河南移动 IPTV 实测基线

2026 年 12 月 16 日从电视上的河南 IPTV 客户端提取播放地址，并核对实际鉴权、CDN 重定向和转发路径。测试使用一台可访问河南移动 IPTV 的 Armbian 设备作为出口。

| 文件 | 内容 |
| --- | --- |
| [直播 M3U](sources/live.m3u) | 从电视日志抽取的 7 条直播地址，按源 ID 标记 |
| [直播与回看 CSV](sources/streams.csv) | 7 条直播和 3 条回看地址 |
| [业务接口 CSV](sources/services.csv) | 9 个实际观察到的业务域名、端口及接口 |
| [调查与验证记录](ANALYSIS.md) | 排查过程、鉴权行为、分流范围和复现方法 |
| [V4.1.6H APK](apk/河南移动IPTV_V4.1.6H.apk) | 调查使用的原始样本，版本号 91 |
| [V4.1.8Z APK](apk/河南移动IPTV_V4.1.8Z.apk) | 从测试电视备份的实装 APK，版本号 92 |
| [SHA-256 清单](SHA256SUMS.txt) | APK 和播放清单的完整性校验 |

两份 APK 的包名均为 `com.brlf.tvlivelaunch`。归档含 APK 文件本身，清单中的直播地址来自样本播放记录。回看地址可能还需要节目时间参数。全频道和各地区线路的可用性未验证。

在能访问河南移动 IPTV 的网络环境中，可将 [直播 M3U](sources/live.m3u) 导入兼容播放器。下载清单和访问实际媒体源是两条独立的网络路径。使用 `shasum -a 256 -c SHA256SUMS.txt` 校验归档。
