# 麒麟现场摄像机通道更新

**此清单方案已由[动态网关1.3](README-gateway.md)替代，请改用 `FireRelay-Kylin-Gateway-1.3.0.tar.gz`，不再执行旧的 `update-cameras.sh`。以下仅保留历史说明。**

此更新包适用于已安装 `/opt/firecontrol-relay`、已通过独立 SSH 密钥转发对讲的现场麒麟电脑。
用传装置和摄像机均在现场 VPN 内，由同一台麒麟访问。麒麟主动连接生产服务器 SSH 入口，服务器不需要直接加入 VPN。

| 摄像机 SDK 地址 | 服务器内部通道 |
| --- | --- |
| 10.5.90.150:37777 | 127.0.0.1:33777 |
| 10.5.90.158:37777 | 127.0.0.1:33778 |
| 10.5.90.178:37777 | 127.0.0.1:33779 |

## 现场操作

把 `FireRelay-Kylin-CameraUpdate-20261129.tar.gz` 复制到麒麟电脑。在终端进入文件所在目录执行：

```sh
tar -xzf FireRelay-Kylin-CameraUpdate-20261129.tar.gz
cd FireRelay-Kylin-CameraUpdate-20261129
sudo sh update-cameras.sh
```

需系统已有 `python3`、`sha256sum` 和原对讲转发程序。更新只向现有 production 清单合并三台摄像机，保留其他摄像机、VPN 监听地址、用传目标、开发配置、账号和配对密钥，切换 production 后重启原服务。用传设备连接会短暂中断后重连，正在进行的对讲需重新开始。更新包不包含 SSH 私钥、服务器密码或摄像机密码。

映射冲突或校验不通过时停止更新；配置校验通过后才保存。原配置备份在 `/opt/firecontrol-relay/config.json.before-cameras-时间戳`；服务启动失败会自动恢复原配置。脚本可重复执行，不会重复加入同一摄像机。

更新后会逐台输出 `CAMERA_TCP_OK`，这只表示麒麟能连到摄像机端口。若某台失败，记录其 IP 和错误，检查该 VPN 路由、设备在线状态及 37777 端口。不要通过更换公共密码或把它映射到其他摄像机来绕过网络错误。

服务日志应有三条“对讲映射”，且没有持续出现 SSH 反向端口申请失败：

```sh
sudo systemctl status firecontrol-relay --no-pager
sudo journalctl -u firecontrol-relay -n 80 --no-pager
```

然后打开 `https://dcjd.jnrhtx.top:18880`，网页的对讲绑定继续填写摄像机真实 IP 和 SDK 端口，凭据选 `default`。逐台验证“浏览器讲话现场听见”和“现场讲话浏览器听见”。服务器本机监听成功和 TCP 检查通过均不能代替真实声音验收。

若需人工回退，用实际备份文件名替换下面的路径：

```sh
sudo install -o root -g fire-relay -m 640 /opt/firecontrol-relay/config.json.before-cameras-实际时间戳 /opt/firecontrol-relay/config.json
sudo systemctl restart firecontrol-relay
```

## 后续新增摄像机

所有对讲都经这台麒麟，但当前版本按摄像机清单建立独立 TCP 通道，不会自动扫描整个 VPN。当前上限为 8 台已配置摄像机、后端默认最多同时对讲 4 路；这不是 VPN 本身的限制。更多设备须先扩容程序，不应只修改清单绕过校验。

新增一台时同时更新三个位置：

1. 麒麟 `config.json` 的 `destinations.production.intercom.cameras`，或由维护方更新本包的 `cameras-production.json`，重新生成校验和后交现场执行。
2. 后端源码资源 `RuoYi-Vue-master/ruoyi-admin/src/main/resources/fire-dahua-tunnels-prod.properties`，填写相同的真实 IP、SDK 端口及唯一的服务器本机端口。它只在 `prod` 生效，正常 Maven 打包、上传原 JAR、原方式重启即可；本地默认开发环境继续直连 VPN 摄像机。
3. 服务器现有专用对讲 SSH 公钥的 `permitlisten` 和 `/etc/ssh/sshd_config` 对应账号的 `PermitListen`，两处均授权相同的 `127.0.0.1:端口`。SSH 策略修改后先执行 `sshd -t`，再 reload sshd。这些内部通道不需要开放公网端口。检查服务器外部 properties 中同名映射，避免旧配置覆盖新 JAR。

仅在网页增加绑定或修改密码，不会创建新网络通道。每台摄像机必须映射到自己的 IP，不能共用另一个摄像机的通道。
