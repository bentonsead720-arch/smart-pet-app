# SmartPetController

Native Android Kotlin app for the ESP32-S3 SmartPet BLE UART protocol.

## BLE Protocol

- Device name: SmartPet
- Service UUID: 6E400001-B5A3-F393-E0A9-E50E24DCCA9E
- RX write UUID: 6E400002-B5A3-F393-E0A9-E50E24DCCA9E
- TX notify UUID: 6E400003-B5A3-F393-E0A9-E50E24DCCA9E

The app writes UTF-8 text commands to RX and receives ESP32 replies from TX Notify.
Commands are sent without an extra newline.

## Supported Commands

- status
- help
- weather
- setslp true
- setslp false
- setful true
- setful false
- setemo 1..10
- setmot 0
- setmot 1
- setmot 2
- setmot 3
- setmot 4

## Open In Android Studio

1. Open Android Studio.
2. Choose File > Open.
3. Select this folder: SmartPetController.
4. Let Android Studio sync the Gradle project.
5. If prompted to install SDK/Gradle/Android Gradle Plugin components, accept it.

## Build APK

In Android Studio:

1. Choose Build > Make Project to check compilation.
2. Choose Build > Build Bundle(s) / APK(s) > Build APK(s).
3. The debug APK is generated under app/build/outputs/apk/debug/.

## Install To Phone

Option A: Android Studio Run button.

1. Enable Developer Options and USB debugging on the phone.
2. Connect the phone with USB.
3. Select the phone as the run target.
4. Click Run.

Option B: Install APK manually.

1. Copy app-debug.apk to the phone.
2. Allow installing apps from this source if Android asks.
3. Open the APK to install.

## Test Flow

1. Power on the ESP32 SmartPet firmware.
2. Open this app and grant Bluetooth permission.
3. Ensure phone Bluetooth is enabled.
4. Tap Scan.
5. Wait until the status shows SmartPet found.
6. Tap Connect SmartPet.
7. After connected, TX Notify is enabled automatically.
8. Tap status, help, setemo, setmot, weather, sleep, or wake buttons.
9. The log area shows TX: command and RX: ESP32 reply.
10. Use the custom command field to test future commands.