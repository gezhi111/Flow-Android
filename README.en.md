# Flow Android 1.0 · 流舟

[简体中文](README.md) · [Releases](https://github.com/gezhi111/Flow-Android/releases) · [Test evidence](TESTS.md) · [License](LICENSE)

Flow is a Chinese-language Android VPN client built with Java, Android VpnService, Mihomo and hev-socks5-tunnel. It targets **ARM64 phones on Android 14 or later**. Bring your own configuration. Flow provides no accounts, servers or subscription service. It is independent of Clash Meta for Android.

<img src="tests/device/Home.png" width="290" alt="Flow home screen on an Android 14 emulator using a local test endpoint">

## First connection

1. Keep a backup of the original configuration. Disconnect any other VPN. Install an APK signed by a key you trust. Android requires matching signatures for in-place upgrades. Uninstalling Flow removes its local data.
2. Open 配置 (Profiles) and import a UTF-8 Clash YAML file with a top-level `proxies` list, or add an HTTPS subscription that returns the YAML directly with HTTP 200. Redirects, Base64 lists, individual links and provider-only files are unsupported. Flow stores up to eight profiles, 2 MiB and 500 compatible nodes per profile, 6 MiB total including metadata.
3. Select a node in 连接 (Connection). 测延迟 checks for an HTTPS 204 response from www.gstatic.com through the current route. The elapsed time includes proxy setup and TLS. This does not measure bandwidth. When disconnected, 批量测速 tests nodes sequentially without changing the selection.
4. Review 设置 (Settings), tap 连接 and approve the Android VPN prompt. Test a site in your browser. Disconnect from the app, notification or Android VPN settings.

## Routing and reliability

Flow imports supported node fields only. See [Profile.java](src/cn/flow/app/Profile.java) for the allowlist. Imported DNS, rules, groups and control interfaces are ignored. An accepted profile can still contain unreachable nodes.

| Mode | Behavior |
| --- | --- |
| Global (default) | Send covered IPv4 traffic through the selected node. |
| Rules | Connect directly to up to 64 configured IPv4 CIDRs and proxy the rest. Defaults cover the three private IPv4 ranges. |
| Direct | Keep the VPN interface but make direct outbound connections. |

On this development branch, a timed-out single latency test or periodic check reports the last stage reached. 本地代理 indicates local proxy login, 代理连接 means waiting for a SOCKS connection reply, TLS 握手 indicates the TLS handshake and HTTP 响应 means waiting for HTTP status. Compare the result with actual browsing before reconnecting. A failed probe alone cannot establish that the entire tunnel is down.

While the VPN is connected, the home screen shows manual latency results only for the current engine. An engine restart clears the previous reading. When Android reports a change or loss of the default network, Flow cancels the old manual test, clears the reading and ignores late results, even with automatic recovery off. Run a fresh test once the connection settles.

The proxy connection, TLS handshake and HTTP status check each have a separate eight-second deadline. Receiving part of a reply does not reset the clock. A full test can therefore take longer than eight seconds. A deadline closes only that probe’s socket. Automatic restarts depend on the periodic check settings and failure history.

Excluded apps bypass the VPN. Flow itself is excluded to prevent loops. DNS defaults to 1.1.1.1 and requires UDP support. Only IPv4 routes are installed. The app relies on Android for IPv6 handling and offers no permanent kill switch. Traffic may resume directly after a stop or exhausted retries.

Automatic recovery is enabled by default for core failures and default-network switches. The first three restarts wait 1, 4 and 16 seconds in a rolling two-minute window, including manual restarts. On this branch, a manual restart request applies only to the engine active when the service receives it. If that engine is already being replaced, the request does not restart its replacement. Optional connectivity checks are off by default. Only HTTP 204 counts as a latency sample. Another final HTTP status over verified TLS, such as 302 or 503, clears the failure streak and keeps the tunnel running. Flow does not follow redirects. The next check runs about a minute later. Transport failures, timeouts and malformed responses trigger a retry after about 15 seconds.

If both attempts complete TLS but time out during the HTTP response stage, Flow keeps the tunnel open and checks again in about a minute. Neither attempt yields a latency sample. If an outage consistently presents this way, these checks alone will not restart the core. Check actual browsing and reconnect manually if needed.

Other pairs of consecutive failures, including mixed timeout stages, can still request a restart. Within a VPN session, probe-triggered restarts must be at least five minutes apart. If the cooldown is active or the shared retry budget is exhausted, Flow keeps the tunnel open and checks again after about a minute. Each restart decision requires a fresh pair of failures. Manual restarts, network changes and core exits remain subject to the existing two-minute limit only. A probe site outage can still cause a false alarm, and the cooldown can delay recovery from a real outage.

When Android reports that the default network has changed or disappeared, Flow cancels the previous network's periodic check and clears the failure streak. After a switch or a return, automatic recovery waits for the default network to remain unchanged for at least 1.5 seconds.

If all three retries have been used within two minutes and the core and relay are still running, Flow keeps the current tunnel open. A pending handoff waits for both a free retry and a stable default network. Periodic checks pause during that wait. A denied manual request appears in Events and is never queued. You can still disconnect. Keeping the tunnel open does not guarantee connectivity. If the core or relay exits with no retries available, the VPN still closes.

Profiles and subscription URLs use AES-GCM with an Android Keystore key. Subscriptions are fetched directly. The core temporarily reads plaintext in private storage. Abnormal exits can leave files behind. Events stay in memory. For [network reports](https://github.com/gezhi111/Flow-Android/issues/new?template=network.md), omit addresses, credentials, subscriptions, device identifiers and raw logs.

## Build and test

Use x86-64 Linux, JDK 21, Android SDK Platform 35, Build Tools 35.0.0, Bash, Python 3, curl, OpenSSL, gzip, zip and unzip. Set ANDROID_HOME to the SDK root. Run from the repository root. Keep the signing files private and retain both for future upgrades.

```bash
set -eu
umask 077
export BT="$ANDROID_HOME/build-tools/35.0.0"
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
export ECJ="$PWD/.deps/ecj.jar"
bash bootstrap.sh --tests
bash tests/regression.sh

sign_dir="$HOME/.local/share/flow-android"
mkdir -p "$sign_dir"
export KEYSTORE="$sign_dir/flow.p12" PASSWORD_FILE="$sign_dir/password"
if [ ! -e "$KEYSTORE" ] && [ ! -e "$PASSWORD_FILE" ]; then
  openssl rand -hex 20 > "$PASSWORD_FILE"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass:file "$PASSWORD_FILE" \
    -alias flow -keyalg RSA -keysize 3072 -validity 3650 -dname CN=FlowLocal
fi
bash build.sh
```

The build verifies the signature of `Flow.apk`. Tests need local ports 31233–31238. Host regressions and [emulator smoke tests](tests/device/result.txt) do not establish long-running reliability on physical phones.

## Source and licenses

Flow is distributed under [GPL v3](LICENSE). [bootstrap.sh](bootstrap.sh) verifies the upstream downloads before extraction. Component sources include [Mihomo v1.19.34](https://github.com/MetaCubeX/mihomo/tree/v1.19.34), [hev-socks5-tunnel 2.21.0](https://github.com/heiher/hev-socks5-tunnel/tree/2.21.0) and [SnakeYAML 2.3](https://repo.maven.apache.org/maven2/org/yaml/snakeyaml/2.3/snakeyaml-2.3-sources.jar). See [assets](assets/) for third-party licenses.

## Isolated checks

With JDK 21 and ANDROID_HOME set as above, run `bash bootstrap.sh --tests` and then `bash tests/ci.sh`. This runs host regressions and builds an ARM64 APK with a disposable key in a temporary directory. It checks the signature, alignment, packaged file list, license texts and native library digests. It leaves existing APKs untouched. Device testing is still required.

Run `FLOW_SOAK_SECONDS=300 bash tests/regression.sh` to keep one TCP stream active and another idle for five minutes before a simulated HTTPS timeout. Both original streams must still carry data after the timeout and after the next successful probe. This test uses only local loopback services.
