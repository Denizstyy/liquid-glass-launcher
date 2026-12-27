#!/bin/sh
# Writes lib/app/classes.jsa: the classes the launcher starts with, already parsed (Java's class
# data sharing). It is made where the app is installed, because Java accepts it only for the very
# files, paths and dates it was made from. The app works without it, only starts more slowly, so
# a failure here is never an error.
#   sh lib/app/make-class-archive.sh
dir="$(dirname "$(readlink -f "$0")")"
new="$dir/classes.jsa.new"
rm -f "$new"
# Java writes the archive and ends before any of the app's code runs. _JAVA_OPTIONS, unlike
# JAVA_TOOL_OPTIONS, wins over the archive path in the app's own .cfg.
_JAVA_OPTIONS="-Xshare:dump -XX:SharedClassListFile=$dir/classes.lst -XX:SharedArchiveFile=$new" \
    "$dir/../../bin/liquid-glass-launcher-app" --version >/dev/null 2>&1
# Renamed only when complete; a copy that is running keeps the old file.
if [ -s "$new" ]; then chmod 0644 "$new" && mv -f "$new" "$dir/classes.jsa"; else rm -f "$new"; fi
exit 0
