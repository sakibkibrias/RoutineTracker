package com.sami.routinetracker;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.ValueCallback;
import android.content.Intent;
import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Looper;
import android.provider.MediaStore;
import java.io.File;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.Iterator;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

public class MainActivity extends Activity {
    private WebView webView;
    private ValueCallback<Uri[]> fileCb;
    private Uri captureUri;
    private String pendingSave;
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private static final String ORIGIN = "https://appassets.androidplatform.net";
    private static final String UA =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        webView = new WebView(this);
        webView.setBackgroundColor(isNight() ? Color.parseColor("#0b0b14") : Color.parseColor("#f2f2f7"));
        setContentView(webView);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(UA);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        // YouTube embed fallback needs third-party cookies or it errors out
        // (error 153 / playback refused) in many WebViews.
        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                    FileChooserParams params) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                // capture="environment" input -> open the real camera, full-size
                // photo written to our cache file via CaptureProvider.
                if (params.isCaptureEnabled()) {
                    try {
                        File f = new File(getCacheDir(), "capture.jpg");
                        if (f.exists()) f.delete();
                        captureUri = Uri.parse(
                            "content://com.sami.routinetracker.capture/capture.jpg");
                        Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                        cam.putExtra(MediaStore.EXTRA_OUTPUT, captureUri);
                        cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivityForResult(cam, 44);
                        return true;
                    } catch (Exception e) { fileCb = null; return false; }
                }
                Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                String type = "*/*";
                String[] accept = params.getAcceptTypes();
                if (accept != null) for (String a : accept)
                    if (a != null && a.startsWith("image")) type = "image/*";
                i.setType(type); i.addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(Intent.createChooser(i, "File"), 42); }
                catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("appassets.androidplatform.net".equals(uri.getHost())) {
                    String path = uri.getPath();
                    if (path == null || path.equals("/") || path.equals("/assets/")) path = "/assets/index.html";
                    if (path.startsWith("/assets/")) {
                        String asset = path.substring("/assets/".length());
                        try {
                            InputStream in = getAssets().open(asset);
                            String mime = asset.endsWith(".html") ? "text/html"
                                : asset.endsWith(".js") ? "application/javascript"
                                : asset.endsWith(".css") ? "text/css"
                                : asset.endsWith(".ttf") ? "font/ttf"
                                : asset.endsWith(".woff2") ? "font/woff2"
                                : asset.endsWith(".woff") ? "font/woff"
                                : asset.endsWith(".png") ? "image/png"
                                : asset.endsWith(".jpg") ? "image/jpeg"
                                : "application/octet-stream";
                            return new WebResourceResponse(mime, "UTF-8", in);
                        } catch (Exception e) {
                            return new WebResourceResponse("text/plain", "UTF-8",
                                new ByteArrayInputStream(new byte[0]));
                        }
                    }
                }
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                // Keep the app on its own page; external main-frame links are blocked.
                // Sub-frame loads (YouTube embed) are not routed through here.
                String host = request.getUrl().getHost();
                return !"appassets.androidplatform.net".equals(host);
            }
        });

        webView.addJavascriptInterface(new Bridge(), "AndroidBridge");
        requestAppPermissions();
        applyBars(isNight());
        webView.loadUrl(ORIGIN + "/assets/index.html");
    }

    private void requestAppPermissions() {
        java.util.List<String> need = new java.util.ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (!need.isEmpty())
            requestPermissions(need.toArray(new String[0]), 71);
    }

    private boolean isNight() {
        int mode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    private void applyBars(final boolean dark) {
        runOnUiThread(() -> {
            Window w = getWindow();
            int color = Color.parseColor(dark ? "#0b0b14" : "#f2f2f7");
            w.setStatusBarColor(color);
            w.setNavigationBarColor(color);
            if (Build.VERSION.SDK_INT >= 30) {
                WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                    c.setSystemBarsAppearance(dark ? 0 : mask, mask);
                }
            } else {
                int flags = dark ? 0
                    : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                w.getDecorView().setSystemUiVisibility(flags);
            }
            if (webView != null) webView.setBackgroundColor(color);
        });
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        final String theme = isNight() ? "dark" : "light";
        if (webView != null) {
            webView.evaluateJavascript(
                "window.__systemTheme && window.__systemTheme('" + theme + "')", null);
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 44) {
            Uri[] out = (res == RESULT_OK && captureUri != null)
                ? new Uri[]{captureUri} : null;
            if (fileCb != null) { fileCb.onReceiveValue(out); fileCb = null; }
        } else if (req == 42) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null && data.getData() != null)
                out = new Uri[]{data.getData()};
            if (fileCb != null) { fileCb.onReceiveValue(out); fileCb = null; }
        } else if (req == 43 && res == RESULT_OK && data != null && data.getData() != null) {
            try (OutputStream os = getContentResolver().openOutputStream(data.getData())) {
                os.write(pendingSave.getBytes(StandardCharsets.UTF_8));
            } catch (Exception ignored) {}
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        pool.shutdownNow();
        if (webView != null) webView.destroy();
        super.onDestroy();
    }

    public class Bridge {
        @JavascriptInterface
        public String getSystemTheme() {
            return isNight() ? "dark" : "light";
        }

        @JavascriptInterface
        public void setThemeBars(boolean dark) {
            applyBars(dark);
        }

        /** Last known location as JSON, or {} if unavailable. Also asks for a
         *  fresh fix and reports it via window.__locationCb(lat,lng). */
        @JavascriptInterface
        public String getLocation() {
            try {
                LocationManager lm = (LocationManager)
                    getSystemService(Context.LOCATION_SERVICE);
                Location best = null;
                for (String prov : new String[]{LocationManager.GPS_PROVIDER,
                        LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
                    try {
                        Location l = lm.getLastKnownLocation(prov);
                        if (l != null && (best == null || l.getTime() > best.getTime()))
                            best = l;
                    } catch (Exception ignored) {}
                }
                // Fresh fix in the background (needs location permission).
                try {
                    LocationListener once = new LocationListener() {
                        public void onLocationChanged(Location l) {
                            runOnUiThread(() -> {
                                if (webView != null) webView.evaluateJavascript(
                                    "window.__locationCb && window.__locationCb("
                                        + l.getLatitude() + "," + l.getLongitude() + ")", null);
                            });
                            try { lm.removeUpdates(this); } catch (Exception ignored) {}
                        }
                        public void onStatusChanged(String p, int st, Bundle b) {}
                        public void onProviderEnabled(String p) {}
                        public void onProviderDisabled(String p) {}
                    };
                    lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER,
                        0, 0, once, Looper.getMainLooper());
                } catch (Exception ignored) {}
                if (best != null)
                    return "{\"lat\":" + best.getLatitude()
                        + ",\"lng\":" + best.getLongitude() + "}";
            } catch (Exception ignored) {}
            return "{}";
        }

        @JavascriptInterface
        public void schedulePrayers(String json) {
            PrayerScheduler.schedule(MainActivity.this, json);
        }

        @JavascriptInterface
        public void cancelPrayers() {
            PrayerScheduler.cancel(MainActivity.this);
            stopService(new Intent(MainActivity.this, PrayerService.class));
        }

        @JavascriptInterface
        public void saveFile(String name, String content) {
            pendingSave = content;
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.setType("application/json"); i.addCategory(Intent.CATEGORY_OPENABLE);
            i.putExtra(Intent.EXTRA_TITLE, name);
            runOnUiThread(() -> { try { startActivityForResult(i, 43); } catch (Exception ignored) {} });
        }

        @JavascriptInterface
        public void httpGet(final String url, final int callbackId) {
            httpRequest("GET", url, null, null, callbackId);
        }

        /** GET with caller-supplied headers (JSON object string), e.g. a desktop
         *  User-Agent for YouTube search -- the mobile UA redirects to
         *  m.youtube.com, whose page contains no parseable videoRenderer data. */
        @JavascriptInterface
        public void httpGetH(final String url, final String headersJson, final int callbackId) {
            httpRequest("GET", url, null, headersJson, callbackId);
        }

        /** POST with JSON body + headers, for YouTube Innertube search/player. */
        @JavascriptInterface
        public void httpPostH(final String url, final String body,
                              final String headersJson, final int callbackId) {
            httpRequest("POST", url, body, headersJson, callbackId);
        }

        private void httpRequest(final String method, final String url, final String reqBody,
                                 final String headersJson, final int callbackId) {
            pool.execute(() -> {
                int status = 0;
                String body = "";
                HttpURLConnection conn = null;
                try {
                    conn = (HttpURLConnection) new URL(url).openConnection();
                    conn.setRequestMethod(method);
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(18000);
                    conn.setInstanceFollowRedirects(true);
                    conn.setRequestProperty("User-Agent", UA);
                    conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
                    conn.setRequestProperty("Accept", "application/json,text/html,*/*");
                    conn.setRequestProperty("Accept-Encoding", "gzip");
                    if (headersJson != null && !headersJson.isEmpty()) {
                        JSONObject headers = new JSONObject(headersJson);
                        Iterator<String> keys = headers.keys();
                        while (keys.hasNext()) {
                            String k = keys.next();
                            conn.setRequestProperty(k, headers.optString(k));
                        }
                    }
                    if ("POST".equals(method) && reqBody != null) {
                        conn.setDoOutput(true);
                        byte[] bytes = reqBody.getBytes(StandardCharsets.UTF_8);
                        conn.setFixedLengthStreamingMode(bytes.length);
                        try (OutputStream os = conn.getOutputStream()) {
                            os.write(bytes);
                        }
                    }
                    status = conn.getResponseCode();
                    InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                    if (in != null) {
                        if ("gzip".equalsIgnoreCase(conn.getContentEncoding())) {
                            in = new GZIPInputStream(in);
                        }
                        StringBuilder sb = new StringBuilder();
                        try (BufferedReader r = new BufferedReader(
                                new InputStreamReader(in, StandardCharsets.UTF_8))) {
                            char[] buf = new char[8192];
                            int n;
                            while ((n = r.read(buf)) != -1) sb.append(buf, 0, n);
                        }
                        body = sb.toString();
                    }
                } catch (Exception e) {
                    status = -1;
                    body = String.valueOf(e.getMessage());
                } finally {
                    if (conn != null) conn.disconnect();
                }
                final int st = status;
                final String js = "window.__bridgeCb && window.__bridgeCb(" + callbackId + ","
                    + st + "," + JSONObject.quote(body) + ")";
                runOnUiThread(() -> {
                    if (webView != null) webView.evaluateJavascript(js, null);
                });
            });
        }
    }
}
