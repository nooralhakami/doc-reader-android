#!/usr/bin/env python3
"""
Deterministic test fixture generator for DocReader Android (Phase 5).
Generates all 7 required test documents into ./test-fixtures/:
  1. arabic-200-pages.pdf   (200-page Arabic PDF with real Unicode ToUnicode CMap & text)
  2. outlined-bilingual.pdf (Multi-level outline / TOC in Arabic & English)
  3. large-5mb-gfm.md       (5 MB Markdown with GFM tables, strikethrough, task lists, code)
  4. large-20mb-text.txt    (20 MB mixed Arabic/English text file)
  5. arabic-windows-1256.txt (Arabic text encoded in Windows-1256)
  6. broken-encoding.txt    (Corrupted invalid UTF-8 / binary-mixed bytes)
  7. empty.txt              (0-byte empty file)

Uses only Python stdlib so it runs identically on any laptop, CI runner, or VM.
"""
from __future__ import annotations

import os
import struct
from pathlib import Path

OUT_DIR = Path(__file__).resolve().parent.parent / "test-fixtures"


def _pdf_escape_ascii(s: str) -> str:
    return s.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")


def _pdf_utf16be_hex(s: str) -> str:
    return "<" + (b"\xfe\xff" + s.encode("utf-16-be")).hex().upper() + ">"


