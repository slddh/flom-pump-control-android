# FLOM Pump Control for Android · SP-21-12S

[中文](README.md) · **[Download APK · v1.5.0](https://github.com/slddh/flom-pump-control-android/releases/download/v1.5.0/FLOM-Pump-Program-1.5.0.apk)** · [Release notes and checksums](https://github.com/slddh/flom-pump-control-android/releases/tag/v1.5.0) · [MIT license](LICENSE)

Control a FLOM SP-21-12S from an Android phone or tablet over USB to RS-232C. The home screen shows the pump state, reported flow and setpoint. You can start or stop the pump, set the flow while stopped, and save named programs for timed stops or flow changes.

> [!WARNING]
> **Supervise the pump.** Android runs the timer. USB loss, process termination or a rejected stop command can leave the pump running. Check the pump panel immediately if a stop is unconfirmed. Reconnecting or reopening the app never resumes a program automatically.

## Install and connect

Use Android 13 or later with USB host support. Phones and tablets share the same APK. The launcher label is **FLOM Programs**.

- **Upgrading from v1.4.0** — Install over the existing app. Opening Automations imports the two previously saved recipe types once.
- **Coming from v1.3.0** — The two apps have different package IDs and can coexist. Disconnect the old app before using the same serial adapter. Its data stays separate.

Connect a supported USB to RS-232C adapter via USB-C OTG and use the appropriate crossover serial cable. Tap **Connect USB**, choose a port and grant access. The default is 9600 baud, 8N2, no flow control, ASCII and CRLF. Wait for the status and setpoint readbacks. Switch languages using **EN** or **中文** on the home screen.

## Automations

<img src="docs/images/tablet-en.png" width="680" alt="Two-step pump program with a mandatory final stop on a landscape tablet">

*Simulated Android tablet view · [Phone editor](docs/images/create-zh.png) · [Two-step example](docs/images/steps-zh.png)*

1. Open **Automations → Create automation**. Under **When**, choose **Start manually** for a stopped pump or **Pump already running** to time an active run. The latter keeps the current setpoint for step one. Time already elapsed is excluded.
2. Under **Then**, add a single action for a timed stop or up to 20 actions for a sequence. Each action accepts 0.010–2.000 mL/min and a duration from 1 second to 99:59:59. Tap an action to edit it, or use **•••** to reorder or remove it. The final stop is fixed.
3. Tap **Create** to name and save the program locally. Saving works offline and sends no pump commands. Choose **Review & run** and confirm each run explicitly. Rules do not start on a schedule or listen for panel events.
4. Watch the current step, countdown and next step on the home screen. Tap **Stop & cancel** in the app or notification to cancel remaining actions and request a stop.

The example runs at 0.500 mL/min for 5 minutes, then 1.000 mL/min for 10 minutes. Flow changes briefly stop the pump. The app verifies the stop, checks the new setpoint and confirms the restart. Transition time is extra. Adjacent steps at the same flow run continuously. The final setpoint stays on the pump.

The app uses a connected-device foreground service and a CPU wake lock during a program. A fault, an unexpected stop, a communication failure or a setpoint mismatch cancels the remaining steps. When possible, the app attempts to stop a pump that might still be running. An unconfirmed stop command is not automatically retransmitted. Pump-reported flow does not verify liquid delivery at the outlet.

## Build and test

Use JDK 17, Android SDK Platform 36 and the included Gradle 8.13 wrapper. On Windows, use `gradlew.bat` from an ASCII-only path.

```sh
./gradlew -PsideBySide :app:assembleDebug
./gradlew -PsideBySide :app:assembleRelease :app:lintRelease
./gradlew -PsideBySide -PuiChecks :app:testDebugUnitTest
```

The published app uses `-PsideBySide` to select `lab.flom.control.program`. Without it, the build uses the original `lab.flom.control` ID. Release builds require your own signing key. A locally signed build cannot update an installed APK signed by a different key.

Tests cover simulated serial responses, program transitions, cancellation and Android 13 UI flows. Xiaomi hardware and physical pump validation for v1.5.0 remain pending.

[Protocol mapping and JVM tests (Chinese)](README.md#源码与协议映射) · [Third-party notices](THIRD_PARTY_NOTICES.md)
