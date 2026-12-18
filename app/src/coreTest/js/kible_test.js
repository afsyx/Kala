// Kıble modülünün açı matematiği (assets/moduller/kible.js) için bağımlılıksız test.
// Çalıştırma (repo kökünden): node app/src/coreTest/js/kible_test.js
'use strict';
const fs = require('fs');
const path = require('path');
const kaynak = fs.readFileSync(path.join(__dirname, '../../main/assets/moduller/kible.js'), 'utf8');
const window = { bridge: {}, Ezan: { el() {}, modul() {} } };
new Function('window', kaynak)(window);
const M = window.Ezan.kibleMat;
let hata = 0, sayi = 0;
function yakin(b, g, m) { sayi++; if (Math.abs(b - g) > 1e-9) { hata++; console.log('HATA', m, 'beklenen', b, 'gelen', g); } }

yakin(2, M.fark(1, 359), '359→1');
yakin(-2, M.fark(359, 1), '1→359');
yakin(-180, M.fark(180, 0), 'tam karşı');
yakin(10, M.fark(-350, 0), 'negatif girdi');
// 359↔1 salınımında kadranın açılmış açısı: her adım ≤ 2°, mod 360 ham açıya eşit, toplam sapma küçük.
const dizi = [355, 357, 359, 1, 3, 1, 359, 357, 359, 1, 2, 0, 358];
let a = M.ilerlet(0, dizi[0]), enb = 0;
yakin(-5, a, 'ilk yerleştirme kısa yoldan (355 → −5)');
for (let i = 1; i < dizi.length; i++) {
  const y = M.ilerlet(a, dizi[i]);
  enb = Math.max(enb, Math.abs(y - a));
  a = y;
  yakin(dizi[i], M.normalize(a), 'mod 360 adım ' + i);
}
sayi++; if (enb > 2 + 1e-9) { hata++; console.log('HATA en büyük adım', enb); }
yakin(-2, a, 'son açılmış değer');
// Tam turlar birikir ama ters dönmez: 0→350 adım adım 10° → açılmış 350, sonra 360 = 360.
let t = 0; for (let k = 10; k <= 720; k += 10) t = M.ilerlet(t, k % 360);
yakin(720, t, 'iki tam tur ileri');
console.log('Toplam ' + sayi + ' kontrol: ' + (sayi - hata) + ' geçti, ' + hata + ' başarısız');
process.exit(hata ? 1 : 0);
