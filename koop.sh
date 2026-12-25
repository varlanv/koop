#!/bin/sh
set -eu

KOOP_VERSION=0c83db560f2fae3bf8849210744b31e14d9704e4
KOOP_URL=https://github.com/varlanv/koop
JDK=zulu27.30.201-ca-jdk27.0.1.1
JDK_URL=https://cdn.azul.com/zulu/bin/
JDK_SHA256_linux_x64=c4d7bf4c80a21e935187ecdcb111e4b2f14e1fdd18364974fe7f7da54b12bea0
JDK_SHA256_linux_aarch64=18875b92ad2535230a13175f718933f7cc0593b4affa2dab442815ec245dacbb
JDK_SHA256_macosx_x64=271f8d1bb2f692bdc981799e8f251133c854cc5c1edafa80298a461bb8909dec
JDK_SHA256_macosx_aarch64=1d28430a13d257248856792e0131d845cbe324145971df7c9716ec2a92ac0fca

HOME_DIR="$HOME/.koop"
DIR="$HOME_DIR/versions/$KOOP_VERSION"
if [ -n "$KOOP_VERSION" ] && [ -f "$DIR/ready" ]; then
    exec "$DIR/bin/koop" "$@"
fi

if [ -z "$KOOP_VERSION" ] || [ -z "$KOOP_URL" ]; then
    echo "koop: KOOP_VERSION or KOOP_URL is not set in $0" >&2
    exit 2
fi

system=$(uname -s)
case "$system" in
    Linux) os=linux ;;
    Darwin) os=macosx ;;
    *) echo "koop: OS $system is not supported" >&2; exit 1 ;;
esac
machine=$(uname -m)
case "$machine" in
    x86_64 | amd64) arch=x64 ;;
    aarch64 | arm64) arch=aarch64 ;;
    *) echo "koop: CPU $machine is not supported" >&2; exit 1 ;;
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
if [ "$os" = macosx ]; then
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
    eval "expected=\$JDK_SHA256_${os}_$arch"
    echo "koop: downloading $JDK" >&2
    curl -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "$WORK/jdk.tar.gz" "$JDK_URL$JDK-${os}_$arch.tar.gz"
    check "$WORK/jdk.tar.gz" "$expected"
    tar -xzf "$WORK/jdk.tar.gz" -C "$WORK/jdk" --strip-components=1
    if [ ! -x "$JAVA" ]; then
        rm -rf "$JDK_DIR"
        mv "$WORK/jdk" "$JDK_DIR"
    fi
fi

curl -fsSL --connect-timeout 60 --speed-limit 1 --speed-time 60 -o "$WORK/Bootstrap.java" "$KOOP_URL/raw/$KOOP_VERSION/Bootstrap.java"
"$JAVA" "-Dkoop.home=$HOME_DIR" "$WORK/Bootstrap.java" "$KOOP_VERSION" "$KOOP_URL"
rm -rf "$WORK"
trap - EXIT
exec "$DIR/bin/koop" "$@"
