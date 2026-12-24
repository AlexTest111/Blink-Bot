# Blink Bot

Blink Bot is a standalone Wear OS voice companion for young children. It turns a Google Pixel Watch 2 into an always-on animated-eye friend named **Nova**. Idle listening stays on the watch. A live OpenAI Realtime session opens only after the child says **Nova** or taps the face.

This repository is a native Kotlin + Jetpack Compose Wear OS app. It is not a web app.

## What v1 includes

- Pure black AMOLED eye face with Idle, Listening, Thinking, and Talking states
- Mood expressions from `set_expression(mood)` and configurable eye colors
- Local wake word for `Nova`, `Hey Nova`, `Hi Nova`, `Hello Nova`, `Okay Nova`, `Good morning Nova`, and `Goodnight Nova`, using a bundled offline Sherpa-ONNX keyword spotter. Idle listening does not use Android `RecognitionService`, a Picovoice key, or OpenAI.
- Tap-to-talk anywhere on the face. While Nova is talking, a tap interrupts playback immediately. Voice interrupt can also stop Nova after a sustained voice over her, with an echo guard so the watch does not answer itself. The parent page can turn voice interrupt off and leave tap-only.
- The parent page can choose the OpenAI Realtime model, including a custom model ID. The default is `gpt-realtime-2.1-mini`.
- Leaving the app with the crown, or backgrounding it, stops playback, closes the Realtime session, and returns to idle. Reopening the app resumes wake-word listening.
- OpenAI Realtime API client with PCM16 24 kHz audio
- Watch-mic lock plus Bluetooth A2DP playback
- Optional Bluetooth speaker keep-alive pulse
- Local memories, rolling game history, PokéAPI lookup, kid-safe web search, and timers
- Quiet hours, kiosk lock, hidden parent PIN, and a PIN-protected Wi-Fi settings page on port 8080

Spotify is deferred to v2.

## Wear OS architecture

```
Watch microphone
    │
    ├─ Idle: Sherpa-ONNX keyword spotter (on-device, 16 kHz)
    │         wake word or tap
    │
    └─ Session: OpenAI Realtime WebSocket (PCM16 24 kHz)
              ├─ tools: memories, games, PokéAPI, web search, timers, expressions
              └─ playback: watch speaker or Bluetooth A2DP

Parent phone/computer ── Wi-Fi ── PIN-protected HTTP UI on port 8080
```

- `BlinkBotService` is a foreground service that owns the microphone, wake-word engine, Realtime session, and parent settings server.
- Idle wake-word audio never leaves the watch. The keyword model is loaded once on a background thread and kept in memory.
- After a wake or tap, the watch opens `wss://api.openai.com/v1/realtime` with the parent-provided API key.
- The parent settings page is served by the watch itself. It is meant for a trusted home Wi-Fi network.
- The OpenAI API key is stored in EncryptedSharedPreferences on the watch. It is never compiled into the APK and is never committed to source.

## Requirements

- Pixel Watch 2, or another Wear OS watch on API 33+
- JDK 17 or newer
- Android SDK with platform 37.1 and a recent build-tools package
- Android platform tools (`adb`) on a Mac, Windows, or Linux machine
- An OpenAI API key with Realtime access
- Home Wi-Fi on the watch

## Configure the Android SDK path

Create a gitignored `local.properties` file in the repository root. Do not commit this file.

```properties
sdk.dir=/path/to/Android/Sdk
```

You can also set `ANDROID_HOME` or `ANDROID_SDK_ROOT` in your environment. Keep API keys, tokens, and signing secrets out of `local.properties`, `.env` files, and any other tracked source.

## Build

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Wireless ADB sideload onto Pixel Watch 2

1. On the watch, open **Settings → System → About → Versions** and tap **Build number** 7 times.
2. Open **Settings → System → Developer options**.
3. Turn on **ADB debugging** and **Wireless debugging**.
4. Tap **Wireless debugging → Pair new device**. Note the IP, pairing port, and 6-digit code.
5. On the computer:

