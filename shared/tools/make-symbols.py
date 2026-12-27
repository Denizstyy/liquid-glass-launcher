#!/usr/bin/env python3
"""Writes src/main/resources/search/symbols.tsv, the emoji and symbol list of the search.

    npm pack cldr-annotations-full unicode-emoji-json
    mkdir cldr emoji && tar xzf cldr-annotations-full-*.tgz -C cldr && tar xzf unicode-emoji-json-*.tgz -C emoji
    python3 shared/tools/make-symbols.py cldr/package emoji/package

One symbol a line: the symbol, its Turkish name, and what is searched, folded like Words.fold:
the names, then the keywords, each ending with ";" and separated by a tab.
"""
import json
import re
import sys
import unicodedata
from pathlib import Path


# Shown first among equally good matches; the rest keep CLDR's order.
POPULAR = ["\u2764", "\U0001F44D", "\U0001F602", "\U0001F64F", "\U0001F600", "\u2192", "\u2705"]


def fold(text):
    lower = text.replace("I", "ı").replace("İ", "i").lower().replace("ı", "i")
    plain = re.sub(r"[^a-z0-9 ]", " ", "".join(c for c in unicodedata.normalize("NFD", lower) if not unicodedata.category(c).startswith("M")))
    return re.sub(r"\s+", " ", plain).strip()


def main():
    source = Path(sys.argv[1])
    tr, en = (json.loads((source / "annotations" / lang / "annotations.json").read_text())["annotations"]["annotations"] for lang in ("tr", "en"))
    # CLDR leaves out U+FE0F, without which hearts and arrows are pasted as plain text characters.
    emoji = {e.replace("\uFE0F", ""): e for e in json.loads((Path(sys.argv[2]) / "data-by-emoji.json").read_text())}
    lines = []
    for symbol, turkish in sorted(tr.items(), key=lambda item: POPULAR.index(item[0]) if item[0] in POPULAR else len(POPULAR)):
        if "tts" not in turkish or "\U0001F3FB" <= symbol <= "\U0001F3FF":
            continue
        english = en.get(symbol, {})
        names = [fold(n) for n in turkish["tts"] + english.get("tts", [])]
        words = [fold(w) for w in turkish.get("default", []) + english.get("default", [])]
        names = [n for n in dict.fromkeys(names) if n]
        words = [w for w in dict.fromkeys(words) if w and w not in names]
        if names:
            lines.append("\t".join([emoji.get(symbol, symbol), turkish["tts"][0], ";".join(names) + ";", ";".join(words) + ";"]))
    target = Path(__file__).parent.parent / "src/main/resources/search/symbols.tsv"
    target.write_text("\n".join(lines) + "\n")
    print(len(lines), "symbols,", target.stat().st_size, "bytes")


main()
