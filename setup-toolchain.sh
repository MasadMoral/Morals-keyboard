#!/bin/bash
set -e
cd ~/workspace/keyboard-app
mkdir -p toolchain downloads
export RUSTUP_HOME=$PWD/toolchain/rustup
export CARGO_HOME=$PWD/toolchain/cargo

if [ ! -d toolchain/jdk ]; then
  echo "== downloading JDK 17"
  curl -L --fail -o downloads/jdk17.tar.gz "https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse"
  mkdir -p toolchain/jdk-tmp && tar xzf downloads/jdk17.tar.gz -C toolchain/jdk-tmp --strip-components=1
  mv toolchain/jdk-tmp toolchain/jdk
fi
export JAVA_HOME=$PWD/toolchain/jdk
export PATH=$JAVA_HOME/bin:$PATH
java -version

if [ ! -d toolchain/android-sdk/cmdline-tools ]; then
  echo "== downloading Android cmdline tools"
  curl -L --fail -o downloads/cmdtools.zip "https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"
  mkdir -p toolchain/android-sdk/cmdline-tools
  unzip -q downloads/cmdtools.zip -d toolchain/android-sdk/cmdline-tools
  mv toolchain/android-sdk/cmdline-tools/cmdline-tools toolchain/android-sdk/cmdline-tools/latest
fi
export ANDROID_HOME=$PWD/toolchain/android-sdk
SDKMANAGER=$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager
yes | $SDKMANAGER --sdk_root=$ANDROID_HOME --licenses > /dev/null 2>&1 || true
echo "== installing platform, build-tools, NDK (big download)"
$SDKMANAGER --sdk_root=$ANDROID_HOME "platforms;android-34" "build-tools;34.0.0" "ndk;26.3.11579264"

if [ ! -x toolchain/cargo/bin/cargo ]; then
  echo "== installing Rust"
  curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh -s -- -y --profile minimal --default-toolchain stable
fi
export PATH=$CARGO_HOME/bin:$PATH
rustup target add aarch64-linux-android
rustc --version; cargo --version
ls $ANDROID_HOME/build-tools/34.0.0 | head
echo "TOOLCHAIN_DONE"
