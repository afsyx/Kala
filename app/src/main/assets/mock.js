/*
 * mock.js — YALNIZ TARAYICIDA: yerel köprünün (AppBridge.java, window.Android) taklidi.
 * Android içinde hiçbir şey yapmaz. Amaç: arayüzü bilgisayarda doğrudan tarayıcıda açıp denemek.
 *
 * Gerçek çekirdek (org.ezancr.app.core) burada yoktur. İlçe listesi gömülü kataloğun (assets/veri/ilceler.csv)
 * 14 ilçelik alt kümesidir (gerçek kimlik ve koordinatlar). Vakitler VakitMotoru.java'nın astronomik formüllerinin
 * kısa JS kopyasıyla, Hicri tarih HicriMotoru.java'nın JS kopyasıyla hesaplanır (Math, StrictMath değil:
 * vakitler tarayıcıda nadiren 1 dk farklı yuvarlanabilir; Hicri ay başları Java ile birebir, bkz. hicri_test.js).
 *
 * URL seçenekleri:
 *   ?konum=39.9,32.8   konumdan bul → bu koordinat (varsayılan Ankara)
 *   ?konum=red         izin reddi        ?konum=yok   zaman aşımı
 *   ?simdi=2026-12-10T23:30   saati taklit et (Türkiye saati)
 *   ?sifirla=1         kayıtlı ayarları sil (ilk açılışı yeniden gör)
 *   ?bildirim=red      bildirim izni reddedilir   ?kesin=yok  kesin alarm izni yok   ?pil=1  pil kısıtlaması açık
 *   ?pusula=yok        manyetometre yok      ?pusula=parazit   yüksek manyetik alan (95 µT)
 *   ?pusula=kalibrasyon  düşük doğruluk      ?pusula=salin     359°↔1° arasında salınım
 *   ?pusula=sabit:120  telefon 120°'ye bakar  (varsayılan: 15°/sn döner; ←/→ ile elle 5° çevrilir)
 *   (bridge.js: ?insets=24,0,48,0  ?dark=1  Esc = Geri)
 */
