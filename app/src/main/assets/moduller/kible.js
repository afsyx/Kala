/* moduller/kible.js — Kıble pusulası.
 *
 * Hesap yerel çekirdekte (Kible.java): kıble açısı (büyük daire), manyetik sapma, birim çember yumuşatma,
 * hizalanma ve parazit eşikleri. Bu modül yalnız çizer:
 *  - Sekme görünür olunca bridge.kibleBaslat(ilçe koordinatı), gizlenince bridge.kibleDurdur() (dinleyici kapanır;
 *    uygulama arka plana gidince yerel kabuk ayrıca kapatır).
 *  - Kadran, telefonun yönünün tersine döner. Dönüş açısı kesintisiz (unwrapped) tutulur: her yeni yön en kısa işaretli
 *    farkla eklenir, böylece 359° → 1° geçişi CSS'te +2° olur, 358° geri dönüş olmaz.
 */
(function () {
  'use strict';
  var b = window.bridge, E = window.Ezan, el = E.el;
  var SVGNS = 'http://www.w3.org/2000/svg';

  var r = {};
  var gorunur = false;
  var calisiyor = false;
  var bilgi = null;      // {sensor, kible, sapma}
  var acilmis = 0;       // kadranın kesintisiz dönüş açısı (telefonun yönü; derece)
  var sonYon = null;     // son uygulanan ham yön (0–360)
  var gecisAcik = false;
  var off = null;

  /** En kısa işaretli fark, [-180, 180): ((hedef − mevcut + 540) mod 360) − 180. */
  function fark(hedef, mevcut) {
    return ((((hedef - mevcut + 540) % 360) + 360) % 360) - 180;
  }
  function normalize(a) { return ((a % 360) + 360) % 360; }
  /** Kesintisiz açıyı yeni yöne en kısa yoldan ilerletir. */
  function ilerlet(acik, yon) { return acik + fark(yon, normalize(acik)); }
  E.kibleMat = { fark: fark, normalize: normalize, ilerlet: ilerlet }; // birim testi (node) için

  function derece(a) { return Math.round(normalize(a)) % 360 + '°'; }
  function ondalik(a) { return (Math.round(a * 10) / 10).toFixed(1).replace('.', ','); }

  function svg(tag, attrs, cocuklar) {
    var n = document.createElementNS(SVGNS, tag);
    Object.keys(attrs || {}).forEach(function (k) { n.setAttribute(k, attrs[k]); });
    (cocuklar || []).forEach(function (c) { n.appendChild(c); });
    return n;
  }

  /** 200×200 kadran: çentikler, yön harfleri, derece sayıları ve kıble iğnesi (kible açısında). */
  function kadranCiz() {
    var g = svg('svg', { viewBox: '0 0 200 200', class: 'kadran-svg', 'aria-hidden': 'true' });
    g.appendChild(svg('circle', { cx: 100, cy: 100, r: 97, class: 'kadran-zemin' }));
    for (var a = 0; a < 360; a += 5) {
      var uzun = a % 30 === 0;
      g.appendChild(svg('line', { x1: 100, y1: 5, x2: 100, y2: uzun ? 16 : 10,
        class: uzun ? 'centik uzun' : 'centik', transform: 'rotate(' + a + ' 100 100)' }));
    }
    var harf = { 0: E.t(44) || 'K', 90: E.t(45) || 'D', 180: E.t(46) || 'G', 270: E.t(47) || 'B' };
    for (var d = 0; d < 360; d += 30) {
      var t = svg('text', { x: 100, y: harf[d] ? 34 : 30, class: harf[d] ? (d === 0 ? 'yon-harf kuzey' : 'yon-harf') : 'derece-yazi',
        transform: 'rotate(' + d + ' 100 100)', 'text-anchor': 'middle' });
      t.textContent = harf[d] || String(d);
      g.appendChild(t);
    }
    r.igne = svg('g', { class: 'kible-igne' }, [
      svg('line', { x1: 100, y1: 100, x2: 100, y2: 44, class: 'igne-cizgi' }),
      svg('path', { d: 'M100 36 L107 50 L93 50 Z', class: 'igne-uc' }),
      // Kâbe simgesi: küçük küp + kuşak
      svg('rect', { x: 91, y: 14, width: 18, height: 18, rx: 2.5, class: 'kabe' }),
      svg('line', { x1: 91, y1: 20, x2: 109, y2: 20, class: 'kabe-kusak' })
    ]);
    g.appendChild(r.igne);
    g.appendChild(svg('circle', { cx: 100, cy: 100, r: 4, class: 'merkez' }));
    return g;
  }

  function olustur(kok) {
    r.ilce = el('p', { class: 'ekran-alt' });
    kok.appendChild(el('header', { class: 'ust ust-sade' }, [el('h1', { class: 'ekran-baslik', text: E.t(20) || 'Kıble' }), r.ilce]));

    r.yok = el('div', { class: 'kutu bilgi', hidden: true, role: 'status' });
    r.kalibrasyon = el('div', { class: 'kutu uyari', hidden: true, role: 'alert',
      text: 'Pusula doğruluğu düşük. Telefonu havada birkaç kez 8 çizer gibi çevirerek kalibre edin.' });
    r.parazit = el('div', { class: 'kutu uyari', hidden: true, role: 'alert' });
    r.egik = el('div', { class: 'kutu bilgi', hidden: true, text: (E.t(113)||'Telefonu yere paralel tutun.') });

    r.kadran = el('div', { class: 'kadran-don' }, [kadranCiz()]);
    r.durum = el('div', { class: 'kible-durum', role: 'status', 'aria-live': 'polite' });
    r.kart = el('section', { class: 'kart pusula-kart', 'aria-label': 'Kıble pusulası' }, [
      el('div', { class: 'kadran' }, [
        el('div', { class: 'kadran-isaret', html: '<svg viewBox="0 0 20 14" aria-hidden="true"><path d="M10 14L0 0h20z"/></svg>' }),
        r.kadran
      ]),
      r.durum
    ]);

    r.kibleDeg = el('div', { class: 'deger-sayi' });
    r.yonDeg = el('div', { class: 'deger-sayi' });
    r.yonKutu = el('div', { class: 'deger' }, [el('div', { class: 'deger-ad', text: E.t(39) || 'Telefonun yönü' }), r.yonDeg]);
    r.degerler = el('section', { class: 'kart degerler' }, [
      el('div', { class: 'deger' }, [el('div', { class: 'deger-ad', text: E.t(38) || 'Kıble açısı' }), r.kibleDeg]),
      r.yonKutu
    ]);

    r.titresim = el('input', { type: 'checkbox', id: 'kible-titresim', on: { change: function () {
      E.ayarYaz('kible_titresim', r.titresim.checked ? '' : '0');
    } } });
    r.titresimSatir = el('label', { class: 'anahtar kart kible-anahtar', for: 'kible-titresim' },
      [el('span', { text: (E.t(114)||'Hizalanınca titreşim') }), r.titresim]);
    // Ölçüm notu ekranda durmaz: kısa satır, dokununca alt sayfa.
    var notlar = [];
    r.dipnot = el('div', { class: 'kart kible-notlar' }, [E.baglanti((E.t(115)||'Ölçüm notları'), '', function () {
      E.metinSayfasi((E.t(115)||'Ölçüm notları'), notlar);
    })]);
    r.notlar = notlar;

    kok.appendChild(r.yok);
    kok.appendChild(r.kalibrasyon);
    kok.appendChild(r.parazit);
    kok.appendChild(r.egik);
    kok.appendChild(r.kart);
    kok.appendChild(r.degerler);
    kok.appendChild(r.titresimSatir);
    kok.appendChild(r.dipnot);

    E.on('ilce', function () { if (gorunur) { durdur(); baslat(); } });
  }

  function uyarilariGizle() {
    r.kalibrasyon.hidden = true;
    r.parazit.hidden = true;
    r.egik.hidden = true;
  }

  function baslat() {
    var i = E.ilce();
    r.titresim.checked = E.ayar('kible_titresim', '1') !== '0';
    uyarilariGizle();
    r.kart.classList.remove('hizali');
    if (!i) {
      r.ilce.textContent = E.t(31) || 'İlçe seçilmedi';
      r.kart.hidden = r.degerler.hidden = r.titresimSatir.hidden = true;
      r.yok.hidden = false;
      r.yok.textContent = E.t(89) || 'İl / ilçe seçin';
      r.dipnot.hidden = true;
      return;
    }
    r.kart.hidden = r.degerler.hidden = false;
    r.ilce.textContent = E.ilceAdi(i);
    if (!off) off = b.on('kible', veri);
    bilgi = b.kibleBaslat(i.enlem, i.boylam);
    calisiyor = true;
    var sensorYok = bilgi.sensor === 'yok';
    var kible = typeof bilgi.kible === 'number' ? bilgi.kible : null;
    r.igne.setAttribute('transform', 'rotate(' + (kible || 0) + ' 100 100)');
    r.igne.style.visibility = kible === null ? 'hidden' : '';
    r.kibleDeg.textContent = kible === null ? '—' : derece(kible);
    r.yonKutu.hidden = sensorYok;
    r.titresimSatir.hidden = sensorYok;
    r.yok.hidden = !sensorYok;
    sonYon = null;
    if (sensorYok) {
      // Pusula yok: kadran Kuzey yukarıda sabit, yalnız açı gösterilir.
      gecisAc(false);
      acilmis = 0;
      r.kadran.style.transform = 'rotate(0deg)';
      r.yok.textContent = (E.t(116) || 'Pusula sensörü yok.') + ' ' + (kible === null ? '—' : derece(kible));
      r.durum.textContent = (E.t(44) || 'K') + ' 0°';
    } else {
      r.yonDeg.textContent = '—';
      r.durum.textContent = E.t(43) || 'Pusula hazırlanıyor…';
    }
    var sapma = typeof bilgi.sapma === 'number' ? bilgi.sapma : null;
    r.dipnot.hidden = false;
    r.notlar.length = 0;
    r.notlar.push((E.t(38) || 'Kıble açısı') + ': ' + (kible === null ? '—' : derece(kible)) +
      (sapma === null || sensorYok ? '' : ' (Δ ' + (sapma >= 0 ? '+' : '−') + ondalik(Math.abs(sapma)) + '°)'));
    if (!sensorYok) {
      r.notlar.push(E.t(113) || 'Telefonu yere paralel tutun.');
    }
  }

  function durdur() {
    if (calisiyor) { b.kibleDurdur(); calisiyor = false; }
    if (off) { off(); off = null; }
  }

  function gecisAc(acik) {
    if (gecisAcik === acik) return;
    gecisAcik = acik;
    r.kadran.classList.toggle('akici', acik);
  }

  function veri(v) {
    if (!calisiyor || !gorunur || !v || typeof v.yon !== 'number' || !bilgi || bilgi.sensor === 'yok') return;
    var onceki = acilmis;
    if (sonYon === null) {
      // İlk örnek: geçişsiz yerleştir (0'dan uzun bir tur dönmesin).
      gecisAc(false);
      acilmis = ilerlet(acilmis, v.yon);
      r.kadran.style.transform = 'rotate(' + (-acilmis) + 'deg)';
      void r.kadran.offsetWidth; // stili uygula, sonra geçişi aç
      gecisAc(true);
    } else {
      acilmis = ilerlet(acilmis, v.yon);
      r.kadran.style.transform = 'rotate(' + (-acilmis) + 'deg)';
    }
    if (E.ayar('kible_gunluk', '') === '1') {
      console.log('kible yon=' + v.yon + ' acilmis=' + acilmis.toFixed(1) + ' adim=' + (acilmis - onceki).toFixed(1) +
        ' hizali=' + v.hizali + ' parazit=' + v.parazit + ' alan=' + v.alan);
    }
    sonYon = v.yon;
    r.yonDeg.textContent = derece(v.yon);
    var d = typeof bilgi.kible === 'number' ? fark(bilgi.kible, v.yon) : 0;
    r.kart.classList.toggle('hizali', !!v.hizali);
    if (v.hizali) r.durum.textContent = E.t(40) || 'Kıble yönündesiniz';
    else r.durum.textContent = (d > 0 ? E.t(41, Math.round(Math.abs(d))) : E.t(42, Math.round(Math.abs(d)))) || ((d > 0 ? 'Sağa' : 'Sola') + ' doğru ' + Math.round(Math.abs(d)) + '° dönün');
    r.kalibrasyon.hidden = !v.kalibrasyon;
    r.parazit.hidden = !v.parazit;
    if (v.parazit) {
      r.parazit.textContent = '⚠ ' + (v.alan > 0 ? Math.round(v.alan) + ' µT' : '');
    }
    r.egik.hidden = !v.egik;
  }

  E.modul({
    id: 'kible',
    baslik: (E.t && E.t(20)) || 'Kıble',
    ikon: '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="8.5"/><path d="M12 5.5l2.6 6.5L12 18.5 9.4 12z"/></svg>',
    olustur: olustur,
    goster: function () { gorunur = true; baslat(); },
    gizle: function () { gorunur = false; durdur(); }
  });
})();
