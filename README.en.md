# FLOM Pump Control for Android

[中文](README.md) · [APK releases](https://github.com/slddh/flom-pump-control-android/releases/latest)

Control a FLOM SP-21-12S pump over USB to RS-232C. The app starts and stops the pump, sets the flow while stopped, and polls the pump status at roughly one-second intervals while visible. It displays the pump-reported flow and the setpoint separately.

## Connect

1. Connect an Android device to a supported USB to RS-232C adapter via USB-C OTG. Use the appropriate crossover serial connection to the pump.
2. Open **FLOM Pump**, select **Connect USB**, choose the serial port, and grant USB access. The default is 9600 baud, 8N2, no flow control, ASCII, and CRLF. The serial settings also offer one stop bit.
3. Wait for status and setpoint readback. Set the desired flow, then confirm before starting. The app checks the pump response after starting or stopping. Tap **EN** or **中文** in the header to switch languages.

Android 13 or later and USB host support are required. The app keeps the serial session across window and language changes. Split-screen behavior on Xiaomi Pad 7 Ultra with the current release is pending hardware retesting. A disconnected Android device cannot confirm the pump state.

## Build

Install JDK 17 and Android SDK Platform 36. Run `./gradlew :app:assembleDebug :app:lintDebug` from the project root. On Windows, use `gradlew.bat` from a path with ASCII characters. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

[MIT License](LICENSE) · [Third-party notices](THIRD_PARTY_NOTICES.md) · [Protocol and test details](README.md#源码与协议映射)
