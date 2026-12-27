#!/bin/sh
set -eu
data="${XDG_DATA_HOME:-$HOME/.local/share}"
# Also removes Tini's language model, which is kept next to the app.
"$data/liquid-glass-launcher/app/bin/liquid-glass-launcher" --quit 2>/dev/null || true
rm -rf "$data/liquid-glass-launcher"
rm -f "$data/applications/liquid-glass-launcher.desktop" "$data/icons/hicolor/512x512/apps/liquid-glass-launcher.png"
rm -f "$HOME/.local/bin/liquid-glass-launcher" "${XDG_CONFIG_HOME:-$HOME/.config}/autostart/liquid-glass-launcher.desktop"
# The X11 session of releases up to 1.10.0.
if grep -qs "$data/liquid-glass-launcher/liquid-glass-session" /usr/share/xsessions/liquid-glass.desktop; then
    sudo rm -f /usr/share/xsessions/liquid-glass.desktop || echo "Oturum kaydını silmek için: sudo rm /usr/share/xsessions/liquid-glass.desktop"
fi
if grep -qs "$data/liquid-glass-launcher/liquid-glass-wayland-session" /usr/share/wayland-sessions/liquid-glass-wayland.desktop; then
    sudo rm -f /usr/share/wayland-sessions/liquid-glass-wayland.desktop || echo "Oturum kaydını silmek için: sudo rm /usr/share/wayland-sessions/liquid-glass-wayland.desktop"
fi
echo "Kaldırıldı (Tini'nin dil modeli dahil). Ayarlar ${XDG_CONFIG_HOME:-$HOME/.config}/liquid-glass-launcher içinde duruyor."
