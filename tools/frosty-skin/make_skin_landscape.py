# Frosty Cemu "Lavender Slate" landscape skin: TV only, for games that don't need the GamePad
# screen. Built from the same Frosty 3D render (body, sockets, d-pad, face buttons, shoulders)
# and the portrait Wii U skin (ZL/ZR and the bottom keys), on a landscape shell.
import json, sys
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont

orig = np.asarray(Image.open('background.webp').convert('RGB')).astype(np.float32)
port = np.asarray(Image.open(sys.argv[1] + '.png').convert('RGB')).astype(np.float32)  # portrait skin
OH, OW = orig.shape[:2]          # 2448 x 1848 (portrait)
W, H = 2448, 1848                # landscape

# ---------- plastic: low-frequency light + fine grain ----------
clean = np.ones((OH, OW), np.float32)
def unclean(x, y, w, h): clean[max(0, y):y + h, max(0, x):x + w] = 0
for b in [(0, 0, OW, 40), (0, OH - 40, OW, 40), (0, 0, 40, OH), (OW - 40, 0, 40, OH), (205, 120, 1440, 880),
          (465, 1075, 920, 700), (0, 850, 240, 260), (OW - 240, 850, 240, 260), (50, 420, 110, 290),
          (OW - 160, 420, 110, 290), (20, 1060, 420, 420), (40, 1450, 380, 380), (1390, 1030, 460, 470),
          (1500, 1480, 240, 360), (800, 1740, 250, 190), (240, 1960, 1370, 150), (200, 2120, 1450, 230),
          (0, 1020, OW, 30)]:
    unclean(*b)
