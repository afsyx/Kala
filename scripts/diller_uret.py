#!/usr/bin/env python3
"""79 Android dili için diller.dat, Android values-*/strings.xml ve locales_config.xml üretir."""
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from diller_veri import grup1, grup2, grup3, grup4

DILLER = [
    ('tr', 'Türkçe', 0), ('en', 'English', 0), ('ar', 'العربية', 1),
    ('de', 'Deutsch', 0), ('fr', 'Français', 0), ('es', 'Español', 0),
    ('pt', 'Português', 0), ('it', 'Italiano', 0), ('nl', 'Nederlands', 0),
    ('ru', 'Русский', 0), ('uk', 'Українська', 0), ('pl', 'Polski', 0),
    ('ro', 'Română', 0), ('sv', 'Svenska', 0), ('no', 'Norsk', 0),
    ('da', 'Dansk', 0), ('fi', 'Suomi', 0), ('cs', 'Čeština', 0),
    ('sk', 'Slovenčina', 0), ('hu', 'Magyar', 0), ('el', 'Ελληνικά', 0),
    ('bg', 'Български', 0), ('hr', 'Hrvatski', 0), ('sr', 'Српски', 0),
    ('bs', 'Bosanski', 0), ('sl', 'Slovenščina', 0), ('sq', 'Shqip', 0),
    ('mk', 'Македонски', 0), ('lt', 'Lietuvių', 0), ('lv', 'Latviešu', 0),
    ('et', 'Eesti', 0), ('is', 'Íslenska', 0), ('ca', 'Català', 0),
    ('eu', 'Euskara', 0), ('gl', 'Galego', 0), ('be', 'Беларуская', 0),
    ('ka', 'ქართული', 0), ('hy', 'Հայերեն', 0), ('az', 'Azərbaycan', 0),
    ('uz', 'Oʻzbekcha', 0), ('kk', 'Қазақша', 0), ('ky', 'Кыргызча', 0),
    ('tk', 'Türkmençe', 0), ('ku', 'Kurdî', 0), ('fa', 'فارسی', 1),
    ('ur', 'اردو', 1), ('ps', 'پښتو', 1), ('he', 'עברית', 1),
    ('id', 'Bahasa Indonesia', 0), ('ms', 'Bahasa Melayu', 0), ('tl', 'Filipino', 0),
    ('vi', 'Tiếng Việt', 0), ('th', 'ไทย', 0), ('lo', 'ລາວ', 0),
    ('my', 'မြန်မာ', 0), ('km', 'ខ្មែរ', 0), ('zh', '中文', 0),
    ('ja', '日本語', 0), ('ko', '한국어', 0), ('mn', 'Монгол', 0),
    ('hi', 'हिन्दी', 0), ('bn', 'বাংলা', 0), ('pa', 'ਪੰਜਾਬੀ', 0),
    ('gu', 'ગુજરાતી', 0), ('mr', 'मराठी', 0), ('ta', 'தமிழ்', 0),
    ('te', 'తెలుగు', 0), ('kn', 'ಕನ್ನಡ', 0), ('ml', 'മലയാളം', 0),
    ('si', 'සිංහල', 0), ('ne', 'नेपाली', 0), ('sw', 'Kiswahili', 0),
    ('am', 'አማርኛ', 0), ('af', 'Afrikaans', 0), ('zu', 'isiZulu', 0),
    ('ha', 'Hausa', 0), ('so', 'Soomaali', 0), ('yo', 'Yorùbá', 0),
    ('ig', 'Igbo', 0),
]

METINLER = {}
for g in (grup1.VERI, grup2.VERI, grup3.VERI, grup4.VERI):
    METINLER.update(g)

ANDROID_RES_KOD = {'id': 'in', 'he': 'iw', 'no': 'nb', 'tl': 'fil'}
BCP47_KOD = {'no': 'nb', 'tl': 'fil'}


def kontrol():
    n = len(METINLER['tr'])
    en_arr = METINLER['en']
    for kod, ad, rtl in DILLER:
        assert kod in METINLER, f'Eksik dil: {kod}'
        arr = METINLER[kod]
        assert len(arr) == n, f'{kod}: {len(arr)} != {n}'
        ayni = 0
        for i, s in enumerate(arr):
            assert isinstance(s, str) and len(s) > 0, f'{kod}[{i}] bos'
            if '{0}' in METINLER['tr'][i]:
                assert '{0}' in s, f'{kod}[{i}] {{0}} eksik: {s}'
            if s == en_arr[i]:
                ayni += 1
        if kod != 'en':
            oran = ayni / n
            assert oran <= 0.30, f'{kod} İngilizce ile %{oran*100:.0f} ayni (sinir %30)'
    print(f'diller: {len(DILLER)} dil x {n} anahtar dogrulandi')


