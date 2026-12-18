// assets/renk.js ile core/Renk.java aynı paleti üretiyor mu (bağımlılıksız). Önce ./gradlew coreTest çalışmalı
// (vektör dosyasını yazar). Çalıştırma (repo kökünden): node app/src/coreTest/js/renk_test.js
'use strict';
const fs = require('fs');
const path = require('path');
const app = path.join(__dirname, '../../..');
const ctx = {};
new Function('window', fs.readFileSync(path.join(app, 'src/main/assets/renk.js'), 'utf8'))(ctx);
const R = ctx.EzanRenk;
let hata = 0, sayi = 0;
function esit(b, g, m) { sayi++; if (b !== g) { hata++; if (hata < 20) console.log('HATA', m, 'beklenen', b, 'gelen', g); } }

// 1) Hazır palet Java ile aynı.
const java = fs.readFileSync(path.join(app, 'src/main/java/org/ezancr/app/core/Renk.java'), 'utf8');
R.HAZIR.forEach(function (h) {
  const satir = '{' + h.map(function (x) { return '"' + x + '"'; }).join(', ') + '}';
  esit(true, java.indexOf(satir) >= 0, 'Renk.java HAZIR satırı: ' + satir);
});
// 2) Türetme: coreTest'in yazdığı vektörlerle birebir.
const v = fs.readFileSync(path.join(app, 'build/coreTest/renk_vektorleri.csv'), 'utf8').trim().split('\n').slice(1);
v.forEach(function (s) {
  const a = s.split(',');
  const p = R.turet(R.oku(a[0])).map(R.yaz);
  esit(a.slice(1).join(','), p.join(','), a[0]);
});
esit(true, v.length >= 4096, 'vektör sayısı ' + v.length);
// 3) Ayar okuma.
esit('#3B6A5B', R.yaz(R.palet('yesil')[0]), 'yesil');
esit('#3B6A5B', R.yaz(R.palet('bilinmeyen')[0]), 'varsayılan');
esit('#FFFF00', R.yaz(R.palet('#ffff00')[0]), 'özel renk ayarı birebir (açık)');
esit('#FFFF00', R.yaz(R.palet('#ffff00')[1]), 'özel renk ayarı birebir (koyu)');
// 4) Hazır renklerin metin renkleri Java ile aynı (vektör dosyası yalnız özel renkleri taşır).
R.HAZIR.forEach(function (h) {
  const p = R.palet(h[0]).map(R.yaz);
  esit(10, p.length, h[0] + ' uzunluk');
  esit([h[2], h[3], '#FFFFFF', h[6]].join(','), [p[6], p[7], p[8], p[9]].join(','), h[0] + ' metin renkleri');
});
// 5) Kullanıcı örnekleri.
esit('#0A1F5C,#0A1F5C,#0A1F5C,#E3E6E4,#FFFFFF,#FFFFFF', R.turet(0x0A1F5C).filter(function (x, i) {
  return [0, 1, 6, 7, 8, 9].indexOf(i) >= 0; }).map(R.yaz).join(','), 'lacivert');
// 6) Uygulama zemini: coreTest'in yazdığı vektörlerle birebir.
const zv = fs.readFileSync(path.join(app, 'build/coreTest/renk_zemin_vektorleri.csv'), 'utf8').trim().split('\n').slice(1);
zv.forEach(function (s) {
  const a = s.split(',');
  const p = R.gecerli(a[0]) ? R.turet(R.oku(a[0])) : R.palet(a[0]);
  esit(a.slice(1).join(','), R.zemin(p, false).concat(R.zemin(p, true)).map(R.yaz).join(','), 'zemin ' + a[0]);
});
esit(true, zv.length >= 4096, 'zemin vektör sayısı ' + zv.length);
console.log((hata ? 'BAŞARISIZ' : 'TAMAM') + ': ' + (sayi - hata) + '/' + sayi + ' (' + v.length + ' renk)');
process.exit(hata ? 1 : 0);
