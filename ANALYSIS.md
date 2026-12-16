# 河南移动 IPTV 调查与验证记录

## 播放链路

1. 从 [最初参照的公开播放列表](https://github.com/Elykia093/HA-CMCC-IPTV/blob/main/public/index.m3u) 提取播放 URL，观察到直播主机为 `iptv.cdn.ha.chinamobile.com`，通过 HTTP 提供 HLS。
2. Armbian 从河南移动出口读取播放索引，并成功下载视频分片。CDN 会用 HTTP 302 将部分请求跳转到数字 IPv4 地址，后续播放索引和视频分片也可能继续使用该地址。
3. 两处网关用 ShellCrash/Mihomo 将 `ha.chinamobile.com` 的匹配流量送到 Armbian 上的受限 HTTP 代理。代理经 Tailscale 接收连接，再从河南移动接口发出请求。部分 CDN 数字地址需要单独匹配，才能覆盖重定向后的 HTTP 请求。
4. 测试电视曾优先访问无响应的 IPv6 CDN 地址。家里的规则只针对该电视和当时观察到的两条 IPv6 CDN 连接，让客户端快速回退到 IPv4。ADB 日志记录了首帧，网关连接跟踪随后也显示持续的视频流量。
5. 最初观察到的 IPv4 播放地址来自 `39.135.168.0/23` 和 `111.7.129.7`。测试电视的频道另使用了 `39.134.217.0/24` 与 `111.7.156.0/24` 内的地址。这些范围反映本次观察，CDN 可能继续变化。

## APK 内置频道清单

两版 APK 里的 `assets/channelData.json` 字节完全相同，SHA-256 为 `e37242c7fe2b57c0efe5e6e351246e650823b4e6ab4eead544bb0dde40f51ca3`。文件有 216 条分类记录，按频道号去重后为 106 个频道。同一频道在不同分类中的名称和四类非空地址一致，导出的 CSV 合并了这些分类。

- `uAddress` 是 HTTP 单播直播地址，导出到 [APK 内置直播 M3U](sources/apk-live.m3u)。
- `mAddress` 是 RTP 源特定组播地址，导出到 [组播 M3U](sources/apk-multicast.m3u)。组播地址需在有运营商组播接入的网络使用，本次 HTTP 分流未验证这条路径。
- `ruAddress` 是 HTTP 回看模板，需填写 `playseek`。 `tuAddress` 是 HTTP 时移模板，需填写 `npt`。两者随直播和组播源一并保存在 [频道表](sources/apk-channels.csv)。
- 两版 DEX 里还各有一条相同的硬编码直播 URL，源 ID 为 `3221227262`，已包含在 [电视实测清单](sources/live.m3u)。

内置清单从 APK 静态提取。未逐一验证地址是否仍与在线频道列表一致或可播放。

## 鉴权和业务服务

| 服务 | 域名 | TCP 端口 |
| --- | --- | ---: |
| 频道列表 | `yd-channel.hnnrtv.com` | 32764 |
| 启动与配置 | `yd-start.hnnrtv.com` | 32765 |
| 直播业务 | `yd-live.hnnrtv.com` | 32766 |
| 会话心跳 | `yd-ttl.hnnrtv.com` | 32767 |
| 3A 鉴权 | `yd-aaa.hnnrtv.com` | 32768 |
| 升级检查 | `yd-upgrade.hnnrtv.com` | 32769 |
| 图片 | `yd-pic.hnnrtv.com` | 32771 |
| 点播及节目单 | `yd-vod.hnnrtv.com` | 32772 |
| 数据上报 | `yddata.hnnrtv.com` | 8007 |

家里网关对测试电视按业务域名、观察到的服务 IPv4 地址和对应 TCP 端口分流。Armbian 的代理只对已配置的网关和目标开放。本轮新增业务分流在家里电视上验证，公司独立终端的鉴权未测试。

### 旧版如何产生「鉴权失败-11」

对 V4.1.6H 进行 REA/JADX 静态分析时，`GrapeContext.AAA` 调用 `Net.loginAsync`，向配置的 AAA 服务请求 `/aaa/login`。在线结果不可用时，App 可能读取本地保存的登录结果。登录数据更新用户状态后，`UserInfo.isNormal` 检查状态是否为 `normal`。`-11` 是客户端本地生成的提示，也可能在请求失败后沿用上次的失败状态。

旧版 ADB 日志曾记录 `/aaa/login` 的连接提前关闭，之后显示 `-11`。只向鉴权站点根路径发送探测虽然能拿到 HTTP 响应，但无法证明实际登录请求成功。

### 新版实际验证

2026-12-16 北京时间 20:52:33，Armbian 代理记录了发往 `yd-aaa.hnnrtv.com:32768` 的 CONNECT。紧随其后的电视日志记录了实际 `/aaa/login` 的返回字段 `rtCode=S`、`status=normal`，以及「3A 认证通过」。随后一次冷启动也记录了通过和播放事件。新版本重装与业务分流均发生在成功之前，单次前后对比无法区分各自的影响。

额外的 Armbian 出口采样记录到了启动、直播业务、频道列表、升级和数据上报的 HTTP 交换。登录成功的请求与返回由同一时段的 Armbian 代理日志和 ADB 应用日志共同核对。

## 如何复核

1. 用 [校验清单](SHA256SUMS.txt) 校验 APK 与数据文件。
2. 在具备合法设备绑定且能访问河南移动 IPTV 的环境中打开 App。用 ADB 读取该应用进程的日志，查看 `/aaa/login`、`rtCode`、`status` 和鉴权结果。不要在报告中保留请求体、令牌或设备标识。
3. 在有转发的部署中，用网关的域名规则日志和 Armbian 上游连接记录核对时间、目的域名及端口。分别检查直播首帧、后续分片和鉴权结果。
4. 从 [streams.csv](sources/streams.csv) 选取地址检查 HLS 索引和视频分片。需要回看时，由客户端提供对应的节目时间。

## 取证索引

- V4.1.6H APK 清单：`ev_1961dd484d16fe3ba42ee21215a7e1855f111a7d959b92be046e2afa07144c52`
- V4.1.6H 的 `GrapeContext.AAA`：`ev_870e6eba7738a7399aa2a5b34db1b0b958df6bf9697a56450347ff61150fb696`
- V4.1.6H 的 `Net.loginAsync`：`ev_d0e91ad49cc49c8d9e51d72ef98160c6c011b318ab8a0c6b3eb4e7fc088c56bf`
- V4.1.8Z 的 `GrapeContext.AAA`：`ev_905151506c527820c008d17628006b85b208e391913ace47f1edf6d222c6780e`

公开记录仅包含相关服务、路径和验证结论。播放清单只保留内容路由所需的公开参数。
