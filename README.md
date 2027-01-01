# Rayan Keys

Rayan's own Android keyboard, built 1 January 2027.

- **English** QWERTY layout + symbols pages, shift / caps-lock (double-tap shift)
- **Avro Phonetic** Bangla layout: type Banglish (`ami banglay gan gai`), it
  converts live to বাংলা. Grammar from avro.py (MIT/Apache-2.0), ported to Java
  in `app/src/com/rayan/keys/AvroParser.java`, data in `app/assets/avro_grammar.json`.
- **Voice typing** with Telegram **TinyASR** (Apache-2.0), fully offline after a
  one-time model download (~32 MB English `en-ru-uk`, ~34 MB Bangla `bn`, plus
  Silero VAD). Voice language follows the current layout. Models download from
  Hugging Face (`TelegramMessenger/TinyASR`) into the app's private storage.
- arm64-v8a only (v1). Min Android 7 (API 24).

## Layout of this folder

- `app/` — Android app source (plain Java, no Gradle/AndroidX)
  - `src/com/rayan/keys/KeyboardService.java` — the IME
  - `src/com/rayan/keys/MainActivity.java` — setup screen
  - `src/com/rayan/keys/TinyAsr.java` — JNI bridge + model downloads
  - `src/com/rayan/keys/AvroParser.java` — Avro transliteration
  - `jni/tinyasr_jni.c` — C JNI bridge to TinyASR's C API
- `tinyasr-src/` — Telegram TinyASR source (sparse clone, no models)
- `avro-py/` — avro.py source the grammar came from
- `toolchain/` — JDK 17, Android SDK platform/build-tools/NDK r26d, Rust
- `build.sh` — full build: cargo TinyASR -> JNI .so -> javac -> d8 -> aapt2 -> sign
- `rayan-keys.apk` — signed installable APK
- `rayan-keys.keystore` — signing key (password `android`); keep it, updates
  must be signed with the same key to install over the old version.

## Rebuild

```bash
bash ~/workspace/keyboard-app/build.sh
```

## Install

Copy `rayan-keys.apk` to the phone, open it, allow install from that source.
Then open Rayan Keys and follow steps 1-5 (enable, switch, mic permission,
download voice models). Test in the box at the bottom of the setup screen.
