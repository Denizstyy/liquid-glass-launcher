#!/bin/sh
# Post-processes the jpackage .deb:
#  * dependencies get pre-t64 alternatives (libasound2t64 | libasound2), so the package also
#    installs on Ubuntu 22.04 / Debian 12 and not only on the distribution it was built on;
#  * the desktop entry and icon are shipped as plain files instead of being installed by a
#    maintainer script that fails on systems without a writable menu directory.
set -eu
in_deb="$1"
out_deb="$2"
here="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

dpkg-deb -R "$in_deb" "$work/pkg"
control="$work/pkg/DEBIAN/control"
# jpackage ends the file with a blank line; fields appended after it would start a second stanza.
sed -i '/^[[:space:]]*$/d' "$control"

deps="$(sed -n 's/^Depends: //p' "$control")"
new_deps="$(printf '%s' "$deps" | tr ',' '\n' | sed 's/^ *//;s/ *$//' | awk 'NF {
    if ($0 ~ /t64$/) { base = $0; sub(/t64$/, "", base); print $0 " | " base }
    else if ($0 == "libjpeg-turbo8") { print "libjpeg-turbo8 | libjpeg62-turbo" }
    else { print $0 }
}' | paste -sd ',' - | sed 's/,/, /g')"
sed -i "s/^Depends: .*/Depends: $new_deps/" "$control"
grep -q '^Section:' "$control" || echo 'Section: utils' >> "$control"
grep -q '^Homepage:' "$control" || echo 'Homepage: https://liquid-glass-launcher.vercel.app' >> "$control"
# The desktop session needs a window manager; any of these works.
grep -q '^Recommends:' "$control" || echo 'Recommends: openbox | kwin-x11 | xfwm4 | marco | metacity, labwc, xwayland, playerctl' >> "$control"
grep -q '^Suggests:' "$control" || echo 'Suggests: swaylock' >> "$control"

install -D -m 0644 "$here/liquid-glass-launcher.desktop" "$work/pkg/usr/share/applications/liquid-glass-launcher.desktop"
install -D -m 0644 "$here/liquid-glass-launcher.png" "$work/pkg/usr/share/icons/hicolor/512x512/apps/liquid-glass-launcher.png"
install -d "$work/pkg/usr/bin"
ln -sf /opt/liquid-glass-launcher/bin/liquid-glass-launcher "$work/pkg/usr/bin/liquid-glass-launcher"
install -D -m 0755 "$here/liquid-glass-session" "$work/pkg/usr/bin/liquid-glass-session"
install -D -m 0644 "$here/liquid-glass.xsession.desktop" "$work/pkg/usr/share/xsessions/liquid-glass.desktop"
install -D -m 0755 "$here/liquid-glass-wayland-session" "$work/pkg/usr/bin/liquid-glass-wayland-session"
install -D -m 0644 "$here/liquid-glass-wayland.session.desktop" "$work/pkg/usr/share/wayland-sessions/liquid-glass-wayland.desktop"
rm -f "$work/pkg/opt/liquid-glass-launcher/lib/liquid-glass-launcher-liquid-glass-launcher.desktop"
# jpackage copies resources without their permissions; Tini's engine is a program.
chmod 0755 "$work/pkg/opt/liquid-glass-launcher/lib/app/resources/tini/llama-server"
sh "$here/prepare-app.sh" "$work/pkg/opt/liquid-glass-launcher"

for script in postinst postrm; do
    cat > "$work/pkg/DEBIAN/$script" <<'SCRIPT'
#!/bin/sh
set -e
if command -v update-desktop-database >/dev/null 2>&1; then update-desktop-database -q /usr/share/applications || true; fi
if command -v gtk-update-icon-cache >/dev/null 2>&1; then gtk-update-icon-cache -q -t /usr/share/icons/hicolor || true; fi
exit 0
SCRIPT
    chmod 0755 "$work/pkg/DEBIAN/$script"
done
# The class archive is made on the user's computer (see make-class-archive.sh), so dpkg does not
# know the file and it has to go before the folder can.
sed -i '2a if [ "$1" = configure ]; then sh /opt/liquid-glass-launcher/lib/app/make-class-archive.sh || true; fi' "$work/pkg/DEBIAN/postinst"
cat > "$work/pkg/DEBIAN/prerm" <<'SCRIPT'
#!/bin/sh
set -e
if [ "$1" = remove ]; then rm -f /opt/liquid-glass-launcher/lib/app/classes.jsa; fi
exit 0
SCRIPT
chmod 0755 "$work/pkg/DEBIAN/prerm"

size_kb="$(du -sk "$work/pkg" --exclude=DEBIAN | cut -f1)"
sed -i "s/^Installed-Size: .*/Installed-Size: $size_kb/" "$control"
fakeroot dpkg-deb --build -Zxz "$work/pkg" "$out_deb" >/dev/null
echo "$out_deb"
