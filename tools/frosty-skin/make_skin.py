# Frosty Cemu "Lavender Slate" Wii U skin, built from the Frosty 3D Lavender Slate render
# (same plastic, lighting and parts), rearranged for the Wii U: 16:9 TV and GamePad screens,
# two sticks, ZL/ZR shoulders, and L3 / − / MIC / + / R3 keys.
import json, sys
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont

SRC = Image.open('background.webp').convert('RGB')
W, H = SRC.size  # 1848 x 2448
img = np.asarray(SRC).astype(np.float32)
orig = img.copy()

# ---------- clean plastic synthesis ----------
# Low-frequency body colour from plastic-only areas, plus fine grain from a clean patch.
clean = np.ones((H, W), np.float32)
def unclean(x, y, w, h): clean[max(0, y):y + h, max(0, x):x + w] = 0
unclean(0, 0, W, 40); unclean(0, H - 40, W, 40); unclean(0, 0, 40, H); unclean(W - 40, 0, 40, H)
unclean(205, 120, 1440, 880)          # top screen frame lines
unclean(465, 1075, 920, 700)          # bottom screen frame
unclean(0, 850, 240, 260); unclean(W - 240, 850, 240, 260)   # L / R tabs
unclean(50, 420, 110, 290); unclean(W - 160, 420, 110, 290)  # speakers
unclean(20, 1060, 420, 420)           # stick socket
unclean(40, 1450, 380, 380)           # d-pad
unclean(1390, 1030, 460, 470)         # face buttons
unclean(1500, 1480, 240, 360)         # start/select
unclean(800, 1740, 250, 190)          # turbo
unclean(240, 1960, 1370, 150)         # display strip
unclean(200, 2120, 1450, 230)         # bottom keys + labels
unclean(0, 1020, W, 30)               # seam between halves
small = cv2.resize(img, (W // 4, H // 4), interpolation=cv2.INTER_AREA)
csmall = cv2.resize(clean, (W // 4, H // 4), interpolation=cv2.INTER_NEAREST)
hole = (csmall < 0.5).astype(np.uint8) * 255
filled = cv2.inpaint(np.clip(small, 0, 255).astype(np.uint8), hole, 25, cv2.INPAINT_TELEA).astype(np.float32)
# Smooth only the filled parts' low frequencies; keep the real gradient elsewhere.
lowsmall = cv2.GaussianBlur(filled, (0, 0), 6)
low = cv2.resize(lowsmall, (W, H), interpolation=cv2.INTER_CUBIC)

patch = img[260:900, 320:1520]   # inside the old top-screen frame: plain plastic
grain = patch - cv2.GaussianBlur(patch, (0, 0), 5)
ph, pw = grain.shape[:2]
reps = (H // ph + 2, W // pw + 2)
g2 = np.concatenate([grain, grain[:, ::-1]], 1)
g2 = np.concatenate([g2, g2[::-1]], 0)
gtile = np.tile(g2, (reps[0] // 2 + 1, reps[1] // 2 + 1, 1))[:H, :W]
plastic = low + gtile

def feather_mask(x, y, w, h, f=3):
    m = np.zeros((H, W), np.float32)
    m[y:y + h, x:x + w] = 1
    return cv2.GaussianBlur(m, (0, 0), f)[..., None]

def erase(x, y, w, h, f=2.5):
    global img
    m = feather_mask(x, y, w, h, f)
    img = img * (1 - m) + plastic * m

def paste(src_box, dst_xy, mask=None, f=3):
    """Copy a region of the original render to a new place, feathered."""
    global img
    x, y, w, h = src_box
    dx, dy = dst_xy
    piece = orig[y:y + h, x:x + w]
    if mask is None:
        m = np.ones((h, w), np.float32)
        m[:3, :] = m[-3:, :] = 0; m[:, :3] = m[:, -3:] = 0
    else:
        m = mask
    m = cv2.GaussianBlur(m, (0, 0), f)[..., None]
    region = img[dy:dy + h, dx:dx + w]
    img[dy:dy + h, dx:dx + w] = region * (1 - m) + piece * m

# ---------- remove 3DS-only parts ----------
erase(205, 120, 1440, 880)        # old top screen frame (redrawn at 16:9)
erase(465, 1075, 920, 700)        # old bottom screen frame
erase(1505, 1480, 230, 360)       # START / SELECT
erase(805, 1745, 240, 180)        # turbo
erase(240, 1960, 1370, 150)       # display strip
erase(200, 2285, 1450, 50)        # key labels

# speakers: move up so ZL / ZR fit above L / R
paste((55, 425, 90, 275), (55, 245))
paste((W - 145, 425, 90, 275), (W - 145, 245))
erase(55, 520, 90, 185); erase(W - 145, 520, 90, 185)
# Re-paste the moved speakers in case the erase clipped them.
paste((55, 425, 90, 275), (55, 245))
paste((W - 145, 425, 90, 275), (W - 145, 245))

# ---------- ZL / ZR shoulders (copies of L / R, one step up) ----------
TAB_DY = -250
paste((0, 880, 215, 205), (0, 880 + TAB_DY), f=2)
paste((W - 215, 880, 215, 205), (W - 215, 880 + TAB_DY), f=2)
# The copies picked up a bit of the seam line beside the tabs.
erase(172, 880 + TAB_DY + 132, 80, 88, 2); erase(W - 248, 880 + TAB_DY + 132, 74, 88, 2)

# ---------- right stick socket, mirrored position of the left one ----------
LS = (228, 1266); RS = (W - 228, 1680); SOCK = 178
yy, xx = np.mgrid[-SOCK:SOCK, -SOCK:SOCK]
circ = (np.hypot(xx, yy) < SOCK - 4).astype(np.float32)
paste((LS[0] - SOCK, LS[1] - SOCK, 2 * SOCK, 2 * SOCK), (RS[0] - SOCK, RS[1] - SOCK), mask=circ, f=3)

# ---------- screen frames ----------
def frame(x, y, w, h):
    """The debossed screen frame: dark groove on the top/left, light lip on the bottom/right."""
    global img
    top = [0.83, 0.37, 0.31, 0.37, 0.81]
    left = [0.92, 0.65, 0.56, 0.66, 0.90]
    lip = [1.07, 1.10, 1.11, 1.10, 1.06]
    f = np.ones((H, W), np.float32)
    for i, v in enumerate(top):   f[y - 2 + i, x:x + w] = np.minimum(f[y - 2 + i, x:x + w], v)
    for i, v in enumerate(left):  f[y:y + h, x - 2 + i] = np.minimum(f[y:y + h, x - 2 + i], v)
    for i, v in enumerate(lip):
        f[y + h - 2 + i, x:x + w + 2] = np.where(f[y + h - 2 + i, x:x + w + 2] < 1, f[y + h - 2 + i, x:x + w + 2], v)
        f[y:y + h + 2, x + w - 2 + i] = np.where(f[y:y + h + 2, x + w - 2 + i] < 1, f[y:y + h + 2, x + w - 2 + i], v)
    f = cv2.GaussianBlur(f, (0, 0), 0.6)
    img *= f[..., None]

TV = [224, 166, 1400, 788]
PAD = [468, 1110, 912, 513]
frame(*TV)
frame(*PAD)

# ---------- shoulder labels and bottom keys ----------
out = Image.fromarray(np.clip(img, 0, 255).astype(np.uint8))
arr = np.asarray(out).copy()

def wipe_glyph(x, y, w, h):
    """Remove a light glyph from a dark key face by inpainting it."""
    sub = arr[y:y + h, x:x + w]
    lum = sub.mean(2)
    face = np.median(lum)
    m = (lum > face + 14).astype(np.uint8) * 255
    m = cv2.dilate(m, np.ones((5, 5), np.uint8))
    arr[y:y + h, x:x + w] = cv2.inpaint(np.ascontiguousarray(sub), m, 6, cv2.INPAINT_TELEA)

# Shoulder letters sit near the middle of each tab face.
for (tx, ty) in ((0, 880 + TAB_DY), (W - 215, 880 + TAB_DY)):
    wipe_glyph(tx + 50, ty + 50, 120, 120)
# Key icons.
KEYS_X = [344, 634, 924, 1214, 1504]
KEY_Y = 2226
for kx in KEYS_X:
    wipe_glyph(kx - 70, KEY_Y - 50, 140, 95)

out = Image.fromarray(arr)
d = ImageDraw.Draw(out)
GLYPH = (176, 168, 196)    # light lavender print on the dark keys (sampled from the 3DS skin)
LABEL = (110, 103, 132)    # small grey-violet print under the keys
font_tab = ImageFont.truetype('barlow_medium.ttf', 46)
font_key = ImageFont.truetype('barlow_medium.ttf', 52)
font_lab = ImageFont.truetype('barlow_medium.ttf', 30)

def ctext(xy, t, font, fill, spacing=0):
    if spacing:
        widths = [d.textlength(ch, font=font) for ch in t]
        total = sum(widths) + spacing * (len(t) - 1)
        x = xy[0] - total / 2
        for ch, w in zip(t, widths):
            d.text((x, xy[1]), ch, font=font, fill=fill, anchor='lm')
            x += w + spacing
    else:
        d.text(xy, t, font=font, fill=fill, anchor='mm')

ctext((96, 880 + TAB_DY + 110), 'ZL', font_tab, GLYPH)
ctext((W - 96, 880 + TAB_DY + 110), 'ZR', font_tab, GLYPH)

glyphs = ['L3', '−', None, '+', 'R3']
labels = ['L STICK', 'MINUS', 'MIC', 'PLUS', 'R STICK']
for kx, g, lab in zip(KEYS_X, glyphs, labels):
    if g in ('−', '+'):
        ctext((kx, KEY_Y - 6), g, ImageFont.truetype('barlow_medium.ttf', 84), GLYPH)
    elif g:
        ctext((kx, KEY_Y - 4), g, font_key, GLYPH)
    ctext((kx, 2306), lab, font_lab, LABEL, spacing=4)
ctext((W / 2, 1985), 'FROSTY CEMU', ImageFont.truetype('barlow_medium.ttf', 34), LABEL, spacing=10)
# Microphone icon.
mx, my = KEYS_X[2], KEY_Y - 6
d.rounded_rectangle((mx - 11, my - 30, mx + 11, my + 4), radius=11, fill=GLYPH)
d.arc((mx - 22, my - 18, mx + 22, my + 16), 20, 160, fill=GLYPH, width=4)
d.line((mx, my + 16, mx, my + 26), fill=GLYPH, width=4)
d.line((mx - 10, my + 27, mx + 10, my + 27), fill=GLYPH, width=4)

res = np.asarray(out).astype(np.float32)
# Soften the new print a touch so it sits in the plastic like the original lettering.
res = cv2.GaussianBlur(res, (0, 0), 0.5) * 0.35 + res * 0.65
out = Image.fromarray(np.clip(res, 0, 255).astype(np.uint8))
dst = sys.argv[1]
out.save(dst + '.png')

def r(x, y, w, h): return [int(x), int(y), int(w), int(h)]
info = {
    "name": "Lavender Slate",
    "width": W, "height": H, "tv": TV, "pad": PAD,
    "stickImage": "lavender_slate_stick.png",
    "sticks": [
        {"side": "left", "x": LS[0], "y": LS[1], "radius": 160, "travel": 50},
        {"side": "right", "x": RS[0], "y": RS[1], "radius": 160, "travel": 50},
    ],
    "buttons": {
        "JOYSTICK_LEFT": r(LS[0] - 190, LS[1] - 190, 380, 380),
        "JOYSTICK_RIGHT": r(RS[0] - 190, RS[1] - 190, 380, 380),
        "DPAD": [63, 1475, 330, 330],
        "BUTTON_X": [1541, 1059, 156, 156], "BUTTON_Y": [1413, 1187, 156, 156],
        "BUTTON_A": [1669, 1187, 156, 156], "BUTTON_B": [1541, 1315, 156, 156],
        "BUTTON_L": [0, 876, 200, 210], "BUTTON_R": [W - 200, 876, 200, 210],
        "BUTTON_ZL": [0, 876 + TAB_DY, 200, 210], "BUTTON_ZR": [W - 200, 876 + TAB_DY, 200, 210],
        "BUTTON_L_STICK_CLICK": r(KEYS_X[0] - 115, 2141, 230, 170),
        "BUTTON_MINUS": r(KEYS_X[1] - 115, 2141, 230, 170),
        "BUTTON_BLOW_MIC": r(KEYS_X[2] - 115, 2141, 230, 170),
        "BUTTON_PLUS": r(KEYS_X[3] - 115, 2141, 230, 170),
        "BUTTON_R_STICK_CLICK": r(KEYS_X[4] - 115, 2141, 230, 170),
    },
}
json.dump(info, open(dst + '.json', 'w'), indent=1)
