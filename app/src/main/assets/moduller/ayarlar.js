/* moduller/ayarlar.js — Sade ayarlar. */
(function () {
  'use strict';
  var b = window.bridge, E = window.Ezan, el = E.el;
  var r = {};

  function bolum(baslik, icerik, aciklama) {
    return el('section', { class: 'kart ayar-bolum' }, [el('h2', { text: baslik })].concat(
      aciklama ? [el('p', { class: 'ayar-aciklama', text: aciklama })] : []).concat(icerik));
  }

  function satir(etiket, deger) {
    return el('div', { class: 'ayar-satir' }, [el('span', { class: 'etiket', text: etiket }), deger]);
  }

  function olustur(kok) {
    kok.appendChild(el('header', { class: 'ust ust-sade' }, [el('h1', { class: 'ekran-baslik', text: E.t(21) || 'Ayarlar' })]));

    // ---- Konum / İlçe
    r.ilce = el('span', { class: 'deger' });
    r.konumDurum = el('p', { class: 'kutu bilgi', hidden: true });
    r.konumDugme = el('button', { type: 'button', class: 'dugme ikincil', text: (E.t(90)||'Konumdan bul'), on: { click: konumdan } });
    r.takip = anahtar((E.t(95)||'Konuma göre kullan'), E.takipAcik(), takipDegisti);
    r.takipGirdi = r.takip.querySelector('input');
    r.takipDurum = el('div', { class: 'takip-durum', hidden: true, role: 'status' });
    kok.appendChild(bolum(E.t(53) || 'Konum / ilçe', [
      satir((E.t(93)||'Seçili ilçe'), r.ilce),
      el('div', { class: 'dugme-satiri' }, [
        el('button', { type: 'button', class: 'dugme', text: (E.t(94)||'Değiştir'), on: { click: function () { E.ilceSecici(); } } }),
        r.konumDugme
      ]),
      r.konumDurum,
      r.takip,
      r.takipDurum
    ]));
    b.on('konumIzni', konumIzniSonucu);
    b.on('konumTakip', function (k) {
      if (k && k.sonuc === 'degisti') E.bildir('Konuma göre ilçe: ' + E.ilceAdi(E.ilce()), 4000);
      takipCiz();
    });
    E.on('konumTakip', takipCiz);
    E.on('resume', function () {
      // Android 11+: arka plan izni sistem ekranından dönülünce burada sonuçlanır.
      if (bekleyenIzin === 'arka') { bekleyenIzin = null; takipEtkin(); }
      takipCiz();
    });

    // ---- Görünüm (Tema + ana renk; varsayılan Sistem)
    r.renkler = el('div', { class: 'renkler', role: 'radiogroup', 'aria-label': (E.t(96)||'Ana renk') });
    r.renkSil = el('button', { type: 'button', class: 'dugme ikincil kucuk renk-sil', text: (E.t(98)||'Bu rengi sil'),
      hidden: true, on: { click: renkSil } });
    var dilRow = seciciSatir(E.t(52) || 'Dil');
    dilRow.satir.classList.add('widget-sayac-baglanti');
    var dilAyar = E.dilAyari ? E.dilAyari() : '';
    var dilAd = E.t(48) || 'Sistem';
    if (dilAyar && E.dilListesi) {
      E.dilListesi().forEach(function (d) { if (d[0] === dilAyar) dilAd = d[1]; });
    }
    dilRow.metin.textContent = dilAd;
    dilRow.dugme.addEventListener('click', function () {
      var sec = [{ deger: '', etiket: E.t(48) || 'Sistem' }];
      (E.dilListesi ? E.dilListesi() : []).forEach(function (d) {
        sec.push({ deger: d[0], etiket: d[1] });
      });
      acilirMenu({
        dugme: dilRow.dugme,
        minGenislik: 240,
        secenekler: sec,
        secili: dilAyar,
        secince: function (v) {
          if (b.dilSec) b.dilSec(v);
          location.reload();
        }
      });
    });
    kok.appendChild(bolum(E.t(54) || 'Görünüm', [
      E.secim([['sistem', E.t(48) || 'Sistem'], ['acik', E.t(49) || 'Açık'], ['koyu', E.t(50) || 'Koyu']], E.ayar('tema', 'sistem'), function (v) {
        E.ayarYaz('tema', v);
        E.temaUygula();
      }, 'Tema'),
      r.renkler,
      r.renkSil,
      dilRow.satir
    ]));
    renkleriCiz();
    E.on('tema', renkleriCiz);

    // ---- Widget (geri sayım yöntemi alt sayfada: Sistem / Uygulama / Kapalı; varsayılan Uygulama)
    r.sayacBaglanti = E.baglanti((E.t(105)||'Geri sayım yöntemi'), sayacAd(sayac()), sayacSayfasi);
    r.sayacBaglanti.classList.add('widget-sayac-baglanti');
    r.sayacDeger = r.sayacBaglanti.querySelector('.deger');
    kok.appendChild(bolum(E.t(55) || 'Widget', [
      E.secim([['sistem', E.t(48) || 'Sistem'], ['acik', E.t(49) || 'Açık'], ['koyu', E.t(50) || 'Koyu'], ['seffaf', E.t(51) || 'Şeffaf']],
        E.ayar('widget', 'sistem'), function (v) {
          E.ayarYaz('widget', v);
        }, 'Widget görünümü'),
      r.sayacBaglanti
    ]));
    sayacCiz();
    E.on('resume', sayacCiz);

    // ---- Uyarılar ve bildirimler (varsayılan olarak kapalı)
    kok.appendChild(uyarilarBolumu());

    // ---- Hakkında: yalnız kısa satırlar; uzun metinler dokununca alt sayfada.
    var sonHata = b.sonHata ? b.sonHata() : '';
    kok.appendChild(bolum(E.t(58) || 'Hakkında', [
      satir(E.t(81) || 'Uygulama', el('span', { class: 'deger', text: 'Kala' })),
      satir(E.t(82) || 'Sürüm', el('span', { class: 'deger', text: b.getAppVersion() })),
      E.baglanti(E.t(83) || 'Lisans', 'GNU AGPL-3.0', lisansSayfasi),
      E.baglanti(E.t(84) || 'Gizlilik', '', function () {
        E.metinSayfasi(E.t(84) || 'Gizlilik', [E.t(112) || 'İnternete bağlanmaz; veri cihazda kalır.']);
      }),
      E.baglanti(E.t(110) || 'Hesaplama', '', function () {
        E.metinSayfasi(E.t(110) || 'Hesaplama', [
          'J. Meeus (Astronomical Algorithms): −18° / −0.833° / −17° · Hijri: 8° / 5° · Kaaba: 21.4225° N, 39.8262° E.'
        ]);
      }),
      sonHata ? E.baglanti((E.t(111)||'Son hata'), '', function () {
        var s = E.metinSayfasi((E.t(111)||'Son hata'), []);
        s.govde.appendChild(el('pre', { class: 'metin-tam', text: sonHata }));
      }) : null
    ]));

    E.on('ilce', yenile);
  }

  // ------------------------------------------------------------------ Lisans
  /** Kısa özet + tam metin (derlemede depodaki LICENSE → assets/lisans.txt). */
  function lisansSayfasi() {
    var s = E.metinSayfasi(E.t(83) || 'Lisans', ['GNU AGPL-3.0'], true);
    var tam = el('pre', { class: 'metin-tam', text: '…' });
    s.govde.appendChild(tam);
    fetch('lisans.txt').then(function (y) {
      if (!y.ok) throw new Error(y.status);
      return y.text();
    }).then(function (t) { tam.textContent = t; }, function () {
      tam.textContent = 'Lisans metni bulunamadı. Tam metin: https://www.gnu.org/licenses/agpl-3.0.html';
    });
  }

  // ------------------------------------------------------------------ Widget geri sayımı
  var SAYAC = [
    ['uygulama', (E.t(81)||'Uygulama')],
    ['sistem', (E.t(48)||'Sistem')],
    ['kapali', (E.t(64)||'Kapalı')]
  ];

  function sayac() {
    var v = E.ayar('widget_sayac', 'uygulama');
    return v === 'sistem' || v === 'kapali' ? v : 'uygulama';
  }

  function sayacAd(v) {
    for (var i = 0; i < SAYAC.length; i++) if (SAYAC[i][0] === v) return SAYAC[i][1];
    return (E.t(81)||'Uygulama');
  }

  function sayacCiz() {
    if (r.sayacDeger) r.sayacDeger.textContent = sayacAd(sayac()) + ' ›';
  }

  function sayacSayfasi() {
    var s = E.sayfa({ baslik: (E.t(105)||'Geri sayım yöntemi') });
    var liste = el('div', { class: 'secici-listesi', role: 'radiogroup', 'aria-label': (E.t(105)||'Geri sayım yöntemi') });
    var izinKutu = el('div', { class: 'kutu uyari', hidden: true });
    function ciz() {
      var secili = sayac();
      liste.textContent = '';
      SAYAC.forEach(function (x) {
        var bu = x[0] === secili;
        liste.appendChild(el('button', { type: 'button', role: 'radio', 'aria-checked': String(bu),
          class: 'ilce-satir secenek-satir' + (bu ? ' secili' : ''), on: { click: function () {
            E.ayarYaz('widget_sayac', x[0]);
            sayacCiz();
            ciz();
          } } }, [
          el('span', { class: 'secenek-metin' }, [
            el('span', { class: 'ad', text: x[1] })
          ]),
          bu ? el('span', { class: 'isaret', text: '✓', 'aria-hidden': 'true' }) : null
        ]));
      });
      var izinGerek = secili === 'uygulama' && !b.uyariDurumu().kesin;
      izinKutu.hidden = !izinGerek;
      if (izinGerek) {
        izinKutu.textContent = '';
        izinKutu.appendChild(el('div', { text: 'Dakikalık güncellemenin tam dakikasında çalışması için "Alarmlar ve hatırlatıcılar" izni önerilir.' }));
        izinKutu.appendChild(el('button', { type: 'button', class: 'dugme kucuk ikincil', text: 'İzin ver',
          on: { click: function () { s.kapat(); b.ayarEkraniAc('kesin'); } } }));
      }
    }
    s.govde.appendChild(liste);
    s.govde.appendChild(izinKutu);
    ciz();
  }

  // ------------------------------------------------------------------ Uyarılar
  /** Ön uyarı: 1–240 dk serbest (çekirdek Planlayici.onceOku ile aynı sınır); hızlı seçenekler + "Özel…". */
  var ONCE_EN_AZ = 1, ONCE_EN_COK = 240, ONCE_HIZLI = [5, 10, 15, 20, 30, 45, 60];
  var kesinSoruldu = false;
  var aktifMenuKapat = null;

  function onceOku(v, enCok) {
    var d = /^\s*\d+\s*$/.test(String(v || '')) ? parseInt(v, 10) : 0;
    return d >= ONCE_EN_AZ && d <= (enCok || ONCE_EN_COK) ? d : 0;
  }

  function acikMenuKapat() {
    if (aktifMenuKapat) aktifMenuKapat();
  }

  function acilirMenu(o) {
    acikMenuKapat();
    var dugme = o.dugme;
    var arka = el('div', { class: 'acilir-arka' });
    var cam = el('span', { class: 'sayfa-cam', 'aria-hidden': 'true' });
    var ic = el('div', { class: 'acilir-ic', role: 'listbox', 'aria-label': dugme.getAttribute('aria-label') || '' });
    var menu = el('div', { class: 'acilir-menu' }, [cam, ic]);
    var kapandi = false;
    var ozelAcik = false;
    var offBack = b.onBack(function () { kapat(); return true; });

    function konumla() {
      if (kapandi) return;
      var r = dugme.getBoundingClientRect();
      var vw = window.innerWidth, vh = window.innerHeight;
      var pay = 12, bosluk = 6;
      var rtl = document.documentElement.dir === 'rtl';
      if (rtl) {
        menu.style.left = Math.max(pay, r.left) + 'px';
        menu.style.right = '';
      } else {
        menu.style.right = Math.max(pay, vw - r.right) + 'px';
        menu.style.left = '';
      }
      var minG = ozelAcik ? 260 : (o.minGenislik || 168);
      menu.style.minWidth = Math.min(vw - 24, Math.max(r.width, minG)) + 'px';
      menu.style.maxWidth = (vw - 24) + 'px';
      menu.style.top = '';
      menu.style.bottom = '';
      menu.style.maxHeight = '';
      var menuH = menu.offsetHeight;
      var altYer = vh - r.bottom - bosluk - pay;
      var ustYer = r.top - bosluk - pay;
      if (altYer >= Math.min(menuH, 220) || altYer >= ustYer) {
        menu.classList.remove('yukari');
        menu.style.top = (r.bottom + bosluk) + 'px';
        menu.style.maxHeight = Math.max(120, altYer) + 'px';
      } else {
        menu.classList.add('yukari');
        menu.style.bottom = (vh - r.top + bosluk) + 'px';
        menu.style.maxHeight = Math.max(120, ustYer) + 'px';
      }
    }

    function kapat() {
      if (kapandi) return;
      kapandi = true;
      if (aktifMenuKapat === kapat) aktifMenuKapat = null;
      offBack();
      window.removeEventListener('resize', konumla);
      dugme.classList.remove('acik');
      dugme.setAttribute('aria-expanded', 'false');
      arka.remove();
      menu.remove();
      if (o.kapaninca) o.kapaninca();
    }

    function listeCiz() {
      ozelAcik = false;
      ic.setAttribute('role', 'listbox');
      ic.textContent = '';
      o.secenekler.forEach(function (x) {
        var bu = !x.ozel && x.deger === o.secili;
        if (x.ozel && o.ozelPanel && o.ozelPanel.secili) bu = true;
        var metin = x.alt
          ? el('span', { class: 'acilir-metin' }, [
              el('span', { class: 'acilir-ad', text: x.etiket }),
              el('span', { class: 'acilir-alt', text: x.alt })
            ])
          : el('span', { class: 'acilir-ad', text: x.etiket });
        var oge = el('button', { type: 'button', role: 'option', 'aria-selected': String(bu),
          class: 'acilir-oge' + (bu ? ' secili' : '') + (x.kapali ? ' kapali-oge' : ''),
          on: { click: function () {
            if (x.ozel && o.ozelPanel) { ozelCiz(); return; }
            kapat();
            o.secince(x.deger);
          } } }, [
          x.kapali ? el('span', { class: 'durum-nokta kapali', 'aria-hidden': 'true' }) : null,
          metin,
          bu ? el('span', { class: 'isaret', text: '✓', 'aria-hidden': 'true' }) : null
        ]);
        ic.appendChild(oge);
      });
      konumla();
      var sec = ic.querySelector('.secili');
      if (sec && sec.scrollIntoView) sec.scrollIntoView({ block: 'nearest' });
    }

    function ozelCiz() {
      ozelAcik = true;
      ic.setAttribute('role', 'dialog');
      ic.textContent = '';
      var op = o.ozelPanel;
      var EN_COK = onceSiniri(op.vi), oncekiAd = E.VAKITLER[(op.vi + 5) % 6];
      var sinirYazi = ONCE_EN_AZ + '–' + EN_COK + ' dk' + (EN_COK < ONCE_EN_COK ? ' (' + oncekiAd + ' vaktinden önce)' : '');
      var deger = Math.min(op.mevcut || 25, EN_COK);
      var girdi = el('input', { type: 'number', class: 'acilir-sayi', inputmode: 'numeric',
        min: String(ONCE_EN_AZ), max: String(EN_COK), step: '1', 'aria-label': 'Dakika' });
      var hata = el('div', { class: 'acilir-not' });
      var tamam = el('button', { type: 'button', class: 'dugme kucuk tam-genis', text: 'Tamam',
        on: { click: function () {
          var v = onceOku(girdi.value, EN_COK);
          if (v) { kapat(); op.secince(v); }
        } } });

      function yaz(v) {
        deger = Math.max(ONCE_EN_AZ, Math.min(EN_COK, v));
        girdi.value = String(deger);
        hata.textContent = sinirYazi;
        hata.classList.remove('hata');
        tamam.disabled = false;
      }

      function adimDugme(isaret, fark) {
        var zaman = null, sayi = 0;
        var d = el('button', { type: 'button', class: 'acilir-adim', 'aria-label': fark < 0 ? 'Azalt' : 'Artır', text: isaret });
        function bir() { yaz((onceOku(girdi.value, EN_COK) || deger) + fark * (sayi > 8 ? 5 : 1)); sayi++; }
        function bitir() { if (zaman) { clearTimeout(zaman); zaman = null; } }
        function tekrar() { bir(); zaman = setTimeout(tekrar, sayi > 8 ? 70 : 140); }
        d.addEventListener('pointerdown', function (e) { e.preventDefault(); sayi = 0; bir(); zaman = setTimeout(tekrar, 420); });
        ['pointerup', 'pointerleave', 'pointercancel'].forEach(function (t) { d.addEventListener(t, bitir); });
        d.addEventListener('click', function (e) { e.preventDefault(); });
        d.addEventListener('keydown', function (e) { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); yaz(deger + fark); } });
        return d;
      }

      girdi.addEventListener('input', function () {
        var v = onceOku(girdi.value, EN_COK);
        hata.textContent = v ? sinirYazi : ONCE_EN_AZ + '–' + EN_COK + ' ' + (E.t(27) || 'dk');
        hata.classList.toggle('hata', !v);
        tamam.disabled = !v;
        if (v) deger = v;
      });

      var bas = el('div', { class: 'acilir-ozel-bas' }, [
        el('button', { type: 'button', class: 'acilir-geri', text: '← ' + (E.t(68) || 'Süre'), on: { click: listeCiz } }),
        el('span', { class: 'acilir-ozel-ad', text: E.t(108) || 'Özel' })
      ]);
      var sayac = el('div', { class: 'acilir-sayac' }, [
        adimDugme('−', -1),
        el('label', { class: 'acilir-sayi-kap' }, [girdi, el('span', { class: 'acilir-birim', text: E.t(27) || 'dk' })]),
        adimDugme('+', 1)
      ]);
      yaz(deger);
      ic.appendChild(el('div', { class: 'acilir-ozel' }, [bas, sayac, hata, tamam]));
      konumla();
    }

    arka.addEventListener('click', kapat);
    window.addEventListener('resize', konumla);
    dugme.classList.add('acik');
    dugme.setAttribute('aria-expanded', 'true');
    aktifMenuKapat = kapat;
    document.body.appendChild(arka);
    document.body.appendChild(menu);
    if (o.icerikKur) {
      o.icerikKur(ic, konumla, kapat);
    } else {
      listeCiz();
    }
  }

  /** Vakit i için seçilebilecek en uzun ön uyarı: önceki vakte eşit ya da ondan önce düşmesin (çekirdek kuralı:
   *  hedef an önceki vakitten kesin sonra olmalı). Önümüzdeki bir yıldaki en kısa aralığın 1 dk eksiği; İmsak'ın
   *  öncesi bir önceki günün Yatsı'sı. Veri yoksa 240. */
  var onceSinirOnbellek = {};
  function dk(v) { var m = /^(\d\d):(\d\d)$/.exec(v || ''); return m ? +m[1] * 60 + +m[2] : null; }
  function onceSiniri(i) {
    var ilce = E.ilce();
    if (!ilce) return ONCE_EN_COK;
    var bas = E.bugun(), k = ilce.id + '|' + bas;
    if (!onceSinirOnbellek[k]) {
      var d = new Date(bas + 'T12:00:00'), s = new Date(d.getTime() - 864e5), e = new Date(d.getTime() + 365 * 864e5);
      function ymd(t) { return t.getFullYear() + '-' + ('0' + (t.getMonth() + 1)).slice(-2) + '-' + ('0' + t.getDate()).slice(-2); }
      var g = b.gunler(ilce.id, ymd(s), ymd(e)), sinir = [];
      for (var j = 0; j < 6; j++) sinir.push(ONCE_EN_COK);
      if (g && g.ok) {
        var onceki = null;
        g.gunler.forEach(function (gun) {
          var v = (gun.vakitler || []).map(dk);
          for (var j = 0; j < 6; j++) {
            var once = j > 0 ? v[j - 1] : (onceki && onceki[5] != null ? onceki[5] - 1440 : null);
            if (v[j] == null || once == null) continue;
            sinir[j] = Math.min(sinir[j], v[j] - once - 1);
          }
          onceki = v;
        });
      }
      onceSinirOnbellek[k] = sinir.map(function (x) { return Math.max(ONCE_EN_AZ, x); });
    }
    return onceSinirOnbellek[k][i];
  }

  var ALARM_DK_EN_AZ = 1, ALARM_DK_EN_COK = 10, ALARM_DK_VARSAYILAN = 10;
  var GOSTERIM_AD = { bildirim: E.t(69) || 'Bildirim', ustten: E.t(70) || 'Üstten düşen', tam: E.t(71) || 'Tam ekran' };
  var SES_AD = { sessiz: E.t(72) || 'Sessiz', titresim: E.t(73) || 'Titreşim', ses: E.t(66) || 'Ses', alarm: E.t(74) || 'Alarm' };
  function adSecenek(m) { return Object.keys(m).map(function (k) { return { deger: k, etiket: m[k] }; }); }
  var GOSTERIM_SECENEK = adSecenek(GOSTERIM_AD);
  var SES_SECENEK = adSecenek(SES_AD);

  function yuva(i, on) { return (on ? 'o_' : 'v_') + i; }
  function yuvaGosterim(i, on) {
    var v = E.ayar('gosterim_' + yuva(i, on), 'ustten');
    return v === 'bildirim' || v === 'tam' ? v : 'ustten';
  }
  function yuvaSes(i, on) {
    var v = E.ayar('ses_' + yuva(i, on), 'ses');
    return v === 'sessiz' || v === 'titresim' || v === 'alarm' ? v : 'ses';
  }
  function yuvaSesUri(i, on, alarm) {
    return E.ayar((alarm ? 'alarm_uri_' : 'ses_uri_') + yuva(i, on), '');
  }
  function yuvaAlarmDk(i, on) {
    var d = parseInt(E.ayar('alarm_dk_' + yuva(i, on), String(ALARM_DK_VARSAYILAN)), 10);
    return d >= ALARM_DK_EN_AZ && d <= ALARM_DK_EN_COK ? d : ALARM_DK_VARSAYILAN;
  }

  function uyariVar() {
    for (var i = 0; i < 6; i++) if (E.ayar('uyari_' + i, '') === '1' || E.ayar('once_' + i, '')) return true;
    return false;
  }
  function tamEkranVar() {
    for (var i = 0; i < 6; i++) {
      if (E.ayar('uyari_' + i, '') === '1' && yuvaGosterim(i, false) === 'tam') return true;
      if (onceOku(E.ayar('once_' + i, '')) > 0 && yuvaGosterim(i, true) === 'tam') return true;
    }
    return false;
  }
  function kaliciAcik() { return E.ayar('kalici', '') === '1'; }

  function anahtar(ad, acik, degisince, etiket) {
    var inp = el('input', { type: 'checkbox', role: 'switch', 'aria-label': etiket || ad });
    inp.checked = !!acik;
    inp.addEventListener('change', function () { degisince(inp.checked); });
    return el('label', { class: 'anahtar' }, [el('span', { text: ad }), inp]);
  }

  function yuvaOzet(etiket, i, on) {
    var g = GOSTERIM_AD[yuvaGosterim(i, on)];
    var s = yuvaSes(i, on), sa = SES_AD[s];
    if (s === 'alarm') sa += ' (' + (E.t(78, yuvaAlarmDk(i, on)) || (yuvaAlarmDk(i, on) + ' dk')) + ')';
    return etiket + ': ' + g + ' · ' + sa;
  }

  function vakitOzeti(i) {
    var v = E.ayar('uyari_' + i, '') === '1';
    var o = onceOku(E.ayar('once_' + i, ''));
    var parca = [];
    if (v) parca.push(yuvaOzet(E.t(59) || 'Vaktinde', i, false));
    if (o > 0) parca.push(yuvaOzet(E.t(77, o) || (o + ' dk önce'), i, true));
    return parca.length ? parca.join(' · ') : (E.t(64)||'Kapalı');
  }

  function vakitOzetleriCiz() {
    if (!r.vakitOzetler) return;
    for (var i = 0; i < 6; i++) {
      var o = vakitOzeti(i);
      r.vakitOzetler[i].textContent = o;
      r.vakitOzetler[i].classList.toggle('bos-deger', o === (E.t(64)||'Kapalı'));
    }
  }

  function uyarilarBolumu() {
    r.vakitOzetler = [];
    var satirlar = E.VAKITLER.map(function (ad, i) {
      var ozet = el('span', { class: 'vakit-uyari-ozet' });
      r.vakitOzetler.push(ozet);
      return el('button', { type: 'button', class: 'vakit-uyari-satir', on: { click: function () { vakitUyariSayfasi(i); } } }, [
        el('span', { class: 'vakit-uyari-metin' }, [
          el('span', { class: 'uyari-ad', text: ad }),
          ozet
        ]),
        el('span', { class: 'vakit-uyari-ok', text: '›', 'aria-hidden': 'true' })
      ]);
    });
    r.izinKutu = el('div', { class: 'kutu uyari', hidden: true, role: 'status' });
    r.kesinKutu = el('div', { class: 'kutu uyari', hidden: true, role: 'status' });
    r.pilSatir = el('button', { type: 'button', class: 'pil-satir', hidden: true,
      text: (E.t(56) || 'Uyarılar') + ' ›',
      on: { click: function () { b.ayarEkraniAc('pil'); } } });
    r.tamEkranKutu = el('div', { class: 'kutu uyari', hidden: true, role: 'status' });
    var kalici = anahtar(E.t(80) || 'Kalıcı bildirim', kaliciAcik(), function (acik) {
      E.ayarYaz('kalici', acik ? '1' : '');
      if (acik) izinAkisi(false); else durumCiz();
    }, E.t(80) || 'Kalıcı bildirim');
    b.on('bildirimIzni', function (d) {
      durumCiz();
      if (d.durum === 'verildi' && bekleyenUyari) kesinSor();
      bekleyenUyari = false;
    });
    E.on('resume', durumCiz);
    var kap = bolum(E.t(56) || 'Uyarılar ve bildirimler', [
      r.izinKutu, r.kesinKutu, r.pilSatir, r.tamEkranKutu,
      el('div', { class: 'uyari-liste' }, satirlar),
      kalici
    ]);
    vakitOzetleriCiz();
    setTimeout(durumCiz, 0);
    return kap;
  }

  function seciciSatir(etiket, ariaEtiket) {
    var metin = el('span', { class: 'secici-metin' });
    var dugme = el('button', { type: 'button', class: 'secici-dugme',
      'aria-haspopup': 'listbox', 'aria-expanded': 'false', 'aria-label': ariaEtiket || etiket }, [
      metin,
      el('span', { class: 'secici-ok', html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10l5 5 5-5"/></svg>' })
    ]);
    var kap = el('div', { class: 'ayar-satir vakit-alt-satir' }, [
      el('span', { class: 'etiket', text: etiket }),
      dugme
    ]);
    return { satir: kap, dugme: dugme, metin: metin };
  }

  function vakitUyariSayfasi(vi) {
    var ad = E.VAKITLER[vi], on = false;
    var s = E.sayfa({ baslik: E.t(106, ad) || (ad + ' uyarıları'), kapaninca: acikMenuKapat });
    var sekme = E.secim([['v', E.t(59) || 'Vaktinde'], ['o', E.t(60) || 'Ön uyarı']], 'v', function (v) {
      acikMenuKapat();
      on = v === 'o';
      guncelle();
    }, 'Uyarı türü');
    s.govde.appendChild(sekme);

    function yuvaAcik() {
      return !on ? E.ayar('uyari_' + vi, '') === '1' : onceOku(E.ayar('once_' + vi, '')) > 0;
    }

    function degisti(izin) {
      if (izin) izinAkisi(true); else durumCiz();
      vakitOzetleriCiz();
      guncelle();
    }

    var durumEtiket = el('span', { class: 'etiket' });
    var durumMetin = el('span', { class: 'secici-metin' });
    var durumDugme = el('button', { type: 'button', class: 'secici-dugme durum-secici',
      'aria-haspopup': 'listbox', 'aria-expanded': 'false' }, [
      el('span', { class: 'durum-nokta', 'aria-hidden': 'true' }),
      durumMetin,
      el('span', { class: 'secici-ok', html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10l5 5 5-5"/></svg>' })
    ]);
    durumDugme.addEventListener('click', function () {
      if (!on) {
        acilirMenu({
          dugme: durumDugme,
          secenekler: [
            { deger: '', etiket: E.t(64) || 'Kapalı', kapali: true },
            { deger: '1', etiket: E.t(59) || 'Vaktinde' }
          ],
          secili: E.ayar('uyari_' + vi, '') === '1' ? '1' : '',
          secince: function (v) {
            E.ayarYaz('uyari_' + vi, v);
            degisti(!!v);
          }
        });
      } else {
        var sinir = onceSiniri(vi);
        var onceDk = onceOku(E.ayar('once_' + vi, ''));
        var ozelSecili = onceDk > 0 && ONCE_HIZLI.indexOf(onceDk) < 0;
        var secenekler = [{ deger: 0, etiket: E.t(64) || 'Kapalı', kapali: true }];
        ONCE_HIZLI.forEach(function (m) {
          if (m <= sinir) secenekler.push({ deger: m, etiket: E.t(77, m) || (m + ' dk önce') });
        });
        secenekler.push({
          deger: -1,
          etiket: ozelSecili ? (E.t(108) || 'Özel') + ' (' + (E.t(78, onceDk) || (onceDk + ' dk')) + ')…' : (E.t(108) || 'Özel') + '…',
          ozel: true
        });
        acilirMenu({
          dugme: durumDugme,
          secenekler: secenekler,
          secili: ozelSecili ? -1 : onceDk,
          secince: function (v) {
            E.ayarYaz('once_' + vi, v ? String(v) : '');
            degisti(!!v);
          },
          ozelPanel: {
            vi: vi,
            mevcut: onceDk,
            secili: ozelSecili,
            secince: function (dk) {
              E.ayarYaz('once_' + vi, String(dk));
              degisti(true);
            }
          }
        });
      }
    });
    s.govde.appendChild(el('div', { class: 'vakit-durum-satir' }, [durumEtiket, durumDugme]));

    var detay = el('div', { class: 'vakit-ayar-detay' });
    var gosterimRow = seciciSatir(E.t(65) || 'Gösterim');
    gosterimRow.satir.classList.add('ilk-alt-satir');
    gosterimRow.dugme.addEventListener('click', function () {
      if (!yuvaAcik()) return;
      acilirMenu({
        dugme: gosterimRow.dugme,
        minGenislik: 248,
        secenekler: GOSTERIM_SECENEK,
        secili: yuvaGosterim(vi, on),
        secince: function (v) {
          E.ayarYaz('gosterim_' + yuva(vi, on), v);
          degisti(false);
        }
      });
    });

    var sesRow = seciciSatir(E.t(66) || 'Ses');
    sesRow.dugme.addEventListener('click', function () {
      if (!yuvaAcik()) return;
      acilirMenu({
        dugme: sesRow.dugme,
        minGenislik: 256,
        secenekler: SES_SECENEK,
        secili: yuvaSes(vi, on),
        secince: function (v) {
          E.ayarYaz('ses_' + yuva(vi, on), v);
          degisti(v === 'alarm');
        }
      });
    });

    var sesDosyaRow = seciciSatir(E.t(67) || 'Ses dosyası');
    sesDosyaRow.dugme.addEventListener('click', function () {
      if (!yuvaAcik()) return;
      var ses = yuvaSes(vi, on);
      if (ses !== 'ses' && ses !== 'alarm') return;
      sesMenusu(sesDosyaRow.dugme, vi, on, ses === 'alarm', function () { vakitOzetleriCiz(); guncelle(); });
    });

    var alarmRow = seciciSatir(E.t(68) || 'Alarm süresi');
    alarmRow.dugme.addEventListener('click', function () {
      if (!yuvaAcik() || yuvaSes(vi, on) !== 'alarm') return;
      var secenekler = [];
      for (var m = ALARM_DK_EN_AZ; m <= ALARM_DK_EN_COK; m++) {
        secenekler.push({ deger: m, etiket: E.t(78, m) || (m + ' dk') });
      }
      acilirMenu({
        dugme: alarmRow.dugme,
        secenekler: secenekler,
        secili: yuvaAlarmDk(vi, on),
        secince: function (m) {
          E.ayarYaz('alarm_dk_' + yuva(vi, on), String(m));
          vakitOzetleriCiz();
          guncelle();
        }
      });
    });

    var tamEkranKutu = el('div', { class: 'kutu uyari', hidden: true }, [
      el('div', { text: E.t(71) || 'Tam ekran' }),
      el('button', { type: 'button', class: 'dugme kucuk ikincil', text: E.t(21) || 'Ayarlar',
        on: { click: function () { b.ayarEkraniAc('tamEkran'); } } })
    ]);

    detay.appendChild(gosterimRow.satir);
    detay.appendChild(sesRow.satir);
    detay.appendChild(sesDosyaRow.satir);
    detay.appendChild(alarmRow.satir);
    detay.appendChild(tamEkranKutu);
    s.govde.appendChild(detay);

    function guncelle() {
      var onceDk = on ? onceOku(E.ayar('once_' + vi, '')) : 0;
      var acik = !on ? E.ayar('uyari_' + vi, '') === '1' : onceDk > 0;
      durumEtiket.textContent = on ? (E.t(60) || 'Ön uyarı') : (E.t(61) || 'Vaktinde uyar');
      durumMetin.textContent = !on ? (acik ? (E.t(59) || 'Vaktinde') : (E.t(64) || 'Kapalı'))
        : (acik ? (E.t(77, onceDk) || (onceDk + ' dk önce')) : (E.t(64) || 'Kapalı'));
      durumDugme.classList.toggle('kapali-durum', !acik);
      durumDugme.classList.toggle('acik-durum', acik);
      durumDugme.setAttribute('aria-label', durumEtiket.textContent + ': ' + durumMetin.textContent);

      var g = yuvaGosterim(vi, on);
      var ses = yuvaSes(vi, on);
      gosterimRow.metin.textContent = GOSTERIM_AD[g];
      sesRow.metin.textContent = SES_AD[ses];

      detay.classList.toggle('pasif', !acik);
      detay.setAttribute('aria-disabled', String(!acik));
      var dugmeler = detay.querySelectorAll('button');
      for (var k = 0; k < dugmeler.length; k++) dugmeler[k].disabled = !acik;

      var sesSatirEtkin = ses === 'ses' || ses === 'alarm';
      var alarmSatirEtkin = ses === 'alarm';
      sesDosyaRow.metin.textContent = sesSatirEtkin ? b.sesAdi(yuvaSesUri(vi, on, alarmSatirEtkin), alarmSatirEtkin) : '—';
      sesDosyaRow.satir.classList.toggle('satir-pasif', acik && !sesSatirEtkin);
      sesDosyaRow.dugme.disabled = !acik || !sesSatirEtkin;

      alarmRow.metin.textContent = E.t(78, yuvaAlarmDk(vi, on)) || (yuvaAlarmDk(vi, on) + ' dk');
      alarmRow.satir.classList.toggle('satir-pasif', acik && !alarmSatirEtkin);
      alarmRow.dugme.disabled = !acik || !alarmSatirEtkin;

      tamEkranKutu.hidden = !(acik && g === 'tam' && !b.uyariDurumu().tamEkran);
    }
    guncelle();
  }

  // ------------------------------------------------------------------ Uyarı sesi seçici (açılır menü)
  function sesMenusu(dugme, vi, on, isAlarm, degisince) {
    var caliyor = null;
    var offSes = null, offEkle = null;
    var y = yuva(vi, on);
    var ayarAnahtari = (isAlarm ? 'alarm_uri_' : 'ses_uri_') + y;
    var kapandi = false;

    acilirMenu({
      dugme: dugme,
      minGenislik: 300,
      kapaninca: function () {
        kapandi = true;
        if (offSes) offSes();
        if (offEkle) offEkle();
        if (caliyor !== null) b.sesDurdur();
        caliyor = null;
      },
      icerikKur: function (menu, konumla) {
        var ekleDugme = el('button', { type: 'button', class: 'acilir-oge acilir-ekle', text: E.t(76) || '+ Ses ekle',
          on: { click: function () { b.sesDosyasiEkle(); } } });
        var kap = el('div', { class: 'acilir-ses-liste', role: 'radiogroup', 'aria-label': 'Uyarı sesi' });
        var satirlar = [];
        menu.appendChild(ekleDugme);
        menu.appendChild(el('div', { class: 'acilir-ayirici' }));
        menu.appendChild(kap);

        offSes = b.on('sesDinleme', function (d) {
          if (kapandi) return;
          if (d && d.uri === caliyor) { caliyor = null; ciz(); }
        });
        offEkle = b.on('sesEkleme', function (d) {
          if (kapandi || !d || d.iptal) return;
          if (!d.ok) { E.bildir(d.hata || 'Ses eklenemedi.', 4000); return; }
          E.ayarYaz(ayarAnahtari, d.uri);
          caliyor = d.uri;
          b.sesDinle(d.uri, isAlarm);
          if (degisince) degisince();
          yukle();
        });

        function satir(uri, ad, alt, silinebilir) {
          var btn = el('button', { type: 'button', role: 'radio', class: 'acilir-oge',
            on: { click: function () { tikla(uri); } } });
          var x = { uri: uri, ad: ad, alt: alt, d: btn, kap: null };
          if (silinebilir) {
            var silBtn = el('button', { type: 'button', class: 'acilir-sil', 'aria-label': ad + ' sesini sil',
              html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18"/></svg>',
              on: { click: function () {
                if (b.sesDosyasiSil(x.uri)) {
                  if (caliyor === x.uri) { caliyor = null; b.sesDurdur(); }
                  E.ayarlariTazele();
                  if (degisince) degisince();
                  yukle();
                  E.bildir('Ses silindi.');
                }
              } } });
            x.kap = el('div', { class: 'acilir-ses-satir-kap' }, [btn, silBtn]);
          }
          satirlar.push(x);
          return x.kap || btn;
        }
        function tikla(uri) {
          E.ayarYaz(ayarAnahtari, uri);
          if (caliyor === uri) {
            caliyor = null;
            b.sesDurdur();
          } else {
            caliyor = uri;
            b.sesDinle(uri, isAlarm);
          }
          if (degisince) degisince();
          ciz();
        }
        function ciz() {
          var secili = E.ayar(ayarAnahtari, '');
          satirlar.forEach(function (x) {
            var bu = x.uri === secili, calan = x.uri === caliyor;
            x.d.className = 'acilir-oge' + (bu ? ' secili' : '');
            x.d.setAttribute('aria-checked', String(bu));
            x.d.textContent = '';
            x.d.appendChild(el('span', { class: 'acilir-ses-simge' + (calan ? ' caliyor' : ''), 'aria-hidden': 'true', html: calan
              ? '<svg viewBox="0 0 24 24"><rect x="7" y="7" width="10" height="10" rx="2"/></svg>'
              : '<svg viewBox="0 0 24 24"><path d="M9 7l8 5-8 5z"/></svg>' }));
            x.d.appendChild(el('span', { class: 'acilir-metin' }, [
              el('span', { class: 'acilir-ad', text: x.ad }),
              x.alt ? el('span', { class: 'acilir-alt', text: x.alt }) : null
            ]));
            if (bu) x.d.appendChild(el('span', { class: 'isaret', text: '✓', 'aria-label': 'seçili' }));
          });
        }
        function yukle() {
          satirlar = [];
          kap.textContent = '';
          var varsayilan = satir('', E.t(75) || 'Varsayılan', '');
          kap.appendChild(varsayilan);
          var yukleniyor = el('div', { class: 'acilir-bos', text: '…' });
          kap.appendChild(yukleniyor);
          ciz();
          konumla();
          b.sesListesi(isAlarm, function (liste) {
            if (kapandi) return;
            yukleniyor.remove();
            satirlar[0].alt = liste.varsayilan || '';
            if (liste.ozel && liste.ozel.length) {
              kap.appendChild(el('div', { class: 'acilir-grup', text: E.t(108) || 'Özel' }));
              liste.ozel.forEach(function (x) { kap.appendChild(satir(x.uri, x.ad || (E.t(108) || 'Özel'), '', true)); });
            }
            (liste.gruplar || []).forEach(function (g) {
              if (!g.sesler || !g.sesler.length) return;
              kap.appendChild(el('div', { class: 'acilir-grup', text: g.ad }));
              g.sesler.forEach(function (x) { kap.appendChild(satir(x.uri, x.ad || '—')); });
            });
            ciz();
            konumla();
            var sec = kap.querySelector('.secili');
            if (sec && sec !== varsayilan && sec.scrollIntoView) sec.scrollIntoView({ block: 'nearest' });
          });
        }
        yukle();
      }
    });
  }

  var bekleyenUyari = false;
  /** Bir uyarı (uyari=true) ya da kalıcı bildirim açıldı: önce bildirim izni, sonra (uyarıysa) kesin alarm izni. */
  function izinAkisi(uyari) {
    var d = b.uyariDurumu();
    if (d.bildirim !== 'verildi') {
      bekleyenUyari = bekleyenUyari || uyari;
      b.bildirimIzniIste();
      return;
    }
    durumCiz();
    if (uyari && !d.kesin) kesinSor();
  }

  function kesinSor() {
    var d = b.uyariDurumu();
    if (d.kesin || kesinSoruldu) return;
    kesinSoruldu = true;
    var s = E.sayfa({ baslik: E.t(56) || 'Uyarılar' });
    s.govde.appendChild(el('div', { class: 'dugme-satiri' }, [
      el('button', { type: 'button', class: 'dugme', text: E.t(21) || 'Ayarlar', on: { click: function () {
        s.kapat(); b.ayarEkraniAc('kesin');
      } } }),
      el('button', { type: 'button', class: 'dugme ikincil', text: E.t(28) || 'Kapat', on: { click: function () { s.kapat(); } } })
    ]));
  }

  /** İzin / kısıt durum satırları: yalnız ilgili ayar açıkken görünür. */
  function durumCiz() {
    if (!r.izinKutu) return;
    var d = b.uyariDurumu(), uyari = uyariVar(), bildirim = uyari || kaliciAcik();
    function kutuKur(k, goster, metin, ekran) {
      k.textContent = '';
      k.hidden = !goster;
      if (!goster) return;
      k.appendChild(el('div', { text: metin }));
      k.appendChild(el('button', { type: 'button', class: 'dugme kucuk ikincil', text: E.t(21) || 'Ayarlar',
        on: { click: function () { b.ayarEkraniAc(ekran); } } }));
    }
    kutuKur(r.izinKutu, bildirim && d.bildirim !== 'verildi', E.t(69) || 'Bildirim', 'bildirim');
    kutuKur(r.kesinKutu, uyari && !d.kesin, E.t(74) || 'Alarm', 'kesin');
    r.pilSatir.hidden = !(uyari && d.pilKisitli);
    if (r.tamEkranKutu) kutuKur(r.tamEkranKutu, tamEkranVar() && !d.tamEkran, E.t(71) || 'Tam ekran', 'tamEkran');
  }

  function renkleriCiz() {
    var secili = E.ayar('renk', 'yesil');
    var koyu = document.documentElement.getAttribute('data-theme') === 'dark';
    var ozel = E.ozelRenkler();
    r.renkler.textContent = '';
    function dugme(anahtar, ad, renk, etiket) {
      var bu = anahtar === secili;
      var d = el('button', { type: 'button', role: 'radio', 'aria-checked': String(bu), 'aria-label': etiket || ad,
        title: ad, class: 'renk' + (bu ? ' secili' : ''), on: { click: function () {
          E.ayarYaz('renk', anahtar);
          E.temaUygula();
        } } });
      d.style.setProperty('--renk', renk);
      r.renkler.appendChild(el('div', { class: 'renk-kap' }, [d, el('span', { text: ad })]));
    }
    E.RENKLER.forEach(function (c, idx) { dugme(c[0], E.t(99 + idx) || c[1], koyu ? c[3] : c[2]); });
    ozel.forEach(function (h, i) {
      var p = E.palet(h);
      var oa = (E.t(108) || 'Özel') + ' ' + (i + 1);
      dugme(h, oa, koyu ? p[1] : p[0], oa + ' (' + h + ')');
    });
    if (ozel.length < E.OZEL_EN_COK) {
      r.renkler.appendChild(el('div', { class: 'renk-kap' }, [
        el('button', { type: 'button', class: 'renk ekle', 'aria-label': 'Renk ekle', title: 'Renk ekle',
          html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 6v12M6 12h12"/></svg>',
          on: { click: renkEkle } }),
        el('span', { text: (E.t(97)||'Ekle') })
      ]));
    }
    // Seçili renk kullanıcının eklediği bir renkse: görünür "sil" düğmesi.
    r.renkSil.hidden = ozel.indexOf(secili) < 0;
  }

  function renkEkle() {
    var p = E.palet();
    E.renkSecici({ baslangic: document.documentElement.getAttribute('data-theme') === 'dark' ? p[1] : p[0],
      secince: function (hex) {
        var l = E.ozelRenkler();
        if (l.indexOf(hex) < 0) l.push(hex);
        E.ozelRenklerYaz(l.slice(-E.OZEL_EN_COK));
        E.ayarYaz('renk', hex);
        E.temaUygula();
      } });
  }

  function renkSil() {
    var secili = E.ayar('renk', 'yesil');
    var l = E.ozelRenkler(), i = l.indexOf(secili);
    if (i < 0) return;
    l.splice(i, 1);
    E.ozelRenklerYaz(l);
    E.ayarYaz('renk', 'yesil');
    E.temaUygula();
  }

  function konumdan() {
    r.konumDurum.hidden = false;
    r.konumDurum.className = 'kutu bilgi';
    r.konumDurum.textContent = E.t(92) || 'Konum alınıyor…';
    r.konumDugme.disabled = true;
    E.konumdanBul(function (k) {
      r.konumDugme.disabled = false;
      var s = E.konumSonucu(k);
      if (s) {
        E.ilceSec(s.ilce);
        r.konumDurum.textContent = s.mesaj;
        return;
      }
      r.konumDurum.className = 'kutu uyari';
      r.konumDurum.textContent = E.konumMesaji(k);
    }, function () { r.konumDurum.textContent = E.t(92) || 'Konum alınıyor…'; });
  }

  // ------------------------------------------------------------------ Konuma göre kullanım
  var bekleyenIzin = null; // 'on' | 'arka'

  function takipDegisti(acik) {
    if (!acik) {
      bekleyenIzin = null;
      E.ayarYaz('konum_takip', '');
      takipCiz();
      E.emit('konumTakip');
      return;
    }
    r.takipGirdi.checked = false;
    var basladi = false;
    var s = E.sayfa({ baslik: E.t(95) || 'Konuma göre kullan' });
    s.govde.appendChild(el('p', { text: E.t(112) || 'İnternete bağlanmaz; veri cihazda kalır.' }));
    s.govde.appendChild(el('div', { class: 'dugme-satiri' }, [
      el('button', { type: 'button', class: 'dugme', text: E.t(109) || 'Kaydet', on: { click: function () {
        basladi = true; s.kapat(); onPlanIzni();
      } } }),
      el('button', { type: 'button', class: 'dugme ikincil', text: E.t(28) || 'Kapat', on: { click: function () { s.kapat(); } } })
    ]));
    return basladi;
  }

  function onPlanIzni() {
    var d = b.konumTakipDurumu();
    if (d.onPlan) { arkaPlanIzni(d); return; }
    bekleyenIzin = 'on';
    b.konumIzniIste('on');
  }

  function konumIzniSonucu(k) {
    var tur = bekleyenIzin;
    if (!tur || !k || k.tur !== tur) return;
    bekleyenIzin = null;
    if (tur === 'on') {
      if (!k.durum.onPlan) {
        // Anahtar kapalı kalır; kapalıyken altında sabit yazı olmasın diye kısa bildirim.
        E.bildir('Konum izni verilmedi; konuma göre kullanım kapalı.', 4000);
        takipCiz();
        return;
      }
      arkaPlanIzni(k.durum);
      return;
    }
    takipEtkin();
  }

  /**
   * Arka plan izni: Android 11+'da ön plan izninin hemen ardından, ek uygulama sayfası olmadan sistemin konum
   * ekranı açılır (açıklama ilk sayfada yapıldı). Android 10'da arka plan ilk pencerede birlikte istendi; reddedilirse
   * yeniden sorulmaz. Reddedilirse özellik ön plan izniyle açık kalır (durum satırında "Her zaman izin ver ›").
   */
  function arkaPlanIzni(d) {
    if (d.arkaPlan || !d.arkaPlanAyri || !d.ayarSayfasi) { takipEtkin(); return; }
    bekleyenIzin = 'arka';
    b.konumIzniIste('arka');
  }

  /** İzin akışı bitti (ön plan izni var): özelliği aç ve konumu hemen uygula (histerezis yok). */
  function takipEtkin() {
    E.ayarYaz('konum_takip', '1');
    takipCiz();
    b.konumTakipGuncelle(true);
  }

  function saatYaz(ms) {
    if (!ms) return '';
    var bugun = E.bugun(), t = E.saatMs(ms);
    var gun = E.gunMs(ms);
    return gun === bugun ? 'bugün ' + t : E.miladiKisa(gun) + ' ' + t;
  }

  /** Durum satırı: açıkken tek satır; izin geri alındıysa / arka plan yoksa ne olduğunu söyler. */
  function takipCiz() {
    if (!r.takipDurum) return;
    var d = b.konumTakipDurumu();
    var acik = d.acik && E.takipAcik();
    r.takipGirdi.checked = acik;
    r.takipDurum.textContent = '';
    r.takipDurum.className = 'takip-durum';
    if (!acik) { r.takipDurum.hidden = true; return; }
    r.takipDurum.hidden = false;
    var metin, dugme = null;
    if (!d.onPlan) {
      r.takipDurum.classList.add('uyari');
      metin = 'Konum izni geri alınmış; ilçe güncellenmiyor.';
      dugme = ['İzin ver ›', function () { bekleyenIzin = 'on'; b.konumIzniIste('on'); }];
    } else if (!d.servis) {
      r.takipDurum.classList.add('uyari');
      metin = 'Cihazın konum servisi kapalı; ilçe güncellenmiyor.';
      dugme = ['Konumu aç ›', function () { b.ayarEkraniAc('konum'); }];
    } else if (!d.arkaPlan) {
      metin = 'Yalnız uygulama açılınca güncellenir.';
      dugme = ['Her zaman izin ver ›', function () { bekleyenIzin = 'arka'; b.konumIzniIste('arka'); }];
    } else {
      metin = '';
    }
    if (d.son) metin += (metin ? ' ' : '') + 'Son kontrol: ' + saatYaz(d.son);
    if (!metin) { r.takipDurum.hidden = true; return; }
    r.takipDurum.appendChild(el('span', { text: metin }));
    if (dugme) r.takipDurum.appendChild(el('button', { type: 'button', class: 'baglanti', text: dugme[0],
      on: { click: dugme[1] } }));
  }

  function yenile() {
    takipCiz();
    var i = E.ilce();
    r.ilce.textContent = E.ilceAdi(i);
  }

  E.modul({
    id: 'ayarlar',
    baslik: E.t(21) || 'Ayarlar',
    ikon: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h10M18 7h2M4 17h4M12 17h8"/><circle cx="16" cy="7" r="2.2"/><circle cx="10" cy="17" r="2.2"/></svg>',
    olustur: olustur,
    goster: yenile,
    gizle: function () {}
  });
})();
