# FireControl
大厂消防项目

麒麟转发接收和大华对讲已集成在原Java后端 `ruoyi-admin.jar` 中，跟随后端一起启动和停止。服务器按原方式更新Java项目；首次放置配对配置的步骤见 [原项目部署说明](RuoYi-Vue-master/config/README-fire-relay.md)。麒麟电脑单独运行转发程序。

摄像机账号、密码和网页来源放在 `RuoYi-Vue-master/config/fire-dahua-local.properties`（Git 忽略）。原 Maven 打包会自动将此文件装入后端 JAR，继续按原方式打包、上传覆盖 `ruoyi-admin.jar` 并重启即可同步生效。JAR 包含摄像机凭据，用于私有部署。配置格式见上面的原项目部署说明。

生产摄像机对讲通过[麒麟动态网关1.3](tools/fire-relay-linux/README-gateway.md)访问 VPN。摄像机按网页中保存的真实 IP 和 SDK 端口动态连接，不维护固定摄像机清单，也不逐台增加 SSH 端口。现场首次升级后，新增摄像机无需重新打包发布。
