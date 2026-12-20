#!/usr/bin/env bash
# AndroidX graphics-path 1.0.1 ships stripped JNI binaries. Rebuild only those
# entries from its release revision, keeping the original classes and manifest.
set -euo pipefail
ref=8a05a22af450d589ef911d772a001a49dcb05b71
base="https://android.googlesource.com/platform/frameworks/support/+/$ref/graphics/graphics-path/src/main/cpp"
work=$(mktemp -d)
repo="$work/repo/androidx/graphics/graphics-path/1.0.1"
mkdir -p "$repo" "$work/math"
cd "$work"
for file in Conic.cpp Conic.h Path.h PathIterator.cpp PathIterator.h pathway.cpp scalar.h libandroidx.graphics.path.map math/{TVecHelpers,compiler,vec2}.h; do
  curl --retry 4 -fsSL "$base/$file?format=TEXT" | base64 -d > "$file"
done
for ext in aar pom; do
  file=graphics-path-1.0.1.$ext
  curl --retry 4 -fsSL "https://dl.google.com/dl/android/maven2/androidx/graphics/graphics-path/1.0.1/$file" -o "$file"
done
sha256sum -c - <<'HASHES'
8ca4032b6d79b351f0b59ad4b580eddbb9423e1652f7c958830687f1eee2ec03  graphics-path-1.0.1.aar
866fb357c7146f5f7678ad44e4bc6c2823d568defce1ed2805bb6c899606b228  graphics-path-1.0.1.pom
HASHES
cp graphics-path-1.0.1.{aar,pom} "$repo/"
bin="$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin"
lib=libandroidx.graphics.path.so
while read -r abi target; do
  mkdir -p "jni/$abi"
  "$bin/${target}24-clang++" -shared -fPIC -std=c++17 -O2 -g -nostdlib++ \
    -fno-exceptions -fno-rtti -ffast-math -ffp-contract=fast -fvisibility-inlines-hidden \
    -fvisibility=hidden -ffunction-sections -fdata-sections -Wl,--gc-sections,-Bsymbolic-functions \
    -Wl,--build-id=sha1,-soname,"$lib",--version-script=libandroidx.graphics.path.map,-z,max-page-size=16384 \
    Conic.cpp PathIterator.cpp pathway.cpp -o "jni/$abi/$lib"
  zip -q "$repo/graphics-path-1.0.1.aar" "jni/$abi/$lib"
done <<'TARGETS'
arm64-v8a aarch64-linux-android
armeabi-v7a armv7a-linux-androideabi
x86 i686-linux-android
x86_64 x86_64-linux-android
TARGETS
echo "PATH_SYMBOL_REPO=$work/repo" >> "$GITHUB_ENV"
