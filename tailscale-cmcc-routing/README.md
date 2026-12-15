# 河南移动 IPTV 的 Tailscale 分流

目标是让 Android TV 和安卓手机访问 `*.ha.chinamobile.com` 时，经 Tailscale 到达河南移动侧的新设备，再由该设备的运营商链路访问实际业务。播放器继续使用原始 URL，以保留域名、端口、HTTP Host 和 TLS SNI。

## 上线时选择方案

| 新设备现场实测结果 | 采用方式 |
| --- | --- |
| App Connector 能解析真实频道域名、发现 A/AAAA 路由，且新设备能从运营商链路访问结果 | Tailscale App Connector。用域名发现目标地址，适合地址变化的场景 |
| 域名依赖运营商 DNS，且解析出的业务地址落在已确认的运营商专用网段 | Split DNS + Tailscale 子网路由。DNS 和业务流量都经新设备 |
| 地址变化且无法限定在安全的网段内，或者业务 IP 与其他站点共享且需要按域名严格隔离 | 暂缓扩大试点。另行评估客户端或局域网网关上的域名代理，并验证播放器协议兼容性 |

两种 Tailscale 方案最终都按目的 IP 转发。若其它域名共享该 IP，它们也可能走新设备。根域 `ha.chinamobile.com` 单独确认。App Connector 的通配符只匹配子域，Split DNS 的后缀规则会覆盖根域及子域。订阅源、EPG、跳转目标、播放清单与分片可能使用不同域名，先从实际播放确认依赖，再决定是否纳入。

## 现场记录

- 新设备系统、Tailscale 版本、设备标签、运营商出口接口和运营商 DNS。
- 实际订阅中至少两个可播放频道的主机名、协议、端口、CNAME、A/AAAA 及跳转或分片主机名。记录时去掉 URL 中的令牌和查询参数。
- 一台外网试点设备及其 DNS 路径。电视可以直接入网时先用 Tailscale 客户端。电视只接局域网时，需由电视实际使用的 LAN 网关转发目标路由，并让电视的 DNS 请求走该网关配置的对应解析路径。先验证网关本机，再从电视验证。
- 检查业务网段与客户端 LAN、其他 Tailscale 广告路由是否重叠，IPv4 和 IPv6 分别验证。

## 方案 A · App Connector

1. 让支持 IP 转发的 Linux 新设备加入 tailnet，确认它本机可以播放真实频道。按官方流程启用 IP 转发，为设备分配专用标签（例如 `tag:cmcc-iptv-connector`），在该设备执行 `sudo tailscale set --advertise-connector`。
2. 合并现有 tailnet 策略，授予试点客户端发现连接器所需的权限，并按实际目标与端口授予业务访问权限。检查现有 grants/ACL 是否已允许更大范围。初次试点检查并审批实际发现的路由。
3. 在管理后台 Apps 新建 Custom 应用，选择该标签。先填两个实际频道域名，试通后扩到 `*.ha.chinamobile.com`。如果 tailnet 使用 GitOps 或 Terraform，在原有策略源里配置。
4. 确认客户端使用 Tailscale DNS 并接受相应路由。Linux 试点客户端可执行 `sudo tailscale set --accept-dns=true --accept-routes=true`。清除应用 DNS 缓存后发起真实播放，确认发现路由、客户端收到路由、新设备从运营商接口发出业务流量。

[设置 App Connector](https://tailscale.com/docs/features/app-connectors/how-to/setup) · [通配符、CNAME 和路由发现](https://tailscale.com/docs/reference/best-practices/app-connectors)

## 方案 B · Split DNS + 子网路由

1. 在新设备上配置专用于该后缀的 DNS 转发器，只在 tailnet 接口提供 DNS 查询，把 `ha.chinamobile.com` 后缀请求转给现场运营商 DNS。防火墙和 tailnet 策略允许试点客户端访问其 TCP/UDP 53。先从试点客户端直接查询转发器，对照现场解析结果。
2. 启用新设备 IP 转发，仅发布确认可达且归属明确的目标 CIDR。IPv4 单地址用 /32，IPv6 单地址用 /128。使用 `tailscale set --advertise-routes=<完整路由列表>` 时，列表要包含设备已发布且需要保留的路由。审批新路由，并授权试点客户端访问业务端口。
3. 在 Tailscale DNS 新增受限名称服务器，填写新设备的 Tailscale IP，域填 `ha.chinamobile.com`。这项 DNS 配置对使用 tailnet DNS 的客户端生效，先确认已有客户端的影响。路由与转发器验证通过后再添加。
4. 客户端用系统解析器查询实际域名并播放。检查解析出的每个可用地址都有对应路由。若出现无法经新设备转发的 AAAA 或新的业务网段，先排查并补全转发路径，再扩大范围。

[受限名称服务器](https://tailscale.com/docs/reference/dns-in-tailscale) · [子网路由配置](https://tailscale.com/docs/features/subnet-routers)

## 验收与回退

- 先记录切换前的解析和访问表现。切换后从外网实际起播、切换频道、切换线路，并重新打开应用检查播放。成功解析和 Tailscale ping 仅用于定位连通性。
- 在新设备运营商接口按已确认的目标 IP 和端口观察连接或封包计数，核对时间与试点播放一致。另测 GitHub Pages 订阅和普通网站，确认流量分流结果符合预期。
- 试点发现解析、业务转发或其它站点异常时，方案 A 禁用新增 App 并检查新增路由是否撤回；方案 B 移除新增受限 DNS 条目，再撤销新增路由批准并从广告列表移除。最后恢复本次变更的访问规则、客户端或 LAN 网关设置，清除缓存并复测原链路。

当前为上线准备。实际 DNS、网段、接入方式和播放验收以新设备现场结果为准。