(function () {
  'use strict';
  if (typeof window.Android === 'object' && window.Android !== null) return;

  var q = new URLSearchParams(window.location.search);
  var DK = 60000;
  var TR_FARK = 3 * 60; // Türkiye UTC+3 (yaz saati yok)

  var ILCELER = [
    ['9147', 'Adana', 'Aladağ', 37.544, 35.388], ['9206', 'Ankara', 'Ankara', 39.938, 32.848],
    ['9225', 'Antalya', 'Antalya', 36.879, 30.677], ['9352', 'Çanakkale', 'Çanakkale', 40.144, 26.401],
    ['9419', 'Edirne', 'Edirne', 41.676, 26.543], ['9451', 'Erzurum', 'Erzurum', 39.898, 41.269],
    ['9479', 'Gaziantep', 'Gaziantep', 37.061, 37.369], ['9522', 'Iğdır', 'Iğdır', 39.916, 44.041],
    ['9541', 'İstanbul', 'İstanbul', 41.012, 28.974], ['9547', 'İstanbul', 'Şile', 41.170, 29.610],
    ['9560', 'İzmir', 'İzmir', 38.425, 27.137], ['9831', 'Şanlıurfa', 'Şanlıurfa', 37.154, 38.786],
    ['9905', 'Trabzon', 'Trabzon', 40.999, 39.690], ['9930', 'Van', 'Van', 38.495, 43.383]
  ].map(function (a) { return { id: a[0], il: a[1], ad: a[2], enlem: a[3], boylam: a[4] }; });
  // Birleşik ilçeler (assets/veri/birlesik_ilceler.csv'den örnek): ad ve koordinat kendisinin, vakit üst kaydın.
  var GIZLI_UST = { '9206': true, '9541': true };
  [['9206', 'Çankaya', 'cankaya', 39.903, 32.859], ['9206', 'Keçiören', 'kecioren', 39.984, 32.864],
    ['9541', 'Adalar', 'adalar', 40.874, 29.128], ['9541', 'Kadıköy', 'kadikoy', 40.982, 29.044],
    ['9541', 'Üsküdar', 'uskudar', 41.025, 29.024]].forEach(function (a) {
    var u = ILCELER.filter(function (i) { return i.id === a[0]; })[0];
    ILCELER.push({ id: a[0] + '-' + a[2], il: u.il, ad: a[1], enlem: a[3], boylam: a[4], ust: a[0] });
  });
  var SECILIR = ILCELER.filter(function (i) { return !GIZLI_UST[i.id]; });

  // ---- Türkçe sıralama / arama (çekirdekteki IlceAraci'nin kabaca taklidi)
  function cmp(a, b) { return a.localeCompare(b, 'tr', { sensitivity: 'accent' }); }
  function sirala(l) { return l.slice().sort(function (a, b) { return cmp(a.il, b.il) || cmp(a.ad, b.ad); }); }
  function norm(s) {
    return String(s || '').replace(/[İIı]/g, 'i').normalize('NFD').replace(/[̀-ͯ]/g, '')
      .toLowerCase().replace(/[^a-z0-9]/g, '');
  }
  function ara(s) {
    var n = norm(s);
    if (!n) return sirala(SECILIR);
    var bas = [], ic = [], dig = [];
    SECILIR.forEach(function (i) {
      var a = norm(i.ad);
      if (a.indexOf(n) === 0) bas.push(i);
      else if (a.indexOf(n) >= 0) ic.push(i);
      else if ((norm(i.il) + a).indexOf(n) >= 0 || (a + norm(i.il)).indexOf(n) >= 0) dig.push(i);
    });
    return sirala(bas).concat(sirala(ic), sirala(dig));
  }
  function bul(id) { for (var i = 0; i < ILCELER.length; i++) if (ILCELER[i].id === id) return ILCELER[i]; return null; }

  // ---- Tarih yardımcıları (gün = UTC epoch günü; Türkiye takvim günü)
  function gunNo(s) { var p = s.split('-'); return Date.UTC(+p[0], +p[1] - 1, +p[2]) / 864e5; }
  function gunStr(g) { return new Date(g * 864e5).toISOString().slice(0, 10); }
  function trGunu(ms) { return Math.floor((ms + TR_FARK * DK) / 864e5); }

  // ---- Vakit motoru (VakitMotoru.java'nın kopyası; Türkiye profili, 2025+ temkinleri)
  function m360(x) { return ((x % 360) + 360) % 360; }
  var RAD = Math.PI / 180;
  function gunes(g) {
    var d = new Date(g * 864e5), y = d.getUTCFullYear(), m = d.getUTCMonth() + 1, gun = d.getUTCDate();
    if (m <= 2) { y -= 1; m += 12; }
    var A = Math.floor(y / 100), B = 2 - A + Math.floor(A / 4);
    var jd = Math.floor(365.25 * (y + 4716)) + Math.floor(30.6001 * (m + 1)) + gun + B - 1524.5;
    var T = (jd - 2415020.0) / 36525.0, T2 = T * T, T3 = T2 * T;
    var L0 = m360(279.69668 + 36000.76892 * T + 0.0003025 * T2);
    var M = m360(358.47583 + 35999.04975 * T - 0.000150 * T2 - 0.0000033 * T3);
    var Om = m360(259.18 - 1934.142 * T);
    var l0 = L0 * RAD, mr = M * RAD, om = Om * RAD;
    var C = (1.919460 - 0.004789 * T - 0.000014 * T2) * Math.sin(mr) + (0.020094 - 0.000100 * T) * Math.sin(2 * mr) +
      0.0004272 * Math.sin(3 * mr) + 0.00000494 * Math.sin(4 * mr);
    var lam = m360(L0 + C + (0.01835 + 0.02713 * Math.sin(om)) / 3600.0);
    var dE = (9.2025 * Math.cos(om) + 0.6410 * Math.cos(2 * l0) - 0.0938 * Math.cos(2 * om) +
      0.0224 * Math.cos(2 * l0 + mr) - 0.00494 * Math.cos(2 * l0 - mr) + 0.0054 * Math.cos(mr)) / 3600.0;
    var eps = (23.45229757 - 0.0130125 * T - 0.00000164 * T2 + 0.000000503 * T3 + dE) * RAD, lr = lam * RAD;
    var dek = Math.asin(Math.sin(eps) * Math.sin(lr));
    var alfa = m360(Math.atan2(Math.cos(eps) * Math.sin(lr), Math.cos(lr)) / RAD);
    return [dek, 4.0 * (m360(L0 - 0.00555715 - alfa + 180.0) - 180.0)];
  }
  function vakitler(i, g) {
    var k = i.ust ? (bul(i.ust) || i) : i;
    var ge = gunes(g), dek = ge[0], f = k.enlem * RAD;
    var t0 = (12.0 + 3.0 - k.boylam / 15.0) * 60.0 - ge[1];
    function sa(h) {
      var c = (Math.sin(h) - Math.sin(f) * Math.sin(dek)) / (Math.cos(f) * Math.cos(dek));
      return 4.0 * Math.acos(Math.max(-1, Math.min(1, c))) / RAD;
    }
    var hg = sa(-0.833 * RAD);
    var ik = Math.atan(1 / (1 + Math.tan(Math.abs(f - dek))));
    return [t0 - sa(-18 * RAD), t0 - hg - 7, t0 + 4.98, t0 + sa(ik) + 4.02, t0 + hg + 7, t0 + sa(-17 * RAD)]
      .map(function (x) { return ((Math.floor(x + 0.5) % 1440) + 1440) % 1440; });
  }
  function saat(dk) { return ('0' + Math.floor(dk / 60)).slice(-2) + ':' + ('0' + dk % 60).slice(-2); }

  // ---- Hicri motoru BAŞI (HicriMotoru.java'nın satır satır kopyası; coreTest/js/hicri_test.js karşılaştırır)
  var HM = (function () {
    var DEG = Math.PI / 180, RAD = 180 / Math.PI, JD_UNIX = 2440587.5, CAPA = 1419 * 12 + 9;
    var ORT_AY = 29.530588861, ORT_YENIAY_2000 = 2451550.09766;
    function mod360(x) { return ((x % 360) + 360) % 360; }
    function wrap180(x) { return mod360(x + 180) - 180; }
    function sin(d) { return Math.sin(d * DEG); }
    function cos(d) { return Math.cos(d * DEG); }
    function clamp1(x) { return x < -1 ? -1 : (x > 1 ? 1 : x); }
    function deltaT(jd) {
      var y = 2000 + (jd - 2451545) / 365.25, t = y - 2000;
      if (y < 2005) return 63.86 + 0.3345 * t - 0.060374 * t * t + 0.0017275 * t * t * t + 0.000651814 * t * t * t * t;
      if (y < 2050) return 62.92 + 0.32217 * t + 0.005589 * t * t;
      var u = (y - 1820) / 100;
      return -20 + 32 * u * u - 0.5628 * (2150 - y);
    }
    function gunes(jd) {
      var T = (jd + deltaT(jd) / 86400 - 2451545) / 36525, T2 = T * T, T3 = T2 * T;
      var om = mod360(125.04452 - 1934.136261 * T + 0.0020708 * T2 + T3 / 450000);
      var lsM = mod360(280.4665 + 36000.7698 * T), lmM = mod360(218.3165 + 481267.8813 * T);
      var dpsi = (-17.20 * sin(om) - 1.32 * sin(2 * lsM) - 0.23 * sin(2 * lmM) + 0.21 * sin(2 * om)) / 3600;
      var deps = (9.20 * cos(om) + 0.57 * cos(2 * lsM) + 0.10 * cos(2 * lmM) - 0.09 * cos(2 * om)) / 3600;
      var eps = 23.439291111 - (46.8150 * T + 0.00059 * T2 - 0.001813 * T3) / 3600 + deps;
      var l0 = mod360(280.46646 + 36000.76983 * T + 0.0003032 * T2);
      var ms = mod360(357.52911 + 35999.05029 * T - 0.0001537 * T2);
      var c = (1.914602 - 0.004817 * T - 0.000014 * T2) * sin(ms) + (0.019993 - 0.000101 * T) * sin(2 * ms) +
        0.000289 * sin(3 * ms);
      var sunLon = mod360(l0 + c + dpsi - 20.4898 / 3600);
      var sunRa = mod360(Math.atan2(cos(eps) * sin(sunLon), cos(sunLon)) * RAD);
      var sunDec = Math.asin(sin(eps) * sin(sunLon)) * RAD;
      var tu = (jd - 2451545) / 36525;
      var gmst = mod360(280.46061837 + 360.98564736629 * (jd - 2451545) + 0.000387933 * tu * tu - tu * tu * tu / 38710000);
      return [dpsi, eps, sunLon, sunRa, sunDec, mod360(gmst + dpsi * cos(eps))];
    }
    var LR = [
    [0, 0, 1, 0, 6288774, -20905355], [2, 0, -1, 0, 1274027, -3699111], [2, 0, 0, 0, 658314, -2955968], [0, 0, 2, 0, 213618, -569925],
    [0, 1, 0, 0, -185116, 48888], [0, 0, 0, 2, -114332, -3149], [2, 0, -2, 0, 58793, 246158], [2, -1, -1, 0, 57066, -152138],
    [2, 0, 1, 0, 53322, -170733], [2, -1, 0, 0, 45758, -204586], [0, 1, -1, 0, -40923, -129620], [1, 0, 0, 0, -34720, 108743],
    [0, 1, 1, 0, -30383, 104755], [2, 0, 0, -2, 15327, 10321], [0, 0, 1, 2, -12528, 0], [0, 0, 1, -2, 10980, 79661],
    [4, 0, -1, 0, 10675, -34782], [0, 0, 3, 0, 10034, -23210], [4, 0, -2, 0, 8548, -21636], [2, 1, -1, 0, -7888, 24208],
    [2, 1, 0, 0, -6766, 30824], [1, 0, -1, 0, -5163, -8379], [1, 1, 0, 0, 4987, -16675], [2, -1, 1, 0, 4036, -12831],
    [2, 0, 2, 0, 3994, -10445], [4, 0, 0, 0, 3861, -11650], [2, 0, -3, 0, 3665, 14403], [0, 1, -2, 0, -2689, -7003],
    [2, 0, -1, 2, -2602, 0], [2, -1, -2, 0, 2390, 10056], [1, 0, 1, 0, -2348, 6322], [2, -2, 0, 0, 2236, -9884],
    [0, 1, 2, 0, -2120, 5751], [0, 2, 0, 0, -2069, 0], [2, -2, -1, 0, 2048, -4950], [2, 0, 1, -2, -1773, 4130],
    [2, 0, 0, 2, -1595, 0], [4, -1, -1, 0, 1215, -3958], [0, 0, 2, 2, -1110, 0], [3, 0, -1, 0, -892, 3258],
    [2, 1, 1, 0, -810, 2616], [4, -1, -2, 0, 759, -1897], [0, 2, -1, 0, -713, -2117], [2, 2, -1, 0, -700, 2354],
    [2, 1, -2, 0, 691, 0], [2, -1, 0, -2, 596, 0], [4, 0, 1, 0, 549, -1423], [0, 0, 4, 0, 537, -1117],
    [4, -1, 0, 0, 520, -1571], [1, 0, -2, 0, -487, -1739], [2, 1, 0, -2, -399, 0], [0, 0, 2, -2, -381, -4421],
    [1, 1, 1, 0, 351, 0], [3, 0, -2, 0, -340, 0], [4, 0, -3, 0, 330, 0], [2, -1, 2, 0, 327, 0],
    [0, 2, 1, 0, -323, 1165], [1, 1, -1, 0, 299, 0], [2, 0, 3, 0, 294, 0], [2, 0, -1, -2, 0, 8752]
    ];
    var B = [
    [0, 0, 0, 1, 5128122], [0, 0, 1, 1, 280602], [0, 0, 1, -1, 277693], [2, 0, 0, -1, 173237],
    [2, 0, -1, 1, 55413], [2, 0, -1, -1, 46271], [2, 0, 0, 1, 32573], [0, 0, 2, 1, 17198],
    [2, 0, 1, -1, 9266], [0, 0, 2, -1, 8822], [2, -1, 0, -1, 8216], [2, 0, -2, -1, 4324],
    [2, 0, 1, 1, 4200], [2, 1, 0, -1, -3359], [2, -1, -1, 1, 2463], [2, -1, 0, 1, 2211],
    [2, -1, -1, -1, 2065], [0, 1, -1, -1, -1870], [4, 0, -1, -1, 1828], [0, 1, 0, 1, -1794],
    [0, 0, 0, 3, -1749], [0, 1, -1, 1, -1565], [1, 0, 0, 1, -1491], [0, 1, 1, 1, -1475],
    [0, 1, 1, -1, -1410], [0, 1, 0, -1, -1344], [1, 0, 0, -1, -1335], [0, 0, 3, 1, 1107],
    [4, 0, 0, -1, 1021], [4, 0, -1, 1, 833], [0, 0, 1, -3, 777], [4, 0, -2, 1, 671],
    [2, 0, 0, -3, 607], [2, 0, 2, -1, 596], [2, -1, 1, -1, 491], [2, 0, -2, 1, -451],
    [0, 0, 3, -1, 439], [2, 0, 2, 1, 422], [2, 0, -3, -1, 421], [2, 1, -1, 1, -366],
    [2, 1, 0, 1, -351], [4, 0, 0, 1, 331], [2, -1, 1, 1, 315], [2, -2, 0, -1, 302],
    [0, 0, 1, 3, -283], [2, 1, 1, -1, -229], [1, 1, 0, -1, 223], [1, 1, 0, 1, 223],
    [0, 1, -2, -1, -220], [2, 1, -1, -1, -220], [1, 0, 1, 1, -185], [2, -1, -2, -1, 181],
    [0, 1, 2, 1, -177], [4, 0, -2, -1, 176], [4, -1, -1, -1, 166], [1, 0, 1, -1, -164],
    [4, 0, 1, -1, 132], [1, 0, -1, -1, -119], [4, -1, 0, -1, 115], [2, -2, 0, 1, 107]
    ];
    function gunesAy(jd) {
      var g = gunes(jd), dpsi = g[0], eps = g[1], sunLon = g[2], sunRa = g[3], sunDec = g[4];
      var T = (jd + deltaT(jd) / 86400 - 2451545) / 36525, T2 = T * T, T3 = T2 * T, T4 = T3 * T;
      var lp = mod360(218.3164477 + 481267.88123421 * T - 0.0015786 * T2 + T3 / 538841 - T4 / 65194000);
      var d = mod360(297.8501921 + 445267.1114034 * T - 0.0018819 * T2 + T3 / 545868 - T4 / 113065000);
      var m = mod360(357.5291092 + 35999.0502909 * T - 0.0001536 * T2 + T3 / 24490000);
      var mp = mod360(134.9633964 + 477198.8675055 * T + 0.0087414 * T2 + T3 / 69699 - T4 / 14712000);
      var f = mod360(93.2720950 + 483202.0175233 * T - 0.0036539 * T2 - T3 / 3526000 + T4 / 863310000);
      var a1 = mod360(119.75 + 131.849 * T), a2 = mod360(53.09 + 479264.290 * T), a3 = mod360(313.45 + 481266.484 * T);
      var e = 1 - 0.002516 * T - 0.0000074 * T2, sumL = 0, sumR = 0, sumB = 0, i, r, ef, arg;
      for (i = 0; i < LR.length; i++) {
        r = LR[i];
        ef = r[1] === 0 ? 1 : (Math.abs(r[1]) === 1 ? e : e * e);
        arg = r[0] * d + r[1] * m + r[2] * mp + r[3] * f;
        sumL += r[4] * ef * sin(arg);
        sumR += r[5] * ef * cos(arg);
      }
      for (i = 0; i < B.length; i++) {
        r = B[i];
        ef = r[1] === 0 ? 1 : (Math.abs(r[1]) === 1 ? e : e * e);
        sumB += r[4] * ef * sin(r[0] * d + r[1] * m + r[2] * mp + r[3] * f);
      }
      sumL += 3958 * sin(a1) + 1962 * sin(lp - f) + 318 * sin(a2);
      sumB += -2235 * sin(lp) + 382 * sin(a3) + 175 * sin(a1 - f) + 175 * sin(a1 + f) + 127 * sin(lp - mp) -
        115 * sin(lp + mp);
      var moonLon = mod360(lp + sumL / 1e6 + dpsi), moonLat = sumB / 1e6, moonDist = 385000.56 + sumR / 1000;
      var moonHp = Math.asin(6378.14 / moonDist) * RAD;
      var moonRa = mod360(Math.atan2(sin(moonLon) * cos(eps) - Math.tan(moonLat * DEG) * sin(eps), cos(moonLon)) * RAD);
      var moonDec = Math.asin(sin(moonLat) * cos(eps) + cos(moonLat) * sin(eps) * sin(moonLon)) * RAD;
      var elong = Math.acos(clamp1(sin(sunDec) * sin(moonDec) + cos(sunDec) * cos(moonDec) * cos(moonRa - sunRa))) * RAD;
      return [elong, wrap180(moonLon - sunLon), moonRa, moonDec, moonHp, g[5]];
    }
    function gunesAni(jd, lat, lon, h0, aksam) {
      for (var i = 0; i < 4; i++) {
        var g = gunes(jd), cosH = (sin(h0) - sin(lat) * sin(g[4])) / (cos(lat) * cos(g[4]));
        if (Math.abs(cosH) > 1) return NaN;
        var hs = Math.acos(cosH) * RAD;
        if (!aksam) hs = -hs;
        jd += wrap180(hs - wrap180(g[5] + lon - g[3])) / 360.985647;
      }
      return jd;
    }
    function batistaGorunur(jdC, lat, lon) {
      var jd = gunesAni((jdC - 0.25) - lon / 360, lat, lon, -0.8333333333333334, true);
      if (isNaN(jd)) return false;
      var a = gunesAy(jd);
      if (a[0] < 8) return false;
      var hm = a[5] + lon - a[2], dec = a[3];
      var sinHm = sin(lat) * sin(dec) + cos(lat) * cos(dec) * cos(hm);
      var xm = sin(lat) * cos(dec) * cos(hm) - cos(lat) * sin(dec), ym = cos(dec) * sin(hm), zm = sinHm - sin(a[4]);
      var alt = Math.asin(clamp1(zm / Math.sqrt(xm * xm + ym * ym + zm * zm))) * RAD;
      var ref = alt > -1 ? (1.02 / Math.tan((alt + 10.3 / (alt + 5.11)) * DEG)) / 60 : 0;
      return alt + ref >= 5;
    }
    var KIYI = [[65.0, -165.4], [62.0, -166.1], [60.0, -165.0], [58.0, -158.5], [56.0, -161.0], [55.0, -163.0],
      [54.8, -130.5], [50.0, -127.5], [48.0, -124.7], [40.0, -124.4], [36.0, -121.9], [32.5, -117.1], [28.0, -115.2],
      [24.0, -111.0], [20.0, -105.7], [16.0, -98.0], [12.0, -87.0], [10.0, -85.9], [8.0, -83.0], [4.0, -77.5],
      [0.0, -80.1], [-4.7, -81.3], [-12.0, -77.2], [-18.0, -71.0], [-24.0, -70.6], [-34.0, -72.0], [-46.0, -75.6],
      [-54.0, -73.0], [-55.9, -67.3]];
    function kiyiBoylami(lat) {
      if (lat >= 54.9 && lat <= 55.0) return -163.0;
      if (lat < 54.9 && lat > 54.8) return -130.5;
      for (var i = 0; i + 1 < KIYI.length; i++) {
        var u = KIYI[i], a = KIYI[i + 1];
        if (u[0] === 55.0) continue;
        if (lat <= u[0] && lat >= a[0]) return u[1] + (a[1] - u[1]) * (lat - u[0]) / (a[0] - u[0]);
      }
      return NaN;
    }
    function kavusum(k) {
      var x0 = ORT_YENIAY_2000 + ORT_AY * k, f0 = gunesAy(x0)[1], x1 = x0 + 0.05, f1 = gunesAy(x1)[1];
      for (var i = 0; i < 10 && Math.abs(f1) >= 1e-6; i++) {
        var x2 = x1 - f1 * (x1 - x0) / (f1 - f0);
        x0 = x1; f0 = f1; x1 = x2; f1 = gunesAy(x1)[1];
      }
      return x1;
    }
    function ilkSekizDerece(jc) {
      var lo = jc + 0.25, hi = jc + 1.5;
      while (gunesAy(lo)[0] >= 8) lo -= 0.25;
      while (gunesAy(hi)[0] < 8) hi += 0.5;
      for (var i = 0; i < 26; i++) {
        var mid = (lo + hi) / 2;
        if (gunesAy(mid)[0] >= 8) hi = mid; else lo = mid;
      }
      return hi;
    }
    function hesapla(k) {
      var jdConj = kavusum(k), jdFv = ilkSekizDerece(jdConj);
      var edC = Math.floor(jdFv - JD_UNIX), jdC = JD_UNIX + edC, offH = (jdFv - jdC) * 24;
      if (offH <= 0) return edC;
      if (offH < 10) {
        var fecr = gunesAni(jdC - 0.25, -41.2865, 174.7762, -18, false);
        if (!isNaN(fecr) && jdConj < fecr) {
          for (var lat = -55; lat <= 65; lat++) if (batistaGorunur(jdC, lat, kiyiBoylami(lat))) return edC;
        }
      }
      return edC + 1;
    }
    var bellek = {};
    function ayBasi(k) {
      if (!(k in bellek)) bellek[k] = hesapla(k);
      return bellek[k];
    }
    /** Unix günü → [yıl, ay, gün]. */
    function hicri(g) {
      var k = Math.round((JD_UNIX + g - ORT_YENIAY_2000) / ORT_AY);
      while (g < ayBasi(k)) k--;
      while (g >= ayBasi(k + 1)) k++;
      var m = k + CAPA;
      return [Math.floor(m / 12) + 1, ((m % 12) + 12) % 12 + 1, g - ayBasi(k) + 1];
    }
    return { ayBasi: ayBasi, hicri: hicri, CAPA: CAPA };
  })();
  // ---- Hicri motoru SONU

  // ---- Hicri tarih (HicriTarih.hesapla): doğrulanan dönem (2024-01-12 … 2036-01-28) dışında "yaklaşık"
  var AYLAR = ['Muharrem', 'Safer', 'Rebîülevvel', 'Rebîülâhir', 'Cemâziyelevvel', 'Cemâziyelâhir', 'Recep',
    'Şaban', 'Ramazan', 'Şevval', 'Zilkade', 'Zilhicce'];
  var KESIN_ILK = gunNo('2024-01-12'), KESIN_SON = gunNo('2035-12-31') + 28;
  function hicri(g) {
    var h = HM.hicri(g);
    return { yil: h[0], ay: h[1], gun: h[2], ayAdi: AYLAR[h[1] - 1], yaklasik: g < KESIN_ILK || g > KESIN_SON };
  }

  // ---- Ayarlar (localStorage)
  var ANAHTAR = 'ezan-ayarlar';
  if (q.get('sifirla') === '1') { try { localStorage.removeItem(ANAHTAR); } catch (e) { /* yok */ } }
  var ayar = {};
  var mockSes = null; // ön dinleme taklidi {uri, t}
  try { ayar = JSON.parse(localStorage.getItem(ANAHTAR) || '{}') || {}; } catch (e) { ayar = {}; }

  var kumeler = [];

  function olay(tur, veri, gecikme) {
    setTimeout(function () { if (window.app && window.app._nativeEvent) window.app._nativeEvent(tur, veri); },
      gecikme || 0);
  }

  function durum(id, simdi) {
    var i = bul(id);
    if (!i) return { ok: false, hata: 'İlçe bulunamadı.', ayrintilar: [] };
    var g = trGunu(simdi);
    var dk = (simdi + TR_FARK * DK - g * 864e5) / DK; // gece yarısından beri (kesirli)
    var v = vakitler(i, g);
    var ms = function (gun, d) { return (gun * 1440 + d - TR_FARK) * DK; };
    var aktif, aktifGun, aktifBas, sir, sirGun, hedef;
    if (dk < v[0]) {
      aktif = 5; aktifGun = g - 1; aktifBas = ms(g - 1, vakitler(i, g - 1)[5]);
      sir = 0; sirGun = g; hedef = ms(g, v[0]);
    } else {
      aktif = 0;
      for (var k = 0; k < 6; k++) if (dk >= v[k]) aktif = k;
      aktifGun = g; aktifBas = ms(g, v[aktif]);
      if (aktif < 5) { sir = aktif + 1; sirGun = g; hedef = ms(g, v[sir]); } else { sir = 0; sirGun = g + 1; hedef = ms(g + 1, vakitler(i, g + 1)[0]); }
    }
    return {
      ok: true, ilce: i, tarih: gunStr(g), hicri: hicri(g), vakitler: v.map(saat), aktif: aktif,
      aktifGun: gunStr(aktifGun), aktifBaslangic: aktifBas, siradaki: sir, siradakiGun: gunStr(sirGun), hedef: hedef,
      veri: false
    };
  }

  // ---- Kıble pusulası taklidi (çekirdekteki Kible.java'nın kopyası: büyük daire, histerezis eşikleri)
  var pusula = { zaman: null, kible: 0, yon: 0, elle: false, hizali: false, parazit: false, bas: 0 };
  function kibleAcisi(en, bo) {
    var r = Math.PI / 180, f1 = en * r, f2 = 21.422487 * r, dl = (39.826206 - bo) * r;
    var a = Math.atan2(Math.sin(dl) * Math.cos(f2), Math.cos(f1) * Math.sin(f2) - Math.sin(f1) * Math.cos(f2) * Math.cos(dl));
    return ((a / r) % 360 + 360) % 360;
  }
  function farkAci(h, m) { return ((((h - m + 540) % 360) + 360) % 360) - 180; }
  function pusulaAdim() {
    var tur = (q.get('pusula') || '').split(':');
    var t = (Date.now() - pusula.bas) / 1000;
    if (!pusula.elle) {
      if (tur[0] === 'sabit') pusula.yon = (+tur[1] || 0) % 360;
      else if (tur[0] === 'salin') pusula.yon = (360 + 3 * Math.sin(t * 1.5)) % 360;
      else pusula.yon = (t * 15) % 360;
    }
    var alan = tur[0] === 'parazit' ? 95 : 47;
    var d = Math.abs(farkAci(pusula.kible, pusula.yon));
    pusula.hizali = pusula.hizali ? d <= 5 : d <= 3;
    pusula.parazit = pusula.parazit ? alan >= 72 : alan > 78;
    var kal = tur[0] === 'kalibrasyon';
    olay('kible', { yon: Math.round(pusula.yon * 10) / 10, hizali: pusula.hizali, dogruluk: kal ? 1 : 3,
      kalibrasyon: kal, parazit: pusula.parazit, alan: alan, egik: false });
  }
  document.addEventListener('keydown', function (e) {
    if (!pusula.zaman || (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight')) return;
    pusula.elle = true;
    pusula.yon = (pusula.yon + (e.key === 'ArrowRight' ? 5 : -5) + 360) % 360;
  });

  window.EzanMock = {
    saatFarki: (function () {
      var s = q.get('simdi');
      if (!s) return 0;
      var t = Date.parse(s + (s.length <= 16 ? ':00' : '') + '+03:00');
      return isFinite(t) ? t - Date.now() : 0;
    })(),
    api: {
      ayarlar: function () { return JSON.stringify(ayar); },
      ayarYaz: function (k, v) {
        if (v === null || v === '') delete ayar[k]; else ayar[k] = String(v);
        try { localStorage.setItem(ANAHTAR, JSON.stringify(ayar)); } catch (e) { /* yok */ }
        return true;
      },
      ilceler: function () { return JSON.stringify(sirala(SECILIR)); },
      ilceAra: function (s) { return JSON.stringify(ara(s)); },
      ilce: function (id) { return JSON.stringify(bul(id)); },
      durum: function (id, simdi) { return JSON.stringify(durum(id, simdi)); },
      gunler: function (id, bas, bit) {
        var i = bul(id);
        if (!i) return JSON.stringify({ ok: false, hata: 'İlçe bulunamadı.', ayrintilar: [] });
        var l = [];
        for (var g = gunNo(bas); g <= gunNo(bit); g++) {
          l.push({ tarih: gunStr(g), hicri: hicri(g), vakitler: vakitler(i, g).map(saat), veri: false });
        }
        return JSON.stringify({ ok: true, gunler: l });
      },
      ramazan: function (simdi) {
        var g = trGunu(simdi), n = 0;
        if (hicri(g).ay !== 9) { while (hicri(g).ay !== 9 && n++ < 400) g++; } else { while (hicri(g - 1).ay === 9) g--; }
        var b = g;
        while (hicri(b + 1).ay === 9) b++;
        var bugun = trGunu(simdi);
        return JSON.stringify({ baslangic: gunStr(g), bitis: gunStr(b), hicriYil: hicri(g).yil,
          yaklasik: hicri(g).yaklasik || hicri(b).yaklasik, buton: bugun >= g - 7 && bugun <= b });
      },
      veriOzeti: function () {
        return JSON.stringify({ kumeler: kumeler, ilceSonGun: null, katalog: ILCELER.length, uyarilar: [] });
      },
      jsonIceAktar: function () {
        var inp = document.createElement('input');
        inp.type = 'file';
        inp.accept = '.json,application/json';
        inp.onchange = function () {
          var f = inp.files && inp.files[0];
          if (!f) { olay('iceAktarim', { iptal: true }); return; }
          olay('iceAktarim', { bekle: true });
          f.text().then(function (t) {
            var o;
            try { o = JSON.parse(t.replace(/^﻿/, '')); } catch (e) {
              olay('iceAktarim', { ok: false, hata: 'Geçersiz JSON: ' + e.message, ayrintilar: [] });
              return;
            }
            if (!o || o.bicim !== 'ezan-vakit') {
              olay('iceAktarim', { ok: false, hata: 'Dosya bir vakit verisi değil: "bicim": "ezan-vakit" alanı bulunamadı.', ayrintilar: [] });
              return;
            }
            // Mock tam doğrulama yapmaz; yalnız özeti listeye ekler (vakitler değişmez).
            var k = { aciklama: o.aciklama || '', baslangic: o.baslangic, bitis: o.bitis,
              ilceSayisi: (o.ilceler || []).length, hicri: !!o.hicri };
            kumeler.unshift(k);
            olay('iceAktarim', { ok: true, aciklama: k.aciklama, baslangic: k.baslangic, bitis: k.bitis, ilceSayisi: k.ilceSayisi });
          });
        };
        inp.click();
      },
      uyariDurumu: function () {
        return JSON.stringify({ bildirim: ayar._mockBildirim === '1' ? 'verildi' : 'yok', kesin: q.get('kesin') !== 'yok',
          pilKisitli: q.get('pil') === '1', tamEkran: q.get('tamekran') !== 'yok' });
      },
      // sistem sesleri (alarm=false: yalnız bildirim; alarm=true: alarm/zil/bildirim) + özel sesler.
      sesListesiIste: function (alarm) { olay('sesListesi', JSON.parse(this._sesListesi(!!alarm)), 250); },
      _sesListesi: function (alarm) {
        function l(on, adlar) { return adlar.map(function (a, i) { return { uri: 'content://mock/' + on + '/' + i, ad: a }; }); }
        var ozel = JSON.parse(ayar._mockOzelSesler || '[]');
        var gruplar = alarm ? [
          { ad: 'Alarm sesleri', sesler: l('alarm', ['Sabah', 'Çan', 'Kuş sesi', 'Nabız']) },
          { ad: 'Zil sesleri', sesler: l('zil', ['Klasik', 'Dalga', 'Melodi']) },
          { ad: 'Bildirim sesleri', sesler: l('bildirim', ['Damla', 'Tık', 'Zil']) }
        ] : [
          { ad: 'Bildirim sesleri', sesler: l('bildirim', ['Damla', 'Tık', 'Zil']) }
        ];
        return JSON.stringify({ varsayilan: alarm ? 'Sabah' : 'Damla', ozel: ozel, gruplar: gruplar });
      },
      sesAdi: function (uri, alarm) {
        if (!uri) return 'Varsayılan';
        var d = JSON.parse(this._sesListesi(!!alarm)), ad = 'Varsayılan';
        (d.ozel || []).forEach(function (s) { if (s.uri === uri) ad = s.ad; });
        (d.gruplar || []).forEach(function (x) { x.sesler.forEach(function (s) { if (s.uri === uri) ad = s.ad; }); });
        return ad;
      },
      sesDinle: function (uri, alarm) {
        if (mockSes) { clearTimeout(mockSes.t); olay('sesDinleme', { uri: mockSes.uri }); }
        mockSes = { uri: uri, t: setTimeout(function () {
          var u = mockSes.uri; mockSes = null; olay('sesDinleme', { uri: u });
        }, alarm ? 5000 : 2000) };
        console.log('[mock] ön dinleme (' + (alarm ? 'alarm 5s' : 'bildirim 2s') + '):', uri || 'varsayılan');
      },
      sesDurdur: function () {
        if (!mockSes) return;
        clearTimeout(mockSes.t);
        var u = mockSes.uri; mockSes = null;
        olay('sesDinleme', { uri: u });
      },
      sesDosyasiEkle: function () {
        var ozel = JSON.parse(ayar._mockOzelSesler || '[]');
        var id = 's' + Date.now();
        var yeni = { uri: 'ozel:' + id, ad: 'Özel ses ' + (ozel.length + 1) };
        ozel.push(yeni);
        ayar._mockOzelSesler = JSON.stringify(ozel);
        try { localStorage.setItem(ANAHTAR, JSON.stringify(ayar)); } catch (e) { /* yok */ }
        olay('sesEkleme', { ok: true, uri: yeni.uri, ad: yeni.ad }, 200);
      },
      sesDosyasiSil: function (uri) {
        var ozel = JSON.parse(ayar._mockOzelSesler || '[]').filter(function (s) { return s.uri !== uri; });
        ayar._mockOzelSesler = JSON.stringify(ozel);
        Object.keys(ayar).forEach(function (k) {
          if (ayar[k] === uri && (k.indexOf('ses_uri_') === 0 || k.indexOf('alarm_uri_') === 0)) delete ayar[k];
        });
        try { localStorage.setItem(ANAHTAR, JSON.stringify(ayar)); } catch (e) { /* yok */ }
        return true;
      },
      bildirimIzniIste: function () {
        var red = q.get('bildirim') === 'red';
        if (!red) ayar._mockBildirim = '1';
        olay('bildirimIzni', { durum: red ? 'reddedildi' : 'verildi' }, 300);
      },
      ayarEkraniAc: function (tur) { console.log('[mock] sistem ayar ekranı:', tur); },
      kibleBaslat: function (en, bo) {
        pusula.kible = kibleAcisi(en, bo);
        var sensor = q.get('pusula') === 'yok' ? 'yok' : 'donus';
        if (sensor !== 'yok' && !pusula.zaman) {
          pusula.bas = Date.now();
          pusula.zaman = setInterval(pusulaAdim, 50); // 20 Hz
        }
        console.log('[mock] pusula başladı:', sensor);
        return JSON.stringify({ sensor: sensor, kible: Math.round(pusula.kible * 10) / 10, sapma: 6.1 });
      },
      kibleDurdur: function () {
        if (pusula.zaman) { clearInterval(pusula.zaman); pusula.zaman = null; console.log('[mock] pusula durdu'); }
      },
      konumIzni: function () { return ayar._mockKonumIzni === '1' ? 'verildi' : 'yok'; },
      // Konuma göre kullanım: ?arka=red → arka plan izni verilmez; ?android=9 → ayrı arka plan izni yok.
      konumTakipDurumu: function () {
        var on = ayar._mockKonumIzni === '1', ayri = q.get('android') !== '9';
        return JSON.stringify({ acik: ayar.konum_takip === '1', onPlan: on, arkaPlan: on && (!ayri || ayar._mockArka === '1'),
          arkaPlanAyri: ayri, ayarSayfasi: ayri, servis: true, hassas: on, son: +(ayar.konum_son || 0),
          degisim: +(ayar.konum_degisim || 0) });
      },
      konumIzniIste: function (tur) {
        if (tur === 'arka') { if (q.get('arka') !== 'red') ayar._mockArka = '1'; }
        else if (q.get('konum') !== 'red') ayar._mockKonumIzni = '1';
        var d = JSON.parse(this.konumTakipDurumu());
        olay('konumIzni', { tur: tur, durum: d }, 300);
      },
      dilVerisi: function () { return { kod: 'tr', ayar: '', rtl: false, diller: [['tr', 'Türkçe'], ['en', 'English']], metinler: [] }; },
      dilSec: function () { return { kod: 'tr', ayar: '', rtl: false, diller: [['tr', 'Türkçe'], ['en', 'English']], metinler: [] }; },
      konumTakipGuncelle: function () {
        var self = this;
        ayar.konum_son = String(Date.now());
        olay('konumTakip', { sonuc: 'ayni', durum: JSON.parse(self.konumTakipDurumu()) }, 500);
      },
      konumBul: function () {
        var k = q.get('konum') || '39.93,32.86';
        if (k === 'red') { olay('konum', { durum: 'reddedildi' }, 300); return; }
        olay('konum', { durum: 'araniyor' });
        if (k === 'yok') { olay('konum', { durum: 'zaman-asimi' }, 2500); return; }
        var p = k.split(',').map(Number);
        var en = null, enM = 1e9;
        SECILIR.forEach(function (i) {
          var r = Math.PI / 180, a = Math.sin((i.enlem - p[0]) * r / 2), b = Math.sin((i.boylam - p[1]) * r / 2);
          var m = 2 * 6371 * Math.asin(Math.sqrt(a * a + Math.cos(p[0] * r) * Math.cos(i.enlem * r) * b * b));
          if (m < enM) { enM = m; en = i; }
        });
        ayar._mockKonumIzni = '1';
        olay('konum', { durum: 'tamam', eski: false, enYakin: { ilce: en, mesafeKm: enM } }, 800);
      }
    }
  };
})();
