#!/bin/sh
set -eu
data="${XDG_DATA_HOME:-$HOME/.local/share}"
"$data/liquid-glass-launcher/app/bin/liquid-glass-launcher" --quit 2>/dev/null || true
rm -rf "$data/liquid-glass-launcher"
rm -f "$data/applications/liquid-glass-launcher.desktop" "$data/icons/hicolor/512x512/apps/liquid-glass-launcher.png"
rm -f "$HOME/.local/bin/liquid-glass-launcher" "${XDG_CONFIG_HOME:-$HOME/.config}/autostart/liquid-glass-launcher.desktop"
echo "Kaldırıldı. Ayarlar ${XDG_CONFIG_HOME:-$HOME/.config}/liquid-glass-launcher içinde duruyor."
