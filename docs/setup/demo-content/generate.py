"""
TT-042: generates the demo marketplace content offline (no downloads), all original work made for TemanTumbuh:
  - Lembar Kerja (PDF): letter tracing A-Z, counting 1-10, fine-motor lines
  - Cerita Bergambar (PDF): three illustrated stories
  - Video Belajar (MP4): colours, shapes, counting 1-10 (slides + original arrangement of public-domain melodies)
  - Lagu & Audio (MP3): instrumental public-domain children's melodies, English vocabulary (Windows voice), lullaby
plus a cover (PNG) and a preview (first pages / first seconds) per material.

Usage (repo root): python docs/setup/demo-content/generate.py .tools/demo-content/out
Videos and MP3 use docs/setup/demo-content/winrt-media.ps1 (Windows built-in media stack).
Melodies are traditional / public domain (Twinkle Twinkle, Mary Had a Little Lamb, Frere Jacques, Row Row Row
Your Boat, London Bridge, Old MacDonald, Brahms' Lullaby); the arrangements and sound are synthesised here.
"""
import json
import math
import os
import random
import struct
import subprocess
import sys
import wave

from PIL import Image, ImageDraw, ImageFont

OUT = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".tools/demo-content/out")
HERE = os.path.dirname(os.path.abspath(__file__))
MEDIA = os.path.join(HERE, "winrt-media.ps1")
os.makedirs(OUT, exist_ok=True)
TMP = os.path.join(OUT, "_tmp")
os.makedirs(TMP, exist_ok=True)

# Warm Nature (ADR 0016) plus plain content colours for the drawings.
CREAM, FOREST, SAGE, MUSTARD, TERRA, COCOA = "#FFF5E9", "#2F7653", "#DCE9D8", "#F2CC78", "#E99A78", "#493A32"
MINT, SKY, WHITE, GREY = "#BFE0C9", "#CFE6F2", "#FFFFFF", "#D8CFC4"
FONT_DIR = "C:/Windows/Fonts/"


def font(size, weight="bold"):
    name = {"bold": "segoeuib.ttf", "black": "seguibl.ttf", "regular": "segoeui.ttf"}[weight]
    return ImageFont.truetype(FONT_DIR + name, size)


def center_text(d, xy, text, f, fill=COCOA):
    x, y = xy
    b = d.textbbox((0, 0), text, font=f)
    d.text((x - (b[2] - b[0]) / 2 - b[0], y - (b[3] - b[1]) / 2 - b[1]), text, font=f, fill=fill)


def wrap(d, text, f, width):
    lines, cur = [], ""
    for w in text.split():
        t = (cur + " " + w).strip()
        if d.textlength(t, font=f) <= width:
            cur = t
        else:
            lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    return lines


def dashed_line(d, pts, fill=COCOA, width=6, dash=18, gap=14):
    for (x1, y1), (x2, y2) in zip(pts, pts[1:]):
        length = math.hypot(x2 - x1, y2 - y1)
        if length == 0:
            continue
        n = 0.0
        while n < length:
            a, b = n / length, min(n + dash, length) / length
            d.line([(x1 + (x2 - x1) * a, y1 + (y2 - y1) * a), (x1 + (x2 - x1) * b, y1 + (y2 - y1) * b)], fill=fill, width=width)
            n += dash + gap


# ------------------------------------------------------------------ little drawings

def sun(d, x, y, r):
    for k in range(12):
        a = k * math.pi / 6
        d.line([(x + math.cos(a) * r * 1.25, y + math.sin(a) * r * 1.25), (x + math.cos(a) * r * 1.6, y + math.sin(a) * r * 1.6)], fill="#F2B84B", width=max(3, int(r / 6)))
    d.ellipse([x - r, y - r, x + r, y + r], fill=MUSTARD, outline="#E0A93A", width=3)


def cloud(d, x, y, s):
    for dx, dy, r in [(-0.5, 0.1, 0.35), (0, -0.1, 0.45), (0.5, 0.1, 0.35)]:
        d.ellipse([x + (dx - r) * s, y + (dy - r) * s, x + (dx + r) * s, y + (dy + r) * s], fill=WHITE)


def tree(d, x, y, s):
    d.rectangle([x - 0.08 * s, y - 0.5 * s, x + 0.08 * s, y], fill="#8B5E3C")
    for dx, dy, r in [(0, -0.75, 0.35), (-0.25, -0.55, 0.28), (0.25, -0.55, 0.28)]:
        d.ellipse([x + (dx - r) * s, y + (dy - r) * s, x + (dx + r) * s, y + (dy + r) * s], fill="#4E9A6A")


def flower(d, x, y, s, color=TERRA):
    d.line([(x, y), (x, y - s)], fill=FOREST, width=max(3, int(s / 12)))
    for k in range(5):
        a = k * 2 * math.pi / 5
        cx, cy = x + math.cos(a) * s * 0.25, y - s + math.sin(a) * s * 0.25
        d.ellipse([cx - s * 0.17, cy - s * 0.17, cx + s * 0.17, cy + s * 0.17], fill=color)
    d.ellipse([x - s * 0.13, y - s - s * 0.13, x + s * 0.13, y - s + s * 0.13], fill=MUSTARD)


def carrot(d, x, y, s):
    d.polygon([(x - 0.18 * s, y - 0.5 * s), (x + 0.18 * s, y - 0.5 * s), (x, y + 0.5 * s)], fill="#F08A3C")
    for dx in (-0.1, 0, 0.1):
        d.line([(x + dx * s, y - 0.5 * s), (x + dx * 2 * s, y - 0.8 * s)], fill=FOREST, width=max(3, int(s / 14)))


def rabbit(d, x, y, s, color="#F4F0EA"):
    """Kiki: a round rabbit standing at (x, y = feet)."""
    o = "#B9A89A"
    for dx in (-0.16, 0.16):
        d.ellipse([x + (dx - 0.09) * s, y - 1.45 * s, x + (dx + 0.09) * s, y - 0.85 * s], fill=color, outline=o, width=3)
        d.ellipse([x + (dx - 0.04) * s, y - 1.38 * s, x + (dx + 0.04) * s, y - 0.95 * s], fill="#F6C6C0")
    d.ellipse([x - 0.42 * s, y - 0.6 * s, x + 0.42 * s, y], fill=color, outline=o, width=3)
    d.ellipse([x - 0.32 * s, y - 1.0 * s, x + 0.32 * s, y - 0.45 * s], fill=color, outline=o, width=3)
    for dx in (-0.12, 0.12):
        d.ellipse([x + (dx - 0.035) * s, y - 0.8 * s, x + (dx + 0.035) * s, y - 0.72 * s], fill=COCOA)
    d.ellipse([x - 0.04 * s, y - 0.68 * s, x + 0.04 * s, y - 0.63 * s], fill="#E58C8C")
    for dx in (-0.22, 0.22):
        d.ellipse([x + (dx - 0.06) * s, y - 0.66 * s, x + (dx + 0.06) * s, y - 0.6 * s], fill="#F6C6C0")


