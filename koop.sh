#!/bin/sh
set -eu

KOOP_VERSION=
KOOP_URL=
BOOTSTRAP_SHA256=
SOURCES_SHA256=
JDK=jdk-27+35
JDK_URL=https://github.com/adoptium/temurin27-binaries/releases/download/jdk-27%2B35/OpenJDK27U-jdk_
JDK_TAIL=_hotspot_27_35
JDK_SHA256_x64_linux=1cf69a4848ffb728b3b260dfd45206a51566ab571a02a30092271d4c580bccbc
JDK_SHA256_aarch64_linux=e4ec5c7276290c7bde0baecba9a29be4962f5388684296406a9799d465936087
JDK_SHA256_aarch64_mac=a59626c926f0146a286cb535fc9a46499d6c46b3d79ae72168bbf18438fe49dd

HOME_DIR="$HOME/.koop"
DIR="$HOME_DIR/versions/$KOOP_VERSION"
if [ -n "$KOOP_VERSION" ] && [ -f "$DIR/ready" ]; then
    exec "$DIR/bin/koop" "$@"
fi

if [ -z "$KOOP_VERSION" ] || [ -z "$KOOP_URL" ]; then
    echo "koop: KOOP_VERSION or KOOP_URL is not set in $0" >&2
    exit 2
fi

case "$(uname -s)" in
    Linux) os=linux ;;
    Darwin) os=mac ;;
    *) echo "koop: OS $(uname -s) is not supported" >&2; exit 1 ;;
esac
case "$(uname -m)" in
    x86_64 | amd64) arch=x64 ;;
    aarch64 | arm64) arch=aarch64 ;;
    *) echo "koop: CPU $(uname -m) is not supported" >&2; exit 1 ;;
esac

check() {
    if command -v sha256sum >/dev/null 2>&1; then
        actual=$(sha256sum "$1" | cut -d ' ' -f 1)
    else
        actual=$(shasum -a 256 "$1" | cut -d ' ' -f 1)
    fi
    if [ "$actual" != "$2" ]; then
        echo "koop: wrong checksum of ${1##*/}" >&2
        exit 1
    fi
}

JDK_DIR="$HOME_DIR/jdks/$JDK"
if [ "$os" = mac ]; then
    JAVA="$JDK_DIR/Contents/Home/bin/java"
else
    JAVA="$JDK_DIR/bin/java"
fi

mkdir -p -m 700 "$HOME_DIR"
WORK="$HOME_DIR/work.$$"
rm -rf "$WORK"
mkdir -p "$WORK/jdk" "$HOME_DIR/jdks"
trap 'rm -rf "$WORK"' EXIT

if [ ! -x "$JAVA" ]; then
    eval "expected=\${JDK_SHA256_${arch}_${os}:-}"
    if [ -z "$expected" ]; then
        echo "koop: no JDK for $arch $os" >&2
        exit 1
    fi
    echo "koop: downloading $JDK" >&2
    curl -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "$WORK/jdk.tar.gz" "$JDK_URL${arch}_$os$JDK_TAIL.tar.gz"
    check "$WORK/jdk.tar.gz" "$expected"
    tar -xzf "$WORK/jdk.tar.gz" -C "$WORK/jdk" --strip-components=1
    if [ ! -x "$JAVA" ]; then
        rm -rf "$JDK_DIR"
        mv "$WORK/jdk" "$JDK_DIR"
    fi
fi

curl -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "$WORK/Bootstrap.java" "$KOOP_URL/$KOOP_VERSION/Bootstrap.java"
check "$WORK/Bootstrap.java" "$BOOTSTRAP_SHA256"
"$JAVA" "$WORK/Bootstrap.java" "$KOOP_VERSION" "$KOOP_URL" "$SOURCES_SHA256" "$HOME_DIR"
rm -rf "$WORK"
trap - EXIT
exec "$DIR/bin/koop" "$@"
