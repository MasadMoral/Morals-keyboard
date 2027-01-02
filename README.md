# Morals Keyboard

Moral's own Android keyboard, built 1 January 2027.

- **English** QWERTY layout + symbols pages, shift / caps-lock (double-tap shift)
- **Avro Phonetic** Bangla layout: type Banglish (`ami banglay gan gai`), it
  converts live to বাংলা. Grammar from avro.py (MIT/Apache-2.0), ported to Java
  in `app/src/com/moral/keyboard/AvroParser.java`, data in `app/assets/avro_grammar.json`.
- **Voice typing** with Telegram **TinyASR** (Apache-2.0), fully offline after a
  one-time model download (~32 MB English `en-ru-uk`, ~34 MB Bangla `bn`, plus
  Silero VAD). Voice language follows the current layout. Models download from
  Hugging Face (`TelegramMessenger/TinyASR`) into the app's private storage.
- arm64-v8a only (v1). Min Android 7 (API 24).

## Layout of this folder

- `app/` — Android app source (plain Java, no Gradle/AndroidX)
  - `src/com/moral/keyboard/KeyboardService.java` — the IME
  - `src/com/moral/keyboard/MainActivity.java` — setup screen
  - `src/com/moral/keyboard/TinyAsr.java` — JNI bridge + model downloads
  - `src/com/moral/keyboard/AvroParser.java` — Avro transliteration
  - `jni/tinyasr_jni.c` — C JNI bridge to TinyASR's C API
- `tinyasr-src/` — Telegram TinyASR source (sparse clone, no models)
- `avro-py/` — avro.py source the grammar came from
- `toolchain/` — JDK 17, Android SDK platform/build-tools/NDK r26d, Rust
- `build.sh` — full build: cargo TinyASR -> JNI .so -> javac -> d8 -> aapt2 -> sign
- `morals-keyboard.apk` — signed installable APK
- `moral-keyboard.keystore` — signing key (password `android`); keep it, updates
  must be signed with the same key to install over the old version.

## Rebuild

```bash
bash ~/workspace/keyboard-app/build.sh
```

## Install

Copy `morals-keyboard.apk` to the phone, open it, allow install from that source.
Then open Morals Keyboard and follow steps 1-5 (enable, switch, mic permission,
download voice models). Test in the box at the bottom of the setup screen.