small = cv2.resize(orig, (OW // 4, OH // 4), interpolation=cv2.INTER_AREA)
cs = cv2.resize(clean, (OW // 4, OH // 4), interpolation=cv2.INTER_NEAREST)
filled = cv2.inpaint(np.clip(small, 0, 255).astype(np.uint8), (cs < .5).astype(np.uint8) * 255, 25,
                     cv2.INPAINT_TELEA).astype(np.float32)
low_o = cv2.GaussianBlur(filled, (0, 0), 6)
# Same top-left light, stretched onto the landscape shell.
low = cv2.resize(cv2.GaussianBlur(low_o, (0, 0), 10), (W, H), interpolation=cv2.INTER_CUBIC)
patch = orig[260:900, 320:1520]
grain = patch - cv2.GaussianBlur(patch, (0, 0), 5)
g2 = np.concatenate([grain, grain[:, ::-1]], 1); g2 = np.concatenate([g2, g2[::-1]], 0)
gt = np.tile(g2, (H // g2.shape[0] + 1, W // g2.shape[1] + 1, 1))[:H, :W]
img = low + gt
low_src = cv2.resize(low_o, (OW, OH), interpolation=cv2.INTER_CUBIC)   # light at the parts' old places

def relit(src, sx, sy, w, h, dx, dy):
    """A part moved to a new place, with the old place's light swapped for the new one's."""
    return src[sy:sy + h, sx:sx + w] - low_src[sy:sy + h, sx:sx + w] + low[dy:dy + h, dx:dx + w]

# ---------- shell edges and corners from the original ----------
C = 180
def put(dst, piece, x, y, f=2.5, mask=None):
    h, w = piece.shape[:2]
    m = np.ones((h, w), np.float32) if mask is None else mask.astype(np.float32)
    if mask is None:
        m[:3] = m[-3:] = 0; m[:, :3] = m[:, -3:] = 0
    m = cv2.GaussianBlur(m, (0, 0), f)[..., None]
    dst[y:y + h, x:x + w] = dst[y:y + h, x:x + w] * (1 - m) + piece * m

def edge_mask(h, w, side):
    """Opaque on the outer side of an edge strip, fading towards the inside."""
    m = np.ones((h, w), np.float32)
    ramp = np.clip(np.linspace(1.6, -0.6, {'t': h, 'b': h, 'l': w, 'r': w}[side]), 0, 1)
    if side == 't': m *= ramp[:, None]
    if side == 'b': m *= ramp[::-1][:, None]
    if side == 'l': m *= ramp[None, :]
    if side == 'r': m *= ramp[::-1][None, :]
    return m

E = 60
top = orig[:E, 300:1500]; bot = orig[OH - E:, 300:1500]
left = orig[1150:2100, :E]; right = orig[1150:2100, OW - E:]
def stretch(a, w=None, h=None):
    return cv2.resize(a, (w or a.shape[1], h or a.shape[0]), interpolation=cv2.INTER_LINEAR)
put(img, stretch(top, w=W - 2 * C), C, 0, 1, edge_mask(E, W - 2 * C, 't'))
put(img, stretch(bot, w=W - 2 * C), C, H - E, 1, edge_mask(E, W - 2 * C, 'b'))
put(img, stretch(left, h=H - 2 * C), 0, C, 1, edge_mask(H - 2 * C, E, 'l'))
put(img, stretch(right, h=H - 2 * C), W - E, C, 1, edge_mask(H - 2 * C, E, 'r'))
yy, xx = np.mgrid[0:C, 0:C]
cm = np.clip((np.hypot(C - xx, C - yy) - (C - 95)) / 25, 0, 1)   # outer ring of each corner
put(img, orig[:C, :C], 0, 0, 1, cm)
put(img, orig[:C, OW - C:], W - C, 0, 1, cm[:, ::-1])
put(img, orig[OH - C:, :C], 0, H - C, 1, cm[::-1])
put(img, orig[OH - C:, OW - C:], W - C, H - C, 1, cm[::-1, ::-1])

# ---------- parts ----------
S = 178
yy, xx = np.mgrid[-S:S, -S:S]
circ = (np.hypot(xx, yy) < S - 4).astype(np.float32)
def socket(cx, cy):
    put(img, relit(orig, 228 - S, 1266 - S, 2 * S, 2 * S, cx - S, cy - S), cx - S, cy - S, 3, circ)

def tab(src, sx, sy, dx, dy):
    # Only the tab and its cut-out, not the plastic beside it.
    m = np.zeros((205, 215), np.float32)
    if sx == 0: m[16:188, :176] = 1
    else: m[16:188, 40:] = 1
    put(img, relit(src, sx, sy, 215, 205, dx, dy), dx, dy, 2, m)

LS, RS = (228, 800), (W - 228, 1290)
DP, AB = (228, 1290), (W - 229, 800)
TV = [444, 150, 1560, 878]

tab(port, 0, 630, 0, 150)            # ZL
tab(orig, 0, 880, 0, 390)            # L
tab(port, OW - 215, 630, W - 215, 150)  # ZR
tab(orig, OW - 215, 880, W - 215, 390)  # R
socket(*LS); socket(*RS)
put(img, relit(orig, 40, 1450, 380, 380, DP[0] - 188, DP[1] - 190), DP[0] - 188, DP[1] - 190, 3)
ab_y, ab_x = np.mgrid[0:445, 0:445]
ab_mask = (np.hypot(ab_x - 224, ab_y - 225) < 212).astype(np.float32)
put(img, relit(orig, 1395, 1040, 445, 445, AB[0] - 224, AB[1] - 225), AB[0] - 224, AB[1] - 225, 3, ab_mask)
# speakers
put(img, relit(orig, 55, 425, 90, 275, 183, 1530), 183, 1530, 2)
put(img, relit(orig, OW - 145, 425, 90, 275, W - 273, 1530), W - 273, 1530, 2)

# bottom keys (with their labels) from the portrait skin
PKX = [344, 634, 924, 1214, 1504]
KX = [W // 2 + (i - 2) * 250 for i in range(5)]
KY = 1250
for px, kx in zip(PKX, KX):
    put(img, relit(port, px - 125, 2120, 250, 215, kx - 125, KY - 106), kx - 125, KY - 106, 3)

# ---------- TV frame ----------
def frame(x, y, w, h):
    global img
    topp = [0.83, 0.37, 0.31, 0.37, 0.81]; leftp = [0.92, 0.65, 0.56, 0.66, 0.90]
    lip = [1.07, 1.10, 1.11, 1.10, 1.06]
    f = np.ones((H, W), np.float32)
    for i, v in enumerate(topp): f[y - 2 + i, x:x + w] = np.minimum(f[y - 2 + i, x:x + w], v)
    for i, v in enumerate(leftp): f[y:y + h, x - 2 + i] = np.minimum(f[y:y + h, x - 2 + i], v)
    for i, v in enumerate(lip):
        r = f[y + h - 2 + i, x:x + w + 2]; f[y + h - 2 + i, x:x + w + 2] = np.where(r < 1, r, v)
        c = f[y:y + h + 2, x + w - 2 + i]; f[y:y + h + 2, x + w - 2 + i] = np.where(c < 1, c, v)
    img *= cv2.GaussianBlur(f, (0, 0), 0.6)[..., None]
frame(*TV)

out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
d = ImageDraw.Draw(out)
LABEL = (110, 103, 132)
font = ImageFont.truetype('barlow_medium.ttf', 34)
t = 'FROSTY CEMU'
widths = [d.textlength(ch, font=font) for ch in t]
x = W / 2 - (sum(widths) + 10 * (len(t) - 1)) / 2
for ch, w in zip(t, widths):
    d.text((x, 1560), ch, font=font, fill=LABEL, anchor='lm'); x += w + 10
res = np.asarray(out).astype(np.float32)
res = cv2.GaussianBlur(res, (0, 0), 0.5) * 0.35 + res * 0.65
Image.fromarray(np.clip(res, 0, 255).astype(np.uint8)).save(sys.argv[2] + '.png')

def r(x, y, w, h): return [int(x), int(y), int(w), int(h)]
info = {
    "name": "Lavender Slate (TV only)",
    "width": W, "height": H, "tv": TV, "pad": [W - 444 - 480, 150 + 878 - 270, 480, 270],
    "tvOnly": True,
    "stickImage": "lavender_slate_stick.png",
    "sticks": [{"side": "left", "x": LS[0], "y": LS[1], "radius": 160, "travel": 50},
               {"side": "right", "x": RS[0], "y": RS[1], "radius": 160, "travel": 50}],
    "buttons": {
        "JOYSTICK_LEFT": r(LS[0] - 190, LS[1] - 190, 380, 380),
        "JOYSTICK_RIGHT": r(RS[0] - 190, RS[1] - 190, 380, 380),
        "DPAD": r(DP[0] - 165, DP[1] - 165, 330, 330),
        "BUTTON_X": r(AB[0] - 78, AB[1] - 206, 156, 156), "BUTTON_Y": r(AB[0] - 206, AB[1] - 78, 156, 156),
        "BUTTON_A": r(AB[0] + 50, AB[1] - 78, 156, 156), "BUTTON_B": r(AB[0] - 78, AB[1] + 50, 156, 156),
        "BUTTON_ZL": [0, 150, 200, 210], "BUTTON_L": [0, 390, 200, 210],
        "BUTTON_ZR": [W - 200, 150, 200, 210], "BUTTON_R": [W - 200, 390, 200, 210],
        "BUTTON_L_STICK_CLICK": r(KX[0] - 115, KY - 85, 230, 170),
        "BUTTON_MINUS": r(KX[1] - 115, KY - 85, 230, 170),
        "BUTTON_BLOW_MIC": r(KX[2] - 115, KY - 85, 230, 170),
        "BUTTON_PLUS": r(KX[3] - 115, KY - 85, 230, 170),
        "BUTTON_R_STICK_CLICK": r(KX[4] - 115, KY - 85, 230, 170),
    },
}
json.dump(info, open(sys.argv[2] + '.json', 'w'), indent=1)
