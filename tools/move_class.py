# -*- coding: utf-8 -*-
"""把一个类挪到别的包（纯搬家，行为零变更）：git mv + 改 package 行 + 改全仓库的引用。

用法:
  python tools/move_class.py <旧包.类名> <新包.类名>
包名写相对名（crafting、client.gui.tree、network.records），根包写 .；main 和 test 两个源码集都会找。
例: python tools/move_class.py item.SmartStorageCellItem cell.SmartStorageCellItem

做的事（只动 Java 源文件，每个文件原来的换行符保持不变）:
  · 全仓库（main + test）里写全限定名的引用（import / static import / 行内 / javadoc 里的全限定名）→ 换成新名；
  · 旧包里原来同包免 import 的文件 → 补 import；新包里文件原来的 import 行 → 删掉（成了同包自 import）；
  · 搬走的文件里用到旧包同包类的简单名 → 补 import（文件里已有同名 import、或自己声明了同名类型的不补）。
非 Java 文件（mixin 的 json 等）里写了旧名的只提示、不改。
搬完跑 ./gradlew compileJava compileTestJava 和 python tools/pkg_cycles.py。
"""
import glob
import os
import re
import subprocess
import sys

MOD = 'io.github.madoka520.ae2intelligence'
ROOT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
SRC = os.path.join(ROOT, 'src')
CRLF = chr(13) + chr(10)
LF = chr(10)


def strip_code(text):
    """逐字符扫掉注释 / 字符串 / 字符字面量，只剩代码"""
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


def full(name):
    return MOD if name == '.' else MOD + '.' + name


def rel(p):
    return os.path.relpath(p, ROOT).replace(os.sep, '/')


def package_of(text):
    m = re.search(r'^package\s+([\w.]+);', text, re.M)
    return m.group(1) if m else None


def add_import(text, fqn):
    """插到本模组的 import 里（按字典序）；没有本模组 import 就放在第一条 import 前，再没有就放 package 行后"""
    lines = text.split(LF)
    line = 'import %s;' % fqn
    imports = [i for i, l in enumerate(lines) if l.startswith('import ')]
    ours = [i for i in imports if lines[i].startswith('import ' + MOD)]
    if ours:
        pos = next((i for i in ours if lines[i] > line), ours[-1] + 1)
    elif imports:
        pos = imports[0]
    else:
        pos = next(i for i, l in enumerate(lines) if l.startswith('package ')) + 1
        lines.insert(pos, '')
        pos += 1
    lines.insert(pos, line)
    return LF.join(lines)


def type_imported(text, fqn):
    """这个类型在这个文件里能不能直接用简单名：有单类型 import 或本包通配 import"""
    simple = fqn.rsplit('.', 1)[1]
    pkg = fqn.rsplit('.', 1)[0]
    for l in text.split(LF):
        l = l.strip()
        if l.startswith('import static '):
            continue
        if l == 'import %s;' % fqn or l == 'import %s.*;' % pkg:
            return True
        if l.startswith('import ') and l.endswith('.%s;' % simple):
            return 'other'      # 同一个简单名已经从别处 import 了（原文件里这个名字指的就是那个类型）
    return False


