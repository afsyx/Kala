/* moduller/imsakiye.js — Aylık takvim ve Ramazan imsakiyesi. */
(function () {
  'use strict';
  var b = window.bridge, E = window.Ezan, el = E.el;

  var r = {};
  var mod = 'ay';        // 'ay' | 'ramazan'
  var yil, ay;           // ay görünümü
  var ramazan = null;    // {baslangic, bitis, hicriYil, yaklasik}
  var cizilen = null;    // en son çizilen görünüm anahtarı (gereksiz yeniden çizimi önler)
  var bugunKaydir = false;

  function olustur(kok) {
    r.kok = kok;
    r.baslik = el('h1', { class: 'ekran-baslik' });
    r.alt = el('div', { class: 'ekran-alt' });
    r.hilal = el('span', { class: 'ramazan-hilal', hidden: true,
      html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15.5 4.5a7.5 7.5 0 1 0 4 13.6A6 6 0 1 1 15.5 4.5z"/></svg>' });
    r.onceki = el('button', { type: 'button', class: 'simge-dugme', 'aria-label': (E.t(117)||'Önceki ay'),
      html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 6l-6 6 6 6"/></svg>',
      on: { click: function () { ayDegistir(-1); } } });
    r.sonraki = el('button', { type: 'button', class: 'simge-dugme', 'aria-label': (E.t(118)||'Sonraki ay'),
      html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M9 6l6 6-6 6"/></svg>',
      on: { click: function () { ayDegistir(1); } } });
    r.ayAdi = el('div', { class: 'ay-adi', 'aria-live': 'polite' });
    r.bugunDugme = el('button', { type: 'button', class: 'dugme ikincil kucuk', text: E.t(33) || 'Bugün',
      on: { click: bugune } });
    r.ayCubuk = el('div', { class: 'arac-cubugu kart' }, [
      el('div', { class: 'ay-gezgin' }, [r.onceki, r.ayAdi, r.sonraki]),
      el('div', { class: 'arac-sag' }, [r.bugunDugme])
    ]);
    r.ramazanBant = el('div', { class: 'ramazan-bant kart', hidden: true });
    r.ramazanAralik = el('span', { class: 'ramazan-aralik' });
    r.ramazanGun = el('span', { class: 'ramazan-gun-rozet' });
    r.ramazanBant.appendChild(r.ramazanAralik);
    r.ramazanBant.appendChild(r.ramazanGun);
    r.tablo = el('table', { class: 'imsakiye' });
    r.not = el('p', { class: 'dipnot', hidden: true });

    // Alt çubukta sekmesi yok: başlıkta ana ekrana dönüş düğmesi (Geri tuşuyla aynı).
    kok.appendChild(el('header', { class: 'ust ust-sade ust-geri' }, [
      el('button', { type: 'button', class: 'simge-dugme geri-dugme', 'aria-label': 'Ana ekrana dön',
        html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M15 6l-6 6 6 6"/></svg>',
        on: { click: function () { E.anaSekme(); } } }),
      el('div', { class: 'ust-metin' }, [
        el('div', { class: 'ust-baslik-satir' }, [r.hilal, r.baslik]),
        r.alt
      ])
    ]));
    kok.appendChild(r.ayCubuk);
    kok.appendChild(r.ramazanBant);
    kok.appendChild(el('div', { class: 'tablo-kap kart' }, [r.tablo]));
    kok.appendChild(r.not);

    var t = E.tarih(E.bugun());
    yil = t.y; ay = t.m;
    E.on('ilce', function () { cizilen = null; });
    E.on('veri', function () { cizilen = null; });
  }

  function ayDegistir(n) {
    ay += n;
    if (ay < 1) { ay = 12; yil--; }
    if (ay > 12) { ay = 1; yil++; }
    ciz();
    r.kok.scrollTop = 0;
  }

  function bugune() {
    mod = 'ay';
    var t = E.tarih(E.bugun());
    yil = t.y; ay = t.m;
    bugunKaydir = true;
    ciz();
  }

  function ramazanaGec() {
    ramazan = b.ramazan(b.simdi());
    if (!ramazan) return;
    mod = 'ramazan';
    bugunKaydir = true;
    ciz();
    r.kok.scrollTop = 0;
  }

  function aralik() {
    if (mod === 'ramazan') return [ramazan.baslangic, ramazan.bitis];
    var son = new Date(Date.UTC(yil, ay, 0)).getUTCDate();
    return [E.tarihStr(yil, ay, 1), E.tarihStr(yil, ay, son)];
  }

  function th(metin, alt, cls) {
    return el('th', { scope: 'col', class: cls || null }, [metin, alt ? el('small', { text: alt }) : null]);
  }

  function ciz() {
    var ilce = E.ilce();
    var ram = mod === 'ramazan' && !!ramazan;
    var anahtar = [mod, yil, ay, ilce && ilce.id, E.bugun()].join('|');
    r.kok.classList.toggle('ramazan-tema', ram);
    document.body.classList.toggle('ramazan-tema', ram);
    r.hilal.hidden = !ram;
    r.baslik.textContent = ram ? (E.t(23) || 'İmsakiye') : (E.t(22) || 'Aylık takvim');
    r.alt.textContent = (ram ? ramazan.hicriYil + ' · ' : '') + E.ilceAdi(ilce);
    r.ayCubuk.hidden = ram;
    r.ramazanBant.hidden = !ram;
    var a = aralik();
    if (ram) {
      r.ramazanAralik.textContent = E.miladiKisa(a[0]) + ' – ' + E.miladiKisa(a[1]);
    } else {
      r.ayAdi.textContent = E.ayAdi(yil, ay);
      var bt = E.tarih(E.bugun());
      r.bugunDugme.classList.toggle('aktif-ay', bt.y === yil && bt.m === ay);
    }

    if (anahtar === cizilen && !bugunKaydir) return;
    cizilen = anahtar;
    r.tablo.textContent = '';
    if (!ilce) { r.not.hidden = false; r.not.textContent = E.t(31) || 'İlçe seçilmedi'; return; }
    var g = b.gunler(ilce.id, a[0], a[1]);
    if (!g.ok) { r.not.hidden = false; r.not.textContent = g.hata || E.t(31) || 'İlçe seçilmedi'; return; }

    if (ram) r.ramazanGun.textContent = g.gunler.length + ' ' + (E.t(34) || 'Gün');
    r.tablo.className = 'imsakiye' + (ram ? ' ramazan' : '');
    r.tablo.appendChild(el('thead', null, [el('tr', null, [
      th(ram ? (E.t(34) || 'Gün') : (E.t(35) || 'Tarih'), null, 'gun'),
      th(E.VAKITLER[0], ram ? (E.t(36) || 'sahur') : null, ram ? 'vurgu' : null), th(E.VAKITLER[1]), th(E.VAKITLER[2]), th(E.VAKITLER[3]),
      th(E.VAKITLER[4], ram ? (E.t(37) || 'iftar') : null, ram ? 'vurgu' : null), th(E.VAKITLER[5])
    ])]));
    var tb = el('tbody');
    var bugun = E.bugun(), bugunSatir = null;
    g.gunler.forEach(function (gun) {
      var t = E.tarih(gun.tarih);
      var h = gun.hicri;
      var gk = E.gunKisa(gun.tarih);
      var ust = ram ? (h ? h.gun + '.' : '') : t.d + ' ' + gk;
      var alt = ram ? t.d + ' ' + E.ayKisa(t.y, t.m) + ' ' + gk
        : (h ? (h.gun === 1 ? '1 ' + (E.t(6 + h.ay) || h.ayAdi) : String(h.gun)) : '');
      var tr = el('tr', { class: (gun.tarih === bugun ? 'bugun' : '') + (t.hg === 5 ? ' cuma' : '') }, [
        el('th', { scope: 'row', class: 'gun' }, [el('span', { text: ust }), el('small', { text: alt })])
      ]);
      for (var i = 0; i < 6; i++) {
        var v = gun.vakitler ? gun.vakitler[i] : '--:--';
        tr.appendChild(el('td', { class: ram && (i === 0 || i === 4) ? 'vurgu' : null,
          text: v }));
      }
      if (gun.tarih === bugun) bugunSatir = tr;
      tb.appendChild(tr);
    });
    r.tablo.appendChild(tb);

    r.not.hidden = true;

    if (bugunKaydir && bugunSatir) {
      var satir = bugunSatir;
      requestAnimationFrame(function () {
        var kap = r.kok.getBoundingClientRect(), s = satir.getBoundingClientRect();
        r.kok.scrollTop += (s.top - kap.top) - (kap.height / 2 - s.height / 2);
      });
    }
    bugunKaydir = false;
  }

  E.modul({
    id: 'imsakiye',
    baslik: E.t(22) || 'Aylık takvim',
    gezinmede: false,
    ikon: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3.5" y="5" width="17" height="15" rx="2"/><path d="M3.5 10h17M8 3v4M16 3v4M8 14h2M14 14h2M8 17h2"/></svg>',
    olustur: olustur,
    /** arg: 'ramazan' (Ramazan İmsakiyesi düğmesi) | 'ay' (Aylık takvim bağlantısı) */
    goster: function (ilk, arg) {
      if (arg === 'ramazan') { ramazanaGec(); return; }
      if (arg === 'ay' || ilk || cizilen === null) {
        mod = 'ay';
        var t = E.tarih(E.bugun());
        yil = t.y; ay = t.m;
        bugunKaydir = true;
      }
      ciz();
    },
    gizle: function () {
      r.kok.classList.remove('ramazan-tema');
      document.body.classList.remove('ramazan-tema');
    },
    geri: function () { return false; }
  });
})();
