#!/usr/bin/env python3
"""Собирает ресурс английских заголовков DTC из OBDex (данные CC0-1.0).

Источник: https://github.com/foerbsnavi/obdex, файл generic.min.json
(сборка от 2026-11-07, 9 533 кода).
Результат: core/src/main/resources/com/opeldiag/core/dtc_en.txt.gz
Формат: строки «КОД<TAB>заголовок», UTF-8, gzip.

Запуск:
    python tools/dtc_from_obdex.py generic.min.json
"""
import gzip
import json
import sys
from pathlib import Path


def main():
    if len(sys.argv) < 2:
        print("usage: dtc_from_obdex.py <generic.min.json>")
        return 2
    src = Path(sys.argv[1])
    root = Path(__file__).resolve().parent.parent
    out = root / "core" / "src" / "main" / "resources" / "com" / "opeldiag" / "core" / "dtc_en.txt.gz"

    data = json.loads(src.read_text(encoding="utf-8"))
    if not isinstance(data, list):
        print("ожидался список кодов")
        return 1

    rows = []
    for item in data:
        code = (item.get("code") or "").strip().upper()
        title = ((item.get("title") or {}).get("en") or "").strip()
        if not code or not title:
            continue
        if any(ch in title for ch in "\t\r\n"):
            continue
        rows.append((code, title))

    rows.sort()
    out.parent.mkdir(parents=True, exist_ok=True)
    with gzip.open(out, "wt", encoding="utf-8", newline="\n", compresslevel=9) as handle:
        for code, title in rows:
            handle.write(code + "\t" + title + "\n")

    print("codes:", len(rows), "bytes:", out.stat().st_size)
    return 0


if __name__ == "__main__":
    sys.exit(main())
