package app.loaf.bread;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;

/**
 * Hosts the Loaf recipe app (assets/index.html, copied from docs/) in a WebView and gives it native timers, storage and alerts.
 * The page is served from https://appassets.androidplatform.net/ so it has a real https origin for sign-in requests,
 * and loaf://signin links from the sign-in email are handed to the page.
 */
public class MainActivity extends Activity {
    static volatile boolean foreground = false;

    private static final int REQ_NOTIF = 41;
    private static final int BG_LIGHT = 0xFFFBF6EE;
    private static final int BG_DARK = 0xFF1A1613;

    private WebView web;
    private FrameLayout root;
    private SharedPreferences prefs;
    private static final String HOST = "appassets.androidplatform.net";
    private boolean pageReady = false;
    private String pendingLink = null;

    // Colours of the page's current theme, so the status and navigation bars match it. Saved so the next launch starts right.
    private boolean barsSet = false;
    private int barBg = BG_LIGHT;
    private boolean barDark = false;

    // In-app updates: the APK is only ever fetched from the Loaf project's own addresses.
    private static final String[] UPDATE_PREFIXES = {
            "https://github.com/SANDHEEP2K24/Loaf/",
            "https://raw.githubusercontent.com/SANDHEEP2K24/Loaf/",
            "https://sandheep2k24.github.io/Loaf/"};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long updateId = -1;
    private boolean installWhenBack = false;

    // The picture chooser for the profile photo.
    private static final int REQ_PICK = 42;
    private ValueCallback<Uri[]> pickCallback;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("loaf", MODE_PRIVATE);
        pendingLink = linkFrom(getIntent());
        barsSet = prefs.getBoolean("bars_set", false);
        barBg = prefs.getInt("bars_bg", BG_LIGHT);
        barDark = prefs.getBoolean("bars_dark", false);
        AlarmReceiver.ensureChannel(this);

