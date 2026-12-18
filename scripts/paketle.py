#!/usr/bin/env python3
"""Release varlıklarını tek solid LZMA1 paketinde (p.lz) toplar."""
import csv
import lzma
import os
import re
import struct
import subprocess
import sys
import tempfile


def css_kucult(css: str) -> str:
    css = re.sub(r'/\*.*?\*/', '', css, flags=re.S)
    css = re.sub(r'\s+', ' ', css)
    css = re.sub(r'\s*([{:;,}>~])\s*', r'\1', css)
    css = css.replace(';}', '}')
    css = re.sub(r'(?<![0-9.])0px\b', '0', css)
    css = re.sub(r'(?<=[: ,(-])0\.(\d)', r'.\1', css)
    css = re.sub(r'#([0-9a-fA-F])\1([0-9a-fA-F])\2([0-9a-fA-F])\3\b', r'#\1\2\3', css)
    css = css.replace('font-weight:bold', 'font-weight:700').replace('font-weight:normal', 'font-weight:400')
    css = css.replace('border:none', 'border:0').replace('outline:none', 'outline:0')
    return css.strip()


def css_keyframes_kisalt(css: str) -> str:
    """Yalnız CSS içinde kullanılan @keyframes adlarını kısaltır (JS bu adlara dokunmaz)."""
    adlar = sorted(set(re.findall(r'@keyframes\s+([a-zA-Z0-9_-]+)', css)), key=lambda s: (-len(s), s))
    esle = {k: f'k{i}' for i, k in enumerate(adlar)}
    if not esle:
        return css
    pat = re.compile(r'(?<![a-zA-Z0-9_-])(?:' + '|'.join(re.escape(k) for k in adlar) + r')(?![a-zA-Z0-9_-])')
    css = re.sub(r'(@keyframes\s+)([a-zA-Z0-9_-]+)', lambda m: m.group(1) + esle.get(m.group(2), m.group(2)), css)
    css = re.sub(r'(animation(?:-name)?:[^;{}]+)', lambda m: pat.sub(lambda w: esle[w.group(0)], m.group(1)), css)
    return css


def js_kucult(src: str) -> str:
    """String ve regex literallerine dokunmadan yorum ve gereksiz boşlukları temizler."""
    out = []
    i = 0
    n = len(src)
    prev_tok = ';'
    while i < n:
        c = src[i]
        if c in ("'", '"'):
            q = c
            j = i + 1
            while j < n:
                if src[j] == '\\':
                    j += 2
                    continue
                if src[j] == q:
                    j += 1
                    break
                j += 1
            out.append(src[i:j])
            prev_tok = 'S'
            i = j
            continue
        if c == '/' and i + 1 < n and src[i + 1] == '/':
            j = src.find('\n', i)
            i = n if j < 0 else j
            continue
        if c == '/' and i + 1 < n and src[i + 1] == '*':
            j = src.find('*/', i + 2)
            i = n if j < 0 else j + 2
            continue
        if c == '/' and prev_tok in ('=', '(', '[', ',', ':', ';', '!', '&', '|', '?', '{', '}', '\n', 'R'):
            j = i + 1
            in_cls = False
            while j < n:
                ch = src[j]
                if ch == '\\':
                    j += 2
                    continue
                if ch == '[':
                    in_cls = True
                elif ch == ']' and in_cls:
                    in_cls = False
                elif ch == '/' and not in_cls:
                    j += 1
                    while j < n and src[j].isalpha():
                        j += 1
                    break
                elif ch == '\n':
                    break
                j += 1
            out.append(src[i:j])
            prev_tok = 'S'
            i = j
            continue
        if c in ' \t\r\n':
            has_nl = False
            while i < n and src[i] in ' \t\r\n':
                if src[i] == '\n':
                    has_nl = True
                i += 1
            if not out:
                continue
            nxt = src[i] if i < n else ''
            last = out[-1][-1]
            if (last.isalnum() or last in '_$') and (nxt.isalnum() or nxt in '_$'):
                out.append('\n' if has_nl else ' ')
            elif last == nxt and last in '+-':
                out.append(' ')
            elif has_nl and last not in ';,{([?:!&|+-*/=' and nxt not in ';,})]?:.&|':
                out.append('\n')
            continue
        if c.isalpha() or c in '_$':
            j = i + 1
            while j < n and (src[j].isalnum() or src[j] in '_$'):
                j += 1
            word = src[i:j]
            out.append(word)
            prev_tok = 'R' if word in ('return', 'typeof', 'throw', 'case', 'in', 'else') else 'I'
            i = j
            continue
        out.append(c)
        prev_tok = c
        i += 1
    return ''.join(out)


JS_KW = {
    'break', 'case', 'catch', 'class', 'const', 'continue', 'debugger', 'default', 'delete', 'do', 'else',
    'enum', 'export', 'extends', 'false', 'finally', 'for', 'function', 'if', 'import', 'in', 'instanceof',
    'let', 'new', 'null', 'return', 'super', 'switch', 'this', 'throw', 'true', 'try', 'typeof', 'var',
    'void', 'while', 'with', 'yield', 'arguments', 'eval', 'undefined', 'NaN', 'Infinity',
}
REG_PREV = {'=', '(', '[', ',', ':', ';', '!', '&', '|', '?', '{', '}', '\n',
            'return', 'typeof', 'throw', 'case', 'in', 'else', 'void', 'delete', 'new'}


def js_tokenize(src: str):
    toks = []
    i, n = 0, len(src)
    prev = ';'
    while i < n:
        c = src[i]
        if c in ' \t\r':
            j = i + 1
            while j < n and src[j] in ' \t\r':
                j += 1
            toks.append(('WS', src[i:j]))
            i = j
            continue
        if c == '\n':
            toks.append(('NL', '\n'))
            prev = '\n'
            i += 1
            continue
        if c in ("'", '"'):
            j = i + 1
            while j < n:
                if src[j] == '\\':
                    j += 2
                    continue
                if src[j] == c:
                    j += 1
                    break
                j += 1
            toks.append(('STR', src[i:j]))
            prev = 'S'
            i = j
            continue
        if c == '/' and prev in REG_PREV:
            j = i + 1
            in_cls = False
            while j < n:
                ch = src[j]
                if ch == '\\':
                    j += 2
                    continue
                if ch == '[':
                    in_cls = True
                elif ch == ']' and in_cls:
                    in_cls = False
                elif ch == '/' and not in_cls:
                    j += 1
                    while j < n and src[j].isalpha():
                        j += 1
                    break
                elif ch == '\n':
                    break
                j += 1
            toks.append(('REG', src[i:j]))
            prev = 'S'
            i = j
            continue
        if c.isdigit() or (c == '.' and i + 1 < n and src[i + 1].isdigit()):
            j = i + 1
            while j < n and (src[j].isalnum() or src[j] in '._'):
                if src[j] in 'eE' and j + 1 < n and src[j + 1] in '+-':
                    j += 2
                else:
                    j += 1
            toks.append(('NUM', src[i:j]))
            prev = 'N'
            i = j
            continue
        if c.isalpha() or c in '_$':
            j = i + 1
            while j < n and (src[j].isalnum() or src[j] in '_$'):
                j += 1
            w = src[i:j]
            toks.append(('ID', w))
            prev = w if w in REG_PREV else 'I'
            i = j
            continue
        # Multi-char operators
        if src[i:i + 3] in ('===', '!==', '>>>'):
            t = src[i:i + 3]
            toks.append(('PUNC', t))
            prev = t[-1]
            i += 3
            continue
        if src[i:i + 2] in ('==', '!=', '<=', '>=', '&&', '||', '++', '--', '+=', '-=', '*=', '/=', '%=', '<<', '>>'):
            t = src[i:i + 2]
            toks.append(('PUNC', t))
            prev = t[-1]
            i += 2
            continue
        toks.append(('PUNC', c))
        prev = c
        i += 1
    return toks


