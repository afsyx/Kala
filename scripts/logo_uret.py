#!/usr/bin/env python3
"""
Kala Kristal Sağ El logosu üreticisi.

Kullanım:
    python3 -I scripts/logo_uret.py app/src/main/res

Ürettikleri:
  - drawable/ic_kala_bg_<renk>.xml   (6 hazır renk: köşegen gradyan + radyal ışıltı)
  - drawable/ic_kala_fg_<renk>.xml   (6 hazır renk: 19 kristal faset + ışık sırtı + parmak arası gölge)
  - drawable/ic_kala_mono.xml        (Android 13+ <monochrome>: Kristal Mozaik gerçek şeffaf kesimler)
  - drawable/ic_bildirim.xml         (24 dp durum çubuğu: Kristal Mozaik, boğumsuz ve kalınlaştırılmış kesim)
  - mipmap-anydpi/ic_launcher.xml    (varsayılan: yesil)
  - mipmap-anydpi/ic_launcher_<renk>.xml (6 hazır renk için <adaptive-icon>)
"""
import math
import os
import sys

# 19 kristal faset: (noktalar [(x,y), ...], ton indeksi 0..9, parmak/bölüm grubu)
# Koordinatlar: viewBox 0 0 108 108, güvenli alan 18..90.
FASETLER = [
    # 1. İşaret parmağı
    ([(39, 38), (36, 26), (43, 27), (47, 33)], 0),
    ([(45, 52), (39, 38), (47, 33), (54, 48)], 1),
    # 2. Orta parmak
    ([(47, 33), (43, 27), (48, 19)], 8),
    ([(47, 33), (48, 19), (54, 25), (56, 31)], 2),
    ([(54, 48), (47, 33), (56, 31), (63, 46)], 3),
    # 3. Yüzük parmağı
    ([(56, 31), (54, 25), (59, 22)], 1),
    ([(56, 31), (59, 22), (64, 30), (65, 34)], 4),
    ([(63, 46), (56, 31), (65, 34), (71, 48)], 2),
    # 4. Serçe parmağı
    ([(65, 34), (64, 30), (70, 31), (74, 40)], 5),
    ([(71, 48), (65, 34), (74, 40), (78, 52)], 4),
    # Avuç (merkez odak 60,68)
    ([(45, 52), (54, 48), (60, 68), (46, 62)], 7),
    ([(54, 48), (63, 46), (60, 68)], 9),
    ([(63, 46), (71, 48), (60, 68)], 4),
    ([(71, 48), (78, 52), (79, 70), (60, 68)], 5),
    ([(60, 68), (79, 70), (70, 89)], 6),
    ([(60, 68), (70, 89), (53, 89)], 5),
    ([(60, 68), (53, 89), (44, 77), (46, 62)], 3),
    # Başparmak
    ([(46, 62), (33, 53), (28, 59)], 0),
    ([(46, 62), (28, 59), (44, 77)], 4),
]

# 6 hazır renk paleti: (anahtar, bg2 üst, bg1 alt, glow, 10 faset tonu 0..9)
PALETLER = [
    ('yesil', '#2B5B4C', '#0E201A', '#95E3C8',
     ['#F6FFFB', '#DCF7EC', '#B0E4D0', '#7AC7AC', '#4F9E84', '#337A64', '#1F5343', '#CBEFE2', '#E9FFF6', '#61B297']),
    ('mavi', '#294E75', '#0D1927', '#9BC8F5',
     ['#F5FAFF', '#D8ECFF', '#A6CEF8', '#70ACEA', '#4482C7', '#2A5E99', '#1A406C', '#C1E0FF', '#EBF5FF', '#5896DA']),
    ('mor', '#4B3E73', '#151126', '#C4B6ED',
     ['#FAF8FF', '#E6E0FB', '#C4B6F0', '#9A88DA', '#725EC0', '#514196', '#372B6B', '#D6CBF7', '#F2EEFF', '#8573CE']),
    ('bordo', '#6B2B39', '#240E14', '#F2A5B4',
     ['#FFF4F6', '#FCD9E0', '#F0ADB9', '#DC7B8E', '#BC5268', '#903448', '#642030', '#F7C4CE', '#FFE8ED', '#CC667B']),
    ('kehribar', '#66481F', '#21160A', '#F2CB82',
     ['#FFFBF2', '#FBEACC', '#F0CC8B', '#DDA952', '#BD8630', '#91621B', '#644110', '#F6DCAC', '#FFF3DA', '#CE9841']),
    ('antrasit', '#313D44', '#101417', '#B8C6CC',
     ['#FFFFFF', '#E7EEF1', '#C2CFD6', '#95A9B3', '#6A808B', '#485B66', '#2D3C45', '#D6E1E6', '#F3F7F9', '#7E94A0']),
]

