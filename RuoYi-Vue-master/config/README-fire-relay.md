# 跟随原项目部署：麒麟转发接收和摄像机对讲

服务器上的用传接收、大华SDK对讲和网页接口都在本项目的同一个 `ruoyi-admin.jar` 中。`FireRelayServer` 是Spring管理的接收组件，跟随后端启动/停止；大华SDK由原对讲服务调用。服务器无需再启动一个接收程序或对讲程序。

此前“服务器更新包”中的JAR就是本项目构建结果，其余是证书、配置和首次SSH授权材料。麒麟电脑才单独运行ARM64转发程序。

## 原部署方式继续使用

在 `RuoYi-Vue-master` 构建：

```sh
mvn -pl ruoyi-admin -am -DskipTests package
```

将 `ruoyi-admin/target/ruoyi-admin.jar` 上传到宝塔中原Java项目的JAR位置，沿用原项目、运行账号、数据库、外部prod配置和启动命令，然后在原项目中重启。原有 `--spring.profiles.active=druid,prod` 参数保留。不创建第二个Java项目，也不新增服务器端业务服务。

## 首次补充生产配对配置

为避免将生产私钥写入代码仓库，证书和配对密钥保留在服务器配置文件中。项目已支持自动读取工作目录下的 `config/fire-relay-local.properties`，无需为了此功能新增Java启动参数。

配套材料位于 `tools/fire-relay-linux/dist/FireRelay-Server-Intercom/project-config/config`。将其中的 `config` 目录合并到**宝塔原Java项目的工作目录**，保留服务器原有其他配置文件：

```text
原Java项目工作目录/
├── ruoyi-admin.jar
└── config/
    ├── fire-relay-local.properties
    └── fire-relay-private/
        ├── receiver.p12
        ├── keystore-password.secret
        └── relay.secret
```

`fire-relay-local.properties` 同时包含接收端和对讲映射配置。生产证书、密钥与已提供的麒麟包配对，不要重新生成。若服务器已经有不同的同名配置，请先合并，不覆盖现场配对或业务配置。不要用生产文件覆盖当前开发电脑的 `config/fire-relay-local.properties`。

目录和文件需允许原后端运行用户读取，例如现有账号 `www`。证书和密钥不放到Nginx网站根目录，不提交Git。若原Java项目已有其他外置 `config` 路径，保持原路径并合并相同配置；也可通过服务环境 `FIRE_RELAY_CONFIG` 指向此properties文件。

**相对路径以Java项目的工作目录为基准，不以properties文件所在目录为基准。** 例如当前服务器的JAR在 `/opt/firecontrol/app/ruoyi-admin.jar`，配对材料放在兄弟目录 `/opt/firecontrol/config`，则密钥路径应写成：

```properties
fire.relay.key-store=/opt/firecontrol/config/fire-relay-private/receiver.p12
fire.relay.key-store-password-file=/opt/firecontrol/config/fire-relay-private/keystore-password.secret
fire.relay.secret-file=/opt/firecontrol/config/fire-relay-private/relay.secret
```

项目也兼容从工作目录的 `../config/fire-relay-local.properties` 导入配置。新增或修改配置后，必须在原宝塔Java项目中重启才会生效。重启前确认后端运行账号可读取三个配对文件；启动成功应出现127.0.0.1:22000监听，不能只以8080正常判断接收端已启用。

## 设备来源网段的维护位置

日常调整网段，只需修改各接收端**实际加载的外置配置**中的这一项，然后重启该后端：

```properties
fire.relay.allowed-source-cidrs=10.5.89.0/24,10.5.90.0/24,10.5.91.0/24
```

开发电脑使用本目录的 `fire-relay-local.properties`；生产服务器使用其原Java项目实际加载的同名文件，或 `FIRE_RELAY_CONFIG` / 启动参数指定的外置文件。本地编辑不会自动同步服务器；仅替换JAR也不会覆盖服务器已有的外置值。显式的命令行参数或其他更高优先级配置若指定了同一属性，需同步核对。`FIRE_RELAY_SOURCE_CIDRS` 是 `application.yml` 中默认值的环境变量入口；已有外置文件显式设置本属性时，不要只改该环境变量。

这些列表是覆盖关系，不会把多个文件中的网段合并。`application.yml` 和 `FireRelayProperties` 中的列表分别用于应用默认配置和未绑定配置时的兜底；生产示例、`tools/fire-relay/build.py` 以及旧版 `install-receiver.sh` 分别供不同打包/安装入口生成配置。它们不需要在运行时逐一填写，但仓库的默认部署范围变更时应一起维护，避免新安装恢复旧值。测试接收端直接复用属性类的默认列表，再额外允许测试用回环地址。

本地开发与生产应保持业务需要的网段一致；监听地址、证书路径和配对密钥按各自环境保留，不要整份互相覆盖。麒麟转发端没有这项来源白名单，新增设备网段无需在其 `config.json` 再写一遍。是否补充现场路由、TCP 2000入站规则，需根据现场现有规则检查；本次配置变更不修改网络或防火墙。

## SSH和SDK的首次准备

麒麟经现有 `218.94.2.84:18881` SSH入口建立通道。第一次须为对应SSH账号添加配套公钥：

```sh
sudo sh authorize-ssh.sh root
sudo sh authorize-intercom.sh root
```

上面的脚本在配套材料目录执行；`root` 替换为麒麟配置中的实际SSH用户名。这是SSH授权配置，只需首次处理，不常驻运行。服务器端口22000和33777供本机访问；对讲通道由麒麟主动建立。

