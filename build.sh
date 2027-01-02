#!/bin/bash
# Manual APK build (no Gradle): Rust TinyASR -> JNI .so -> javac -> d8 -> aapt2 -> sign.
set -e
cd "$(dirname "$0")"
# Local toolchain if present; on CI these come from the runner environment.
if [ -d "$PWD/toolchain/jdk" ]; then
  export JAVA_HOME=$PWD/toolchain/jdk
  export ANDROID_HOME=$PWD/toolchain/android-sdk
  export RUSTUP_HOME=$PWD/toolchain/rustup
  export CARGO_HOME=$PWD/toolchain/cargo
  export PATH=$JAVA_HOME/bin:$CARGO_HOME/bin:$PATH
fi
NDK=${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/26.3.11579264}
LLVM=$NDK/toolchains/llvm/prebuilt/linux-x86_64
BT=$ANDROID_HOME/build-tools/34.0.0
AJAR=$ANDROID_HOME/platforms/android-34/android.jar
OUT=$PWD/build
mkdir -p $OUT/classes $OUT/dex app/lib/arm64-v8a app/lib/armeabi-v7a

# arm64 + 32-bit ARM, so older/budget phones can install too
if command -v rustup >/dev/null 2>&1; then
  rustup target add aarch64-linux-android armv7-linux-androideabi >/dev/null 2>&1 || true
fi

build_native() {
  RUST_TARGET=$1; CLANG_PREFIX=$2; ABI=$3; ENV_SUFFIX=$4
  echo "== building TinyASR (Rust, $RUST_TARGET)"
  cd tinyasr-src
  EXTRA_RUSTFLAGS=""
  if [ "$ABI" = "armeabi-v7a" ]; then EXTRA_RUSTFLAGS="-C target-feature=+neon"; fi
  env RUSTFLAGS="$EXTRA_RUSTFLAGS" CARGO_TARGET_${ENV_SUFFIX}_LINKER=$LLVM/bin/${CLANG_PREFIX}24-clang \
      CC_$(echo $RUST_TARGET | tr '-' '_')=$LLVM/bin/${CLANG_PREFIX}24-clang \
      AR_$(echo $RUST_TARGET | tr '-' '_')=$LLVM/bin/llvm-ar \
      cargo build --release --features c-api --target $RUST_TARGET
  cd ..
  echo "== building JNI bridge ($ABI)"
  $LLVM/bin/${CLANG_PREFIX}24-clang -shared -fPIC -O2 \
    -I tinyasr-src/include \
    -I $LLVM/sysroot/usr/include \
    app/jni/tinyasr_jni.c \
    tinyasr-src/target/$RUST_TARGET/release/libtinyasr.a \
    -llog -ldl -lm \
    -o app/lib/$ABI/libtinyasr_jni.so
  $LLVM/bin/llvm-strip app/lib/$ABI/libtinyasr_jni.so
}
build_native aarch64-linux-android aarch64-linux-android arm64-v8a AARCH64_LINUX_ANDROID
build_native armv7-linux-androideabi armv7a-linux-androideabi armeabi-v7a ARMV7_LINUX_ANDROIDEABI
ls -la app/lib/arm64-v8a/ app/lib/armeabi-v7a/

echo "== compiling Java"
find app/src -name '*.java' > $OUT/sources.txt
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $AJAR -d $OUT/classes @$OUT/sources.txt

echo "== dexing"
$BT/d8 --release --min-api 24 --lib $AJAR --output $OUT/dex $(find $OUT/classes -name '*.class')

echo "== packaging APK"
$BT/aapt2 compile --dir app/res -o $OUT/res.zip
$BT/aapt2 link -o $OUT/unsigned.apk -I $AJAR --manifest app/AndroidManifest.xml \
  --version-code ${VERSION_CODE:-28} --version-name ${VERSION_NAME:-3.7} \
  -A app/assets $OUT/res.zip
# Append dex + native lib WITHOUT recompressing existing entries:
# Android 11+ refuses to install if resources.arsc is compressed.
cd $OUT/dex && zip -q ../unsigned.apk classes.dex && cd ../..
mkdir -p $OUT/stage/lib/arm64-v8a $OUT/stage/lib/armeabi-v7a
cp app/lib/arm64-v8a/libtinyasr_jni.so $OUT/stage/lib/arm64-v8a/
cp app/lib/armeabi-v7a/libtinyasr_jni.so $OUT/stage/lib/armeabi-v7a/
cd $OUT/stage && zip -q -r ../unsigned.apk lib && cd ../..

$BT/zipalign -f 4 $OUT/unsigned.apk $OUT/aligned.apk

if [ ! -f moral-keyboard.keystore ]; then
  keytool -genkeypair -keystore moral-keyboard.keystore -alias moral -keyalg RSA -keysize 2048 \
    -validity 10000 -storepass android -keypass android \
    -dname "CN=Morals Keyboard, O=Moral, C=BD"
fi
$BT/apksigner sign --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --ks moral-keyboard.keystore --ks-pass pass:android --key-pass pass:android \
  --out $PWD/morals-keyboard.apk $OUT/aligned.apk
$BT/apksigner verify --verbose $PWD/morals-keyboard.apk | head -5
$BT/aapt2 dump badging $PWD/morals-keyboard.apk | head -8
ls -la $PWD/morals-keyboard.apk
echo "BUILD_DONE"