# Kristal Mozaik negatif kesim parçaları (gerçek şeffaf boşluklu poligonlar):
#   monochrome (108dp): 4 parmak (boğumlu = 8 parça) + 6 avuç parçası + 2 başparmak parçası = 16 parça
#   bildirim   (24dp):  4 parmak (boğumsuz = 4 parça) + 6 avuç parçası + 2 başparmak parçası = 12 parça
# Her parça için hangi kenarların kesim çizgisine denk geldiği kesim haritasından otomatik bulunur.
PARMAK_KESIM = {
    ((54, 48), (47, 33)), ((47, 33), (43, 27)),
    ((63, 46), (56, 31)), ((56, 31), (54, 25)),
    ((71, 48), (65, 34)), ((65, 34), (64, 30)),
}
BOGUM_KESIM = {
    ((39, 38), (47, 33)), ((47, 33), (56, 31)), ((56, 31), (65, 34)), ((65, 34), (74, 40)),
}
AVUC_KESIM = {
    ((45, 52), (54, 48)), ((54, 48), (63, 46)), ((63, 46), (71, 48)), ((71, 48), (78, 52)),
    ((54, 48), (60, 68)), ((71, 48), (60, 68)), ((46, 62), (60, 68)),
    ((60, 68), (79, 70)), ((60, 68), (53, 89)), ((46, 62), (28, 59)),
}


def kenar_anahtar(a, b):
    return (a, b) if a <= b else (b, a)


def kesim_seti(raw):
    return {kenar_anahtar(a, b) for a, b in raw}


def saat_yonu_alani(pts):
    s = 0.0
    for i in range(len(pts)):
        x1, y1 = pts[i]
        x2, y2 = pts[(i + 1) % len(pts)]
        s += x1 * y2 - x2 * y1
    return s * 0.5


def ccw_yap(pts):
    return list(pts) if saat_yonu_alani(pts) > 0 else list(reversed(pts))


def yarim_duzlem_kirp(poly, p1, p2, inset):
    """CCW poligonu p1->p2 kenarından içeriye inset kadar ötelenmiş yarım düzlemle kırpar."""
    if not poly or inset <= 0:
        return poly
    dx, dy = p2[0] - p1[0], p2[1] - p1[1]
    L = math.hypot(dx, dy)
    if L < 1e-9:
        return poly
    # CCW kenarın iç normali: (-dy/L, dx/L)
    nx, ny = -dy / L, dx / L
    # Doğru: (x - p1x)*nx + (y - p1y)*ny >= inset
    def dist(pt):
        return (pt[0] - p1[0]) * nx + (pt[1] - p1[1]) * ny - inset

    out = []
    n = len(poly)
    for i in range(n):
        a = poly[i]
        b = poly[(i + 1) % n]
        da, db = dist(a), dist(b)
        if da >= 0:
            out.append(a)
            if db < 0:
                t = da / (da - db)
                out.append((a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])))
        elif db >= 0:
            t = da / (da - db)
            out.append((a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])))
    return out


def parcayi_oy(pts, parmak_set, bogum_set, avuc_set, w_parmak, w_bogum, w_avuc):
    """Poligonun kesim çizgilerine denk gelen kenarlarını içeriye yarı kalınlık kadar öteler."""
    poly = ccw_yap([(float(x), float(y)) for x, y in pts])
    orig = list(poly)
    n = len(orig)
    for i in range(n):
        a = orig[i]
        b = orig[(i + 1) % n]
        k = kenar_anahtar((int(round(a[0])), int(round(a[1]))), (int(round(b[0])), int(round(b[1]))))
        w = 0.0
        if k in parmak_set:
            w = w_parmak * 0.5
        elif k in bogum_set:
            w = w_bogum * 0.5
        elif k in avuc_set:
            w = w_avuc * 0.5
        if w > 0:
            poly = yarim_duzlem_kirp(poly, a, b, w)
    return poly


