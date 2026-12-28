# -*- coding: utf-8 -*-
"""模组内部的包依赖图与环检测。搬了类 / 改了包结构之后跑一遍，确认没有互相依赖的包。

用法:
  python tools/pkg_cycles.py                只报结果：有几个环；无环时按依赖方向从底到顶列出每个包依赖谁
  python tools/pkg_cycles.py --edges A B    列 A 包 → B 包 的类级引用（文件 → 被引用的类）
  python tools/pkg_cycles.py --who 类名      谁引用了它、它引用了谁
包名写相对名（crafting、client.gui.tree、network.records），根包写 .。
有环时退出码为 1（可以直接当检查用）。

统计口径：import、static import、代码里写全限定名的引用；注释里的提法不算；同包引用不算边。
"""
import collections
import glob
import os
import re
import sys

MOD = 'io.github.madoka520.ae2intelligence'
SRC = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'src', 'main', 'java')


def strip_code(text):
    """逐字符扫掉注释 / 字符串 / 字符字面量（字符串里含 // 或 /* 也不会误伤后面的代码）"""
    out = []
    i, n = 0, len(text)
    while i < n:
        if text.startswith('//', i):
            j = text.find('\n', i)
            i = n if j < 0 else j
        elif text.startswith('/*', i):
            j = text.find('*/', i + 2)
            i = n if j < 0 else j + 2
        elif text.startswith('"""', i):
            j = text.find('"""', i + 3)
            i = n if j < 0 else j + 3
        elif text[i] in '"\'':
            q = text[i]
            j = i + 1
            while j < n and text[j] != q and text[j] != '\n':
                j += 2 if text[j] == '\\' else 1
            i = j + 1
        else:
            out.append(text[i])
            i += 1
    return ''.join(out)


def short(pkg):
    if pkg == MOD:
        return '(根包)'
    return pkg[len(MOD) + 1:] if pkg.startswith(MOD + '.') else pkg


def full(name):
    return MOD if name == '.' else MOD + '.' + name


# ---- 读全部源文件 ----
info = {}     # 类的全限定名 -> {pkg, name, path, deps: OrderedDict(类全限定名 -> 'import'/'fqn')}
for p in sorted(glob.glob(os.path.join(SRC, '**', '*.java'), recursive=True)):
    text = open(p, encoding='utf-8').read()
    m = re.search(r'^package\s+([\w.]+);', text, re.M)
    if not m:
        continue
    pkg = m.group(1)
    info[pkg + '.' + os.path.splitext(os.path.basename(p))[0]] = dict(
        pkg=pkg, name=os.path.splitext(os.path.basename(p))[0], path=p, text=text)
fqns = sorted(info, key=len, reverse=True)


def resolve(ref):
    """引用（可能带嵌套类 / 静态成员名）解析到已知类：取最长的已知前缀"""
    for f in fqns:
        if ref == f or ref.startswith(f + '.'):
            return f
    return None


for fqn, d in info.items():
    deps = collections.OrderedDict()
    for m in re.finditer(r'^import\s+(?:static\s+)?([\w.]+)\s*;', d['text'], re.M):
        t = resolve(m.group(1))
        if t and t != fqn:
            deps.setdefault(t, 'import')
    code = strip_code(d['text'])
    for m in re.finditer(re.escape(MOD) + r'(\.[\w.]+)', code):
        t = resolve(MOD + m.group(1))
        if t and t != fqn:
            deps.setdefault(t, 'fqn')
    d['deps'] = collections.OrderedDict((t, how) for t, how in deps.items() if info[t]['pkg'] != d['pkg'])

# ---- 类级引用 → 包级边 ----
pkg_edges = collections.defaultdict(lambda: collections.OrderedDict())     # (a, b) -> {类名: [被引用的类...]}
for f, d in info.items():
    for t in d['deps']:
        pkg_edges[(d['pkg'], info[t]['pkg'])].setdefault(d['name'], []).append(t)

