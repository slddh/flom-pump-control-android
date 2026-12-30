# FLOM 编程泵控 · SP-21-12S

[English](README.en.md) · [v1.6.0 发布说明](https://github.com/slddh/flom-pump-control-android/releases/tag/v1.6.0) · [MIT 许可证](LICENSE)

通过 USB 转 RS-232C 在电脑、手机或平板上控制 FLOM SP-21-12S 泵。主页可启停泵、设置流量，查看运行状态、泵回报流量和设定值。两个版本都支持定时停泵、最多 20 段变速，以及中英文切换。自动化规则保存在各自设备上。

| 平台 | 下载 v1.6.0 | 源码 | SHA-256 |
| --- | --- | --- | --- |
| Windows 10 / 11 x64 | **[便携版 ZIP · 32.6 MiB](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Windows-x64-1.6.0.zip)** | [Windows 源码包](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Windows-x64-1.6.0-source.zip) | [校验文件](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/SHA256SUMS.txt) |
| Android 13 及以上 | **[手机和平板 APK](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Program-1.6.0.apk)** | [Android 源码包](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Program-1.6.0-source.zip) | [校验文件](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/SHA256SUMS.txt) |

> [!WARNING]
> **请现场看护。** 倒计时由连接泵的电脑或安卓设备执行。USB 断线、电脑休眠、程序退出或泵拒绝指令时，泵可能继续运行。如果没有确认停泵，请立即检查泵面板。重连不会自动续跑。

## 1.6.0 新功能

- **首页自动化**　保存后直接回到首页。点规则名可离线核对步骤，连接泵后再确认执行。
- **最近流量**　手动设置和自动化步骤共用候选。最近使用的 8 个不同值优先显示，随后补充常用值。点选只填入输入框。升级后会从已有规则补充候选，旧版没有记录的手动输入无法恢复。
- **安卓竖屏**　应用请求竖屏，平板或分屏由系统决定窗口方向时仍保持单列。
- **Windows 小窗**　可拖动边缘缩放，也可点 **窗口** 选择右侧 1/3 宽、右侧 1/4 宽、右上角 1/4 屏或默认大小。最小为 320 × 420 个逻辑像素。

## Windows x64 快速上手

1. 退出旧版，**完整解压便携包到新文件夹**，保留 `app` 和 `runtime` 文件夹，双击 `FlomPump.exe`。已包含 Java 运行环境，EXE 未做 Windows 代码签名。
2. 接入 USB 转 RS-232C 转接器，在设备管理器中确认 COM 号。关闭占用串口的 Tera Term 等程序，点 **刷新**，选择对应端口，点 **连接**。默认使用 `9600 8N2`、无流控。连接时只查询状态和设定值。
3. 停泵后输入目标值，点 **设置流量** 并核对回读。点 **＋ 新建**，选择从停止状态启动或给当前运行追加计时。一段即可定时停泵，继续添加动作可分段调速。保存后点 **查看 / 运行**，逐段核对再确认。
4. 相邻同速段连续运行，换速时会短暂停泵并核对新设定。执行期间可点 **停泵并取消**。请保持电脑唤醒，避免合盖。

<p>
  <img src="docs/images/windows-home-1.6.png" width="66%" alt="Windows 首页显示自动化、当前段和倒计时">
  <img src="docs/images/windows-small-1.6.png" width="28%" alt="Windows 小窗口保留状态、流量、倒计时和停泵按钮">
</p>

*Windows 模拟运行画面。* [使用说明和桌面源码](flom-windows/) · [查看自动化编辑器](docs/images/windows-editor-zh.png)

**从源码构建**　设置 `JAVA_HOME` 指向 x64 JDK 17，在仓库根目录用 PowerShell 7 运行以下命令。脚本会编译并运行模拟测试，输出位于 `flom-windows/dist/`。Windows 版已验证程序启动和模拟串口流程，实泵联机验证仍待完成。

```powershell
Set-Location flom-windows
.\build.ps1
```

## Android 安装与升级

需要 Android 13 或以上、USB Host 支持和兼容的 USB 转 RS-232C 转接器。手机、平板使用同一个 APK。点击主页右上角 **EN** 或 **中文** 即可切换语言。

| 已安装的版本 | 安装 v1.6.0 后 |
| --- | --- |
| 首次安装 | 打开 **FLOM 编程泵控**，可以先离线创建规则。 |
| v1.5.0 编程版 | 可直接覆盖安装，首页会显示已有规则。 |
| v1.4.0 编程版 | 可覆盖安装，首次打开时导入原先保存的分段程序和运行计时。 |
| v1.3.0 旧版 | 两个应用可以并存。旧版数据独立保留，请先断开旧版的 USB 连接，避免同时占用串口。 |

## Android 定时停泵与分段调速

<p>
  <img src="docs/images/home-1.6.png" width="260" alt="安卓竖屏首页和已保存的自动化规则">
  <img src="docs/images/flows-1.6.png" width="260" alt="设置动作时点选最近流量">
</p>

*安卓模拟画面。左图为已保存的规则，右图为流量和时间设置。*

1. 在首页 **我的自动化** 旁点 **＋ 创建**，在 **当以下情况发生** 中选择条件。泵已停止时选 **手动确认启动**。泵正在运行时选 **泵已在运行**，首段沿用当前设定流量，从确认后开始计时。
2. 在 **就执行** 中点 **添加执行动作**。只设一段即可定时停泵。继续添加动作就能分段调速。点动作修改，用 **•••** 调整顺序或删除。运行计时的首段固定，末尾固定停泵。
3. 点 **创建**，输入名称并保存。保存不会向泵发送指令。连接后，在 **我的自动化** 中点 **查看并运行**，逐项核对后确认。每次执行都需要手动确认。
4. 主页显示当前段、剩余时间和下一段。点 **停止并取消程序** 可取消后续动作并请求停泵。允许通知后也能从通知栏停止。

例如，先以 0.500 mL/min 运行 5 分钟，再以 1.000 mL/min 运行 10 分钟，共计 15 分钟，换速耗时另计。相邻两段流量相同时连续运行。切换流量时，应用先停泵并通过 `Q2` 确认，再按需写入 `S3`、用 `Q3` 核对设定值，最后重新启动并确认运行。结束后保留末段设定流量。

- 每条规则最多 20 段，每段 1 秒至 99 小时 59 分 59 秒。流量范围为 0.010–2.000 mL/min。实际流量步进由泵固件决定。
- 计时使用安卓单调时钟。串口通信和泵响应会产生延迟，不能据此保证精确送液量。
- 自动化期间使用前台服务和 CPU 唤醒锁。故障、异常停止、通信失败或设定不符会中止后续步骤。若泵可能仍在运行且通信可用，应用会尝试停泵。未确认的停泵指令不会自动重复写入。
- 规则保存在本机。应用不监听面板启动事件，不会按日历自行启动，也不依赖米家服务。

## Android 连接与使用

1. 用 USB-C OTG 接入受支持的 USB 转 RS-232C 转接器，再通过原有交叉串口线连接泵。如果转接线本身已经交叉，沿用已工作的线序即可。
2. 打开 **FLOM 编程泵控**，点 **连接 USB**，选择转接器端口并授予 USB 权限。默认使用原 Windows 实机配置 **9600 8N2、无流控、ASCII、CRLF**。手册允许 1 位停止位，可在串口设置切换。
3. 等待 `Q2` 和 `Q3` 回读。停止状态下可以设置流量。启动前，应用会重新读取泵状态及设定流量，并与确认对话框中的数值核对。运行中、停止中和状态未知时可发送停止。
4. 手动模式在前台每次 `Q2` 查询结束后间隔约 1 秒刷新，约每 10 秒额外更新 `Q3`。偏离预期的回包、设备错误码和通信超时会显示在主屏。手动模式下锁屏、离开应用或拔掉 USB 不会自动停泵。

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

## Android 构建与验证

使用 JDK 17、Android SDK Platform 36、Gradle Wrapper 8.13 和 AGP 8.13.2。在 Windows 下，将工程复制到英文路径后运行以下命令，或从该路径用 Android Studio 打开工程。

```powershell
.\gradlew.bat -PsideBySide :app:assembleDebug
.\gradlew.bat -PsideBySide :app:assembleRelease :app:lintRelease
# 可选的 Robolectric 界面和后台取消测试
.\gradlew.bat -PsideBySide -PuiChecks :app:testDebugUnitTest
```

发布版使用 `-PsideBySide` 构建，包名为 `lab.flom.control.program`。省略此参数会使用旧包名 `lab.flom.control`。自行签名的安装包无法覆盖签名不同的已安装版本。

调试版输出位于工程内 `app/build/outputs/apk/debug/app-debug.apk`。该版本最低支持 Android 13（API 33），目标 Android 16（API 36）。USB 串口驱动源自 v3.9.0，MIT 许可证随源代码保留。 [usb-serial-for-android v3.9.0](https://github.com/mik3y/usb-serial-for-android/tree/v3.9.0)

不接泵也可运行协议回归检查。使用 JDK 17，从工程目录执行。

```powershell
New-Item -ItemType Directory -Force build/protocol-check | Out-Null
$src = 'app/src/main/java/lab/flom/control'
javac -encoding UTF-8 -d build/protocol-check "$src/FlomProtocol.java" "$src/PumpSession.java" "$src/PumpText.java" "$src/PumpProgram.java" "$src/ProgramRunner.java" tests/ProtocolCheck.java tests/ProgramCheck.java
java -cp build/protocol-check lab.flom.control.ProtocolCheck
java -cp build/protocol-check lab.flom.control.ProgramCheck
```

Release 构建产物需自行签名。模拟串口检查覆盖分包与粘包、启停、回读、超时、分段调速、取消和异常中止。Robolectric 在 Android 13 模拟环境中检查手机和平板编辑界面及后台取消。v1.6.0 的 APK 包名和签名证书与 v1.5.0 一致，尚未验证本版在小米手机、平板上的实际安装和实泵联机操作。 [第三方许可证与来源](THIRD_PARTY_NOTICES.md)
