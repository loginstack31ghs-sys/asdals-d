#!/usr/bin/env python3
"""Resource pack üretir (Pillow gerekir):  python3 tools/build_pack.py  ->  dist/SeaSMP-pack.zip + SHA-1"""
import hashlib, json, pathlib, shutil, zipfile
from PIL import Image, ImageDraw

ROOT = pathlib.Path(__file__).resolve().parent.parent
PACK = ROOT / "resourcepack"

def write(path, data):
    p = PACK / path
    p.parent.mkdir(parents=True, exist_ok=True)
    if isinstance(data, Image.Image):
        data.save(p)
    else:
        p.write_text(json.dumps(data, indent=2), encoding="utf-8")

# Tek renk "terracotta" paleti: her menüye ayrı arka plan
MENUS = {"main": (87, 91, 91), "bilgi": (152, 94, 67), "kaptan": (74, 60, 91), "claim": (76, 83, 42),
         "build": (162, 84, 38), "spawner": (118, 70, 86), "sat": (103, 117, 53), "balik": (87, 91, 120),
         "binek": (86, 91, 91), "ihale": (135, 107, 56)}

def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c) + (255,)

def background(name, c):
    img = Image.new("RGBA", (176, 222), shade(c, 1.0))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 175, 221], outline=shade(c, 0.45))
    d.rectangle([4, 3, 171, 15], fill=shade(c, 0.55))        # başlık bandı
    d.line([4, 16, 171, 16], fill=(233, 190, 90, 255))       # başlık çizgisi
    for y0, rows in ((17, 6), (139, 3), (197, 1)):
        for r in range(rows):
            for col in range(9):
                x, y = 7 + col * 18, y0 + r * 18
                d.rectangle([x, y, x + 17, y + 17], fill=shade(c, 0.72), outline=shade(c, 0.55))
    write(f"assets/seasmp/textures/gui/{name}.png", img)

def icon(name, color, shape):
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    fill, edge, w = shade(color, 1), shade(color, 0.5), (245, 240, 225, 255)
    d.rectangle([1, 1, 14, 14], fill=fill, outline=edge)
    s = {
        "book": lambda: (d.rectangle([4, 3, 11, 12], fill=w), d.line([6, 3, 6, 12], fill=edge)),
        "flag": lambda: (d.line([5, 3, 5, 12], fill=w), d.polygon([(6, 3), (12, 5), (6, 8)], fill=w)),
        "bricks": lambda: [d.rectangle([x, y, x + 3, y + 2], fill=w) for x, y in ((3, 4), (9, 4), (6, 8), (3, 11))],
        "cage": lambda: [d.line([x, 3, x, 12], fill=w) for x in (4, 7, 10, 12)],
        "coin": lambda: (d.ellipse([3, 3, 12, 12], fill=(240, 196, 60, 255)), d.line([7, 5, 7, 10], fill=edge)),
        "fish": lambda: (d.ellipse([3, 5, 10, 10], fill=w), d.polygon([(10, 8), (13, 4), (13, 11)], fill=w)),
        "horse": lambda: d.polygon([(5, 12), (7, 8), (4, 6), (8, 3), (11, 5), (10, 9), (11, 12)], fill=w),
        "boat": lambda: (d.polygon([(2, 9), (13, 9), (11, 12), (4, 12)], fill=w), d.polygon([(8, 3), (8, 8), (12, 8)], fill=w)),
        "lamp": lambda: (d.rectangle([5, 5, 10, 11], fill=(255, 210, 90, 255)), d.line([6, 3, 9, 3], fill=w)),
        "bolt": lambda: d.polygon([(9, 2), (4, 9), (7, 9), (6, 13), (12, 6), (8, 6)], fill=(255, 235, 80, 255)),
        "lock": lambda: (d.arc([5, 3, 10, 9], 180, 360, fill=w), d.rectangle([4, 7, 11, 12], fill=w)),
        "check": lambda: d.line([(3, 8), (6, 11), (12, 4)], fill=w, width=2),
        "cross": lambda: (d.line([4, 4, 11, 11], fill=w, width=2), d.line([11, 4, 4, 11], fill=w, width=2)),
        "pen": lambda: d.line([4, 12, 12, 4], fill=w, width=3),
    }
    s[shape]()
    write(f"assets/seasmp/textures/item/{name}.png", img)
    write(f"assets/seasmp/models/item/{name}.json", {"parent": "minecraft:item/generated", "textures": {"layer0": f"seasmp:item/{name}"}})
    write(f"assets/seasmp/items/{name}.json", {"model": {"type": "minecraft:model", "model": f"seasmp:item/{name}"}})

ICONS = {"bilgi": ((152, 94, 67), "book"), "claim": ((76, 83, 42), "flag"), "build": ((162, 84, 38), "bricks"),
         "spawner": ((118, 70, 86), "cage"), "sat": ((103, 117, 53), "coin"), "balik": ((87, 91, 120), "fish"),
         "binek": ((86, 91, 91), "horse"), "coin": ((135, 107, 56), "coin"), "kaptan1": ((76, 83, 42), "boat"),
         "liman": ((162, 84, 38), "lamp"), "storm": ((74, 60, 91), "bolt"), "locked": ((87, 91, 91), "lock"),
         "ok": ((103, 117, 53), "check"), "no": ((143, 61, 47), "cross"), "wand": ((74, 60, 91), "pen"), "ihale": ((135, 107, 56), "coin")}

shutil.rmtree(PACK, ignore_errors=True)
write("pack.mcmeta", {"pack": {"description": "SeaSMP menuleri", "min_format": 75, "max_format": 75}})
providers = [{"type": "space", "advances": {"\uf801": -8, "\uf802": -169}}]
for i, (name, color) in enumerate(MENUS.items()):
    background(name, color)
    providers.append({"type": "bitmap", "file": f"seasmp:gui/{name}.png", "ascent": 13, "height": 222,
                      "chars": [chr(0xE000 + i)]})
write("assets/minecraft/font/default.json", {"providers": providers})
for name, (color, shape) in ICONS.items():
    icon("icon_" + name, color, shape)

out = ROOT / "dist" / "SeaSMP-pack.zip"
out.parent.mkdir(exist_ok=True)
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for f in sorted(PACK.rglob("*")):
        if f.is_file():   # sabit zaman damgası -> aynı içerik = aynı SHA-1
            info = zipfile.ZipInfo(f.relative_to(PACK).as_posix(), (2026, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(info, f.read_bytes())
print(out, "SHA-1:", hashlib.sha1(out.read_bytes()).hexdigest())
