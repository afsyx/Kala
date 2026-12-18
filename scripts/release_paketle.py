#!/usr/bin/env python3
"""Release APK'yı DEX temizliği + AXML UTF-8 + yol kısaltma + optimal DEFLATE + zipalign + 0-padding V2 apksig ile paketler."""
import argparse
import glob
import hashlib
import os
import shutil
import struct
import subprocess
import tempfile
import zipfile
import zlib

V2_IMZALA_JAVA = r'''
import com.android.apksig.*;
import com.android.apksig.util.*;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;
import java.util.*;

public class V2Imzala {
    @SuppressWarnings("deprecation")
    public static void main(String[] a) throws Exception {
        BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
        char[] sp = br.readLine().toCharArray();
        char[] kp = br.readLine().toCharArray();
        KeyStore ks = KeyStore.getInstance(KeyStore.getDefaultType());
        try (InputStream in = Files.newInputStream(Paths.get(a[0]))) { ks.load(in, sp); }
        PrivateKey key = (PrivateKey) ks.getKey(a[1], kp);
        java.security.cert.Certificate[] chain = ks.getCertificateChain(a[1]);
        List<X509Certificate> certs = new ArrayList<>();
        for (java.security.cert.Certificate c : chain) certs.add((X509Certificate) c);
        DefaultApkSignerEngine.SignerConfig sc = new DefaultApkSignerEngine.SignerConfig.Builder("s", key, certs).build();
        DefaultApkSignerEngine eng = new DefaultApkSignerEngine.Builder(Collections.singletonList(sc), 26)
                .setV1SigningEnabled(false)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(false)
                .setVerityEnabled(false)
                .build();
        byte[] apk = Files.readAllBytes(Paths.get(a[2]));
        int eocd = -1;
        for (int i = apk.length - 22; i >= Math.max(0, apk.length - 65557); i--) {
            if (apk[i] == 0x50 && apk[i + 1] == 0x4b && apk[i + 2] == 0x05 && apk[i + 3] == 0x06) {
                eocd = i;
                break;
            }
        }
        if (eocd < 0) throw new IllegalStateException("EOCD bulunamadi");
        ByteBuffer bb = ByteBuffer.wrap(apk).order(ByteOrder.LITTLE_ENDIAN);
        int cdSize = bb.getInt(eocd + 12);
        int cdOff = bb.getInt(eocd + 16);
        DataSource beforeCd = DataSources.asDataSource(ByteBuffer.wrap(apk, 0, cdOff));
        DataSource cd = DataSources.asDataSource(ByteBuffer.wrap(apk, cdOff, cdSize));
        DataSource eocdDs = DataSources.asDataSource(ByteBuffer.wrap(apk, eocd, apk.length - eocd));
        ApkSignerEngine.OutputApkSigningBlockRequest req = eng.outputZipSections(beforeCd, cd, eocdDs);
        byte[] sigBlock = req.getApkSigningBlock();
        req.done();
        eng.outputDone();
        // VERITY_PADDING_BLOCK (0x42726577) varsa çıkar (V2 imzası Signing Block içini kapsamaz).
        ByteBuffer sb = ByteBuffer.wrap(sigBlock).order(ByteOrder.LITTLE_ENDIAN);
        ByteArrayOutputStream pairs = new ByteArrayOutputStream();
        int pos = 8, end = sigBlock.length - 24;
        while (pos < end) {
            long plen = sb.getLong(pos);
            int pid = sb.getInt(pos + 8);
            if (pid != 0x42726577) pairs.write(sigBlock, pos, (int) (8 + plen));
            pos += (int) (8 + plen);
        }
        byte[] pb = pairs.toByteArray();
        long bodySz = pb.length + 24L;
        ByteArrayOutputStream finalSb = new ByteArrayOutputStream();
        byte[] hdr = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(bodySz).array();
        finalSb.write(hdr);
        finalSb.write(pb);
        finalSb.write(hdr);
        finalSb.write("APK Sig Block 42".getBytes("US-ASCII"));
        byte[] fsb = finalSb.toByteArray();
        byte[] newEocd = Arrays.copyOfRange(apk, eocd, apk.length);
        ByteBuffer.wrap(newEocd).order(ByteOrder.LITTLE_ENDIAN).putInt(16, cdOff + fsb.length);
        try (OutputStream out = Files.newOutputStream(Paths.get(a[3]))) {
            out.write(apk, 0, cdOff);
            out.write(fsb);
            out.write(apk, cdOff, cdSize);
            out.write(newEocd);
        }
    }
}
'''