大华Java接口和原生SDK已经通过Maven打进项目。服务器需Linux x86-64。Linux配套动态库目录在 `RuoYi-Vue-master/vendor/dahua-netsdk/native/linux64`，配套材料也包含同样的 `native/linux64`；原后端服务环境的 `LD_LIBRARY_PATH` 应包含其实际安装目录，用 `ldd libdhnetsdk.so` 检查系统依赖。不要另起SDK服务。

摄像机账号、密码和网页来源按下一节随 JAR 发布。网页对讲需要HTTPS或localhost，以及正确的来源白名单和WebSocket代理配置。

## 摄像机配置随原 JAR 一起发布

摄像机配置文件为 `RuoYi-Vue-master/config/fire-dahua-local.properties`，以同目录的 `fire-dahua-example.properties` 为模板。真实文件被 Git 忽略；`ruoyi-admin/pom.xml` 已将这一个文件加入 Maven 资源，普通 `package` 和原有 IDE 打包操作都会将它复制到 JAR 的 `BOOT-INF/classes/fire-dahua-local.properties`，无需额外发布命令或 Maven profile。

配置格式如下，实际密码填写在本地私有文件中：

```properties
fire.video.dahua.credentials.default.username=admin
fire.video.dahua.credentials.default.password=填写摄像机密码
fire.video.dahua.allowed-origins=http://localhost,http://localhost:5173,http://127.0.0.1:5173,https://dcjd.jnrhtx.top:18880
```

继续使用原来的流程：修改配置 → 原方式 Maven 打包 → 上传覆盖原 `ruoyi-admin.jar` → 在原宝塔 Java 项目中重启。只上传这一个新 JAR 即可带上新的摄像机配置，不需要运行额外脚本，也不需要单独同步服务器上的环境文件。所有摄像机共用账号时，网页连接配置统一选择 `default`；每台摄像机仍需绑定自己的真实专网 IP。

后端通过 `spring.config.import` 自动读取 JAR 内的配置，IDE 运行也支持从工作区根目录、Maven 根目录和 `ruoyi-admin` 目录读取同一份源文件。其他开发启动目录可通过 `FIRE_DAHUA_CONFIG` 指定绝对路径；修改后重启本地后端生效。

文件使用 `fire.video.dahua.*` 的实际属性名，覆盖 `application.yml` 内原来引用 `FIRE_DAHUA_USER`、`FIRE_DAHUA_PASSWORD`、`FIRE_DAHUA_ORIGINS` 的占位配置，因此服务器先前设置的这三个旧环境变量不会挡住新包里的配置更新。Linux SDK 路径仍由服务器的 `FIRE_DAHUA_EXTRACT_DIR` 和 `LD_LIBRARY_PATH` 提供，不要在共享文件中填入 Windows 或 Linux 专用路径。服务器若另外显式配置了同名 `fire.video.dahua.*` 属性或 `FIRE_DAHUA_CONFIG` 外置文件，则需核对外置覆盖关系。

`properties` 中反斜杠需写成 `\\`；不能用引号包住整个密码。JAR 内包含摄像机凭据，作为私有后端部署包保存；前端不会获得此文件。Maven 只打包这一个私有摄像机文件，不会把同目录的短信凭据、数据库配置、用传证书和密钥一并装入 JAR。

打包和配置更新不会自动创建摄像机专网通道；例如 `10.5.90.150` 和 `10.5.90.178` 必须分别具备对应的可达路径，不能把它们映射到同一台摄像机。

### 2026-11-29：所有摄像机共用麒麟动态网关

生产对讲通过一个固定的服务器本机端口 `33880` 连接现场麒麟。后端按数据库中保存的真实摄像机 IP 和 SDK 端口，临时为 SDK 建立本机端点，再由麒麟动态连接 VPN 中对应设备。对讲结束即释放端口和连接。不维护摄像机清单、不为每台设备分配反向 SSH 端口，也不再使用旧版 8 台配置上限。

`ruoyi-admin/src/main/resources/fire-dahua-gateway-prod.properties` 只配置网关启用状态和固定端口，在现有 `prod` profile 生效，普通 Maven 打包自动包含。开发环境默认继续直连。发布仍是上传原 JAR 并在原 Java 项目中重启。

现场只需首次升级一次，详见 `tools/fire-relay-linux/README-gateway.md`。以后在网页对讲绑定中填写新设备的真实 IP、SDK 端口、凭据即可，无需同步摄像机清单、重建 SSH 授权或重新发布后端。麒麟需能经 VPN 到达该地址，网段和 SDK 端口须符合统一的网关策略。

当前服务器外部配置的旧逐台映射仅用于现场升级前兼容，网关上线后优先使用动态连接。默认同时对讲 4 路（`fire.video.dahua.max-sessions` 当前可配置 1–16 路），与摄像机绑定总数分开控制。麒麟默认最多 128 条活动 SDK TCP 连接，按实际带宽与设备能力验收。

## 项目运行后的检查

1. 原后端启动成功，日志显示消防转发TLS接入监听127.0.0.1:22000。
2. 麒麟验证摄像机端口和服务器认证，切换production；服务器出现127.0.0.1:33777的SSH反向监听。
3. 网页“山潘新苑”对讲绑定继续使用10.5.90.150:37777，项目内部转成127.0.0.1:33777。点击原话筒按钮验证现场和网页两边的声音。
4. 用传信息仍由同一后端写入原业务数据库。

本地已经验证编译、Java接收及入库、对讲映射、双向SSH数据和断线重连。真实摄像机经服务器的SDK登录及声音仍需现场验收。
