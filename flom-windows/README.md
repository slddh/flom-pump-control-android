# FLOM 编程泵控 1.6.0 · Windows x64

面向 FLOM SP-21-12S 的独立桌面客户端。手机和电脑各自保存规则，不会自动同步。使用安卓 1.5.0 的协议、通信会话、流量校验和自动化执行代码。源码基线 https://github.com/slddh/flom-pump-control-android/tree/v1.5.0

## 1.6.0 首页与小窗

- 已保存的规则直接列在首页。可点名称或「查看 / 运行」检查步骤，只有连接状态符合且手动确认后才会执行。离线也能查看和编辑。
- 点击流量输入框旁的下拉箭头即可选用最近流量。手动写入并确认的数值、已保存规则的明确流量和已进入运行的步骤会更新历史。按最近使用排序，去重保留 8 个，空位补常用值。首次升级会从已保存的规则补充候选。选中仅填入数值。
- 拖动窗口边缘可自由缩放。顶部「窗口」提供右侧 1/3 宽、右侧 1/4 宽、右上角 1/4 屏与默认大小。按当前显示器工作区计算，最小 320 × 420 个逻辑像素。小窗口可上下滚动，离开启停区后会显示固定控制栏。
- 请完整解压到新的文件夹。可沿用原有规则，旧版程序请先退出。

## 第一次使用

1. 在 Windows 10/11 x64 上完整解压 ZIP，保留 app、runtime 文件夹。双击 FlomPump.exe。无需安装 Java。程序未进行 Windows 代码签名。
2. 安装转接器厂商的 Windows 驱动，接入原先使用的 USB 转 RS-232C 和串口线。在设备管理器「端口 (COM 和 LPT)」中确认泵对应的 COM 号。请先退出占用串口的 Tera Term 等工具。
3. 点击「刷新」，选择对应的 COM 端口。默认使用 9600 8N2，无流控，ASCII，CRLF。只有在泵端匹配时才选 8N1。点击「连接」仅读取 Q2 和 Q3，不启动或设置泵。多端口时必须手动选择。
4. 已停止时输入 0.010 至 2.000 mL/min，点击「设置流量」并核对回读结果。仅在输入框中修改数字不会改变泵。启动按泵内已回读的设定值执行，启动前另行确认。停止按钮直接请求停泵，正在处理的串口请求会先返回或超时。
5. 「命令日志」可查看和复制本次会话约 20 万字符的 TX、RX、操作与错误。「维护」包含快速回程、错误信号输出、循环计数和清除故障。计数清零不可撤销。错误输出设置仅有应答，无回读。

## 自动化

- 点击「＋ 新建」，选择「泵已停止」或「泵已在运行」。点击首段「修改」，输入时、分、秒。仅保留一段即可定时停泵。运行中附加计时会沿用泵的当前设定流量，计时从确认并核对状态后开始。
- 「添加执行动作」可继续添加流量和时间，每条规则 1–20 段，每段 1 秒至 99:59:59。流量最多三位小数。相同流量连续计时，改变流量时先停泵、核对、设置、读回，再重新启动。切换耗时另计，结束后保留末段流量。
- 保存仅写入本机。选择已保存的规则，点击「查看 / 运行」，核对所有段后确认。主页显示本段倒计时和下一步，点击「停泵并取消」可中止。软件没有每日定时启动或自动续跑功能。
- 按 EN / 中文切换语言。规则与语言设置保存在 %LOCALAPPDATA%\FlomPump。切勿同时运行多个实例编辑同一份规则。

## 运行边界

操作前请核对接管、排气、出口与压力保护，按仪器手册操作并现场看护。屏幕显示泵回报值，不能据此确认实际出液或送液量。手动状态轮询约每秒一次，设定值约每十秒一次。定时由电脑执行，系统调度、通信及泵响应有延迟。自动化期间会请求阻止空闲睡眠，仍需避免合盖、手动睡眠、关机和断电。

**断开串口、电脑休眠或程序被结束时，泵可能继续运行。** 如停泵未确认，请立即检查泵面板并按设备规程处置。设备异常、意外停止、超时或设定不符会中止后续步骤。重新连接后不会自行启动。

软件使用模拟回包验证，尚未用实际 Windows 串口转接器和 SP-21-12S 联机验证。

## 从源码构建

Windows x64、PowerShell 7、x64 JDK 17，设置 JAVA_HOME 后在源码目录执行 ./build.ps1。构建会编译应用、运行 ProtocolCheck、ProgramCheck、RecipeCheck、FlowHistoryCheck 和 DesktopCheck，使用 jlink 与 jpackage 生成 dist/FlomPump/FlomPump.exe 和便携 ZIP。测试使用内存模拟串口，不打开真实 COM 口。图标已预生成，不需要 Python 即可构建。应用代码采用 MIT 许可，依赖许可见 licenses、lib 及随包运行时的 legal 目录。

## Quick start

In 1.6.0, saved programs are listed on the dashboard. Select Review / run to inspect a rule before confirmation. The flow arrow lists recent setpoints first. Selecting a value only fills the input. Drag the window borders or use Size to dock the app to a third or quarter of the working width, or the top right quadrant.


Extract the complete ZIP and run FlomPump.exe. Use EN to switch languages. Choose the correct adapter COM port and matching serial settings, then connect. Connection reads status and setpoint only. Confirm the pump is stopped before writing a setpoint. Review each saved automation before running it. Changing flow briefly stops the pump. The timer runs on the computer. Supervise operation, keep the PC awake and check the pump panel if a stop is unconfirmed. USB loss or application exit can leave the pump running. Tested using simulated replies, pending hardware validation.