def _enc_len8(n: int) -> bytes:
    if n < 0x80:
        return bytes([n])
    return bytes([(n >> 8) | 0x80, n & 0xFF])


def _read_string_pool(chunk: bytes):
    ctype, hsz, csz = struct.unpack_from('<HHI', chunk, 0)
    assert ctype == 0x0001
    scnt, stcnt, flags, sstart, ststart = struct.unpack_from('<5I', chunk, 8)
    utf8 = bool(flags & (1 << 8))
    strs = []
    for i in range(scnt):
        soff = struct.unpack_from('<I', chunk, hsz + i * 4)[0]
        p = sstart + soff
        if utf8:
            l1 = chunk[p]; p += 1
            if l1 & 0x80:
                p += 1
            l2 = chunk[p]; p += 1
            if l2 & 0x80:
                l2 = ((l2 & 0x7F) << 8) | chunk[p]; p += 1
            strs.append(chunk[p:p + l2].decode('utf-8'))
        else:
            l1 = struct.unpack_from('<H', chunk, p)[0]; p += 2
            if l1 & 0x8000:
                l1 = ((l1 & 0x7FFF) << 16) | struct.unpack_from('<H', chunk, p)[0]; p += 2
            strs.append(chunk[p:p + l1 * 2].decode('utf-16-le'))
    return hsz, scnt, stcnt, flags, strs


def _build_utf8_string_pool(hsz: int, flags: int, strs: list) -> bytes:
    new_offs = []
    sdata = bytearray()
    for s in strs:
        new_offs.append(len(sdata))
        b = s.encode('utf-8')
        sdata.extend(_enc_len8(len(s)))
        sdata.extend(_enc_len8(len(b)))
        sdata.extend(b)
        sdata.append(0)
    while len(sdata) % 4 != 0:
        sdata.append(0)
    new_sstart = hsz + len(strs) * 4
    new_csz = new_sstart + len(sdata)
    nc = bytearray(new_csz)
    struct.pack_into('<HHI5I', nc, 0, 0x0001, hsz, new_csz, len(strs), 0, flags | (1 << 8), new_sstart, 0)
    for i, o in enumerate(new_offs):
        struct.pack_into('<I', nc, hsz + i * 4, o)
    nc[new_sstart:] = sdata
    return bytes(nc)


def axml_optimize(data: bytes) -> bytes:
    """Derlenmiş binary XML'de satır numaralarını sıfırlar ve UTF-16LE string havuzunu UTF-8'e çevirir."""
    chunks = []
    off = 8
    while off + 8 <= len(data):
        ctype, hsz, csz = struct.unpack_from('<HHI', data, off)
        if csz == 0:
            break
        chunk = bytearray(data[off:off + csz])
        if ctype in (0x0100, 0x0101, 0x0102, 0x0103, 0x0104) and len(chunk) >= 12:
            struct.pack_into('<I', chunk, 8, 0)
        elif ctype == 0x0001:
            shsz, scnt, stcnt, flags, strs = _read_string_pool(bytes(chunk))
            if not (flags & (1 << 8)) and stcnt == 0:
                chunk = bytearray(_build_utf8_string_pool(shsz, flags, strs))
        chunks.append(bytes(chunk))
        off += csz
    body = b''.join(chunks)
    return struct.pack('<HHI', 0x0003, 8, 8 + len(body)) + body


