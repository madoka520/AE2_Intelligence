r"""帧间差分提取：
A. 闪现结构：post-flash 持续亮 - 闪前基线 → 圆环位置（聚类+径向剖面）
B. 生长序列：每拨突增帧的新增像素 → 聚类 → 连线段的时序坐标
输出：控制台报告 + diff_flash.png / diff_bursts.png 可视化
"""
from PIL import Image, ImageDraw
from collections import deque
import glob, math

import os
# 工作目录(视频片段/帧不入库——版权素材): 帧抽取方法见 README.md; 可用环境变量覆盖
BASE = os.environ.get('AE2I_LOT_BASE', r'C:/Users/Administrator/AppData/Local/.zcode/repos/_extracted/madoka-law-of-cycles')

base = BASE
files = sorted(glob.glob(base + '/frames_u/f_*.png'))
t_of = lambda i: 164.5 + i / 30.0
idx_of = lambda t: round((t - 164.5) * 30)

TH = 185  # 高阈值：只抓徽记亮核(金白), 排除中亮场景

masks = []
for f in files:
    im = Image.open(f).convert('L')
    im.thumbnail((376, 376))
    px = im.load()
    w, h = im.size
    masks.append([[1 if px[x, y] > TH else 0 for x in range(w)] for y in range(h)])
W, H = w, h

def clusters(mask, min_size=8):
    seen = [[False] * W for _ in range(H)]
    out = []
    for y in range(H):
        for x in range(W):
            if mask[y][x] and not seen[y][x]:
                q = deque([(x, y)]); seen[y][x] = True; pts = []
                while q:
                    cx, cy = q.popleft(); pts.append((cx, cy))
                    for dx, dy in ((1,0),(-1,0),(0,1),(0,-1)):
                        nx, ny = cx + dx, cy + dy
                        if 0 <= nx < W and 0 <= ny < H and mask[ny][nx] and not seen[ny][nx]:
                            seen[ny][nx] = True; q.append((nx, ny))
                if len(pts) >= min_size:
                    xs = [p[0] for p in pts]; ys = [p[1] for p in pts]
                    out.append((sum(xs)/len(xs), sum(ys)/len(ys),
                                max(xs)-min(xs)+1, max(ys)-min(ys)+1, len(pts)))
    return out

def sub(a, b):
    return [[1 if a[y][x] and not b[y][x] else 0 for x in range(W)] for y in range(H)]

def andmask(a, b):
    return [[1 if a[y][x] and b[y][x] else 0 for x in range(W)] for y in range(H)]

# ---------- A. 闪现结构 ----------
i_pre = idx_of(164.767)
i_post = idx_of(165.400)
new_persist = sub(masks[i_post], masks[i_pre])
# 持续性过滤：再与更晚帧(166.2, 连线期中段)求交，剔除瞬时闪光
i_late = idx_of(166.200)
flash_struct = andmask(new_persist, masks[i_late])
cl = clusters(flash_struct, 15)
print('== A. 闪现且持续的结构(聚类, 归一化坐标) ==')
cl.sort(key=lambda c: -c[4])
for (cx, cy, bw, bh, n) in cl[:20]:
    print('  (%.3f, %.3f) bbox=%dx%d n=%d' % (cx / W, cy / H, bw, bh, n))

# ---------- B. 生长序列 ----------
print('== B. 逐拨新增聚类(时序) ==')
burst_report = []
prev_i = None
i = idx_of(165.200)
i_end = idx_of(166.900)
while i < i_end:
    # 突增检测: 与 3 帧前比
    if i - 3 < 0:
        i += 1; continue
    m_new = sub(masks[i], masks[i - 3])
    n = sum(sum(r) for r in m_new)
    if n >= 250:
        cl2 = clusters(m_new, 25)
        cl2.sort(key=lambda c: -c[4])
        seg = ' | '.join('(%.2f,%.2f)%dx%d n%d' % (c[0]/W, c[1]/H, c[2], c[3], c[4]) for c in cl2[:4])
        print('%.3fs +%5d  %s' % (t_of(i), n, seg))
        burst_report.append((i, cl2))
        i += 4  # 跳过本拨, 找下一拨
    else:
        i += 1

# ---------- 可视化 ----------
ov = Image.new('RGB', (W, H), (0, 0, 0))
d = ImageDraw.Draw(ov)
for y in range(H):
    for x in range(W):
        if flash_struct[y][x]:
            ov.putpixel((x, y), (0, 220, 200))
for (cx, cy, bw, bh, n) in cl[:20]:
    d.rectangle((cx - bw/2 - 2, cy - bh/2 - 2, cx + bw/2 + 2, cy + bh/2 + 2), outline=(255, 80, 80))
ov = ov.resize((W * 2, H * 2), Image.NEAREST)
ov.save(base + '/diff_flash.png')
print('saved diff_flash.png')

# bursts 可视化：以 165.4 为底, 各拨聚类框按时间取色
ov2 = Image.new('RGB', (W * 2, H * 2), (10, 10, 10))
d2 = ImageDraw.Draw(ov2)
palette = [(255, 80, 80), (255, 160, 60), (255, 240, 60), (120, 255, 90), (60, 220, 255), (160, 120, 255)]
for k, (i, cl2) in enumerate(burst_report):
    col = palette[k % len(palette)]
    for (cx, cy, bw, bh, n) in cl2[:4]:
        d2.rectangle((cx*2 - bw, cy*2 - bh, cx*2 + bw, cy*2 + bh), outline=col)
ov2.save(base + '/diff_bursts.png')
print('saved diff_bursts.png  bursts=%d' % len(burst_report))
