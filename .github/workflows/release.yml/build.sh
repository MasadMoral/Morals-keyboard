name: Build and release APK

on:
  push:
    branches: [main]
  workflow_dispatch:

permissions:
  contents: write

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - name: Set up JDK 17
        uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'

      - name: Install Android SDK packages
        run: |
          yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
          "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
            "platforms;android-34" "build-tools;34.0.0" "ndk;26.3.11579264"

      - name: Install Rust Android target
        run: rustup target add aarch64-linux-android

      - name: Clone TinyASR
        run: git clone --depth 1 https://github.com/dkaraush/tinyasr.git tinyasr-src

      - name: Restore launcher icon and signing keystore
        env:
          KEYSTORE_B64: ${{ secrets.KEYSTORE_B64 }}
        run: |
          base64 -d app/res/drawable/ic_launcher.png.b64 > app/res/drawable/ic_launcher.png
          if [ -z "$KEYSTORE_B64" ]; then
            echo "::error::KEYSTORE_B64 secret is missing. Add it in Settings > Secrets and variables > Actions, then re-run."
            exit 1
          fi
          echo "$KEYSTORE_B64" | base64 -d > rayan-keys.keystore

      - name: Build APK
        env:
          ANDROID_NDK_HOME: ${{ env.ANDROID_HOME }}/ndk/26.3.11579264
        run: bash build.sh

      - name: Read version
        id: version
        run: |
          NAME=$(grep -o 'VERSION_NAME:-[0-9.]*' build.sh | head -1 | cut -d- -f2)
          echo "name=$NAME" >> "$GITHUB_OUTPUT"

      - name: Publish release
        uses: softprops/action-gh-release@v2
        with:
          tag_name: v${{ steps.version.outputs.name }}
          name: Morals Keyboard v${{ steps.version.outputs.name }}
          files: morals-keyboard.apk
          generate_release_notes: true
