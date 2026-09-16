r"""帧间差分事件检测：定位闪现帧与生长事件。

对 90 帧（用户原片 164.5-167.5s@30fps）逐对差分：
- newBright(t) = t 帧亮像素中 t-Δ 帧不亮的集合（新增结构）
- 输出每帧新增亮像素数量曲线 → 闪现=陡峰，连线=持续小增量
"""
from PIL import Image
import glob

import os
# 工作目录(视频片段/帧不入库——版权素材): 帧抽取方法见 README.md; 可用环境变量覆盖
BASE = os.environ.get('AE2I_LOT_BASE', r'C:/Users/Administrator/AppData/Local/.zcode/repos/_extracted/madoka-law-of-cycles')

files = sorted(glob.glob(BASE + '/frames_u/f_*.png'))

# 预处理：缩到 376 宽，亮度掩码(>170 为亮)
masks = []
for f in files:
    im = Image.open(f).convert('L')
    im.thumbnail((376, 376))
    px = im.load()
    w, h = im.size
    m = [[1 if px[x, y] > 170 else 0 for x in range(w)] for y in range(h)]
    masks.append((m, w, h))

prev = None
print('%-8s %8s %8s' % ('t', 'bright%', 'newBright'))
for i, (m, w, h) in enumerate(masks):
    tot = sum(sum(r) for r in m)
    if prev is None:
        print('%-8s %8.4f %8s' % ('%.3f' % (164.5 + i / 30), tot / (w * h), '-'))
        prev = m
        continue
    new = 0
    lost = 0
    for y in range(h):
        rm, rp = m[y], prev[y]
        for x in range(w):
            if rm[x] and not rp[x]:
                new += 1
            elif rp[x] and not rm[x]:
                lost += 1
    print('%-8s %8.4f %8d %8d' % ('%.3f' % (164.5 + i / 30), tot / (w * h), new, lost))
    prev = m