def child(d, x, y, s, shirt=FOREST, hair=COCOA):
    """Dodi: a simple child standing at (x, y = feet)."""
    skin = "#F1C9A5"
    d.rectangle([x - 0.2 * s, y - 0.35 * s, x - 0.05 * s, y], fill="#3D5A80")
    d.rectangle([x + 0.05 * s, y - 0.35 * s, x + 0.2 * s, y], fill="#3D5A80")
    d.rounded_rectangle([x - 0.28 * s, y - 0.85 * s, x + 0.28 * s, y - 0.3 * s], radius=int(0.1 * s), fill=shirt)
    d.ellipse([x - 0.25 * s, y - 1.35 * s, x + 0.25 * s, y - 0.85 * s], fill=skin)
    d.chord([x - 0.27 * s, y - 1.4 * s, x + 0.27 * s, y - 1.0 * s], 180, 360, fill=hair)
    for dx in (-0.09, 0.09):
        d.ellipse([x + (dx - 0.03) * s, y - 1.13 * s, x + (dx + 0.03) * s, y - 1.07 * s], fill=COCOA)
    d.arc([x - 0.1 * s, y - 1.08 * s, x + 0.1 * s, y - 0.95 * s], 20, 160, fill=COCOA, width=3)


def house(d, x, y, s):
    d.rectangle([x - 0.5 * s, y - 0.7 * s, x + 0.5 * s, y], fill="#F7E3C4", outline=COCOA, width=3)
    d.polygon([(x - 0.62 * s, y - 0.7 * s), (x, y - 1.2 * s), (x + 0.62 * s, y - 0.7 * s)], fill=TERRA, outline=COCOA)
    d.rectangle([x - 0.12 * s, y - 0.38 * s, x + 0.12 * s, y], fill="#8B5E3C")
    d.rectangle([x + 0.2 * s, y - 0.55 * s, x + 0.4 * s, y - 0.35 * s], fill=SKY, outline=COCOA, width=2)


def frog(d, x, y, s):
    g = "#6DB56D"
    d.ellipse([x - 0.4 * s, y - 0.45 * s, x + 0.4 * s, y], fill=g)
    for dx in (-0.2, 0.2):
        d.ellipse([x + (dx - 0.12) * s, y - 0.6 * s, x + (dx + 0.12) * s, y - 0.36 * s], fill=g)
        d.ellipse([x + (dx - 0.07) * s, y - 0.54 * s, x + (dx + 0.07) * s, y - 0.42 * s], fill=WHITE)
        d.ellipse([x + (dx - 0.03) * s, y - 0.5 * s, x + (dx + 0.03) * s, y - 0.45 * s], fill=COCOA)
    d.arc([x - 0.2 * s, y - 0.35 * s, x + 0.2 * s, y - 0.15 * s], 20, 160, fill=COCOA, width=3)


def umbrella(d, x, y, s, color=TERRA):
    d.pieslice([x - 0.5 * s, y - 0.5 * s, x + 0.5 * s, y + 0.5 * s], 180, 360, fill=color)
    d.line([(x, y), (x, y + 0.6 * s)], fill=COCOA, width=4)
    d.arc([x, y + 0.5 * s, x + 0.16 * s, y + 0.7 * s], 0, 180, fill=COCOA, width=4)


def rain(d, w, h, n=60, seed=3):
    rnd = random.Random(seed)
    for _ in range(n):
        x, y = rnd.randint(0, w), rnd.randint(0, int(h * 0.7))
        d.line([(x, y), (x - 6, y + 22)], fill="#7FB3D5", width=4)


def apple(d, x, y, r, color="#D9534F"):
    d.ellipse([x - r, y - r, x + r, y + r], fill=color)
    d.line([(x, y - r), (x + r * 0.15, y - r * 1.35)], fill="#8B5E3C", width=max(3, int(r / 6)))
    d.ellipse([x + r * 0.1, y - r * 1.4, x + r * 0.6, y - r * 1.05], fill="#4E9A6A")


def star(d, x, y, r, color=MUSTARD, outline=None):
    pts = []
    for k in range(10):
        a = -math.pi / 2 + k * math.pi / 5
        rr = r if k % 2 == 0 else r * 0.45
        pts.append((x + math.cos(a) * rr, y + math.sin(a) * rr))
    d.polygon(pts, fill=color, outline=outline)


def heart(d, x, y, r, color):
    d.ellipse([x - r, y - r * 0.8, x, y + r * 0.1], fill=color)
    d.ellipse([x, y - r * 0.8, x + r, y + r * 0.1], fill=color)
    d.polygon([(x - r * 0.97, y - r * 0.2), (x + r * 0.97, y - r * 0.2), (x, y + r)], fill=color)


def scene(w, h, sky=SKY, ground="#A8D5A2"):
    im = Image.new("RGB", (w, h), sky)
    d = ImageDraw.Draw(im)
    d.ellipse([-w * 0.2, h * 0.62, w * 0.7, h * 1.3], fill=ground)
    d.ellipse([w * 0.35, h * 0.66, w * 1.25, h * 1.3], fill="#93C98C")
    return im, d


def save_pdf(pages, path):
    rgb = [p.convert("RGB") for p in pages]
    rgb[0].save(path, save_all=True, append_images=rgb[1:], resolution=150)


# ------------------------------------------------------------------ worksheets (A4 portrait, 150 dpi)

A4 = (1240, 1754)


def ws_page(title, note):
    im = Image.new("RGB", A4, WHITE)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([60, 50, A4[0] - 60, 210], radius=36, fill=SAGE)
    d.text((100, 72), title, font=font(54, "black"), fill=FOREST)
    d.text((100, 150), note, font=font(28, "regular"), fill=COCOA)
    d.text((80, A4[1] - 70), "TemanTumbuh · Nama: ____________________   Tanggal: __________", font=font(24, "regular"), fill="#8C7B70")
    return im, d


