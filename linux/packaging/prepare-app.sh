#!/bin/sh
# Finishes jpackage's app folder APP for a quick start; safe to run again on the same folder.
#   sh packaging/prepare-app.sh APP
#  * bin/liquid-glass-launcher becomes launch.sh, and jpackage's own launcher moves next to it;
#  * the app looks for the class archive that make-class-archive.sh writes at installation.
set -eu
app="$1"
here="$(cd "$(dirname "$0")" && pwd)"
name=liquid-glass-launcher
if [ ! -e "$app/bin/$name-app" ]; then
    # jpackage's launcher reads the .cfg that carries its own name.
    mv "$app/bin/$name" "$app/bin/$name-app"
    cp "$app/lib/app/$name.cfg" "$app/lib/app/$name-app.cfg"
    # Without the archive, or with one made for other files, Java starts as it does without it;
    # its messages about that would end up in the output of --version.
    cat >> "$app/lib/app/$name-app.cfg" <<'CFG'
java-options=-XX:SharedArchiveFile=$APPDIR/classes.jsa
java-options=-Xlog:cds=off
java-options=-Xlog:cds+dynamic=off
CFG
fi
install -m 0755 "$here/launch.sh" "$app/bin/$name"
install -m 0755 "$here/make-class-archive.sh" "$app/lib/app/make-class-archive.sh"
install -m 0644 "$here/classes.lst" "$app/lib/app/classes.lst"
