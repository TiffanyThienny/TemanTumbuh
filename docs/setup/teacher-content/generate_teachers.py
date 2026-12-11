"""
Human request 2026-12-10: seven teacher accounts, each with at least five different materials, every material with a
"contoh" (public preview) that differs from the real material (private main file).

Builds 23 new PDF materials (all original work made for TemanTumbuh, drawn with the TT-042 helpers) and reuses the
12 TT-042 materials from .tools/demo-content/out, then writes one manifest that assigns 5 materials to each teacher.

  - main PDF    = cover + every page of the material
  - preview PDF = cover + the first page stamped "CONTOH" + a closing page that says what the full material holds
  - cover PNG   = 800 x 600, same style as TT-042

Usage (repo root):
  python docs/setup/demo-content/generate.py .tools/demo-content/out        (only if that folder is missing)
  python docs/setup/teacher-content/generate_teachers.py .tools/teacher-content/out
No account data or passwords are read or written here; the teachers are referenced by email only.
"""
import importlib.util
import json
import math
import os
import random
import shutil
import sys

from PIL import Image, ImageDraw

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
OUT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, ".tools", "teacher-content", "out"))
TT042_OUT = os.path.join(ROOT, ".tools", "demo-content", "out")
os.makedirs(OUT, exist_ok=True)

# Reuse the TT-042 drawing helpers without running its build (its main() only runs as a script).
_spec = importlib.util.spec_from_file_location("ttgen", os.path.join(ROOT, "docs", "setup", "demo-content", "generate.py"))
_argv, sys.argv = sys.argv, [sys.argv[0], os.path.join(OUT, "_tt042_scratch")]
g = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(g)
sys.argv = _argv
shutil.rmtree(os.path.join(OUT, "_tt042_scratch"), ignore_errors=True)

A4, W, H = g.A4, g.A4[0], g.A4[1]
CREAM, FOREST, SAGE, MUSTARD, TERRA, COCOA = g.CREAM, g.FOREST, g.SAGE, g.MUSTARD, g.TERRA, g.COCOA
MINT, SKY, WHITE, GREY = g.MINT, g.SKY, g.WHITE, g.GREY
font, center_text, wrap = g.font, g.center_text, g.wrap

TEACHERS = [
    ("aulia.temantumbuh@gmail.com", "Bu Aulia", "Literasi awal",
     "Guru PAUD yang senang mengenalkan huruf dan kata lewat gambar dan permainan sederhana di rumah.", ["Literasi awal", "Huruf", "Membaca permulaan"]),
    ("bayu.temantumbuh@gmail.com", "Pak Bayu", "Matematika awal",
     "Mengajak si kecil berhitung, membandingkan dan mengenali pola dengan benda sehari-hari.", ["Berhitung", "Pola", "Logika awal"]),
    ("citra.temantumbuh@gmail.com", "Bu Citra", "Cerita dan karakter",
     "Menulis dan membacakan cerita bergambar tentang berani, berbagi dan peduli.", ["Cerita bergambar", "Karakter", "Bercerita"]),
    ("dimas.temantumbuh@gmail.com", "Pak Dimas", "Motorik halus dan seni",
     "Melatih tangan kecil lewat menggunting, mewarnai dan labirin.", ["Motorik halus", "Mewarnai", "Kreativitas"]),
    ("intan.temantumbuh@gmail.com", "Bu Intan", "Musik dan gerak",
     "Bernyanyi, bertepuk dan bergerak bersama untuk mengenal irama dan rutinitas.", ["Musik", "Irama", "Gerak dan lagu"]),
    ("nadia.temantumbuh@gmail.com", "Bu Nadia", "Sains dan alam sekitar",
     "Mengajak si kecil mengamati hewan, tumbuhan dan cuaca di sekitar rumah.", ["Sains anak", "Alam sekitar", "Pengamatan"]),
    ("reza.temantumbuh@gmail.com", "Pak Reza", "Bahasa Inggris anak",
     "Mengenalkan kata bahasa Inggris sehari-hari lewat warna, angka, tubuh dan cerita.", ["Bahasa Inggris", "Kosakata", "Cerita"]),
]
EMAIL = {t[1]: t[0] for t in TEACHERS}

# ------------------------------------------------------------------ small extra drawings


def fish(d, x, y, s, color="#F2B84B"):
    d.ellipse([x - 0.45 * s, y - 0.25 * s, x + 0.3 * s, y + 0.25 * s], fill=color)
    d.polygon([(x + 0.25 * s, y), (x + 0.55 * s, y - 0.25 * s), (x + 0.55 * s, y + 0.25 * s)], fill=color)
    d.ellipse([x - 0.3 * s, y - 0.08 * s, x - 0.2 * s, y + 0.02 * s], fill=COCOA)


def bird(d, x, y, s, color="#7FB3D5"):
    d.ellipse([x - 0.35 * s, y - 0.25 * s, x + 0.35 * s, y + 0.25 * s], fill=color)
    d.ellipse([x + 0.15 * s, y - 0.45 * s, x + 0.5 * s, y - 0.1 * s], fill=color)
    d.polygon([(x + 0.5 * s, y - 0.3 * s), (x + 0.68 * s, y - 0.25 * s), (x + 0.5 * s, y - 0.2 * s)], fill=MUSTARD)
    d.ellipse([x + 0.32 * s, y - 0.34 * s, x + 0.4 * s, y - 0.26 * s], fill=COCOA)


def ball(d, x, y, r, color="#7FB3D5"):
    d.ellipse([x - r, y - r, x + r, y + r], fill=color, outline="#3D7EA6", width=3)
    d.arc([x - r, y - r * 0.4, x + r, y + r * 0.4], 0, 180, fill=WHITE, width=max(3, int(r / 8)))


def butterfly(d, x, y, s, color=TERRA):
    for dx in (-1, 1):
        d.ellipse([x + dx * 0.05 * s - (0.4 * s if dx < 0 else 0), y - 0.4 * s, x + dx * 0.05 * s + (0.4 * s if dx > 0 else 0), y], fill=color)
        d.ellipse([x + dx * 0.05 * s - (0.3 * s if dx < 0 else 0), y - 0.05 * s, x + dx * 0.05 * s + (0.3 * s if dx > 0 else 0), y + 0.3 * s], fill=MUSTARD)
    d.rounded_rectangle([x - 0.05 * s, y - 0.4 * s, x + 0.05 * s, y + 0.3 * s], radius=int(0.05 * s), fill=COCOA)


def caterpillar(d, x, y, s):
    for i in range(5):
        cx = x - 0.8 * s + i * 0.36 * s
        d.ellipse([cx - 0.2 * s, y - 0.2 * s, cx + 0.2 * s, y + 0.2 * s], fill="#6DB56D" if i % 2 else "#8FCB7A")
    d.ellipse([x + 0.75 * s - 0.08 * s, y - 0.1 * s, x + 0.75 * s, y - 0.02 * s], fill=COCOA)


def egg(d, x, y, s):
    d.ellipse([x - 0.18 * s, y - 0.25 * s, x + 0.18 * s, y + 0.25 * s], fill="#F4F0EA", outline=GREY, width=3)


def cocoon(d, x, y, s):
    d.ellipse([x - 0.2 * s, y - 0.5 * s, x + 0.2 * s, y + 0.5 * s], fill="#B98B5E")
    for k in range(4):
        d.arc([x - 0.2 * s, y - 0.5 * s + k * 0.25 * s, x + 0.2 * s, y - 0.25 * s + k * 0.25 * s], 0, 180, fill="#8B5E3C", width=3)


def drum(d, x, y, s):
    d.rectangle([x - 0.4 * s, y - 0.2 * s, x + 0.4 * s, y + 0.3 * s], fill=TERRA)
    d.ellipse([x - 0.4 * s, y - 0.35 * s, x + 0.4 * s, y - 0.05 * s], fill=CREAM, outline=COCOA, width=3)
    d.line([(x - 0.5 * s, y - 0.7 * s), (x - 0.1 * s, y - 0.25 * s)], fill="#8B5E3C", width=6)
    d.line([(x + 0.5 * s, y - 0.7 * s), (x + 0.1 * s, y - 0.25 * s)], fill="#8B5E3C", width=6)


def bell(d, x, y, s):
    d.pieslice([x - 0.35 * s, y - 0.45 * s, x + 0.35 * s, y + 0.25 * s], 180, 360, fill=MUSTARD)
    d.rectangle([x - 0.35 * s, y - 0.1 * s, x + 0.35 * s, y + 0.2 * s], fill=MUSTARD)
    d.ellipse([x - 0.08 * s, y + 0.18 * s, x + 0.08 * s, y + 0.34 * s], fill="#E0A93A")


def guitar(d, x, y, s):
    d.ellipse([x - 0.35 * s, y - 0.1 * s, x + 0.35 * s, y + 0.5 * s], fill="#C8814E")
    d.ellipse([x - 0.25 * s, y - 0.4 * s, x + 0.25 * s, y + 0.05 * s], fill="#C8814E")
    d.ellipse([x - 0.1 * s, y + 0.05 * s, x + 0.1 * s, y + 0.25 * s], fill=COCOA)
    d.rectangle([x - 0.05 * s, y - 1.0 * s, x + 0.05 * s, y - 0.3 * s], fill="#8B5E3C")


def shaker(d, x, y, s):
    d.ellipse([x - 0.3 * s, y - 0.4 * s, x + 0.3 * s, y + 0.2 * s], fill=FOREST)
    d.rectangle([x - 0.07 * s, y + 0.15 * s, x + 0.07 * s, y + 0.6 * s], fill="#8B5E3C")
    for k in range(5):
        d.ellipse([x - 0.2 * s + k * 0.1 * s, y - 0.12 * s, x - 0.15 * s + k * 0.1 * s, y - 0.07 * s], fill=MUSTARD)


def leaf(d, x, y, s):
    d.ellipse([x - 0.35 * s, y - 0.15 * s, x + 0.35 * s, y + 0.15 * s], fill="#6DB56D")
    d.line([(x - 0.35 * s, y), (x + 0.35 * s, y)], fill=FOREST, width=3)


def cat(d, x, y, s, color="#F2B84B"):
    d.ellipse([x - 0.35 * s, y - 0.3 * s, x + 0.35 * s, y + 0.3 * s], fill=color)
    d.polygon([(x - 0.32 * s, y - 0.15 * s), (x - 0.25 * s, y - 0.5 * s), (x - 0.08 * s, y - 0.28 * s)], fill=color)
    d.polygon([(x + 0.32 * s, y - 0.15 * s), (x + 0.25 * s, y - 0.5 * s), (x + 0.08 * s, y - 0.28 * s)], fill=color)
    for dx in (-0.13, 0.13):
        d.ellipse([x + (dx - 0.04) * s, y - 0.08 * s, x + (dx + 0.04) * s, y], fill=COCOA)
    d.arc([x - 0.1 * s, y, x + 0.1 * s, y + 0.12 * s], 20, 160, fill=COCOA, width=3)


def nest(d, x, y, s):
    d.chord([x - 0.5 * s, y - 0.3 * s, x + 0.5 * s, y + 0.3 * s], 0, 180, fill="#B98B5E")
    for k in range(3):
        egg(d, x - 0.2 * s + k * 0.2 * s, y - 0.05 * s, 0.6 * s)


