// assets/mock.js'teki Hicri motoru (JS kopyası) ile core/HicriMotoru.java aynı ay başlarını veriyor mu.
// Önce ./gradlew coreTest çalışmalı (build/coreTest/hicri_vektorleri.csv'yi yazar; 2000–2060, 742+ ay).
// Çalıştırma (repo kökünden): node app/src/coreTest/js/hicri_test.js
'use strict';
const fs = require('fs');
const path = require('path');
const app = path.join(__dirname, '../../..');
const mock = fs.readFileSync(path.join(app, 'src/main/assets/mock.js'), 'utf8');
const a = mock.indexOf('// ---- Hicri motoru BAŞI'), b = mock.indexOf('// ---- Hicri motoru SONU');
if (a < 0 || b < 0) { console.log('BAŞARISIZ: mock.js motor işaretleri yok'); process.exit(1); }
const HM = new Function(mock.slice(a, b) + '\nreturn HM;')();
let hata = 0, sayi = 0;
function esit(beklenen, gelen, m) { sayi++; if (beklenen !== gelen) { hata++; if (hata < 20) console.log('HATA', m, 'beklenen', beklenen, 'gelen', gelen); } }
function gunNo(s) { const p = s.split('-'); return Date.UTC(+p[0], +p[1] - 1, +p[2]) / 864e5; }

const v = fs.readFileSync(path.join(app, 'build/coreTest/hicri_vektorleri.csv'), 'utf8').trim().split('\n').slice(1);
const t0 = Date.now();
v.forEach(function (s) { const x = s.split(','); esit(gunNo(x[1]), HM.ayBasi(+x[0]), 'ay başı k=' + x[0]); });
const ms = Date.now() - t0;
esit(true, v.length >= 742, 'vektör sayısı ' + v.length);
// Resmî tablo (test verisi): her ay başı ve bir gün önce/sonra Hicri tarih.
const ref = path.join(app, '../referans/hijri_months.csv');
const csv = fs.existsSync(ref) ? fs.readFileSync(ref, 'utf8').trim().split('\n').slice(1) : [];
csv.forEach(function (s) {
  const x = s.split(','), g = gunNo(x[3]);
  esit(x[0] + '-' + x[1] + '-1', HM.hicri(g).join('-'), 'resmî ' + x[3]);
});
console.log((hata ? 'BAŞARISIZ' : 'TAMAM') + ': ' + (sayi - hata) + '/' + sayi + ' (' + v.length + ' ay, ' + csv.length +
  ' resmî ay başı; ' + ms + ' ms)');
process.exit(hata ? 1 : 0);