def arsc_yol_kisalt(arsc: bytes):
    """resources.arsc içindeki res/XX.xml yollarını r/X.xml ve obfuscated kaynak adını '0' yapar."""
    t_type, t_hsz, t_sz, pkg_cnt = struct.unpack_from('<HHII', arsc, 0)
    assert t_type == 0x0002
    sp_type, sp_hsz, sp_csz = struct.unpack_from('<HHI', arsc, t_hsz)
    assert sp_type == 0x0001
    shsz, scnt, stcnt, flags, strs = _read_string_pool(arsc[t_hsz:t_hsz + sp_csz])
    assert stcnt == 0, 'Styled global string pool beklenmiyordu'

    alf = 'abcdefghijklmnopqrstuvwxyz0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ'
    adlar = list(alf) + [a + b for a in alf for b in alf]
    esle = {}
    idx = 0
    yeni_strs = []
    for s in strs:
        if s.startswith('res/') and s.endswith('.xml'):
            if s not in esle:
                esle[s] = f'r/{adlar[idx]}.xml'
                idx += 1
            yeni_strs.append(esle[s])
        else:
            yeni_strs.append(s)

    new_sp = _build_utf8_string_pool(shsz, flags, yeni_strs)
    # Package içindeki key string pool'da 0_resource_name_obfuscated -> 0
    pkg_off = t_hsz + sp_csz
    pkg = arsc[pkg_off:]
    p_type, p_hsz, p_csz = struct.unpack_from('<HHI', pkg, 0)
    assert p_type == 0x0200
    ts_off = struct.unpack_from('<I', pkg, 268)[0]
    ks_off = struct.unpack_from('<I', pkg, 276)[0]
    ks_type, ks_hsz, ks_csz = struct.unpack_from('<HHI', pkg, ks_off)
    if ks_type == 0x0001:
        k_hsz, k_cnt, k_stcnt, k_flags, k_strs = _read_string_pool(pkg[ks_off:ks_off + ks_csz])
        if k_stcnt == 0 and any(s == '0_resource_name_obfuscated' for s in k_strs):
            k_strs2 = ['0' if s == '0_resource_name_obfuscated' else s for s in k_strs]
            new_ks = _build_utf8_string_pool(k_hsz, k_flags, k_strs2)
            pkg_body = pkg[:ks_off] + new_ks + pkg[ks_off + ks_csz:]
            pkg_arr = bytearray(pkg_body)
            struct.pack_into('<I', pkg_arr, 4, len(pkg_arr))
            pkg = bytes(pkg_arr)

    new_total = t_hsz + len(new_sp) + len(pkg)
    hdr = struct.pack('<HHII', t_type, t_hsz, new_total, pkg_cnt)
    return hdr + new_sp + pkg, esle


def _read_uleb(b: bytes, p: int):
    r = s = 0
    while True:
        x = b[p]; p += 1
        r |= (x & 0x7F) << s
        if not (x & 0x80):
            return r, p
        s += 7


def _enc_uleb(v: int) -> bytes:
    out = bytearray()
    while True:
        b = v & 0x7F
        v >>= 7
        if v:
            out.append(b | 0x80)
        else:
            out.append(b)
            return bytes(out)