def mentions(text, simple):
    """代码里或 javadoc 链接里用了这个简单名"""
    code = strip_code(text)
    return (re.search(r'(?<![\w.])%s\b' % re.escape(simple), code)
            or re.search(r'(\{@link(?:plain)?\s+|@see\s+)%s\b' % re.escape(simple), text))


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    args = sys.argv[1:]
    if len(args) != 2:
        sys.exit(__doc__)
    old, new = (full(a) for a in args)
    old_pkg, simple = old.rsplit('.', 1)
    new_pkg = new.rsplit('.', 1)[0]
    if simple != new.rsplit('.', 1)[1]:
        sys.exit('只搬家不改名：两边的类名要一致')
    if old_pkg == new_pkg:
        sys.exit('起点和终点是同一个包')
    found = glob.glob(os.path.join(SRC, '*', 'java', old.replace('.', '/') + '.java'))
    if len(found) != 1:
        sys.exit('找不到 %s（main / test 里数到 %d 个文件）' % (old, len(found)))
    old_path = found[0]
    src_root = old_path[:old_path.index(os.sep + 'java' + os.sep) + len(os.sep + 'java' + os.sep)]   # …/src/<源码集>/java/
    new_path = src_root + new.replace('.', '/') + '.java'
    if os.path.exists(new_path):
        sys.exit('目标已存在：%s' % rel(new_path))
    old_dir = os.path.dirname(old_path)

    # 全部 Java 文件：读进来（统一成 LF，记住各自的换行符）
    files = {}
    for p in sorted(glob.glob(os.path.join(SRC, '**', '*.java'), recursive=True)):
        raw = open(p, encoding='utf-8', newline='').read()
        files[p] = [raw.replace(CRLF, LF), CRLF if CRLF in raw else LF, False]

    # ---- 搬走的文件：改 package 行；对旧包的同包类补 import ----
    os.makedirs(os.path.dirname(new_path), exist_ok=True)
    subprocess.check_call(['git', '-C', ROOT, 'mv', old_path.replace(os.sep, '/'), new_path.replace(os.sep, '/')])
    text, eol, _ = files.pop(old_path)
    siblings = sorted(os.path.splitext(os.path.basename(p))[0] for p in glob.glob(os.path.join(old_dir, '*.java'))
                      if not p.endswith('package-info.java'))
    text, n = re.subn(r'^package [\w.]+;', 'package %s;' % new_pkg, text, count=1, flags=re.M)
    assert n == 1, 'package 行没找到'
    added = []
    for sib in siblings:
        if sib == simple or not mentions(text, sib):
            continue
        if type_imported(text, old_pkg + '.' + sib) is not False:
            continue
        if re.search(r'\b(?:class|interface|enum|record)\s+%s\b' % re.escape(sib), strip_code(text)):
            continue        # 自己声明了同名类型
        text = add_import(text, old_pkg + '.' + sib)
        added.append(sib)
    open(new_path, 'w', encoding='utf-8', newline='').write(text.replace(LF, eol))
    print('%s → %s' % (rel(old_path), rel(new_path)))
    for sib in added:
        print('  + import 旧包同包类 %s' % sib)

    # ---- 其它文件：全限定名引用换成新名；旧包补 import、新包删自 import ----
    fqn_ref = re.compile(r'(?<![\w.])' + re.escape(old) + r'(?![\w])')
    changed = 0
    for p, (text, eol, _) in files.items():
        m_pkg = package_of(text)
        out, n = fqn_ref.subn(new, text)
        notes = []
        if m_pkg == new_pkg and n:
            self_import = 'import %s;\n' % new
            if self_import in out:
                out = out.replace(self_import, '')
                notes.append('删同包自 import')
        if m_pkg == old_pkg and type_imported(out, new) is False and mentions(out, simple):
            out = add_import(out, new)
            notes.append('补 import')
        if not n and not notes:
            continue
        if out != text:
            open(p, 'w', encoding='utf-8', newline='').write(out.replace(LF, eol))
            changed += 1
        print('  %-95s 引用 %d 处%s' % (rel(p), n, '，' + '，'.join(notes) if notes else ''))
    print('其它文件改动 %d 个' % changed)

    # ---- 非 Java 文件里的旧名：只提示 ----
    for p in sorted(glob.glob(os.path.join(SRC, '**', '*'), recursive=True)):
        if p.endswith('.java') or os.path.isdir(p):
            continue
        try:
            if old in open(p, encoding='utf-8', errors='ignore').read():
                print('  ! %s 里写了旧名，要手改' % rel(p))
        except OSError:
            pass


main()
