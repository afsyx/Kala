/* dil.js — 79 dil ve RTL desteği (Dil.java / diller.dat). */
(function () {
  'use strict';
  var b = window.bridge;
  var Ezan = window.Ezan = window.Ezan || {};
  var v = b.dilVerisi ? b.dilVerisi() : null;
  var metinler = (v && v.metinler) || [];
  var kod = (v && v.kod) || 'tr';
  var ayar = (v && v.ayar) || '';
  var rtl = !!(v && v.rtl);
  var diller = (v && v.diller) || [['tr', 'Türkçe']];

  Ezan.t = function (id, a0, a1) {
    var s = metinler[id] || '';
    if (a0 !== undefined) s = s.replace('{0}', String(a0));
    if (a1 !== undefined) s = s.replace('{1}', String(a1));
    return s;
  };
  Ezan.dilKodu = function () { return kod; };
  Ezan.dilAyari = function () { return ayar; };
  Ezan.rtl = function () { return rtl; };
  Ezan.dilListesi = function () { return diller; };
  Ezan.dilUygula = function () {
    document.documentElement.lang = kod;
    document.documentElement.dir = rtl ? 'rtl' : 'ltr';
    if (metinler.length >= 6) {
      Ezan.VAKITLER = metinler.slice(0, 6);
    }
  };
  Ezan.dilUygula();
})();
