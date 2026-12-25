#!/bin/sh
# Collects Ubuntu 22.04's C and C++ libraries into DIR, so that Tini's engine can be built on a
# newer distribution and still run on glibc 2.35 (Ubuntu 22.04, Debian 12, Mint 21 and later).
# Needs apt and the Ubuntu archive keyring; the packages' signatures are checked by apt.
#   sh packaging/make-sysroot.sh DIR
set -eu
[ $# -eq 1 ] || { echo "Kullanım: $0 DİZİN" >&2; exit 2; }
mkdir -p "$1"
root="$(cd "$1" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/lists/partial" "$work/cache/archives/partial" "$work/debs" "$work/state"
: > "$work/state/status"
cat > "$work/sources.list" <<LIST
deb [arch=amd64 signed-by=/usr/share/keyrings/ubuntu-archive-keyring.gpg] http://archive.ubuntu.com/ubuntu jammy main
deb [arch=amd64 signed-by=/usr/share/keyrings/ubuntu-archive-keyring.gpg] http://archive.ubuntu.com/ubuntu jammy-updates main
LIST
apt() {
    apt-get -q -o Dir::Etc::sourcelist="$work/sources.list" -o Dir::Etc::sourceparts=/dev/null \
        -o Dir::State="$work/state" -o Dir::State::status="$work/state/status" -o Dir::State::lists="$work/lists" \
        -o Dir::Cache="$work/cache" -o APT::Architecture=amd64 -o APT::Sandbox::User=root "$@"
}
apt update
(cd "$work/debs" && apt download libc6 libc6-dev linux-libc-dev libgcc-s1 libgcc-11-dev libstdc++6 libstdc++-11-dev)
for deb in "$work"/debs/*.deb; do dpkg-deb -x "$deb" "$root"; done
# The linker scripts name the loader through /lib64, a link; point them at the file itself.
lib="$root/usr/lib/x86_64-linux-gnu"
sed -i 's#/lib64/ld-linux-x86-64#/lib/x86_64-linux-gnu/ld-linux-x86-64#' "$lib/libc.so" "$lib/libm.so"
echo "$root"
