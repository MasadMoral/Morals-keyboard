#!/bin/bash
set -e
cd ~/workspace/keyboard-app
export JAVA_HOME=$PWD/toolchain/jdk
export PATH=$JAVA_HOME/bin:$PATH
export ANDROID_HOME=$PWD/toolchain/android-sdk
export RUSTUP_HOME=$PWD/toolchain/rustup
export CARGO_HOME=$PWD/toolchain/cargo
BASE=https://dl.google.com/android/repository

dl() { # file url
  if [ ! -f downloads/$1 ]; then echo "== downloading $1"; curl -L --fail -o downloads/$1 $2; fi
}

dl platform-34.zip $BASE/platform-34-ext12_r01.zip
dl build-tools-34.zip $BASE/build-tools_r34-linux.zip
dl ndk-r26d.zip $BASE/android-ndk-r26d-linux.zip

if [ ! -f $ANDROID_HOME/platforms/android-34/android.jar ]; then
  echo "== unpack platform"
  mkdir -p $ANDROID_HOME/platforms
  unzip -q downloads/platform-34.zip -d $PWD/build-tmp/plat && mv $PWD/build-tmp/plat/android-34 $ANDROID_HOME/platforms/android-34 2>/dev/null || mv $PWD/build-tmp/plat/* $ANDROID_HOME/platforms/android-34
fi
if [ ! -x $ANDROID_HOME/build-tools/34.0.0/aapt2 ]; then
  echo "== unpack build-tools"
  mkdir -p $ANDROID_HOME/build-tools
  unzip -q downloads/build-tools-34.zip -d $PWD/build-tmp/bt && mv $PWD/build-tmp/bt/android-14 $ANDROID_HOME/build-tools/34.0.0 2>/dev/null || mv $PWD/build-tmp/bt/* $ANDROID_HOME/build-tools/34.0.0
fi
if [ ! -d $ANDROID_HOME/ndk/26.3.11579264 ]; then
  echo "== unpack NDK"
  mkdir -p $ANDROID_HOME/ndk $PWD/build-tmp
  unzip -q downloads/ndk-r26d.zip -d $PWD/build-tmp/ndk && mv $PWD/build-tmp/ndk/android-ndk-r26d $ANDROID_HOME/ndk/26.3.11579264
fi

if [ ! -x toolchain/cargo/bin/cargo ]; then
  echo "== installing Rust"
  curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh -s -- -y --profile minimal --default-toolchain stable
fi
export PATH=$CARGO_HOME/bin:$PATH
rustup target add aarch64-linux-android
rustc --version; cargo --version
ls $ANDROID_HOME/platforms/android-34/android.jar $ANDROID_HOME/build-tools/34.0.0/aapt2 $ANDROID_HOME/ndk/26.3.11579264/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang
echo "TOOLCHAIN_DONE"
