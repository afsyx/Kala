# Widget düzenlerini (app/src/main/res/layout/widget_*.xml) yazar. Kullanım: python3 -I scripts/widget_duzenleri.py app/src/main/res/layout
# Şeffaf (WS.*) kopyaları derlemede Gradle üretir (app/build.gradle → widgetSeffafDuzenleri).
import os, sys
OUT = sys.argv[1]
NS = ('xmlns:android="http://schemas.android.com/apk/res/android"\n    '
      'xmlns:tools="http://schemas.android.com/tools" tools:ignore="NestedWeights,DisableBaselineAlignment,Orientation"')
HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<!-- {yorum} -->\n'

def tv(id_, style, w='match_parent', h='0dp', weight=None, extra=''):
    wt = f' android:layout_weight="{weight}"' if weight is not None else ''
    return (f'<TextView android:id="@+id/{id_}" style="@style/{style}" android:layout_width="{w}" '
            f'android:layout_height="{h}"{wt}{extra} />')

# Geri sayımı yürüten (Ayar "widget_sayac"): her düzenin üç varyantı yazılır.
#   uygulama (ad soneki yok): düz metin TextView; DakikaAlici dakikada bir yeniler ("7 sa 49 dk").
#   sistem   (_sn)          : Chronometer (geri sayım); sistem işletir, uygulama uyanmaz.
#   kapali   (_yok)         : geri sayım alanı yok; yerini sıradaki vaktin saati (w_saat) alır.
MOD = ''

def sayac(id_, style, w='match_parent', h='0dp', weight=None, extra=''):
    """Geri sayım alanı: aynı düzende hem TextView (w_kalan) hem Chronometer (w_kalan_sn) bulunur."""
    wt = f' android:layout_weight="{weight}"' if weight is not None else ''
    return (f'<TextView android:id="@+id/{id_}" style="@style/{style}" android:layout_width="{w}" '
            f'android:layout_height="{h}"{wt}{extra} />\n        '
            f'<Chronometer android:id="@+id/{id_}_sn" style="@style/{style}" android:layout_width="{w}" '
            f'android:layout_height="{h}"{wt}{extra} android:countDown="true" android:visibility="gone" />')

# Zemin ve vurgu çalışma anında renklenir: beyaz şekil çizimleri ImageView katmanlarında
# setColorFilter + setImageAlpha ile boyanır (ikisi de API 26+ @RemotableViewMethod; API 28'de de çalışır).
def katman(id_, cizim):
    return (f'<ImageView android:id="@+id/{id_}" android:layout_width="match_parent" '
            f'android:layout_height="match_parent" android:src="@drawable/{cizim}" android:scaleType="fitXY" '
            f'android:importantForAccessibility="no" tools:ignore="ContentDescription" />')

# Android 12+: zemin ve çizgi ImageView boyamasına bağlı değil. Bazı başlatıcılar (HyperOS 4: RemoteViews'u
# kendi çeviricisiyle çiziyor) setColorFilter'ı uygulamıyor; en temel çağrı olan setInt("setBackgroundColor") ile
# boyanan düz FrameLayout katmanları kullanılır. Köşe: kesim çizimli (saydam, yuvarlak) kapta clipToOutline (XML
# özniteliği API 31+). Çizgi = dış katman (çizgi rengi) + 1 dp içerde kırpılmış iç katman (zemin rengi).
# API 26–30 eski yolu (ImageView + setColorFilter) kullanır; Widgetlar hangisinin görüneceğini seçer.
def duz(id_, ic, r, gizli):
    g = ' android:visibility="gone"' if gizli else ''
    return (f'<FrameLayout android:id="@+id/{id_}" android:layout_width="match_parent" '
            f'android:layout_height="match_parent"{g} tools:ignore="UselessParent">\n        '
            f'<FrameLayout android:layout_width="match_parent" android:layout_height="match_parent" '
            f'android:layout_margin="1dp" android:background="@drawable/wr_dolgu{r}" '
            f'android:backgroundTint="#00000000" android:clipToOutline="true" '
            f'tools:targetApi="31">\n            <FrameLayout android:id="@+id/{ic}" android:layout_width="match_parent" '
            f'android:layout_height="match_parent" />\n        </FrameLayout>\n    </FrameLayout>')

