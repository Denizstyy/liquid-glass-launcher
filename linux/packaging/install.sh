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
cp "$here/liquid-glass-session" "$dest/liquid-glass-session"
chmod 0755 "$dest/liquid-glass-session"

if [ "${1:-}" = "--session" ]; then
    # The login screen only reads /usr/share/xsessions, so this step needs root.
    tmp="$(mktemp)"
    sed "s|/usr/bin/liquid-glass-session|$dest/liquid-glass-session|g" "$here/liquid-glass.xsession.desktop" > "$tmp"
    sudo install -D -m 0644 "$tmp" /usr/share/xsessions/liquid-glass.desktop
    rm -f "$tmp"
    echo "Giriş ekranına \"Liquid Glass\" oturumu eklendi."
fi

echo "Kuruldu: $dest/app"
echo "Uygulama menüsünde \"Liquid Glass Launcher\" olarak görünür."
echo "Klavye kısayolu için komut: $bin/liquid-glass-launcher --toggle"
[ "${1:-}" = "--session" ] || echo "Giriş ekranına Liquid Glass masaüstü oturumu eklemek için: sh $here/install.sh --session"
