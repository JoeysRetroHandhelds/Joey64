"""Google Play feature graphic (1024 x 500): the approved TV banner A layout (icon yellow, J64 letters with the icon's
navy shadow, JOEY64 wordmark beside it) drawn larger and centred, so Play's crops keep it whole.
Run: python build_feature_graphic.py  (needs Pillow). Writes out/joey64-feature-graphic.png."""
from pathlib import Path
from PIL import Image

HERE = Path(__file__).parent
OUT = HERE / "out"
YELLOW = (0xF9, 0xD0, 0x36, 255)
K = 2
W, H = 1024 * K, 500 * K
ICON, GAP, WORD = 370 * K, 24 * K, 480 * K

icon = Image.open(OUT / "joey64-icon-512.png").convert("RGBA")
icon.putdata([(r, g, b, 0) if abs(r - YELLOW[0]) + abs(g - YELLOW[1]) + abs(b - YELLOW[2]) < 40 or a < 255 else (r, g, b, a)
              for r, g, b, a in icon.get_flattened_data()])
icon = icon.resize((ICON, ICON), Image.LANCZOS)
word = Image.open(OUT / "joey64-wordmark.png").convert("RGBA")
word = word.resize((WORD, round(word.height * WORD / word.width)), Image.LANCZOS)

img = Image.new("RGBA", (W, H), YELLOW)
x = (W - (icon.width + GAP + word.width)) // 2
img.alpha_composite(icon, (x, (H - icon.height) // 2))
img.alpha_composite(word, (x + icon.width + GAP, (H - word.height) // 2))
img = img.resize((1024, 500), Image.LANCZOS).convert("RGB")
img.save(OUT / "joey64-feature-graphic.png")
print("ok", img.size)
