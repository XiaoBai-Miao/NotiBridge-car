from PIL import Image, ImageDraw
import os

SRC = r"C:\Users\ZJZ\Downloads\app_icon.png"
RES = r"D:\backup\1\NotiBridge\ancs\src\main\res"

# Android adaptive/legacy launcher icon sizes per density
sizes = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

src = Image.open(SRC).convert("RGBA")
# Center-crop to square (already square, but be safe)
w, h = src.size
side = min(w, h)
src = src.crop(((w - side) // 2, (h - side) // 2,
                (w + side) // 2, (h + side) // 2))

for density, px in sizes.items():
    out_dir = os.path.join(RES, f"mipmap-{density}")
    os.makedirs(out_dir, exist_ok=True)
    # Render at 4x for smooth antialiasing
    scale = 4
    big = src.resize((px * scale, px * scale), Image.LANCZOS)
    mask = Image.new("L", (px * scale, px * scale), 0)
    draw = ImageDraw.Draw(mask)
    # Rounded rectangle with ~22% corner radius (squircle-ish)
    radius = int(px * scale * 0.22)
    draw.rounded_rectangle((0, 0, px * scale - 1, px * scale - 1),
                           radius=radius, fill=255)
    big.putalpha(mask)
    out = big.resize((px, px), Image.LANCZOS)
    out.save(os.path.join(out_dir, "ic_launcher.png"), "PNG")
    out.save(os.path.join(out_dir, "ic_launcher_round.png"), "PNG")
    print(f"{density}: {px}x{px}")

print("All rounded launcher icons generated.")