class _Scope:
    def __init__(self, parent=None, is_root=False):
        self.parent = parent
        self.is_root = is_root
        self.children = []
        self.decls = set()       # names declared in this scope
        self.refs = {}           # name -> count of identifier uses in this scope
        self.free = set()        # unresolved or outer-scope names used in this scope/subtree
        self.rename = {}         # local decl -> mangled short name
        if parent is not None:
            parent.children.append(self)

    def resolve(self, name):
        s = self
        while s is not None:
            if name in s.decls:
                return s
            s = s.parent
        return None


def js_scope_mangle(js: str) -> str:
    """Gerçek sözcüksel kapsam-duyarlı (lexical scope-aware) JS yerel ad kısaltıcı."""
    toks = js_tokenize(js)
    n = len(toks)
    # Build non-whitespace index for lookahead/lookbehind
    nw = [idx for idx, (k, _) in enumerate(toks) if k not in ('WS', 'NL')]
    m = len(nw)

    def nt(pos):
        return toks[nw[pos]] if 0 <= pos < m else (None, None)

    root = _Scope(None, is_root=True)
    # Track brace stack: each entry is (kind, scope_to_restore_or_None)
    # kind: 'FN' | 'CATCH' | 'OBJ' | 'BLK'
    brace_stack = []
    cur = root
    tok_scope = {}  # nw_pos -> Scope (for renamable identifier occurrences)
    var_mode = False
    var_depth = 0   # paren/bracket/brace depth inside var declaration
    var_expect_id = False

    OBJ_PREV = {'=', '(', '[', ',', ':', '?', 'return', '&&', '||', '!', '+', '-', '+=', '===', '==', '!==', '!='}
    FN_EXPR_PREV = {'=', '(', '[', ',', ':', '?', 'return', '&&', '||', '!', '+', '-', ';', None}

    p = 0
    while p < m:
        k, v = nt(p)
        pk, pv = nt(p - 1)
        nk, nv = nt(p + 1)

        if k == 'ID' and v == 'function' and pv != '.':
            # Function declaration or expression
            enclosing = cur
            fn_scope = _Scope(enclosing)
            # Is it a named function?
            name_pos = None
            if nk == 'ID':
                name_pos = p + 1
                fn_name = nv
                # Declaration if preceded by statement boundary (not expression operator)
                is_expr = pv in ('=', '(', '[', ',', ':', '?', 'return', '&&', '||', '!', '+', '-')
                if is_expr:
                    fn_scope.decls.add(fn_name)
                    tok_scope[name_pos] = fn_scope
                else:
                    enclosing.decls.add(fn_name)
                    tok_scope[name_pos] = enclosing
                p += 2
            else:
                p += 1
            # Parse parameter list (...)
            if p < m and nt(p)[1] == '(':
                p += 1
                while p < m and nt(p)[1] != ')':
                    tk, tv = nt(p)
                    if tk == 'ID' and tv not in JS_KW:
                        fn_scope.decls.add(tv)
                        tok_scope[p] = fn_scope
                    p += 1
                p += 1  # skip ')'
            # Enter function body '{'
            if p < m and nt(p)[1] == '{':
                brace_stack.append(('FN', cur, var_mode, var_depth, var_expect_id))
                cur = fn_scope
                var_mode = False
                var_depth = 0
                var_expect_id = False
                p += 1
            continue

        if k == 'ID' and v == 'catch' and pv != '.':
            c_scope = _Scope(cur)
            p += 1
            if p < m and nt(p)[1] == '(':
                p += 1
                if p < m and nt(p)[0] == 'ID':
                    c_scope.decls.add(nt(p)[1])
                    tok_scope[p] = c_scope
                    p += 1
                if p < m and nt(p)[1] == ')':
                    p += 1
            if p < m and nt(p)[1] == '{':
                brace_stack.append(('CATCH', cur, var_mode, var_depth, var_expect_id))
                cur = c_scope
                var_mode = False
                var_depth = 0
                var_expect_id = False
                p += 1
            continue

        if k == 'ID' and v == 'var' and pv != '.':
            var_mode = True
            var_depth = 0
            var_expect_id = True
            p += 1
            continue

        if k == 'PUNC':
            if v == '{':
                is_obj = (pv in OBJ_PREV) or (pk == 'PUNC' and pv in ('=', '(', '[', ',', ':', '?', '&&', '||', '!', '+'))
                if is_obj:
                    brace_stack.append(('OBJ', None, None, None, None))
                else:
                    brace_stack.append(('BLK', None, None, None, None))
                if var_mode:
                    var_depth += 1
            elif v == '}':
                if var_mode and var_depth > 0:
                    var_depth -= 1
                elif var_mode and var_depth == 0:
                    var_mode = False
                if brace_stack:
                    bk, prev_sc, vm, vd, ve = brace_stack.pop()
                    if bk in ('FN', 'CATCH'):
                        cur = prev_sc
                        var_mode, var_depth, var_expect_id = vm, vd, ve
            elif v in ('(', '['):
                if var_mode:
                    var_depth += 1
            elif v in (')', ']'):
                if var_mode:
                    if var_depth > 0:
                        var_depth -= 1
                    else:
                        var_mode = False
            elif v == ';' and var_mode and var_depth == 0:
                var_mode = False
            elif v == ',' and var_mode and var_depth == 0:
                var_expect_id = True
            p += 1
            continue

        if k == 'ID':
            if var_mode and var_depth == 0 and v == 'in':
                var_mode = False
                p += 1
                continue
            # Check if property access (.x) or object literal key ({ x: ... })
            in_obj = brace_stack and brace_stack[-1][0] == 'OBJ'
            is_prop = (pv == '.')
            is_obj_key = in_obj and nv == ':' and pv in ('{', ',')
            if not is_prop and not is_obj_key and v not in JS_KW:
                if var_mode and var_depth == 0 and var_expect_id:
                    cur.decls.add(v)
                    var_expect_id = False
                tok_scope[p] = cur
                cur.refs[v] = cur.refs.get(v, 0) + 1
            p += 1
            continue

        p += 1

    # Pass 2: collect all reference counts per resolved declaring scope & track free/outer names
    decl_counts = {}  # (Scope, name) -> count
    def collect_refs(sc):
        for name, cnt in sc.refs.items():
            owner = sc.resolve(name)
            if owner is None or owner.is_root:
                # Unresolved global: forbid this name in sc and all ancestors up to root
                x = sc
                while x is not None:
                    x.free.add(name)
                    x = x.parent
            else:
                decl_counts[(owner, name)] = decl_counts.get((owner, name), 0) + cnt
                # If referenced from inner scope, mark owner's name as visible down to sc
                x = sc
                while x is not None and x is not owner:
                    x.free.add((owner, name))
                    x = x.parent
        for ch in sc.children:
            collect_refs(ch)
    collect_refs(root)

    # Generate short identifier pool: a..z, A..Z, a0..z9, aa..zz
    alf = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ'
    pool = list(alf) + [f'{a}{b}' for a in alf for b in '0123456789' + alf]

    # Pass 3: top-down assign shortest non-conflicting names per scope
    def assign(sc):
        if not sc.is_root and sc.decls:
            forbidden = set(JS_KW)
            # Collect string free names from sc and all descendants
            def gather_forbidden(node):
                for item in node.free:
                    if isinstance(item, str):
                        forbidden.add(item)
                    else:
                        owner, orig = item
                        if owner is not sc:
                            forbidden.add(owner.rename.get(orig, orig))
                for ch in node.children:
                    gather_forbidden(ch)
            gather_forbidden(sc)
            # Also include already-assigned names in ancestor scopes if referenced in sc or descendants
            ordered = sorted(sc.decls, key=lambda x: (-decl_counts.get((sc, x), 0), x))
            idx = 0
            for name in ordered:
                while pool[idx] in forbidden:
                    idx += 1
                short = pool[idx]
                idx += 1
                sc.rename[name] = short
                forbidden.add(short)
        for ch in sc.children:
            assign(ch)
    assign(root)

    # Pass 4: rewrite tokens
    out = [t[1] for t in toks]
    for p_idx, sc in tok_scope.items():
        orig = toks[nw[p_idx]][1]
        owner = sc.resolve(orig)
        if owner is not None and orig in owner.rename:
            out[nw[p_idx]] = owner.rename[orig]
    return ''.join(out)


