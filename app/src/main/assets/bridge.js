/*
 * bridge.js — yerel kabuk ile arayüz arasındaki tek geçit.
 *
 * Android içinde: WebView'a eklenen `window.Android` (@JavascriptInterface, AppBridge.java) kullanılır.
 * Tarayıcıda (index.html doğrudan açıldığında): aynı arayüzü taklit eden mock.js (window.EzanMock) kullanılır.
 * Klasik <script> (ES modülü değil): index.html file:// ile de açılabilsin diye.
 *
 * ---- window.bridge API (yerelde hepsi eşzamanlı; JSON çözümlemesi burada yapılır) ----
 *   isNative                       true: Android, false: tarayıcı mock'u
 *   getAppVersion()                "0.1.0"
 *   getInsets()                    {top,right,bottom,left} CSS px
 *   isSystemDark()                 bool
 *   animasyonKapali()              bool: Android "Animasyonları kaldır" açık (mock: ?hareket=0)
 *   setSystemBarTheme('light'|'dark')
 *   ayarlar()                      {anahtar: "değer", …}  (kalıcı; SharedPreferences)
 *   ayarYaz(anahtar, değer)        bool  (değer '' / null → siler)
 *   ilceler()                      [{id,il,ad,enlem,boylam[,ust]}, …]  tr-TR sıralı (il, ilçe); ust: birleşik ilçenin
 *                                  vakit aldığı il merkezi kaydı (ör. Çankaya → 9206)
 *   ilceAra(sorgu)                 aynı biçim; İ/ı/şapka duyarsız (çekirdek IlceAraci)
 *   ilce(id)                       {…} | null
 *   durum(ilceId, simdiMs)         {ok, ilce, tarih, hicri{yil,ay,gun,ayAdi,yaklasik}, vakitler[6], aktif, aktifGun,
 *                                   aktifBaslangic, siradaki, siradakiGun, hedef(ms), veri} | {ok:false, hata}
 *                                   (veri: bugünün vakitleri içe aktarılan dosyadan; değilse yerleşik motordan)
 *   gunler(ilceId, 'YYYY-AA-GG', 'YYYY-AA-GG')  {ok, gunler:[{tarih,hicri,vakitler,veri}]}
 *   ramazan(simdiMs)               {baslangic, bitis, hicriYil, yaklasik, buton (ana ekranda İmsakiye düğmesi)}
 *   veriOzeti(ilceId)              {kumeler:[{aciklama,baslangic,bitis,ilceSayisi,hicri}], ilceSonGun, katalog,
 *                                   hicriKesinSon, uyarilar}
 *   jsonIceAktar()                 SAF dosya seçici → olay 'iceAktarim'
 *   konumIzni()                    'verildi' | 'yok'
 *   konumBul()                     gerekirse izin ister → olay 'konum'
 *   konumTakipDurumu()             {acik, onPlan, arkaPlan, arkaPlanAyri (Android 10+), ayarSayfasi (Android 11+),
 *                                   servis, hassas, son (ms), degisim (ms)}   konuma göre kullanım
 *   konumIzniIste('on'|'arka')     ön plan / arka plan konum izni → olay 'konumIzni'
 *   konumTakipGuncelle(zorla)      güncel konumla ilçeyi şimdi günceller → olay 'konumTakip'
 *   uyariDurumu()                  {bildirim:'verildi'|'yok', kesin:bool, pilKisitli:bool, tamEkran:bool}
 *                                  (tamEkran: Android 14+ tam ekran bildirim izni; eski sürümlerde true)
 *   sesListesi(alarm, fn)          fn({varsayilan:'<ad>', ozel:[{uri,ad}], gruplar:[{ad, sesler:[{uri, ad}]}]})
 *   sesAdi(uri, alarm)             seçili uyarı sesinin adı ('Varsayılan' ya da ad)
 *   sesDinle(uri, alarm) / sesDurdur()  ön dinleme (Ses: ≤2 sn bildirim; Alarm: ≤5 sn alarm) → olay 'sesDinleme'
 *   sesDosyasiEkle()               SAF ses dosyası seçici → olay 'sesEkleme'
 *   sesDosyasiSil(uri)             eklenen özel sesi siler (bool)
 *   bildirimIzniIste()             yalnız kullanıcı bir uyarıyı/kalıcı bildirimi açınca → olay 'bildirimIzni'
 *   ayarEkraniAc('bildirim'|'kesin'|'pil'|'uygulama'|'konum'|'tamEkran')   sistem ayar ekranı (bildirimler / Alarmlar ve
 *                                  hatırlatıcılar / pil / uygulama bilgisi-izinler / cihaz konum ayarı)
 *   kibleBaslat(enlem, boylam)     {sensor:'donus'|'ivme-manyetik'|'yok', kible, sapma} → sonra olay 'kible'
 *   kibleDurdur()                  sensör dinleyicisini kapatır (Kıble sekmesinden çıkınca)
 *   dokunsal()                     kısa dokunsal tık (sekme göstergesi sürüklenirken)
 *   simdi()                        şimdiki an (ms); mock'ta ?simdi= ile kaydırılabilir
 *   on(tür, fn) → off              olaylar: insets, resume, config, konum, iceAktarim, bildirimIzni, kible,
 *                                  ayar, konumIzni, konumTakip, sesDinleme
 *   onBack(fn) → off               LIFO geri yığını; fn true dönerse Geri işlenmiştir
 *
 * ---- Olay verileri ----
 *   konum:      {durum:'araniyor'} | {durum:'tamam', eski, enYakin:{ilce, mesafeKm}} |
 *               {durum:'reddedildi'|'kapali'|'zaman-asimi'}      (koordinat JS'e verilmez)
 *   iceAktarim: {bekle:true} | {iptal:true} | {ok:true, aciklama, baslangic, bitis, ilceSayisi} |
 *               {ok:false, hata, ayrintilar[]}
 *   bildirimIzni: {durum:'verildi'|'reddedildi'}
 *   ayar:       {anahtar}   yerel taraf bir ayarı değiştirdi (ör. konuma göre kullanımda "ilce"); JS yeniden okur
 *   konumIzni:  {tur:'on'|'arka', durum:<konumTakipDurumu>}
 *   konumTakip: {sonuc:'degisti'|'ayni'|'kapali'|'izin-yok'|'zaman-asimi', durum:<konumTakipDurumu>}
 *   kible:      {yon (Coğrafi Kuzey'e göre, yumuşatılmış), hizali, dogruluk (SENSOR_STATUS_*), kalibrasyon, parazit,
 *               alan (µT; -1 bilinmiyor), egik}   — en çok ~25 Hz, yalnız değişince
 *
 * window.app — yerel kabuğun çağırdığı giriş noktaları: onBack, _nativeInsets, _nativeResume, _nativeConfig,
 * _nativeEvent(tür, veri).
 */
