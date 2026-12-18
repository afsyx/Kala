/*
 * uygulama.js — kabuk: alt gezinme, sekme yaşam döngüsü, Geri hiyerarşisi, ilk açılış.
 * Modüller moduller.js'teki listeden gelir; burada modül adı geçmez (ilk modül "ana sekme"dir).
 */
(function () {
  'use strict';
  var b = window.bridge, E = window.Ezan, el = E.el;

  E.temaUygula();

  var ekranlar = document.getElementById('ekranlar');
  var sekmeler = document.getElementById('sekmeler');
  var kayit = {};
  var sira = [];

  window.EZAN_MODULLER.forEach(function (id) {
    var m = E._moduller[id];
    if (!m) { console.error('Modül kaydı yok: ' + id); return; }
    var kok = el('section', { class: 'ekran-kok', id: 'ekran-' + id, role: 'tabpanel', 'aria-label': m.baslik,
      hidden: true });
    var dugme = el('button', { type: 'button', class: 'sekme', role: 'tab', 'aria-selected': 'false',
      'aria-controls': 'ekran-' + id, on: { click: function () { sekmeAc(id); } } }, [
      el('span', { class: 'sekme-simge', html: m.ikon }),
      el('span', { class: 'sekme-ad', text: m.baslik })
    ]);
    ekranlar.appendChild(kok);
    // gezinmede:false → alt çubukta düğmesi olmaz (ör. İmsakiye: ana ekrandan açılır, Geri ana ekrana döner).
    if (m.gezinmede !== false) sekmeler.appendChild(dugme);
    kayit[id] = { m: m, kok: kok, dugme: dugme, olusturuldu: false };
    sira.push(id);
  });

  // Yüzen alt çubuk optik katmanları:
  //   .sekmeler-cam (z:0) → çubuğun kendi berrak mercek gövdesi (ekranı kırar, .sekmeler'i backdrop-root yapmaz)
  //   .sekme        (z:1) → ikon + metinler
  //   .sekme-gosterge (z:2) → ikon ve metinlerin ÜSTÜNDE duran şeffaf sıvı cam kapsül (durgun halde bükme yok,
  //                           basılı/sürüklenirken/kayarken gerçek su damlası merceği devreye girer)
  var cubukCam = el('span', { class: 'sekmeler-cam', 'aria-hidden': 'true' });
  sekmeler.insertBefore(cubukCam, sekmeler.firstChild);
  var gosterge = el('span', { class: 'sekme-gosterge', 'aria-hidden': 'true' });
  sekmeler.appendChild(gosterge);

  var cubukDamla = E.damlaKapsul(sekmeler, {
    gosterge: gosterge,
    px: 1, py: 4,
    dugmeler: function () {
      return Array.prototype.filter.call(sekmeler.children, function (c) { return c.classList.contains('sekme'); });
    },
    aktifDugme: function () {
      var k = aktif && kayit[aktif];
      return k && k.dugme.parentNode === sekmeler ? k.dugme : null;
    },
    sec: function (d) {
      Object.keys(kayit).forEach(function (k) { if (kayit[k].dugme === d && k !== aktif) sekmeAc(k); });
    },
    sonra: function (sr, hr) { E.camKur(sr.width, sr.height, hr.width - 2, hr.height - 8); }
  });
  function gostergeYerlestir(kaydir) { cubukDamla.yerlestir(kaydir); }
  sekmeler.addEventListener('transitionend', function (e) { if (e.target === sekmeler) gostergeYerlestir(true); });

  var aktif = null;
  /** Ekran giriş/çıkış animasyon sınıflarını temizler. */
  function animTemizle(kok) {
    kok.classList.remove('giris-sag', 'giris-sol', 'cikis-sag', 'cikis-sol', 'giris-ilk');
  }
  /** Modülü açar; arg modülün goster(ilk, arg) çağrısına geçer (ör. İmsakiye'yi Ramazan görünümünde açmak). */
  function sekmeAc(id, arg) {
    var k = kayit[id];
    if (!k) return;
    if (aktif === id) {
      if (arg !== undefined && k.m.goster) k.m.goster(false, arg);
      else k.kok.scrollTo({ top: 0, behavior: E.hareket() ? 'smooth' : 'auto' });
      return;
    }
    var hareket = E.hareket(), ileri = true;
    if (aktif) {
      var o = kayit[aktif];
      ileri = sira.indexOf(id) > sira.indexOf(aktif);
      animTemizle(o.kok);
      if (hareket) {
        // Eski ekran yönlü kayarak solar, sonra gizlenir (bu arada dokunmaya kapalı).
        var eski = o.kok;
        eski.classList.add(ileri ? 'cikis-sol' : 'cikis-sag');
        E.animasyonSonu(eski, 260, function () {
          if (kayit[aktif] && kayit[aktif].kok === eski) return; // bu arada geri dönüldü
          eski.hidden = true;
          animTemizle(eski);
        });
      } else {
        o.kok.hidden = true;
      }
      o.dugme.setAttribute('aria-selected', 'false');
      o.dugme.classList.remove('secili');
      if (o.m.gizle) o.m.gizle();
    }
    var ilkAcilis = aktif === null;
    aktif = id;
    var ilk = !k.olusturuldu;
    if (ilk) { k.m.olustur(k.kok); k.olusturuldu = true; }
    animTemizle(k.kok);
    k.kok.hidden = false;
    if (hareket) {
      void k.kok.offsetWidth; // animasyon yeniden başlasın
      k.kok.classList.add(ilkAcilis ? 'giris-ilk' : ileri ? 'giris-sag' : 'giris-sol');
      // Kök ve sıralı belirişteki çocukların hepsi bitince (en uzunu ~0,5 sn) sınıfı kaldır.
      setTimeout(function () { if (aktif === id) animTemizle(k.kok); }, 650);
    }
    k.dugme.setAttribute('aria-selected', 'true');
    k.dugme.classList.add('secili');
    if (k.m.goster) k.m.goster(ilk, arg);
    document.body.setAttribute('data-ekran', id);
    gostergeYerlestir(!ilkAcilis);
  }
  E.sekmeAc = sekmeAc;
  /** Açık ekranın öğelerini yeniden sırayla belirtir (ilk açılışta karşılama kapanınca). */
  function ekranBelir() {
    var k = aktif && kayit[aktif];
    if (!k) return;
    animTemizle(k.kok);
    void k.kok.offsetWidth;
    k.kok.classList.add('giris-ilk');
    setTimeout(function () { if (kayit[aktif] === k) animTemizle(k.kok); }, 650);
  }
  /** Ana sekmeye (listedeki ilk modül) döner. */
  E.anaSekme = function () { sekmeAc(sira[0]); };

  // Geri hiyerarşisi (en altta): açık alt sayfa/diyalog kendi işleyicisiyle önce kapanır (LIFO);
  // sonra modülün alt görünümü → ana sekme → (ana sekmede) false: yerel kabuk uygulamayı arka plana alır.
  b.onBack(function () {
    var k = kayit[aktif];
    if (k && k.m.geri && k.m.geri()) return true;
    if (aktif !== sira[0]) { sekmeAc(sira[0]); return true; }
    return false;
  });

  b.on('resume', function () { E.emit('resume'); });

  // ---------------------------------------------------------------- İlk açılış
  function karsilama() {
    var durum = el('p', { class: 'kutu bilgi', hidden: true, role: 'status' });
    // İlk açılışta hiçbir izin istenmez: ilçe elle seçilir; konumdan bulma isteğe bağlı, tek seferlik.
    var elleDugme = el('button', { type: 'button', class: 'dugme buyuk', text: (E.t(89)||'İl / ilçe seçin') });
    var konumDugme = el('button', { type: 'button', class: 'dugme ikincil buyuk', text: (E.t(90)||'Konumdan bul') });
    var simge = el('div', { class: 'karsilama-simge', html: E.logoSvg() });
    var offTema = E.on('tema', function () { simge.innerHTML = E.logoSvg(); });
    var kutu = el('div', { class: 'karsilama', role: 'dialog', 'aria-modal': 'true', 'aria-labelledby': 'k-baslik' }, [
      el('div', { class: 'karsilama-ic' }, [
        simge,
        el('h1', { id: 'k-baslik', text: (E.t(87)||'Hoş geldiniz') }),
        el('p', { class: 'karsilama-giris', text: (E.t(89)||'İl / ilçe seçin') }),
        durum,
        el('div', { class: 'karsilama-dugmeler' }, [elleDugme, konumDugme])
      ])
    ]);
    document.body.appendChild(kutu);
    var bekleyen = false;

    function bitir() {
      offTema();
      E.emit('ilce', E.ilce());
      if (!E.hareket()) { kutu.remove(); return; }
      // Karşılama solarak çekilir; ana ekranın öğeleri sırayla belirir.
      kutu.classList.add('kapaniyor');
      E.animasyonSonu(kutu, 300, function () { kutu.remove(); });
      ekranBelir();
    }
    function elle(mesaj) {
      bekleyen = false;
      konumDugme.disabled = false;
      E.ilceSecici({ mesaj: mesaj, secince: bitir });
    }
    konumDugme.addEventListener('click', function () {
      bekleyen = true;
      konumDugme.disabled = true;
      durum.hidden = false;
      durum.className = 'kutu bilgi';
      durum.textContent = E.t(92) || 'Konum alınıyor…';
      E.konumdanBul(function (k) {
        if (!bekleyen) return; // kullanıcı bu arada elle seçmeye geçti
        bekleyen = false;
        konumDugme.disabled = false;
        var s = E.konumSonucu(k);
        if (s) { E.ilceSec(s.ilce); E.bildir(s.mesaj, 4000); bitir(); return; }
        durum.className = 'kutu uyari';
        durum.textContent = E.konumMesaji(k);
        elle(E.konumMesaji(k));
      }, function () {
        durum.textContent = E.t(92) || 'Konum alınıyor…';
      });
    });
    elleDugme.addEventListener('click', function () { elle(''); });
  }

  sekmeAc(sira[0]);
  if (!E.ilce()) karsilama();
})();