def kok(icerik, orient='vertical', pad='6dp', gravity=None):
    g = f' android:gravity="{gravity}"' if gravity else ''
    return (f'<FrameLayout {NS}\n    android:id="@+id/w_kok" android:layout_width="match_parent" '
            f'android:layout_height="match_parent">\n    '
            f'<FrameLayout android:id="@+id/w_kart" android:layout_width="match_parent" '
            f'android:layout_height="match_parent" android:background="@drawable/wr_dolgu20" '
            f'android:backgroundTint="#00000000" android:clipToOutline="true" tools:targetApi="31" tools:ignore="UselessParent">\n    '
            + katman('w_zemin', 'wr_dolgu20') + '\n    '
            + katman('w_zcizgi', 'wr_cizgi20') + '\n    ' + duz('w_zdis', 'w_zic', 20, True) + '\n    '
            f'<LinearLayout android:layout_width="match_parent" android:layout_height="match_parent" '
            f'android:orientation="{orient}" android:padding="{pad}"{g}>\n    ' + '\n    '.join(icerik)
            + '\n    </LinearLayout>\n    </FrameLayout>\n</FrameLayout>\n')

def ll(icerik, orient, w='match_parent', h='0dp', weight=None, id_=None, pad=None, gravity=None, extra=''):
    a = f' android:id="@+id/{id_}"' if id_ else ''
    wt = f' android:layout_weight="{weight}"' if weight is not None else ''
    p = f' android:padding="{pad}"' if pad else ''
    g = f' android:gravity="{gravity}"' if gravity else ''
    o = f' android:orientation="{orient}"' if orient != 'horizontal' else ''
    return (f'<LinearLayout{a} android:layout_width="{w}" android:layout_height="{h}"{wt}{p}{g}{extra}{o}>\n        '
            + '\n        '.join(icerik) + '\n    </LinearLayout>')

def bilgi_satiri(ogeler, margin_top='2dp'):
    """Kalan sürenin hemen altında derli toplu bilgi satırı (ad + saat [± ilçe])."""
    mt = f' android:layout_marginTop="{margin_top}"' if margin_top else ''
    return ll(ogeler, 'horizontal', w='wrap_content', h='wrap_content', gravity='center_vertical', extra=mt)

def vurgulu(i, ic, w, h, weight):
    """Sıradaki vakit vurgusu: hücrenin arkasında iki katman (dolgu + çizgi), varsayılan gizli.
    API 31+ kırpma (wr_kesim10 + clipToOutline) üst kaptadır (w_h{i}): w_hd{i} üzerinde setBackgroundColor
    çağrıldığı için kırpma w_hd{i}'ye konursa yuvarlak outline silinip köşeler dikdörtgen taşıyordu."""
    wt = f' android:layout_weight="{weight}"' if weight is not None else ''
    gizli = lambda x: x.replace(' />', ' android:visibility="gone" />')
    return (f'<FrameLayout android:layout_width="{w}" android:layout_height="{h}"{wt} '
            f'android:background="@drawable/wr_dolgu10" android:backgroundTint="#00000000" '
            f'android:clipToOutline="true" tools:targetApi="31">\n'
            f'        ' + gizli(katman(f'w_hz{i}', 'wr_dolgu10')) + '\n        ' + gizli(katman(f'w_hc{i}', 'wr_cizgi10'))
            + '\n        ' + duz(f'w_hd{i}', f'w_hi{i}', 10, True) + '\n        ' + ic + '\n    </FrameLayout>')

def hucre_sablon():
    return vurgulu('', ll([tv('w_n', 'W', weight='1'), tv('w_t', 'W.M', weight='1.3')],
                           'vertical', h='match_parent', pad='1dp'), '0dp', 'match_parent', '1')

def satir_sablon():
    return vurgulu('', ll([tv('w_n', 'W.S', w='0dp', h='match_parent', weight='1'),
                           tv('w_t', 'W.E', w='0dp', h='match_parent', weight='1')],
                          'horizontal', h='match_parent', pad='4dp'), 'match_parent', '0dp', '1')

def kap(id_, orient='horizontal', weight=None):
    wt = f' android:layout_weight="{weight}"' if weight is not None else ''
    w = 'match_parent'
    h = '0dp' if weight is not None else 'match_parent'
    o = f' android:orientation="{orient}"' if orient != 'horizontal' else ''
    return f'<LinearLayout android:id="@+id/{id_}" android:layout_width="{w}" android:layout_height="{h}"{wt}{o} />'

def yaz(ad, yorum, govde):
    with open(os.path.join(OUT, ad + '.xml'), 'w', encoding='utf-8') as f:
        f.write(HEAD.format(yorum=yorum) + govde)

# Geometri Widgetlar.puntolar() ile aynı olmalı. Tek kök düzen tüm boyut ve sayaç modlarını taşır.
yaz('widget_kok', 'Tek kök widget düzeni (tüm tek vakit ve tüm vakitler boyutları).',
    kok([ll([tv('w_ilce', 'W', w='wrap_content', h='wrap_content', extra=' android:layout_marginBottom="1dp"'),
             sayac('w_kalan', 'W.M', w='wrap_content', h='wrap_content',
                   extra=' android:paddingHorizontal="0dp"'),
             bilgi_satiri([tv('w_ad', 'W.M', w='wrap_content', h='wrap_content'),
                           tv('w_saat', 'W', w='wrap_content', h='wrap_content',
                              extra=' android:layout_marginStart="5dp"')], margin_top='1dp')],
            'vertical', weight='1.2', id_='w_ust', gravity='center'),
         kap('w_r0', 'horizontal', '1'),
         kap('w_r1', 'horizontal', '1'),
         kap('w_rv', 'vertical', '2.4')], pad='6dp'))

