# -*- coding: utf-8 -*-
"""生成 App 图标：深蓝圆角底 + 薄荷相片框 + 斜向清理笔触。纯本地生成，无网络。"""
import os

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                   "res", "mipmap-xxxhdpi", "ic_launcher.png")
S = 192

def write_solid(path, w, h, rgb):
    import zlib, struct
    raw = b""
    row = bytes(rgb) * w
    for _ in range(h):
        raw += b"\x00" + row
    def chunk(t, d):
        c = struct.pack(">I", len(d)) + t + d
        return c + struct.pack(">I", zlib.crc32(t + d) & 0xffffffff)
    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(raw, 9))
    png += chunk(b"IEND", b"")
    open(path, "wb").write(png)

try:
    from PIL import Image, ImageDraw
    im = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle((0, 0, S - 1, S - 1), radius=42, fill=(11, 18, 32, 255))
    d.rounded_rectangle((8, 8, S - 9, S - 9), radius=36, outline=(34, 53, 79, 255), width=2)
    # 相片框
    d.rounded_rectangle((38, 44, 154, 140), radius=12, fill=(21, 32, 54, 255),
                        outline=(92, 225, 198, 255), width=5)
    d.ellipse((56, 62, 82, 88), fill=(92, 225, 198, 255))
    d.polygon([(48, 128), (92, 88), (122, 116), (140, 100), (140, 130), (48, 130)],
              fill=(53, 92, 110, 255))
    # 清理笔触
    d.line((112, 150, 156, 106), fill=(255, 123, 114, 255), width=9)
    d.ellipse((148, 98, 168, 118), fill=(255, 123, 114, 255))
    im.convert("RGB").save(OUT, "PNG")
    print("icon(PIL) ->", OUT)
except ImportError:
    write_solid(OUT, S, S, (11, 18, 32))
    print("icon(fallback solid) ->", OUT)
