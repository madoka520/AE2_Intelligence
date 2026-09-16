r"""最终拓扑提取：
1. 完整徽记掩码 = 末期帧(166.8)亮 - 闪前基线(164.767)
2. 环节点 = 掩码上 Hough(已有 17 个)
3. 连线段 = 掩码 - 环圆盘 后的连通域, 每段找两端最近环 → 边
4. 每条边的生长波次 = 该段像素首次出现在哪一拨差分
输出 JSON 化拓扑 + overlay 图
"""
from PIL import Image, ImageDraw
from collections import deque
import glob, math, json

import os
# 工作目录(视频片段/帧不入库——版权素材): 帧抽取方法见 README.md; 可用环境变量覆盖
BASE = os.environ.get('AE2I_LOT_BASE', r'C:/Users/Administrator/AppData/Local/.zcode/repos/_extracted/madoka-law-of-cycles')

base = BASE
files = sorted(glob.glob(base + '/frames_u/f_*.png'))
idx_of = lambda t: round((t - 164.5) * 30)
TH = 185
masks = []
for f in files:
    im = Image.open(f).convert('L')
    im.thumbnail((376, 376))
    px = im.load()
    w, h = im.size
    masks.append([[1 if px[x, y] > TH else 0 for x in range(w)] for y in range(h)])
W, H = w, h
def sub(a, b):
    return [[1 if a[y][x] and not b[y][x] else 0 for x in range(W)] for y in range(H)]

full = sub(masks[idx_of(166.800)], masks[idx_of(164.767)])

# ---- 环节点(直接复用上轮 Hough 结果, 重算一遍保证一致) ----
def hough_rings(fm):
    pts = [(x, y) for y in range(H) for x in range(W) if fm[y][x]]
    ps = pts[::max(1, len(pts) // 2600)]
    acc = {}
    for r in range(4, 40, 2):
        for (x, y) in ps:
            for k in range(36):
                a = 2 * math.pi * k / 36
                cx = int(round(x + r * math.cos(a)))
                cy = int(round(y + r * math.sin(a)))
                if 2 <= cx < W - 2 and 2 <= cy < H - 2:
                    acc[(cx, cy, r)] = acc.get((cx, cy, r), 0) + 1
    cands = []
    for (cx, cy, r), n in acc.items():
        if n < 36 * 0.55:
            continue
        hit = 0
        for k in range(72):
            a = 2 * math.pi * k / 72
            xx = int(round(cx + r * math.cos(a)))
            yy = int(round(cy + r * math.sin(a)))
            ok = any(0 <= xx+ox < W and 0 <= yy+oy < H and fm[yy+oy][xx+ox]
                     for ox in (-1,0,1) for oy in (-1,0,1))
            hit += ok
        if hit / 72 >= 0.8:
            cands.append((cx, cy, r))
    cands.sort(key=lambda c: -c[2])
    nodes = []
    for (cx, cy, r) in cands:
        if not any((cx-s[0])**2 + (cy-s[1])**2 < (max(s[2], r))**2 * 0.5 + 9 for s in nodes):
            nodes.append((cx, cy, r))
    return nodes

nodes = hough_rings(full)
# 同心环归组(圆心距 < max半径)
grouped = []
for (cx, cy, r) in sorted(nodes, key=lambda n: -n[2]):
    hit = None
    for g in grouped:
        if (cx - g['cx'])**2 + (cy - g['cy'])**2 < max(g['rmax'], r)**2:
            hit = g; break
    if hit:
        hit['rings'].append(r)
        hit['rmax'] = max(hit['rmax'], r)
    else:
        grouped.append({'cx': cx, 'cy': cy, 'rings': [r], 'rmax': r})
print('环节点 %d:' % len(grouped))
for g in grouped:
    print('  (%.3f,%.3f) rings=%s' % (g['cx']/W, g['cy']/H, sorted(g['rings'])))

# ---- 连线段: 掩码去掉环圆盘 ----
line_mask = [[0]*W for _ in range(H)]
for y in range(H):
    for x in range(W):
        if full[y][x]:
            inside = False
            for g in grouped:
                if (x-g['cx'])**2 + (y-g['cy'])**2 <= (g['rmax']+2)**2:
                    inside = True; break
            if not inside:
                line_mask[y][x] = 1

seen = [[False]*W for _ in range(H)]
segs = []
for y in range(H):
    for x in range(W):
        if line_mask[y][x] and not seen[y][x]:
            q = deque([(x, y)]); seen[y][x] = True; pts = []
            while q:
                cx, cy = q.popleft(); pts.append((cx, cy))
                for dx in (-1,0,1):
                    for dy in (-1,0,1):
                        nx, ny = cx+dx, cy+dy
                        if 0 <= nx < W and 0 <= ny < H and line_mask[ny][nx] and not seen[ny][nx]:
                            seen[ny][nx] = True; q.append((nx, ny))
            if len(pts) >= 12:
                xs = [p[0] for p in pts]; ys = [p[1] for p in pts]
                segs.append({'bbox': (min(xs), min(ys), max(xs), max(ys)),
                             'cx': sum(xs)/len(xs), 'cy': sum(ys)/len(ys), 'n': len(pts)})
print('连线段 %d:' % len(segs))
for s in sorted(segs, key=lambda s: -s['n']):
    print('  c=(%.3f,%.3f) bbox=(%d,%d,%d,%d) n=%d' % (
        s['cx']/W, s['cy']/H, *s['bbox'], s['n']))

json.dump({'nodes': [{'x': g['cx']/W, 'y': g['cy']/H, 'rings': sorted(g['rings'])} for g in grouped],
           'segs': [{'cx': s['cx']/W, 'cy': s['cy']/H, 'bbox': [b/W if i%2==0 else b/H for i,b in enumerate(s['bbox'])], 'n': s['n']} for s in segs]},
          open(base + '/topology.json', 'w'), indent=1)
print('saved topology.json')

# overlay: 完整掩码灰 + 环红圈 + 段黄框
S = 3
ov = Image.new('RGB', (W*S, H*S), (8, 8, 8))
for y in range(H):
    for x in range(W):
        if full[y][x]:
            for dy in range(S):
                for dx in range(S):
                    ov.putpixel((x*S+dx, y*S+dy), (110, 110, 110))
d = ImageDraw.Draw(ov)
for g in grouped:
    for r in g['rings']:
        d.ellipse((g['cx']*S-r*S, g['cy']*S-r*S, g['cx']*S+r*S, g['cy']*S+r*S), outline=(255, 60, 60))
for s in segs:
    x0, y0, x1, y1 = s['bbox']
    d.rectangle((x0*S, y0*S, x1*S, y1*S), outline=(255, 220, 60))
ov.save(base + '/topology_overlay.png')
print('saved topology_overlay.png')