def birlesik_ikili(bir_path: str, ilc_path: str) -> bytes:
    ilc_rows = list(csv.reader(open(ilc_path, encoding='utf-8')))[1:]
    id_to_coord = {did: (int(round(float(lat) * 1000)), int(round(float(lon) * 1000))) for did, _, _, lat, lon in ilc_rows}
    bir_rows = list(csv.reader(open(bir_path, encoding='utf-8')))[1:]
    by_ust = {}
    for ust, ilce, lat, lon, giz in bir_rows:
        by_ust.setdefault(ust, []).append((ilce, int(round(float(lat) * 1000)), int(round(float(lon) * 1000)), int(giz)))
    bn, blats, blons, bgiz = [], bytearray(), bytearray(), bytearray()
    def enc_d(arr, d):
        if -127 <= d <= 127: arr.append(d & 0xFF)
        else: arr.append(0x80); arr.extend(d.to_bytes(2, 'big', signed=True))
    for ust, items in by_ust.items():
        ulat, ulon = id_to_coord[ust]
        bn.append(ust + ':' + ','.join(x[0] for x in items))
        for ilce, lat, lon, giz in items:
            enc_d(blats, lat - ulat); enc_d(blons, lon - ulon); bgiz.append(giz)
    return '\n'.join(bn).encode('utf-8') + b'\0' + bytes(blats) + bytes(blons) + bytes(bgiz)


TR_LOWER = str.maketrans({'I': 'ı', 'İ': 'i'})
TR_UPPER = str.maketrans({'i': 'İ', 'ı': 'I'})


def tr_duzgun_ad(ham: str) -> str:
    """IlceListesi.duzgunAd() ile birebir aynı tr-TR başlık düzeltmesi."""
    s = re.sub(r'\s*\((.)\)$', lambda m: '' if m.group(1).isupper() else m.group(0), ham.strip())
    kucuk = s.translate(TR_LOWER).lower()
    out = []
    bas = True
    for ch in kucuk:
        if bas and ch.isalpha():
            out.append(ch.translate(TR_UPPER).upper())
            bas = False
        else:
            out.append(ch)
            if not ch.isalnum():
                bas = True
            elif ch.isdigit():
                bas = False
    return ''.join(out)


def ilceler_ikili(csv_path: str) -> bytes:
    with open(csv_path, encoding='utf-8') as f:
        rows = list(csv.reader(f))[1:]
    by_il = {}
    for did, il, ilce, lat, lon in rows:
        il_d = tr_duzgun_ad(il)
        ilce_d = tr_duzgun_ad(ilce)
        by_il.setdefault(il_d, []).append((int(did), ilce_d, int(round(float(lat) * 1000)), int(round(float(lon) * 1000))))
    names = []
    dids, lat_hi, lat_lo, lon_hi, lon_lo = [bytearray() for _ in range(5)]
    pid, pilat, pilon = 0, 38000, 35000
    for il, items in by_il.items():
        names.append(il + ':' + ','.join('' if ilce == il else ilce for _, ilce, _, _ in items))
        ilat, ilon = items[0][2], items[0][3]
        for idx, (did, ilce, lat, lon) in enumerate(items):
            dd = did - pid
            pid = did
            if -127 <= dd <= 127:
                dids.append(dd & 0xFF)
            else:
                dids.append(0x80)
                dids.extend(dd.to_bytes(2, 'big', signed=True))
            dlat = (lat - pilat) if idx == 0 else (lat - ilat)
            dlon = (lon - pilon) if idx == 0 else (lon - ilon)
            z1 = (dlat << 1) ^ (dlat >> 31)
            z2 = (dlon << 1) ^ (dlon >> 31)
            lat_hi.append((z1 >> 8) & 0xFF); lat_lo.append(z1 & 0xFF)
            lon_hi.append((z2 >> 8) & 0xFF); lon_lo.append(z2 & 0xFF)
        pilat, pilon = ilat, ilon
    return '\n'.join(names).encode('utf-8') + b'\0' + bytes(dids + lat_hi + lat_lo + lon_hi + lon_lo)


def lisans_sikistir(txt: str) -> str:
    txt = re.sub(r'(?<!\n)\n(?!\n|\s{2,}|\d+\.|\()', ' ', txt)
    return re.sub(r' +', ' ', txt)


def css_var_kisalt(css: str, js: str):
    bulunan = []
    seen = set()
    for m in re.finditer(r'--[a-z][a-z0-9-]*', css):
        v = m.group(0)
        if v not in seen:
            seen.add(v)
            bulunan.append(v)
    alf = 'abcdefghijklmnopqrstuvwxyz'
    adlar = [f'--{c}' for c in alf] + [f'--{a}{b}' for a in alf for b in alf]
    esle = {v: adlar[i] for i, v in enumerate(bulunan)}
    pat = re.compile('|'.join(re.escape(k) for k in sorted(esle, key=len, reverse=True)))
    return pat.sub(lambda m: esle[m.group(0)], css), pat.sub(lambda m: esle[m.group(0)], js)


# Yalniz CSS icinde ve JS sinif dizgilerinde kullanilan guvenli tek-kelime siniflar
TEK_KELIME_SINIFLAR = [
    'karsilama', 'hareketsiz', 'suruklenen', 'kapaniyor', 'sekmeler', 'tarihler', 'kumeler', 'imsakiye',
    'degerler', 'anahtar', 'renkler', 'ikincil', 'ramazan', 'dipnot', 'etiket', 'isaret', 'miladi',
    'pusula', 'kadran', 'secili', 'hizali', 'aninda', 'basili', 'centik', 'yukari', 'merkez', 'dugme',
    'sayfa', 'perde', 'secim', 'kucuk', 'buyuk', 'ekran', 'hicri', 'sayac', 'sekme', 'bugun', 'rakam',
    'arama', 'kayan', 'gizli', 'akici', 'kuzey', 'kart', 'kutu', 'satir', 'metin', 'vurgu', 'kabe',
    'cuma', 'hane',
]