def mozaik_parcalari(bogumlu):
    """Kristal Mozaik parçalarının ham poligonlarını döndürür."""
    # Avuç: 54,48-63,46-71,48-60,68 tek parça (63,46-60,68 kesimi yok!)
    avuc = [
        [(45, 52), (54, 48), (60, 68), (46, 62)],
        [(54, 48), (63, 46), (71, 48), (60, 68)],
        [(71, 48), (78, 52), (79, 70), (60, 68)],
        [(60, 68), (79, 70), (70, 89), (53, 89)],
        [(60, 68), (53, 89), (44, 77), (46, 62)],
    ]
    basparmak = [
        [(46, 62), (33, 53), (28, 59)],
        [(46, 62), (28, 59), (44, 77)],
    ]
    if bogumlu:
        parmaklar = [
            [(39, 38), (36, 26), (43, 27), (47, 33)],
            [(45, 52), (39, 38), (47, 33), (54, 48)],
            [(47, 33), (43, 27), (48, 19), (54, 25), (56, 31)],
            [(54, 48), (47, 33), (56, 31), (63, 46)],
            [(56, 31), (54, 25), (59, 22), (64, 30), (65, 34)],
            [(63, 46), (56, 31), (65, 34), (71, 48)],
            [(65, 34), (64, 30), (70, 31), (74, 40)],
            [(71, 48), (65, 34), (74, 40), (78, 52)],
        ]
    else:
        parmaklar = [
            [(45, 52), (39, 38), (36, 26), (43, 27), (47, 33), (54, 48)],
            [(54, 48), (47, 33), (43, 27), (48, 19), (54, 25), (56, 31), (63, 46)],
            [(63, 46), (56, 31), (54, 25), (59, 22), (64, 30), (65, 34), (71, 48)],
            [(71, 48), (65, 34), (64, 30), (70, 31), (74, 40), (78, 52)],
        ]
    return parmaklar + avuc + basparmak


def poly_path(pts, olcek=1.0, tx=0.0, ty=0.0):
    def fmt(v):
        s = f'{v:.2f}'.rstrip('0').rstrip('.')
        return '0' if s == '-0' else s
    p = [f'{fmt(x * olcek + tx)},{fmt(y * olcek + ty)}' for x, y in pts]
    return 'M' + ' L'.join(p) + ' Z'


def yaz(yol, metin):
    os.makedirs(os.path.dirname(yol), exist_ok=True)
    with open(yol, 'w', encoding='utf-8') as f:
        f.write(metin)


def bg_xml(anahtar, bg2, bg1, glow):
    # Köşegen doğrusal gradyan (bg2 -> bg1) + sol-üst merkezli radyal ışıltı (%34 -> %0).
    glow_34 = '#57' + glow[1:]
    glow_00 = '#00' + glow[1:]
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Kala uyarlanabilir ikon arka planı ({anahtar}; scripts/logo_uret.py üretir). -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path android:pathData="M0,0 L108,0 L108,108 L0,108 Z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="linear"
                android:startX="0"
                android:startY="0"
                android:endX="108"
                android:endY="108"
                android:startColor="{bg2}"
                android:endColor="{bg1}" />
        </aapt:attr>
    </path>
    <path android:pathData="M0,0 L108,0 L108,108 L0,108 Z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="radial"
                android:centerX="42"
                android:centerY="36"
                android:gradientRadius="68"
                android:startColor="{glow_34}"
                android:endColor="{glow_00}" />
        </aapt:attr>
    </path>
