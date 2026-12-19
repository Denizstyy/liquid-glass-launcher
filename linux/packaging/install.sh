#!/bin/sh
# Installs the portable build for the current user (no root needed).
set -eu
here="$(cd "$(dirname "$0")" && pwd)"
dest="${XDG_DATA_HOME:-$HOME/.local/share}/liquid-glass-launcher"
apps="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
icons="${XDG_DATA_HOME:-$HOME/.local/share}/icons/hicolor/512x512/apps"
bin="$HOME/.local/bin"

mkdir -p "$dest" "$apps" "$icons" "$bin"
rm -rf "$dest/app"
cp -a "$here/liquid-glass-launcher" "$dest/app"
cp "$here/liquid-glass-launcher.png" "$icons/liquid-glass-launcher.png"
ln -sf "$dest/app/bin/liquid-glass-launcher" "$bin/liquid-glass-launcher"
sed "s|/opt/liquid-glass-launcher/bin/liquid-glass-launcher|$dest/app/bin/liquid-glass-launcher|g" \
    "$here/liquid-glass-launcher.desktop" > "$apps/liquid-glass-launcher.desktop"
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database -q "$apps" || true
echo "Kuruldu: $dest/app"
echo "Uygulama menüsünde \"Liquid Glass Launcher\" olarak görünür."
echo "Klavye kısayolu için komut: $bin/liquid-glass-launcher --toggle"