def _js_sinif_degistir(js: str, repl_cls_str) -> str:
    """JS icinde yalniz class:/className=/classList.*/querySelector* baglamindaki string literallerini donusturur."""
    pat_bas = re.compile(
        r'\b(?:(class)\s*:|(className)\s*=|(classList\.(?:add|remove|toggle|contains)|querySelector(?:All)?)\s*\()'
    )
    out = []
    pos = 0
    n = len(js)
    while pos < n:
        m = pat_bas.search(js, pos)
        if not m:
            out.append(js[pos:])
            break
        out.append(js[pos:m.end()])
        i = m.end()
        is_call = m.group(3) is not None
        p_depth = 1 if is_call else 0
        b_depth = 0
        while i < n:
            c = js[i]
            if c in ("'", '"'):
                j = i + 1
                while j < n:
                    if js[j] == '\\':
                        j += 2
                        continue
                    if js[j] == c:
                        j += 1
                        break
                    j += 1
                out.append(repl_cls_str(js[i:j]))
                i = j
                continue
            if c == '(':
                p_depth += 1
            elif c == ')':
                p_depth -= 1
                if is_call and p_depth == 0:
                    out.append(c)
                    i += 1
                    break
                if not is_call and p_depth < 0:
                    break
            elif c in ('{', '['):
                b_depth += 1
            elif c in ('}', ']'):
                if b_depth == 0:
                    break
                b_depth -= 1
            elif not is_call and p_depth == 0 and b_depth == 0 and c in (',', ';', '\n'):
                break
            out.append(c)
            i += 1
        pos = i
    return ''.join(out)


def css_sinif_kisalt(css: str, js: str, html: str):
    tireli = sorted(set(re.findall(r'\.([a-z][a-z0-9]*-[a-z0-9-]+)', css)), key=lambda s: (-len(s), s))
    # Tek-kelime siniflari yalniz CSS'de tanimliysa ekle
    tek = [s for s in TEK_KELIME_SINIFLAR if re.search(r'\.' + re.escape(s) + r'(?![a-zA-Z0-9_-])', css)]
    hepsi = tireli + tek
    alf = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789'
    adlar = [f'c{a}' for a in alf] + [f'c{a}{b}' for a in alf for b in alf]
    esle = {s: adlar[i] for i, s in enumerate(hepsi)}

    # 1. Tireli siniflar CSS + JS + HTML'de guvenle degisir (JS anahtar/ayar degerleriyle cakismaz)
    if tireli:
        pat_t = re.compile(r'(?<![a-zA-Z0-9_-])(?:' + '|'.join(re.escape(k) for k in tireli) + r')(?![a-zA-Z0-9_-])')
        css = pat_t.sub(lambda m: esle[m.group(0)], css)
        js = pat_t.sub(lambda m: esle[m.group(0)], js)
        html = pat_t.sub(lambda m: esle[m.group(0)], html)

    # 2. Tek-kelime siniflar: CSS'de yalniz .sinif secicisinde, HTML'de class="..." icinde,
    # JS'de yalniz string literalleri icinde (anahtar/degisken adina ASLA dokunmaz!)
    if tek:
        pat_s_css = re.compile(r'\.(' + '|'.join(re.escape(k) for k in tek) + r')(?![a-zA-Z0-9_-])')
        css = pat_s_css.sub(lambda m: '.' + esle[m.group(1)], css)
        pat_s_word = re.compile(r'(?<![a-zA-Z0-9_-])(' + '|'.join(re.escape(k) for k in tek) + r')(?![a-zA-Z0-9_-])')
        html = re.sub(r'class="([^"]*)"', lambda m: 'class="' + pat_s_word.sub(lambda w: esle[w.group(1)], m.group(1)) + '"', html)

        # JS'de yalniz sinif baglamindaki string literallerini degistir:
        # class:'...', className='...', classList.add/remove/toggle/contains('...'), querySelector/All('...')
        tek_set = set(tek)
        def repl_cls_str(s_lit):
            q = s_lit[0]
            inner = s_lit[1:-1]
            # Selector (.kart) veya boslukla ayrilmis sinif listesi ('kart sayac')
            inner2 = pat_s_word.sub(lambda w: esle[w.group(1)], inner)
            return q + inner2 + q

        js = _js_sinif_degistir(js, repl_cls_str)

    return css, js, html