def dex_optimize(dex_in: bytes) -> bytes:
    """DEX'ten DEBUG_INFO bölümünü, source_file_idx'i ve R8 harita/marker stringlerini güvenli temizler."""
    dex = bytearray(dex_in)
    file_size = struct.unpack_from('<I', dex, 32)[0]
    map_off = struct.unpack_from('<I', dex, 52)[0]
    str_cnt, str_off, type_cnt, type_off, proto_cnt, proto_off, field_cnt, field_off, meth_cnt, meth_off, cls_cnt, cls_off, data_sz, data_off = struct.unpack_from('<14I', dex, 56)

    map_cnt = struct.unpack_from('<I', dex, map_off)[0]
    items = []
    for i in range(map_cnt):
        t, unused, cnt, off = struct.unpack_from('<HHII', dex, map_off + 4 + i * 12)
        items.append([t, cnt, off])
    items.sort(key=lambda x: x[2])

    # Bölümlerin tam bayt aralıklarını çıkar (data bölümü öncesini ve içini ayır)
    sec_ranges = {}
    for idx, (t, cnt, off) in enumerate(items):
        nxt = items[idx + 1][2] if idx + 1 < len(items) else file_size
        sec_ranges[t] = (off, nxt, cnt)

    # 1) Tüm code_item'larda debug_info_off = 0 ve class_def'lerde source_file_idx = 0xFFFFFFFF
    for i in range(cls_cnt):
        struct.pack_into('<I', dex, cls_off + i * 32 + 16, 0xFFFFFFFF)
        cdata = struct.unpack_from('<I', dex, cls_off + i * 32 + 24)[0]
        if cdata:
            p = cdata
            sf, p = _read_uleb(dex, p)
            inf, p = _read_uleb(dex, p)
            dm, p = _read_uleb(dex, p)
            vm, p = _read_uleb(dex, p)
            for _ in range(sf + inf):
                _, p = _read_uleb(dex, p); _, p = _read_uleb(dex, p)
            for _ in range(dm + vm):
                _, p = _read_uleb(dex, p); _, p = _read_uleb(dex, p)
                coff, p = _read_uleb(dex, p)
                if coff:
                    struct.pack_into('<I', dex, coff + 8, 0)

    # 2) Tüm stringleri oku; R8 marker/map-id stringlerini sıralamayı bozmadan kısalt
    strs = []
    for i in range(str_cnt):
        so = struct.unpack_from('<I', dex, str_off + i * 4)[0]
        ul, p = _read_uleb(dex, so)
        e = dex.index(0, p)
        raw_s = bytes(dex[p:e])
        strs.append((ul, raw_s))

    new_strs = []
    for i, (ul, raw_s) in enumerate(strs):
        if raw_s.startswith(b'r8-map-id-'):
            cand = b'r8'
            if (i == 0 or strs[i - 1][1] < cand) and (i + 1 == str_cnt or cand < strs[i + 1][1]):
                new_strs.append((len(cand), cand))
                continue
        elif raw_s.startswith(b'~~R8{'):
            cand = b'~~'
            if (i == 0 or strs[i - 1][1] < cand) and (i + 1 == str_cnt or cand < strs[i + 1][1]):
                new_strs.append((len(cand), cand))
                continue
        new_strs.append((ul, raw_s))

    # 3) Data bölümünü (data_off'tan itibaren) DEBUG_INFO (0x2003) olmadan ve yeni STRING_DATA ile yeniden oluştur
    ALIGN4 = {0x1000, 0x1001, 0x1002, 0x1003, 0x2001, 0x2006}
    data_items = [(t, cnt, off) for t, cnt, off in items if off >= data_off and t != 0x2003 and t != 0x1000]

    new_data = bytearray()
    old_to_new_sec = {}
    new_map_items = [(t, cnt, off) for t, cnt, off in items if off < data_off]
    str_new_offs = None

    for t, cnt, old_off in data_items:
        old_end = sec_ranges[t][1]
        if t in ALIGN4:
            while (data_off + len(new_data)) % 4 != 0:
                new_data.append(0)
        new_off = data_off + len(new_data)
        old_to_new_sec[t] = (old_off, old_end, new_off)
        new_map_items.append((t, cnt, new_off))
        if t == 0x2002:  # STRING_DATA
            str_new_offs = []
            for ul, raw_s in new_strs:
                str_new_offs.append(data_off + len(new_data))
                new_data.extend(_enc_uleb(ul))
                new_data.extend(raw_s)
                new_data.append(0)
        else:
            # Son padding'i sadece gerçek hizalama olarak koru
            chunk = dex[old_off:old_end]
            # Önceki bölüm 4-bayt hizalı bir sonraki bölümden önce trailing 0 içeriyorsa onu koru/kes:
            # 0x2004 (ANNOTATION), 0x2000 (CLASS_DATA) vb. 1-bayt hizalı ama sonraki 4-bayt hizalıysa padding olabilir.
            new_data.extend(chunk)

    # MAP_LIST (4-bayt hizalı)
    while (data_off + len(new_data)) % 4 != 0:
        new_data.append(0)
    new_map_off = data_off + len(new_data)
    new_map_items.append((0x1000, 1, new_map_off))
    new_data.extend(struct.pack('<I', len(new_map_items)))
    for t, cnt, off in new_map_items:
        new_data.extend(struct.pack('<HHII', t, 0, cnt, off))

    out = bytearray(dex[:data_off]) + new_data

    def remap(old_v: int) -> int:
        if old_v == 0:
            return 0
        for t, (o0, o1, n0) in old_to_new_sec.items():
            if o0 <= old_v < o1:
                return n0 + (old_v - o0)
        raise ValueError(f'DEX offset remap bulunamadi: {old_v}')

    # Tüm pointer'ları yeni offsetlere güncelle
    # a) string_ids
    for i, no in enumerate(str_new_offs):
        struct.pack_into('<I', out, str_off + i * 4, no)
    # b) proto_ids.parameters_off
    for i in range(proto_cnt):
        po = struct.unpack_from('<I', out, proto_off + i * 12 + 8)[0]
        if po:
            struct.pack_into('<I', out, proto_off + i * 12 + 8, remap(po))
    # c) class_defs (interfaces_off, annotations_off, class_data_off, static_values_off)
    for i in range(cls_cnt):
        base = cls_off + i * 32
        for fld in (12, 20, 24, 28):
            v = struct.unpack_from('<I', out, base + fld)[0]
            if v:
                struct.pack_into('<I', out, base + fld, remap(v))
    # d) class_data_item içindeki code_off'lar (ULEB128 olduğu için yalnızca değer değiştiyse yeniden kodla!)
    # CODE_ITEM (0x2001) en başta olduğu ve DEBUG_INFO (0x2003) ondan SONRA geldiği için code_off DEĞİŞMEZ!
    if 0x2001 in old_to_new_sec:
        assert old_to_new_sec[0x2001][0] == old_to_new_sec[0x2001][2], 'CODE_ITEM tasindi (beklenmiyordu)'
    # e) annotation_set_item içindeki annotation_off'lar
    if 0x1003 in old_to_new_sec:
        _, _, as_off = old_to_new_sec[0x1003]
        p = as_off
        as_cnt = sec_ranges[0x1003][2]
        for _ in range(as_cnt):
            sz = struct.unpack_from('<I', out, p)[0]; p += 4
            for _ in range(sz):
                ao = struct.unpack_from('<I', out, p)[0]
                struct.pack_into('<I', out, p, remap(ao))
                p += 4
    # f) annotations_directory_item içindeki offsetler
    if 0x2006 in old_to_new_sec:
        _, _, ad_off = old_to_new_sec[0x2006]
        p = ad_off
        ad_cnt = sec_ranges[0x2006][2]
        for _ in range(ad_cnt):
            ca, fs, ms, ps = struct.unpack_from('<4I', out, p)
            if ca:
                struct.pack_into('<I', out, p, remap(ca))
            p += 16
            for _ in range(fs + ms + ps):
                ao = struct.unpack_from('<I', out, p + 4)[0]
                if ao:
                    struct.pack_into('<I', out, p + 4, remap(ao))
                p += 8
    # g) annotation_set_ref_list (varsa)
    if 0x1002 in old_to_new_sec:
        _, _, ar_off = old_to_new_sec[0x1002]
        p = ar_off
        for _ in range(sec_ranges[0x1002][2]):
            sz = struct.unpack_from('<I', out, p)[0]; p += 4
            for _ in range(sz):
                ao = struct.unpack_from('<I', out, p)[0]
                if ao:
                    struct.pack_into('<I', out, p, remap(ao))
                p += 4

    # Header güncelle: file_size, map_off, data_size, SHA-1, Adler32
    struct.pack_into('<I', out, 32, len(out))
    struct.pack_into('<I', out, 52, new_map_off)
    struct.pack_into('<I', out, 104, len(out) - data_off)
    sha1 = hashlib.sha1(out[32:]).digest()
    out[12:32] = sha1
    adler = zlib.adler32(out[12:]) & 0xFFFFFFFF
    struct.pack_into('<I', out, 8, adler)
    return bytes(out)


