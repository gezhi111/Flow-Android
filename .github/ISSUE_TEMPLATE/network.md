---
name: 连接异常 / Network problem
about: 报告超时、切换或重连问题 / Report a timeout, handoff or reconnect failure
title: "[网络] "
---

此处公开可见。请勿粘贴原始日志、配置、订阅、密钥、UUID、IP、Wi-Fi 名称或设备标识。
This report is public. Omit raw logs, profiles, URLs, keys, UUIDs, addresses, SSIDs and device identifiers.

### 环境 / Environment

- 流舟版本、Android 版本、手机型号 / Flow version, Android version, model
- 网络类型（Wi-Fi、移动网络）、节点协议、路由模式 / Network type, protocol, routing mode
- 自动重连和定时检查是否开启 / Automatic recovery and periodic checks

### 现象 / Observations

- 复现步骤、预期和实际表现 / Steps, expected and actual behavior
- 连接后多久出现，是否锁屏或切换过网络 / Time to failure, screen state, network changes
- 测延迟和实际浏览是否同时失败 / Did both the latency test and browsing fail?
- 若测过长连接，分别说明持续传输、空闲后继续传输和新建连接的结果。无法排除自动重拨时填未知 / If tested, report active, resumed idle and new connections separately. Mark the original connection unknown if the client may have reconnected.
- 若显示超时阶段，仅填写本地代理、代理连接、TLS 握手或 HTTP 响应 / If shown, report only the timeout stage (local proxy, proxy connection, TLS handshake or HTTP response)
- 事件页中是否出现网络验证变化、内核中断或重连上限 / Validation changes, core exits, retry limit

### 可选对照 / Optional comparison

在不改变其他设置的情况下每次只改变一项。未测试的项留空。
Change only one variable per test. Leave untested fields blank.

| 操作 / Action | 是否恢复、持续多久 / Recovery and duration |
| --- | --- |
| 保持 Wi-Fi，只手动重连 / Reconnect Flow on the same Wi-Fi | |
| 保持节点，切换网络 / Switch networks with the same node | |
| 保持网络，换节点 / Switch nodes on the same network | |