def js_fallback_temizle(js: str) -> str:
    js = re.sub(r"function createShellMock\(\)\{.*?var api=hasNative\?window\.Android:createShellMock\(\);", "var api=window.Android;", js, flags=re.S)
    js = re.sub(r"var hasNative=typeof window\.Android==='object'&&window\.Android!==null;var mock=window\.EzanMock;", "", js)
    js = re.sub(r"var saatFarki=!hasNative&&mock\?mock\.saatFarki:0;", "", js)
    js = js.replace("isNative:hasNative,", "isNative:true,").replace("Date.now()+saatFarki", "Date.now()")
    js = re.sub(r"if\(!hasNative\)\{document\.addEventListener\('keydown',function\(e\)\{if\(e\.key==='Escape'&&!handleBack\(\)\)\{[^}]*\}\}\);?\}", "", js, flags=re.S)
    # Kullanılmayan bridge.js sarmalayıcı satırları ve release'de her zaman var olan Android metot kontrolleri
    js = re.sub(r"getInsets:function\(\)\{return currentInsets;?\},", "", js)
    js = re.sub(r"ilceler:function\(\)\{return parse\(api\.ilceler\(\),\[\]\);?\},", "", js)
    js = re.sub(r"konumIzni:function\(\)\{return String\(api\.konumIzni\(\)\);?\},", "", js)
    js = js.replace("api.sonHata?String(api.sonHata()):''", "String(api.sonHata())")
    js = js.replace("!!(api.animasyonKapali&&api.animasyonKapali())", "!!api.animasyonKapali()")
    js = js.replace("api.dilVerisi?JSON.parse(api.dilVerisi()):null", "JSON.parse(api.dilVerisi())")
    js = js.replace("api.dilSec?JSON.parse(api.dilSec(kod||'')):null", "JSON.parse(api.dilSec(kod||''))")
    js = js.replace("api.renkVeri?parse(api.renkVeri(String(ayar||'yesil'),!!koyu),null):null",
                    "parse(api.renkVeri(String(ayar||'yesil'),!!koyu),null)")
    js = js.replace("if(api.sesListesiIste)api.sesListesiIste(!!alarm)", "api.sesListesiIste(!!alarm)")
    js = js.replace("api.sesAdi?String(api.sesAdi(String(uri||''),!!alarm)):'Varsayılan'",
                    "String(api.sesAdi(String(uri||''),!!alarm))")
    js = js.replace("if(api.sesDinle)api.sesDinle(String(uri||''),!!alarm)", "api.sesDinle(String(uri||''),!!alarm)")
    js = js.replace("if(api.sesDurdur)api.sesDurdur()", "api.sesDurdur()")
    js = js.replace("if(api.sesDosyasiEkle)api.sesDosyasiEkle()", "api.sesDosyasiEkle()")
    js = js.replace("!!(api.sesDosyasiSil&&api.sesDosyasiSil(String(uri||'')))", "!!api.sesDosyasiSil(String(uri||''))")
    js = js.replace("if(api.dokunsal)api.dokunsal()", "api.dokunsal()")
    js = js.replace("EZAN_MODULLER", "$M")
    js = js.replace("E.dilAyari?E.dilAyari():''", "E.dilAyari()")
    js = js.replace("(E.dilListesi?E.dilListesi():[])", "E.dilListesi()")
    js = js.replace("if(dilAyar&&E.dilListesi)", "if(dilAyar)")
    js = js.replace("if(b.dilSec)b.dilSec(v)", "b.dilSec(v)")
    js = js.replace("b.sonHata?b.sonHata():''", "b.sonHata()")
    js = re.sub(r"E\.t\(78,yuvaAlarmDk\((\w+),on\)\)\|\|\(yuvaAlarmDk\(\1,on\)\+' dk'\)", r"E.t(78,yuvaAlarmDk(\1,on))", js)
    js = js.replace("E.t(99+idx)||c[1]", "E.t(99+idx)")
    js = js.replace("E.t(6,E.VAKITLER[d.siradaki])||E.VAKITLER[d.siradaki]", "E.t(6,E.VAKITLER[d.siradaki])")
    js = js.replace("E.t(6+h.ay)||h.ayAdi", "E.t(6+h.ay)")
    js = js.replace(
        "var v=b.dilVerisi?b.dilVerisi():null;var metinler=(v&&v.metinler)||[];var kod=(v&&v.kod)||'tr';"
        "var ayar=(v&&v.ayar)||'';var rtl=!!(v&&v.rtl);var diller=(v&&v.diller)||[['tr','Türkçe']];",
        "var v=b.dilVerisi(),metinler=v.metinler,kod=v.kod,ayar=v.ayar,rtl=!!v.rtl,diller=v.diller;"
    )
    # Release'de renk.js (window.EzanRenk) yok ve isNative=true: ölü tarayıcı yedek dallarını kaldır
    js = js.replace("Ezan.VAKITLER=Ezan.VAKITLER||['İmsak','Güneş','Öğle','İkindi','Akşam','Yatsı'];", "")
    js = js.replace("Ezan.dilKodu?Ezan.dilKodu():'tr'", "Ezan.dilKodu()")
    js = js.replace("(Ezan.t&&h.ay>=1&&h.ay<=12)?Ezan.t(6+h.ay):h.ayAdi", "h.ay>=1&&h.ay<=12?Ezan.t(6+h.ay):h.ayAdi")
    js = js.replace("var R=window.EzanRenk||{", "var R={")
    js = re.sub(r"\['(yesil|mavi|mor|bordo|kehribar|antrasit)','[^']*','(#[^']+)','(#[^']+)'\]", r"['\1','','\2','\3']", js)
    js = re.sub(r"if\(R\.palet\)return R\.palet\(k\)\.map\(R\.yaz\);var v=b\.renkVeri&&b\.renkVeri\(k,false\);return v\?v\.p:\[[^\]]+\];?",
                "return b.renkVeri(k,false).p;", js)
    js = js.replace("var rv=!R.palet&&b.renkVeri?b.renkVeri(renkAyar,koyu):null;var p=rv?rv.p:Ezan.palet(renkAyar);",
                    "var rv=b.renkVeri(renkAyar,koyu),p=rv.p;")
    js = js.replace("var z=rv?rv.z:R.zemin(R.palet(renkAyar),koyu).map(R.yaz);", "var z=rv.z;")
    js = re.sub(r"if\(window\.matchMedia\)\{var mq=window\.matchMedia\('\(prefers-color-scheme: dark\)'\);var mqDegisti=function\(\)\{if\(!b\.isNative\)\{sistemKoyu=mq\.matches;Ezan\.temaUygula\(\);?\}\};if\(mq\.addEventListener\)mq\.addEventListener\('change',mqDegisti\);?\}", "", js)
    js = re.sub(r"if\(E\.ayar\('kible_gunluk',''\)==='1'\)\{[^}]*\}", "", js)
    js = re.sub(r"\|\|\(\(d>0\?'Sağa':'Sola'\)\+' doğru '\+Math\.round\(Math\.abs\(d\)\)\+'° dönün'\)", "", js)
    js = re.sub(r"\((?:E|Ezan)\.t\s*&&\s*((?:E|Ezan)\.t\([^)]*\))\)\s*\|\|\s*'[^']*'", r'\1', js)
    js = re.sub(r"((?:E|Ezan)\.t\([^)]*\))\s*\|\|\s*'[^']*'", r'\1', js)
    js = re.sub(r"((?:E|Ezan)\.t\([^()\n]*\))\s*\|\|\s*\([^()\n']*'[^'\n()]*'[^()\n']*\)", r'\1', js)
    js = re.sub(r"(?<![a-zA-Z0-9_$])\(((?:E|Ezan)\.t\([^()\n]*\))\)", r'\1', js)
    return js


# Yalnız JS içi dahili seçenek/yapı nesne alanları (Java/JSON/DOM/CSS ile çakışmayan)
JS_DAHILI_ALANLAR = [
    'olusturuldu', 'minGenislik', 'aktifDugme', 'secenekler', 'ozelPanel', 'icerikKur', 'kapaninca', 'baslangic',
    'yerlestir', 'silinebilir', 'ilerleme', 'dugmeler', 'gosterge', 'degisince', 'secince', 'olustur',
    'basladi', 'baslik', 'etiket', 'herYer', 'ayarla', 'goster', 'kapBoy', 'kapali', 'secili',
    'dugme', 'govde', 'deger', 'satir', 'metin', 'gizle', 'kapEn', 'sonra', 'zaman', 'kutu',
]

# Yalnız window.bridge (b.*) içindeki JS sarmalayıcı metotları (window.Android / api.* korunur!)
BRIDGE_METOTLAR = [
    'setSystemBarTheme', 'konumTakipGuncelle', 'konumTakipDurumu', 'bildirimIzniIste', 'animasyonKapali',
    'sesDosyasiEkle', 'sesDosyasiSil', 'getAppVersion', 'konumIzniIste', 'ayarEkraniAc', 'isSystemDark',
    'kibleBaslat', 'kibleDurdur', 'uyariDurumu', 'sesListesi', 'sesDurdur', 'dilVerisi', 'konumBul',
    'renkVeri', 'sesDinle', 'dokunsal', 'isNative', 'ayarlar', 'ayarYaz', 'ilceAra', 'ramazan',
    'sonHata', 'gunler', 'dilSec', 'sesAdi', 'onBack', 'simdi',
]