def _optdeflate_bin(kok: str) -> str:
    src = os.path.join(kok, 'scripts', 'optdeflate.c')
    bin_p = os.path.join(kok, '.work', 'optdeflate')
    os.makedirs(os.path.dirname(bin_p), exist_ok=True)
    if not os.path.exists(bin_p) or os.path.getmtime(src) > os.path.getmtime(bin_p):
        subprocess.run(['gcc', '-O3', src, '-o', bin_p, '-lm'], check=True)
    return bin_p


def _yaz_zip(entries: list, out_path: str):
    """entries: [(filename, raw_bytes, comp_bytes, method)] -> 4-bayt hizalı STORED + minimal LFH/CD ZIP."""
    cd = bytearray()
    with open(out_path, 'wb') as f:
        for fn, raw, comp, method in entries:
            fn_b = fn.encode('utf-8')
            crc = zlib.crc32(raw) & 0xFFFFFFFF
            off = f.tell()
            extra = b''
            if method == 0:
                rem = (off + 30 + len(fn_b)) % 4
                if rem:
                    extra = b'\x00' * (4 - rem)
            lfh = struct.pack('<IHHHHHIIIHH',
                              0x04034B50, 20, 0, method, 0, 0,
                              crc, len(comp), len(raw), len(fn_b), len(extra))
            f.write(lfh)
            f.write(fn_b)
            f.write(extra)
            f.write(comp)
            cd.extend(struct.pack('<IHHHHHHIIIHHHHHII',
                                  0x02014B50, 20, 20, 0, method, 0, 0,
                                  crc, len(comp), len(raw), len(fn_b), 0, 0, 0, 0, 0, off))
            cd.extend(fn_b)
        cd_off = f.tell()
        f.write(cd)
        f.write(struct.pack('<IHHHHIIH', 0x06054B50, 0, 0, len(entries), len(entries), len(cd), cd_off, 0))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--input', help='GitHub Actions gibi harici bir derlemeden gelen APK')
    parser.add_argument('--output', help='İmzalı APK için hedef yol')
    args = parser.parse_args()
    if bool(args.input) != bool(args.output):
        parser.error('--input ve --output birlikte verilmelidir')

    kok = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    release_dir = os.path.join(kok, 'app', 'build', 'outputs', 'apk', 'release')
    apk_in = os.path.abspath(args.input) if args.input else os.path.join(release_dir, 'app-release.apk')
    hedef = os.path.abspath(args.output) if args.output else os.path.join(release_dir, 'app-release-opt.apk')
    if os.path.realpath(apk_in) == os.path.realpath(hedef):
        parser.error('Girdi ve çıktı farklı dosyalar olmalıdır')
    imza_prop = os.path.join(kok, 'keystore', 'release.properties')

    props = {}
    with open(imza_prop, encoding='utf-8') as f:
        for line in f:
            line = line.strip()
            if '=' in line and not line.startswith('#'):
                k, v = line.split('=', 1)
                props[k.strip()] = v.strip()

    build_tools = os.environ.get('ANDROID_BUILD_TOOLS')
    if build_tools:
        apksigner_jar = os.path.join(build_tools, 'lib', 'apksigner.jar')
    else:
        apksigner_jars = sorted(glob.glob(os.path.join(os.environ['ANDROID_SDK_ROOT'], 'build-tools', '*', 'lib', 'apksigner.jar')))
        assert apksigner_jars, 'apksigner.jar bulunamadi'
        apksigner_jar = apksigner_jars[-1]
    optdef = _optdeflate_bin(kok)

    with tempfile.TemporaryDirectory(dir=os.path.dirname(hedef)) as td:
        apk_out = os.path.join(td, 'signed.apk')
        aapt_opt = os.path.join(td, 'aapt_opt.apk')
        subprocess.run(['aapt2', 'optimize', '--collapse-resource-names',
                        '-o', aapt_opt, apk_in], check=True)
        deflate_raw = {}
        stored = {}
        with zipfile.ZipFile(aapt_opt) as z:
            arsc_opt, yol_esle = arsc_yol_kisalt(z.read('resources.arsc'))
            stored['resources.arsc'] = arsc_opt
            for info in z.infolist():
                fn = info.filename
                if fn.startswith('META-INF/') or fn == 'resources.arsc':
                    continue
                if fn == 'assets/p.lz':
                    stored[fn] = z.read(fn)
                    continue
                raw = z.read(fn)
                yeni_fn = yol_esle.get(fn, fn)
                if yeni_fn == 'AndroidManifest.xml' or (yeni_fn.startswith('r/') and yeni_fn.endswith('.xml')):
                    raw = axml_optimize(raw)
                elif yeni_fn == 'classes.dex':
                    raw = dex_optimize(raw)
                deflate_raw[yeni_fn] = raw

        # 7z max DEFLATE + optdeflate karşılaştırıp her dosya için daha küçüğünü al
        def_dir = os.path.join(td, 'def')
        for fn, raw in deflate_raw.items():
            outp = os.path.join(def_dir, fn)
            os.makedirs(os.path.dirname(outp), exist_ok=True)
            with open(outp, 'wb') as f:
                f.write(raw)

        z_7z = os.path.join(td, '7z.zip')
        subprocess.run(['7z', 'a', '-tzip', '-mx=9', '-mfb=258', '-mpass=15', '-mtc=off', '-mta=off', '-mtm=off', z_7z]
                       + sorted(deflate_raw.keys()),
                       cwd=def_dir, check=True, stdout=subprocess.DEVNULL)

        # 7z'nin ham deflate akışlarını oku
        def7z_streams = {}
        with open(z_7z, 'rb') as f:
            zb = f.read()
        with zipfile.ZipFile(z_7z) as z:
            for info in z.infolist():
                off = info.header_offset
                fn_len, ex_len = struct.unpack_from('<HH', zb, off + 26)
                d_start = off + 30 + fn_len + ex_len
                def7z_streams[info.filename] = zb[d_start:d_start + info.compress_size]

        entries = []
        for fn in sorted(deflate_raw.keys()):
            raw = deflate_raw[fn]
            c_7z = def7z_streams[fn]
            fi = os.path.join(td, 'od.in')
            fo = os.path.join(td, 'od.out')
            with open(fi, 'wb') as f:
                f.write(raw)
            iters = '120' if fn == 'classes.dex' else '30'
            subprocess.run([optdef, fi, fo, iters], check=True)
            with open(fo, 'rb') as f:
                c_od = f.read()
            assert zlib.decompress(c_od, -15) == raw, f'optdeflate bozuk: {fn}'
            best = c_od if len(c_od) < len(c_7z) else c_7z
            entries.append((fn, raw, best, 8))
        for fn in sorted(stored.keys()):
            raw = stored[fn]
            entries.append((fn, raw, raw, 0))

        aligned = os.path.join(td, 'aligned.apk')
        _yaz_zip(entries, aligned)

        v2_java = os.path.join(td, 'V2Imzala.java')
        with open(v2_java, 'w', encoding='utf-8') as f:
            f.write(V2_IMZALA_JAVA)
        ks_path = os.path.join(kok, 'keystore', props['storeFile'])
        subprocess.run(
            ['java', '-cp', apksigner_jar, v2_java, ks_path, props['keyAlias'], aligned, apk_out],
            input=props['storePassword'] + '\n' + props['keyPassword'] + '\n',
            text=True,
            check=True,
        )

        # Resmi doğrulamalar (imza, hizalama, DEX bütünlüğü, izinler, kaynaklar)
        subprocess.run(['apksigner', 'verify', apk_out], check=True)
        subprocess.run(['zipalign', '-c', '-p', '4', apk_out], check=True)
        subprocess.run(['dexdump', '-c', apk_out], check=True, stdout=subprocess.DEVNULL)
        perm = subprocess.run(['aapt2', 'dump', 'permissions', apk_out], capture_output=True, text=True, check=True)
        uses = [l for l in perm.stdout.splitlines() if l.startswith('uses-permission:')]
        assert len(uses) == 11 and not any('INTERNET' in l for l in uses), f'Izin hatasi: {uses}'
        print(f'Izin kontrolu: {len(uses)} izin (INTERNET yok)')
        badg = subprocess.run(['aapt2', 'dump', 'badging', apk_out], capture_output=True, text=True, check=True)
        assert "icon='r/" in badg.stdout and ".xml'" in badg.stdout, f'Ikon uzantisi hatasi: {badg.stdout[:200]}'
        subprocess.run(['aapt2', 'dump', 'resources', apk_out], check=True, stdout=subprocess.DEVNULL)

        os.replace(apk_out, hedef)

    if not args.input:
        shutil.copy2(hedef, apk_in)
    boyut = os.path.getsize(hedef)
    print(f'=== Optimize Imzali Release APK: {boyut} B ({boyut/1024:.2f} KiB) ===')
    with zipfile.ZipFile(hedef) as z:
        infos = z.infolist()
        for i in infos:
            if i.filename.startswith('r/'):
                assert i.filename.endswith('.xml'), f'r/ uzantisi eksik: {i.filename}'
        dex = sum(i.compress_size for i in infos if i.filename.endswith('.dex'))
        plz = sum(i.compress_size for i in infos if i.filename == 'assets/p.lz')
        arsc = sum(i.compress_size for i in infos if i.filename == 'resources.arsc')
        res = sum(i.compress_size for i in infos if i.filename.startswith('r/'))
        mf = sum(i.compress_size for i in infos if i.filename == 'AndroidManifest.xml')
        tot_c = sum(i.compress_size for i in infos)
        print(f'  classes.dex         : {dex:7d} B')
        print(f'  assets/p.lz         : {plz:7d} B (79 dil + base)')
        print(f'  r/*.xml ({sum(1 for i in infos if i.filename.startswith("r/")):2d})       : {res:7d} B')
        print(f'  resources.arsc      : {arsc:7d} B (STORED)')
        print(f'  AndroidManifest.xml : {mf:7d} B')
        print(f'  zip + v2 imza       : {boyut - tot_c:7d} B')


if __name__ == '__main__':
    main()
