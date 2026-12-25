#!/bin/sh
# Fails when a program or library in APP needs a newer system than the app promises, or when
# Tini's engine is missing. Looks inside the jars too, where Skia and JNA keep their libraries.
#   sh packaging/check-portable.sh APP
set -eu
app="$1"
max_glibc=2.35      # Ubuntu 22.04, Debian 12, Mint 21
max_glibcxx=3.4.30
engine="$app/lib/app/resources/tini"
if [ ! -x "$engine/llama-server" ]; then
    echo "Tini'nin motoru pakette yok ya da çalıştırılamıyor: $engine/llama-server" >&2
    echo "Önce packaging/build-llama-server.sh ile derleyip -PtiniEngine=DİZİN verin." >&2
    exit 1
fi
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
for jar in "$app"/lib/app/*.jar; do
    case "$(basename "$jar")" in
        skiko-awt-runtime-linux-x64*) unzip -qo "$jar" '*.so' -d "$work/skiko" ;;
        jna-[0-9]*) unzip -qo "$jar" 'com/sun/jna/linux-x86-64/*' -d "$work/jna" ;;
    esac
done
find "$app" "$work" -type f \( -name '*.so' -o -name '*.so.*' -o -perm -u+x \) > "$work/files"
bad=0
checked=0
while IFS= read -r file; do
    symbols="$(objdump -T "$file" 2>/dev/null)" || continue
    checked=$((checked + 1))
    for kind in "GLIBC_ $max_glibc" "GLIBCXX_ $max_glibcxx"; do
        prefix="${kind% *}"; limit="${kind#* }"
        needs="$(printf '%s\n' "$symbols" | grep -oE "\(?${prefix}[0-9.]+" | sed "s/.*$prefix//" | sort -uV | tail -n 1)"
        [ -n "$needs" ] || continue
        if [ "$(printf '%s\n%s\n' "$needs" "$limit" | sort -V | tail -n 1)" != "$limit" ]; then
            echo "$prefix$needs gerekiyor (en çok $limit olmalı): ${file#"$app"/}" >&2
            bad=1
        fi
    done
done < "$work/files"
[ "$checked" -gt 10 ] || { echo "Yalnız $checked dosya denetlenebildi: $app" >&2; exit 1; }
[ "$bad" -eq 0 ] || { echo "Paketi packaging/fetch-jdk.sh ile inen Java'yla yapın: -PpackagingJdk=DİZİN" >&2; exit 1; }
echo "$checked dosya denetlendi, hepsi glibc $max_glibc ile çalışır."