def js_bridge_kisalt(js: str) -> str:
    """window.bridge = {...} tanım anahtarlarını ve b.<ad> çağrılarını build-time kısaltır (api.* korunur)."""
    alf = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ'
    esle = {k: f'${alf[i]}' for i, k in enumerate(BRIDGE_METOTLAR)}
    # 1) window.bridge = { ... } bloğu içindeki üst-düzey anahtar adlarını değiştir
    m = re.search(r'window\.bridge=\{', js)
    if not m:
        return js
    start = m.end()
    depth = 1
    i = start
    n = len(js)
    while i < n and depth > 0:
        c = js[i]
        if c in ("'", '"'):
            i += 1
            while i < n:
                if js[i] == '\\': i += 2; continue
                if js[i] == c: i += 1; break
                i += 1
            continue
        if c == '{': depth += 1
        elif c == '}': depth -= 1
        i += 1
    body = js[start:i - 1]
    # Sadece depth=0 anahtar konumlarını değiştir
    toks_b = js_tokenize(body)
    nw_b = [idx for idx, (k, _) in enumerate(toks_b) if k not in ('WS', 'NL')]
    out_b = [t[1] for t in toks_b]
    d_b = 0
    for p in range(len(nw_b)):
        k, v = toks_b[nw_b[p]]
        if k == 'PUNC':
            if v in ('{', '(', '['): d_b += 1
            elif v in ('}', ')', ']'): d_b -= 1
        elif k == 'ID' and d_b == 0 and v in esle:
            pv = toks_b[nw_b[p - 1]][1] if p > 0 else ','
            nv = toks_b[nw_b[p + 1]][1] if p + 1 < len(nw_b) else None
            if pv == ',' and nv == ':':
                out_b[nw_b[p]] = esle[v]
    js = js[:start] + ''.join(out_b) + js[i - 1:]
    # 2) Tüm dosyada b.<metot> çağrılarını değiştir (yalnız tam `b.` öneki, `api.` değil!)
    pat = re.compile(r'(?<![a-zA-Z0-9_$.])b\.(' + '|'.join(re.escape(k) for k in BRIDGE_METOTLAR) + r')(?![a-zA-Z0-9_$])')
    return pat.sub(lambda mm: 'b.' + esle[mm.group(1)], js)


def js_ic_prop_kisalt(js: str, kok: str) -> str:
    """Yalnız dahili Ezan.*, modül r.* ve dahili JS yapı alanlarını build-time kısaltır."""
    java_all = ''
    java_kok = os.path.join(kok, 'app', 'src', 'main', 'java')
    for root, _, fns in os.walk(java_kok):
        for fn in fns:
            if fn.endswith('.java'):
                java_all += open(os.path.join(root, fn), encoding='utf-8').read()
    ezan_defs = set(re.findall(r'\b(?:Ezan|E)\.([a-zA-Z_][a-zA-Z0-9_]{3,})\s*=', js))
    r_defs = set(re.findall(r'\br\.([a-zA-Z_][a-zA-Z0-9_]{3,})\s*=', js))
    cands = sorted(ezan_defs | r_defs)
    obj_keys = set(re.findall(r'(?<![a-zA-Z0-9_$])([a-zA-Z_][a-zA-Z0-9_]{3,})\s*:', js))
    java_strs = set(re.findall(r'"([a-zA-Z_][a-zA-Z0-9_]{3,})"', java_all))
    java_meths = set(re.findall(r'\bpublic\s+\S+\s+([a-zA-Z_][a-zA-Z0-9_]+)\s*\(', java_all))
    dom_koru = {
        'bridge', 'moduller', 'value', 'textContent', 'innerHTML', 'className', 'classList', 'hidden', 'disabled',
        'style', 'dataset', 'title', 'checked', 'scrollTop', 'focus', 'blur', 'click', 'remove', 'children',
        'length', 'name', 'type', 'width', 'height', 'left', 'right', 'bottom', 'status', 'result', 'target',
    }
    safe = [k for k in cands if k not in obj_keys and k not in java_strs and k not in java_meths and k not in dom_koru]
    struct_safe = [k for k in JS_DAHILI_ALANLAR if k not in java_strs and k not in java_meths and k not in dom_koru
                   and k not in safe] + ['kapat']
    alf = 'abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ'
    adlar = [f'_{a}' for a in alf] + [f'_{a}{b}' for a in alf for b in alf]
    esle_dot = {k: adlar[i] for i, k in enumerate(safe)}
    esle_struct = {k: adlar[len(safe) + i] for i, k in enumerate(struct_safe)}
    # Yalnız Ezan.ayar / E.ayar ve Ezan.ayarYaz / E.ayarYaz (api.ayarYaz / d.ayar korunur)
    ezan_ozel = {'ayar': '_$', 'ayarYaz': '_$$'}
    # Token tabanlı güvenli değiştirme (string/regex literallerine ASLA dokunmaz!)
    toks = js_tokenize(js)
    nw = [idx for idx, (k, _) in enumerate(toks) if k not in ('WS', 'NL')]
    m = len(nw)
    out = [t[1] for t in toks]
    for p in range(m):
        k, v = toks[nw[p]]
        if k != 'ID':
            continue
        pv = toks[nw[p - 1]][1] if p > 0 else None
        ppv = toks[nw[p - 2]][1] if p > 1 else None
        nv = toks[nw[p + 1]][1] if p + 1 < m else None
        if pv == '.':
            if ppv in ('Ezan', 'E') and v in ezan_ozel:
                out[nw[p]] = ezan_ozel[v]
            elif v in esle_dot:
                out[nw[p]] = esle_dot[v]
            elif v in esle_struct:
                out[nw[p]] = esle_struct[v]
        elif v in esle_struct and nv == ':' and pv in ('{', ','):
            out[nw[p]] = esle_struct[v]
    return ''.join(out)