```bash
adb pair WATCH_IP:PAIR_PORT
# enter the 6-digit pairing code
adb connect WATCH_IP:DEBUG_PORT
adb devices
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug port is the port shown on the Wireless debugging screen, not the pairing port.

6. Grant the microphone if the watch prompt appears, or:

```bash
adb shell pm grant com.blinkbot.wear android.permission.RECORD_AUDIO
adb shell pm grant com.blinkbot.wear android.permission.POST_NOTIFICATIONS
adb shell pm grant com.blinkbot.wear android.permission.BLUETOOTH_CONNECT
```

7. Launch **Blink Bot** from the watch app list.

## Configure the OpenAI API key

The key is entered after install and stored on the watch. Do not put it in source, `local.properties`, or environment files that might be committed.

1. Make sure the watch and phone or computer are on the same Wi-Fi.
2. Long-press the eye face for 5 seconds and enter the parent PIN. The default PIN is `2468`. Change it after first setup.
3. Note the watch URL shown on the parent status screen, for example `http://<watch-ip>:8080`.
4. Open that URL in a browser, unlock with the same PIN, and paste the OpenAI API key.
5. Pick a voice, eye color, wake sensitivity, and silence timeout, then save.

You can also read the watch IP from:

```bash
adb shell ip addr show wlan0
```

## Wake word

Pixel Watch 2 does not ship an `android.speech.RecognitionService`, so Blink Bot does not use Android `SpeechRecognizer`. The APK bundles Sherpa-ONNX and the English `sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01` keyword-spotting model, with `keywords.txt` set for **Nova** and the common greetings around it.

Idle listening uses the watch microphone at 16 kHz. The keyword model is loaded once on a background thread and kept in memory. Starting a conversation only stops the wake-word `AudioRecord`; it does not reload the model. The parent sensitivity slider changes the Sherpa trigger threshold. The live engine status is shown on `http://<watch-ip>:8080`.

Watch the lifecycle in logcat:

```bash
adb logcat -s BlinkBotWake
```

## Bluetooth speaker pairing

1. Put the USB-powered mini speaker in pairing mode. Prefer a plugged-in speaker so it does not auto-sleep.
2. On the watch, open **Settings → Connectivity → Bluetooth** and pair the speaker.
3. Leave the speaker connected. Blink Bot locks recording to the watch microphone and plays speech through A2DP media so the speaker does not drop into tinny HFP call mode.
4. Keep **Bluetooth speaker keep-alive** enabled in the parent UI if the speaker sleeps after silence. The watch then plays a brief near-inaudible pulse about every 9 minutes.

## Device Owner kiosk setup

Kiosk mode disables swipe-to-dismiss and can pin Blink Bot with Lock Task Mode. Full Device Owner setup is optional and works best on a freshly prepared watch with no extra accounts.

1. Sideload the app first.
2. Remove accounts if `dpm` refuses the command.
3. Set the device owner:

```bash
adb shell dpm set-device-owner com.blinkbot.wear/.kiosk.BlinkDeviceAdminReceiver
```

4. Reboot the watch. Blink Bot auto-launches after `BOOT_COMPLETED`.
5. To leave kiosk mode, long-press the face for 5 seconds, enter the parent PIN, then tap **Exit kiosk**.

If Device Owner is not set, Blink Bot still tries screen pinning and keeps swipe-to-dismiss disabled.

## Parent controls

- 5-second long press opens the 4-digit PIN pad
- Default PIN: `2468` (change it in the web UI)
- Quiet hours dim the eyes and cap media volume
- Memories and game history can be viewed, edited, or cleared from the web UI
- Hidden status shows battery, Wi-Fi IP, Bluetooth speaker, and the current face state
- The parent web UI has an emergency **Stop Active Session** button that cancels playback and closes the Realtime session
- The parent web UI shows the active wake-word engine status

## Safety notes

- The system prompt is hard-coded for a curious child ages 4 to 6 and stays G-rated.
- The child cannot browse freely. Web lookup happens only through the `web_search` tool, using the same OpenAI key.
- Set a monthly spend cap in the OpenAI console.
- Keep the watch on the charger for nightstand use.
- The parent settings page uses HTTP on the local Wi-Fi and is protected by the parent PIN. Use it only on a trusted home network.
- Change the default parent PIN before giving the watch to a child.

## Project layout

- `app/src/main/java/com/blinkbot/wear/ui` animated eye face and parent screens
- `app/src/main/java/com/blinkbot/wear/wake` on-device Sherpa-ONNX wake-word engine
- `app/src/main/java/com/blinkbot/wear/realtime` OpenAI Realtime protocol and session client
- `app/src/main/java/com/blinkbot/wear/tools` tool calling, PokéAPI, and web search
- `app/src/main/java/com/blinkbot/wear/server` local parent settings server
- `app/src/main/java/com/blinkbot/wear/audio` microphone capture, routing, and PCM playback
- `app/src/main/java/com/blinkbot/wear/kiosk` boot receiver and optional Device Owner kiosk
- `app/src/test` unit tests for stores, parsers, quiet hours, protocol handling, and the settings API

## License

This project is licensed under the MIT License. See [LICENSE](LICENSE).
