#!/usr/bin/env bash
set -eu
root=$(pwd)
project="$root/.vpn-build"
ndk=$(find "$ANDROID_HOME/ndk" -name ndk-build -type f | sort -V | tail -n1)
test -x "$ndk"
# Use the pinned library's Android build, replacing its file-based JNI adapter.
cp app/src/main/cpp/vpn_bridge.c "$project/jni/src/hev-jni.c"
"$ndk" -C "$project" -j 4 APP_PLATFORM=android-26 APP_MODULES=hev-socks5-tunnel > "$RUNNER_TEMP/vpn-build.log" || {
    tail -35 "$RUNNER_TEMP/vpn-build.log"
    exit 1
}
for abi in arm64-v8a armeabi-v7a x86_64 x86; do
    so="$project/libs/$abi/libhev-socks5-tunnel.so"
    readelf -Ws "$so" | grep -q 'Java_com_alsayed_proxy_PhoneVpnService_runTunnel'
    readelf -Ws "$so" | grep -q 'Java_com_alsayed_proxy_PhoneVpnService_stopTunnel'
    readelf -Ws "$so" | grep -q 'Java_com_alsayed_proxy_PhoneVpnService_tunnelInterface'
    install -Dm644 "$so" "app/src/main/jniLibs/$abi/libhev-socks5-tunnel.so"
done
mkdir -p app/src/main/assets/licenses
for src in .vpn-build/jni .vpn-build/jni/src/core .vpn-build/jni/third-part/*; do
    for f in "$src"/LICENSE* "$src"/COPYING* "$src"/LICENCE*; do
        if [ -f "$f" ]; then cp "$f" "app/src/main/assets/licenses/$(basename "$src")-$(basename "$f").txt"; fi
    done
done
echo "PASS: Android tunnel JNI symbols for four ABIs"