def pond(d, x, y, s):
    d.ellipse([x - 0.6 * s, y - 0.25 * s, x + 0.6 * s, y + 0.25 * s], fill="#7FB3D5")


def hole(d, x, y, s):
    d.chord([x - 0.5 * s, y - 0.4 * s, x + 0.5 * s, y + 0.4 * s], 180, 360, fill="#A8D5A2")
    d.ellipse([x - 0.25 * s, y - 0.25 * s, x + 0.25 * s, y + 0.1 * s], fill="#6B4A32")


def grey_cloud(d, x, y, s, color="#C9D6DF"):
    """A cloud that stays visible on white paper (the TT-042 cloud is white, for sky backgrounds)."""
    for dx, dy, r in [(-0.5, 0.1, 0.35), (0, -0.1, 0.45), (0.5, 0.1, 0.35)]:
        d.ellipse([x + (dx - r) * s, y + (dy - r) * s, x + (dx + r) * s, y + (dy + r) * s], fill=color)


def snake(d, x, y, s):
    pts = [(x - 0.7 * s + k * 0.07 * s, y + 0.18 * s * math.sin(k / 2.2)) for k in range(21)]
    d.line(pts, fill="#6DB56D", width=max(8, int(s * 0.16)), joint="curve")
    hx, hy = pts[-1]
    d.ellipse([hx - 0.14 * s, hy - 0.12 * s, hx + 0.14 * s, hy + 0.12 * s], fill="#5AA05A")
    d.ellipse([hx - 0.02 * s, hy - 0.07 * s, hx + 0.05 * s, hy], fill=COCOA)
    d.line([(hx + 0.14 * s, hy), (hx + 0.26 * s, hy + 0.02 * s)], fill=TERRA, width=4)


def cloud_rain(d, x, y, s):
    grey_cloud(d, x, y, s)
    for k in range(4):
        d.line([(x - 0.3 * s + k * 0.2 * s, y + 0.3 * s), (x - 0.35 * s + k * 0.2 * s, y + 0.5 * s)], fill="#7FB3D5", width=5)


# ------------------------------------------------------------------ page helpers


def row_box(d, y, h):
    d.rounded_rectangle([60, y, W - 60, y + h], radius=28, outline=GREY, width=3)


def outline_only(fn):
    """Draws a shape with white fill for colouring pages (the TT-042 shapes take a fill colour)."""
    return fn


