/*
 * renk.js — ana renk paleti (window.EzanRenk). org.ezancr.app.core.Renk'in satır satır kopyası: widget'lar (Java) ve
 * uygulama (burası) aynı rengi üretir. İki taraf coreTest + coreTest/js/renk_test.js ile karşılaştırılır.
 * Palet (0xRRGGBB tamsayı): [0 açık vurgu, 1 koyu vurgu, 2 açık zemin, 3 açık panel, 4 koyu zemin, 5 koyu panel,
 * 6 açık vurgu metni, 7 koyu vurgu metni, 8 açık vurgu üstü yazı, 9 koyu vurgu üstü yazı]. Özel renk iki temada da
 * birebir vurgudur; okunaklılık metin rengi seçilerek sağlanır (Renk.java belgesi).
 */
(function (kok) {
  'use strict';
  var EN_AZ_VURGU_METNI = 3.0, EN_AZ_YAZI = 4.5;
  /** Metin renkleri (style.css --fg): Renk.ACIK_METIN / KOYU_METIN. */
  var ACIK_METIN = 0x22282A, KOYU_METIN = 0xE3E6E4;
  /** [anahtar, ad, açık vurgu, koyu vurgu, açık zemin, açık panel, koyu zemin, koyu panel] — Renk.HAZIR ile aynı. */
  var HAZIR = [
    ['yesil', 'Yeşil', '#3B6A5B', '#8EC0AE', '#D5EDE4', '#EEF9F5', '#061913', '#13251F'],
    ['mavi', 'Mavi', '#3A5F86', '#97B6D6', '#D9E8F9', '#F0F7FE', '#0B1621', '#17212D'],
    ['mor', 'Mor', '#62578A', '#B5A9D8', '#E6E3F8', '#F6F4FD', '#151220', '#211E2C'],
    ['bordo', 'Bordo', '#884552', '#DBA3AC', '#F8DFE2', '#FEF3F4', '#200F12', '#2B1B1E'],
    ['kehribar', 'Kehribar', '#7E5E2E', '#D5B37F', '#F1E4D2', '#FBF5ED', '#1C1306', '#281F12'],
    ['antrasit', 'Antrasit', '#4C575D', '#AFB9BE', '#E0E7EB', '#F3F6F8', '#111618', '#1C2124']
  ];

  function gecerli(hex) { return typeof hex === 'string' && /^#[0-9A-Fa-f]{6}$/.test(hex); }
  function oku(hex) { return parseInt(hex.slice(1), 16); }
  function yaz(rgb) { return '#' + ('00000' + (rgb & 0xFFFFFF).toString(16).toUpperCase()).slice(-6); }

  function kanal(v) { return Math.max(0, Math.min(255, Math.floor(v * 255 + 0.5))); }

  function hsl(h, s, l) {
    var S = s / 100.0, L = l / 100.0;
    var c = (1 - Math.abs(2 * L - 1)) * S;
    var x = c * (1 - Math.abs((h / 60.0) % 2 - 1));
    var m = L - c / 2;
    var r, g, b;
    if (h < 60) { r = c; g = x; b = 0; }
    else if (h < 120) { r = x; g = c; b = 0; }
    else if (h < 180) { r = 0; g = c; b = x; }
    else if (h < 240) { r = 0; g = x; b = c; }
    else if (h < 300) { r = x; g = 0; b = c; }
    else { r = c; g = 0; b = x; }
    return (kanal(r + m) << 16) | (kanal(g + m) << 8) | kanal(b + m);
  }

  function hslOku(rgb) {
    var r = (rgb >> 16 & 255) / 255.0, g = (rgb >> 8 & 255) / 255.0, b = (rgb & 255) / 255.0;
    var mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
    var l = (mx + mn) / 2, d = mx - mn, h = 0, s = 0;
    if (d > 0) {
      s = d / (1 - Math.abs(2 * l - 1));
      if (mx === r) h = 60 * (((g - b) / d) % 6);
      else if (mx === g) h = 60 * ((b - r) / d + 2);
      else h = 60 * ((r - g) / d + 4);
      if (h < 0) h += 360;
    }
    var H = Math.floor(h + 0.5) % 360;
    return [H, Math.floor(s * 100 + 0.5), Math.floor(l * 100 + 0.5)];
  }

  function dogrusal(c) {
    var v = c / 255.0;
    return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
  }
  function parlaklik(rgb) {
    return 0.2126 * dogrusal(rgb >> 16 & 255) + 0.7152 * dogrusal(rgb >> 8 & 255) + 0.0722 * dogrusal(rgb & 255);
  }
  function kontrast(a, b) {
    var x = parlaklik(a), y = parlaklik(b);
    return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
  }

  function vurguMetni(vurgu, zemin, panel, anaMetin) {
    return kontrast(vurgu, zemin) >= EN_AZ_VURGU_METNI && kontrast(vurgu, panel) >= EN_AZ_VURGU_METNI
      ? vurgu : anaMetin;
  }

  function ustYazi(vurgu, koyuZemin) {
    var b = kontrast(vurgu, 0xFFFFFF), k = kontrast(vurgu, koyuZemin);
    if (Math.max(b, k) >= EN_AZ_YAZI) return b >= k ? 0xFFFFFF : koyuZemin;
    return b >= kontrast(vurgu, 0x000000) ? 0xFFFFFF : 0x000000;
  }

  function tamamla(p) {
    return [p[0], p[1], p[2], p[3], p[4], p[5],
      vurguMetni(p[0], p[2], p[3], ACIK_METIN), vurguMetni(p[1], p[4], p[5], KOYU_METIN),
      ustYazi(p[0], p[4]), ustYazi(p[1], p[4])];
  }

  function srgb(v) {
    if (v < 0) v = 0; else if (v > 1) v = 1;
    var s = v <= 0.0031308 ? 12.92 * v : 1.055 * Math.pow(v, 1.0 / 2.4) - 0.055;
    return kanal(s);
  }
  function cbrt(x) { return Math.cbrt ? Math.cbrt(x) : (x < 0 ? -Math.pow(-x, 1 / 3) : Math.pow(x, 1 / 3)); }
  function oklchOku(rgb) {
    var r = dogrusal(rgb >> 16 & 255), g = dogrusal(rgb >> 8 & 255), b = dogrusal(rgb & 255);
    var l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
    var m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
    var s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
    var L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s;
    var a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
    var b2 = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
    var C = Math.sqrt(a * a + b2 * b2);
    var H = Math.atan2(b2, a) * 180.0 / Math.PI;
    if (H < 0) H += 360.0;
    return [L, C, H];
  }
  function oklchDogrusal(L, C, H) {
    var hr = H * Math.PI / 180.0, a = C * Math.cos(hr), b = C * Math.sin(hr);
    var l = L + 0.3963377774 * a + 0.2158037573 * b;
    var m = L - 0.1055613458 * a - 0.0638541728 * b;
    var s = L - 0.0894841775 * a - 1.2914855480 * b;
    var l3 = l * l * l, m3 = m * m * m, s3 = s * s * s;
    return [
      +4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
      -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
      -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3
    ];
  }
  function gamutIcinde(rgb) {
    return rgb[0] >= 0 && rgb[0] <= 1 && rgb[1] >= 0 && rgb[1] <= 1 && rgb[2] >= 0 && rgb[2] <= 1;
  }
  function oklch(L, C, H) {
    var en = oklchDogrusal(L, C, H);
    if (!gamutIcinde(en)) {
      var lo = 0, hi = C;
      en = oklchDogrusal(L, 0, H);
      for (var i = 0; i < 16; i++) {
        var mid = (lo + hi) * 0.5;
        var r = oklchDogrusal(L, mid, H);
        if (gamutIcinde(r)) { lo = mid; en = r; } else hi = mid;
      }
    }
    return (srgb(en[0]) << 16) | (srgb(en[1]) << 8) | srgb(en[2]);
  }
  function renkGucu(C) { return Math.min(1.0, C / 0.05); }

  function turet(rgb) {
    rgb &= 0xFFFFFF;
    var t = oklchOku(rgb);
    var k = renkGucu(t[1]), h = t[2];
    var acikZemin = oklch(0.925, 0.028 * k, h), acikPanel = oklch(0.972, 0.012 * k, h);
    var koyuZemin = oklch(0.195, 0.028 * k, h), koyuPanel = oklch(0.245, 0.026 * k, h);
    return tamamla([rgb, rgb, acikZemin, acikPanel, koyuZemin, koyuPanel]);
  }

  /** Uygulama zemini: Renk.zemin ile birebir — [leke 1, leke 2, leke 3, soluk metin, vurgu metni]. */
  var ACIK_LEKE_EN_AZ = 0.60, KOYU_LEKE_EN_COK = 0.045, ACIK_SOLUK = 0x5C6569, KOYU_SOLUK = 0xA3AAAE;
  function zemin(p, koyu) {
    var vurgu = koyu ? p[1] : p[0];
    var t = oklchOku(vurgu);
    var k = renkGucu(t[1]), h = t[2];
    var kayma = [0, 22, -18];
    var cHedef = koyu ? [0.078, 0.068, 0.062] : [0.068, 0.060, 0.056];
    var r = [0, 0, 0, 0, 0];
    var enKoyu = 0xFFFFFF, enAcik = 0;
    for (var i = 0; i < 3; i++) {
      var hh = ((h + kayma[i]) % 360.0 + 360.0) % 360.0;
      var cc = cHedef[i] * k;
      var c, L;
      if (koyu) {
        L = 0.325;
        c = oklch(L, cc, hh);
        while (L > 0.05 && parlaklik(c) > KOYU_LEKE_EN_COK) { L -= 0.005; c = oklch(L, cc, hh); }
      } else {
        L = 0.855;
        c = oklch(L, cc, hh);
        while (L < 0.99 && parlaklik(c) < ACIK_LEKE_EN_AZ) { L += 0.005; c = oklch(L, cc, hh); }
      }
      r[i] = c;
      if (parlaklik(c) < parlaklik(enKoyu)) enKoyu = c;
      if (parlaklik(c) > parlaklik(enAcik)) enAcik = c;
    }
    var m;
    if (koyu) {
      r[3] = KOYU_SOLUK;
      m = p[7];
      r[4] = m !== KOYU_METIN && kontrast(m, enAcik) < EN_AZ_VURGU_METNI ? KOYU_METIN : m;
    } else {
      var ll = 0.46;
      var cs = oklch(ll, 0.026 * k, h);
      while (ll > 0.10 && kontrast(cs, enKoyu) < 4.6) { ll -= 0.01; cs = oklch(ll, 0.026 * k, h); }
      r[3] = cs;
      m = p[6];
      r[4] = m !== ACIK_METIN && kontrast(m, enKoyu) < EN_AZ_VURGU_METNI ? ACIK_METIN : m;
    }
    return r;
  }

  /** "renk" ayarının paleti: hazır anahtar, "#RRGGBB" özel renk; tanınmazsa Yeşil. */
  function palet(ayar) {
    if (gecerli(ayar)) return turet(oku(ayar));
    var r = HAZIR[0];
    HAZIR.forEach(function (h) { if (h[0] === ayar) r = h; });
    return tamamla(r.slice(2).map(oku));
  }

  kok.EzanRenk = { EN_AZ_VURGU_METNI: EN_AZ_VURGU_METNI, EN_AZ_YAZI: EN_AZ_YAZI, HAZIR: HAZIR, gecerli: gecerli,
    oku: oku, yaz: yaz, hsl: hsl, hslOku: hslOku, oklch: oklch, oklchOku: oklchOku, parlaklik: parlaklik,
    kontrast: kontrast, vurguMetni: vurguMetni, ustYazi: ustYazi, turet: turet, palet: palet, zemin: zemin,
    ACIK_SOLUK: ACIK_SOLUK, KOYU_SOLUK: KOYU_SOLUK };
})(typeof window !== 'undefined' ? window : this);
