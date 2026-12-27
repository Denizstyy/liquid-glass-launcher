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
cp "$here/liquid-glass-wayland-session" "$dest/liquid-glass-wayland-session"
chmod 0755 "$dest/liquid-glass-wayland-session"
# Releases up to 1.10.0 also had an X11 session. Without its script, which its TryExec names,
# login screens hide the entry even when it cannot be deleted here (that needs root).
rm -f "$dest/liquid-glass-session"

if [ "${1:-}" = "--session" ]; then
    # The login screen only reads /usr/share/wayland-sessions, so this step needs root.
    tmp="$(mktemp)"
    sed "s|/usr/bin/liquid-glass-wayland-session|$dest/liquid-glass-wayland-session|g" "$here/liquid-glass-wayland.session.desktop" > "$tmp"
    sudo install -D -m 0644 "$tmp" /usr/share/wayland-sessions/liquid-glass-wayland.desktop
    rm -f "$tmp"
    if grep -qs "$dest/liquid-glass-session" /usr/share/xsessions/liquid-glass.desktop; then
        sudo rm -f /usr/share/xsessions/liquid-glass.desktop
    fi
    echo "Giriş ekranına \"Liquid Glass (Wayland)\" oturumu eklendi."
    command -v labwc >/dev/null 2>&1 || echo "Oturumun açılması için labwc kur (ör. sudo apt install labwc xwayland)."
fi

echo "Kuruldu: $dest/app"
echo "Uygulama menüsünde \"Liquid Glass Launcher\" olarak görünür."
echo "Klavye kısayolu için komut: $bin/liquid-glass-launcher --toggle"
[ "${1:-}" = "--session" ] || echo "Giriş ekranına Liquid Glass masaüstü oturumu eklemek için: sh $here/install.sh --session"