def js_son_sikistir(js: str) -> str:
    """String/regex literallerine dokunmadan true->!0, false->!1, güvenli arrow fn ve gereksiz ;} temizler."""
    toks = js_tokenize(js)
    n = len(toks)
    # 1) Güvenli anonim function(...) { ... } -> (...)=>{ ... } (this/arguments yoksa, new öncesi değilse)
    nw = [idx for idx, (k, _) in enumerate(toks) if k not in ('WS', 'NL')]
    m = len(nw)
    replace_map = {}
    p = 0
    while p < m:
        k, v = toks[nw[p]]
        if k == 'ID' and v == 'function':
            pv = toks[nw[p - 1]][1] if p > 0 else None
            nv = toks[nw[p + 1]][1] if p + 1 < m else None
            # Anonim fonksiyon ifadesi: öncesinde new/./nokta yok, hemen '(' geliyor
            if pv in ('(', ',', ':', '=', '?', 'return', '&&', '||', '!', '[') and nv == '(':
                # Parametre sonunu ')' bul
                q = p + 2
                while q < m and toks[nw[q]][1] != ')':
                    q += 1
                if q + 1 < m and toks[nw[q + 1]][1] == '{':
                    # Gövde sonunu '}' bul ve this/arguments var mı bak
                    depth = 1
                    r = q + 2
                    has_this = False
                    while r < m and depth > 0:
                        tk, tv = toks[nw[r]]
                        if tv == '{':
                            depth += 1
                        elif tv == '}':
                            depth -= 1
                        elif tk == 'ID' and tv in ('this', 'arguments'):
                            has_this = True
                        r += 1
                    if depth == 0 and not has_this:
                        # function tokenini sil, ')' sonrasına '=>' ekle
                        replace_map[nw[p]] = ''
                        # tek parametre ise parantezleri de kaldır: (a)=>{ -> a=>{
                        if q == p + 3 and toks[nw[p + 2]][0] == 'ID':
                            replace_map[nw[p + 1]] = ''
                            replace_map[nw[q]] = '=>'
                        else:
                            replace_map[nw[q]] = ')=>'
                        # Tek ifade {return EXPR} -> EXPR (EXPR '{' ile başlamıyorsa ve üst düzey ;/, yoksa)
                        body_end = r - 1  # '}' konumu
                        if q + 3 < body_end and toks[nw[q + 2]] == ('ID', 'return') and toks[nw[q + 3]][1] != '{':
                            # Kalan gövdede üst düzey ';' (sondaki hariç) veya ',' var mı bak
                            ok_expr = True
                            d_p = d_b = d_k = 0
                            last_t = body_end - 1
                            if toks[nw[last_t]][1] == ';':
                                last_t -= 1
                            for u in range(q + 3, last_t + 1):
                                _, uv = toks[nw[u]]
                                if uv == '(': d_p += 1
                                elif uv == ')': d_p -= 1
                                elif uv == '[': d_b += 1
                                elif uv == ']': d_b -= 1
                                elif uv == '{': d_k += 1
                                elif uv == '}': d_k -= 1
                                elif d_p == 0 and d_b == 0 and d_k == 0 and uv in (';', ','):
                                    ok_expr = False
                                    break
                            if ok_expr and d_p == 0 and d_b == 0 and d_k == 0 and last_t >= q + 3:
                                # '{', 'return', sondaki ';' ve '}' sil, return sonrası WS'yi de sil
                                replace_map[nw[q + 1]] = ''
                                replace_map[nw[q + 2]] = ''
                                for wi in range(nw[q + 2] + 1, nw[q + 3]):
                                    replace_map[wi] = ''
                                if toks[nw[body_end - 1]][1] == ';':
                                    replace_map[nw[body_end - 1]] = ''
                                replace_map[nw[body_end]] = ''
        p += 1

    out = []
    for i, (k, v) in enumerate(toks):
        if i in replace_map:
            out.append(replace_map[i])
            continue
        if k == 'ID' and v == 'true':
            prev_nw = next((toks[j][1] for j in range(i - 1, -1, -1) if toks[j][0] not in ('WS', 'NL')), '')
            nxt_nw = next((toks[j][1] for j in range(i + 1, n) if toks[j][0] not in ('WS', 'NL')), '')
            if prev_nw != '.' and nxt_nw != ':':
                out.append('!0')
                continue
        elif k == 'ID' and v == 'false':
            prev_nw = next((toks[j][1] for j in range(i - 1, -1, -1) if toks[j][0] not in ('WS', 'NL')), '')
            nxt_nw = next((toks[j][1] for j in range(i + 1, n) if toks[j][0] not in ('WS', 'NL')), '')
            if prev_nw != '.' and nxt_nw != ':':
                out.append('!1')
                continue
        elif k == 'PUNC' and v == ';':
            nxt_nw = next((toks[j][1] for j in range(i + 1, n) if toks[j][0] not in ('WS', 'NL')), '')
            if nxt_nw == '}':
                continue
        out.append(v)
    return ''.join(out)


def js_smoke_test(js_code: str):
    """Paketlenen JS'yi Node icinde sozdizimi + temel calisma testiyle dogrular."""
    smoke = r"""
const fs = require('fs');
const vm = require('vm');
const code = fs.readFileSync(process.argv[2], 'utf8');
function mkEl(tag) {
  const e = {
    tagName: (tag || 'DIV').toUpperCase(),
    children: [], style: { setProperty() {}, removeProperty() {} }, dataset: {}, attributes: {}, _cls: new Set(),
    parentNode: null, offsetWidth: 100, offsetHeight: 40, scrollTop: 0,
    className: '', textContent: '', innerHTML: '', hidden: false, disabled: false, value: '', checked: false,
    classList: {
      add(...a) { a.forEach(x => e._cls.add(x)); },
      remove(...a) { a.forEach(x => e._cls.delete(x)); },
      toggle(x, f) { if (f === undefined) { e._cls.has(x) ? e._cls.delete(x) : e._cls.add(x); } else if (f) e._cls.add(x); else e._cls.delete(x); },
      contains(x) { return e._cls.has(x); }
    },
    appendChild(c) { if (c) { c.parentNode = this; this.children.push(c); } return c; },
    insertBefore(c) { if (c) { c.parentNode = this; this.children.unshift(c); } return c; },
    get firstChild() { return this.children[0] || null; },
    remove() {},
    setAttribute(k, v) { this.attributes[k] = String(v); },
    getAttribute(k) { return this.attributes[k] || ''; },
    addEventListener(ev, fn) { (this._ev = this._ev || {})[ev] = fn; }, removeEventListener() {},
    getContext() { return null; },
    querySelector() { return mkEl('span'); },
    querySelectorAll() { return []; },
    getBoundingClientRect() { return { top: 0, left: 0, right: 100, bottom: 100, width: 100, height: 100 }; },
    scrollIntoView() {}, scrollTo() {}, focus() {}, blur() {}
  };
  return e;
}
const root = mkEl('div'), ekranlar = mkEl('main'), sekmeler = mkEl('nav');
const doc = {
  documentElement: mkEl('html'), body: mkEl('body'), head: mkEl('head'),
  createElement: mkEl, createElementNS: (_, t) => mkEl(t), createTextNode: (t) => ({ nodeValue: t }),
  getElementById(id) { return id === 'ekranlar' ? ekranlar : id === 'sekmeler' ? sekmeler : root; },
  querySelector() { return mkEl('meta'); },
  querySelectorAll() { return []; },
  addEventListener() {}
};
const prefs = { ilce: 'd:83', tema: 'sistem', renk: 'yesil' };
const metinler = Array.from({ length: 121 }, (_, i) => 'M' + i + ' {0}');
const ctx = {
  document: doc, console, setTimeout, clearTimeout, setInterval, clearInterval,
  requestAnimationFrame: fn => setTimeout(fn, 0), cancelAnimationFrame: clearTimeout,
  location: { reload() {} }, navigator: {}, CSS: { supports: () => true },
  matchMedia: () => ({ matches: false, addEventListener() {}, addListener() {} }),
  Intl, Math, Date, JSON, Object, Array, String, Number, Boolean, RegExp, Error, parseInt, parseFloat, isFinite, isNaN,
  addEventListener() {}, removeEventListener() {}, innerWidth: 400, innerHeight: 800, devicePixelRatio: 2,
  Android: {
    getAppVersion: () => '1.0',
    getInsets: () => '{"top":0,"right":0,"bottom":0,"left":0,"klavye":0}',
    isSystemDark: () => false, animasyonKapali: () => false, setSystemBarTheme() {},
    ayarlar: () => JSON.stringify(prefs), ayarYaz: (k, v) => { prefs[k] = v; return true; },
    dilVerisi: () => JSON.stringify({ kod: 'en', ayar: 'en', rtl: false, diller: [['en', 'English']], metinler }),
    dilSec: (k) => JSON.stringify({ kod: k || 'en', ayar: k || '', rtl: false, diller: [['en', 'English']], metinler }),
    renkVeri: () => JSON.stringify({ p: ['#2E7D5F','#3D9473','#23634B','#59B390','#183D2F','#0E231B','#23634B','#6CC7A4','#FFFFFF','#0E231B'], z: ['#E9EBE6','#F6F7F4','#D4E2DB','#DCE6E0','#CFDCD5','#5E676B','#FFFFFF'], y: 'yesil' }),
    ilceler: () => '[{"id":"d:83","il":"Kenya","ad":"Nairobi"}]',
    ilceAra: () => '[{"id":"d:83","il":"Kenya","ad":"Nairobi"}]',
    ilce: () => '{"id":"d:83","il":"Kenya","ad":"Nairobi"}',
    durum: () => JSON.stringify({ ok: true, tarih: '2026-12-16', vakitler: ['06:40','08:10','13:02','15:24','17:38','19:03'], siradaki: 2, siradakiSaat: '13:02', hedefMs: Date.now() + 3600000, hicri: { yil: 1448, ay: 7, gun: 6, ayAdi: 'Rajab' }, kaynak: 'hesap' }),
    gunler: () => JSON.stringify({ ok: true, gunler: [] }),
    saatFarkiMs: () => 10800000, ramazan: () => 'null',
    veriOzeti: () => JSON.stringify({ kumeler: [], uyarilar: [] }),
    uyariDurumu: () => JSON.stringify({ bildirim: 'var', kesin: true, tamEkran: true, pilKisitli: false }),
    sesAdi: () => 'Default', sesListesiIste() {}, sesDurdur() {},
    konumIzni: () => 'yok', konumBul() {},
    konumTakipDurumu: () => JSON.stringify({ acik: false, onPlan: false, arkaPlan: false }),
    kibleBaslat: () => JSON.stringify({ kible: 151.5, sensor: 'var' }),
    kibleDurdur() {}, sonHata: () => '', dokunsal() {}
  }
};
ctx.window = ctx;
vm.runInNewContext(code, ctx, { filename: 'a.js' });
if (!ctx.Ezan || !ctx.Ezan.t || !ctx.app) throw new Error('Ezan/app init failed');
if (ekranlar.children.length < 4) throw new Error('Expected 4 modules mounted, got ' + ekranlar.children.length);
sekmeler.children.forEach(c => { if (c._ev && c._ev.click) c._ev.click(); });
process.exit(0);
"""
    with tempfile.NamedTemporaryFile('w', suffix='.js', delete=False, encoding='utf-8') as tf:
        tf.write(js_code)
        tf_path = tf.name
    with tempfile.NamedTemporaryFile('w', suffix='.js', delete=False, encoding='utf-8') as sf:
        sf.write(smoke)
        sf_path = sf.name
    try:
        subprocess.run(['node', '--check', tf_path], check=True)
        subprocess.run(['node', sf_path, tf_path], check=True)
    finally:
        os.unlink(tf_path)
        os.unlink(sf_path)