def ws_cover(title, subtitle, art):
    im = Image.new("RGB", A4, CREAM)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([80, 120, A4[0] - 80, 1300], radius=60, fill=SAGE)
    art(d, A4[0] // 2, 720)
    for i, line in enumerate(wrap(d, title, font(78, "black"), A4[0] - 200)):
        center_text(d, (A4[0] // 2, 1400 + i * 92), line, font(78, "black"), FOREST)
    center_text(d, (A4[0] // 2, 1620), subtitle, font(34, "regular"), COCOA)
    return im


def make_letter_tracing():
    pages = [ws_cover("Menebalkan Huruf A–Z", "Lembar kerja · 3–6 tahun · TemanTumbuh",
                      lambda d, x, y: [center_text(d, (x - 220, y), "A", font(420, "black"), FOREST), center_text(d, (x + 200, y + 40), "a", font(380, "black"), TERRA)])]
    letters = [chr(c) for c in range(ord("A"), ord("Z") + 1)]
    fbig = font(170, "bold")
    for start in range(0, 26, 4):
        im, d = ws_page("Menebalkan Huruf", "Ajak si kecil menebalkan huruf abu-abu dengan pensil, dari atas ke bawah.")
        for row, ch in enumerate(letters[start:start + 4]):
            y = 300 + row * 345
            d.rounded_rectangle([60, y, A4[0] - 60, y + 310], radius=28, outline=GREY, width=3)
            d.rounded_rectangle([80, y + 20, 300, y + 290], radius=24, fill=MINT)
            center_text(d, (190, y + 155), ch + ch.lower(), font(110, "black"), FOREST)
            d.line([(330, y + 70), (A4[0] - 80, y + 70)], fill="#EFE7DD", width=3)
            d.line([(330, y + 250), (A4[0] - 80, y + 250)], fill="#CDBFB2", width=3)
            for k in range(4):
                cx = 420 + k * 205
                center_text(d, (cx, y + 160), ch if k < 2 else ch.lower(), fbig, GREY)
                d.ellipse([cx - 60, y + 74, cx - 44, y + 90], fill=FOREST)
        pages.append(im)
    return pages


def draw_counter(d, kind, x, y, r):
    if kind == "apel":
        apple(d, x, y, r)
    elif kind == "bintang":
        star(d, x, y, r * 1.2)
    elif kind == "bunga":
        flower(d, x, y + r, r * 2)
    elif kind == "wortel":
        carrot(d, x, y, r * 2)
    else:
        d.ellipse([x - r, y - r, x + r, y + r], fill="#7FB3D5", outline="#3D7EA6", width=3)


def make_counting():
    kinds = ["apel", "bintang", "bola", "bunga", "wortel"]
    pages = [ws_cover("Berhitung 1–10 dengan Gambar", "Lembar kerja · 3–6 tahun · TemanTumbuh",
                      lambda d, x, y: [apple(d, x - 250, y, 110), star(d, x, y - 60, 140), apple(d, x + 250, y, 110, "#F2B84B")])]
    for start in (1, 6):
        im, d = ws_page("Hitung dan Tulis", "Hitung gambarnya bersama si kecil, lalu tebalkan angkanya di kotak.")
        for row, n in enumerate(range(start, start + 5)):
            y = 290 + row * 275
            d.rounded_rectangle([60, y, A4[0] - 60, y + 250], radius=28, outline=GREY, width=3)
            kind = kinds[(n - 1) % len(kinds)]
            for i in range(n):
                cx = 140 + (i % 5) * 140
                cy = (y + 125) if n <= 5 else (y + 70 + (i // 5) * 115)
                draw_counter(d, kind, cx, cy, 42)
            d.rounded_rectangle([880, y + 25, 1160, y + 225], radius=24, fill=CREAM, outline=FOREST, width=4)
            center_text(d, (1020, y + 125), str(n), font(150, "bold"), GREY)
        pages.append(im)
    im, d = ws_page("Lingkari Angka yang Benar", "Berapa banyak? Bantu si kecil melingkari angka yang tepat.")
    rnd = random.Random(7)
    for row, n in enumerate([3, 7, 5, 9, 2]):
        y = 290 + row * 275
        d.rounded_rectangle([60, y, A4[0] - 60, y + 250], radius=28, outline=GREY, width=3)
        for i in range(n):
            draw_counter(d, kinds[row], 130 + (i % 5) * 120, (y + 125) if n <= 5 else (y + 70 + (i // 5) * 110), 38)
        opts = sorted({n, max(1, n - 1), min(10, n + 2)} | {rnd.randint(1, 10)})[:3]
        if n not in opts:
            opts[0] = n
        for k, o in enumerate(sorted(opts)):
            cx = 820 + k * 140
            d.ellipse([cx - 55, y + 70, cx + 55, y + 180], outline=GREY, width=4)
            center_text(d, (cx, y + 125), str(o), font(70, "bold"), COCOA)
    pages.append(im)
    return pages


def make_lines():
    pages = [ws_cover("Garis dan Pola Motorik Halus", "Lembar kerja · 3–5 tahun · TemanTumbuh",
                      lambda d, x, y: dashed_line(d, [(x - 380 + i * 95, y + (60 if i % 2 else -60)) for i in range(9)], FOREST, 16, 40, 26))]
    specs = [
        ("Garis Lurus", "Bantu lebah terbang ke bunga. Tebalkan garis dari kiri ke kanan.", "h"),
        ("Garis Tegak", "Tetes hujan jatuh ke tanah. Tebalkan dari atas ke bawah.", "v"),
        ("Garis Zig-zag", "Naik turun gunung. Tebalkan pelan-pelan.", "z"),
        ("Garis Gelombang", "Ikan berenang di ombak. Ikuti gelombangnya.", "w"),
        ("Lingkaran", "Tebalkan lingkaran searah jarum jam, mulai dari titik hijau.", "c"),
    ]
    for title, note, kind in specs:
        im, d = ws_page(title, note)
        for row in range(5):
            y = 380 + row * 260
            if kind == "h":
                star(d, 130, y, 40, MUSTARD)
                flower(d, 1110, y + 50, 90)
                dashed_line(d, [(200, y), (1040, y)], GREY, 10)
                d.ellipse([190, y - 12, 214, y + 12], fill=FOREST)
            elif kind == "v":
                for k in range(6):
                    x = 180 + k * 175
                    d.ellipse([x - 22, y - 120, x + 22, y - 70], fill="#7FB3D5")
                    dashed_line(d, [(x, y - 50), (x, y + 90)], GREY, 10, 14, 12)
                    d.ellipse([x - 10, y - 60, x + 10, y - 40], fill=FOREST)
            elif kind == "z":
                pts = [(140 + i * 120, y + (60 if i % 2 else -60)) for i in range(9)]
                dashed_line(d, pts, GREY, 10)
                d.ellipse([pts[0][0] - 12, pts[0][1] - 12, pts[0][0] + 12, pts[0][1] + 12], fill=FOREST)
            elif kind == "w":
                pts = [(140 + i * 8, y + 55 * math.sin(i * 8 / 75)) for i in range(120)]
                dashed_line(d, pts, GREY, 10)
                d.ellipse([128, y - 12, 152, y + 12], fill=FOREST)
            else:
                for k in range(4):
                    cx = 220 + k * 260
                    d.ellipse([cx - 90, y - 90, cx + 90, y + 90], outline=GREY, width=10)
                    d.ellipse([cx - 12, y - 102, cx + 12, y - 78], fill=FOREST)
        pages.append(im)
    return pages


# ------------------------------------------------------------------ stories (landscape)

SW, SH = 1600, 1200


def story_page(draw_scene, text, page_no):
    im, d = scene(SW, 900)
    draw_scene(im, d)
    page = Image.new("RGB", (SW, SH), CREAM)
    page.paste(im, (0, 0))
    pd = ImageDraw.Draw(page)
    f = font(46, "bold")
    lines = wrap(pd, text, f, SW - 200)
    for i, line in enumerate(lines[:4]):
        pd.text((100, 935 + i * 60), line, font=f, fill=COCOA)
    pd.text((SW - 110, SH - 60), str(page_no), font=font(30, "regular"), fill="#8C7B70")
    return page


def story_cover(title, by, art):
    im, d = scene(SW, SH, SKY)
    art(im, d)
    d.rounded_rectangle([120, 70, SW - 120, 300], radius=50, fill=CREAM)
    center_text(d, (SW // 2, 160), title, font(84, "black"), FOREST)
    center_text(d, (SW // 2, 250), by, font(34, "regular"), COCOA)
    return im


def make_story_kiki():
    def p(fn):
        return fn
    pages = [story_cover("Kiki Kelinci Mencari Wortel", "Cerita bergambar · TemanTumbuh",
                         lambda im, d: [sun(d, 1350, 420, 80), tree(d, 300, 1000, 420), rabbit(d, 800, 1080, 380), carrot(d, 1150, 980, 160)])]
    texts = [
        ("Pagi itu matahari bersinar hangat. Kiki Kelinci bangun dan perutnya berbunyi, kruuuk!",
         lambda im, d: [sun(d, 1300, 200, 90), cloud(d, 400, 180, 220), house(d, 350, 720, 380), rabbit(d, 900, 760, 300)]),
        ("\"Aku lapar. Aku mau makan wortel yang oranye dan renyah,\" kata Kiki.",
         lambda im, d: [cloud(d, 1200, 160, 240), rabbit(d, 700, 780, 340), carrot(d, 1100, 380, 140)]),
        ("Kiki melompat ke kebun. Hop, hop, hop! Ia melihat bunga merah dan kuning, tapi tidak ada wortel.",
         lambda im, d: [sun(d, 1400, 160, 70), flower(d, 300, 760, 160), flower(d, 450, 780, 130, MUSTARD), flower(d, 1200, 770, 150), rabbit(d, 800, 790, 280)]),
        ("Kiki bertemu Kak Katak di dekat kolam. \"Kak Katak, kamu lihat wortel?\"",
         lambda im, d: [d.ellipse([850, 700, 1450, 860], fill="#7FB3D5"), frog(d, 1150, 770, 260), rabbit(d, 500, 800, 300)]),
        ("\"Wortel tumbuh di dalam tanah,\" kata Kak Katak. \"Cari daun hijau yang berjajar rapi.\"",
         lambda im, d: [d.ellipse([850, 700, 1450, 860], fill="#7FB3D5"), frog(d, 1150, 770, 260), rabbit(d, 500, 800, 300), cloud(d, 900, 200, 200)]),
        ("Kiki melihat daun-daun hijau berjajar. Satu, dua, tiga, empat, lima! Ia menarik pelan-pelan...",
         lambda im, d: [[carrot(d, 300 + i * 160, 740, 110) for i in range(5)], rabbit(d, 1300, 800, 280)]),
        ("Hore! Ada lima wortel. Kiki tidak makan sendiri. Ia berbagi dengan teman-temannya.",
         lambda im, d: [sun(d, 1350, 180, 80), rabbit(d, 450, 800, 260), rabbit(d, 800, 800, 220, "#E8DCCB"), frog(d, 1150, 800, 200), carrot(d, 640, 700, 90), carrot(d, 980, 700, 90)]),
        ("Perut Kiki kenyang dan hatinya senang. Berbagi itu menyenangkan! Tamat.",
         lambda im, d: [sun(d, 800, 260, 120), heart(d, 400, 300, 70, TERRA), heart(d, 1200, 300, 70, TERRA), rabbit(d, 800, 800, 300)]),
    ]
    for i, (t, art) in enumerate(texts, 1):
        pages.append(story_page(art, t, i))
    return pages


def bed(d, x, y, s):
    d.rectangle([x - 0.6 * s, y - 0.3 * s, x + 0.6 * s, y], fill="#C9A27E")
    d.rectangle([x - 0.6 * s, y - 0.45 * s, x + 0.6 * s, y - 0.3 * s], fill=WHITE)
    d.rectangle([x - 0.65 * s, y - 0.7 * s, x - 0.55 * s, y + 0.1 * s], fill="#8B5E3C")


def indoor(im, d):
    d.rectangle([0, 0, SW, 900], fill="#FBE9D0")
    d.rectangle([0, 700, SW, 900], fill="#E9CFA9")
    d.rectangle([1150, 120, 1450, 400], fill=SKY, outline=COCOA, width=6)
    d.line([(1300, 120), (1300, 400)], fill=COCOA, width=4)


def make_story_dodi():
    pages = [story_cover("Pagi Ceria Dodi", "Cerita bergambar tentang rutinitas pagi · TemanTumbuh",
                         lambda im, d: [sun(d, 1350, 420, 80), house(d, 450, 1050, 480), child(d, 1000, 1080, 420)])]
    texts = [
        ("Kukuruyuk! Ayam berkokok. Dodi membuka mata dan tersenyum. \"Selamat pagi, Matahari!\"",
         lambda im, d: [indoor(im, d), sun(d, 1300, 260, 60), bed(d, 600, 760, 500), child(d, 1000, 820, 300)]),
        ("Dodi merapikan tempat tidurnya. Bantal di atas, selimut dilipat. Rapi sekali!",
         lambda im, d: [indoor(im, d), bed(d, 600, 760, 500), child(d, 1050, 820, 300, MUSTARD)]),
        ("Lalu Dodi menggosok gigi. Atas, bawah, kanan, kiri. Gigi bersih, napas segar!",
         lambda im, d: [indoor(im, d), child(d, 700, 820, 340), d.rectangle([880, 470, 1000, 490], fill=SKY), d.rectangle([960, 450, 1000, 470], fill=WHITE)]),
        ("Dodi mandi dengan air hangat dan sabun wangi. Byur, byur! Banyak gelembung.",
         lambda im, d: [indoor(im, d), [d.ellipse([300 + i * 110, 300 + (i % 3) * 90, 360 + i * 110, 360 + (i % 3) * 90], outline="#7FB3D5", width=5) for i in range(9)], child(d, 800, 840, 300, SKY)]),
        ("Dodi memakai baju sendiri. Kancing satu, kancing dua. \"Aku bisa!\" katanya bangga.",
         lambda im, d: [indoor(im, d), child(d, 800, 840, 340, TERRA), star(d, 1100, 300, 60), star(d, 500, 300, 50)]),
        ("Waktunya sarapan. Ada nasi, telur, dan pisang. Dodi berdoa dulu, lalu makan sampai habis.",
         lambda im, d: [indoor(im, d), d.rectangle([300, 640, 1300, 680], fill="#8B5E3C"), d.ellipse([600, 560, 800, 650], fill=WHITE, outline=GREY, width=4), d.ellipse([660, 570, 740, 620], fill=MUSTARD), child(d, 1100, 860, 300)]),
        ("Dodi memakai sepatu dan mengambil tasnya. \"Dadah, Ibu! Dadah, Ayah!\"",
         lambda im, d: [sun(d, 1350, 180, 80), house(d, 400, 760, 420), child(d, 900, 790, 300), child(d, 1150, 790, 360, TERRA, "#2B2B2B")]),
        ("Pagi yang ceria! Besok pagi, Dodi mau melakukannya lagi. Bagaimana pagimu? Tamat.",
         lambda im, d: [sun(d, 800, 260, 120), child(d, 800, 800, 340), star(d, 400, 300, 60), star(d, 1200, 300, 60)]),
    ]
    for i, (t, art) in enumerate(texts, 1):
        pages.append(story_page(art, t, i))
    return pages


def make_story_rain():
    grey_sky = "#C9D6DF"
    pages = [story_cover("Hujan di Kebun Nenek", "Cerita bergambar · TemanTumbuh",
                         lambda im, d: [cloud(d, 1200, 450, 360), rain(d, SW, SH, 70), umbrella(d, 700, 800, 380), frog(d, 1150, 1080, 240)])]

    def wet(im, d):
        d.rectangle([0, 0, SW, 600], fill=grey_sky)
        d.ellipse([-SW * 0.2, 900 * 0.62, SW * 0.7, 900 * 1.3], fill="#A8D5A2")
        d.ellipse([SW * 0.35, 900 * 0.66, SW * 1.25, 900 * 1.3], fill="#93C98C")
    texts = [
        ("Sore itu Sasa bermain di kebun Nenek. Langit berubah menjadi abu-abu.",
         lambda im, d: [wet(im, d), cloud(d, 400, 160, 300), cloud(d, 1100, 200, 260), tree(d, 1300, 760, 420), child(d, 600, 790, 300, TERRA)]),
        ("Tik, tik, tik! Hujan mulai turun. \"Nenek, hujan!\" seru Sasa.",
         lambda im, d: [wet(im, d), cloud(d, 800, 160, 400), rain(d, SW, 900), child(d, 600, 790, 300, TERRA)]),
        ("Nenek memberi Sasa payung oranye. Sekarang Sasa tidak kehujanan.",
         lambda im, d: [wet(im, d), rain(d, SW, 900), umbrella(d, 620, 420, 300, "#F08A3C"), child(d, 620, 790, 300, TERRA)]),
        ("Di kebun ada genangan air. Kak Katak melompat ke dalamnya. Plung! Ia senang sekali.",
         lambda im, d: [wet(im, d), rain(d, SW, 900, 40), d.ellipse([800, 720, 1400, 860], fill="#7FB3D5"), frog(d, 1100, 790, 240)]),
        ("Bunga-bunga minum air hujan. Daun-daun menjadi segar dan hijau.",
         lambda im, d: [wet(im, d), rain(d, SW, 900, 40), flower(d, 400, 800, 200), flower(d, 650, 800, 170, MUSTARD), flower(d, 900, 800, 210), flower(d, 1150, 800, 180, "#B48CD9")]),
        ("Hujan berhenti. Matahari muncul dan ada pelangi yang indah di langit!",
         lambda im, d: [[d.arc([200 + k * 25, 150 + k * 25, 1400 - k * 25, 1350 - k * 25], 180, 360, fill=c, width=26) for k, c in enumerate(["#E57373", "#F2B84B", "#F2E06B", "#6DB56D", "#64A6D9", "#8E7CC3"])], sun(d, 1400, 160, 70), child(d, 700, 790, 300, TERRA)]),
        ("Sasa dan Nenek tersenyum. \"Terima kasih, Hujan, sudah menyiram kebun kita.\" Tamat.",
         lambda im, d: [sun(d, 1350, 180, 80), child(d, 650, 790, 300, TERRA), child(d, 900, 790, 380, SAGE, "#BDBDBD"), heart(d, 780, 260, 70, TERRA)]),
    ]
    for i, (t, art) in enumerate(texts, 1):
        pages.append(story_page(art, t, i))
    return pages


# ------------------------------------------------------------------ audio synthesis

SR = 22050
FREQ = {}
for octave in range(2, 7):
    for i, n in enumerate(["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]):
        FREQ[f"{n}{octave}"] = 440.0 * 2 ** ((i - 9) / 12 + (octave - 4))


def parse(seq, default_oct=4):
    """'C D E C | E F G-' : '-' adds a beat, '.' adds half a beat, '_' halves; 'R' rest; digits set octave."""
    out = []
    for tok in seq.replace("|", " ").split():
        dur = 1.0
        while tok and tok[-1] in "-._":
            dur = dur + 1 if tok[-1] == "-" else dur + 0.5 if tok[-1] == "." else dur / 2
            tok = tok[:-1]
        if tok == "R":
            out.append((None, dur))
        else:
            name = tok if tok[-1].isdigit() else tok + str(default_oct)
            out.append((FREQ[name], dur))
    return out


def tone(freq, seconds, kind="piano", vol=0.28):
    n = int(SR * seconds)
    buf = [0.0] * n
    if freq is None:
        return buf
    for i in range(n):
        t = i / SR
        if kind == "box":       # music box: bright, fast decay
            env = math.exp(-3.2 * t) * min(1.0, t * 200)
            v = math.sin(2 * math.pi * freq * t) + 0.35 * math.sin(4 * math.pi * freq * t) + 0.12 * math.sin(6 * math.pi * freq * t)
        elif kind == "soft":    # lullaby: warm, slow attack
            env = min(1.0, t * 12) * math.exp(-1.2 * t)
            v = math.sin(2 * math.pi * freq * t) + 0.2 * math.sin(4 * math.pi * freq * t)
        else:                   # piano-ish
            env = math.exp(-2.2 * t) * min(1.0, t * 150)
            v = math.sin(2 * math.pi * freq * t) + 0.45 * math.sin(4 * math.pi * freq * t) + 0.18 * math.sin(6 * math.pi * freq * t)
        buf[i] = vol * env * v
    tail = min(n, int(SR * 0.02))
    for i in range(tail):
        buf[n - 1 - i] *= i / tail
    return buf


def melody(seq, bpm, kind="piano", bass=True):
    beat = 60.0 / bpm
    out = []
    for f, dur in parse(seq):
        note = tone(f, dur * beat, kind)
        if bass and f is not None and dur >= 1:
            low = tone(f / 4, dur * beat, "soft", 0.12)
            note = [a + b for a, b in zip(note, low)]
        out.extend(note)
    return out


def silence(sec):
    return [0.0] * int(SR * sec)


def write_wav(samples, path):
    peak = max(1e-6, max(abs(s) for s in samples))
    k = 0.85 / peak if peak > 0.85 else 1.0
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s * k)) * 32767)) for s in samples))


SONGS = {
    "twinkle": "C C G G A A G- F F E E D D C- G G F F E E D- G G F F E E D- C C G G A A G- F F E E D D C-",
    "mary": "E D C D E E E- D D D- E G G- E D C D E E E E D D E D C---",
    "jacques": "C D E C C D E C E F G- E F G- G_ A_ G_ F_ E C G_ A_ G_ F_ E C C G3 C- C G3 C-",
    "row": "C. C. C D_ E. E D_ E F_ G-- C5_ C5_ C5_ G_ G_ G_ E_ E_ E_ C_ C_ C_ G F_ E D_ C--",
    "london": "G. A_ G F E F G- D E F- E F G- G. A_ G F E F G- D- G E C--",
    "macdonald": "G G G D E E D- B4 B4 A A G-- D G G G D E E D- B4 B4 A A G--",
    "brahms": "E E G- E E G- E G C5 B- A A G- D E F- D D E F- D F B A G B C5--",
}


def song_mix(names, bpm, kind, repeat=2, gap=1.2):
    out = []
    for n in names:
        for _ in range(repeat):
            out += melody(SONGS[n], bpm, kind)
            out += silence(0.4)
        out += silence(gap)
    return out


def to_mp3(wav, mp3):
    subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", MEDIA, "-Mp3", wav, mp3], check=True, capture_output=True)


def speak_wav(lines, path):
    """English vocabulary with a built-in Windows English voice (System.Speech), written to WAV."""
    script = os.path.join(TMP, "speak.ps1")
    text_file = os.path.join(TMP, "speak.json")
    json.dump(lines, open(text_file, "w", encoding="utf-8"))
    open(script, "w", encoding="utf-8").write(
        "Add-Type -AssemblyName System.Speech\n"
        "$s = New-Object System.Speech.Synthesis.SpeechSynthesizer\n"
        "try { $s.SelectVoice('Microsoft Zira Desktop') } catch {}\n"
        "$s.Rate = -2\n"
        f"$s.SetOutputToWaveFile('{path}')\n"
        f"$lines = Get-Content -Raw -Encoding UTF8 '{text_file}' | ConvertFrom-Json\n"
        "$p = New-Object System.Speech.Synthesis.PromptBuilder\n"
        "foreach ($l in $lines) { $p.AppendText($l); $p.AppendBreak([TimeSpan]::FromMilliseconds(1400)) }\n"
        "$s.Speak($p); $s.Dispose()\n")
    subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script], check=True, capture_output=True)


# ------------------------------------------------------------------ video slides

VW, VH = 1280, 720


def slide(bg, draw, title=None, sub=None):
    im = Image.new("RGB", (VW, VH), bg)
    d = ImageDraw.Draw(im)
    draw(d)
    if title:
        d.rounded_rectangle([VW // 2 - 330, VH - 190, VW // 2 + 330, VH - 50], radius=40, fill=WHITE)
        center_text(d, (VW // 2, VH - 140), title, font(64, "black"), FOREST)
        if sub:
            center_text(d, (VW // 2, VH - 80), sub, font(30, "regular"), COCOA)
    d.text((24, 16), "TemanTumbuh", font=font(26, "bold"), fill=FOREST)
    return im


def title_slide(title, sub, art):
    return slide(CREAM, lambda d: [d.rounded_rectangle([90, 120, VW - 90, 470], radius=50, fill=SAGE), art(d),
                                   center_text(d, (VW // 2, 545), title, font(72, "black"), FOREST),
                                   center_text(d, (VW // 2, 625), sub, font(32, "regular"), COCOA)])


def render_video(frames, secs, music_samples, out_mp4, name):
    paths = []
    for i, f in enumerate(frames):
        p = os.path.join(TMP, f"{name}_{i:02d}.png")
        f.save(p)
        paths.append(p)
    total = len(frames) * secs
    m = list(music_samples)
    while len(m) < total * SR:
        m += music_samples
    m = m[: int(total * SR)]
    for i in range(int(SR * 1.5)):   # fade out
        m[-1 - i] *= i / (SR * 1.5)
    wav = os.path.join(TMP, name + ".wav")
    mp3 = os.path.join(TMP, name + ".mp3")
    write_wav(m, wav)
    to_mp3(wav, mp3)
    subprocess.run(["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", MEDIA, "-Video", out_mp4, mp3, str(secs)] + paths, check=True, capture_output=True)


def video_colours():
    items = [
        ("Merah", "Red", "#E04F4F", lambda d: apple(d, VW // 2, 300, 150, "#E04F4F")),
        ("Kuning", "Yellow", "#F2C230", lambda d: sun(d, VW // 2, 290, 130)),
        ("Hijau", "Green", "#4E9A6A", lambda d: tree(d, VW // 2, 480, 420)),
        ("Biru", "Blue", "#3D7EA6", lambda d: [d.ellipse([VW // 2 - 160, 180, VW // 2 + 160, 420], fill="#3D7EA6"), d.polygon([(VW // 2 + 140, 300), (VW // 2 + 260, 200), (VW // 2 + 260, 400)], fill="#3D7EA6"), d.ellipse([VW // 2 - 100, 260, VW // 2 - 60, 300], fill=WHITE)]),
        ("Oranye", "Orange", "#F08A3C", lambda d: carrot(d, VW // 2, 300, 300)),
        ("Ungu", "Purple", "#8E62C9", lambda d: [d.ellipse([VW // 2 - 40 + dx, 160 + dy, VW // 2 + 40 + dx, 240 + dy], fill="#8E62C9") for dx, dy in [(-80, 0), (0, 0), (80, 0), (-40, 70), (40, 70), (0, 140)]]),
        ("Merah Muda", "Pink", "#EE8FB0", lambda d: heart(d, VW // 2, 300, 150, "#EE8FB0")),
        ("Cokelat", "Brown", "#8B5E3C", lambda d: [d.rectangle([VW // 2 - 40, 150, VW // 2 + 40, 470], fill="#8B5E3C"), d.ellipse([VW // 2 - 160, 100, VW // 2 + 160, 260], fill="#4E9A6A")]),
    ]
    frames = [title_slide("Mengenal Warna", "Video belajar · tonton dan sebutkan bersama", lambda d: [apple(d, 400, 300, 90), sun(d, 640, 290, 80), carrot(d, 880, 290, 160)])]
    for name, en, col, art in items:
        frames.append(slide(CREAM, lambda d, art=art: art(d)))
        frames.append(slide(CREAM, lambda d, art=art, col=col: [art(d), d.rounded_rectangle([40, 40, 200, 120], radius=30, fill=col)], name, en))
    frames.append(title_slide("Hebat!", "Warna apa yang ada di sekitarmu?", lambda d: [star(d, 400 + i * 120, 300, 50, c) for i, c in enumerate(["#E04F4F", "#F2C230", "#4E9A6A", "#3D7EA6", "#8E62C9"])]))
    return frames


def video_shapes():
    c = (VW // 2, 300)
    items = [
        ("Lingkaran", "Seperti bola dan jam", lambda d: d.ellipse([c[0] - 160, c[1] - 160, c[0] + 160, c[1] + 160], fill="#64A6D9")),
        ("Persegi", "Seperti jendela", lambda d: d.rectangle([c[0] - 150, c[1] - 150, c[0] + 150, c[1] + 150], fill="#F2B84B")),
        ("Segitiga", "Seperti atap rumah", lambda d: d.polygon([(c[0], c[1] - 170), (c[0] - 180, c[1] + 150), (c[0] + 180, c[1] + 150)], fill=TERRA)),
        ("Persegi Panjang", "Seperti pintu dan buku", lambda d: d.rectangle([c[0] - 230, c[1] - 120, c[0] + 230, c[1] + 120], fill="#6DB56D")),
        ("Bintang", "Seperti bintang di langit", lambda d: star(d, c[0], c[1] + 10, 190, MUSTARD)),
        ("Hati", "Tanda sayang", lambda d: heart(d, c[0], c[1], 170, "#EE8FB0")),
        ("Oval", "Seperti telur", lambda d: d.ellipse([c[0] - 120, c[1] - 170, c[0] + 120, c[1] + 170], fill="#B48CD9")),
    ]
    frames = [title_slide("Mengenal Bentuk", "Video belajar · tunjuk dan sebutkan bentuknya", lambda d: [d.ellipse([300, 200, 460, 360], fill="#64A6D9"), d.rectangle([570, 200, 730, 360], fill="#F2B84B"), d.polygon([(900, 190), (820, 370), (980, 370)], fill=TERRA)])]
    for name, sub, art in items:
        frames.append(slide(CREAM, lambda d, art=art: art(d)))
        frames.append(slide(CREAM, lambda d, art=art: art(d), name, sub))
    frames.append(title_slide("Pintar!", "Cari bentuk-bentuk ini di rumah, yuk!", lambda d: [star(d, 640, 300, 140)]))
    return frames


def video_counting():
    frames = [title_slide("Berhitung 1 sampai 10", "Video belajar · hitung bersama dengan jari", lambda d: [center_text(d, (640, 300), "1 2 3", font(200, "black"), FOREST)])]
    for n in range(1, 11):
        def art(d, n=n):
            for i in range(n):
                star(d, 190 + (i % 5) * 225, 200 + (i // 5) * 200, 80, [MUSTARD, TERRA, "#64A6D9", "#6DB56D", "#B48CD9"][i % 5])
        frames.append(slide(CREAM, art))
        frames.append(slide(CREAM, art, str(n), ["satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh"][n - 1]))
    frames.append(title_slide("Hore, sampai 10!", "Coba hitung jari tangan si kecil", lambda d: [star(d, 640, 300, 140)]))
    return frames


# ------------------------------------------------------------------ covers

def cover(kind_label, title, art, bg):
    im = Image.new("RGB", (800, 600), bg)
    d = ImageDraw.Draw(im)
    art(d)
    d.rounded_rectangle([30, 430, 770, 570], radius=34, fill=WHITE)
    f = font(44 if len(title) < 26 else 36, "black")
    center_text(d, (400, 485), title, f, FOREST)
    center_text(d, (400, 540), kind_label, font(24, "regular"), COCOA)
    return im


# ------------------------------------------------------------------ build all

def main():
    manifest = []

    def add(slug, **kw):
        kw["slug"] = slug
        manifest.append(kw)
        print("built", slug, flush=True)

    # Worksheets + stories (PDF): main = all pages, preview = first 2 pages.
    pdfs = [
        ("lk-huruf", make_letter_tracing, "Lembar Kerja", "Menebalkan Huruf A–Z",
         "8 halaman lembar kerja untuk dicetak: si kecil menebalkan huruf besar dan kecil A sampai Z, dengan titik hijau sebagai tanda mulai. Cocok untuk 4–6 tahun, didampingi orang tua.",
         19000, True, "Bu Ani", lambda d: [center_text(d, (280, 210), "A", font(260, "black"), FOREST), center_text(d, (520, 230), "b", font(240, "black"), TERRA)], MINT),
        ("lk-hitung", make_counting, "Lembar Kerja", "Berhitung 1–10 dengan Gambar",
         "4 halaman: hitung apel, bintang, bola, bunga dan wortel, tebalkan angkanya, lalu lingkari jumlah yang benar. Untuk 3–6 tahun.",
         15000, True, "Pak Bayu", lambda d: [apple(d, 250, 220, 90), star(d, 420, 190, 100), apple(d, 590, 220, 90, "#F2B84B")], "#FBE3C0"),
        ("lk-garis", make_lines, "Lembar Kerja", "Garis dan Pola Motorik Halus",
         "6 halaman latihan pra-menulis: garis lurus, tegak, zig-zag, gelombang, dan lingkaran dengan gambar lucu. Melatih genggaman pensil untuk 3–5 tahun.",
         12000, False, "Bu Citra", lambda d: dashed_line(d, [(120 + i * 70, 210 + (60 if i % 2 else -60)) for i in range(9)], FOREST, 12, 30, 20), SAGE),
        ("cb-kiki", make_story_kiki, "Cerita Bergambar", "Kiki Kelinci Mencari Wortel",
         "Cerita bergambar 9 halaman tentang Kiki Kelinci yang mencari wortel dan belajar berbagi. Bacakan bersama, ajak si kecil menghitung wortel.",
         22000, True, "Bu Ani", lambda d: [sun(d, 650, 110, 55), rabbit(d, 330, 400, 230), carrot(d, 560, 300, 110)], SKY),
        ("cb-dodi", make_story_dodi, "Cerita Bergambar", "Pagi Ceria Dodi",
         "Cerita bergambar 9 halaman tentang rutinitas pagi: bangun, merapikan tempat tidur, gosok gigi, mandi, berpakaian, sarapan. Membantu si kecil mandiri.",
         18000, True, "Bu Citra", lambda d: [sun(d, 650, 110, 55), house(d, 260, 400, 260), child(d, 540, 400, 260)], "#FBE3C0"),
        ("cb-hujan", make_story_rain, "Cerita Bergambar", "Hujan di Kebun Nenek",
         "Cerita bergambar 8 halaman tentang hujan, genangan, bunga yang segar, dan pelangi. Kenalkan cuaca dengan cara yang menyenangkan.",
         20000, False, "Pak Bayu", lambda d: [cloud(d, 400, 130, 260), rain(d, 800, 400, 40), umbrella(d, 300, 250, 200), frog(d, 560, 400, 160)], "#C9D6DF"),
    ]
    for slug, maker, cat, title, desc, price, sub, teacher, art, bg in pdfs:
        pages = maker()
        main_p = os.path.join(OUT, slug + ".pdf")
        prev_p = os.path.join(OUT, slug + "-contoh.pdf")
        save_pdf(pages, main_p)
        save_pdf(pages[:2], prev_p)
        cv = os.path.join(OUT, slug + "-cover.png")
        cover(cat + " · PDF", title, art, bg).save(cv)
        add(slug, category=cat, title=title, description=desc, price=price, subscription_eligible=sub, teacher=teacher,
            material_type="PDF" if cat == "Cerita Bergambar" else "WORKSHEET",
            main=main_p, main_mime="application/pdf", preview=prev_p, preview_mime="application/pdf", cover=cv)

    # Videos (MP4): main = full video, preview = first 3 slides.
    videos = [
        ("vb-warna", video_colours, "Mengenal Warna", "Video belajar 50 detik: delapan warna dengan benda sehari-hari (apel merah, matahari kuning, daun hijau...). Nama warna dalam bahasa Indonesia dan Inggris, dengan musik instrumental.",
         25000, True, "Bu Ani", ["twinkle", "mary"], lambda d: [apple(d, 230, 230, 90), sun(d, 400, 220, 80), carrot(d, 570, 230, 160)], "#FBE3C0"),
        ("vb-bentuk", video_shapes, "Mengenal Bentuk", "Video belajar 45 detik: lingkaran, persegi, segitiga, persegi panjang, bintang, hati, oval, masing-masing dengan contoh benda di rumah.",
         25000, False, "Pak Bayu", ["london", "row"], lambda d: [d.ellipse([140, 140, 300, 300], fill="#64A6D9"), d.rectangle([330, 140, 480, 290], fill="#F2B84B"), d.polygon([(590, 130), (510, 300), (670, 300)], fill=TERRA)], MINT),
        ("vb-hitung", video_counting, "Berhitung 1 sampai 10", "Video belajar 66 detik: bintang muncul satu per satu sambil angka dan namanya ditampilkan. Ajak si kecil menghitung dengan jari.",
         22000, True, "Bu Citra", ["macdonald", "jacques"], lambda d: [center_text(d, (400, 230), "1 2 3", font(180, "black"), FOREST)], SAGE),
    ]
    for slug, maker, title, desc, price, sub, teacher, songs, art, bg in videos:
        frames = maker()
        music = []
        for s in songs:
            music += melody(SONGS[s], 112, "box") + silence(0.3)
        main_p = os.path.join(OUT, slug + ".mp4")
        prev_p = os.path.join(OUT, slug + "-contoh.mp4")
        render_video(frames, 3, music, main_p, slug)
        render_video(frames[:3], 3, music, prev_p, slug + "_prev")
        cv = os.path.join(OUT, slug + "-cover.png")
        cover("Video Belajar · MP4", title, art, bg).save(cv)
        add(slug, category="Video Belajar", title=title, description=desc, price=price, subscription_eligible=sub, teacher=teacher,
            material_type="VIDEO", main=main_p, main_mime="video/mp4", preview=prev_p, preview_mime="video/mp4", cover=cv)

    # Audio (MP3).
    audio = []
    mix = song_mix(["twinkle", "mary", "jacques", "row", "london", "macdonald"], 108, "piano")
    audio.append(("la-melodi", mix, "Kumpulan Melodi Lagu Anak",
                  "Enam melodi lagu anak klasik (Twinkle Twinkle Little Star, Mary Had a Little Lamb, Frère Jacques, Row Row Row Your Boat, London Bridge, Old MacDonald) dalam versi instrumental piano. Nyanyikan bersama atau pakai untuk bermain musik.",
                  15000, True, "Bu Citra", lambda d: [star(d, 220, 200, 80), star(d, 580, 200, 80, TERRA), center_text(d, (400, 230), "♪ ♫", font(160, "black"), FOREST)], "#FBE3C0"))
    lull = song_mix(["brahms", "twinkle", "brahms"], 66, "soft", repeat=2, gap=2.0)
    audio.append(("la-tidur", lull, "Melodi Pengantar Tidur",
                  "Sekitar 2 menit musik lembut dan pelan (Brahms' Lullaby dan Twinkle Twinkle) untuk menemani rutinitas tidur si kecil.",
                  12000, False, "Bu Ani", lambda d: [d.ellipse([300, 80, 500, 280], fill=MUSTARD), d.ellipse([360, 60, 560, 260], fill="#C9D6DF"), star(d, 200, 150, 30), star(d, 620, 250, 25)], "#C9D6DF"))
    for slug, samples, title, desc, price, sub, teacher, art, bg in audio:
        wav = os.path.join(TMP, slug + ".wav")
        write_wav(samples, wav)
        main_p = os.path.join(OUT, slug + ".mp3")
        to_mp3(wav, main_p)
        pw = os.path.join(TMP, slug + "-prev.wav")
        write_wav(samples[: SR * 25], pw)
        prev_p = os.path.join(OUT, slug + "-contoh.mp3")
        to_mp3(pw, prev_p)
        cv = os.path.join(OUT, slug + "-cover.png")
        cover("Lagu & Audio · MP3", title, art, bg).save(cv)
        add(slug, category="Lagu & Audio", title=title, description=desc, price=price, subscription_eligible=sub, teacher=teacher,
            material_type="AUDIO", main=main_p, main_mime="audio/mpeg", preview=prev_p, preview_mime="audio/mpeg", cover=cv)

    words = ["Let's learn animals and fruits in English. Listen, and say it together."]
    for w in ["cat", "dog", "bird", "fish", "rabbit", "frog", "cow", "duck", "elephant", "monkey",
              "apple", "banana", "orange", "mango", "grapes", "watermelon", "strawberry", "pineapple"]:
        words += [f"{w}.", f"{w}."]
    words.append("Great job! See you next time.")
    wav = os.path.join(TMP, "la-english.wav")
    speak_wav(words, wav)
    main_p = os.path.join(OUT, "la-english.mp3")
    to_mp3(wav, main_p)
    speak_wav(words[:7], os.path.join(TMP, "la-english-prev.wav"))
    prev_p = os.path.join(OUT, "la-english-contoh.mp3")
    to_mp3(os.path.join(TMP, "la-english-prev.wav"), prev_p)
    cv = os.path.join(OUT, "la-english-cover.png")
    cover("Lagu & Audio · MP3", "English: Animals & Fruits", lambda d: [rabbit(d, 260, 380, 210), apple(d, 520, 230, 90)], MINT).save(cv)
    add("la-english", category="Lagu & Audio", title="Kosakata Inggris: Hewan & Buah",
        description="Audio 18 kata bahasa Inggris (10 hewan, 8 buah), tiap kata diucapkan dua kali dengan jeda untuk menirukan. Dengarkan bersama dan tunjuk gambarnya.",
        price=14000, subscription_eligible=True, teacher="Pak Bayu", material_type="AUDIO",
        main=main_p, main_mime="audio/mpeg", preview=prev_p, preview_mime="audio/mpeg", cover=cv)

    json.dump(manifest, open(os.path.join(OUT, "manifest.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("manifest", len(manifest))


if __name__ == "__main__":
    main()
