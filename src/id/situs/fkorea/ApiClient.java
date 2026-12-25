package id.situs.fkorea;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ApiClient {
    public static final String PREFS = "fk_prefs";
    public static final String KEY_URL = "server_url";
    public static final String DEFAULT_URL = "http://192.168.0.42:3007";

    public static final ExecutorService EXEC = Executors.newFixedThreadPool(4);
    public static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> IMG_CACHE = new LruCache<>(80);

    public static GradientDrawable roundedBg(int color, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    public static void clipRounded(View v, final float radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    @SuppressWarnings("deprecation")
    public static void applyFullscreen(Activity act) {
        if (act.getWindow() == null) return;
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = act.getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            act.getWindow().setAttributes(lp);
        }
        View decor = act.getWindow().peekDecorView();
        if (decor == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            act.getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = act.getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    public static String getBaseUrl(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getString(KEY_URL, DEFAULT_URL);
    }

    public static void setBaseUrl(Context ctx, String url) {
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_URL, url).apply();
    }

    public static JSONObject getJson(Context ctx, String path) throws Exception {
        return new JSONObject(getText(ctx, path));
    }

    public static String getText(Context ctx, String path) throws Exception {
        URL u = new URL(getBaseUrl(ctx) + path);
        HttpURLConnection conn = (HttpURLConnection) u.openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(60000); // the server may have to ask the drama site, which can be slow
        return answer(conn);
    }

    public static JSONObject postJson(Context ctx, String path, JSONObject body) throws Exception {
        URL u = new URL(getBaseUrl(ctx) + path);
        HttpURLConnection conn = (HttpURLConnection) u.openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(15000);
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        return new JSONObject(answer(conn));
    }

    private static String answer(HttpURLConnection conn) throws Exception {
        int code = conn.getResponseCode();
        StringBuilder sb = new StringBuilder();
        InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (is != null) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
            }
        }
        String text = sb.toString();
        if (code < 400) return text;
        try { text = new JSONObject(text).getString("error"); } catch (Exception ignored) {}
        throw new Exception("HTTP " + code + ": " + text.trim());
    }

    /** Episode numbers can have a part: "1", "12.5". */
    public static String number(double n) {
        return n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n);
    }

    /** The height of a 16:9 picture in a grid of two columns. */
    public static int cardHeight(Context ctx) {
        android.util.DisplayMetrics m = ctx.getResources().getDisplayMetrics();
        return Math.round((m.widthPixels - 34 * m.density) / 2 * 9 / 16);
    }

    private static File diskCacheFile(Context ctx, String key) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("img_");
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", d[i]));
            return new File(ctx.getCacheDir(), sb.toString());
        } catch (Exception e) {
            return new File(ctx.getCacheDir(), "img_" + Integer.toHexString(key.hashCode()) + "_" + key.length());
        }
    }

    public static void loadImage(final String url, final ImageView iv) {
        iv.setTag(url);
        if (url == null || url.isEmpty()) {
            iv.setImageDrawable(null);
            return;
        }
        final Context ctx = iv.getContext().getApplicationContext();
        final String fullUrl = url.startsWith("/") ? getBaseUrl(ctx) + url : url;
        Bitmap cached = IMG_CACHE.get(fullUrl);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        iv.setImageDrawable(null);
        EXEC.execute(() -> {
            try {
                File f = diskCacheFile(ctx, fullUrl);
                if (f.exists() && f.length() > 0) {
                    try (FileInputStream fis = new FileInputStream(f)) {
                        Bitmap bmp = BitmapFactory.decodeStream(fis);
                        if (bmp != null) {
                            IMG_CACHE.put(fullUrl, bmp);
                            MAIN.post(() -> {
                                if (url.equals(iv.getTag())) iv.setImageBitmap(bmp);
                            });
                            return;
                        }
                    }
                }
                HttpURLConnection conn = (HttpURLConnection) new URL(fullUrl).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(10000);
                try (InputStream is = conn.getInputStream()) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                    byte[] data = bos.toByteArray();
                    if (data.length > 0) {
                        Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                        if (bmp != null) {
                            try (FileOutputStream fos = new FileOutputStream(f)) {
                                fos.write(data);
                            } catch (Exception ignored) {}
                            IMG_CACHE.put(fullUrl, bmp);
                            MAIN.post(() -> {
                                if (url.equals(iv.getTag())) {
                                    iv.setImageBitmap(bmp);
                                }
                            });
                        }
                    }
                }
            } catch (Exception ignored) {}
        });
    }
}
