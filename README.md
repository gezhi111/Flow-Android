# 流舟 Flow 1.0

适用于 Android 14 及以上的 ARM64 手机。原生 Java 界面和 Android VpnService，使用开源 Mihomo 与 hev-socks5-tunnel。无账号、内置节点或订阅服务。与 Clash Meta for Android 无隶属关系。

[English](README.en.md) · [版本发布](https://github.com/gezhi111/Flow-Android/releases) · [反馈网络问题](https://github.com/gezhi111/Flow-Android/issues/new?template=network.md) · [从源码构建](#构建) · [验证记录](TESTS.md) · [许可证](LICENSE)

<img src="tests/device/Home.png" alt="Android 14 模拟器上的流舟首页，使用本地测试节点" width="290">

## 安装与升级

使用前请备份原始配置，断开其他 VPN。安装自行构建的 `Flow.apk`。包名为 `cn.flow.app`。不同签名的安装包不能直接覆盖安装。卸载会清空本地数据，请先确认原始配置仍然可用。应用可读取 0.2 的加密目录，首次启动会尝试迁移兼容的 0.1 配置。不要公开订阅地址、UUID 或私钥。

1. 打开“配置”，选择“添加订阅”或“导入 YAML”。只支持含顶层 proxies 的 UTF-8 Clash YAML。订阅必须直接返回 HTTPS 200，可用 gzip。不跟随重定向，不接受 Base64 列表、单条分享链接或仅含 proxy-providers 的文件。
2. 可保存 8 份配置，每份最多 2 MiB 和 500 个兼容节点，合计不超过 6 MiB（包括元数据）。断开后可切换、删除、手动更新订阅。更新时先校验，失败保留原配置。优先按旧节点名和类型选中，未匹配时选第一项，使用前请核对。
3. 在“连接”页点击节点名称，确认选择。点“测延迟”验证单条路线。断开后点“批量测速”按顺序逐个测量，可停止。点节点列表查看从快到慢的排序，测试不会切换节点。批量结果只在本次进程中保留。测速会访问 www.gstatic.com/generate_204，等待 HTTPS 204 响应。时间包含代理连接、TLS 和服务器响应，排除内核启动时间。测试不代表下载速度或所有站点可用。断开时测速走所选节点，运行时单测走当前路由。
4. 在“设置”里检查路由模式、DNS 和直连应用。返回“连接”，点连接并同意系统 VPN 请求。用浏览器确认所需网站可用。可在首页、通知或系统 VPN 设置中断开。
5. 如果 Wi-Fi 超时，先在首页测一次延迟，查看连接日志中的默认网络、系统验证状态和隧道重启时间，再手动重连并复测。移动网络对比请留意流量资费。日志不标记具体接入点，也不能独立判定故障原因。

本开发分支在单次测速或定时检查超时时显示所处阶段。请在重连前对照实际网页能否打开，参见[四种超时提示](TESTS.md#区分测速超时和实际流量中断)。

VPN 连接期间，首页「测延迟」只保留当前内核的结果。内核重启会清空旧结果。收到默认网络断开或切换通知后，即使关闭了自动重连，流舟也会取消旧网络上的手动测速，清空旧读数并忽略迟到的结果。等网络稳定后可再测一次。

测速时，代理连接、TLS 握手和等待 HTTP 状态码各有 8 秒。每个阶段收到部分数据后继续计时，不会重新获得 8 秒。整次测速可能超过 8 秒。超时只关闭本次测速连接，后续是否重连取决于定时检查设置和连续失败情况。

## 路由规则

| 设置 | 作用 |
| --- | --- |
| 全局代理（默认） | VPN 内的 IPv4 流量经当前节点转发 |
| 规则分流 | 命中手动配置的 IPv4 CIDR 网段时走 DIRECT，其余走当前节点。默认直连 10/8、172.16/12 和 192.168/16 三段私有地址。支持最多 64 行，掩码为 1 到 32 |
| 全部直连 | VPN 保持运行，内核直接访问目的地，不经远端节点。仍需已导入的配置 |
| 应用分流 | 列出系统允许读取的可启动应用。勾选项完全绕过 VPN，可能同时使用系统 DNS 和 IPv6。流舟自身始终排除，避免回环 |
| DNS | VPN 下发一个 IPv4 地址，默认 1.1.1.1。节点需要支持 UDP。系统私人 DNS 与应用内置 DNS 可能影响行为 |
| 主题 | 跟随系统、浅色或深色 |

不会执行订阅中的监听器、规则、策略组、控制 API 或 DNS 设置。读取 Profile.KEYS 列出的节点字段，优先适配 VLESS TCP Reality，建议为纯数字 short-id 加引号。支持基础 Trojan、VMess、SS、SOCKS5。跳过带插件、代理链或显式跳过证书校验的部分节点。导入和语法校验均不能保证实际可用。

## 稳定性与隐私

默认开启内核异常及默认网络切换后的重连。在已有 VPN 接口的情况下，重启内核和转发模块时保留该接口，间隔为 1、4、16 秒，滚动两分钟最多重试三次。手动重连也计入。本开发分支中，服务收到的手动重连请求只作用于当时的内核。若该内核已在重启，旧请求不会让新内核再次重启。首次申请 VPN 或加载配置失败时请先检查授权和节点。用户主动断开、撤销授权或系统杀死应用后不自动复活。重试耗尽或服务关闭时网络可能恢复直连，不提供永久断网保护。

本开发分支的“定时连通检查”默认关闭。开启后约每分钟检查一次。只有 HTTPS 204 会产生有效延迟。若测速站通过已验证的 TLS 连接返回其他有效的最终状态码（例如 302 或 503），流舟会清零连续失败次数并保持连接，约一分钟后再测，不跟随重定向。

首次超时、连接失败或收到无效状态码时，约 15 秒后复测。如果两次都已完成 TLS 握手、随后在“HTTP 响应”阶段超时，流舟会保留隧道，约一分钟后再测。两次都没有有效延迟值。若真实故障也只表现为 HTTP 响应超时，这项检查不会自动重启内核，请对照实际浏览结果判断是否需要手动重连。

其他连续两次失败（包括不同阶段的超时）仍会请求重连。同一次 VPN 会话中，定时检查触发的重连至少间隔 5 分钟。若处于冷却期或两分钟内已重试三次，流舟会保留当前隧道，约一分钟后再测。冷却结束不会立即重启，仍需一组新的连续失败。手动重连、切网和内核退出仍按原来的两分钟重试限制处理。

系统报告默认网络断开或切换时，流舟会取消旧网络上正在进行的定时检查，清除连续失败计数。网络恢复或切换后，默认网络保持不变至少 1.5 秒才进入自动重连流程。

如果内核和转发模块仍在运行，但两分钟内已重试三次，流舟会保留当前隧道。切网重连会等到有可用次数且最新网络稳定后再执行，期间暂停定时检查。受限的手动重连只在事件页提示，请稍后再试，不会排队执行。等待期间仍可主动断开。保留隧道不保证网络可用，内核或转发模块退出且重试用尽时，VPN 仍会关闭。

单个测速站持续超时仍可能引起误报。限频也可能延迟真实故障的自动恢复。检查经过内核回环代理，无法验证 TUN、系统 DNS 或其他站点。

VPN 仅设置 IPv4 路由，依赖系统阻止隧道内 IPv6。网络与系统存在例外，不承诺防泄漏。节点服务商能观察部分元数据，SOCKS5 自身不提供加密。配置文件和订阅链接使用 Android Keystore 管理的 AES-256-GCM 密钥加密保存，关闭系统备份。订阅请求直连来源。应用分流包名和路由偏好在应用私有设置中存储。内核临时明文文件创建在私有目录，正常加载后删除，异常退出可能残留，下次启动尝试清理。回环 SOCKS 监听使用随机端口，TCP 有随机认证。事件日志仅在内存保留最近 120 条，不写入访问内容、原始内核日志或订阅地址。

## 构建

在 Linux x86_64 上准备 JDK 21、Android SDK Platform 35、Build Tools 35.0.0，以及 Bash、curl、OpenSSL、gzip、zip 和 unzip。以下命令在仓库根目录运行。将 `ANDROID_HOME` 指向本机 Android SDK。

### 下载依赖

```bash
export BT="$ANDROID_HOME/build-tools/35.0.0"
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
export ECJ="$PWD/.deps/ecj.jar"
bash bootstrap.sh --tests
```

脚本从上游发布页和 Maven Central 获取指定版本，先核对 SHA-256 再使用。仅构建手机包时可省略 `--tests`。

### 本地签名与编译

单独保管密钥和密码文件。第一次构建会生成本地密钥，后续升级使用同一对文件。仓库不包含原测试包的签名私钥。

```bash
set -eu
umask 077
sign_dir="$HOME/.local/share/flow-android"
mkdir -p "$sign_dir"
export PASSWORD_FILE="$sign_dir/password" KEYSTORE="$sign_dir/flow.p12"
if [ ! -e "$KEYSTORE" ] && [ ! -e "$PASSWORD_FILE" ]; then
  openssl rand -hex 20 > "$PASSWORD_FILE"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass:file "$PASSWORD_FILE" \
    -alias flow -keyalg RSA -keysize 3072 -validity 3650 -dname CN=FlowLocal
fi
bash build.sh
```

生成的 `Flow.apk` 在仓库根目录。构建结束后自动校验签名。重新签名后的 APK 哈希与历史测试包不同。

## 复测与依赖

完成上方带 `--tests` 的依赖下载后，使用 Python 3、OpenSSL 和 JDK 运行 `bash tests/regression.sh`。请保持本机 31233 至 31238 端口空闲。测试使用本机模拟服务，一次性证书仅用于测试进程，不会修改系统信任设置。

运行 `FLOW_SOAK_SECONDS=300 bash tests/regression.sh` 可在模拟测速超时前先保持两条 TCP 连接 5 分钟，分别检查持续传输和空闲后恢复传输。详见[长连接测试](TESTS.md#测速超时期间的-tcp-长连接)。

部分 Android 与 Linux 环境限制读取 netlink 接口。为兼容直连 UDP，内核子进程使用 DISABLE_LOOPBACK_DETECTOR=true，避免通过枚举接口做回环判断。VPN 明确排除本应用，配置最前面拒绝回环地址上指向当前本机监听端口的连接及目的地址 0.0.0.0。此设计依赖 Android 的应用排除机制，不能把这套运行参数直接套到其他透明代理环境。

可选设备测试仅适用于干净的测试模拟器。先按以上方式配置好绝对路径 SDK 和签名环境变量。运行 `bash tests/device/x86.sh` 生成测试架构包，然后在 out/emulator 子目录用 `bash tests/device/build.sh` 和 `bash tests/device/run.sh`。脚本使用 adb 在一次性模拟器上授予 VPN 测试权限，创建本地假节点。设备测试包独立于手机 APK，不应安装到日常手机。测试结论详见 TESTS.md。

## 许可证与上游项目

流舟应用源码采用 [GNU GPL v3](LICENSE)。第三方组件沿用各自的许可证，相关文本见 [assets](assets/)。构建所需的第三方二进制由脚本获取。

- [Mihomo v1.19.34](https://github.com/MetaCubeX/mihomo/releases/tag/v1.19.34) GPL-3.0，android-arm64-v8 发布包解压为 libmihomo.so，作为独立进程运行。原 gzip SHA256 为 48a71fc6a68e2909587176e0ab7185d8f2fac298fa96ccdacf30ea86ab2359b5。
- [hev-socks5-tunnel 2.21.0](https://github.com/heiher/hev-socks5-tunnel/releases/tag/2.21.0) MIT，从 AAR 提取 classes.jar 和 arm64-v8a 动态库。原 AAR SHA256 为 1bbdf035cf1185bcff63a3c8396b4949cff8cf385023d3f4d16dff786902ad34。
- [SnakeYAML 2.3](https://repo.maven.apache.org/maven2/org/yaml/snakeyaml/2.3/) Apache 2.0。
