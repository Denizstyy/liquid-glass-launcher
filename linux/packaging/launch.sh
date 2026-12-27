#!/bin/sh
# The packages' bin/liquid-glass-launcher. A keyboard shortcut runs this with --toggle on every
# press, and the program itself needs a JVM (and a dpkg lookup made by jpackage's own launcher)
# before it can say anything to the copy that is already running. So the command is handed over
# from here; without a running copy, or without Perl, the program starts as usual.
case "$#:${1:-}" in
    0:) command=SHOW ;;
    1:--toggle) command=TOGGLE ;;
    1:--show) command=SHOW ;;
    1:--search) command=SEARCH ;;
    1:--assistant) command=ASSISTANT ;;
    1:--hide) command=HIDE ;;
    *) command="" ;;
esac
socket="${XDG_RUNTIME_DIR:-}/liquid-glass-launcher.sock"
if [ -n "$command" ] && [ -n "${XDG_RUNTIME_DIR:-}" ] && [ -S "$socket" ] && command -v perl >/dev/null 2>&1; then
    # shellcheck disable=SC2016
    perl -e '
        use Socket;
        $SIG{PIPE} = "IGNORE";
        $SIG{ALRM} = sub { exit 1 };
        alarm 2;
        socket(my $s, PF_UNIX, SOCK_STREAM, 0) or exit 1;
        connect($s, sockaddr_un($ARGV[0])) or exit 1;
        my $line = "$ARGV[1]\n";
        exit(syswrite($s, $line) == length $line ? 0 : 1);
    ' "$socket" "$command" 2>/dev/null && exit 0
fi
self="$(readlink -f "$0")"
exec "$(dirname "$self")/liquid-glass-launcher-app" "$@"