        root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 35) {
            // Android 15+ draws apps edge to edge: keep the page clear of the system bars.
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override
                public WindowInsets onApplyWindowInsets(View v, WindowInsets in) {
                    Insets i = in.getInsets(WindowInsets.Type.systemBars()
                            | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                    v.setPadding(i.left, i.top, i.right, i.bottom);
                    return WindowInsets.CONSUMED;
                }
            });
        }

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowContentAccess(false);
        s.setSupportZoom(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
                Uri u = req.getUrl();
                if (!HOST.equals(u.getHost())) return null;
                String path = u.getPath();
                if (path == null || path.length() <= 1) path = "/index.html";
                path = path.substring(1);
                if (path.contains("..")) return missing();
                try {
                    InputStream in = getAssets().open(path);
                    return new WebResourceResponse(mimeOf(path), "UTF-8", in);
                } catch (Exception e) {
                    return missing();
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                deliverLink();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (pickCallback != null) pickCallback.onReceiveValue(null);
                pickCallback = callback;
                try {
                    startActivityForResult(params.createIntent(), REQ_PICK);
                } catch (Exception e) {
                    pickCallback = null;
                    return false;
                }
                return true;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Android");
        applyBars();
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private static WebResourceResponse missing() {
        return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", null, new ByteArrayInputStream(new byte[0]));
    }

    private static String mimeOf(String path) {
        if (path.endsWith(".html")) return "text/html";
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".json")) return "application/json";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) return "image/jpeg";
        if (path.endsWith(".webp")) return "image/webp";
        if (path.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }

    /** loaf://signin?link=... from the "Open in the Loaf app" button on the sign-in page. */
    private static String linkFrom(Intent i) {
        if (i == null || !Intent.ACTION_VIEW.equals(i.getAction()) || i.getData() == null) return null;
        Uri d = i.getData();
        if (!"loaf".equals(d.getScheme()) || !"signin".equals(d.getHost())) return null;
        return d.toString();
    }

    private void deliverLink() {
        if (!pageReady || pendingLink == null) return;
        String link = pendingLink;
        pendingLink = null;
        js("window.onDeepLink&&onDeepLink(" + JSONObject.quote(link) + ")");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        String link = linkFrom(intent);
        if (link != null) {
            pendingLink = link;
            deliverLink();
        }
    }

    private boolean isDark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation")
    private void applyBars() {
        boolean dark = barsSet ? barDark : isDark();
        int bg = barsSet ? barBg : (dark ? BG_DARK : BG_LIGHT);
        Window w = getWindow();
        root.setBackgroundColor(bg);
        web.setBackgroundColor(bg);
        w.getDecorView().setBackgroundColor(bg);
        if (Build.VERSION.SDK_INT < 35) {
            w.setStatusBarColor(bg);
            w.setNavigationBarColor(bg);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
        } else {
            View d = w.getDecorView();
            int mask = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            int f = d.getSystemUiVisibility();
            d.setSystemUiVisibility(dark ? (f & ~mask) : (f | mask));
        }
    }

    private void js(final String code) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (web != null) web.evaluateJavascript(code, null);
            }
        });
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        applyBars();
        js("window.onThemeChange&&onThemeChange()");
    }

    @Override
    protected void onResume() {
        super.onResume();
        foreground = true;
        applyBars();
        js("window.onAppResume&&onAppResume()");
        if (installWhenBack) {
            installWhenBack = false;
            launchInstall();
        }
    }

    @Override
    protected void onPause() {
        foreground = false;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onPause();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("(window.onAndroidBack&&window.onAndroidBack())?'1':'0'", new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String v) {
                if (!"\"1\"".equals(v)) moveTaskToBack(true);
            }
        });
    }

    @Override
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == REQ_PICK && pickCallback != null) {
            pickCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
            pickCallback = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_NOTIF) {
            boolean ok = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
            js("window.onNotifResult&&onNotifResult(" + ok + ")");
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(pollDownload);
        if (web != null) {
            root.removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Methods the page can call as window.Android.*. They run on a background thread. */
    public class Bridge {
        @JavascriptInterface
        public String load() {
            return prefs.getString("state", null);
        }

        @JavascriptInterface
        public void save(String json) {
            prefs.edit().putString("state", json).apply();
        }

        /** Key/value storage for the page. "state" keeps the 1.0 key so saved data carries over. */
        @JavascriptInterface
        public String getItem(String key) {
            return prefs.getString("state".equals(key) ? "state" : "kv_" + key, null);
        }

        @JavascriptInterface
        public void setItem(String key, String value) {
            prefs.edit().putString("state".equals(key) ? "state" : "kv_" + key, value).apply();
        }

        @JavascriptInterface
        public int versionCode() {
            try {
                return (int) getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
            } catch (Exception e) {
                return 0;
            }
        }

        @JavascriptInterface
        public String versionName() {
            try {
                return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception e) {
                return "";
            }
        }

        /** The page tells us its theme colour so the system bars match it, whatever the phone's own setting is. */
        @JavascriptInterface
        public void setBars(final String bgHex, final boolean dark) {
            final int c;
            try {
                c = Color.parseColor(bgHex);
            } catch (Exception e) {
                return;
            }
            prefs.edit().putBoolean("bars_set", true).putInt("bars_bg", c).putBoolean("bars_dark", dark).apply();
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    barsSet = true;
                    barBg = c;
                    barDark = dark;
                    applyBars();
                }
            });
        }

        /** Downloads the new APK with the system download manager, then opens the installer. */
        @JavascriptInterface
        public void installUpdate(final String url) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    startUpdate(url);
                }
            });
        }

        @JavascriptInterface
        public void installDownloaded() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    launchInstall();
                }
            });
        }

        @JavascriptInterface
        public void share(final String text) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
                    try {
                        startActivity(Intent.createChooser(i, "Share Loaf"));
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void schedule(int id, double at, String title, String text) {
            AlarmReceiver.schedule(MainActivity.this, id, (long) at, title, text);
        }

        @JavascriptInterface
        public void cancel(int id) {
            AlarmReceiver.cancel(MainActivity.this, id);
        }

        @JavascriptInterface
        public boolean isDark() {
            return MainActivity.this.isDark();
        }

        @JavascriptInterface
        public void keepAwake(final boolean on) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (on && foreground) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                }
            });
        }

        @JavascriptInterface
        public boolean notificationsAllowed() {
            NotificationManager nm = getSystemService(NotificationManager.class);
            boolean enabled = nm == null || nm.areNotificationsEnabled();
            if (Build.VERSION.SDK_INT >= 33) {
                enabled = enabled && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        == PackageManager.PERMISSION_GRANTED;
            }
            return enabled;
        }

        @JavascriptInterface
        public void requestNotifications() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (Build.VERSION.SDK_INT >= 33
                            && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
                            && shouldAskAgain()) {
                        requestPermissions(new String[] {"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF);
                    } else {
                        openNotificationSettings();
                    }
                }
            });
        }

        @JavascriptInterface
        public void openNotificationSettings() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                        startActivity(i);
                    } catch (Exception e) {
                        try {
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception ignored) {
                        }
                    }
                }
            });
        }

        @JavascriptInterface
        @SuppressWarnings("deprecation")
        public void vibrate() {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v == null || !v.hasVibrator()) return;
            v.vibrate(VibrationEffect.createWaveform(new long[] {0, 300, 150, 300, 150, 500}, -1));
        }
    }

    private void updateState(String state, int pct) {
        js("window.onUpdateState&&onUpdateState('" + state + "'," + pct + ")");
    }

    private void startUpdate(String url) {
        boolean allowed = false;
        for (String p : UPDATE_PREFIXES) {
            if (url != null && url.startsWith(p)) allowed = true;
        }
        if (!allowed) {
            updateState("error", 0);
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            updateState("permission", 0);
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (Exception ignored) {
            }
            return;
        }
        try {
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            if (updateId >= 0) dm.remove(updateId);
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir != null) new File(dir, "Loaf-update.apk").delete();
            DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
            r.setTitle("Loaf update");
            r.setDescription("Downloading the new version");
            r.setMimeType("application/vnd.android.package-archive");
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
            r.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, "Loaf-update.apk");
            updateId = dm.enqueue(r);
            updateState("downloading", 0);
            handler.removeCallbacks(pollDownload);
            handler.post(pollDownload);
        } catch (Exception e) {
            updateId = -1;
            updateState("error", 0);
        }
    }

    private final Runnable pollDownload = new Runnable() {
        @Override
        public void run() {
            if (updateId < 0) return;
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            Cursor c = null;
            try {
                c = dm.query(new DownloadManager.Query().setFilterById(updateId));
                if (c == null || !c.moveToFirst()) {
                    updateId = -1;
                    updateState("error", 0);
                    return;
                }
                int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                long done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                long total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    updateState("ready", 100);
                    if (foreground) launchInstall();
                    else installWhenBack = true;
                    return;
                }
                if (status == DownloadManager.STATUS_FAILED) {
                    updateId = -1;
                    updateState("error", 0);
                    return;
                }
                int pct = total > 0 ? (int) (done * 100 / total) : 0;
                updateState("downloading", Math.max(0, Math.min(99, pct)));
            } catch (Exception e) {
                updateId = -1;
                updateState("error", 0);
                return;
            } finally {
                if (c != null) c.close();
            }
            handler.postDelayed(this, 500);
        }
    };

    private void launchInstall() {
        if (updateId < 0) return;
        try {
            DownloadManager dm = (DownloadManager) getSystemService(Context.DOWNLOAD_SERVICE);
            Uri apk = dm.getUriForDownloadedFile(updateId);
            if (apk == null) {
                updateState("error", 0);
                return;
            }
            Intent i = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(apk, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            updateState("error", 0);
        }
    }

    /** First request, or the user denied once without "don't ask again". */
    private boolean shouldAskAgain() {
        boolean asked = prefs.getBoolean("notifAsked", false);
        prefs.edit().putBoolean("notifAsked", true).apply();
        return !asked || shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS");
    }
}
