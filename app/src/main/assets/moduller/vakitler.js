/* moduller/vakitler.js — Ana ekran. */
(function () {
  'use strict';
  var b = window.bridge, E = window.Ezan, el = E.el;

  var r = {};          // öğe referansları
  var d = null;        // son durum
  var zaman = null;    // geri sayım zamanlayıcısı
  var gorunur = false;

  function olustur(kok) {
    r.ilceAd = el('span', { class: 'ilce-ad' });
    r.ilceIl = el('span', { class: 'ilce-il' });
    // Konuma göre kullanım açıkken il adının yanında küçük konum işareti (ilçenin kendiliğinden değişebileceği belli olsun).
    r.takip = el('span', { class: 'takip-isaret', hidden: true }, [
      el('span', { html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 21s-6.5-5.6-6.5-11a6.5 6.5 0 0 1 13 0c0 5.4-6.5 11-6.5 11z"/><circle cx="12" cy="10" r="2.3"/></svg>' }),
      el('span', { text: E.t(90) || 'Konumdan bul' })
    ]);
    r.miladi = el('div', { class: 'miladi' });
    r.hicri = el('div', { class: 'hicri' });
    r.hata = el('div', { class: 'kutu hata', hidden: true });
    r.etiket = el('div', { class: 'sayac-etiket' });
    r.sayac = el('div', { class: 'sayac-deger', 'aria-live': 'off' });
    r.hedef = el('div', { class: 'sayac-alt' });
    r.liste = el('ol', { class: 'vakit-listesi kart' });
    // Şimdiki vakit vurgusu tek bir katmandır: vakit değişince bir satırdan ötekine akar (yalnız transform).
    r.vurgu = el('li', { class: 'vakit-vurgu gizli', 'aria-hidden': 'true', role: 'presentation' });
    r.liste.appendChild(r.vurgu);
    r.satirlar = E.VAKITLER.map(function (ad, i) {
      // "şimdi" / "sıradaki" yalnız ekran okuyucu için (görsel vurgu satırın kendisinde).
      var s = { li: el('li', { 'data-i': String(i) }), etiket: el('span', { class: 'sr' }),
        saat: el('span', { class: 'saat' }) };
      s.li.appendChild(el('span', { class: 'ad', text: ad }));
      s.li.appendChild(s.etiket);
      s.li.appendChild(s.saat);
      r.liste.appendChild(s.li);
      return s;
    });

    // Uyarlanır aralık: öğeler bir esnek sütunda; aralarındaki boşluklar (.ara) ve vakit satırları ekranın
    // serbest yüksekliğini paylaşır (kısa ekranda sıkı, uzun ekranda dengeli; sınırlı). Sığmazsa sütun kayar.
    var duzen = el('div', { class: 'vakit-duzen' });
    kok.appendChild(duzen);
    kok = duzen;
    function ara(ek) { kok.appendChild(el('div', { class: 'ara' + (ek ? ' ' + ek : ''), 'aria-hidden': 'true' })); }
    ara('ust');
    kok.appendChild(el('header', { class: 'ust' }, [
      el('button', { type: 'button', class: 'ilce-dugme', 'aria-label': (E.t(94)||'İlçe değiştir'),
        on: { click: function () { E.ilceSecici(); } } }, [
        el('span', { class: 'ilce-metin' }, [r.ilceAd, el('span', { class: 'ilce-alt' }, [r.ilceIl, r.takip])]),
        el('span', { class: 'ilce-ok', html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10l5 5 5-5"/></svg>' })
      ]),
      el('div', { class: 'tarihler' }, [r.miladi, r.hicri])
    ]));
    kok.appendChild(r.hata);
    ara();
    kok.appendChild(el('section', { class: 'sayac kart', 'aria-label': E.t(120) || 'Sıradaki' },
      [r.etiket, r.sayac, r.hedef]));
    ara();
    kok.appendChild(r.liste);
    ara('son');
    // Aylık takvim bağlantısı her zaman görünür; Ramazan'da (ve başına 7 gün kala) hemen sağında dikkat çekici,
    // farklı temalı Ramazan İmsakiyesi düğmesi yer alır.
    r.takvim = el('button', { type: 'button', class: 'takvim-baglanti', on: { click: function () { E.sekmeAc('imsakiye', 'ay'); } } }, [
      el('span', { html: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3.5" y="5" width="17" height="15" rx="2"/><path d="M3.5 10h17M8 3v4M16 3v4"/></svg>' }),
      el('span', { text: E.t(22) || 'Aylık takvim' })
    ]);
    r.imsakiye = el('button', { type: 'button', class: 'ramazan-dugme', hidden: true,
      on: { click: function () { E.sekmeAc('imsakiye', 'ramazan'); } } }, [
      el('span', { html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15.5 4.5a7.5 7.5 0 1 0 4 13.6A6 6 0 1 1 15.5 4.5z"/></svg>' }),
      el('span', { text: E.t(23) || 'İmsakiye' })
    ]);
    kok.appendChild(el('div', { class: 'alt-eylemler' }, [r.takvim, r.imsakiye]));
    ara('alt');

    E.on('ilce', yenile);
    E.on('veri', yenile);
    E.on('konumTakip', function () { r.takip.hidden = !E.takipAcik(); });
    E.on('resume', function () { if (gorunur) yenile(); });
    window.addEventListener('resize', function () { if (gorunur) vurguYerlestir(false); });
  }

  // ---------------------------------------------------------------- Hareket
  var vurguSatir = -1;
  /** Vurgu katmanını aktif satırın üstüne koyar; akarak (vakit değişince) ya da anında. */
  function vurguYerlestir(ak) {
    var i = -1;
    r.satirlar.forEach(function (s, j) { if (s.li.classList.contains('aktif')) i = j; });
    if (i < 0 || !r.satirlar[i].li.offsetHeight) {
      r.vurgu.classList.add('gizli');
      vurguSatir = -1;
      return;
    }
    var li = r.satirlar[i].li;
    var aninda = !ak || vurguSatir < 0 || !E.hareket();
    if (aninda) r.vurgu.classList.add('aninda');
    r.vurgu.style.height = li.offsetHeight + 'px';
    r.vurgu.style.transform = 'translateY(' + li.offsetTop + 'px)';
    r.vurgu.classList.remove('gizli');
    if (aninda) {
      void r.vurgu.offsetWidth;
      r.vurgu.classList.remove('aninda');
    }
    vurguSatir = i;
  }

  /**
   * Geri sayımı yazar. Hareket açıksa yalnız değişen haneler yuvarlanır: eski rakam aşağı kayıp solar, yenisi
   * yukarıdan gelir (saniyede 1–2 hane; yalnız transform/opacity). Ekran okuyucu için metin aria-label'da.
   */
  var sayacMetni = '';
  function sayacYaz(metin, yuvarla) {
    if (metin === sayacMetni) return;
    var eski = sayacMetni;
    sayacMetni = metin;
    r.sayac.setAttribute('aria-label', metin);
    if (!yuvarla || !E.hareket() || eski.length !== metin.length) {
      r.sayac.textContent = '';
      r.haneler = [];
      for (var i = 0; i < metin.length; i++) {
        var h = el('span', { class: metin[i] === ':' ? 'hane ayrac' : 'hane', 'aria-hidden': 'true' },
          [el('span', { class: 'rakam', text: metin[i] })]);
        r.haneler.push(h);
        r.sayac.appendChild(h);
      }
      return;
    }
    for (var j = 0; j < metin.length; j++) {
      if (metin[j] === eski[j]) continue;
      var hane = r.haneler[j];
      // Önceki yuvarlanmadan kalan çıkışlar varsa hemen at (hızlı ardışık değişim).
      Array.prototype.slice.call(hane.querySelectorAll('.cikis')).forEach(function (x) { x.remove(); });
      var giden = hane.lastChild;
      if (giden) {
        giden.className = 'rakam cikis';
        E.animasyonSonu(giden, 400, (function (g) { return function () { g.remove(); }; })(giden));
      }
      hane.appendChild(el('span', { class: 'rakam giris', text: metin[j] }));
    }
  }

  function durdur() {
    if (zaman) { clearTimeout(zaman); zaman = null; }
  }

  /** Ramazan içinde ya da başına 7 gün kala (çekirdek ramazan().buton): Aylık takvim'in sağında İmsakiye düğmesi. */
  function ramazanDugmesi() {
    var ram = b.ramazan(b.simdi());
    r.imsakiye.hidden = !(ram && ram.buton);
  }

  /** Durumu çekirdekten yeniden alır ve hemen çizer (eski değer bir kare bile görünmez). */
  function yenile() {
    durdur();
    var ilce = E.ilce();
    ramazanDugmesi();
    if (!ilce) { d = null; ciz(); return; }
    d = b.durum(ilce.id, b.simdi());
    ciz();
    if (d && d.ok && gorunur) tik();
  }

  function tik() {
    zaman = null;
    var kalan = d.hedef - b.simdi();
    if (kalan <= 0) { yenile(); return; }
    sayacYaz(E.sure(kalan), true);
    // Bir sonraki saniye sınırına hizala (gösterilen saniye yukarı yuvarlanır).
    var bekle = kalan % 1000;
    zaman = setTimeout(tik, (bekle < 20 ? bekle + 1000 : bekle) + 5);
  }

  function ciz() {
    var ilce = E.ilce();
    r.ilceAd.textContent = ilce ? ilce.ad : (E.t(31) || 'İlçe seçilmedi');
    r.ilceIl.textContent = ilce ? ilce.il : (E.t(32) || 'Dokunun ve seçin');
    r.takip.hidden = !E.takipAcik();
    if (!d || !d.ok) {
      r.hata.hidden = !ilce;
      r.hata.textContent = d && d.hata ? d.hata + ' Başka bir ilçe seçin.' : '';
      r.etiket.textContent = '';
      sayacYaz('--:--:--', false);
      r.hedef.textContent = '';
      r.miladi.textContent = E.miladiUzun(E.bugun());
      r.hicri.textContent = '';
      r.satirlar.forEach(function (s) { s.saat.textContent = '--:--'; s.li.className = ''; s.etiket.textContent = ''; });
      vurguYerlestir(false);
      return;
    }
    r.hata.hidden = true;
    r.miladi.textContent = E.miladiUzun(d.tarih);
    r.hicri.textContent = d.hicri ? E.hicriYaz(d.hicri) + (d.hicri.yaklasik ? ' (yaklaşık)' : '') : '';

    var yarin = d.siradakiGun !== d.tarih;
    r.etiket.textContent = E.t(6, E.VAKITLER[d.siradaki]) || E.VAKITLER[d.siradaki];
    sayacYaz(E.sure(d.hedef - b.simdi()), true);
    r.hedef.textContent = (yarin ? (E.t(25) || 'Yarın ') : '') + E.VAKITLER[d.siradaki] + ' ' + E.saatMs(d.hedef);

    r.satirlar.forEach(function (s, i) {
      var aktif = d.aktif === i && d.aktifGun === d.tarih;
      var sirada = d.siradaki === i && !yarin;
      s.saat.textContent = d.vakitler[i];
      s.li.className = (aktif ? 'aktif' : '') + (sirada ? ' siradaki' : '');
      s.etiket.textContent = aktif ? (E.t(119)||'şimdi') : sirada ? (E.t(120)||'sıradaki') : '';
    });
    vurguYerlestir(true);
  }

  E.modul({
    id: 'vakitler',
    baslik: E.t(19) || 'Vakitler',
    ikon: '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="8.5"/><path d="M12 7v5l3.5 2"/></svg>',
    olustur: olustur,
    goster: function () { gorunur = true; yenile(); },
    gizle: function () { gorunur = false; durdur(); ramazanDugmesi(); }
  });
})();
