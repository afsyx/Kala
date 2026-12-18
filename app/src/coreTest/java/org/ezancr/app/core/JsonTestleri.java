package org.ezancr.app.core;

import static org.ezancr.app.core.TestCalistirici.*;

import java.util.List;
import java.util.Map;

final class JsonTestleri {
    private JsonTestleri() {}

    static void kaydet(TestCalistirici t) {
        t.test("json: nesne, dizi, sayı, metin, kaçışlar", () -> {
            Object o = Json.oku((char) 0xFEFF + " { \"a\": [1, -2.5e1, true, false, null], \"ş\": \"x\\\"\\u0130\\n\" } ");
            Map<?, ?> m = (Map<?, ?>) o;
            List<?> a = (List<?>) m.get("a");
            esit(1.0, a.get(0), "1");
            esit(-25.0, a.get(1), "-2.5e1");
            esit(Boolean.TRUE, a.get(2), "true");
            esit(null, a.get(4), "null");
            esit("x\"İ\n", m.get("ş"), "kaçış");
        });
        t.test("json: kesik dosya → satır/sütunlu Türkçe hata", () -> {
            VeriHatasi e = hataBekle(() -> Json.oku("{\n  \"a\": [1, 2"));
            dogru(e.getMessage().contains("satır 2"), e.getMessage());
            dogru(e.getMessage().contains("bitti"), e.getMessage());
        });
        t.test("json: fazladan içerik, yinelenen alan, boş dosya, geçersiz sayı reddedilir", () -> {
            hataBekle(() -> Json.oku("{} {}"));
            dogru(hataBekle(() -> Json.oku("{\"a\":1,\"a\":2}")).getMessage().contains("iki kez"), "yinelenen");
            hataBekle(() -> Json.oku("   "));
            hataBekle(() -> Json.oku("[01]"));
            hataBekle(() -> Json.oku("[1,]"));
            hataBekle(() -> Json.oku("{'a':1}"));
        });
    }
}
