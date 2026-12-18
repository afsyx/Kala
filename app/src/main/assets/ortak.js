/*
 * ortak.js — modüllerin paylaştığı yardımcılar (window.Ezan):
 *   DOM yardımcısı, Türkçe tarih biçimleri, uygulama olayları, kalıcı ayarlar, seçili ilçe,
 *   alt sayfa (geri yığınına bağlı), kısa bildirim, il/ilçe seçici, konumdan bulma, seçim düğmeleri.
 */
(function () {
  'use strict';
  var b = window.bridge;
  var Ezan = window.Ezan = window.Ezan || {};

  // ------------------------------------------------------------------ DOM
  /** el('div', {class:'x', text:'…', on:{click:fn}, 'aria-label':'…'}, [çocuklar]) */
  Ezan.el = function (tag, attrs, children) {
    var e = document.createElement(tag);
    if (attrs) {
      Object.keys(attrs).forEach(function (k) {
        var v = attrs[k];
        if (v === undefined || v === null || v === false) return;
        if (k === 'class') e.className = v;
        else if (k === 'text') e.textContent = v;
        else if (k === 'html') e.innerHTML = v; // yalnız sabit, uygulama içi işaretleme (SVG ikonları)
        else if (k === 'on') Object.keys(v).forEach(function (t) { e.addEventListener(t, v[t]); });
        else e.setAttribute(k, v === true ? '' : v);
      });
    }
    (children || []).forEach(function (c) {
      if (c === null || c === undefined || c === false) return;
      e.appendChild(typeof c === 'string' ? document.createTextNode(c) : c);
    });
    return e;
  };

  // ------------------------------------------------------------------ Tarih / saat
  Ezan.VAKITLER = Ezan.VAKITLER || ['İmsak', 'Güneş', 'Öğle', 'İkindi', 'Akşam', 'Yatsı'];
  var dtfCache = {};
  var dtfOpts = {
    u: { day: 'numeric', month: 'long', year: 'numeric', weekday: 'long', timeZone: 'UTC' },
    k: { day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' },
    a: { month: 'long', year: 'numeric', timeZone: 'UTC' },
    ak: { month: 'short', timeZone: 'UTC' },
    gk: { weekday: 'short', timeZone: 'UTC' }
  };
  function dtf(tur) {
    if (!dtfCache[tur]) {
      try { dtfCache[tur] = new Intl.DateTimeFormat(Ezan.dilKodu ? Ezan.dilKodu() : 'tr', dtfOpts[tur]); } catch (e) {}
    }
    return dtfCache[tur] || null;
  }

  function iki(n) { return (n < 10 ? '0' : '') + n; }
  Ezan.iki = iki;

  /** 'YYYY-AA-GG' → {y, m (1-12), d, hg (0=Pazar)} */
  Ezan.tarih = function (s) {
    var p = String(s).split('-');
    var y = +p[0], m = +p[1], d = +p[2];
    return { y: y, m: m, d: d, hg: new Date(Date.UTC(y, m - 1, d)).getUTCDay() };
  };
  Ezan.tarihStr = function (y, m, d) {
    var t = new Date(Date.UTC(y, m - 1, d));
    return t.getUTCFullYear() + '-' + iki(t.getUTCMonth() + 1) + '-' + iki(t.getUTCDate());
  };
  function yerelTarih(ms) {
    var ilce = Ezan.ilce();
    return new Date(ms + b.saatFarkiMs(ilce && ilce.id, ms));
  }
  Ezan.gunMs = function (ms) { return yerelTarih(ms).toISOString().slice(0, 10); };
  Ezan.bugun = function () { return Ezan.gunMs(b.simdi()); };
  Ezan.gunEkle = function (s, n) { var t = Ezan.tarih(s); return Ezan.tarihStr(t.y, t.m, t.d + n); };
  function bicim(tur, y, m, d, yedek) {
    var f = dtf(tur);
    return f ? f.format(new Date(Date.UTC(y, m - 1, d))) : yedek;
  }
  Ezan.miladiUzun = function (s) { var t = Ezan.tarih(s); return bicim('u', t.y, t.m, t.d, s); };
  Ezan.miladiKisa = function (s) { var t = Ezan.tarih(s); return bicim('k', t.y, t.m, t.d, s); };
  Ezan.ayAdi = function (y, m) { return bicim('a', y, m, 1, y + '-' + iki(m)); };
  Ezan.ayKisa = function (y, m) { return bicim('ak', y, m, 1, iki(m)); };
  Ezan.gunKisa = function (s) { var t = Ezan.tarih(s); return bicim('gk', t.y, t.m, t.d, String(t.d)); };
  Ezan.hicriYaz = function (h) {
    if (!h) return '';
    var ay = (Ezan.t && h.ay >= 1 && h.ay <= 12) ? Ezan.t(6 + h.ay) : h.ayAdi;
    return h.gun + ' ' + ay + ' ' + h.yil;
  };
  /** ms → 'SS:DD' (seçilen konumun saati) */
  Ezan.saatMs = function (ms) { var t = yerelTarih(ms); return iki(t.getUTCHours()) + ':' + iki(t.getUTCMinutes()); };
  /** süre (ms, > 0) → 'SS:DD:ss' (yukarı yuvarlanmış saniye) */
  Ezan.sure = function (ms) {
    var s = Math.max(0, Math.ceil(ms / 1000));
    return iki(Math.floor(s / 3600)) + ':' + iki(Math.floor(s / 60) % 60) + ':' + iki(s % 60);
  };

  // ------------------------------------------------------------------ Uygulama olayları
  // ilce: seçili ilçe değişti · veri: vakit verisi değişti · tema · resume: ekrana dönüldü
  var dinleyiciler = {};
  Ezan.on = function (tur, fn) {
    (dinleyiciler[tur] = dinleyiciler[tur] || []).push(fn);
    return function () { var l = dinleyiciler[tur], i = l.indexOf(fn); if (i >= 0) l.splice(i, 1); };
  };
  Ezan.emit = function (tur, veri) {
    (dinleyiciler[tur] || []).slice().forEach(function (fn) {
      try { fn(veri); } catch (e) { console.error(e); }
    });
  };

  // ------------------------------------------------------------------ Ayarlar (kalıcı)
  var ayarlar = b.ayarlar();
  Ezan.ayar = function (k, varsayilan) { return ayarlar[k] !== undefined ? ayarlar[k] : varsayilan; };
  Ezan.ayarYaz = function (k, v) {
    if (v === null || v === undefined || v === '') delete ayarlar[k]; else ayarlar[k] = String(v);
    b.ayarYaz(k, v);
  };

  // ------------------------------------------------------------------ Seçili ilçe
  var ulkelerEn = {
    "Almanya": "Germany",
    "Avusturya": "Austria",
    "İsviçre": "Switzerland",
    "Fransa": "France",
    "Birleşik Krallık": "United Kingdom",
    "Hollanda": "Netherlands",
    "Belçika": "Belgium",
    "İsveç": "Sweden",
    "Norveç": "Norway",
    "Danimarka": "Denmark",
    "Finlandiya": "Finland",
    "İtalya": "Italy",
    "İspanya": "Spain",
    "Portekiz": "Portugal",
    "Yunanistan": "Greece",
    "Bulgaristan": "Bulgaria",
    "Romanya": "Romania",
    "Macaristan": "Hungary",
    "Çekya": "Czechia",
    "Polonya": "Poland",
    "Bosna Hersek": "Bosnia and Herzegovina",
    "Sırbistan": "Serbia",
    "Hırvatistan": "Croatia",
    "Arnavutluk": "Albania",
    "Kuzey Makedonya": "North Macedonia",
    "Kosova": "Kosovo",
    "Ukrayna": "Ukraine",
    "Rusya": "Russia",
    "Azerbaycan": "Azerbaijan",
    "Gürcistan": "Georgia",
    "Özbekistan": "Uzbekistan",
    "Kazakistan": "Kazakhstan",
    "Kırgızistan": "Kyrgyzstan",
    "Türkmenistan": "Turkmenistan",
    "Suudi Arabistan": "Saudi Arabia",
    "BAE": "United Arab Emirates",
    "Katar": "Qatar",
    "Kuveyt": "Kuwait",
    "Filistin": "Palestine",
    "Ürdün": "Jordan",
    "Lübnan": "Lebanon",
    "Suriye": "Syria",
    "Irak": "Iraq",
    "İran": "Iran",
    "Mısır": "Egypt",
    "Fas": "Morocco",
    "Tunus": "Tunisia",
    "Cezayir": "Algeria",
    "Nijerya": "Nigeria",
    "Güney Afrika": "South Africa",
    "Hindistan": "India",
    "Bangladeş": "Bangladesh",
    "Endonezya": "Indonesia",
    "Malezya": "Malaysia",
    "Singapur": "Singapore",
    "Tayland": "Thailand",
    "Çin": "China",
    "Japonya": "Japan",
    "Güney Kore": "South Korea",
    "Avustralya": "Australia",
    "Yeni Zelanda": "New Zealand",
    "ABD": "United States",
    "Kanada": "Canada",
    "Meksika": "Mexico",
    "Brezilya": "Brazil",
    "Arjantin": "Argentina"
  };
  var sehirlerEn = {
    "Münih": "Munich",
    "Köln": "Cologne",
    "Hannover": "Hanover",
    "Nürnberg": "Nuremberg",
    "Viyana": "Vienna",
    "Zürih": "Zurich",
    "Cenevre": "Geneva",
    "Marsilya": "Marseille",
    "Strazburg": "Strasbourg",
    "Londra": "London",
    "Lahey": "The Hague",
    "Brüksel": "Brussels",
    "Anvers": "Antwerp",
    "Göteborg": "Gothenburg",
    "Kopenhag": "Copenhagen",
    "Roma": "Rome",
    "Milano": "Milan",
    "Barselona": "Barcelona",
    "Lizbon": "Lisbon",
    "Atina": "Athens",
    "Selanik": "Thessaloniki",
    "Sofya": "Sofia",
    "Bükreş": "Bucharest",
    "Budapeşte": "Budapest",
    "Prag": "Prague",
    "Varşova": "Warsaw",
    "Saraybosna": "Sarajevo",
    "Belgrad": "Belgrade",
    "Tiran": "Tirana",
    "Üsküp": "Skopje",
    "Priştine": "Pristina",
    "Kiev": "Kyiv",
    "Moskova": "Moscow",
    "Bakü": "Baku",
    "Tiflis": "Tbilisi",
    "Taşkent": "Tashkent",
    "Almatı": "Almaty",
    "Bişkek": "Bishkek",
    "Aşkabat": "Ashgabat",
    "Mekke": "Mecca",
    "Medine": "Medina",
    "Riyad": "Riyadh",
    "Cidde": "Jeddah",
    "Abu Dabi": "Abu Dhabi",
    "Kuveyt": "Kuwait City",
    "Kudüs": "Jerusalem",
    "Beyrut": "Beirut",
    "Şam": "Damascus",
    "Bağdat": "Baghdad",
    "Tahran": "Tehran",
    "Kahire": "Cairo",
    "İskenderiye": "Alexandria",
    "Kazablanka": "Casablanca",
    "Tunus": "Tunis",
    "Cezayir": "Algiers",
    "İslamabad": "Islamabad",
    "Karaçi": "Karachi",
    "Lahor": "Lahore",
    "Yeni Delhi": "New Delhi",
    "Dakka": "Dhaka",
    "Cakarta": "Jakarta",
    "Singapur": "Singapore",
    "Pekin": "Beijing",
    "Şanghay": "Shanghai",
    "Seul": "Seoul",
    "Sidney": "Sydney",
    "Meksiko": "Mexico City",
    "Sao Paulo": "São Paulo"
  };

  function ingilizceAdlar(i) {
    if (i && i.id.indexOf('d:') === 0 && Ezan.dilKodu() === 'en') {
      i.ad = sehirlerEn[i.ad] || i.ad;
      i.il = ulkelerEn[i.il] || i.il;
    }
    return i;
  }

  var dunyaEn;
  function ilceAra(sorgu) {
    var sonuc = b.ilceAra(sorgu);
    if (Ezan.dilKodu() !== 'en') return sonuc;
    sonuc.forEach(ingilizceAdlar);
    var q = sorgu.trim().toLowerCase();
    if (!dunyaEn) {
      dunyaEn = (q ? b.ilceAra('') : sonuc).filter(function (i) {
        return i.id.indexOf('d:') === 0;
      }).map(ingilizceAdlar);
    }
    if (!q) return sonuc;
    var bulunan = new Set(sonuc.map(function (i) { return i.id; }));
    dunyaEn.forEach(function (i) {
      if (bulunan.has(i.id)) return;
      if ((i.ad + ' ' + i.il).toLowerCase().indexOf(q) >= 0) sonuc.push(i);
    });
    return sonuc;
  }

  var seciliIlce;
  Ezan.ilce = function () {
    if (seciliIlce === undefined) seciliIlce = ingilizceAdlar(b.ilce(Ezan.ayar('ilce'))) || null;
    return seciliIlce;
  };
  /**
   * elle: kullanıcı listeden seçti. Konuma göre kullanım açıksa kapatılır (son seçim kullanıcınındır) ve bu kısa bir
   * bildirimle söylenir. "Konumdan bul" ile bulunan ilçe elle sayılmaz.
   */
  Ezan.ilceSec = function (ilce, elle) {
    if (elle && Ezan.takipAcik()) {
      Ezan.ayarYaz('konum_takip', '');
      Ezan.bildir('İlçeyi elle seçtiniz; konuma göre kullanım kapatıldı.', 4500);
      Ezan.emit('konumTakip');
    }
    seciliIlce = ingilizceAdlar(ilce);
    Ezan.ayarYaz('ilce', ilce ? ilce.id : '');
    Ezan.emit('ilce', ilce);
  };
  Ezan.takipAcik = function () { return Ezan.ayar('konum_takip', '') === '1'; };
  /**
   * Yerel taraf ayarları değiştirmiş olabilir (konuma göre kullanımda arka planda yeni ilçe): ayarları yeniden oku;
   * ilçe değiştiyse 'ilce', takip ayarları değiştiyse 'konumTakip' olayı.
   */
  Ezan.ayarlariTazele = function () {
    var yeni = b.ayarlar(), eskiIlce = ayarlar.ilce, eskiTakip = ayarlar.konum_takip + '|' + ayarlar.konum_son;
    ayarlar = yeni;
    if (yeni.ilce !== eskiIlce) {
      seciliIlce = undefined;
      Ezan.emit('ilce', Ezan.ilce());
    }
    if (yeni.konum_takip + '|' + yeni.konum_son !== eskiTakip) Ezan.emit('konumTakip');
  };
  b.on('ayar', function () { Ezan.ayarlariTazele(); });
  b.on('resume', function () { Ezan.ayarlariTazele(); });
  Ezan.ilceAdi = function (i) { return i ? i.ad + ', ' + i.il : '—'; };
  /** Veri değişince seçili ilçe yeniden çözülsün. */
  Ezan.on('veri', function () { seciliIlce = undefined; });

  // ------------------------------------------------------------------ Hareket (animasyon) tercihi
  /**
   * Animasyon açık mı: sistem "hareketi azalt" (prefers-reduced-motion) ve Android "Animasyonları kaldır" kapalıysa.
   * Kapalıyken <html class="hareketsiz">: style.css bütün animasyon ve geçişleri kapatır; JS'li hareketler de
   * (geri sayım rakamları, vurgu kayması, alt sayfa) Ezan.hareket() ile atlanır. Ekran görünmezken de false.
   */
  var azaltMq = window.matchMedia ? window.matchMedia('(prefers-reduced-motion: reduce)') : null;
  var hareketKapali = false;
  function hareketTazele() {
    hareketKapali = !!(azaltMq && azaltMq.matches) || b.animasyonKapali();
    document.documentElement.classList.toggle('hareketsiz', hareketKapali);
  }
  hareketTazele();
  if (azaltMq && azaltMq.addEventListener) azaltMq.addEventListener('change', hareketTazele);
  b.on('resume', hareketTazele);
  Ezan.hareket = function () { return !hareketKapali && document.visibilityState !== 'hidden'; };
  /** fn'i öğenin animasyonu bitince (ya da en geç ms sonra) bir kez çağırır. */
  Ezan.animasyonSonu = function (e, ms, fn) {
    var bitti = false;
    function son(ev) {
      if (bitti || (ev && ev.target !== e)) return; // çocukların animationend'i kabarcıklanır
      bitti = true;
      e.removeEventListener('animationend', son);
      fn();
    }
    e.addEventListener('animationend', son);
    setTimeout(son, ms);
  };

  // ------------------------------------------------------------------ Kısa bildirim
  var toastZaman;
  Ezan.bildir = function (mesaj, sure) {
    var t = document.getElementById('bildirim');
    if (!t) {
      t = Ezan.el('div', { id: 'bildirim', class: 'bildirim', role: 'status', 'aria-live': 'polite' });
      document.body.appendChild(t);
    }
    t.textContent = mesaj;
    t.classList.add('acik');
    clearTimeout(toastZaman);
    toastZaman = setTimeout(function () { t.classList.remove('acik'); }, sure || 3000);
  };

  // ------------------------------------------------------------------ Alt sayfa (diyalog)
  /**
   * Ezan.sayfa({baslik, tam: bool, kapaninca: fn}) → {govde, kapat}
   * Geri hareketi önce en üstteki alt sayfayı kapatır.
   */
  Ezan.sayfa = function (o) {
    o = o || {};
    var govde = Ezan.el('div', { class: 'sayfa-govde' });
    var kapatDugme = Ezan.el('button', { type: 'button', class: 'simge-dugme', 'aria-label': 'Kapat',
      html: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M6 6l12 12M18 6L6 18"/></svg>' });
    // Tutamak + başlık: aşağı sürükleyince sayfa parmakla iner; yeterince inince (ya da hızlı fırlatınca) kapanır.
    var bas = Ezan.el('div', { class: 'sayfa-bas' }, [Ezan.el('h2', { text: o.baslik || '' }), kapatDugme]);
    var cam = Ezan.el('span', { class: 'sayfa-cam', 'aria-hidden': 'true' });
    var tutamak = Ezan.el('div', { class: 'sayfa-tutamak', 'aria-hidden': 'true' });
    var kutu = Ezan.el('div', { class: 'sayfa' + (o.tam ? ' tam' : ''), role: 'dialog', 'aria-modal': 'true',
      'aria-label': o.baslik || '' }, [cam, tutamak, bas, govde]);
    var arka = Ezan.el('div', { class: 'sayfa-arka' }, [kutu]);
    var kapandi = false;
    var offBack = b.onBack(function () { kapat(); return true; });
    function kapat() {
      if (kapandi) return;
      kapandi = true;
      offBack();
      if (Ezan.hareket()) {
        arka.classList.add('kapaniyor');
        Ezan.animasyonSonu(kutu, 220, function () { arka.remove(); });
      } else {
        arka.remove();
      }
      if (o.kapaninca) o.kapaninca();
    }
    kapatDugme.addEventListener('click', kapat);
    arka.addEventListener('click', function (e) { if (e.target === arka) kapat(); });
    document.body.appendChild(arka);
    return { govde: govde, kapat: kapat, kutu: kutu };
  };

  // ------------------------------------------------------------------ Konumdan bulma
  var konumIstegi = null;
  b.on('konum', function (k) {
    if (!konumIstegi) return;
    var r = konumIstegi;
    if (k.durum === 'araniyor') { if (r.ilerleme) r.ilerleme(k); return; }
    konumIstegi = null;
    clearTimeout(r.zaman);
    r.sonuc(k);
  });
  /**
   * Gerekirse izin ister, en yakın ilçeyi bulur. sonuc({durum, enYakin}) bir kez çağrılır.
   * Yerel taraf 10 sn'de zaman aşımı verir; JS ayrıca 15 sn güvenlik zamanlayıcısı tutar (izin penceresi açıkken
   * süre işlemez: zamanlayıcı ilerleme ('araniyor') geldiğinde kurulur).
   */
  Ezan.konumdanBul = function (sonuc, ilerleme) {
    if (konumIstegi) clearTimeout(konumIstegi.zaman);
    konumIstegi = { sonuc: sonuc, ilerleme: function (k) {
      clearTimeout(konumIstegi && konumIstegi.zaman);
      if (konumIstegi) {
        konumIstegi.zaman = setTimeout(function () {
          if (!konumIstegi) return;
          var r = konumIstegi; konumIstegi = null; r.sonuc({ durum: 'zaman-asimi' });
        }, 15000);
      }
      if (ilerleme) ilerleme(k);
    } };
    b.konumBul();
  };
  Ezan.konumMesaji = function (k) {
    switch (k.durum) {
      case 'reddedildi': return 'Konum izni verilmedi. İl/ilçeyi listeden seçebilirsiniz.';
      case 'kapali': return 'Cihazın konum servisi kapalı. İl/ilçeyi listeden seçebilirsiniz.';
      case 'zaman-asimi': return 'Konum zamanında alınamadı (iç mekânda gecikebilir). İl/ilçeyi listeden seçin.';
      default: return '';
    }
  };
  Ezan.konumSonucu = function (k) {
    if (k.durum !== 'tamam' || !k.enYakin) return null;
    var km = Math.round(k.enYakin.mesafeKm);
    if (k.enYakin.ilce.id.indexOf('g:') === 0) {
      return { ilce: k.enYakin.ilce, mesaj: k.enYakin.ilce.ad };
    }
    return { ilce: k.enYakin.ilce, mesaj: 'En yakın ilçe: ' + Ezan.ilceAdi(k.enYakin.ilce) + ' (~' + km + ' km)' };
  };

  // ------------------------------------------------------------------ İl / ilçe seçici
  /**
   * Ezan.ilceSecici({mesaj, secince(ilce)}) — arama (İ/ı, şapka duyarsız; çekirdekte), il başlıklı tr-TR sıralı
   * liste ve "Konumumdan bul".
   */
  Ezan.ilceSecici = function (o) {
    o = o || {};
    var s = Ezan.sayfa({ baslik: Ezan.t(89) || 'İl / ilçe seçin', tam: true });
    var bilgi = Ezan.el('p', { class: 'kutu bilgi', text: o.mesaj || '', hidden: !o.mesaj });
    var arama = Ezan.el('input', { type: 'search', class: 'arama', placeholder: Ezan.t(91) || 'İl veya ilçe ara',
      'aria-label': Ezan.t(91) || 'İl veya ilçe ara', autocomplete: 'off', autocapitalize: 'off', spellcheck: 'false' });
    var durum = Ezan.el('p', { class: 'kutu bilgi', hidden: true });
    var konumDugme = Ezan.el('button', { type: 'button', class: 'dugme ikincil tam-genis' }, [
      Ezan.el('span', { html: '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="3.5"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3"/><circle cx="12" cy="12" r="7.5"/></svg>' }),
      Ezan.el('span', { text: Ezan.t(90) || 'Konumdan bul' })
    ]);
    var liste = Ezan.el('div', { class: 'ilce-listesi', role: 'list' });
    s.govde.appendChild(bilgi);
    s.govde.appendChild(Ezan.el('div', { class: 'arama-satiri' }, [arama]));
    s.govde.appendChild(konumDugme);
    s.govde.appendChild(durum);
    s.govde.appendChild(liste);

    function sec(i, elle) {
      Ezan.ilceSec(i, elle);
      s.kapat();
      if (o.secince) o.secince(i);
    }
    function ciz() {
      var l = ilceAra(arama.value);
      var secili = Ezan.ilce();
      liste.textContent = '';
      if (!l.length) {
        liste.appendChild(Ezan.el('p', { class: 'bos', text: 'Eşleşen il/ilçe yok.' }));
        return;
      }
      var aramada = arama.value.trim() !== '';
      var sonIl = null;
      l.forEach(function (i) {
        if (!aramada && i.il !== sonIl) {
          liste.appendChild(Ezan.el('div', { class: 'grup-bas', text: i.il }));
          sonIl = i.il;
        }
        var bu = secili && secili.id === i.id;
        liste.appendChild(Ezan.el('button', { type: 'button', role: 'listitem', class: 'ilce-satir' + (bu ? ' secili' : ''),
          on: { click: function () { sec(i, true); } } }, [
          Ezan.el('span', { class: 'ad', text: i.ad }),
          aramada ? Ezan.el('span', { class: 'il', text: i.il }) : null,
          bu ? Ezan.el('span', { class: 'isaret', text: '✓', 'aria-label': 'seçili' }) : null
        ]));
      });
    }
    arama.addEventListener('input', ciz);
    konumDugme.addEventListener('click', function () {
      durum.hidden = false;
      durum.className = 'kutu bilgi';
      durum.textContent = Ezan.t(92) || 'Konum alınıyor…';
      konumDugme.disabled = true;
      Ezan.konumdanBul(function (k) {
        konumDugme.disabled = false;
        var r = Ezan.konumSonucu(k);
        if (r) { Ezan.bildir(r.mesaj, 4000); sec(r.ilce); return; }
        durum.className = 'kutu uyari';
        durum.textContent = Ezan.konumMesaji(k);
      }, function () { durum.textContent = Ezan.t(92) || 'Konum alınıyor…'; });
    });
    ciz();
    return s;
  };

  // ------------------------------------------------------------------ Kısa satır + alt sayfa
  /**
   * Ezan.baglanti(etiket, değer, ac) → dokunulabilir tek satır "Etiket   değer ›". Uzun açıklamalar ekranda durmaz;
   * bu satıra dokunulunca alt sayfada açılır.
   */
  Ezan.baglanti = function (etiket, deger, ac) {
    return Ezan.el('button', { type: 'button', class: 'baglanti-satir', on: { click: ac } }, [
      Ezan.el('span', { class: 'etiket', text: etiket }),
      Ezan.el('span', { class: 'deger', text: deger ? deger + ' ›' : '›' })
    ]);
  };

  /** Ezan.metinSayfasi(başlık, [paragraf, …], tam) → alt sayfa ({govde, kapat}); paragraflar düz metin. */
  Ezan.metinSayfasi = function (baslik, paragraflar, tam) {
    var s = Ezan.sayfa({ baslik: baslik, tam: !!tam });
    paragraflar.forEach(function (p) { s.govde.appendChild(Ezan.el('p', { class: 'metin-paragraf', text: p })); });
    return s;
  };

  // ------------------------------------------------------------------ Sıvı cam optik motoru + sürüklenebilir su damlası
  var camSvg = null, camSonOran = '';
  function kapsulHarita(gen, yuk, kenar, buyut, yaricap) {
    var cv = document.createElement('canvas');
    cv.width = gen; cv.height = yuk;
    var ctx = cv.getContext && cv.getContext('2d');
    if (!ctx) return null;
    var img = ctx.createImageData(gen, yuk), d = img.data;
    var r = yaricap > 0 ? Math.min(yaricap, Math.min(gen, yuk) * 0.5) : Math.min(gen, yuk) * 0.5;
    var icX = Math.max(0, gen * 0.5 - r), icY = Math.max(0, yuk * 0.5 - r);
    var cx = gen * 0.5, cy = yuk * 0.5;
    var bz = Math.max(2, Math.min(kenar, r * 0.96));
    for (var y = 0; y < yuk; y++) {
      var py = y + 0.5 - cy;
      var qy = Math.max(-icY, Math.min(icY, py));
      for (var x = 0; x < gen; x++) {
        var px = x + 0.5 - cx;
        var qx = Math.max(-icX, Math.min(icX, px));
        var vx = px - qx, vy = py - qy;
        var dist = Math.sqrt(vx * vx + vy * vy);
        var sd = r - dist;
        var dx = buyut ? -(px / cx) * buyut : 0;
        var dy = buyut ? -(py / cy) * buyut : 0;
        if (sd < bz && dist > 0.0001) {
          var t = Math.max(0, Math.min(1, 1 - sd / bz));
          var egim = t * t * (1.8 - 0.8 * t);
          dx -= (vx / dist) * egim * (1 - buyut);
          dy -= (vy / dist) * egim * (1 - buyut);
        }
        var i = (y * gen + x) * 4;
        d[i] = Math.max(0, Math.min(255, Math.round(128 + dx * 127)));
        d[i + 1] = Math.max(0, Math.min(255, Math.round(128 + dy * 127)));
        d[i + 2] = 128; d[i + 3] = 255;
      }
    }
    ctx.putImageData(img, 0, 0);
    return cv.toDataURL('image/png');
  }
  function camFiltreXml(id, href, w, h, blur, olcek, dis, oransal) {
    var kaynak = blur > 0
      ? '<feGaussianBlur in="SourceGraphic" stdDeviation="' + blur + '" edgeMode="duplicate" result="g"/>'
      : '';
    var g = blur > 0 ? 'g' : 'SourceGraphic';
    var fAttr = oransal
      ? 'x="0%" y="0%" width="100%" height="100%" filterUnits="objectBoundingBox" primitiveUnits="userSpaceOnUse"'
      : 'x="0" y="0" width="' + w + '" height="' + h + '" filterUnits="userSpaceOnUse" primitiveUnits="userSpaceOnUse"';
    var imgAttr = oransal ? '' : 'x="0" y="0" width="' + w + '" height="' + h + '" ';
    var body;
    if (dis > 0) {
      var sr = (olcek * (1 + dis)).toFixed(1), sg = olcek.toFixed(1), sb = (olcek * (1 - dis)).toFixed(1);
      // Yarı saydam kart/segment yüzeylerinde (alpha < 1) kanalları tam alfada birleştirip orta kanal (dg) ile maskele.
      body = '<feDisplacementMap in="' + g + '" in2="m" scale="' + sr + '" xChannelSelector="R" yChannelSelector="G" result="dr"/>'
        + '<feColorMatrix in="dr" values="1 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 1" result="rc"/>'
        + '<feDisplacementMap in="' + g + '" in2="m" scale="' + sg + '" xChannelSelector="R" yChannelSelector="G" result="dg"/>'
        + '<feColorMatrix in="dg" values="0 0 0 0 0 0 1 0 0 0 0 0 0 0 0 0 0 0 0 1" result="gc"/>'
        + '<feDisplacementMap in="' + g + '" in2="m" scale="' + sb + '" xChannelSelector="R" yChannelSelector="G" result="db"/>'
        + '<feColorMatrix in="db" values="0 0 0 0 0 0 0 0 0 0 0 0 1 0 0 0 0 0 0 1" result="bc"/>'
        + '<feBlend in="rc" in2="gc" mode="screen" result="rg"/>'
        + '<feBlend in="rg" in2="bc" mode="screen" result="rgb"/>'
        + '<feComposite in="rgb" in2="dg" operator="in"/>';
    } else {
      body = '<feDisplacementMap in="' + g + '" in2="m" scale="' + olcek + '" xChannelSelector="R" yChannelSelector="G"/>';
    }
    return '<filter id="' + id + '" ' + fAttr + ' color-interpolation-filters="sRGB">'
      + kaynak + '<feImage href="' + href + '" ' + imgAttr + 'preserveAspectRatio="none" result="m"/>'
      + body + '</filter>';
  }
  Ezan.camKur = function (w, h, gw, gh) {
    if (!window.CSS || !CSS.supports || !CSS.supports('backdrop-filter', 'url(#cam-cubuk-filtre)')) return;
    w = Math.round(w || 340); h = Math.round(h || 62);
    gw = Math.round(gw || Math.round(w / 3)); gh = Math.round(gh || (h - 6));
    if (w < 60 || h < 24) return;
    var oran = w + 'x' + h + ':' + gw + 'x' + gh;
    if (oran === camSonOran && camSvg) return;
    var cw = Math.min(w, 720), ch = Math.min(h, 96);
    var hCubuk = kapsulHarita(cw, ch, Math.round(ch * 0.34), 0, 0);
    var dw = Math.min(gw, 140), dh = Math.min(gh, 64);
    var hDamlaSu = kapsulHarita(dw, dh, Math.round(dh * 0.24), 0.08, 0);
    if (!hCubuk || !hDamlaSu) return;
    camSonOran = oran;
    if (!camSvg) {
      camSvg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      camSvg.setAttribute('class', 'cam-svg');
      camSvg.setAttribute('aria-hidden', 'true');
      document.body.appendChild(camSvg);
    }
    // Durgun damlada optik bükme uygulanmaz (ikon ve metinler %100 net kalır); yalnız hareket/sürükleme
    // sırasında #cam-damla-su merceği devreye girer.
    camSvg.innerHTML = '<defs>'
      + camFiltreXml('cam-cubuk-filtre', hCubuk, w, h, 7, 14, 0, false)
      + camFiltreXml('cam-damla-su', hDamlaSu, gw, gh, 0, 13, 0.12, true)
      + '</defs>';
    document.documentElement.classList.add('cam-mercek');
  };

  /** Alt çubuk ve tüm segment kontrollerinin ortak sürüklenebilir optik su damlası denetleyicisi. */
  Ezan.damlaKapsul = function (kap, o) {
    var gosterge = o.gosterge;
    var px = o.px !== undefined ? o.px : 2, py = o.py !== undefined ? o.py : 3;
    var konuldu = false, surukle = null, tikYut = 0, sonSol = null, kayanZaman = 0;

    function kayanTemizle() {
      if (kayanZaman) { clearTimeout(kayanZaman); kayanZaman = 0; }
      gosterge.classList.remove('kayan');
    }

    function kutuOlc(hedef) {
      if (hedef.offsetParent === kap) {
        return { sol: hedef.offsetLeft, ust: hedef.offsetTop, en: hedef.offsetWidth, boy: hedef.offsetHeight,
          kapEn: kap.clientWidth, kapBoy: kap.clientHeight };
      }
      var sr = kap.getBoundingClientRect(), hr = hedef.getBoundingClientRect();
      return { sol: hr.left - sr.left - (kap.clientLeft || 0), ust: hr.top - sr.top - (kap.clientTop || 0),
        en: hr.width, boy: hr.height, kapEn: sr.width - (kap.clientLeft || 0) * 2, kapBoy: sr.height };
    }

    function yerlestir(kaydir) {
      var hedef = o.aktifDugme();
      if (!hedef || !hedef.offsetWidth) { gosterge.classList.add('gizli'); return; }
      var m = kutuOlc(hedef);
      if (!m.kapEn || !m.en) { gosterge.classList.add('gizli'); return; }
      var yeniSol = m.sol + px;
      var kayiyor = !!kaydir && konuldu && sonSol !== null && Math.abs(yeniSol - sonSol) > 2 && Ezan.hareket();
      kayanTemizle();
      if (!kaydir || !konuldu) gosterge.classList.add('aninda');
      if (kayiyor) {
        var yon = yeniSol > sonSol ? 1 : -1;
        gosterge.classList.add('kayan');
        gosterge.style.setProperty('--isik-aci', (135 + yon * 26) + 'deg');
        gosterge.style.setProperty('--parilti-x', (50 + yon * 18) + '%');
        kayanZaman = setTimeout(function () {
          kayanZaman = 0;
          gosterge.classList.remove('kayan');
          gosterge.style.setProperty('--isik-aci', '135deg');
          gosterge.style.setProperty('--parilti-x', '50%');
        }, 260);
      } else {
        gosterge.style.setProperty('--isik-aci', '135deg');
        gosterge.style.setProperty('--parilti-x', '50%');
      }
      gosterge.style.width = Math.max(24, m.en - px * 2) + 'px';
      gosterge.style.height = Math.max(24, m.boy - py * 2) + 'px';
      gosterge.style.transform = 'translate(' + yeniSol + 'px,' + (m.ust + py) + 'px)';
      gosterge.classList.remove('gizli');
      if (gosterge.classList.contains('aninda')) {
        void gosterge.offsetWidth;
        gosterge.classList.remove('aninda');
      }
      sonSol = yeniSol;
      konuldu = true;
      if (o.sonra) o.sonra({ width: m.kapEn, height: m.kapBoy }, { width: m.en, height: m.boy });
    }

    function enYakin(x) {
      var en = null, ef = Infinity;
      o.dugmeler().forEach(function (d) {
        var r = d.getBoundingClientRect(), f = Math.abs(r.left + r.width / 2 - x);
        if (f < ef) { ef = f; en = d; }
      });
      return en;
    }

    kap.addEventListener('pointerdown', function (e) {
      var hedef = o.aktifDugme();
      if (!hedef || gosterge.classList.contains('gizli')) return;
      if (!o.herYer && !hedef.contains(e.target)) return;
      kayanTemizle();
      var m = kutuOlc(hedef);
      var sol = m.sol + px, ust = m.ust + py, en = Math.max(24, m.en - px * 2);
      surukle = { id: e.pointerId, x0: e.clientX, son: e.clientX, t: e.timeStamp, v: 0, basladi: false,
        sol: sol, ust: ust, en: en, kapEn: m.kapEn, hedef: hedef };
      if (hedef.contains(e.target)) {
        gosterge.classList.add('basili');
        gosterge.style.transform = 'translate(' + sol.toFixed(1) + 'px,' + ust.toFixed(1) + 'px) scale(1.12)';
      }
    });
    kap.addEventListener('pointermove', function (e) {
      if (!surukle || e.pointerId !== surukle.id) return;
      var dx = e.clientX - surukle.x0;
      if (!surukle.basladi) {
        if (Math.abs(dx) < 6) return;
        surukle.basladi = true;
        try { kap.setPointerCapture(e.pointerId); } catch (x) {}
        gosterge.classList.add('basili', 'suruklenen');
      }
      var dt = Math.max(1, e.timeStamp - surukle.t);
      surukle.v = 0.68 * surukle.v + 0.32 * ((e.clientX - surukle.son) / dt);
      surukle.son = e.clientX; surukle.t = e.timeStamp;
      var enAz = Math.max(px, 2), enCok = Math.max(enAz, surukle.kapEn - surukle.en - enAz);
      var x = Math.max(enAz, Math.min(enCok, surukle.sol + dx));
      var hiz = Math.max(-1.4, Math.min(1.4, surukle.v));
      var es = Math.min(0.22, Math.abs(hiz) * 0.20);
      var egim = (hiz * 3.2).toFixed(2);
      var sx = (1.14 + es).toFixed(3), sy = (1.14 - es * 0.42).toFixed(3);
      gosterge.style.transform = 'translate(' + x.toFixed(1) + 'px,' + surukle.ust.toFixed(1) + 'px) scale(' + sx + ',' + sy + ') skewX(' + egim + 'deg)';
      gosterge.style.setProperty('--isik-aci', (135 + hiz * 32).toFixed(1) + 'deg');
      gosterge.style.setProperty('--parilti-x', (50 + hiz * 24).toFixed(1) + '%');
      var d = enYakin(e.clientX);
      if (d && d !== surukle.hedef) { surukle.hedef = d; b.dokunsal(); }
      e.preventDefault();
    });
    function bitir(e) {
      if (!surukle || e.pointerId !== surukle.id) return;
      var s = surukle;
      surukle = null;
      gosterge.classList.remove('basili', 'suruklenen');
      if (!s.basladi) { yerlestir(true); return; }
      tikYut = Date.now() + 400;
      if (s.hedef && s.hedef !== o.aktifDugme()) o.sec(s.hedef);
      else yerlestir(true);
    }
    kap.addEventListener('pointerup', bitir);
    kap.addEventListener('pointercancel', bitir);
    kap.addEventListener('click', function (e) {
      if (Date.now() < tikYut) { e.stopPropagation(); e.preventDefault(); }
    }, true);
    window.addEventListener('resize', function () { yerlestir(false); });
    if (typeof ResizeObserver === 'function') {
      new ResizeObserver(function () { if (!surukle) yerlestir(false); }).observe(kap);
    }
    return { yerlestir: yerlestir };
  };

  // ------------------------------------------------------------------ Seçim düğmeleri (sürüklenebilir su damlalı)
  /** Ezan.secim([[değer, etiket], …], seçili, degisince(değer), ad) → öğe */
  Ezan.secim = function (secenekler, secili, degisince, ad) {
    var kap = Ezan.el('div', { class: 'secim', role: 'radiogroup', 'aria-label': ad || '' });
    var dugmeler = [], aktif = secili;
    secenekler.forEach(function (s) {
      var d = Ezan.el('button', { type: 'button', role: 'radio', 'aria-checked': String(s[0] === aktif),
        class: s[0] === aktif ? 'secili' : '', on: { click: function () { sec(s[0], true); } } }, [s[1]]);
      d._v = s[0];
      dugmeler.push(d);
      kap.appendChild(d);
    });
    var gosterge = Ezan.el('span', { class: 'sekme-gosterge secim-damla gizli', 'aria-hidden': 'true' });
    kap.appendChild(gosterge);

    var damla = Ezan.damlaKapsul(kap, {
      gosterge: gosterge,
      px: 0, py: 0,
      herYer: true,
      dugmeler: function () { return dugmeler; },
      aktifDugme: function () {
        for (var i = 0; i < dugmeler.length; i++) if (dugmeler[i]._v === aktif) return dugmeler[i];
        return dugmeler[0] || null;
      },
      sec: function (d) { sec(d._v, true); }
    });

    function guncelle(v, kaydir) {
      aktif = v;
      dugmeler.forEach(function (d) {
        var bu = d._v === aktif;
        d.classList.toggle('secili', bu);
        d.setAttribute('aria-checked', String(bu));
      });
      damla.yerlestir(!!kaydir);
    }
    function sec(v, bildir) {
      var degisti = v !== aktif;
      guncelle(v, true);
      if (bildir && degisti && degisince) degisince(v);
    }
    requestAnimationFrame(function () { damla.yerlestir(false); });
    kap.ayarla = function (v) { guncelle(v, false); };
    return kap;
  };

  // ------------------------------------------------------------------ Tema + tek ana renk
  /**
   * Sakin palet (renk.js; widget'lar aynı değerleri core/Renk.java'dan alır). "renk" ayarı hazır bir anahtar ya da
   * kullanıcının eklediği "#RRGGBB" rengidir. Eklenen renk iki temada da birebir vurgu dolgusudur (--accent); zemin
   * ve panel onun tonundan türer. Okunaklılık metin rengiyle sağlanır: --accent-fg (dolgu üstü yazı: beyaz/koyu),
   * --accent-ink (vurgu renginde yazı ve ince çizgi; vurgu zemine karşı < 3:1 ise ana metin). Yumuşak tonlar
   * style.css'te --acc-rgb'den, çerçeve çizgileri --ink-rgb'den türetilir.
   */
  var R = window.EzanRenk || {
    HAZIR: [
      ['yesil', 'Yeşil', '#3B6A5B', '#8EC0AE'], ['mavi', 'Mavi', '#3A5F86', '#97B6D6'],
      ['mor', 'Mor', '#62578A', '#B5A9D8'], ['bordo', 'Bordo', '#884552', '#DBA3AC'],
      ['kehribar', 'Kehribar', '#7E5E2E', '#D5B37F'], ['antrasit', 'Antrasit', '#4C575D', '#AFB9BE']
    ],
    gecerli: function (h) { return typeof h === 'string' && /^#[0-9A-Fa-f]{6}$/.test(h); },
    oku: function (h) { return parseInt(h.slice(1), 16); },
    yaz: function (n) { return '#' + ('000000' + (n & 0xFFFFFF).toString(16).toUpperCase()).slice(-6); }
  };
  Ezan.RENKLER = R.HAZIR;
  Ezan.OZEL_EN_COK = 6;
  /** Kullanıcının eklediği renkler ("ozel_renkler": "#RRGGBB,#RRGGBB"). */
  Ezan.ozelRenkler = function () {
    return String(Ezan.ayar('ozel_renkler', '')).split(',').filter(R.gecerli).map(function (h) { return h.toUpperCase(); });
  };
  Ezan.ozelRenklerYaz = function (l) { Ezan.ayarYaz('ozel_renkler', l.join(',')); };
  /** Ayardaki ana rengin paleti ('#RRGGBB'). */
  Ezan.palet = function (ayar) {
    var k = ayar === undefined ? Ezan.ayar('renk', 'yesil') : ayar;
    if (R.palet) return R.palet(k).map(R.yaz);
    var v = b.renkVeri && b.renkVeri(k, false);
    return v ? v.p : ['#3B6A5B', '#8EC0AE', '#D5EDE4', '#EEF9F5', '#061913', '#13251F', '#3B6A5B', '#8EC0AE', '#FFFFFF', '#061913'];
  };
  var sistemKoyu = b.isSystemDark();
  function hexRgb(h) { var n = parseInt(h.slice(1), 16); return [n >> 16 & 255, n >> 8 & 255, n & 255]; }
  /** Ayarlara göre temayı uygular: data-theme, vurgu/zemin/panel değişkenleri, durum çubuğu simgeleri. */
  Ezan.temaUygula = function () {
    var tema = Ezan.ayar('tema', 'sistem');
    var koyu = tema === 'koyu' || (tema === 'sistem' && sistemKoyu);
    var renkAyar = Ezan.ayar('renk', 'yesil');
    var rv = !R.palet && b.renkVeri ? b.renkVeri(renkAyar, koyu) : null;
    var p = rv ? rv.p : Ezan.palet(renkAyar);
    var hex = koyu ? p[1] : p[0], zemin = koyu ? p[4] : p[2];
    var kok = document.documentElement;
    kok.setAttribute('data-theme', koyu ? 'dark' : 'light');
    var z = rv ? rv.z : R.zemin(R.palet(renkAyar), koyu).map(R.yaz);
    var murekkep = z[4], kart = koyu ? p[5] : p[3];
    var ink = hexRgb(murekkep).join(','), acc = hexRgb(hex).join(',');
    var st = kok.style;
    function sp(k, v) { st.setProperty(k, v); }
    sp('--leke1', hexRgb(z[0]).join(','));
    sp('--leke2', hexRgb(z[1]).join(','));
    sp('--leke3', hexRgb(z[2]).join(','));
    sp('--muted', z[3]);
    sp('--accent', hex);
    sp('--acc-rgb', acc);
    sp('--accent-fg', koyu ? p[9] : p[8]);
    sp('--accent-ink', murekkep);
    sp('--ink-rgb', ink);
    sp('--bg', zemin);
    sp('--bg-rgb', hexRgb(zemin).join(','));
    sp('--card', kart);
    sp('--card-rgb', hexRgb(kart).join(','));
    // Ayırıcılar ve hücre tonları da rengin tonundan (tema tamamen renge göre).
    sp('--line', 'rgba(' + ink + ',' + (koyu ? 0.16 : 0.14) + ')');
    sp('--line-strong', 'rgba(' + ink + ',' + (koyu ? 0.26 : 0.22) + ')');
    sp('--cell', 'rgba(' + acc + ',' + (koyu ? 0.07 : 0.05) + ')');
    sp('--cell-bas', 'rgba(' + acc + ',' + (koyu ? 0.13 : 0.10) + ')');
    var meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.setAttribute('content', zemin);
    b.setSystemBarTheme(koyu ? 'dark' : 'light');
    Ezan.emit('tema', { koyu: koyu, renk: Ezan.ayar('renk', 'yesil') });
  };
  b.on('config', function (c) {
    if (typeof c.systemDark === 'boolean' && c.systemDark !== sistemKoyu) {
      sistemKoyu = c.systemDark;
      Ezan.temaUygula();
    }
  });
  if (window.matchMedia) {
    var mq = window.matchMedia('(prefers-color-scheme: dark)');
    var mqDegisti = function () { if (!b.isNative) { sistemKoyu = mq.matches; Ezan.temaUygula(); } };
    if (mq.addEventListener) mq.addEventListener('change', mqDegisti);
  }

  // ------------------------------------------------------------------ Renk seçici (uygulamanın kendi çizimi)
  /**
   * Ezan.renkSecici({baslangic: '#RRGGBB', secince('#RRGGBB')}) — ton çubuğu + doygunluk/parlaklık alanı (canvas),
   * önizleme (açık ve koyu temanın panelinde rengin kendisiyle dolu düğme). Sistem renk penceresi (input type=color)
   * kullanılmaz.
   */
  Ezan.renkSecici = function (o) {
    var s = Ezan.sayfa({ baslik: Ezan.t(96) || 'Ana renk' });
    var hsv = rgbHsv(R.oku(o.baslangic || '#3B6A5B'));
    var alan = Ezan.el('canvas', { class: 'rs-alan', width: '300', height: '180', role: 'slider',
      'aria-label': 'Doygunluk ve parlaklık', tabindex: '0' });
    var ton = Ezan.el('canvas', { class: 'rs-ton', width: '300', height: '28', role: 'slider', 'aria-label': 'Ton',
      tabindex: '0' });
    var alanImlec = Ezan.el('div', { class: 'rs-imlec' }), tonImlec = Ezan.el('div', { class: 'rs-imlec ton' });
    var ornek = Ezan.el('div', { class: 'rs-ornek' });
    var acikOrnek = Ezan.el('span', { class: 'rs-tema acik' }), koyuOrnek = Ezan.el('span', { class: 'rs-tema koyu' });
    var kod = Ezan.el('span', { class: 'rs-kod' });
    var ekle = Ezan.el('button', { type: 'button', class: 'dugme', text: Ezan.t(109) || 'Kaydet' });
    var vazgec = Ezan.el('button', { type: 'button', class: 'dugme ikincil', text: Ezan.t(28) || 'Kapat' });
    s.govde.appendChild(Ezan.el('div', { class: 'rs' }, [
      Ezan.el('div', { class: 'rs-kap' }, [alan, alanImlec]),
      Ezan.el('div', { class: 'rs-kap' }, [ton, tonImlec]),
      Ezan.el('div', { class: 'rs-bilgi' }, [ornek, Ezan.el('div', { class: 'rs-temalar' }, [acikOrnek, koyuOrnek]), kod]),
      Ezan.el('div', { class: 'dugme-satiri' }, [ekle, vazgec])
    ]));

    function rgb() { return hsvRgb(hsv[0], hsv[1], hsv[2]); }
    function tonCiz() {
      var c = ton.getContext('2d'), g = c.createLinearGradient(0, 0, ton.width, 0);
      for (var i = 0; i <= 6; i++) g.addColorStop(i / 6, R.yaz(hsvRgb(i * 60 % 360, 1, 1)));
      c.fillStyle = g;
      c.fillRect(0, 0, ton.width, ton.height);
    }
    function alanCiz() {
      var c = alan.getContext('2d'), w = alan.width, h = alan.height;
      c.fillStyle = R.yaz(hsvRgb(hsv[0], 1, 1));
      c.fillRect(0, 0, w, h);
      var beyaz = c.createLinearGradient(0, 0, w, 0);
      beyaz.addColorStop(0, '#FFFFFF'); beyaz.addColorStop(1, 'rgba(255,255,255,0)');
      c.fillStyle = beyaz; c.fillRect(0, 0, w, h);
      var siyah = c.createLinearGradient(0, 0, 0, h);
      siyah.addColorStop(0, 'rgba(0,0,0,0)'); siyah.addColorStop(1, '#000000');
      c.fillStyle = siyah; c.fillRect(0, 0, w, h);
    }
    function guncelle() {
      var hex = R.yaz(rgb()), p = Ezan.palet(hex);
      alanImlec.style.left = (hsv[1] * 100) + '%';
      alanImlec.style.top = ((1 - hsv[2]) * 100) + '%';
      alanImlec.style.background = hex;
      tonImlec.style.left = (hsv[0] / 360 * 100) + '%';
      tonImlec.style.background = R.yaz(hsvRgb(hsv[0], 1, 1));
      ornek.style.background = hex;
      // Önizleme: her temanın panelinde, rengin kendisiyle dolu düğme (üstündeki yazı okunur renkte seçilir).
      temaOrnek(acikOrnek, p[3], p[0], p[8], 'Açık');
      temaOrnek(koyuOrnek, p[5], p[1], p[9], 'Koyu');
      kod.textContent = hex;
      alan.setAttribute('aria-valuetext', hex);
      ton.setAttribute('aria-valuetext', Math.round(hsv[0]) + '°');
    }
    function temaOrnek(kutu, panel, vurgu, yazi, ad) {
      kutu.style.background = panel;
      kutu.textContent = '';
      var hap = Ezan.el('span', { class: 'rs-hap', text: ad });
      hap.style.background = vurgu;
      hap.style.color = yazi;
      kutu.appendChild(hap);
    }
    function surukle(el, fn) {
      function konum(e) {
        var r = el.getBoundingClientRect();
        var x = Math.max(0, Math.min(1, (e.clientX - r.left) / r.width));
        var y = Math.max(0, Math.min(1, (e.clientY - r.top) / r.height));
        fn(x, y);
        guncelle();
      }
      var basili = false;
      el.addEventListener('pointerdown', function (e) {
        basili = true;
        if (el.setPointerCapture) el.setPointerCapture(e.pointerId);
        konum(e);
        e.preventDefault();
      });
      el.addEventListener('pointermove', function (e) { if (basili) konum(e); });
      el.addEventListener('pointerup', function () { basili = false; });
      el.addEventListener('pointercancel', function () { basili = false; });
    }
    surukle(alan, function (x, y) { hsv[1] = x; hsv[2] = 1 - y; });
    surukle(ton, function (x) { hsv[0] = Math.min(359.9, x * 360); alanCiz(); });
    // Klavye: oklar.
    alan.addEventListener('keydown', function (e) {
      var d = { ArrowLeft: [-0.02, 0], ArrowRight: [0.02, 0], ArrowUp: [0, 0.02], ArrowDown: [0, -0.02] }[e.key];
      if (!d) return;
      hsv[1] = Math.max(0, Math.min(1, hsv[1] + d[0])); hsv[2] = Math.max(0, Math.min(1, hsv[2] + d[1]));
      guncelle(); e.preventDefault();
    });
    ton.addEventListener('keydown', function (e) {
      var d = { ArrowLeft: -3, ArrowRight: 3 }[e.key];
      if (!d) return;
      hsv[0] = (hsv[0] + d + 360) % 360; alanCiz(); guncelle(); e.preventDefault();
    });
    ekle.addEventListener('click', function () { s.kapat(); o.secince(R.yaz(rgb())); });
    vazgec.addEventListener('click', function () { s.kapat(); });
    tonCiz(); alanCiz(); guncelle();
    return s;
  };
  function hsvRgb(h, s, v) {
    var c = v * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = v - c, r, g, b;
    if (h < 60) { r = c; g = x; b = 0; } else if (h < 120) { r = x; g = c; b = 0; }
    else if (h < 180) { r = 0; g = c; b = x; } else if (h < 240) { r = 0; g = x; b = c; }
    else if (h < 300) { r = x; g = 0; b = c; } else { r = c; g = 0; b = x; }
    function k(t) { return Math.round((t + m) * 255); }
    return k(r) << 16 | k(g) << 8 | k(b);
  }
  function rgbHsv(n) {
    var r = (n >> 16 & 255) / 255, g = (n >> 8 & 255) / 255, b = (n & 255) / 255;
    var mx = Math.max(r, g, b), mn = Math.min(r, g, b), d = mx - mn, h = 0;
    if (d) {
      if (mx === r) h = 60 * (((g - b) / d) % 6); else if (mx === g) h = 60 * ((b - r) / d + 2); else h = 60 * ((r - g) / d + 4);
      if (h < 0) h += 360;
    }
    return [h, mx ? d / mx : 0, mx];
  }

  // ------------------------------------------------------------------ Dinamik Kristal Sağ El logosu
  /** 19 fasetli Kristal Sağ El SVG metni döndürür (launcher ikonuyla aynı katmanlı faset geometrisi). */
  Ezan.logoSvg = function () {
    return '<svg viewBox="0 0 108 108" aria-hidden="true">' +
      '<defs><linearGradient id="klb" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#2B5B4C"/><stop offset="100%" stop-color="#0E201A"/></linearGradient>' +
      '<radialGradient id="klg" cx="39%" cy="33%" r="63%"><stop offset="0%" stop-color="#95E3C8" stop-opacity=".34"/><stop offset="100%" stop-color="#95E3C8" stop-opacity="0"/></radialGradient></defs>' +
      '<rect width="108" height="108" rx="24" fill="url(#klb)"/><rect width="108" height="108" rx="24" fill="url(#klg)"/>' +
      '<path d="M39 38l-3-12 7 1 5-8 6 6 5-3 5 8 6 1 4 9 4 12 1 18-9 19-17 0-9-12-16-18 5-6 13 9-1-10z" fill="#4F9E84"/>' +
      '<g fill="#fff">' +
      '<path d="M39 38l-3-12 7 1 4 6zM46 62l-13-9-5 6z" opacity=".96"/>' +
      '<path d="M45 52l-6-14 8-5 7 15zM56 31l-2-6 5-3z" opacity=".82"/>' +
      '<path d="M47 33l-4-6 5-8z" opacity=".9"/>' +
      '<path d="M47 33l1-14 6 6 2 6zM63 46l-7-15 9 3 6 14z" opacity=".56"/>' +
      '<path d="M54 48l-7-15 9-2 7 15zM60 68l-7 21-9-12 2-15z" opacity=".27"/>' +
      '<path d="M45 52l9-4 6 20-14-6z" opacity=".7"/>' +
      '<path d="M54 48l9-2-3 22z" opacity=".13"/></g>' +
      '<g fill="#000">' +
      '<path d="M65 34l-1-4 6 1 4 9zM71 48l7 4 1 18-19-2zM60 68l10 21-17 0z" opacity=".26"/>' +
      '<path d="M60 68l19 2-9 19z" opacity=".49"/></g>' +
      '<g fill="none" stroke-linecap="round" stroke-linejoin="round">' +
      '<path d="M45 52l-6-14-3-12 7 1 5-8M46 62l-13-9-5 6" stroke="rgba(255,255,255,.86)" stroke-width=".9"/>' +
      '<path d="M54 48l-7-15-4-6M63 46l-7-15-2-6M71 48l-6-14-1-4" stroke="rgba(10,20,18,.28)" stroke-width=".95"/>' +
      '<path d="M39 38l8-5 9-2 9 3 9 6" stroke="rgba(255,255,255,.62)" stroke-width=".75"/></g></svg>';
  };

  // ------------------------------------------------------------------ Modül kaydı (bkz. moduller.js)
  Ezan._moduller = {};
  /**
   * Ezan.modul({id, baslik, ikon (SVG metni), olustur(kok), goster(), gizle(), geri() → bool})
   * Modül dosyası (moduller/<id>.js) yalnız bunu çağırır; kabuk (uygulama.js) gerisini yapar.
   */
  Ezan.modul = function (m) { Ezan._moduller[m.id] = m; };
})();
