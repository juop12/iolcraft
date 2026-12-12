"""Draw the original 64x64 'Chiqui Thanos' player skin (stdlib only).

Usage: python3 make_chiqui_thanos_skin.py OUT.png [PREVIEW.png]
Layout = standard Minecraft player skin (wide arms). Edit the colors/pixels below,
or paint over the PNG in any editor (keep it 64x64).
"""
import struct, sys, zlib

W = H = 64
img = [[(0, 0, 0, 0)] * W for _ in range(H)]

PURPLE = (142, 104, 170, 255)
PURPLE_DARK = (104, 72, 130, 255)
HAIR = (38, 30, 28, 255)
EYE_WHITE = (240, 240, 240, 255)
EYE = (40, 70, 120, 255)
MOUTH = (80, 40, 70, 255)
SKY = (117, 170, 219, 255)    # Argentina sky blue
WHITE = (245, 245, 245, 255)
GOLD = (222, 172, 40, 255)
GOLD_DARK = (170, 120, 20, 255)
GEMS = [(230, 40, 40, 255), (40, 90, 230, 255), (240, 220, 40, 255),
        (250, 130, 20, 255), (40, 200, 70, 255), (150, 50, 200, 255)]
SHORTS = (20, 20, 30, 255)
SOCK = (245, 245, 245, 255)
SHOE = (15, 15, 15, 255)


def rect(x, y, w, h, c):
    for yy in range(y, y + h):
        for xx in range(x, x + w):
            img[yy][xx] = c


def px(x, y, c):
    img[y][x] = c


def box(ox, oy, w, h, d, faces):
    """Fill every face of a skin box. faces(name, x, y, fw, fh) colors one face."""
    layout = {
        "top": (ox + d, oy, w, d), "bottom": (ox + d + w, oy, w, d),
        "right": (ox, oy + d, d, h), "front": (ox + d, oy + d, w, h),
        "left": (ox + d + w, oy + d, d, h), "back": (ox + d + w + d, oy + d, w, h),
    }
    for name, (x, y, fw, fh) in layout.items():
        faces(name, x, y, fw, fh)


# ---- Head: purple Thanos skin, dark slicked-back hair, chin ridges ----
def head(name, x, y, w, h):
    rect(x, y, w, h, PURPLE)
    if name == "top":
        rect(x, y, w, h, HAIR)
    elif name in ("right", "left", "back"):
        rect(x, y, w, 3 if name != "back" else 5, HAIR)
    elif name == "front":
        rect(x, y, w, 2, HAIR)                         # hairline
        rect(x + 1, y + 3, 2, 1, HAIR); rect(x + 5, y + 3, 2, 1, HAIR)   # eyebrows
        px(x + 1, y + 4, EYE_WHITE); px(x + 2, y + 4, EYE)
        px(x + 5, y + 4, EYE); px(x + 6, y + 4, EYE_WHITE)
        rect(x + 2, y + 6, 4, 1, MOUTH)                # big grin
        for cx in (2, 3, 4, 5):                        # Thanos chin ridges
            px(x + cx, y + 7, PURPLE_DARK)
box(0, 0, 8, 8, 8, head)

# ---- Body: Argentina jersey (vertical sky-blue/white stripes) ----
def body(name, x, y, w, h):
    for i in range(w):
        rect(x + i, y, 1, h, SKY if (i // 2) % 2 == 0 else WHITE)
    if name == "front":
        rect(x + 3, y, 2, 1, PURPLE)                   # neck
        px(x + 5, y + 2, GOLD)                         # little gold badge
box(16, 16, 8, 12, 4, body)

# ---- Arms: right arm = purple arm in sky-blue sleeve; left arm = gold gauntlet ----
def right_arm(name, x, y, w, h):
    rect(x, y, w, h, PURPLE)
    if name != "bottom":
        rect(x, y, w, 4 if name != "top" else h, SKY)
box(40, 16, 4, 12, 4, right_arm)

def left_arm(name, x, y, w, h):
    rect(x, y, w, h, PURPLE)
    if name == "top":
        rect(x, y, w, h, SKY); return
    rect(x, y, w, 4, SKY)                              # sleeve
    if name != "bottom":
        rect(x, y + 6, w, 6, GOLD)                     # gauntlet
        rect(x, y + 6, w, 1, GOLD_DARK)
    else:
        rect(x, y, w, h, GOLD)
    if name == "front":                                # six gems
        for i, g in enumerate(GEMS):
            px(x + (i % 3) + (0 if i < 3 else 1), y + 8 + (i // 3) * 2, g)
box(32, 48, 4, 12, 4, left_arm)

# ---- Legs: black shorts, white socks, black boots ----
def leg(name, x, y, w, h):
    rect(x, y, w, h, PURPLE)
    if name == "top":
        rect(x, y, w, h, SHORTS); return
    if name == "bottom":
        rect(x, y, w, h, SHOE); return
    rect(x, y, w, 5, SHORTS)
    rect(x, y + 7, w, 3, SOCK)
    rect(x, y + 10, w, 2, SHOE)
box(0, 16, 4, 12, 4, leg)
box(16, 48, 4, 12, 4, leg)


def write_png(path, pixels, w, h):
    raw = b"".join(b"\x00" + b"".join(bytes(pixels[y][x]) for x in range(w)) for y in range(h))
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    open(path, "wb").write(b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b""))


write_png(sys.argv[1], img, W, H)

if len(sys.argv) > 2:  # front-view preview, 10x scale, for checking the design
    S = 10
    parts = [  # (src x, src y, w, h, dst x, dst y) of front faces
        (8, 8, 8, 8, 4, 0), (20, 20, 8, 12, 4, 8),
        (44, 20, 4, 12, 0, 8), (36, 52, 4, 12, 12, 8),
        (4, 20, 4, 12, 4, 20), (20, 52, 4, 12, 8, 20)]
    pw, ph = 16 * S, 32 * S
    prev = [[(255, 255, 255, 255)] * pw for _ in range(ph)]
    for sx, sy, w, h, dx, dy in parts:
        for yy in range(h * S):
            for xx in range(w * S):
                prev[dy * S + yy][dx * S + xx] = img[sy + yy // S][sx + xx // S]
    write_png(sys.argv[2], prev, pw, ph)
