r"""视频复刻 v6: 用户 SVG 原生线段旋转。

定稿要点(用户三轮纠正):
1. 圆 = 完整正圆, 无缺口; 开场: 中心圆淡入 -> 仅 G5/G9/G11 三簇自"面向中心边"
   画出 -> 连线图 BFS 波次外扩 -> 簇间连线 -> 呼吸 -> 淡出循环
2. 圆里的线 = 用户 SVG 的簇内线段(points_edited 62 段中 36 段两端点同簇),
   随所在圆绕簇中心刚体旋转(-36°/s 逆时针, 视频实测 30-45°/s 取中值);
   SVG 是旋转过程中的一个瞬时快照
3. 自创元素(车轮辐条/骑环亮弧)全部删除 —— 只画用户数据: 环+簇内线+簇间线+中心点
"""
from PIL import Image, ImageOps
import json, base64, io, math
from collections import deque, defaultdict

circles = json.load(open('refined_circles_numbered.json'))
groups = circles['groups'] if isinstance(circles, dict) else circles
ed = json.load(open('points_edited.json'))

G = {g['id']: g for g in groups}
ROOT = 9                    # 中心圆 = 最小的那个簇(用户实锤"最小的那个啊")
WAVE1 = [6, 12, 11]         # G9 的 3 个最近邻: 右上 G6 / 左 G12 / 右下 G11
CENTER = (G[ROOT]['cx'], G[ROOT]['cy'])

def nearest_group(x, y):
    return min(G.values(), key=lambda g: math.hypot(g['cx'] - x, g['cy'] - y))['id']

by_id = {p['id']: p for p in ed['points']}
for p in ed['points']:
    p['_g'] = nearest_group(p['x'], p['y'])

# ---- 波次 ----
adj = defaultdict(set)
inter_segs = []
intra_segs = []
for a, b in ed['segments']:
    A, B = by_id[a], by_id[b]
    # 圆内线(旋转入位): 两端最近簇相同 且 两端都在最外环的 80% 半径内
    # (贴环缘的线视觉上在圆外, 如 G1 唯一一条在 85% —— 用户实锤"圆外的线不转");
    # 其余一律圆外线(静止)
    ga, gb = A['_g'], B['_g']
    if ga == gb:
        g = G[ga]
        rmax = g['rings'][-1] / 512 * 0.80
        da = math.hypot(A['x'] - g['cx'], A['y'] - g['cy'])
        db = math.hypot(B['x'] - g['cx'], B['y'] - g['cy'])
        if da <= rmax and db <= rmax:
            intra_segs.append((ga, A, B))
            continue
    adj[ga].add(gb); adj[gb].add(ga)
    inter_segs.append((A, B))

wave = {ROOT: 0}
for n in WAVE1: wave[n] = 1
q = deque(WAVE1)
while q:
    u = q.popleft()
    for v in adj[u]:
        if v not in wave and v != u:
            wave[v] = wave[u] + 1; q.append(v)
for gid in G: wave.setdefault(gid, 3)   # 独连/孤立簇兜底最外波

WAVE_MS = 320          # 波间隔拉宽: 线尖抵达处, 下一波圆恰好绽开
def wave_t(k): return 320 + (k - 1) * WAVE_MS if k >= 1 else 0

# ---- 环 ----
rings_out = []
last_bloom = 0
for gid in sorted(wave):
    g = G[gid]
    th_c = math.degrees(math.atan2(CENTER[1] - g['cy'], CENTER[0] - g['cx'])) % 360
    base = wave_t(wave[gid])
    if gid == ROOT:
        # 中心圆: 一开始就存在, 整体(所有环)同时淡入 —— 用户定稿"最中心的圆是淡入"
        for k, r in enumerate(g['rings']):
            rings_out.append({'gid': gid, 'r': r, 'sweep': False, 't0': 0, 'd': 320})
    else:
        for k, r in enumerate(g['rings']):
            rings_out.append({'gid': gid, 'r': r, 'sweep': True, 'a0': round(th_c, 1),
                              't0': base + k * 70, 'd': 240})
    last_bloom = max(last_bloom, max(x['t0'] + x['d'] for x in rings_out if x['gid'] == gid))

