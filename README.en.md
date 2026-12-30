# FLOM Pump Control · SP-21-12S

[中文](README.md) · [v1.6.0 release notes](https://github.com/slddh/flom-pump-control-android/releases/tag/v1.6.0) · [MIT license](LICENSE)

Control a FLOM SP-21-12S pump from a Windows PC, Android phone or tablet over USB to RS-232C. Start or stop the pump, set flow while stopped, and monitor the pump state, reported flow and setpoint. Both apps support timed stops, sequences of up to 20 steps and a Chinese/English toggle. Each device stores its own rules.

| Platform | Download v1.6.0 | Source | SHA-256 |
| --- | --- | --- | --- |
| Windows 10 / 11 x64 | **[Portable ZIP · 32.6 MiB](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Windows-x64-1.6.0.zip)** | [Windows source ZIP](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Windows-x64-1.6.0-source.zip) | [Checksums](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/SHA256SUMS.txt) |
| Android 13+ | **[Phone and tablet APK](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Program-1.6.0.apk)** | [Android source ZIP](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/FLOM-Pump-Program-1.6.0-source.zip) | [Checksums](https://github.com/slddh/flom-pump-control-android/releases/download/v1.6.0/SHA256SUMS.txt) |

> [!WARNING]
> **Supervise the pump.** The connected computer or Android device runs the timer. USB loss, sleep, process termination or a rejected command can leave the pump running. Check the pump panel immediately if a stop is unconfirmed. Reconnecting never resumes a program automatically.

## New in 1.6.0

- **Dashboard automations.** Saved rules appear on the home screen. Click a name to review the steps offline. Each run requires a connected pump and explicit confirmation.
- **Recent flow values.** Manual and automation editors share up to eight distinct recent values, newest first, followed by common presets. Selecting a value only fills in the field. Existing rules seed the list on upgrade. Older manual entries were never recorded.
- **Android portrait layout.** The app requests portrait orientation and uses one column even if the system controls orientation in a tablet or split-screen window.
- **Windows sizing.** Drag an edge or choose **Size** for the right third, right quarter, top right quadrant or default window. The minimum is 320 × 420 logical pixels.

## Windows x64 quick start

1. Close the previous app and **extract the entire ZIP to a new folder**. Keep the `app` and `runtime` folders beside `FlomPump.exe`. Launch the EXE and select **EN**. Java is included. The executable is unsigned.
2. Connect the USB to RS-232C adapter. Check its COM number in Device Manager and close other serial clients. Click **Refresh**, select the port and click **Connect**. The default is `9600 8N2` without flow control. Connecting only reads status and setpoint.
3. With the pump stopped, use **Set flow** and check the readback. Choose **+ New** to start after confirmation or add a timer to an active run. Use one step for a timed stop or add more steps to change flow. Save, then select **Review / run** and verify each step.
4. Consecutive steps at the same flow run continuously. Changing flow briefly stops the pump. **Stop & cancel** requests a stop and cancels subsequent steps. Keep the computer awake and the laptop lid open.

<p>
  <img src="docs/images/windows-home-1.6.png" width="66%" alt="Windows dashboard with a saved automation and countdown">
  <img src="docs/images/windows-small-1.6.png" width="28%" alt="Compact Windows view with a stop button and remaining time">
</p>

*Simulated Windows session.* [English rule editor](docs/images/windows-editor-en.png) · [Desktop sources and guide](flom-windows/)

**Build on Windows** with PowerShell 7 and `JAVA_HOME` pointing to an x64 JDK 17. From the repository root, run the commands below. The script runs simulated tests and writes the portable app to `flom-windows/dist/`. Launch and simulated serial tests passed. Physical pump testing is pending.

```powershell
Set-Location flom-windows
.\build.ps1
```

## Android installation and connection

Use Android 13 or later with USB host support. Phones and tablets share the same APK. The launcher label is **FLOM Programs**.

- **Upgrading from v1.5.0** — Install over the existing app to retain your saved rules.
- **Upgrading from v1.4.0** — The app imports saved sequences and timers once on first launch.
- **Coming from v1.3.0** — The two apps have different package IDs and can coexist. Disconnect the old app before using the same serial adapter. Its data stays separate.

Connect a supported USB to RS-232C adapter via USB-C OTG and use the appropriate crossover serial cable. Tap **Connect USB**, choose a port and grant access. The default is 9600 baud, 8N2, no flow control, ASCII and CRLF. Wait for the status and setpoint readbacks. Switch languages using **EN** or **中文** on the home screen.

## Android automations

<p>
  <img src="docs/images/home-1.6.png" width="260" alt="Portrait Android home screen with a saved automation">
  <img src="docs/images/flows-1.6.png" width="260" alt="Recent flow presets and step duration">
</p>

*Simulated Android screens. Tap EN on the home screen for English.*

1. Tap **+ Create** beside **My automations**. Under **When**, choose **Start manually** for a stopped pump or **Pump already running** to time an active run. The latter keeps the current setpoint for step one. Time already elapsed is excluded.
2. Under **Then**, add a single action for a timed stop or up to 20 actions for a sequence. Each action accepts 0.010–2.000 mL/min and a duration from 1 second to 99:59:59. Tap an action to edit it, or use **•••** to reorder or remove it. The final stop is fixed.
3. Tap **Create** to name and save the program locally. Saving works offline and sends no pump commands. Choose **Review & run** and confirm each run explicitly. Rules do not start on a schedule or listen for panel events.
4. Watch the current step, countdown and next step on the home screen. Tap **Stop & cancel** in the app or notification to cancel remaining actions and request a stop.

For example, run at 0.500 mL/min for 5 minutes, then 1.000 mL/min for 10 minutes. Flow changes briefly stop the pump. The app verifies the stop, checks the new setpoint and confirms the restart. Transition time is extra. Adjacent steps at the same flow run continuously. The final setpoint stays on the pump.

The app uses a connected-device foreground service and a CPU wake lock during a program. A fault, an unexpected stop, a communication failure or a setpoint mismatch cancels the remaining steps. When possible, the app attempts to stop a pump that might still be running. An unconfirmed stop command is not automatically retransmitted. Pump-reported flow does not verify liquid delivery at the outlet.

## Android build and test

Use JDK 17, Android SDK Platform 36 and the included Gradle 8.13 wrapper. On Windows, use `gradlew.bat` from an ASCII-only path.

```sh
./gradlew -PsideBySide :app:assembleDebug
./gradlew -PsideBySide :app:assembleRelease :app:lintRelease
./gradlew -PsideBySide -PuiChecks :app:testDebugUnitTest
```

The published app uses `-PsideBySide` to select `lab.flom.control.program`. Without it, the build uses the original `lab.flom.control` ID. Release builds require your own signing key. A locally signed build cannot update an installed APK signed by a different key.

Tests cover simulated serial responses, program transitions, cancellation and Android 13 UI flows. The APK package ID and signing certificate match v1.5.0. Installation on Xiaomi devices and physical pump testing remain unverified for v1.6.0.

[Protocol mapping and JVM tests (Chinese)](README.md#源码与协议映射) · [Third-party notices](THIRD_PARTY_NOTICES.md)
