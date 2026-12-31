#!/usr/bin/env bash
set -euo pipefail
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cd "$tmp"
check() {
  test "$(stat -c %s "$1")" = "$2"
  printf '%s  %s\n' "$3" "$1" | sha256sum --check
}
elf() {
  readelf -h "$1" | grep -E 'Class:|Machine:'
  readelf -h "$1" | grep -F "Class:" | grep -F "$2"
  readelf -h "$1" | grep -F "Machine:" | grep -F "$3"
}
curl_asset() {
  local abi="$1" arch="$2" size="$3" sha="$4" class="$5" machine="$6"
  local name="curl-linux-$arch-musl-8.24.0.tar.xz"
  curl --fail --location --retry 3 --silent --show-error "https://github.com/stunnel/static-curl/releases/download/8.24.0/$name" -o "$name"
  check "$name" "$size" "$sha"
  tar -xOf "$name" curl > "curl-$abi"
  elf "curl-$abi" "$class" "$machine"
  local digest
  digest=$(sha256sum "curl-$abi" | cut -d' ' -f1)
  if [[ "$abi" == arm64-v8a ]]; then
    test "$digest" = da4d3e5d72771f45c864a72fb90c4bbd283339acd5a113a08066de74821c7da4
  fi
  echo "CURL_BINARY_SHA256 $abi $digest"
}
curl_asset arm64-v8a aarch64 4364088 1ff775b469c890c308c60aa00ce4f1cd418540087ec505ddf3b918515b9c1fe0 ELF64 AArch64
curl_asset armeabi-v7a armv7 3397444 2b52e0ebd995ae2d16f7a6536163b5cec3fe3e9f436bd4a44922a15b8b9e6bb5 ELF32 ARM
curl_asset x86_64 x86_64 4263948 baedef270fcafd7aa5cbf45a53848ac50d8ad26478a205bc1eb5c0c79155b7a6 ELF64 'Advanced Micro Devices X86-64'
curl_asset x86 i686 4278864 a10aef2fa5d32737bc4629fb8cb3b2230ae392dc2a3814335466d978d2dbc292 ELF32 'Intel 80386'
curl --fail --location --retry 3 --silent --show-error https://github.com/topjohnwu/Magisk/releases/download/v31.1/Magisk-v31.1.apk -o magisk.apk
check magisk.apk 10679283 89cefac0a318afa39fb3880c45c87b036c05bc1ebf02a7a715b7f8d7c26ac6e7
bb_asset() {
  local abi="$1" class="$2" machine="$3"
  unzip -p magisk.apk "lib/$abi/libbusybox.so" > "busybox-$abi"
  elf "busybox-$abi" "$class" "$machine"
  echo "BUSYBOX_BINARY_SHA256 $abi $(sha256sum "busybox-$abi" | cut -d' ' -f1)"
}
bb_asset arm64-v8a ELF64 AArch64
bb_asset armeabi-v7a ELF32 ARM
bb_asset x86_64 ELF64 'Advanced Micro Devices X86-64'
bb_asset x86 ELF32 'Intel 80386'
sing_asset() {
  local abi="$1" arch="$2" size="$3" sha="$4" class="$5" machine="$6"
  local name="sing-box-1.14.9-android-$arch.tar.gz"
  curl --fail --location --retry 3 --silent --show-error "https://github.com/SagerNet/sing-box/releases/download/v1.14.9/$name" -o "$name"
  check "$name" "$size" "$sha"
  local entry
  entry=$(tar -tzf "$name" | grep -E '^[^/]+/sing-box$')
  test "$(printf '%s\n' "$entry" | wc -l)" = 1
  tar -xOzf "$name" "$entry" > "sing-box-$abi"
  elf "sing-box-$abi" "$class" "$machine"
  echo "SING_BOX_ASSET_OK $abi $arch"
}
sing_asset arm64-v8a arm64 25803887 b938e6e136bcf461d0c805a7f97499ee2cb19182df27d8f3af678a4601709b00 ELF64 AArch64
sing_asset armeabi-v7a arm 26330641 da0279ff743ce54c5a532bf2e7ca46cdc9ae883c9fa63b7beeb93f2f14aa8b27 ELF32 ARM
sing_asset x86_64 amd64 27733410 94d17f9606f7fd121f9b6180eb326adfe4d94a03d43b063c44b04ecc59df787b ELF64 'Advanced Micro Devices X86-64'
sing_asset x86 386 28653601 9b74fc0426914eccc7e8c1f817ec9c1b63948fbe6be22261e47e420f6e28c9b3 ELF32 'Intel 80386'
echo 'DEPENDENCY_AUDIT_OK'