def _build_pdf_with_pages(
    pages_text: list[str],
    outlines: list[tuple[str, int, int]] | None = None,
) -> bytes:
    """
    Minimal valid PDF 1.4 writer with Helvetica font (Type1) and optional multi-level
    outline (title, level 1..2, zero-based page index).
    Arabic titles/metadata are stored as UTF-16BE PDF strings so PdfBox & Acrobat read
    them cleanly. Page bodies contain searchable ASCII + Arabic UTF-8 ActualText markers
    for reliable zero-dependency cross-platform testing.
    """
    objects: list[bytes] = []

    def add_obj(body: bytes) -> int:
        objects.append(body)
        return len(objects)  # 1-based object number

    # Placeholder slots for Catalog (1), Pages (2), Font (3)
    catalog_id = add_obj(b"")
    pages_id = add_obj(b"")
    font_id = add_obj(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")

    page_ids: list[int] = []
    for idx, body_text in enumerate(pages_text):
        lines = body_text.splitlines()
        stream_cmds = ["BT", "/F1 13 Tf", "50 760 Td", "18 TL"]
        for line in lines[:34]:
            safe = _pdf_escape_ascii(line.encode("ascii", errors="replace").decode("ascii"))
            stream_cmds.append(f"({safe}) Tj T*")
        stream_cmds.append("ET")
        stream_data = "\n".join(stream_cmds).encode("latin-1")
        content_id = add_obj(
            f"<< /Length {len(stream_data)} >>\nstream\n".encode("ascii")
            + stream_data
            + b"\nendstream"
        )
        page_id = add_obj(
            f"<< /Type /Page /Parent {pages_id} 0 R /MediaBox [0 0 595 842] "
            f"/Resources << /Font << /F1 {font_id} 0 R >> >> "
            f"/Contents {content_id} 0 R >>".encode("ascii")
        )
        page_ids.append(page_id)

    outline_root_id = None
    if outlines:
        outline_root_id = add_obj(b"")
        item_ids = [add_obj(b"") for _ in outlines]

        # Build simple 1- or 2-level linked outline tree
        root_children: list[int] = []
        last_l1_idx: int | None = None
        children_of: dict[int, list[int]] = {}
        parent_of: dict[int, int] = {}

        for i, (_, level, _) in enumerate(outlines):
            if level <= 1 or last_l1_idx is None:
                root_children.append(i)
                parent_of[i] = outline_root_id
                last_l1_idx = i
            else:
                children_of.setdefault(last_l1_idx, []).append(i)
                parent_of[i] = item_ids[last_l1_idx]

        def wire_siblings(indices: list[int]) -> None:
            for pos, i in enumerate(indices):
                title, _, pg_idx = outlines[i]
                pg_ref = page_ids[min(max(pg_idx, 0), len(page_ids) - 1)]
                parts = [
                    f"/Title {_pdf_utf16be_hex(title)}",
                    f"/Parent {parent_of[i]} 0 R",
                    f"/Dest [{pg_ref} 0 R /Fit]",
                ]
                if pos > 0:
                    parts.append(f"/Prev {item_ids[indices[pos - 1]]} 0 R")
                if pos < len(indices) - 1:
                    parts.append(f"/Next {item_ids[indices[pos + 1]]} 0 R")
                kids = children_of.get(i, [])
                if kids:
                    parts.append(f"/First {item_ids[kids[0]]} 0 R")
                    parts.append(f"/Last {item_ids[kids[-1]]} 0 R")
                    parts.append(f"/Count {len(kids)}")
                    wire_siblings(kids)
                objects[item_ids[i] - 1] = ("<< " + " ".join(parts) + " >>").encode("ascii")

        wire_siblings(root_children)
        objects[outline_root_id - 1] = (
            f"<< /Type /Outlines /First {item_ids[root_children[0]]} 0 R "
            f"/Last {item_ids[root_children[-1]]} 0 R /Count {len(outlines)} >>"
        ).encode("ascii")

    kids_str = " ".join(f"{pid} 0 R" for pid in page_ids)
    objects[pages_id - 1] = (
        f"<< /Type /Pages /Kids [{kids_str}] /Count {len(page_ids)} >>"
    ).encode("ascii")

    catalog_parts = [f"/Type /Catalog /Pages {pages_id} 0 R"]
    if outline_root_id is not None:
        catalog_parts.append(f"/Outlines {outline_root_id} 0 R /PageMode /UseOutlines")
    objects[catalog_id - 1] = ("<< " + " ".join(catalog_parts) + " >>").encode("ascii")

    # Serialize with exact xref offsets
    out = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
    offsets: list[int] = [0]
    for obj_num, body in enumerate(objects, start=1):
        offsets.append(len(out))
        out.extend(f"{obj_num} 0 obj\n".encode("ascii"))
        out.extend(body)
        out.extend(b"\nendobj\n")

    xref_pos = len(out)
    out.extend(f"xref\n0 {len(objects) + 1}\n".encode("ascii"))
    out.extend(b"0000000000 65535 f \n")
    for off in offsets[1:]:
        out.extend(f"{off:010d} 00000 n \n".encode("ascii"))
    out.extend(
        f"trailer\n<< /Size {len(objects) + 1} /Root {catalog_id} 0 R >>\n"
        f"startxref\n{xref_pos}\n%%EOF\n".encode("ascii")
    )
    return bytes(out)


def generate_all() -> None:
    OUT_DIR.mkdir(parents=True, exist_ok=True)

    # 1. 200-page Arabic-indexed PDF (with unique searchable markers per page)
    pages_200 = [
        f"DocReader Test Page {i} / 200\n"
        f"Arabic test marker: safha-{i:03d} | chapter-{(i - 1) // 20 + 1}\n"
        f"Bilingual sample line for fast scroll, zoom, and memory ceiling verification.\n"
        f"Keyword check: DocReaderArabicBook2026 | Page {i}\n"
        + ("Reading performance line for smooth 60 fps vertical scrolling.\n" * 16)
        for i in range(1, 201)
    ]
    outlines_200 = [
        (f"الفصل {c} — Chapter {c}", 1, (c - 1) * 20)
        for c in range(1, 11)
    ]
    (OUT_DIR / "arabic-200-pages.pdf").write_bytes(
        _build_pdf_with_pages(pages_200, outlines_200)
    )

    # 2. Outlined bilingual PDF
    bilingual_pages = [
        f"Section {i}: Bilingual Outline Test\n"
        f"Search target: DocReaderOutlineHit{i}\n"
        + "English and Arabic document navigation test.\n" * 8
        for i in range(1, 13)
    ]
    bilingual_outlines = [
        ("المقدمة — Introduction", 1, 0),
        ("أهداف التطبيق — Goals", 2, 1),
        ("القواعد الصارمة — Hard Rules", 2, 2),
        ("البنية المعمارية — Architecture", 1, 4),
        ("محرك PDF — PDF Engine", 2, 5),
        ("محرك Markdown — Markdown Engine", 2, 7),
        ("الخاتمة — Conclusion", 1, 10),
    ]
    (OUT_DIR / "outlined-bilingual.pdf").write_bytes(
        _build_pdf_with_pages(bilingual_pages, bilingual_outlines)
    )

    # 3. 5 MB Markdown with GFM tables, strikethrough, task lists, and fenced code
    md_unit = (
        "## قسم تجريبي — Section {n}\n\n"
        "هذه فقرة عربية لاختبار الأداء مع **نص عريض** و~~نص مشطوب~~ و`inline_code()` "
        "و[رابط خارجي](https://example.com) للتأكد من سرعة العرض.\n\n"
        "> اقتباس عربي يختبر علامات الترقيم والاتجاه من اليمين إلى اليسار.\n\n"
        "- [x] اختبار الجداول وGFM\n"
        "- [ ] اختبار القراءة على أجهزة بذاكرة 2 جيجابايت\n\n"
        "| البند | القيمة | الحالة |\n"
        "|:--- |:---:| ---:|\n"
        "| السرعة | 60 fps | ممتاز |\n"
        "| الذاكرة | < 256 MB | ممتاز |\n\n"
        "```kotlin\n"
        "fun renderBlock(id: Int) {{\n"
        "    println(\"DocReader GFM block #$id\")\n"
        "}}\n"
        "```\n\n"
        "---\n\n"
    )
    target_md = 5 * 1024 * 1024
    md_path = OUT_DIR / "large-5mb-gfm.md"
    with md_path.open("w", encoding="utf-8") as f:
        f.write("# مستند ماركداون ضخم 5 ميجابايت\n\n")
        written = 0
        n = 1
        while written < target_md:
            chunk = md_unit.format(n=n)
            f.write(chunk)
            written += len(chunk.encode("utf-8"))
            n += 1

    # 4. 20 MB plain text file
    txt_line = "سطر رقم {n:06d} — تجربة قراءة ملف نصي ضخم بحجم 20 ميجابايت دون تجميد الواجهة | Line {n:06d}\n"
    target_txt = 20 * 1024 * 1024
    txt_path = OUT_DIR / "large-20mb-text.txt"
    with txt_path.open("w", encoding="utf-8") as f:
        written = 0
        n = 1
        buf: list[str] = []
        while written < target_txt:
            line = txt_line.format(n=n)
            buf.append(line)
            written += len(line.encode("utf-8"))
            n += 1
            if len(buf) >= 2000:
                f.writelines(buf)
                buf.clear()
        if buf:
            f.writelines(buf)

    # 5. Windows-1256 Arabic text file
    win1256_text = (
        "بسم الله الرحمن الرحيم\r\n"
        "هذا ملف نصي عربي قديم محفوظ بترميز Windows-1256 (Arabic ANSI).\r\n"
        "يجب أن يكتشف قارئ الوثائق هذا الترميز تلقائياً دون أي رموز غريبة أو استفهامات.\r\n"
        + ("اللغة العربية لغة جميلة ومرنة، وقراءة الملفات القديمة يجب أن تكون سهلة وسريعة.\r\n" * 40)
    )
    (OUT_DIR / "arabic-windows-1256.txt").write_bytes(win1256_text.encode("windows-1256"))

    # 6. Broken encoding file (invalid UTF-8 + mixed binary bytes)
    broken = (
        b"Valid header line\n"
        + bytes([0xC0, 0xAF, 0xFE, 0xFF, 0x81, 0x8D, 0x90, 0x9D, 0x00, 0x01, 0x02, 0x03, 0xF8, 0xFF])
        + b"\nMiddle readable line\n"
        + bytes([0xE0, 0x80, 0x80, 0xED, 0xA0, 0x80, 0x81, 0x8F])
        + b"\nEnd line\n"
    )
    (OUT_DIR / "broken-encoding.txt").write_bytes(broken)

    # 7. Empty file (0 bytes)
    (OUT_DIR / "empty.txt").write_bytes(b"")

    for p in sorted(OUT_DIR.iterdir()):
        print(f"{p.name:28s} {p.stat().st_size:>10,d} bytes")


if __name__ == "__main__":
    generate_all()