def main():
    kok = sys.argv[1]
    cikti = sys.argv[2]
    assets = os.path.join(kok, 'app', 'src', 'main', 'assets')

    css = css_kucult(open(os.path.join(assets, 'style.css'), encoding='utf-8').read())

    js_sirasi = [
        'bridge.js', 'dil.js', 'ortak.js',
        'moduller/vakitler.js', 'moduller/imsakiye.js', 'moduller/kible.js', 'moduller/ayarlar.js',
        'uygulama.js',
    ]
    js_parcalar = []
    for p in js_sirasi:
        tam = os.path.join(assets, p)
        if os.path.exists(tam):
            js_parcalar.append(js_kucult(open(tam, encoding='utf-8').read()))
        if p == 'ortak.js':
            js_parcalar.append("window.EZAN_MODULLER=['vakitler','imsakiye','kible','ayarlar']")
    js_tek = "'use strict';" + re.sub(r"'use strict';?", '', ';\n'.join(js_parcalar))
    js_tek = re.sub(r'\bconsole\.(?:log|warn|error)\([^;\n]*\);?', '', js_tek)
    js_tek = js_son_sikistir(js_scope_mangle(js_bridge_kisalt(js_ic_prop_kisalt(js_fallback_temizle(js_tek), kok))))
    css, js_tek = css_var_kisalt(css, js_tek)

    html = (
        '<!DOCTYPE html><html lang="tr"><head><meta charset="utf-8">'
        '<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover,user-scalable=no">'
        '<meta name="color-scheme" content="light dark"><meta name="theme-color" content="#E9EBE6">'
        '<title>Kala</title><link rel="stylesheet" href="s.css"></head>'
        '<body><div id="uygulama"><main id="ekranlar"></main>'
        '<nav id="sekmeler" class="sekmeler" role="tablist"></nav></div>'
        '<script src="a.js"></script></body></html>'
    )
    css, js_tek, html = css_sinif_kisalt(css, js_tek, html)
    css = css_keyframes_kisalt(css)
    js_smoke_test(js_tek)

    dosyalar = [
        ('veri/ilc', ilceler_ikili(os.path.join(assets, 'veri', 'ilceler.csv'))),
        ('veri/bir', birlesik_ikili(os.path.join(assets, 'veri', 'birlesik_ilceler.csv'), os.path.join(assets, 'veri', 'ilceler.csv'))),
        ('veri/dun', open(os.path.join(assets, 'veri', 'dunya.csv'), 'rb').read()),
    ]
    ist_b = open(os.path.join(assets, 'veri', 'istisnalar.csv'), 'rb').read()
    if len([l for l in ist_b.splitlines() if l.strip() and not l.startswith(b'district_id')]) > 0:
        dosyalar.append(('veri/ist', ist_b))
    dosyalar.extend([
        ('a.js', js_tek.encode('utf-8')),
        ('s.css', css.encode('utf-8')),
        ('index.html', html.encode('utf-8')),
        ('lisans.txt', lisans_sikistir(open(os.path.join(kok, 'LICENSE'), encoding='utf-8').read()).encode('utf-8')),
    ])
    diller_dat = os.path.join(assets, 'diller.dat')
    if os.path.exists(diller_dat):
        dosyalar.append(('diller.dat', open(diller_dat, 'rb').read()))

    buf = bytearray()
    buf.extend(struct.pack('>H', len(dosyalar)))
    for ad, veri in dosyalar:
        ad_b = ad.encode('utf-8')
        buf.append(len(ad_b))
        buf.extend(ad_b)
        buf.extend(struct.pack('>I', len(veri)))
        buf.extend(veri)

    lz = lzma.compress(bytes(buf), format=lzma.FORMAT_ALONE, filters=[
        {'id': lzma.FILTER_LZMA1, 'dict_size': 1 << 20, 'lc': 2, 'lp': 0, 'pb': 0, 'mode': lzma.MODE_NORMAL,
         'nice_len': 192, 'mf': lzma.MF_BT4}
    ])
    lz = lz[:5] + struct.pack('<Q', len(buf)) + lz[13:]
    os.makedirs(os.path.dirname(cikti), exist_ok=True)
    with open(cikti, 'wb') as f:
        f.write(lz)
    print(f'paketle.py: {len(dosyalar)} dosya -> raw={len(buf)} B, p.lz={len(lz)} B')


if __name__ == '__main__':
    main()
