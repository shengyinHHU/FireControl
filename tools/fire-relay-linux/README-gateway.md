# 麒麟动态对讲网关 1.3

此版本替代逐台摄像机配置反向 SSH 端口的方式。摄像机数量不依赖固定 IP 清单，也不受旧版 8 台清单限制。所有摄像机继续通过同一台现场麒麟访问 VPN，用传装置仍使用原有独立通道。

```text
浏览器 HTTPS/WSS ↔ 原 Java 后端、大华 SDK
                       ↕ 按对讲会话临时创建的本机 TCP 端点
                 127.0.0.1:33880（固定通道，不随摄像机增加）
                       ↕ 麒麟主动建立的反向 SSH
                 麒麟本机动态网关 ↔ VPN 内真实摄像机 IP:SDK端口
```

后端从已有的网页对讲绑定读取摄像机真实 IP、SDK 端口和凭据引用，自动转发。每次对讲结束会释放本机临时端口和连接，不为全部摄像机预先占用端口。

## 首次现场升级

适用于已经安装原对讲版 `/opt/firecontrol-relay` 的麒麟 ARM64 电脑。将新版包复制到现场，执行：

```sh
tar -xzf FireRelay-Kylin-Gateway-1.3.0.tar.gz
cd FireRelay-Kylin-Gateway-1.3.0
sudo sh upgrade-gateway.sh
```

需系统已有 Python 3、OpenSSH 客户端及 systemd。升级使用原 SSH 密钥和用传配对，不包含或替换密码、私钥。它保留 VPN 监听地址、用传目标和开发配置，将 production 对讲方式改成动态网关，备份旧程序与配置后重启。用传设备会短暂断开后重连，正在进行的对讲需重新开始。

不要再执行旧的 `update-cameras.sh` 三台摄像机更新包。新版已取消 production 下的 `intercom.cameras` 清单，新增设备无需再次执行升级。

升级后检查：

```sh
sudo systemctl status firecontrol-relay --no-pager
sudo journalctl -u firecontrol-relay -n 80 --no-pager
```

应看到“动态对讲网关”和 SSH 通道启动日志，不能持续出现端口申请被拒。服务器应出现 `127.0.0.1:33880` 的 SSH 监听；不需要新增公网端口。

## 以后新增摄像机

直接在网页原有的对讲连接配置中保存该摄像机的真实专网 IP、SDK 端口和凭据（共用账号时选择 `default`），即可通过麒麟连接。无需增加 SSH 授权、为设备分配服务器端口、修改程序源码或重新发布后端。

默认允许 RFC1918 专网网段和 SDK TCP 37777 端口，不解析域名、不转发公网或回环目标。如果现场 VPN 有明确的网段范围，可统一缩小 `destinations.production.intercom.gateway.allowed_cidrs`；如果以后出现其他 SDK 端口，在 `allowed_ports` 中统一增加端口并重启麒麟服务。这是网段/端口策略，不是摄像机清单。

诊断某个设备时，可执行（替换 IP）：

```sh
sudo sh /opt/firecontrol-relay/run.sh --target production --probe-camera 10.5.90.158:37777
```

`CAMERA_TCP_OK` 仅表示 VPN 中该端口可达。最后仍须在 `https://dcjd.jnrhtx.top:18880` 逐台测试 SDK 登录和双向声音。此 TCP 通道沿用当前已经验证的大华 SDK 对讲模式，若新型号另外使用 UDP 或其他协议，应根据该型号的日志另行适配。

摄像机绑定数量不设旧版 8 台上限；同时进行的对讲仍由后端 `fire.video.dahua.max-sessions` 控制，默认 4 路（当前可配置 1–16 路）。麒麟网关默认最多 128 条活动 TCP 连接。一台摄像机可能使用多条 SDK 连接；实际同时路数需结合带宽、设备能力和服务器资源验收。

## 后端配置与发布

`ruoyi-admin/src/main/resources/fire-dahua-gateway-prod.properties` 自动随原 Maven 打包并在 `prod` 环境启用。摄像机密码仍来自原私有 `config/fire-dahua-local.properties`。继续正常打包、上传覆盖原 JAR、原方式重启。本地默认开发环境继续直连；若本地需要复用已连接服务器的麒麟通道，可先通过自己的 SSH 会话把服务器 127.0.0.1:33880 转到本机同端口，再显式启用 gateway。

服务器只需首次授权固定本机端口 33880：专用对讲公钥的 `permitlisten` 和 sshd 对应账号的 `PermitListen` 两处均允许 `127.0.0.1:33880`，保留 `GatewayPorts no`。不要使用通配公网监听。

旧版逐台映射仅用于现场升级前兼容，动态网关连通后优先使用动态路由；新设备不需要添加旧映射。部署失败时恢复服务器备份的 JAR；现场回退时从脚本输出的 `before-gateway-时间戳` 目录恢复 `fire-relay`（0755）和 `config.json`（0640、root:fire-relay），再重启原服务。
