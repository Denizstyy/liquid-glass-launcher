#!/bin/sh
# Renews classes.lst, the classes make-class-archive.sh stores. Needs xvfb, xdotool and the app
# folder that ./gradlew createDistributable leaves. Worth doing after a Compose or Java update:
# a class missing from the list only loads the slower way, and one that is gone is skipped.
#   sh packaging/make-class-list.sh build/compose/binaries/main/app/liquid-glass-launcher
set -eu
app="$(cd "$1" && pwd)/bin/liquid-glass-launcher-app"
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
chmod 700 "$work"
xvfb=""
trap 'kill $xvfb 2>/dev/null || true; rm -rf "$work"' EXIT
Xvfb :97 -screen 0 1920x1080x24 >/dev/null 2>&1 &
xvfb=$!
sleep 1
export DISPLAY=:97 HOME="$work" XDG_RUNTIME_DIR="$work" XDG_CONFIG_HOME="$work/.config" SKIKO_RENDER_API=SOFTWARE
JAVA_TOOL_OPTIONS="-Xshare:off -XX:DumpLoadedClassList=$work/list -Duser.home=$work" "$app" >/dev/null 2>&1 &
java=$!
xdotool search --sync --onlyvisible --name "Liquid Glass Launcher" >/dev/null
sleep 5
xdotool type --delay 100 "lib"
sleep 2
"$app" --quit >/dev/null 2>&1
wait "$java" || true
# Ids are only needed for classes of custom class loaders; proxies are made at run time.
sed -E '/^#/d; s/ id: [0-9]+$//; /\$Proxy/d' "$work/list" > "$here/classes.lst"
wc -l "$here/classes.lst"