# ---- 簇内线: 随圆刚体"旋转入位"后静止(SVG=最终状态, 用户定稿) ----
# 每簇一个起始角偏移 delta0(整圆刚体同偏移), 出现后缓动衰减到 0(=SVG 角)
def hash01(x):
    v = math.sin(x * 127.1) * 43758.5453
    return v - math.floor(v)

SPIN_DUR = 1100
intra_out = []
for gid, A, B in intra_segs:
    g = G[gid]
    t0 = wave_t(wave[gid])                    # 与圆同步出现(用户定稿"同步渲染")
    intra_out.append({'gid': gid, 'delta0': 45.0,   # 用户定稿: 旋转入位幅度约 45°
                      'spinT': t0, 'spinDur': SPIN_DUR,
                      'ax': round(A['x'] - g['cx'], 4), 'ay': round(A['y'] - g['cy'], 4),
                      'bx': round(B['x'] - g['cx'], 4), 'by': round(B['y'] - g['cy'], 4),
                      't0': t0})

# ---- 簇间线: "寻找"动画 —— 每条线由较早出现的圆伸出(视频实锤: 圆先现,
# 线从圆向空白处勾勒, 线尖抵达处下一波圆绽开), 圆成形到六成时起笔 ----
segs = []
for i, (A, B) in enumerate(inter_segs):
    wa, wb = wave[A['_g']], wave[B['_g']]
    src, dst = (A, B) if wa <= wb else (B, A)   # 起笔端 = 较早的圆
    t0 = wave_t(min(wa, wb)) + 230 + round(hash01(i * 3.7) * 50)
    segs.append({'src': [src['x'], src['y']], 'dst': [dst['x'], dst['y']], 't0': t0})
last_line = wave_t(3) + 230 + 50 + 420

last_spin = max((s['spinT'] + s['spinDur'] for s in intra_out), default=0)
STATIC_AT = int(max(last_line, last_spin))     # 此后整幅静止(SVG 终态)
data = {
    'groups': [{'gid': g['id'], 'cx': g['cx'], 'cy': g['cy'], 'rings': g['rings'],
                't0': wave_t(wave[g['id']])} for g in groups],
    'rings': rings_out,
    'intra': intra_out,
    'segs': segs,
    'center': list(CENTER),
    'staticAt': STATIC_AT,
    'cycle': 4300, 'fadeAt': STATIC_AT + 1000, 'fadeDur': 400,
}

ref1 = ImageOps.mirror(Image.open('law_of_cycles.png').convert('RGBA'))
bg = Image.new('RGBA', ref1.size, (0, 0, 0, 255))
ref1 = Image.alpha_composite(bg, ref1).convert('RGB')
ref1.thumbnail((300, 414))
buf = io.BytesIO(); ref1.save(buf, format='JPEG', quality=82)
ref1_b64 = base64.b64encode(buf.getvalue()).decode()

ref2 = Image.open('frames_full/f_0070.png').convert('RGB')
ref2.thumbnail((300, 216))
buf = io.BytesIO(); ref2.save(buf, format='JPEG', quality=82)
ref2_b64 = base64.b64encode(buf.getvalue()).decode()

