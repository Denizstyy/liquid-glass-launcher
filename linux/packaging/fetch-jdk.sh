#!/bin/sh
# Downloads the Java the packages are made with into DIR and prints its path. It is built for
# Ubuntu 22.04, so the runtime shipped with the app starts on glibc 2.35 too; the Java of a newer
# distribution would only run there.
#   sh packaging/fetch-jdk.sh DIR
set -eu
[ $# -eq 1 ] || { echo "Kullanım: $0 DİZİN" >&2; exit 2; }
version=21.0.13.1-2
sha=0b8014b75f4b841efebf97d71edba6a14bfc2561c8b6d30e6284886ba2ff4bf4
url="https://packages.microsoft.com/ubuntu/22.04/prod/pool/main/m/msopenjdk-21/msopenjdk-21_${version}_amd64.deb"
mkdir -p "$1"
dir="$(cd "$1" && pwd)"
jdk="$dir/root/usr/lib/jvm/msopenjdk-21-amd64"
if [ ! -x "$jdk/bin/jpackage" ]; then
    curl -fL --retry 3 -o "$dir/jdk.deb" "$url"
    echo "$sha  $dir/jdk.deb" | sha256sum -c - >&2
    dpkg-deb -x "$dir/jdk.deb" "$dir/root"
    rm -f "$dir/jdk.deb"
fi
echo "$jdk"
