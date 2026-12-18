package org.ezancr.app;

import android.content.res.AssetManager;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * APK içindeki assets/ klasörünü sahte, yerel bir HTTPS kökeni üzerinden sunar.
 *
 * Köken: {@link #ORIGIN}. ".invalid" üst alan adı RFC 2606 / 6761 ile ayrılmıştır ve hiçbir zaman
 * gerçek bir sunucuya çözülmez. İstekler WebView'in ağ katmanına ulaşmadan burada yanıtlanır;
 * buna ek olarak WebView'de setBlockNetworkLoads(true) açıktır.
 *
 * Neden file:// değil: file:// kökeni "null"dır; fetch()/XHR ile varlık okumak, ES modülleri ve
 * bazı depolama API'leri orada çalışmaz ya da tutarsızdır. Gerçek bir https kökeni bunları standart
 * hale getirir ve yanıtlara Content-Security-Policy başlığı eklemeyi sağlar.
 */
final class AssetServer {

    static final String HOST = "app.ezan.invalid";
    static final String ORIGIN = "https://" + HOST;
    static final String START_URL = ORIGIN + "/index.html";

    private static final String CSP =
            "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; "
            + "object-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'";

    private final AssetManager assets;

    AssetServer(AssetManager assets) {
        this.assets = assets;
    }

    /** Uygulamanın kendi kökenine ait bir URL mi? */
    static boolean isLocal(Uri uri) {
        return uri != null
                && "https".equals(uri.getScheme())
                && HOST.equals(uri.getHost())
                && uri.getPort() == -1;
    }

    /** Her isteği yanıtlar; yerel olmayan hiçbir istek ağa bırakılmaz. */
    WebResourceResponse handle(WebResourceRequest request) {
        Uri uri = request.getUrl();
        if (!isLocal(uri)) {
            return error(403, "Forbidden");
        }
        String method = request.getMethod();
        if (method != null && !"GET".equalsIgnoreCase(method)) {
            return error(405, "Method Not Allowed");
        }
        String path = uri.getPath();
        if (path == null || path.isEmpty() || "/".equals(path)) {
            path = "/index.html";
        }
        // Yol geçişini reddet ("..", ters bölü, boş bölümler).
        if (path.contains("..") || path.contains("\\") || path.contains("//")) {
            return error(400, "Bad Request");
        }
        String assetPath = path.substring(1);
        String mime = mimeOf(assetPath);
        InputStream in;
        try {
            in = VarlikPaketi.ac(assets, assetPath);
        } catch (IOException e) {
            return error(404, "Not Found");
        }
        String encoding = mime.startsWith("text/") || mime.endsWith("json") || mime.endsWith("+xml")
                ? "utf-8" : null;
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-cache");
        headers.put("X-Content-Type-Options", "nosniff");
        if ("text/html".equals(mime)) {
            headers.put("Content-Security-Policy", CSP);
        }
        return new WebResourceResponse(mime, encoding, 200, "OK", headers, in);
    }

    private static String mimeOf(String path) {
        int dot = path.lastIndexOf('.');
        if (dot < 0) return "application/octet-stream";
        switch (path.substring(dot + 1).toLowerCase(Locale.ROOT)) {
            case "html": return "text/html";
            case "js": return "text/javascript";
            case "css": return "text/css";
            case "txt": return "text/plain";
            case "json": return "application/json";
            case "svg": return "image/svg+xml";
            case "png": return "image/png";
            default: return "application/octet-stream";
        }
    }

    private static WebResourceResponse error(int code, String reason) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse("text/plain", "utf-8", code, reason, headers,
                new ByteArrayInputStream(new byte[0]));
    }
}
