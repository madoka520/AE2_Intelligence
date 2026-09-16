r"""模拟器 v4：实测拓扑版（138x100 横版, 15 节点 14 边, 波次并行生长 0.133s/波）。"""
from PIL import Image, ImageDraw
import math

import os
# 工作目录(视频片段/帧不入库——版权素材): 帧抽取方法见 README.md; 可用环境变量覆盖
BASE = os.environ.get('AE2I_LOT_BASE', r'C:/Users/Administrator/AppData/Local/.zcode/repos/_extracted/madoka-law-of-cycles')

PAT_W, PAT_H = 138, 100
NODES = [
    [8, 76, 11, 6, 3], [57, 80, 7, 3], [32, 62, 4],
    [86, 15, 3], [93, 21, 3], [82, 24, 3], [89, 29, 3],
    [97, 29, 3], [112, 32, 3], [104, 35, 3],
    [121, 8, 3], [129, 50, 3],
    [47, 31, 3],
    [67, 83, 3], [52, 90, 3],
]  # 实测映射后做过最小间距松弛(>=8.5 设计px, 枢纽>=10.5)——实测原间距 3px 在 0.48 档糊团
EDGES = [
    [0, 2, 0],
    [1, 2, 1], [2, 12, 1],
    [1, 13, 2], [1, 14, 2], [5, 12, 2],
    [4, 5, 3], [5, 6, 3],
    [3, 4, 4], [6, 7, 4],
    [7, 9, 5],
    [8, 9, 6],
    [8, 10, 7], [8, 11, 7],
]

CYCLE = 3700
FLASH_W = 70
SETTLE = 130
LINES_START = 340
WAVE_STEP = 133
EDGE_DRAW = 180
BREATH_START = 1550
BREATH_PERIOD = 1700
FADE_START = 3300
FADE = 400

FLUIX = (0, 229, 208)
LINE_C = (46, 156, 147)
WHITE = (255, 255, 255)
BG = (10, 14, 20)

S = 3
W, H = PAT_W * S, PAT_H * S

def clamp(a):
    return max(0, min(255, int(a)))

def bline(d, x0, y0, x1, y1, col, a):
    a = clamp(a)
    if a <= 0:
        return
    fill = col + (a,)
    dx, dy = abs(x1 - x0), abs(y1 - y0)
    sx = 1 if x0 < x1 else -1
    sy = 1 if y0 < y1 else -1
    err = dx - dy
    x, y = x0, y0
    while True:
        d.rectangle((x, y, x + 1, y + 1), fill=fill)
        if x == x1 and y == y1:
            break
        e2 = 2 * err
        if e2 > -dy:
            err -= dy; x += sx
        if e2 < dx:
            err += dx; y += sy

def bcircle(d, cx, cy, r, col, a):
    a = clamp(a)
    if a <= 0:
        return
    fill = col + (a,)
    x, y = r, 0
    err = 1 - r
    while x >= y:
        for (qx, qy) in [(cx+x, cy+y), (cx+y, cy+x), (cx-y, cy+x), (cx-x, cy+y),
                         (cx-x, cy-y), (cx-y, cy-x), (cx+y, cy-x), (cx+x, cy-y)]:
            d.rectangle((qx, qy, qx + 1, qy + 1), fill=fill)
        y += 1
        if err < 0:
            err += 2 * y + 1
        else:
            x -= 1
            err += 2 * (y - x) + 1

def frame(t):
    base = Image.new('RGBA', (W, H), BG + (255,))
    ov = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(ov)
    scale = S
    nx = [round(n[0] * scale) for n in NODES]
    ny = [round(n[1] * scale) for n in NODES]

    master = int(255 * (1 - (t - FADE_START) / FADE)) if t >= FADE_START else 255
    if master <= 0:
        return base
    line_a = 235 * master // 255

    if t >= LINES_START:
        for e in EDGES:
            delay = LINES_START + e[2] * WAVE_STEP
            p = (t - delay) / EDGE_DRAW
            if p <= 0:
                continue
            p = min(1.0, p)
            ax, ay = nx[e[0]], ny[e[0]]
            bx, by = nx[e[1]], ny[e[1]]
            ex, ey = round(ax + (bx - ax) * p), round(ay + (by - ay) * p)
            bline(d, ax, ay, ex, ey, LINE_C, line_a)
            if p < 1:
                q = max(0.0, p - 0.1)
                tx, ty = round(ax + (bx - ax) * q), round(ay + (by - ay) * q)
                bline(d, tx, ty, ex, ey, FLUIX, master)

    settleEnd = FLASH_W + SETTLE
    for i, n in enumerate(NODES):
        cx, cy = nx[i], ny[i]
        if t < FLASH_W:
            wa = round(255 * t / FLASH_W); ca = 0
        elif t < settleEnd:
            s = (t - FLASH_W) / SETTLE
            wa = round(255 * (1 - s)); ca = round(255 * s)
        else:
            wa = 0
            breathe = 1.0 if t < BREATH_START else 0.86 + 0.14 * math.sin((t + i * 137) * math.pi * 2 / BREATH_PERIOD)
            ca = round(255 * breathe)
        wa = wa * master // 255; ca = ca * master // 255
        if wa <= 0 and ca <= 0:
            continue
        if i == 0 and t >= BREATH_START:
            gr = max(3, round(n[2] * scale) + 2)
            bcircle(d, cx, cy, gr, FLUIX, 55 * master // 255)
        dot = max(2, round(2 * scale)) if len(n) > 3 else 1
        for col, a in ((WHITE, wa), (FLUIX, ca)):
            if a <= 0:
                continue
            for k in range(2, len(n)):
                r = round(n[k] * scale)
                if r < 2:
                    r = 2 if k == 2 else None
                if r is None:
                    continue
                bcircle(d, cx, cy, r, col, a)
            d.rectangle((cx - dot//2, cy - dot//2, cx - dot//2 + dot, cy - dot//2 + dot), fill=col + (clamp(a),))

    return Image.alpha_composite(base, ov)

if __name__ == '__main__':
    times = [10, 40, 80, 200, 340, 500, 700, 900, 1100, 1300, 1450, 1800, 2600, 3500, 3680]
    cols = 5
    LBL = 24
    rows = (len(times) + cols - 1) // cols
    sheet = Image.new('RGB', (cols * (W + 6), rows * (H + LBL + 6)), (40, 40, 40))
    from PIL import ImageDraw as ID
    dd = ID.Draw(sheet)
    for i, t in enumerate(times):
        f = frame(t).convert('RGB')
        cx0, cy0 = (i % cols) * (W + 6), (i // cols) * (H + LBL + 6)
        sheet.paste(f, (cx0, cy0 + LBL))
        dd.text((cx0 + 8, cy0 + 4), 't=%dms' % t, fill=(255, 255, 0))
    out = BASE + '/sim_strip.png'
    sheet.save(out)
    print('strip:', sheet.size, '->', out)