pkgs = sorted(set(d['pkg'] for d in info.values()))
adj = collections.defaultdict(set)
for (pa, pb) in pkg_edges:          # 一个包的依赖 = 包里全部类的依赖取并集
    adj[pa].add(pb)


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    args = sys.argv[1:]
    if args[:1] == ['--edges']:
        key = (full(args[1]), full(args[2]))
        fs = pkg_edges.get(key, {})
        print('%s → %s：%d 个文件引用' % (short(key[0]), short(key[1]), len(fs)))
        for name, ts in sorted(fs.items()):
            print('  %s' % os.path.relpath(info[key[0] + '.' + name]['path'], SRC).replace(os.sep, '/'))
            for t in ts:
                print('      → %s.%s' % (short(info[t]['pkg']), info[t]['name']))
        return
    if args[:1] == ['--who']:
        hits = [f for f, d in info.items() if d['name'] == args[1]]
        for f in hits:
            d = info[f]
            print('%s.%s  （%s）' % (short(d['pkg']), d['name'], os.path.relpath(d['path'], SRC).replace(os.sep, '/')))
            by = collections.defaultdict(list)
            for t in d['deps']:
                by[short(info[t]['pkg'])].append(info[t]['name'])
            print('  引用了 %d 个类：%s' % (len(d['deps']), '; '.join('%s: %s' % (k, ', '.join(by[k])) for k in sorted(by))))
            users = [g for g, e in info.items() if f in e['deps']]
            by = collections.defaultdict(list)
            for g in users:
                by[short(info[g]['pkg'])].append(info[g]['name'])
            print('  被 %d 个文件引用：%s' % (len(users), '; '.join('%s: %s' % (k, ', '.join(by[k])) for k in sorted(by))))
        return

    # ---- 强连通分量 ----
    index, low, stack, on, comps, counter = {}, {}, [], set(), [], [0]

    def strong(v):
        index[v] = low[v] = counter[0]
        counter[0] += 1
        stack.append(v)
        on.add(v)
        for w in adj.get(v, ()):
            if w not in index:
                strong(w)
                low[v] = min(low[v], low[w])
            elif w in on:
                low[v] = min(low[v], index[w])
        if low[v] == index[v]:
            comp = []
            while True:
                w = stack.pop()
                on.discard(w)
                comp.append(w)
                if w == v:
                    break
            comps.append(comp)

    sys.setrecursionlimit(10000)
    for v in pkgs:
        if v not in index:
            strong(v)
    cycles = [c for c in comps if len(c) > 1]
    print('包 %d 个，文件 %d 个；互相依赖的环 %d 个' % (len(pkgs), len(info), len(cycles)))
    if cycles:
        for c in cycles:
            print('\n== 环：%s' % ' ↔ '.join(short(p) for p in sorted(c)))
            for pa in sorted(c):
                for pb in sorted(adj[pa]):
                    if pb in c and pb != pa:
                        fs = pkg_edges[(pa, pb)]
                        print('   %-22s → %-22s %d 个文件 / %d 处引用' % (
                            short(pa), short(pb), len(fs), sum(len(v) for v in fs.values())))
            print('   （看具体是哪个类：--edges A B）')
        sys.exit(1)
    # 无环：按依赖深度从底到顶列出
    depth = {}

    def dep_depth(p):
        if p not in depth:
            depth[p] = 0   # 先占位，防环（已确认无环）
            depth[p] = 1 + max((dep_depth(q) for q in adj.get(p, ())), default=-1)
        return depth[p]

    for p in pkgs:
        dep_depth(p)
    for level in sorted(set(depth.values())):
        print('\n[第 %d 层]' % level)
        for p in sorted(pkgs, key=short):
            if depth[p] == level:
                print('  %-22s → %s' % (short(p), ', '.join(short(q) for q in adj.get(p, ()))))


main()