html = """<!DOCTYPE html>
<html><head><meta charset="utf-8"><title>Law of Cycles — 视频复刻 v6</title>
<style>
body{background:#060208;color:#caa;font-family:Consolas,monospace;margin:0;padding:12px;display:flex;gap:14px;align-items:flex-start}
.panel{background:#0d0710;border:1px solid #3a1830;padding:10px}
canvas{display:block;background:#060208}
.lbl{font-size:12px;color:#e8a;margin:4px 0 6px}
.refcap{font-size:11px;color:#975;text-align:center;margin-top:4px}
</style></head><body>
<div class="panel">
<div class="lbl">v7 中心圆整体淡入→波次→圆内线旋转入位→到SVG状态静止→淡出循环</div>
<canvas id="cv" width="440" height="607"></canvas>
</div>
<div class="panel">
<div class="lbl">参照: law_of_cycles.png</div>
<img src="data:image/jpeg;base64,__REF1__" width="300">
<div class="refcap">静态定稿几何(SVG=旋转瞬时快照)</div>
</div>
<div class="panel">
<div class="lbl">参照: 视频帧 #070</div>
<img src="data:image/jpeg;base64,__REF2__" width="300">
<div class="refcap">视频满图案</div>
</div>
<script type="application/json" id="DATA">__DATA__</script>
<script>
const D = JSON.parse(document.getElementById('DATA').textContent);
const cv = document.getElementById('cv'), ctx = cv.getContext('2d');
const W = cv.width, H = cv.height;
const X = x => x * W, Y = y => y * H;
const R = r => (r / 512) * W;

const PINK = '255,92,150';
const CORE = '255,236,244';
const G = {};
for (const g of D.groups) G[g.gid] = g;

const freeze = new URLSearchParams(location.search).get('t');
function frac(t, a, d) { return t < a ? 0 : Math.min(1, (t - a) / d); }
function stroke2(drawPath, alphaP, alphaC) {
  drawPath();
  ctx.strokeStyle = `rgba(${PINK},${alphaP})`;
  ctx.lineWidth = 2.2; ctx.shadowColor = `rgba(${PINK},0.85)`; ctx.shadowBlur = 6; ctx.stroke();
  drawPath();
  ctx.strokeStyle = `rgba(${CORE},${alphaC})`;
  ctx.lineWidth = 0.8; ctx.shadowBlur = 0; ctx.stroke();
}
// 设计稿(用户授权自由设计, 几何不动只调质感):
// 环 = 主角(亮); 线 = 精致的网(暗一档) —— 沿程渐变(起笔圆端亮->到达端渐隐),
// 按长度分层亮度(主干亮/短线淡), 全图加极淡品红环境光晕托底
const MAX_SEG_LEN = Math.max(...D.segs.map(s =>
  Math.hypot((s.dst[0]-s.src[0]) * W, (s.dst[1]-s.src[1]) * H)));
function lineGlow(ax, ay, bx, by, p, master) {
  // 线 = 圆向邻圆的"寻找"勾勒(用户定稿), 与圆同亮度: 晕+粉边+白芯
  const a = master;
  ctx.strokeStyle = `rgba(${PINK},${0.28 * a})`;
  ctx.lineWidth = 3.4; ctx.shadowBlur = 0;
  ctx.beginPath(); ctx.moveTo(ax, ay); ctx.lineTo(bx, by); ctx.stroke();
  ctx.strokeStyle = `rgba(${PINK},${0.85 * a})`;
  ctx.lineWidth = 1.8;
  ctx.beginPath(); ctx.moveTo(ax, ay); ctx.lineTo(bx, by); ctx.stroke();
  ctx.strokeStyle = `rgba(${CORE},${0.9 * a})`;
  ctx.lineWidth = 0.8;
  ctx.beginPath(); ctx.moveTo(ax, ay); ctx.lineTo(bx, by); ctx.stroke();
}

function draw(now) {
  const t0 = draw.t0 || (draw.t0 = now);
  const t = freeze ? Number(freeze) : (now - t0) % D.cycle;
  ctx.clearRect(0, 0, W, H);
  ctx.lineCap = 'round';
  let master = 1;
  if (t > D.fadeAt) master = Math.max(0, 1 - (t - D.fadeAt) / D.fadeDur);
  const breath = 1;   // 到达 SVG 终态后整幅静止(用户定稿), 不再呼吸

  // 环境光晕已删(用户定稿"不要渐变")

  // 簇间连线: SVG 原样直线, 由较早的圆伸出"寻找"邻圆
  for (const s of D.segs) {
    const p = frac(t, s.t0, 420);
    if (p <= 0) continue;
    const ax = X(s.src[0]), ay = Y(s.src[1]);
    const bx = X(s.src[0] + (s.dst[0] - s.src[0]) * p);
    const by = Y(s.src[1] + (s.dst[1] - s.src[1]) * p);
    lineGlow(ax, ay, bx, by, p, master * breath);
  }

  // 簇内线: 随圆刚体"旋转入位" —— 起始角偏移 delta0 缓动(easeOutCubic)衰减到 0(=SVG 角)
  // 之后静止; SVG = 旋转之后的最终状态
  for (const s of D.intra) {
    const p = frac(t, s.t0, 140);
    if (p <= 0) continue;
    const q = frac(t, s.spinT, s.spinDur);
    const ease = 1 - Math.pow(1 - q, 3);
    const off = s.delta0 * (1 - ease) * Math.PI / 180;
    const g = G[s.gid];
    const cx = X(g.cx), cy = Y(g.cy);
    const c = Math.cos(off), sn = Math.sin(off);
    let ax = s.ax * W, ay = s.ay * H, bx = s.bx * W, by = s.by * H;
    if (Math.hypot(s.bx, s.by) < Math.hypot(s.ax, s.ay)) { [ax, ay, bx, by] = [bx, by, ax, ay]; }
    const ex = ax + (bx - ax) * p, ey = ay + (by - ay) * p;
    const x1 = cx + (ax * c - ay * sn), y1 = cy + (ax * sn + ay * c);
    const x2 = cx + (ex * c - ey * sn), y2 = cy + (ex * sn + ey * c);
    // 圆内线: 与环同亮度(圆的一部分, 不是衬景)
    stroke2(() => { ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); },
            0.8 * master * breath, 0.92 * master * breath);
  }

  // 环: 整圆, sweep=自面向中心角顺时针画出 / 中心簇整体淡入
  for (const rg of D.rings) {
    const p = frac(t, rg.t0, rg.d);
    if (p <= 0) continue;
    const g = G[rg.gid];
    const cx = X(g.cx), cy = Y(g.cy), r = R(rg.r);
    if (rg.sweep) {
      const a0 = rg.a0 * Math.PI / 180;
      const a1 = a0 + p * 2 * Math.PI;
      stroke2(() => { ctx.beginPath(); ctx.arc(cx, cy, r, a0, a1); },
              (0.5 + 0.38 * p) * master * breath, (0.55 + 0.4 * p) * master * breath);
    } else {
      ctx.globalAlpha = p;
      stroke2(() => { ctx.beginPath(); ctx.arc(cx, cy, r, 0, 7); },
              0.88 * master * breath, 0.95 * master * breath);
      ctx.globalAlpha = 1;
    }
  }

  // 簇中心亮点
  for (const g of D.groups) {
    const p = frac(t, g.t0, 120);
    if (p <= 0) continue;
    ctx.fillStyle = `rgba(${CORE},${0.8 * p * master * breath})`;
    ctx.shadowColor = `rgba(${PINK},1)`; ctx.shadowBlur = 9;
    ctx.beginPath(); ctx.arc(X(g.cx), Y(g.cy), 1.5, 0, 7); ctx.fill();
  }
  ctx.shadowBlur = 0;
  if (!freeze) requestAnimationFrame(draw);
}
if (freeze) draw(0);
else requestAnimationFrame(draw);
</script></body></html>"""

html = html.replace('__DATA__', json.dumps(data)).replace('__REF1__', ref1_b64).replace('__REF2__', ref2_b64)
open('video_replica.html', 'w', encoding='utf-8').write(html)
print('saved v6: rings=%d intra=%d inter=%d' % (len(rings_out), len(intra_out), len(segs)))