# RemoteViews.addView tek hücre ve tek satır şablonları (Gradle _s kopyalarını otomatik üretir).
yaz('widget_hucre', 'Tek vakit hücresi şablonu (RemoteViews.addView).',
    hucre_sablon().replace('<FrameLayout ', f'<FrameLayout {NS} ', 1))
yaz('widget_satir', 'Tek vakit satırı şablonu (RemoteViews.addView).',
    satir_sablon().replace('<FrameLayout ', f'<FrameLayout {NS} ', 1))

# Başlangıç düzeni (initialLayout): uygulama ilk kurulumu yapana kadar simge + uygulama adı.
yaz('widget_yukleniyor', 'Başlangıç görünümü: uygulama widget\'ı kurana kadar simge + ad.',
    '<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"\n    '
    'xmlns:tools="http://schemas.android.com/tools" tools:ignore="UseCompoundDrawables"\n    '
    'android:id="@+id/w_kok" android:layout_width="match_parent" '
    'android:layout_height="match_parent" android:background="@drawable/wr_dolgu20" '
    'android:backgroundTint="@color/w_yukleniyor_zemin" '
    'android:gravity="center" android:padding="4dp">\n    '
    '<ImageView android:layout_width="28dp" android:layout_height="28dp" android:src="@mipmap/ic_launcher_yesil" '
    'android:importantForAccessibility="no" tools:ignore="ContentDescription" />\n    '
    '<TextView android:layout_width="wrap_content" android:layout_height="wrap_content" '
    'android:layout_marginStart="8dp" android:text="@string/app_name" android:textSize="16sp" '
    'android:fontFamily="sans-serif-medium" android:textColor="@color/w_yukleniyor_metin" android:maxLines="1" />\n'
    '</LinearLayout>\n')

# ---------------------------------------------------------------------------------------------- Tema
# Widget zemini ve sıradaki vakit vurgusu çalışma anında boyanır (Widgetlar.tema; renkler core/Renk.java). Burada
# yalnız beyaz şekiller yazılır: dolgu ve 1 dp çizgi, köşe 20 dp (zemin) / 10 dp (hücre).
DR = os.path.join(OUT, '..', 'drawable')
SHAPE = ('<?xml version="1.0" encoding="utf-8"?>\n<!-- {yorum} (scripts/widget_duzenleri.py üretir) -->\n'
         '<shape xmlns:android="http://schemas.android.com/apk/res/android">\n'
         '{govde}    <corners android:radius="{r}dp" />\n</shape>\n')

def sekil(ad, yorum, govde, r):
    with open(os.path.join(DR, ad + '.xml'), 'w', encoding='utf-8') as f:
        f.write(SHAPE.format(yorum=yorum, govde=govde, r=r))

for r in (20, 10):
    sekil(f'wr_dolgu{r}', f'Beyaz dolgu, köşe {r} dp; Widgetlar setColorFilter ile boyar',
          '    <solid android:color="#FFFFFFFF" />\n', r)
    sekil(f'wr_cizgi{r}', f'Beyaz 1 dp çizgi, köşe {r} dp; Widgetlar setColorFilter ile boyar',
          '    <stroke android:width="1dp" android:color="#FFFFFFFF" />\n', r)

# Tutarlılık: renk.js ve core/Renk.java aynı hazır paleti taşımalı.
import re
KOK = os.path.join(OUT, '..', '..')
js = open(os.path.join(KOK, 'assets', 'renk.js'), encoding='utf-8').read()
java = open(os.path.join(KOK, 'java', 'org', 'ezancr', 'app', 'core', 'Renk.java'), encoding='utf-8').read()
js_l = re.findall(r"\['(\w+)', '[^']*', '(#\w+)', '(#\w+)', '(#\w+)', '(#\w+)', '(#\w+)', '(#\w+)'\]", js)
java_l = re.findall(r'\{"(\w+)", "[^"]*", "(#\w+)", "(#\w+)", "(#\w+)", "(#\w+)", "(#\w+)", "(#\w+)"\}', java)
assert js_l and js_l == java_l, f'renk.js ve Renk.java HAZIR farklı:\n{js_l}\n{java_l}'
print('palet: renk.js = Renk.java (%d hazır renk)' % len(js_l))
