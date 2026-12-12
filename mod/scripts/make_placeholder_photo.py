"""Write a 64x64 placeholder PNG (stdlib only). Usage: python3 make_placeholder_photo.py OUT.png"""
import struct, sys, zlib

W = H = 64

def pixel(x, y):
    # Blue-to-purple gradient with a white border and a yellow "smiley".
    if x < 2 or y < 2 or x >= W - 2 or y >= H - 2:
        return (255, 255, 255, 255)
    cx, cy = x - 32, y - 32
    if 20 <= y <= 26 and (18 <= x <= 24 or 40 <= x <= 46):          # eyes
        return (30, 30, 30, 255)
    if 300 <= cx * cx + cy * cy <= 420 and y > 34:                    # mouth
        return (30, 30, 30, 255)
    if cx * cx + cy * cy <= 26 * 26:                                  # face
        return (255, 215, 64, 255)
    return (40 + x * 2, 60, 200 - y, 255)

raw = b"".join(b"\x00" + b"".join(bytes(pixel(x, y)) for x in range(W)) for y in range(H))

def chunk(tag, data):
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 6, 0, 0, 0)) \
    + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")
open(sys.argv[1], "wb").write(png)