</vector>
'''


# Adaptive icon (108×108, görünür maske ~18..90) içinde elin kenarlara yapışmaması için merkezden ölçek.
# y: 19..89 (70 dp) * 0.92 -> 21.8..86.2 (64.4 dp; görünür 72 dp maskede üst/alt ~3.8 dp boşluk).
IKON_OLCEK = 0.92


def fg_xml(anahtar, tonlar):
    satirlar = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f'<!-- Kala Kristal Sağ El ön planı ({anahtar}; scripts/logo_uret.py üretir). -->',
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    android:width="108dp"',
        '    android:height="108dp"',
        '    android:viewportWidth="108"',
        '    android:viewportHeight="108">',
        f'    <group android:pivotX="54" android:pivotY="54" android:scaleX="{IKON_OLCEK}" android:scaleY="{IKON_OLCEK}">',
    ]
    for pts, ton in FASETLER:
        satirlar.append(
            f'        <path android:fillColor="{tonlar[ton]}" android:strokeColor="#66FFFFFF" '
            f'android:strokeWidth="0.55" android:strokeLineJoin="round" '
            f'android:pathData="{poly_path(pts)}" />'
        )
    # Üst ışık sırtları
    satirlar.append(
        '        <path android:strokeColor="#E0FFFFFF" android:strokeWidth="0.9" '
        'android:strokeLineCap="round" android:strokeLineJoin="round" '
        'android:pathData="M45,52 L39,38 L36,26 L43,27 L48,19" />'
    )
    satirlar.append(
        '        <path android:strokeColor="#D1FFFFFF" android:strokeWidth="0.85" '
        'android:strokeLineCap="round" android:strokeLineJoin="round" '
        'android:pathData="M46,62 L33,53 L28,59" />'
    )
    # 3 parmak arası gölge kesimi
    for d in ('M54,48 L47,33 L43,27', 'M63,46 L56,31 L54,25', 'M71,48 L65,34 L64,30'):
        satirlar.append(
            f'        <path android:strokeColor="#470A1412" android:strokeWidth="0.95" '
            f'android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}" />'
        )
    # Boğum kırılımı parıltısı
    satirlar.append(
        '        <path android:strokeColor="#9EFFFFFF" android:strokeWidth="0.75" '
        'android:strokeLineCap="round" android:strokeLineJoin="round" '
        'android:pathData="M39,38 L47,33 L56,31 L65,34 L74,40" />'
    )
    satirlar.append('    </group>')
    satirlar.append('</vector>\n')
    return '\n'.join(satirlar)


def mono_xml(boyut_dp, viewport, bogumlu, w_parmak, w_bogum, w_avuc, olcek, tx, ty, yorum):
    ps = kesim_seti(PARMAK_KESIM)
    bs = kesim_seti(BOGUM_KESIM) if bogumlu else set()
    avs = kesim_seti(AVUC_KESIM)
    yollar = []
    for raw in mozaik_parcalari(bogumlu):
        oyuk = parcayi_oy(raw, ps, bs, avs, w_parmak, w_bogum, w_avuc)
        if len(oyuk) >= 3:
            yollar.append(poly_path(oyuk, olcek, tx, ty))
    satirlar = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f'<!-- {yorum} (scripts/logo_uret.py üretir). -->',
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        f'    android:width="{boyut_dp}dp"',
        f'    android:height="{boyut_dp}dp"',
        f'    android:viewportWidth="{viewport}"',
        f'    android:viewportHeight="{viewport}">',
        f'    <path android:fillColor="#FFFFFFFF" android:pathData="{" ".join(yollar)}" />',
        '</vector>\n',
    ]
    return '\n'.join(satirlar)


def adaptive_xml(anahtar):
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Kala uyarlanabilir ikon ({anahtar}; scripts/logo_uret.py üretir). -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_kala_bg_{anahtar}" />
    <foreground android:drawable="@drawable/ic_kala_fg_{anahtar}" />
    <monochrome android:drawable="@drawable/ic_kala_mono" />
</adaptive-icon>
'''


def main():
    res = sys.argv[1]
    dr = os.path.join(res, 'drawable')
    mp = os.path.join(res, 'mipmap-anydpi')
    for anahtar, bg2, bg1, glow, tonlar in PALETLER:
        yaz(os.path.join(dr, f'ic_kala_bg_{anahtar}.xml'), bg_xml(anahtar, bg2, bg1, glow))
        yaz(os.path.join(dr, f'ic_kala_fg_{anahtar}.xml'), fg_xml(anahtar, tonlar))
        yaz(os.path.join(mp, f'ic_launcher_{anahtar}.xml'), adaptive_xml(anahtar))
    yaz(os.path.join(mp, 'ic_launcher.xml'), adaptive_xml('yesil'))
    # Android 13+ monochrome (108×108, güvenli alan 18..90): boğumlu Kristal Mozaik, aynı kenar boşluğuyla
    m_t = 54.0 * (1.0 - IKON_OLCEK)
    yaz(os.path.join(dr, 'ic_kala_mono.xml'),
        mono_xml(108, 108, True, 2.1, 1.7, 1.7, IKON_OLCEK, m_t, m_t,
                 'Kala temalı (<monochrome>) simge: Kristal Mozaik şeffaf kesimler'))
    # 24 dp bildirim/durum çubuğu simgesi: boğumsuz, kesimler kalınlaştırılmış (2.6 / 2.2), 2..22 aralığına ölçekli
    # El kutusu: x 28..79 (51), y 19..89 (70), merkez (53.5, 54.0) -> 24x24'te 20/70 = 0.2857 ölçek
    s = 20.0 / 70.0
    tx = 12.0 - 53.5 * s
    ty = 12.0 - 54.0 * s
    yaz(os.path.join(dr, 'ic_bildirim.xml'),
        mono_xml(24, 24, False, 2.6, 0.0, 2.2, s, tx, ty,
                 'Kala 24 dp bildirim simgesi (tek renk, sistem boyar): Kristal Mozaik'))
    print(f'logo: {len(PALETLER)} renk + monochrome + bildirim üretildi -> {res}')


if __name__ == '__main__':
    main()
