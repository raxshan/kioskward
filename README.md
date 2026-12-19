# Kioskward

Turn any Android tablet or phone into a single-purpose kiosk that shows one web page and nothing else. Use it for a kitchen order board, a check-in screen, a menu display or a dashboard on the wall.

- **Full lock.** No Home or Overview buttons, notifications, status bar or other apps.
- **Starts on boot.** The device goes straight into the kiosk after a restart or power cut.
- **Screen stays on** while the device is charging (optional).
- **Hidden PIN exit.** Tap the top-left corner 5 times, then enter your PIN.
- **Wi-Fi changes behind the PIN.** Open Wi-Fi settings without leaving kiosk mode.
- **Recovers by itself.** Shows a "can't reach the page" screen and reloads as soon as the network is back.
- **Remembers logins.** Cookies are kept, so a signed-in dashboard stays signed in.
- **Plays sounds without a tap**, for dashboards that chime on new orders or alerts.
- **Never blocks USB debugging.** You can always reach the device with adb to fix it.
- Free and open source (Apache-2.0). No ads, no tracking, no account and no server.

Works on Android 7.0 and newer.

## Quick start

### 1. Prepare the device

Device-owner mode (the full lock) can only be set on a device **with no accounts on it**. The easiest way to get there:

1. Factory reset the device (**Settings → General management → Reset** on Samsung).
2. During setup, connect to Wi-Fi but **skip** signing in to Google, Samsung and any other account.
3. Turn on **Developer options**: go to **Settings → About → Software information** and tap **Build number** 7 times.
4. In **Developer options**, turn on **USB debugging**.

### 2. Install the app and make it device owner

On a computer with [adb](https://developer.android.com/tools/releases/platform-tools) installed, plug the device in, accept the "Allow USB debugging?" prompt on the device, then run:

```bash
adb install Kioskward.apk
adb shell dpm set-device-owner io.github.raxshan.kioskward/.AdminReceiver
```

The second command should print `Success: Device owner set to package ...`.

If it says there are already accounts on the device, remove them in **Settings → Accounts**, or factory reset, and try again.

### 3. Set it up on the device

Open **Kioskward**. On first run it asks for:

- **Web page address:** the page to show, for example `https://example.com/kitchen`.
- **PIN:** 4 to 12 digits. You'll need it to get back into the settings.

Tap **Save and start kiosk**. The device is now locked to that page. If the page needs a login, sign in once; the login is remembered.

## Daily use

| To… | Do this |
|---|---|
| Open the settings | Tap the **top-left corner 5 times** within 3 seconds, then enter the PIN. |
| Change the page or PIN | Open the settings, edit, then tap **Save and start kiosk**. |
| Connect to a new Wi-Fi network | Settings → **Wi-Fi settings**. Press Back when you're done to return to the kiosk. |
| Use the device normally for a while | Settings → **Exit kiosk until restart**. A restart locks it again. |
| Uninstall | Settings → **Remove device owner**, then uninstall from Android settings as usual. |

After 5 wrong PINs in a row the PIN entry is blocked for 60 seconds.

**Forgot the PIN?** Plug the device into a computer with adb and run:

```bash
adb shell am broadcast -a io.github.raxshan.kioskward.RESET_PIN -n io.github.raxshan.kioskward/.ResetPinReceiver
```

The kiosk then asks for a new PIN, keeping the page address. Only adb can send this command, not other apps on the device. Without adb, the only way back in is a factory reset.

## Without device owner

If you don't make the app device owner, it still works but falls back to Android's **screen pinning**. Android asks to confirm the pin, and anyone can undo it by holding Back and Overview together. That's fine for a supervised screen, but not for one left alone.

## Tips for always-on screens

- Keep the device on a wall charger, not a computer's USB port.
- On Samsung devices, turn on **Settings → Device care → Battery → Protect battery**. It stops charging at 85%, which is much kinder to a battery that is always plugged in.
- Lower the brightness a little. The device runs cooler and lasts longer.

## Building from source

You need JDK 17 and the Android SDK (Android Studio, or the command-line tools with `platforms;android-35`).

```bash
git clone https://github.com/raxshan/kioskward.git
cd kioskward
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

For a signed release build, create a `keystore.properties` file in the project root (it's git-ignored):

```properties
storeFile=/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Then run `./gradlew assembleRelease`.

## How it works

- The app is a device admin (`AdminReceiver`). Once it's the **device owner**, it calls Android's own [lock task mode](https://developer.android.com/work/dpc/dedicated-devices/lock-task-mode) APIs: it is the only app allowed in lock task, with every lock task feature (Home, Overview, notifications, status bar) turned off.
- It registers itself as the device's **home screen**, so Android opens it at boot. It also turns off the lock screen and the status bar, and sets "stay awake while charging".
- The page is shown in Android's system **WebView**. Only `http` and `https` links open; links to other apps are ignored.
- While the PIN-protected settings are open, Android's Settings app is let into lock task so you can change Wi-Fi. Back on the kiosk, it is locked out again.
- The PIN is stored only as a salted, many-times-hashed SHA-256 value.
- The app never turns off USB debugging. A kiosk you can't reach over USB can only be fixed with a factory reset.

## License

[Apache License 2.0](LICENSE)
