# FLOM SP-21-12S 安卓泵控

[English](README.en.md) · [下载 APK](https://github.com/slddh/flom-pump-control-android/releases/latest) · [MIT 许可证](LICENSE)

主屏显示泵的运行状态、泵回报流量和设定流量，提供启动、停止和设定流量。连接详情、设备功能和命令日志可单独打开。

小米平板 7 Ultra 和小米 17 Pro Max 使用同一个 APK。平板竖屏和窄窗口采用居中单栏，宽横屏将监控与运行控制并排显示。1.3.0 将 USB 会话与界面分开管理，保留全屏、分屏和语言切换时的连接。分屏中应用可见时继续轮询，实际拔出 USB 时状态显示为未知。

点主页右上角 **EN** 切换为英文，或点 **中文** 切回中文。选择会保存，状态、菜单、确认与故障提示会随界面切换。历史日志保留写入时的文本及原始 TX/RX。

1.2.0 在连接和泵控按钮上用安卓着色器模拟背景折射、柔化和边缘高光。状态与流量留在实色面板，启动与停止仍有独立的颜色和文本。系统提高对比度时（Android 14 及以上），应用使用实色按钮与清晰描边。 [Apple 材质设计指南](https://developer.apple.com/design/human-interface-guidelines/materials) · [Android RuntimeShader](https://developer.android.com/reference/android/graphics/RuntimeShader)

## 连接与使用

1. 用 USB-C OTG 接入受支持的 USB 转 RS-232C 转接器，再通过原有交叉串口线连接泵。如果转接线本身已经交叉，沿用已工作的线序即可。
2. 打开 **FLOM 泵控**，点 **连接 USB**，选择转接器端口并授予 USB 权限。默认使用原 Windows 实机配置 **9600 8N2、无流控、ASCII、CRLF**。手册允许 1 位停止位，可在串口设置切换。
3. 等待 `Q2` 和 `Q3` 回读。停止状态下可以设置流量。启动前，应用会重新读取泵状态及设定流量，并与确认对话框中的数值核对。运行中、停止中和状态未知时可发送停止。
4. 应用在前台每次 `Q2` 查询结束后间隔约 1 秒刷新，约每 10 秒额外更新 `Q3`。偏离预期的回包、设备错误码和通信超时会显示在主屏。锁屏、离开应用或拔掉 USB 只影响监控和通信，泵由设备自身控制。

泵回报流量来自 `Q2`，用于观察设备报告的运行值。判断液体是否实际从出口流出，需观察液路或使用独立流量计。流量输入限制为 0.010–2.000 mL/min，以整数 µL/min 编码，具体步进由设备固件决定，写入后以 `Q3` 验证。用户发出停止时，应用优先安排下一条未发送的写入为停止指令。已在处理的串口请求会先返回或超时。

命令日志记录操作、TX、RX、错误和回读结果，可在应用中复制。保留最近两段日志文件，每段约 192 KiB。

## 源码与协议映射

Tera Term 的 `CommResetSerial` 配置串口，`CommSend` 发送缓冲区数据。`TTLSendBinary` 转发宏的字节参数，`TTLWaitRegex` 在接收缓冲区匹配回包。检索所分析的 Tera Term 提交未发现 FLOM 专用命令。Windows 实机宏用 `sendbinary 'P1,…' 13 10` 发送泵指令，再按 `Q2`、`Q3`、`OK`、`E,nn` 匹配反馈。安卓端复现串口字节与查询流程，使用 Android USB Host API 和固定版 USB 串口驱动。 [Tera Term 串口源码](https://github.com/TeraTermProject/teraterm/blob/5d134ef8500054b65a91401be71da40b52056d48/teraterm/teraterm/commlib.c#L143) · [Tera Term TTL 源码](https://github.com/TeraTermProject/teraterm/blob/5d134ef8500054b65a91401be71da40b52056d48/teraterm/ttpmacro/ttl.cpp#L4099) · [Android USB Host](https://developer.android.com/develop/connectivity/usb/host)

指令与状态码按 FLOM SP-21/22 操作手册第 21–22 页。型号功能按第 25 页和 FLOM 产品目录。 [FLOM 操作手册](https://www.revodix.co.kr/superboard/data/board/menupump/237106713_qyZ43zmX_b6c9911ad71cbd4f935180fe2be3ce4fd5614c54.pdf#page=23) · [FLOM 产品目录](https://www.flom.co.jp/pdf/new_catalog_ver9.1.pdf)

| 界面 | 指令和回读 | 证据 |
| --- | --- | --- |
| 实时状态及泵回报流量 | `P1,Q2`。`0` 停止、`1` 运行、`D` 正在停止、`9` 故障。五位流量为 µL/min。 | `0` 和 `1` 有同一台泵的 Windows 回包。其余两种状态按手册解析。 |
| 读取设定流量 | `P1,Q3`。返回快速回程模式和五位设定流量。 | Windows 回包中观察到模式 `2` 和流量值。 |
| 启动 / 停止 | `P1,G1,1` / `P1,G1,0`。发送后读取 `Q2` 验证，收到 `OK` 仅记录为应答。 | 启动有 `OK` 和运行回包。一次停止请求返回 `E,35`，后续 `Q2` 显示停止，无法从该次记录确定停泵原因。 |
| 设置流量 | `P1,S3,nnnnn`，再用 `Q3` 核对。 | 停止时写入 0.100、0.500、1.000、2.000 mL/min 的 Windows 回读均匹配。 |
| 快速回程 | `P1,S2,1` 关闭，`P1,S2,2` 开启，用 `Q3` 验证。 | 手册定义，写入待实机验证。 |
| 外部错误信号 | `P1,SE,0` 关闭，`P1,SE,1` 开启。 | 手册定义，协议表未列出回读指令。写入待实机验证。 |
| 查询 / 重置泵缸累计循环 | `P1,Q5` / `P1,R,4`，清零后重新读取计数。 | 手册定义，待实机验证。 |
| 清除泵故障 | `P1,R,2`，随后用 `Q2` 核对是否回到停止。 | 手册定义，待实机验证。 |
| 异常反馈 | `P1,E,nn` 显示原码和手册含义。未知码保留原码。 | `E,35` 有历史回包。其余按手册解析。 |

SP-21-12S 无压力传感器，面板不提供实时压力与 `S6` 压力限值设置。`Q2` 和 `Q3` 的压力占位字段保留在原始日志。定量送液、流量校准、输入模式切换、运行时通过 `S3` 改流量、固件实际流量步进和外部信号当前值，均缺少与本机串口行为相符的确认资料。

## 构建与验证

使用 JDK 17、Android SDK Platform 36、Gradle Wrapper 8.13 和 AGP 8.13.2。在 Windows 下，将工程复制到英文路径后运行以下命令，或从该路径用 Android Studio 打开工程。

```powershell
.\gradlew.bat :app:assembleDebug
```

输出位于工程内 `app/build/outputs/apk/debug/app-debug.apk`。该版本最低支持 Android 13（API 33），目标 Android 16（API 36）。USB 串口驱动源自 v3.9.0，MIT 许可证随源代码保留。 [usb-serial-for-android v3.9.0](https://github.com/mik3y/usb-serial-for-android/tree/v3.9.0)

不接泵也可运行协议回归检查。使用 JDK 17，从工程目录执行。

```powershell
New-Item -ItemType Directory -Force build/protocol-check | Out-Null
$src = 'app/src/main/java/lab/flom/control'
javac -encoding UTF-8 -d build/protocol-check "$src/FlomProtocol.java" "$src/PumpSession.java" "$src/PumpText.java" tests/ProtocolCheck.java
java -cp build/protocol-check lab.flom.control.ProtocolCheck
```

已通过 Gradle 构建、APK 签名校验、Android Lint 和 JVM 协议回归检查。测试覆盖分包与粘包、串口回包解析、启停确认、设定值不符、`E,35`、超时及维护流程。已有小米平板 7 Ultra 基本功能的实机反馈，1.3.0 的分屏连续性仍待实机复测。 [第三方许可证与来源](THIRD_PARTY_NOTICES.md)