(function () {
  'use strict';

  var hasNative = typeof window.Android === 'object' && window.Android !== null;
  var mock = window.EzanMock;

  function createShellMock() {
    var params = new URLSearchParams(window.location.search);
    var insets = null;
    var raw = params.get('insets');
    if (raw) {
      var p = raw.split(',').map(Number);
      if (p.length === 4 && p.every(function (n) { return isFinite(n) && n >= 0; })) {
        insets = { top: p[0], right: p[1], bottom: p[2], left: p[3] };
      }
    }
    var dark = params.has('dark')
      ? params.get('dark') === '1'
      : !!(window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
    var m = {
      getAppVersion: function () { return '0.0.0-tarayici'; },
      saatFarkiMs: function () { return 10800000; },
      sonHata: function () { return ''; },
      getInsets: function () { return insets ? JSON.stringify(insets) : 'null'; },
      isSystemDark: function () { return dark; },
      animasyonKapali: function () { return params.get('hareket') === '0'; },
      setSystemBarTheme: function (theme) { console.log('[mock] sistem çubuğu teması:', theme); }
    };
    var veri = mock ? mock.api : {};
    Object.keys(veri).forEach(function (k) { m[k] = veri[k]; });
    return m;
  }

  var api = hasNative ? window.Android : createShellMock();
  var saatFarki = !hasNative && mock ? mock.saatFarki : 0;

  // ------------------------------------------------------------------ Olaylar
  var listeners = { insets: [], resume: [], config: [], konum: [], bildirimIzni: [], kible: [],
    ayar: [], konumIzni: [], konumTakip: [], sesDinleme: [], sesListesi: [], sesEkleme: [] };

  function on(type, fn) {
    var list = listeners[type];
    if (!list) throw new Error('Bilinmeyen olay: ' + type);
    list.push(fn);
    return function off() {
      var i = list.indexOf(fn);
      if (i >= 0) list.splice(i, 1);
    };
  }

  function emit(type, data) {
    (listeners[type] || []).slice().forEach(function (fn) {
      try { fn(data); } catch (e) { console.error(e); }
    });
  }

  // ------------------------------------------------------------------ Güvenli alan
  var currentInsets = { top: 0, right: 0, bottom: 0, left: 0 };

  function applyInsets(i) {
    if (!i) return;
    currentInsets = {
      top: +i.top || 0, right: +i.right || 0, bottom: +i.bottom || 0, left: +i.left || 0
    };
    var s = document.documentElement.style;
    s.setProperty('--safe-top', currentInsets.top + 'px');
    s.setProperty('--safe-right', currentInsets.right + 'px');
    s.setProperty('--safe-bottom', currentInsets.bottom + 'px');
    s.setProperty('--safe-left', currentInsets.left + 'px');
    // Açık klavyenin yüksekliği (Android 11+; alt sayfalar klavyenin üstünde kalsın diye).
    s.setProperty('--klavye', (+i.klavye || 0) + 'px');
    emit('insets', currentInsets);
  }

  function parse(s, yedek) {
    try { var v = JSON.parse(s); return v === undefined ? yedek : v; } catch (e) { return yedek; }
  }

  // ------------------------------------------------------------------ Geri hareketi
  var backStack = [];

  function onBack(fn) {
    backStack.push(fn);
    return function off() {
      var i = backStack.lastIndexOf(fn);
      if (i >= 0) backStack.splice(i, 1);
    };
  }

  function handleBack() {
    for (var i = backStack.length - 1; i >= 0; i--) {
      try {
        if (backStack[i]() === true) return true;
      } catch (e) { console.error(e); }
    }
    return false; // işlenmedi → yerel kabuk uygulamayı arka plana alır
  }

  // ------------------------------------------------------------------ Ekrana dönüş
  var lastResume = 0;
  function fireResume(source) {
    var now = Date.now();
    if (now - lastResume < 300) return;
    lastResume = now;
    emit('resume', { source: source });
  }

  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible') fireResume('visibility');
  });

  // ------------------------------------------------------------------ Dışa açılan API
  window.bridge = {
    isNative: hasNative,
    getAppVersion: function () { return String(api.getAppVersion()); },
    sonHata: function () { return api.sonHata ? String(api.sonHata()) : ''; },
    getInsets: function () { return currentInsets; },
    isSystemDark: function () { return !!api.isSystemDark(); },
    animasyonKapali: function () { return !!(api.animasyonKapali && api.animasyonKapali()); },
    setSystemBarTheme: function (theme) { api.setSystemBarTheme(theme === 'dark' ? 'dark' : 'light'); },

    ayarlar: function () { return parse(api.ayarlar(), {}) || {}; },
    ayarYaz: function (k, v) { return !!api.ayarYaz(String(k), v == null ? '' : String(v)); },

    ilceler: function () { return parse(api.ilceler(), []); },
    ilceAra: function (q) { return parse(api.ilceAra(String(q || '')), []); },
    ilce: function (id) { return id ? parse(api.ilce(String(id)), null) : null; },
    durum: function (id, ms) { return parse(api.durum(String(id || ''), +ms), { ok: false, hata: 'Köprü hatası' }); },
    gunler: function (id, b, e) { return parse(api.gunler(String(id || ''), b, e), { ok: false, hata: 'Köprü hatası' }); },
    saatFarkiMs: function (id, ms) { return api.saatFarkiMs(id || '', +ms); },
    ramazan: function (ms) { return parse(api.ramazan(+ms), null); },
    konumIzni: function () { return String(api.konumIzni()); },
    konumBul: function () { api.konumBul(); },
    konumTakipDurumu: function () {
      return parse(api.konumTakipDurumu(), null) || { acik: false, onPlan: false, arkaPlan: false, arkaPlanAyri: false,
        ayarSayfasi: false, servis: false, hassas: false, son: 0, degisim: 0 };
    },
    konumIzniIste: function (tur) { api.konumIzniIste(tur === 'arka' ? 'arka' : 'on'); },
    konumTakipGuncelle: function (zorla) { api.konumTakipGuncelle(!!zorla); },
    dilVerisi: function () { return api.dilVerisi ? JSON.parse(api.dilVerisi()) : null; },
    dilSec: function (kod) { return api.dilSec ? JSON.parse(api.dilSec(kod || '')) : null; },
    renkVeri: function (ayar, koyu) { return api.renkVeri ? parse(api.renkVeri(String(ayar || 'yesil'), !!koyu), null) : null; },
    uyariDurumu: function () {
      var d = parse(api.uyariDurumu(), null) || { bildirim: 'yok', kesin: false, pilKisitli: false };
      if (typeof d.tamEkran !== 'boolean') d.tamEkran = true;
      return d;
    },
    sesListesi: function (alarm, fn) {
      var off = on('sesListesi', function (d) { off(); fn(d || { varsayilan: '', ozel: [], gruplar: [] }); });
      if (api.sesListesiIste) api.sesListesiIste(!!alarm);
    },
    sesAdi: function (uri, alarm) { return api.sesAdi ? String(api.sesAdi(String(uri || ''), !!alarm)) : 'Varsayılan'; },
    sesDinle: function (uri, alarm) { if (api.sesDinle) api.sesDinle(String(uri || ''), !!alarm); },
    sesDurdur: function () { if (api.sesDurdur) api.sesDurdur(); },
    sesDosyasiEkle: function () { if (api.sesDosyasiEkle) api.sesDosyasiEkle(); },
    sesDosyasiSil: function (uri) { return !!(api.sesDosyasiSil && api.sesDosyasiSil(String(uri || ''))); },
    bildirimIzniIste: function () { api.bildirimIzniIste(); },
    ayarEkraniAc: function (tur) { api.ayarEkraniAc(String(tur)); },
    kibleBaslat: function (enlem, boylam) {
      return parse(api.kibleBaslat(+enlem, +boylam), { sensor: 'yok' }) || { sensor: 'yok' };
    },
    kibleDurdur: function () { api.kibleDurdur(); },
    dokunsal: function () { if (api.dokunsal) api.dokunsal(); },

    simdi: function () { return Date.now() + saatFarki; },
    on: on,
    onBack: onBack
  };

  var app = window.app || (window.app = {});
  app.onBack = handleBack;
  app._nativeInsets = applyInsets;
  app._nativeResume = function () { fireResume('native'); };
  app._nativeConfig = function (c) { emit('config', c || {}); };
  app._nativeEvent = function (type, data) { emit(type, data); };

  if (!hasNative) {
    document.addEventListener('keydown', function (e) {
      if (e.key === 'Escape' && !handleBack()) {
        console.log('[mock] Geri işlenmedi: Android\'de uygulama burada arka plana alınırdı.');
      }
    });
  }

  applyInsets(parse(api.getInsets(), null));
})();