def _dom_base(arr):
    blocks = {}
    for s in arr:
        for ch in s:
            o = ord(ch)
            if o >= 0x80:
                b = (o // 128) * 128
                blocks[b] = blocks.get(b, 0) + 1
    return max(blocks, key=blocks.get) if blocks else 0x80


def _bocu_yaz(s: str, base: int, out: bytearray):
    for ch in s:
        o = ord(ch)
        if 2 <= o < 0x80:
            out.append(o)
        elif base <= o < base + 128:
            out.append(0x80 + (o - base))
        else:
            out.append(1)
            out.extend(o.to_bytes(2, 'big'))
    out.append(0)


# Trigram 2-opt ile optimize edilmis dil sirasi (LZMA capraz-dil eslesmesini artirir).
AILE_SIRA = [
    'hu','ku','tk','tr','az','uz','so','ha','sw','zu','ig','yo','fi','et','lt','lv',
    'pl','sk','cs','sl','hr','bs','sq','id','ms','tl','eu','ro','it','ca','es','gl',
    'pt','fr','en','de','nl','af','sv','da','no','is','vi','zh','ja','ko','am','ta',
    'ml','te','kn','ne','bn','gu','mr','hi','pa','be','uk','ru','bg','mk','sr','mn',
    'ky','kk','el','ar','ur','fa','ps','si','my','th','lo','km','hy','he','ka',
]
ATLA = {24, 57, 62, 63, 79, 85, 86, 88, 107}


def yaz(kok: str):
    kontrol()
    from collections import Counter
    assets_dat = os.path.join(kok, 'app', 'src', 'main', 'assets', 'diller.dat')
    res_dir = os.path.join(kok, 'app', 'src', 'main', 'res')
    toplam = len(METINLER['tr'])
    # Indeks 7..18 (12 Hicri ay) ICU CLDR'den alinir; ATLA kullanilmayan/yinelenen anahtarlar.
    key_idxs = [i for i in range(toplam) if not (7 <= i <= 18) and i not in ATLA]
    bases = {}
    for kod, _, _ in DILLER:
        b = _dom_base([METINLER[kod][i] for i in key_idxs])
        bases[kod] = 0x0080 if b == 0x0100 else b
    sira_idx = {k: i for i, k in enumerate(AILE_SIRA)}
    ordered = sorted(DILLER, key=lambda x: sira_idx[x[0]])

    # Kullanilmayan 0x02..0x1F kontrol baytlarini en sik 22 kacan karakter (1B) + 8 yuksek bayt sayfasi (2B) olarak ata.
    esc_chars = Counter()
    for kod, _, _ in ordered:
        b0 = bases[kod]
        for i in key_idxs:
            for ch in METINLER[kod][i]:
                o = ord(ch)
                if o >= 0x80 and not (b0 <= o < b0 + 128):
                    esc_chars[o] += 1
    top1 = [cp for cp, _ in esc_chars.most_common(22)]
    c1b = {cp: 2 + idx for idx, cp in enumerate(top1)}
    rem_pg = Counter()
    for kod, _, _ in ordered:
        b0 = bases[kod]
        for i in key_idxs:
            for ch in METINLER[kod][i]:
                o = ord(ch)
                if o >= 0x80 and not (b0 <= o < b0 + 128) and o not in c1b:
                    rem_pg[o >> 8] += 1
    top_pg = [p for p, _ in rem_pg.most_common(8)]
    pg_map = {p: 2 + len(top1) + idx for idx, p in enumerate(top_pg)}

    buf = bytearray()
    buf.append(len(ordered))
    buf.extend(struct.pack('>H', toplam))
    atla_sirali = sorted(ATLA)
    buf.append(len(atla_sirali))
    buf.extend(atla_sirali)
    buf.append(len(top1))
    for cp in top1:
        buf.extend(struct.pack('>H', cp))
    buf.append(len(top_pg))
    buf.extend(top_pg)
    for kod, _, rtl in ordered:
        buf.extend(kod.encode('ascii'))
        buf.append(0)
        buf.extend(struct.pack('>H', (rtl << 15) | bases[kod]))
    for kod, _, _ in ordered:
        base = bases[kod]
        arr = METINLER[kod]
        for i in key_idxs:
            for ch in arr[i]:
                o = ord(ch)
                if 2 <= o < 0x80:
                    buf.append(o)
                elif base <= o < base + 128:
                    buf.append(0x80 + (o - base))
                elif o in c1b:
                    buf.append(c1b[o])
                elif (o >> 8) in pg_map:
                    buf.append(pg_map[o >> 8])
                    buf.append(o & 0xFF)
                else:
                    buf.append(1)
                    buf.extend(o.to_bytes(2, 'big'))
            buf.append(0)
    with open(assets_dat, 'wb') as f:
        f.write(buf)
    print(f'diller.dat yazildi: {len(buf)} B (BOCU+1B/2B, {len(ordered)} dil x {len(key_idxs)} anahtar)')

    lc_lines = ['<?xml version="1.0" encoding="utf-8"?>', '<locale-config xmlns:android="http://schemas.android.com/apk/res/android">']
    for kod, _, _ in DILLER:
        lc_lines.append(f'    <locale android:name="{BCP47_KOD.get(kod, kod)}" />')
    lc_lines.append('</locale-config>')
    with open(os.path.join(res_dir, 'xml', 'locales_config.xml'), 'w', encoding='utf-8') as f:
        f.write('\n'.join(lc_lines) + '\n')


if __name__ == '__main__':
    kok = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    if '--kontrol' in sys.argv:
        kontrol()
    else:
        yaz(kok)
