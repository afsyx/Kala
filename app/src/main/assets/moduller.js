/*
 * moduller.js — MODÜL KAYIT NOKTASI (tek yer). Ayrıntı: docs/MODULLER.md
 *
 * Yeni bir modül (ör. Zikirmatik, Kur'an) eklemek için:
 *   1. assets/moduller/<id>.js dosyasını yazın; içinde yalnız Ezan.modul({...}) çağrılır.
 *   2. <id>'yi aşağıdaki listeye, alt gezinmede görünmesini istediğiniz sıraya ekleyin.
 * Kabuk (uygulama.js), index.html ve diğer modüller değişmez.
 *
 * Listedeki ilk modül "ana sekme"dir: başka sekmedeyken Geri önce ona döner.
 */
window.EZAN_MODULLER = ['vakitler', 'imsakiye', 'kible', 'ayarlar'];

(function () {
  'use strict';
  // Modül dosyalarını sırayla yükle, en son kabuğu başlat. async=false: eklenme sırasıyla çalışır.
  // (Klasik script; index.html tarayıcıda file:// ile de açılabilir.)
  var dosyalar = window.EZAN_MODULLER.map(function (id) { return 'moduller/' + id + '.js'; });
  dosyalar.push('uygulama.js');
  dosyalar.forEach(function (src) {
    var s = document.createElement('script');
    s.src = src;
    s.async = false;
    s.onerror = function () { console.error('Modül yüklenemedi: ' + src); };
    document.head.appendChild(s);
  });
})();