def stamp_contoh(page):
    """Diagonal "CONTOH" ribbon: preview pages are visibly samples."""
    im = page.convert("RGBA")
    layer = Image.new("RGBA", im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    w, h = im.size
    f = font(int(min(w, h) * 0.16), "black")
    txt = Image.new("RGBA", (int(w * 1.4), int(min(w, h) * 0.26)), (0, 0, 0, 0))
    td = ImageDraw.Draw(txt)
    td.rectangle([0, 0, txt.width, txt.height], fill=(242, 204, 120, 150))
    center_text(td, (txt.width // 2, txt.height // 2), "CONTOH", f, (47, 118, 83, 220))
    txt = txt.rotate(30, expand=True)
    layer.paste(txt, ((w - txt.width) // 2, (h - txt.height) // 2), txt)
    return Image.alpha_composite(im, layer).convert("RGB")


def preview_end(size, title, pages_total, holds):
    w, h = size
    im = Image.new("RGB", size, CREAM)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([int(w * 0.06), int(h * 0.12), int(w * 0.94), int(h * 0.88)], radius=50, fill=SAGE)
    center_text(d, (w // 2, int(h * 0.22)), "Ini contoh materi", font(int(w * 0.06), "black"), FOREST)
    for i, line in enumerate(wrap(d, title, font(int(w * 0.045), "bold"), int(w * 0.8))):
        center_text(d, (w // 2, int(h * 0.31) + i * int(w * 0.055)), line, font(int(w * 0.045), "bold"), COCOA)
    y = int(h * 0.45)
    f = font(int(w * 0.032), "regular")
    for line in [f"Materi lengkap: {pages_total} halaman."] + holds:
        for part in wrap(d, line, f, int(w * 0.76)):
            d.text((int(w * 0.12), y), part, font=f, fill=COCOA)
            y += int(w * 0.045)
        y += int(w * 0.015)
    center_text(d, (w // 2, int(h * 0.82)), "Beli materi untuk membuka semua halaman · TemanTumbuh", font(int(w * 0.026), "regular"), FOREST)
    return im


def ws_cover(title, subtitle, art):
    return g.ws_cover(title, subtitle, art)


def cover_png(kind_label, title, art, bg):
    return g.cover(kind_label, title, art, bg)


# ------------------------------------------------------------------ Bu Aulia: early literacy


def aulia_vokal():
    vowels = [("A", "Apel", lambda d, x, y: g.apple(d, x, y, 60)), ("I", "Ikan", lambda d, x, y: fish(d, x, y, 150)),
              ("U", "Ular", lambda d, x, y: snake(d, x, y, 150)), ("E", "Ember", lambda d, x, y: [d.polygon([(x - 60, y - 60), (x + 60, y - 60), (x + 45, y + 60), (x - 45, y + 60)], fill="#7FB3D5")]),
              ("O", "Obor", lambda d, x, y: [d.rectangle([x - 12, y - 10, x + 12, y + 80], fill="#8B5E3C"), d.polygon([(x - 30, y - 10), (x, y - 90), (x + 30, y - 10)], fill="#F08A3C")])]
    pages = [ws_cover("Huruf Vokal A I U E O", "Lembar kerja · 3–5 tahun · Bu Aulia",
                      lambda d, x, y: [center_text(d, (x - 300 + i * 150, y), v, font(220, "black"), FOREST if i % 2 == 0 else TERRA) for i, v in enumerate("AIUEO")])]
    im, d = g.ws_page("Kenali Huruf Vokal", "Sebutkan nama gambarnya bersama si kecil. Huruf apa di depannya?")
    for row, (v, word, art) in enumerate(vowels):
        y = 290 + row * 275
        row_box(d, y, 250)
        art(d, 200, y + 125)
        center_text(d, (430, y + 125), v, font(150, "black"), FOREST)
        d.text((560, y + 80), word, font=font(80, "bold"), fill=COCOA)
    pages.append(im)
    for start in (0, 3):
        im, d = g.ws_page("Tebalkan Vokalnya", "Ikuti garis abu-abu dari titik hijau. Ucapkan bunyinya keras-keras.")
        for row, (v, word, art) in enumerate(vowels[start:start + 3] if start == 0 else vowels[3:] + vowels[:1]):
            y = 300 + row * 460
            row_box(d, y, 420)
            art(d, 170, y + 210)
            for k in range(4):
                cx = 400 + k * 200
                center_text(d, (cx, y + 210), v if k < 2 else v.lower(), font(200, "bold"), GREY)
                d.ellipse([cx - 70, y + 90, cx - 52, y + 108], fill=FOREST)
        pages.append(im)
    im, d = g.ws_page("Lingkari Huruf Vokal", "Bantu si kecil melingkari setiap huruf vokal di dalam kata.")
    for row, word in enumerate(["BOLA", "MEJA", "KUDA", "TOPI", "SAPI", "BUKU"]):
        y = 290 + row * 225
        row_box(d, y, 200)
        for i, ch in enumerate(word):
            center_text(d, (220 + i * 230, y + 100), ch, font(130, "black"), COCOA)
    pages.append(im)
    return pages, ["Mengenal 5 huruf vokal lewat gambar.", "Dua halaman menebalkan huruf besar dan kecil.", "Melingkari vokal di 6 kata pendek."]


def aulia_sukukata():
    syll = [["BA", "BI", "BU", "BE", "BO"], ["MA", "MI", "MU", "ME", "MO"], ["SA", "SI", "SU", "SE", "SO"], ["KA", "KI", "KU", "KE", "KO"]]
    pages = [ws_cover("Membaca Suku Kata BA BI BU", "Lembar kerja · 4–6 tahun · Bu Aulia",
                      lambda d, x, y: [d.rounded_rectangle([x - 380 + i * 260, y - 120, x - 160 + i * 260, y + 120], radius=40, fill=[MUSTARD, MINT, TERRA][i]) for i in range(3)]
                      + [center_text(d, (x - 270 + i * 260, y), s, font(130, "black"), FOREST) for i, s in enumerate(["BA", "BI", "BU"])])]
    for group in syll:
        im, d = g.ws_page(f"Suku Kata {group[0][0]}", "Baca pelan-pelan bersama: tunjuk kotaknya, ucapkan, lalu tebalkan.")
        for i, s in enumerate(group):
            y = 290 + i * 275
            row_box(d, y, 250)
            d.rounded_rectangle([90, y + 25, 380, y + 225], radius=30, fill=[MINT, SAGE, "#FBE3C0", SKY, "#F6D5C8"][i])
            center_text(d, (235, y + 125), s, font(120, "black"), FOREST)
            for k in range(3):
                center_text(d, (560 + k * 220, y + 125), s, font(110, "bold"), GREY)
        pages.append(im)
    im, d = g.ws_page("Gabungkan Jadi Kata", "Baca dua suku kata, lalu sambungkan jadi satu kata. Contoh: BO + LA = BOLA.")
    for row, (a, b) in enumerate([("BO", "LA"), ("MA", "TA"), ("SU", "SU"), ("KU", "DA"), ("BU", "KU")]):
        y = 290 + row * 275
        row_box(d, y, 250)
        center_text(d, (200, y + 125), a, font(110, "black"), FOREST)
        center_text(d, (330, y + 125), "+", font(90, "bold"), COCOA)
        center_text(d, (460, y + 125), b, font(110, "black"), TERRA)
        center_text(d, (600, y + 125), "=", font(90, "bold"), COCOA)
        d.line([(680, y + 190), (W - 100, y + 190)], fill=GREY, width=4)
    pages.append(im)
    return pages, ["20 suku kata dengan B, M, S dan K.", "Kotak warna untuk dibaca dan ditebalkan.", "Latihan menggabungkan suku kata menjadi kata."]


def aulia_hurufawal():
    items = [("B", "Bola", lambda d, x, y: ball(d, x, y, 70)), ("K", "Kucing", lambda d, x, y: cat(d, x, y, 170)), ("R", "Rumah", lambda d, x, y: g.house(d, x, y + 70, 140)),
             ("P", "Payung", lambda d, x, y: g.umbrella(d, x, y - 10, 150)), ("W", "Wortel", lambda d, x, y: g.carrot(d, x, y, 150)), ("B", "Burung", lambda d, x, y: bird(d, x, y, 160)),
             ("I", "Ikan", lambda d, x, y: fish(d, x, y, 170)), ("K", "Katak", lambda d, x, y: g.frog(d, x, y + 60, 170)), ("B", "Bunga", lambda d, x, y: g.flower(d, x, y + 70, 140))]
    pages = [ws_cover("Huruf Awal Benda", "Lembar kerja · 4–6 tahun · Bu Aulia",
                      lambda d, x, y: [ball(d, x - 260, y, 110), center_text(d, (x, y), "B", font(300, "black"), FOREST), cat(d, x + 270, y, 260)])]
    for start in (0, 5):
        chunk = items[start:start + 5] if start == 0 else items[5:] + items[:1]
        im, d = g.ws_page("Huruf Apa di Depannya?", "Sebutkan nama gambar, lalu tulis huruf pertamanya di kotak.")
        for row, (ch, word, art) in enumerate(chunk):
            y = 290 + row * 275
            row_box(d, y, 250)
            art(d, 220, y + 125)
            d.text((420, y + 85), word[0] + " _ _ _", font=font(70, "bold"), fill=GREY)
            d.rounded_rectangle([900, y + 30, 1120, y + 220], radius=24, outline=FOREST, width=4)
        pages.append(im)
    im, d = g.ws_page("Tarik Garis ke Huruf Awalnya", "Hubungkan gambar di kiri dengan huruf awal di kanan.")
    left = items[:5]
    letters = ["P", "B", "W", "K", "R"]
    for i, (ch, word, art) in enumerate(left):
        y = 330 + i * 270
        art(d, 220, y)
        d.ellipse([380, y - 14, 408, y + 14], fill=FOREST)
        d.ellipse([820, y - 14, 848, y + 14], fill=FOREST)
        d.rounded_rectangle([900, y - 90, 1120, y + 90], radius=30, fill=MINT)
        center_text(d, (1010, y), letters[i], font(120, "black"), FOREST)
    pages.append(im)
    return pages, ["9 gambar benda sehari-hari dan huruf awalnya.", "Menulis huruf awal di kotak.", "Menarik garis dari gambar ke huruf."]


def aulia_nama():
    pages = [ws_cover("Menulis Namaku Sendiri", "Lembar kerja · 4–6 tahun · Bu Aulia",
                      lambda d, x, y: [g.child(d, x - 200, y + 250, 420, TERRA), d.rounded_rectangle([x + 20, y - 120, x + 420, y + 40], radius=30, fill=CREAM, outline=FOREST, width=6),
                                       center_text(d, (x + 220, y - 40), "NAMA", font(90, "black"), FOREST)])]
    notes = [("Kartu Namaku", "Orang tua menulis nama si kecil di kotak atas dengan huruf besar. Si kecil menebalkannya."),
             ("Huruf Pertama Namaku", "Tulis huruf pertama nama si kecil, lalu ajak ia mengulanginya di garis."),
             ("Nama Keluargaku", "Tulis nama Ayah, Bunda dan kakak/adik. Si kecil menebalkan dan menghias."),
             ("Aku Bisa Menulis!", "Tulis nama sendiri tanpa contoh. Beri bintang setiap kali berhasil.")]
    for k, (title, note) in enumerate(notes):
        im, d = g.ws_page(title, note)
        for row in range(5 if k != 2 else 4):
            y = 300 + row * (275 if k != 2 else 340)
            h = 245 if k != 2 else 300
            row_box(d, y, h)
            if k == 2:
                g.child(d, 180, y + 270, 210, [FOREST, TERRA, MUSTARD, "#7FB3D5"][row])
            d.line([(330 if k == 2 else 100, y + h - 60), (W - 100, y + h - 60)], fill="#CDBFB2", width=4)
            d.line([(330 if k == 2 else 100, y + 60), (W - 100, y + 60)], fill="#EFE7DD", width=3)
            if k == 3:
                for s in range(3):
                    g.star(d, W - 300 + s * 80, y + 40, 26, WHITE, GREY)
        pages.append(im)
    return pages, ["Kartu nama untuk ditebalkan.", "Latihan huruf pertama nama.", "Menulis nama anggota keluarga.", "Halaman 'Aku Bisa Menulis!' dengan bintang."]


# ------------------------------------------------------------------ Pak Bayu: early maths


def bayu_banyak():
    kinds = [lambda d, x, y: g.apple(d, x, y, 32), lambda d, x, y: g.star(d, x, y, 36), lambda d, x, y: ball(d, x, y, 30),
             lambda d, x, y: fish(d, x, y, 80), lambda d, x, y: g.flower(d, x, y + 30, 70)]
    pairs = [(3, 5), (6, 2), (4, 4), (7, 3), (1, 5), (8, 6), (2, 2), (5, 9), (9, 4), (3, 7)]
    pages = [ws_cover("Lebih Banyak, Lebih Sedikit", "Lembar kerja · 3–6 tahun · Pak Bayu",
                      lambda d, x, y: [g.apple(d, x - 300 + i * 70, y - 120, 45) for i in range(5)] + [g.apple(d, x + 120 + i * 90, y + 140, 45, "#F2B84B") for i in range(2)])]
    for page in range(2):
        im, d = g.ws_page("Mana yang Lebih Banyak?", "Hitung kedua kelompok. Lingkari kelompok yang lebih banyak.")
        for row, (a, b) in enumerate(pairs[page * 5:page * 5 + 5]):
            y = 290 + row * 275
            row_box(d, y, 250)
            d.line([(W // 2, y + 20), (W // 2, y + 230)], fill=GREY, width=3)
            kind = kinds[(row + page) % len(kinds)]
            for side, n in ((0, a), (1, b)):
                for i in range(n):
                    kind(d, 120 + side * 560 + (i % 5) * 95, y + 80 + (i // 5) * 100)
        pages.append(im)
    im, d = g.ws_page("Sama Banyak", "Gambar benda di kotak kanan sampai jumlahnya sama dengan kotak kiri.")
    for row, n in enumerate([2, 4, 3, 5, 1]):
        y = 290 + row * 275
        row_box(d, y, 250)
        for i in range(n):
            kinds[row](d, 130 + i * 95, y + 125)
        d.rounded_rectangle([660, y + 20, W - 80, y + 230], radius=24, outline=FOREST, width=4)
    pages.append(im)
    im, d = g.ws_page("Urutkan dari Sedikit ke Banyak", "Tulis 1, 2, 3 di kotak kecil: 1 untuk yang paling sedikit.")
    for row in range(3):
        y = 300 + row * 460
        row_box(d, y, 420)
        for col, n in enumerate(random.Random(row).sample([1, 3, 5], 3)):
            for i in range(n):
                kinds[row + 1](d, 140 + col * 360 + (i % 3) * 90, y + 120 + (i // 3) * 100)
            d.rounded_rectangle([180 + col * 360, y + 300, 300 + col * 360, y + 400], radius=18, outline=FOREST, width=4)
    pages.append(im)
    return pages, ["10 pasang kelompok untuk dibandingkan.", "Menggambar sampai sama banyak.", "Mengurutkan dari sedikit ke banyak."]


def bayu_pola():
    shapes = {
        "M": lambda d, x, y: d.ellipse([x - 45, y - 45, x + 45, y + 45], fill=TERRA),
        "K": lambda d, x, y: d.rectangle([x - 42, y - 42, x + 42, y + 42], fill=MUSTARD),
        "S": lambda d, x, y: d.polygon([(x, y - 50), (x + 50, y + 40), (x - 50, y + 40)], fill=FOREST),
        "B": lambda d, x, y: g.star(d, x, y, 50, "#7FB3D5"),
    }
    patterns = ["MKMKMK", "SSMSSM", "MKSMKS", "BMBMBM", "KKSKKS", "SBSBSB", "MMKMMK", "BSKBSK", "KMKMKM", "SMBSMB"]
    pages = [ws_cover("Pola Berulang: Apa Selanjutnya?", "Lembar kerja · 4–6 tahun · Pak Bayu",
                      lambda d, x, y: [shapes["MKS"[i % 3]](d, x - 375 + i * 150, y) for i in range(5)] + [d.rounded_rectangle([x + 340, y - 70, x + 480, y + 70], radius=20, outline=FOREST, width=6)])]
    for page in range(2):
        im, d = g.ws_page("Lanjutkan Polanya", "Sebutkan polanya bersama ('bulat, kotak, bulat...'), lalu gambar bentuk berikutnya.")
        for row, p in enumerate(patterns[page * 5:page * 5 + 5]):
            y = 290 + row * 275
            row_box(d, y, 250)
            for i, ch in enumerate(p):
                shapes[ch](d, 140 + i * 145, y + 125)
            d.rounded_rectangle([1000, y + 45, 1150, y + 205], radius=20, outline=FOREST, width=4)
        pages.append(im)
    im, d = g.ws_page("Pola Warna", "Warnai lingkaran mengikuti pola: merah, kuning, merah, kuning...")
    for row in range(5):
        y = 290 + row * 275
        row_box(d, y, 250)
        for i in range(7):
            d.ellipse([110 + i * 150, y + 70, 220 + i * 150, y + 180], outline=COCOA, width=4, fill=[TERRA, MUSTARD][i % 2] if i < 2 else WHITE)
    pages.append(im)
    im, d = g.ws_page("Buat Polamu Sendiri", "Si kecil memilih dua bentuk dan menggambar polanya sendiri.")
    for row in range(4):
        y = 300 + row * 345
        row_box(d, y, 310)
        for i in range(6):
            d.rounded_rectangle([110 + i * 170, y + 80, 250 + i * 170, y + 230], radius=20, outline=GREY, width=3)
    pages.append(im)
    return pages, ["10 pola bentuk untuk dilanjutkan.", "Pola warna untuk diwarnai.", "Halaman membuat pola sendiri."]


def bayu_tambah():
    pages = [ws_cover("Menjumlah Sederhana 1–5", "Lembar kerja · 5–6 tahun · Pak Bayu",
                      lambda d, x, y: [g.apple(d, x - 300, y, 80), center_text(d, (x - 170, y), "+", font(160, "black"), COCOA), g.apple(d, x - 40, y, 80, "#F2B84B"),
                                       center_text(d, (x + 110, y), "=", font(160, "black"), COCOA), center_text(d, (x + 270, y), "2", font(220, "black"), FOREST)])]
    sums = [(1, 1), (2, 1), (1, 3), (2, 2), (3, 2), (1, 4), (2, 3), (4, 1), (3, 1), (2, 0)]
    art = [lambda d, x, y: g.apple(d, x, y, 34), lambda d, x, y: ball(d, x, y, 32), lambda d, x, y: g.star(d, x, y, 38)]
    for page in range(2):
        im, d = g.ws_page("Gabungkan dan Hitung", "Hitung gambar kiri dan kanan, lalu tulis jumlah semuanya.")
        for row, (a, b) in enumerate(sums[page * 5:page * 5 + 5]):
            y = 290 + row * 275
            row_box(d, y, 250)
            kind = art[(row + page) % 3]
            for i in range(a):
                kind(d, 120 + i * 85, y + 125)
            center_text(d, (480, y + 125), "+", font(90, "black"), COCOA)
            for i in range(b):
                kind(d, 570 + i * 85, y + 125)
            center_text(d, (900, y + 125), "=", font(90, "black"), COCOA)
            d.rounded_rectangle([980, y + 40, 1150, y + 210], radius=20, outline=FOREST, width=4)
        pages.append(im)
    im, d = g.ws_page("Jari Ajaib", "Pakai jari tangan untuk menjumlah. Tulis angkanya di kotak.")
    for row, (a, b) in enumerate([(1, 2), (3, 1), (2, 2), (4, 1), (2, 3)]):
        y = 290 + row * 275
        row_box(d, y, 250)
        center_text(d, (300, y + 125), f"{a} + {b} =", font(120, "black"), FOREST)
        d.rounded_rectangle([620, y + 40, 800, y + 210], radius=20, outline=FOREST, width=4)
    pages.append(im)
    return pages, ["10 soal menjumlah dengan gambar (hasil sampai 5).", "Latihan menjumlah dengan jari.", "Kotak jawaban besar untuk menulis angka."]


# ------------------------------------------------------------------ Bu Citra: picture stories


def story(title, by, cover_art, scenes):
    pages = [g.story_cover(title, by, cover_art)]
    for i, (text, draw) in enumerate(scenes, start=1):
        pages.append(g.story_page(draw, text, i))
    return pages


def citra_katak():
    scenes = [
        ("Di tepi kolam tinggal Toto, katak kecil yang takut melompat tinggi.", lambda im, d: [pond(d, 800, 820, 900), g.frog(d, 700, 800, 260), g.flower(d, 1300, 820, 180)]),
        ("Teman-temannya melompat dari daun ke daun. \"Ayo, Toto!\" seru mereka.", lambda im, d: [pond(d, 800, 820, 900), leaf(d, 500, 780, 260), leaf(d, 1000, 760, 260), g.frog(d, 1000, 740, 180), g.frog(d, 400, 840, 200)]),
        ("Toto menarik napas panjang. Satu, dua, tiga... hup!", lambda im, d: [pond(d, 800, 820, 900), g.frog(d, 800, 560, 260), [g.star(d, 600 + k * 200, 320, 30) for k in range(3)]]),
        ("Toto mendarat di daun teratai. Ternyata ia bisa!", lambda im, d: [pond(d, 800, 820, 900), leaf(d, 800, 790, 380), g.frog(d, 800, 770, 230), g.sun(d, 1350, 170, 90)]),
        ("Sejak itu Toto tahu: berani itu mencoba pelan-pelan. Kamu juga bisa!", lambda im, d: [pond(d, 800, 820, 900), g.frog(d, 600, 800, 220), g.frog(d, 1000, 800, 220), g.heart(d, 800, 450, 70, TERRA)]),
    ]
    pages = story("Toto Katak Pemberani", "Cerita bergambar · Bu Citra", lambda im, d: [pond(d, 800, 1000, 1100), g.frog(d, 800, 1000, 380), g.sun(d, 1350, 450, 90)], scenes)
    return pages, ["Cerita 5 halaman tentang keberanian mencoba.", "Pertanyaan diskusi: kapan kamu merasa takut?", "Cocok dibacakan sebelum tidur."]


def citra_payung():
    scenes = [
        ("Lala punya payung merah kesayangan. Hari ini langit mendung.", lambda im, d: [d.rectangle([0, 0, 1600, 600], fill="#C9D6DF"), g.cloud(d, 500, 200, 300), g.child(d, 700, 800, 300, MUSTARD), g.umbrella(d, 900, 470, 200, "#D9534F")]),
        ("Di jalan, Lala melihat kucing kecil kehujanan di bawah pohon.", lambda im, d: [d.rectangle([0, 0, 1600, 600], fill="#C9D6DF"), g.rain(d, 1600, 900), g.tree(d, 1200, 800, 420), cat(d, 1200, 760, 160)]),
        ("Lala berbagi payungnya. \"Ayo berteduh bersamaku,\" katanya.", lambda im, d: [g.rain(d, 1600, 900), g.child(d, 700, 800, 300, MUSTARD), g.umbrella(d, 780, 440, 320, "#D9534F"), cat(d, 880, 760, 150)]),
        ("Hujan berhenti. Pelangi muncul di langit!", lambda im, d: [[d.arc([300 - k * 30, 150 - k * 30, 1300 + k * 30, 1150 + k * 30], 180, 360, fill=c, width=30) for k, c in enumerate(["#D9534F", "#F08A3C", MUSTARD, "#6DB56D", "#7FB3D5"])], g.child(d, 700, 800, 300, MUSTARD), cat(d, 900, 760, 150)]),
        ("Berbagi membuat hati Lala hangat. Apa yang pernah kamu bagi hari ini?", lambda im, d: [g.child(d, 700, 800, 300, MUSTARD), cat(d, 900, 760, 150), g.heart(d, 800, 330, 80, TERRA)]),
    ]
    pages = story("Payung Merah Lala", "Cerita bergambar · Bu Citra", lambda im, d: [g.umbrella(d, 800, 650, 480, "#D9534F"), g.child(d, 800, 1100, 320, MUSTARD)], scenes)
    return pages, ["Cerita 5 halaman tentang berbagi dan peduli.", "Ilustrasi hujan dan pelangi.", "Pertanyaan diskusi di halaman terakhir."]


# ------------------------------------------------------------------ Pak Dimas: fine motor & art


def dimas_gunting():
    pages = [ws_cover("Latihan Menggunting", "Lembar kerja · 4–6 tahun · Pak Dimas · gunakan gunting anak",
                      lambda d, x, y: [g.dashed_line(d, [(x - 400, y - 100), (x + 400, y - 100)], FOREST, 12, 40, 26),
                                       g.dashed_line(d, [(x - 400 + i * 100, y + 100 + (60 if i % 2 else -60)) for i in range(9)], TERRA, 12, 40, 26)])]
    configs = [("Garis Lurus", "Gunting mengikuti garis putus-putus. Orang tua mendampingi.", lambda y, i: [(100, y), (W - 100, y)]),
               ("Garis Zig-zag", "Pelan-pelan saat berbelok di ujung zig-zag.", lambda y, i: [(100 + k * 130, y + (50 if k % 2 else -50)) for k in range(9)]),
               ("Garis Bergelombang", "Putar kertasnya pelan-pelan, bukan guntingnya.", lambda y, i: [(100 + k * 26, y + 50 * math.sin(k / 4)) for k in range(40)]),
               ("Gunting Bentuk", "Gunting lingkaran dan persegi, lalu tempel di buku.", None)]
    for title, note, path in configs:
        im, d = g.ws_page(title, note)
        if path:
            for i in range(5):
                y = 400 + i * 270
                g.dashed_line(d, path(y, i), COCOA, 8, 26, 18)
                d.text((70, y - 120), "✂", font=font(60, "regular"), fill=FOREST)
        else:
            for i in range(3):
                g.dashed_line(d, [(300 + 200 * math.cos(a / 20 * math.pi), 600 + i * 0 + 200 * math.sin(a / 20 * math.pi)) for a in range(41)], COCOA, 8, 26, 18) if i == 0 else None
            g.dashed_line(d, [(700, 400), (1100, 400), (1100, 800), (700, 800), (700, 400)], COCOA, 8, 26, 18)
            g.dashed_line(d, [(600, 1000), (900, 1500), (300, 1500), (600, 1000)], COCOA, 8, 26, 18)
        pages.append(im)
    return pages, ["4 halaman: garis lurus, zig-zag, bergelombang dan bentuk.", "Untuk gunting anak, selalu didampingi.", "Melatih koordinasi mata dan tangan."]


def dimas_warna():
    def outline_flower(d, x, y, s):
        d.line([(x, y), (x, y - s)], fill=COCOA, width=6)
        for k in range(6):
            a = k * math.pi / 3
            cx, cy = x + math.cos(a) * s * 0.28, y - s + math.sin(a) * s * 0.28
            d.ellipse([cx - s * 0.18, cy - s * 0.18, cx + s * 0.18, cy + s * 0.18], outline=COCOA, width=6, fill=WHITE)
        d.ellipse([x - s * 0.14, y - s - s * 0.14, x + s * 0.14, y - s + s * 0.14], outline=COCOA, width=6, fill=WHITE)

    def outline_butterfly(d, x, y, s):
        for dx in (-1, 1):
            d.ellipse([x + (-0.55 * s if dx < 0 else 0.05 * s), y - 0.45 * s, x + (-0.05 * s if dx < 0 else 0.55 * s), y + 0.05 * s], outline=COCOA, width=6, fill=WHITE)
            d.ellipse([x + (-0.42 * s if dx < 0 else 0.05 * s), y, x + (-0.05 * s if dx < 0 else 0.42 * s), y + 0.38 * s], outline=COCOA, width=6, fill=WHITE)
        d.rounded_rectangle([x - 0.05 * s, y - 0.45 * s, x + 0.05 * s, y + 0.38 * s], radius=10, outline=COCOA, width=6, fill=WHITE)

    def outline_sun(d, x, y, r):
        for k in range(12):
            a = k * math.pi / 6
            d.line([(x + math.cos(a) * r * 1.25, y + math.sin(a) * r * 1.25), (x + math.cos(a) * r * 1.6, y + math.sin(a) * r * 1.6)], fill=COCOA, width=6)
        d.ellipse([x - r, y - r, x + r, y + r], outline=COCOA, width=6, fill=WHITE)

    def outline_house(d, x, y, s):
        d.rectangle([x - 0.5 * s, y - 0.7 * s, x + 0.5 * s, y], outline=COCOA, width=6, fill=WHITE)
        d.polygon([(x - 0.62 * s, y - 0.7 * s), (x, y - 1.2 * s), (x + 0.62 * s, y - 0.7 * s)], outline=COCOA, fill=WHITE, width=6)
        d.rectangle([x - 0.12 * s, y - 0.38 * s, x + 0.12 * s, y], outline=COCOA, width=6)

    pages = [ws_cover("Mewarnai Kebun Ceria", "Lembar mewarnai · 3–6 tahun · Pak Dimas",
                      lambda d, x, y: [g.flower(d, x - 250, y + 200, 300), butterfly(d, x + 150, y - 100, 300), g.flower(d, x + 300, y + 220, 260, MUSTARD)])]
    for title, note, draw in [
        ("Bunga Besar", "Warnai kelopak dengan warna favorit si kecil.", lambda d: [outline_flower(d, W // 2, 1500, 900)]),
        ("Kupu-kupu", "Sayap kiri dan kanan bisa diwarnai sama (simetris).", lambda d: [outline_butterfly(d, W // 2, 850, 900)]),
        ("Matahari Pagi", "Kuning, oranye, atau warna lain? Bebas berkreasi!", lambda d: [outline_sun(d, W // 2, 900, 330)]),
        ("Rumahku", "Warnai rumah, lalu gambar keluargamu di sampingnya.", lambda d: [outline_house(d, W // 2, 1400, 800)]),
    ]:
        im, d = g.ws_page(title, note)
        draw(d)
        pages.append(im)
    return pages, ["4 gambar besar dengan garis tebal untuk diwarnai.", "Bunga, kupu-kupu, matahari dan rumah.", "Garis tebal memudahkan tangan kecil."]


def dimas_labirin():
    def maze(d, x0, y0, size, n, seed):
        rnd = random.Random(seed)
        cell = size // n
        walls = {(r, c): [True, True, True, True] for r in range(n) for c in range(n)}  # N E S W
        seen, stack = {(0, 0)}, [(0, 0)]
        while stack:
            r, c = stack[-1]
            nb = [(r + dr, c + dc, k, (k + 2) % 4) for dr, dc, k in ((-1, 0, 0), (0, 1, 1), (1, 0, 2), (0, -1, 3)) if 0 <= r + dr < n and 0 <= c + dc < n and (r + dr, c + dc) not in seen]
            if not nb:
                stack.pop()
                continue
            nr, nc, k, back = rnd.choice(nb)
            walls[(r, c)][k] = False
            walls[(nr, nc)][back] = False
            seen.add((nr, nc))
            stack.append((nr, nc))
        walls[(0, 0)][3] = False
        walls[(n - 1, n - 1)][1] = False
        for (r, c), w in walls.items():
            x, y = x0 + c * cell, y0 + r * cell
            if w[0]: d.line([(x, y), (x + cell, y)], fill=COCOA, width=8)
            if w[1]: d.line([(x + cell, y), (x + cell, y + cell)], fill=COCOA, width=8)
            if w[2]: d.line([(x, y + cell), (x + cell, y + cell)], fill=COCOA, width=8)
            if w[3]: d.line([(x, y), (x, y + cell)], fill=COCOA, width=8)
        return cell

    pages = [ws_cover("Labirin Kecil", "Lembar kerja · 4–6 tahun · Pak Dimas",
                      lambda d, x, y: [maze(d, x - 300, y - 300, 600, 5, 1), g.rabbit(d, x - 360, y - 180, 120), g.carrot(d, x + 360, y + 250, 140)])]
    for k, (title, n, start, goal) in enumerate([
        ("Bantu Kiki Menemukan Wortel", 4, lambda d, x, y: g.rabbit(d, x, y, 120), lambda d, x, y: g.carrot(d, x, y, 120)),
        ("Bantu Katak ke Kolam", 5, lambda d, x, y: g.frog(d, x, y, 140), lambda d, x, y: pond(d, x, y, 160)),
        ("Bantu Burung ke Sarangnya", 6, lambda d, x, y: bird(d, x, y, 130), lambda d, x, y: nest(d, x, y, 160)),
        ("Bantu Kucing Mengambil Bola", 7, lambda d, x, y: cat(d, x, y, 130), lambda d, x, y: ball(d, x, y, 55)),
    ]):
        im, d = g.ws_page(title, "Tarik garis dari kiri atas ke kanan bawah tanpa menabrak dinding.")
        size = 900
        cell = maze(d, (W - size) // 2, 420, size, n, 10 + k)
        start(d, (W - size) // 2 - 90, 420 + cell // 2 + 40)
        goal(d, (W + size) // 2 + 90, 420 + size - cell // 2 + 30)
        pages.append(im)
    return pages, ["4 labirin dari mudah (4x4) sampai lebih sulit (7x7).", "Tokoh: kelinci, katak, burung dan kucing.", "Melatih memegang pensil dan merencanakan jalan."]


# ------------------------------------------------------------------ Bu Intan: music


def intan_lirik():
    songs = [
        ("Pagi Cerah", ["Matahari bangun, aku pun bangun", "Cuci muka, gosok gigi", "Sarapan dulu, siap bermain", "Pagi cerah, hore hore!"], "Gerakan: rentangkan tangan saat 'bangun', gosok gigi pura-pura."),
        ("Tepuk Lima", ["Satu tepuk, dua tepuk", "Tiga empat lima tepuk", "Hentak kaki satu kali", "Lalu duduk diam lagi"], "Gerakan: tepuk sesuai hitungan, hentak, lalu duduk."),
        ("Aku Sayang Keluarga", ["Ayah sayang, Bunda sayang", "Kakak adik sayang juga", "Peluk erat semua", "Kita satu keluarga"], "Gerakan: peluk diri sendiri, lalu peluk orang tua."),
        ("Ayo Rapikan", ["Mainan, mainan, kembali ke rumah", "Buku ke rak, bola ke kotak", "Satu dua tiga, rapi semua", "Terima kasih, tanganku!"], "Nyanyikan saat membereskan mainan bersama."),
    ]
    pages = [ws_cover("Lirik Lagu dan Gerakannya", "Buku lagu · 3–6 tahun · Bu Intan · lirik asli TemanTumbuh",
                      lambda d, x, y: [g.child(d, x - 200, y + 250, 420, TERRA), drum(d, x + 250, y + 150, 300), [g.star(d, x - 350 + k * 250, y - 280, 40) for k in range(4)]])]
    for i, (title, lines, move) in enumerate(songs):
        im, d = g.ws_page(f"Lagu {i + 1}: {title}", "Nyanyikan dengan nada bebas atau nada lagu yang sudah dikenal si kecil.")
        y = 320
        for line in lines:
            d.rounded_rectangle([100, y, W - 100, y + 170], radius=30, fill=[MINT, "#FBE3C0", SAGE, SKY][i])
            d.text((150, y + 50), line, font=font(56, "bold"), fill=FOREST)
            y += 210
        d.rounded_rectangle([100, y + 40, W - 100, y + 280], radius=30, outline=TERRA, width=5)
        for k, part in enumerate(wrap(d, move, font(40, "regular"), W - 300)):
            d.text((150, y + 80 + k * 55), part, font=font(40, "regular"), fill=COCOA)
        pages.append(im)
    return pages, ["4 lagu pendek dengan lirik asli.", "Setiap lagu punya ide gerakan.", "Cocok untuk rutinitas pagi dan beres-beres."]


def intan_alatmusik():
    inst = [("Gendang", drum), ("Lonceng", bell), ("Gitar", guitar), ("Marakas", shaker)]
    pages = [ws_cover("Mengenal Alat Musik", "Lembar kerja · 3–6 tahun · Bu Intan",
                      lambda d, x, y: [drum(d, x - 280, y + 100, 300), bell(d, x, y - 120, 280), guitar(d, x + 290, y + 120, 300)])]
    im, d = g.ws_page("Nama Alat Musik", "Tunjuk gambarnya, sebutkan namanya, lalu tirukan bunyinya.")
    for row, (name, fn) in enumerate(inst):
        y = 300 + row * 340
        row_box(d, y, 310)
        fn(d, 240, y + 170, 240)
        d.text((460, y + 110), name, font=font(80, "black"), fill=FOREST)
    pages.append(im)
    im, d = g.ws_page("Dipukul, Digoyang, atau Dipetik?", "Hubungkan alat musik dengan cara memainkannya.")
    for row, (name, fn) in enumerate(inst):
        y = 380 + row * 330
        fn(d, 220, y, 220)
        d.ellipse([380, y - 14, 408, y + 14], fill=FOREST)
        d.ellipse([800, y - 14, 828, y + 14], fill=FOREST)
        d.rounded_rectangle([880, y - 80, 1160, y + 80], radius=30, fill=MINT)
        center_text(d, (1020, y), ["digoyang", "dipukul", "dipetik", "dipukul"][row], font(50, "bold"), FOREST)
    pages.append(im)
    im, d = g.ws_page("Buat Marakas Sendiri", "Botol plastik kecil + beras + selotip. Hias dengan stiker, lalu goyangkan!")
    for k, step in enumerate(["Siapkan botol bersih dan kering.", "Isi beras atau kacang hijau sedikit saja.", "Tutup rapat dan lilit selotip (orang tua).", "Hias botolnya, lalu goyangkan mengikuti lagu."]):
        y = 300 + k * 340
        row_box(d, y, 310)
        center_text(d, (170, y + 155), str(k + 1), font(120, "black"), TERRA)
        for i, part in enumerate(wrap(d, step, font(48, "bold"), W - 450)):
            d.text((300, y + 100 + i * 60), part, font=font(48, "bold"), fill=COCOA)
    pages.append(im)
    im, d = g.ws_page("Warnai Alat Musikmu", "Warnai gendang dan marakas sesuka hati.")
    d.rectangle([250, 700, 750, 1000], outline=COCOA, width=8)
    d.ellipse([250, 600, 750, 800], outline=COCOA, width=8, fill=WHITE)
    d.ellipse([820, 600, 1100, 950], outline=COCOA, width=8)
    d.rectangle([930, 950, 990, 1300], outline=COCOA, width=8)
    pages.append(im)
    return pages, ["Mengenal 4 alat musik dan bunyinya.", "Mencocokkan cara memainkan.", "Panduan membuat marakas dari botol."]


def intan_irama():
    sym = {"T": ("tepuk", TERRA), "H": ("hentak", FOREST), "D": ("diam", GREY)}
    rows = ["TTTT", "THTH", "TTHD", "HHTT", "TDTD", "THHT", "TTTH", "HDHD", "TTDD", "THTD"]
    pages = [ws_cover("Kartu Irama: Tepuk dan Hentak", "Kartu permainan · 4–6 tahun · Bu Intan",
                      lambda d, x, y: [d.ellipse([x - 360 + i * 190, y - 70, x - 220 + i * 190, y + 70], fill=[TERRA, FOREST, TERRA, GREY][i]) for i in range(4)])]
    im, d = g.ws_page("Cara Bermain", "Baca simbol dari kiri ke kanan, satu ketukan setiap simbol.")
    for k, (key, (word, color)) in enumerate(sym.items()):
        y = 320 + k * 380
        row_box(d, y, 340)
        d.ellipse([120, y + 70, 320, y + 270], fill=color)
        d.text((380, y + 120), f"{word.upper()}", font=font(90, "black"), fill=COCOA)
    pages.append(im)
    for page in range(2):
        im, d = g.ws_page(f"Kartu Irama {page + 1}", "Ketuk pelan dulu, lalu makin cepat. Bergantian dengan si kecil!")
        for row, pattern in enumerate(rows[page * 5:page * 5 + 5]):
            y = 290 + row * 275
            row_box(d, y, 250)
            for i, ch in enumerate(pattern):
                d.ellipse([140 + i * 250, y + 45, 300 + i * 250, y + 205], fill=sym[ch][1])
        pages.append(im)
    return pages, ["Penjelasan simbol tepuk, hentak dan diam.", "10 kartu irama dari mudah ke sulit.", "Permainan bergantian orang tua dan anak."]


# ------------------------------------------------------------------ Bu Nadia: science & nature


def nadia_kupu():
    stages = [("Telur", lambda d, x, y: [leaf(d, x, y + 40, 300), egg(d, x - 40, y, 120), egg(d, x + 40, y, 120)]),
              ("Ulat", lambda d, x, y: [leaf(d, x, y + 40, 300), caterpillar(d, x, y - 10, 120)]),
              ("Kepompong", lambda d, x, y: [d.line([(x - 120, y - 120), (x + 120, y - 120)], fill="#8B5E3C", width=10), cocoon(d, x, y, 180)]),
              ("Kupu-kupu", lambda d, x, y: butterfly(d, x, y, 260))]
    pages = [ws_cover("Siklus Hidup Kupu-kupu", "Lembar kerja sains · 4–6 tahun · Bu Nadia",
                      lambda d, x, y: [butterfly(d, x + 150, y - 150, 360), caterpillar(d, x - 150, y + 200, 160), leaf(d, x - 150, y + 260, 400)])]
    im, d = g.ws_page("Dari Telur Menjadi Kupu-kupu", "Bacakan urutannya: telur → ulat → kepompong → kupu-kupu.")
    for i, (name, fn) in enumerate(stages):
        x, y = (330 if i % 2 == 0 else 910), (620 if i < 2 else 1250)
        d.rounded_rectangle([x - 260, y - 300, x + 260, y + 260], radius=40, fill=[CREAM, MINT, "#FBE3C0", SKY][i])
        fn(d, x, y - 40)
        center_text(d, (x, y + 190), f"{i + 1}. {name}", font(56, "black"), FOREST)
    pages.append(im)
    im, d = g.ws_page("Urutkan Gambarnya", "Tulis angka 1 sampai 4 di kotak sesuai urutan siklusnya.")
    for k, i in enumerate([2, 0, 3, 1]):
        x, y = (330 if k % 2 == 0 else 910), (620 if k < 2 else 1250)
        d.rounded_rectangle([x - 260, y - 300, x + 260, y + 260], radius=40, outline=GREY, width=4)
        stages[i][1](d, x, y - 40)
        d.rounded_rectangle([x - 60, y + 130, x + 60, y + 240], radius=18, outline=FOREST, width=5)
    pages.append(im)
    im, d = g.ws_page("Apa yang Dimakan Ulat?", "Lingkari makanan ulat. (Jawaban: daun!)")
    for k, fn in enumerate([lambda d, x, y: leaf(d, x, y, 260), lambda d, x, y: ball(d, x, y, 90), lambda d, x, y: g.apple(d, x, y, 90), lambda d, x, y: fish(d, x, y, 220)]):
        x, y = (330 if k % 2 == 0 else 910), (650 if k < 2 else 1250)
        d.ellipse([x - 230, y - 230, x + 230, y + 230], outline=GREY, width=4)
        fn(d, x, y)
    pages.append(im)
    im, d = g.ws_page("Gambar Kupu-kupumu", "Kupu-kupu punya sayap yang sama di kiri dan kanan. Gambar dan warnai!")
    d.rounded_rectangle([W // 2 - 20, 500, W // 2 + 20, 1300], radius=20, fill=COCOA)
    d.line([(W // 2, 300), (W // 2, 1550)], fill=GREY, width=3)
    pages.append(im)
    return pages, ["4 tahap siklus hidup dengan gambar besar.", "Latihan mengurutkan tahap.", "Menggambar kupu-kupu yang simetris."]


def nadia_tumbuhan():
    pages = [ws_cover("Bagian-bagian Tumbuhan", "Lembar kerja sains · 4–6 tahun · Bu Nadia",
                      lambda d, x, y: [g.flower(d, x - 200, y + 300, 500), g.tree(d, x + 250, y + 300, 500)])]
    im, d = g.ws_page("Kenali Bagian Tumbuhan", "Tunjuk setiap bagian bersama: bunga, daun, batang, akar.")
    x = W // 2
    d.rectangle([0, 1250, W, 1650], fill="#D9C2A5")
    for k in range(6):
        d.line([(x, 1260), (x - 200 + k * 80, 1500 + (k % 2) * 60)], fill="#8B5E3C", width=8)
    d.line([(x, 1260), (x, 600)], fill=FOREST, width=18)
    leaf(d, x - 150, 950, 260)
    leaf(d, x + 150, 850, 260)
    g.flower(d, x, 700, 300)
    for (lx, ly, tx, label) in [(x + 120, 480, 900, "bunga"), (x + 260, 850, 900, "daun"), (x + 20, 1100, 900, "batang"), (x + 160, 1450, 900, "akar")]:
        d.line([(lx, ly), (tx, ly)], fill=COCOA, width=4)
        d.text((tx + 20, ly - 35), label, font=font(56, "bold"), fill=FOREST)
    pages.append(im)
    im, d = g.ws_page("Yang Dibutuhkan Tumbuhan", "Lingkari yang dibutuhkan tumbuhan agar tumbuh: air, cahaya matahari, tanah.")
    for k, (fn, lbl) in enumerate([(lambda d, x, y: g.sun(d, x, y, 110), "matahari"), (lambda d, x, y: cloud_rain(d, x, y, 300), "air"), (lambda d, x, y: ball(d, x, y, 100), "bola"),
                                   (lambda d, x, y: d.chord([x - 200, y - 100, x + 200, y + 150], 0, 180, fill="#8B5E3C"), "tanah"), (lambda d, x, y: cat(d, x, y, 220), "kucing"), (lambda d, x, y: g.carrot(d, x, y, 200), "wortel")]):
        x, y = 260 + (k % 3) * 360, 650 + (k // 3) * 560
        d.ellipse([x - 170, y - 200, x + 170, y + 140], outline=GREY, width=4)
        fn(d, x, y - 30)
        center_text(d, (x, y + 200), lbl, font(48, "bold"), COCOA)
    pages.append(im)
    im, d = g.ws_page("Catatan Menanam Kacang Hijau", "Tanam kacang hijau di kapas basah. Gambar perubahannya setiap hari.")
    for k in range(4):
        x, y = (330 if k % 2 == 0 else 910), (650 if k < 2 else 1260)
        d.rounded_rectangle([x - 260, y - 280, x + 260, y + 260], radius=30, outline=GREY, width=4)
        d.text((x - 230, y - 260), f"Hari ke-{[1, 3, 5, 7][k]}", font=font(46, "bold"), fill=FOREST)
    pages.append(im)
    return pages, ["Gambar besar bagian tumbuhan dengan label.", "Apa yang dibutuhkan tumbuhan.", "Catatan percobaan menanam kacang hijau 7 hari."]


def nadia_cuaca():
    weather = [("Cerah", lambda d, x, y: g.sun(d, x, y, 70)), ("Berawan", lambda d, x, y: grey_cloud(d, x, y, 220)), ("Hujan", lambda d, x, y: cloud_rain(d, x, y - 30, 220)),
               ("Berangin", lambda d, x, y: [d.arc([x - 100 + k * 10, y - 60 + k * 40, x + 100, y + k * 40], 200, 360, fill="#7FB3D5", width=8) for k in range(3)])]
    pages = [ws_cover("Cuaca Hari Ini", "Lembar kerja sains · 3–6 tahun · Bu Nadia",
                      lambda d, x, y: [g.sun(d, x - 220, y - 120, 140), cloud_rain(d, x + 200, y + 80, 380)])]
    im, d = g.ws_page("Macam-macam Cuaca", "Lihat ke luar jendela bersama. Cuaca hari ini seperti apa?")
    for row, (name, fn) in enumerate(weather):
        y = 300 + row * 340
        row_box(d, y, 310)
        fn(d, 240, y + 155)
        d.text((460, y + 110), name, font=font(80, "black"), fill=FOREST)
    pages.append(im)
    im, d = g.ws_page("Kalender Cuacaku", "Setiap hari, gambar atau tempel simbol cuaca di kotaknya.")
    days = ["Senin", "Selasa", "Rabu", "Kamis", "Jumat", "Sabtu", "Minggu"]
    for k, day in enumerate(days):
        x, y = 100 + (k % 3) * 360, 300 + (k // 3) * 440
        d.rounded_rectangle([x, y, x + 320, y + 400], radius=26, outline=GREY, width=4)
        center_text(d, (x + 160, y + 50), day, font(44, "bold"), FOREST)
    pages.append(im)
    im, d = g.ws_page("Pakai Apa Hari Ini?", "Hubungkan cuaca dengan benda yang cocok dipakai.")
    pairs = [(weather[0][1], lambda d, x, y: [d.chord([x - 120, y - 50, x + 120, y + 40], 180, 360, fill=MUSTARD), d.rectangle([x - 160, y - 10, x + 160, y + 10], fill=MUSTARD)]),
             (weather[2][1], lambda d, x, y: g.umbrella(d, x, y - 30, 220, TERRA)),
             (weather[3][1], lambda d, x, y: d.rounded_rectangle([x - 110, y - 90, x + 110, y + 110], radius=30, fill="#7FB3D5"))]
    for k, (wf, _) in enumerate(pairs):
        y = 450 + k * 420
        wf(d, 230, y)
        d.ellipse([420, y - 14, 448, y + 14], fill=FOREST)
        d.ellipse([780, y - 14, 808, y + 14], fill=FOREST)
        pairs[[1, 2, 0][k]][1](d, 1000, y)
    pages.append(im)
    return pages, ["Mengenal 4 macam cuaca.", "Kalender cuaca 7 hari.", "Mencocokkan cuaca dengan pakaian dan benda."]


def nadia_hewan():
    animals = [("Burung", lambda d, x, y: bird(d, x, y, 180), "Sarang", lambda d, x, y: nest(d, x, y, 220)),
               ("Ikan", lambda d, x, y: fish(d, x, y, 200), "Air", lambda d, x, y: pond(d, x, y, 260)),
               ("Kelinci", lambda d, x, y: g.rabbit(d, x, y + 80, 150), "Lubang tanah", lambda d, x, y: hole(d, x, y + 40, 240)),
               ("Katak", lambda d, x, y: g.frog(d, x, y + 60, 190), "Kolam", lambda d, x, y: [pond(d, x, y, 260), leaf(d, x + 40, y - 10, 120)]),
               ("Kucing", lambda d, x, y: cat(d, x, y, 190), "Rumah", lambda d, x, y: g.house(d, x, y + 90, 180))]
    pages = [ws_cover("Hewan dan Rumahnya", "Lembar kerja sains · 3–6 tahun · Bu Nadia",
                      lambda d, x, y: [nest(d, x - 220, y + 120, 360), bird(d, x - 220, y - 100, 280), fish(d, x + 240, y + 40, 360)])]
    im, d = g.ws_page("Di Mana Mereka Tinggal?", "Tarik garis dari hewan ke rumahnya.")
    order = [2, 0, 4, 1, 3]
    for row, (name, fn, home, hfn) in enumerate(animals):
        y = 360 + row * 275
        fn(d, 220, y)
        d.ellipse([400, y - 14, 428, y + 14], fill=FOREST)
        d.ellipse([780, y - 14, 808, y + 14], fill=FOREST)
        animals[order[row]][3](d, 1000, y)
    pages.append(im)
    for start in (0, 3):
        im, d = g.ws_page("Kenali Rumah Hewan", "Bacakan: hewan ini tinggal di... Ajak si kecil menebak dulu!")
        for row, (name, fn, home, hfn) in enumerate(animals[start:start + 3] if start == 0 else animals[3:]):
            y = 320 + row * 460
            row_box(d, y, 420)
            fn(d, 230, y + 210)
            center_text(d, (W // 2, y + 210), "→", font(110, "black"), COCOA)
            hfn(d, 950, y + 200)
            d.text((120, y + 340), f"{name} tinggal di {home.lower()}.", font=font(44, "bold"), fill=FOREST)
        pages.append(im)
    return pages, ["5 hewan dan tempat tinggalnya.", "Menarik garis hewan ke rumahnya.", "Kalimat pendek untuk dibacakan."]


# ------------------------------------------------------------------ Pak Reza: English


def reza_colours():
    colours = [("red", "merah", "#D9534F", lambda d, x, y, c: g.apple(d, x, y, 70, c)), ("yellow", "kuning", "#F2C94C", lambda d, x, y, c: g.sun(d, x, y, 60)),
               ("green", "hijau", "#6DB56D", lambda d, x, y, c: leaf(d, x, y, 190)), ("blue", "biru", "#5B9BD5", lambda d, x, y, c: ball(d, x, y, 70, c)),
               ("orange", "oranye", "#F08A3C", lambda d, x, y, c: g.carrot(d, x, y, 150)), ("purple", "ungu", "#9B72CF", lambda d, x, y, c: g.flower(d, x, y + 70, 140, c))]
    pages = [ws_cover("English Colours", "Worksheet · 4–6 tahun · Pak Reza",
                      lambda d, x, y: [d.ellipse([x - 400 + i * 135, y - 60, x - 290 + i * 135, y + 50], fill=c[2]) for i, c in enumerate(colours)])]
    for start in (0, 3):
        im, d = g.ws_page("What Colour Is It?", "Say the colour in English together. Then trace the word.")
        for row, (en, idn, c, fn) in enumerate(colours[start:start + 3]):
            y = 320 + row * 460
            row_box(d, y, 420)
            fn(d, 220, y + 210, c)
            d.text((430, y + 80), en, font=font(120, "black"), fill=c)
            d.text((430, y + 230), en, font=font(110, "bold"), fill=GREY)
            d.text((W - 340, y + 330), f"({idn})", font=font(40, "regular"), fill=COCOA)
        pages.append(im)
    im, d = g.ws_page("Colour by Word", "Colour each balloon: red, yellow, green, blue, orange, purple.")
    for k, (en, idn, c, fn) in enumerate(colours):
        x, y = 230 + (k % 3) * 390, 620 + (k // 3) * 620
        d.ellipse([x - 140, y - 200, x + 140, y + 120], outline=COCOA, width=6, fill=WHITE)
        d.line([(x, y + 120), (x, y + 330)], fill=COCOA, width=4)
        center_text(d, (x, y - 40), en, font(56, "bold"), COCOA)
    pages.append(im)
    return pages, ["6 warna dalam bahasa Inggris dengan gambar.", "Menebalkan kata warna.", "Mewarnai balon sesuai kata."]


def reza_numbers():
    words = ["one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"]
    pages = [ws_cover("English Numbers 1–10", "Worksheet · 4–6 tahun · Pak Reza",
                      lambda d, x, y: [center_text(d, (x - 250, y), "1", font(260, "black"), FOREST), center_text(d, (x + 50, y), "2", font(260, "black"), TERRA), center_text(d, (x + 330, y), "3", font(260, "black"), "#5B9BD5")])]
    for start in (0, 5):
        im, d = g.ws_page("Count and Say", "Count the stars, say the number in English, then trace the word.")
        for row, w in enumerate(words[start:start + 5]):
            n = start + row + 1
            y = 290 + row * 275
            row_box(d, y, 250)
            center_text(d, (160, y + 125), str(n), font(130, "black"), FOREST)
            for i in range(n):
                g.star(d, 300 + (i % 5) * 70, y + 80 + (i // 5) * 90, 30)
            d.text((700, y + 70), w, font=font(100, "bold"), fill=GREY)
        pages.append(im)
    im, d = g.ws_page("Match the Number", "Draw a line from the number to its English word.")
    left, right = [3, 7, 1, 5, 9], ["one", "five", "nine", "three", "seven"]
    for row in range(5):
        y = 360 + row * 260
        center_text(d, (230, y), str(left[row]), font(130, "black"), FOREST)
        d.ellipse([380, y - 14, 408, y + 14], fill=FOREST)
        d.ellipse([760, y - 14, 788, y + 14], fill=FOREST)
        d.text((840, y - 55), right[row], font=font(90, "bold"), fill=COCOA)
    pages.append(im)
    return pages, ["Angka 1–10 dengan kata bahasa Inggris.", "Menghitung bintang dan menebalkan kata.", "Mencocokkan angka dengan katanya."]


def reza_body():
    parts = [("head", "kepala"), ("eyes", "mata"), ("nose", "hidung"), ("mouth", "mulut"), ("hands", "tangan"), ("feet", "kaki")]
    pages = [ws_cover("My Body Parts", "Worksheet · 3–6 tahun · Pak Reza", lambda d, x, y: g.child(d, x, y + 500, 700, FOREST))]
    im, d = g.ws_page("This Is My Body", "Point and say: head, eyes, nose, mouth, hands, feet.")
    g.child(d, 400, 1600, 900, FOREST)
    for k, (en, idn) in enumerate(parts):
        y = 350 + k * 200
        d.rounded_rectangle([760, y, W - 80, y + 150], radius=30, fill=[MINT, "#FBE3C0", SKY, SAGE, "#F6D5C8", CREAM][k])
        d.text((800, y + 30), en, font=font(64, "black"), fill=FOREST)
        d.text((800, y + 100), idn, font=font(32, "regular"), fill=COCOA)
    pages.append(im)
    im, d = g.ws_page("Trace the Words", "Trace each word. Then touch that part of your body!")
    for row, (en, idn) in enumerate(parts[:5]):
        y = 290 + row * 275
        row_box(d, y, 250)
        d.text((100, y + 60), en, font=font(110, "bold"), fill=GREY)
        d.text((W - 360, y + 170), f"({idn})", font=font(40, "regular"), fill=COCOA)
    pages.append(im)
    im, d = g.ws_page("Simon Says", "Play together: 'Simon says touch your nose!' Tick the parts you touched.")
    for row, cmd in enumerate(["touch your head", "close your eyes", "touch your nose", "open your mouth", "clap your hands", "stamp your feet"]):
        y = 300 + row * 225
        row_box(d, y, 200)
        d.text((120, y + 60), "Simon says " + cmd, font=font(58, "bold"), fill=FOREST)
        d.rounded_rectangle([W - 230, y + 45, W - 120, y + 155], radius=16, outline=FOREST, width=5)
    pages.append(im)
    return pages, ["6 bagian tubuh dalam bahasa Inggris.", "Menebalkan kata.", "Permainan 'Simon Says' untuk dimainkan bersama."]


def reza_story():
    scenes = [
        ("Good morning, Dodi! The sun is up. \"Good morning, sun!\"", lambda im, d: [g.sun(d, 1300, 180, 100), g.house(d, 500, 820, 380), g.child(d, 1000, 800, 300)]),
        ("Dodi washes his face. Splash, splash! \"I am clean!\"", lambda im, d: [g.child(d, 700, 800, 300), pond(d, 1000, 720, 260), g.sun(d, 1350, 170, 80)]),
        ("Dodi eats breakfast: an apple and a banana. Yum!", lambda im, d: [g.child(d, 600, 800, 300), g.apple(d, 1000, 650, 70), d.chord([1100, 600, 1350, 760], 0, 180, fill="#F2C94C")]),
        ("Dodi says goodbye to Mum. \"Bye, Mum! See you later!\"", lambda im, d: [g.child(d, 600, 800, 300), g.child(d, 1000, 800, 380, TERRA, "#6B4A32"), g.heart(d, 800, 300, 60, TERRA)]),
        ("Now it's your turn. Say: \"Good morning!\" to someone today.", lambda im, d: [g.child(d, 800, 800, 320), [g.star(d, 400 + k * 400, 250, 40) for k in range(3)]]),
    ]
    pages = story("Good Morning, Dodi!", "Picture story in easy English · Pak Reza", lambda im, d: [g.sun(d, 1250, 500, 120), g.child(d, 700, 1100, 420)], scenes)
    return pages, ["Cerita 5 halaman dalam bahasa Inggris sederhana.", "Kalimat sehari-hari: good morning, goodbye.", "Terjemahan bisa dibacakan orang tua."]


# ------------------------------------------------------------------ manifest

NEW = [
    # slug, builder, category, type, title, description, price, sub, teacher, cover art, cover bg
    ("lk-vokal", aulia_vokal, "Lembar Kerja", "WORKSHEET", "Huruf Vokal A I U E O",
     "5 halaman untuk mengenal huruf vokal lewat gambar, menebalkan huruf besar dan kecil, lalu melingkari vokal di kata pendek. Untuk 3–5 tahun.",
     15000, True, "Bu Aulia", lambda d: [center_text(d, (160 + i * 120, 220), v, font(150, "black"), FOREST if i % 2 == 0 else TERRA) for i, v in enumerate("AIUEO")], MINT),
    ("lk-sukukata", aulia_sukukata, "Lembar Kerja", "WORKSHEET", "Membaca Suku Kata BA BI BU",
     "6 halaman: 20 suku kata (B, M, S, K) dalam kotak warna untuk dibaca dan ditebalkan, lalu latihan menggabungkan suku kata menjadi kata.",
     19000, True, "Bu Aulia", lambda d: [center_text(d, (210 + i * 190, 220), s, font(110, "black"), [FOREST, TERRA, FOREST][i]) for i, s in enumerate(["BA", "BI", "BU"])], "#FBE3C0"),
    ("lk-hurufawal", aulia_hurufawal, "Lembar Kerja", "WORKSHEET", "Huruf Awal Benda",
     "4 halaman: sebutkan nama benda, tulis huruf pertamanya, lalu tarik garis dari gambar ke huruf awalnya. Untuk 4–6 tahun.",
     16000, False, "Bu Aulia", lambda d: [ball(d, 240, 230, 80), center_text(d, (420, 220), "B", font(200, "black"), FOREST), cat(d, 600, 240, 200)], SKY),
    ("lk-nama", aulia_nama, "Lembar Kerja", "WORKSHEET", "Menulis Namaku Sendiri",
     "5 halaman: kartu nama untuk ditebalkan, huruf pertama nama, nama anggota keluarga, dan halaman 'Aku Bisa Menulis!'. Orang tua menulis contohnya.",
     14000, False, "Bu Aulia", lambda d: [g.child(d, 260, 390, 300, TERRA), d.rounded_rectangle([400, 150, 700, 280], radius=26, fill=CREAM, outline=FOREST, width=5), center_text(d, (550, 215), "NAMA", font(64, "black"), FOREST)], SAGE),
    ("lk-banyak", bayu_banyak, "Lembar Kerja", "WORKSHEET", "Lebih Banyak, Lebih Sedikit",
     "5 halaman membandingkan jumlah: lingkari kelompok yang lebih banyak, gambar sampai sama banyak, dan urutkan dari sedikit ke banyak.",
     15000, True, "Pak Bayu", lambda d: [g.apple(d, 150 + i * 80, 170, 34) for i in range(5)] + [g.apple(d, 480 + i * 90, 300, 34, "#F2B84B") for i in range(2)], "#FBE3C0"),
    ("lk-pola", bayu_pola, "Lembar Kerja", "WORKSHEET", "Pola Berulang: Apa Selanjutnya?",
     "5 halaman: 10 pola bentuk untuk dilanjutkan, pola warna untuk diwarnai, dan halaman membuat pola sendiri. Melatih logika awal.",
     17000, True, "Pak Bayu", lambda d: [d.ellipse([120, 170, 220, 270], fill=TERRA), d.rectangle([270, 170, 370, 270], fill=MUSTARD), d.polygon([(470, 165), (525, 270), (415, 270)], fill=FOREST), d.ellipse([570, 170, 670, 270], outline=FOREST, width=6)], MINT),
    ("lk-tambah", bayu_tambah, "Lembar Kerja", "WORKSHEET", "Menjumlah Sederhana 1–5",
     "4 halaman: 10 soal menjumlah dengan gambar (hasil sampai 5) dan latihan menjumlah dengan jari. Untuk 5–6 tahun.",
     18000, False, "Pak Bayu", lambda d: [g.apple(d, 180, 230, 60), center_text(d, (300, 230), "+", font(110, "black"), COCOA), g.apple(d, 420, 230, 60, "#F2B84B"), center_text(d, (530, 230), "=", font(110, "black"), COCOA), center_text(d, (640, 230), "2", font(150, "black"), FOREST)], SKY),
    ("cb-katak", citra_katak, "Cerita Bergambar", "PDF", "Toto Katak Pemberani",
     "Cerita bergambar 5 halaman tentang Toto, katak kecil yang belajar berani mencoba. Dilengkapi pertanyaan diskusi untuk orang tua.",
     21000, True, "Bu Citra", lambda d: [pond(d, 400, 340, 600), g.frog(d, 400, 330, 220), g.sun(d, 660, 110, 55)], SKY),
    ("cb-payung", citra_payung, "Cerita Bergambar", "PDF", "Payung Merah Lala",
     "Cerita bergambar 5 halaman: Lala berbagi payung dengan kucing kecil saat hujan, lalu melihat pelangi. Tentang berbagi dan peduli.",
     20000, False, "Bu Citra", lambda d: [g.umbrella(d, 400, 230, 260, "#D9534F"), g.child(d, 400, 420, 200, MUSTARD)], "#C9D6DF"),
    ("lk-gunting", dimas_gunting, "Lembar Kerja", "WORKSHEET", "Latihan Menggunting",
     "5 halaman garis untuk digunting: lurus, zig-zag, bergelombang dan bentuk. Pakai gunting anak dan selalu didampingi orang tua.",
     13000, True, "Pak Dimas", lambda d: [g.dashed_line(d, [(100, 160), (700, 160)], FOREST, 10, 30, 20), g.dashed_line(d, [(100 + i * 75, 300 + (40 if i % 2 else -40)) for i in range(9)], TERRA, 10, 30, 20)], "#FBE3C0"),
    ("lk-warna", dimas_warna, "Lembar Kerja", "WORKSHEET", "Mewarnai Kebun Ceria",
     "5 halaman mewarnai dengan garis tebal: bunga, kupu-kupu, matahari dan rumah. Cocok untuk tangan kecil yang baru belajar memegang krayon.",
     12000, False, "Pak Dimas", lambda d: [g.flower(d, 220, 400, 220), butterfly(d, 420, 200, 200), g.flower(d, 600, 400, 200, MUSTARD)], MINT),
    ("lk-labirin", dimas_labirin, "Lembar Kerja", "WORKSHEET", "Labirin Kecil",
     "5 halaman: 4 labirin dari 4x4 sampai 7x7. Bantu kelinci, katak, burung dan kucing menemukan tujuannya.",
     15000, True, "Pak Dimas", lambda d: [d.rectangle([200, 80, 600, 400], outline=COCOA, width=8), d.line([(300, 80), (300, 300)], fill=COCOA, width=8), d.line([(400, 180), (400, 400)], fill=COCOA, width=8), d.line([(500, 80), (500, 300)], fill=COCOA, width=8), g.rabbit(d, 140, 380, 90), g.carrot(d, 660, 330, 90)], SAGE),
    ("lk-lirik", intan_lirik, "Lagu & Audio", "PDF", "Lirik Lagu dan Gerakannya",
     "Buku lagu 5 halaman berisi 4 lagu pendek dengan lirik asli TemanTumbuh dan ide gerakan: pagi cerah, tepuk lima, keluarga dan beres-beres.",
     14000, True, "Bu Intan", lambda d: [drum(d, 250, 300, 200), [g.star(d, 450 + k * 90, 150, 30) for k in range(3)], g.child(d, 560, 420, 220, TERRA)], "#FBE3C0"),
    ("lk-alatmusik", intan_alatmusik, "Lembar Kerja", "WORKSHEET", "Mengenal Alat Musik",
     "5 halaman: mengenal gendang, lonceng, gitar dan marakas, mencocokkan cara memainkannya, dan panduan membuat marakas dari botol.",
     16000, False, "Bu Intan", lambda d: [drum(d, 200, 320, 200), bell(d, 400, 200, 200), guitar(d, 600, 330, 200)], MINT),
    ("lk-irama", intan_irama, "Lembar Kerja", "WORKSHEET", "Kartu Irama: Tepuk dan Hentak",
     "4 halaman kartu irama: simbol tepuk, hentak dan diam, lalu 10 pola irama dari mudah ke sulit untuk dimainkan bergantian.",
     12000, True, "Bu Intan", lambda d: [d.ellipse([120 + i * 150, 170, 230 + i * 150, 280], fill=[TERRA, FOREST, TERRA, GREY][i]) for i in range(4)], SKY),
    ("lk-kupu", nadia_kupu, "Lembar Kerja", "WORKSHEET", "Siklus Hidup Kupu-kupu",
     "5 halaman sains: telur, ulat, kepompong dan kupu-kupu, latihan mengurutkan, makanan ulat, dan menggambar kupu-kupu simetris.",
     18000, True, "Bu Nadia", lambda d: [butterfly(d, 520, 200, 260), caterpillar(d, 250, 330, 110), leaf(d, 250, 370, 280)], MINT),
    ("lk-tumbuhan", nadia_tumbuhan, "Lembar Kerja", "WORKSHEET", "Bagian-bagian Tumbuhan",
     "4 halaman: bunga, daun, batang dan akar dengan label, apa yang dibutuhkan tumbuhan, dan catatan menanam kacang hijau selama 7 hari.",
     17000, False, "Bu Nadia", lambda d: [g.flower(d, 280, 400, 300), g.tree(d, 540, 400, 300)], "#FBE3C0"),
    ("lk-cuaca", nadia_cuaca, "Lembar Kerja", "WORKSHEET", "Cuaca Hari Ini",
     "4 halaman: mengenal cerah, berawan, hujan dan berangin, kalender cuaca 7 hari, dan mencocokkan cuaca dengan benda yang dipakai.",
     14000, True, "Bu Nadia", lambda d: [g.sun(d, 250, 200, 80), cloud_rain(d, 530, 250, 260)], SKY),
    ("lk-hewanrumah", nadia_hewan, "Lembar Kerja", "WORKSHEET", "Hewan dan Rumahnya",
     "4 halaman: burung, ikan, kelinci, katak dan kucing beserta tempat tinggalnya. Tarik garis, lalu bacakan kalimat pendeknya.",
     16000, False, "Bu Nadia", lambda d: [nest(d, 250, 320, 260), bird(d, 250, 180, 200), fish(d, 560, 260, 260)], SAGE),
    ("lk-colours", reza_colours, "Lembar Kerja", "WORKSHEET", "English Colours",
     "4 halaman: 6 warna dalam bahasa Inggris (red, yellow, green, blue, orange, purple) dengan gambar, menebalkan kata, dan mewarnai balon.",
     15000, True, "Pak Reza", lambda d: [d.ellipse([110 + i * 100, 170, 190 + i * 100, 250], fill=c) for i, c in enumerate(["#D9534F", "#F2C94C", "#6DB56D", "#5B9BD5", "#F08A3C", "#9B72CF"])], CREAM),
    ("lk-numbers", reza_numbers, "Lembar Kerja", "WORKSHEET", "English Numbers 1–10",
     "4 halaman: hitung bintang, sebutkan angkanya dalam bahasa Inggris, tebalkan katanya, lalu cocokkan angka dengan kata.",
     15000, False, "Pak Reza", lambda d: [center_text(d, (230 + i * 170, 230), str(i + 1), font(170, "black"), [FOREST, TERRA, "#5B9BD5"][i]) for i in range(3)], MINT),
    ("lk-body", reza_body, "Lembar Kerja", "WORKSHEET", "My Body Parts",
     "4 halaman: head, eyes, nose, mouth, hands dan feet dengan gambar, latihan menebalkan kata, dan permainan 'Simon Says' bersama orang tua.",
     14000, True, "Pak Reza", lambda d: [g.child(d, 400, 425, 290, FOREST)], "#FBE3C0"),
    ("cb-goodmorning", reza_story, "Cerita Bergambar", "PDF", "Good Morning, Dodi!",
     "Cerita bergambar 5 halaman dalam bahasa Inggris sederhana tentang rutinitas pagi Dodi: good morning, washing up, breakfast, goodbye.",
     19000, True, "Pak Reza", lambda d: [g.sun(d, 620, 120, 70), g.child(d, 330, 420, 330)], SKY),
]

# The 12 TT-042 materials, each given to one teacher (their own preview files differ from the main files).
REUSE = {
    "lk-huruf": "Bu Aulia",
    "lk-hitung": "Pak Bayu", "vb-hitung": "Pak Bayu",
    "cb-kiki": "Bu Citra", "cb-dodi": "Bu Citra", "cb-hujan": "Bu Citra",
    "lk-garis": "Pak Dimas", "vb-bentuk": "Pak Dimas",
    "la-melodi": "Bu Intan", "la-tidur": "Bu Intan",
    "vb-warna": "Bu Nadia",
    "la-english": "Pak Reza",
}


def main():
    manifest = []
    tt042 = {m["slug"]: m for m in json.load(open(os.path.join(TT042_OUT, "manifest.json"), encoding="utf-8"))}
    for slug, teacher in REUSE.items():
        m = dict(tt042[slug])
        for k in ("main", "preview", "cover"):
            src = m[k] if os.path.isabs(m[k]) else os.path.join(TT042_OUT, os.path.basename(m[k]))
            dst = os.path.join(OUT, os.path.basename(src))
            shutil.copyfile(src, dst)
            m[k] = os.path.basename(dst)
        m["teacher"], m["teacher_email"] = teacher, EMAIL[teacher]
        m["description"] = m["description"]
        manifest.append(m)
        print("reused", slug, "->", teacher, flush=True)
    for slug, build, cat, mtype, title, desc, price, sub, teacher, art, bg in NEW:
        pages, holds = build()
        main_p = os.path.join(OUT, slug + ".pdf")
        g.save_pdf(pages, main_p)
        prev_p = os.path.join(OUT, slug + "-contoh.pdf")
        g.save_pdf([pages[0], stamp_contoh(pages[1]), preview_end(pages[1].size, title, len(pages), holds)], prev_p)
        cv = os.path.join(OUT, slug + "-cover.png")
        cover_png(f"{cat} · PDF", title, art, bg).save(cv)
        manifest.append(dict(slug=slug, category=cat, title=title, description=desc, price=price, subscription_eligible=sub,
                             teacher=teacher, teacher_email=EMAIL[teacher], material_type=mtype,
                             main=os.path.basename(main_p), main_mime="application/pdf",
                             preview=os.path.basename(prev_p), preview_mime="application/pdf", cover=os.path.basename(cv)))
        print("built", slug, "->", teacher, len(pages), "pages", flush=True)
    counts = {}
    for m in manifest:
        counts[m["teacher"]] = counts.get(m["teacher"], 0) + 1
    assert all(counts.get(t[1], 0) >= 5 for t in TEACHERS), counts
    assert len({m["title"] for m in manifest}) == len(manifest), "titles must be unique"
    json.dump({"teachers": [{"email": e, "name": n, "qualifications": q, "bio": b, "expertise": x} for e, n, q, b, x in TEACHERS], "materials": manifest},
              open(os.path.join(OUT, "manifest.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("materials", len(manifest), "per teacher", counts)


if __name__ == "__main__":
    main()
