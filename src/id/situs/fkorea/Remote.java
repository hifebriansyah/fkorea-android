package id.situs.fkorea;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The web page this phone controls (../fkorea-web/src/remote.rs). The page is known by a code of six digits. */
public class Remote {
    private static final String KEY_CODE = "remote_code", KEY_PHONE = "remote_phone";
    private static final Pattern CODE = Pattern.compile("(?:fkorea://remote/)?([0-9]{3})[ -]?([0-9]{3})/?");
    /** One at a time, so commands arrive in the order of the taps. */
    private static final ExecutorService LINE = Executors.newSingleThreadExecutor();

    public interface Result {
        /** On the main thread; `error` is null when it went well. */
        void done(String error);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(ApiClient.PREFS, Context.MODE_PRIVATE);
    }

    /** The code of the page, or null when there is none. */
    public static String code(Context ctx) {
        return prefs(ctx).getString(KEY_CODE, null);
    }

    public static void forget(Context ctx) {
        prefs(ctx).edit().remove(KEY_CODE).apply();
    }

    /** The six digits in a scanned or typed text, or null. */
    public static String codeIn(String text) {
        Matcher m = CODE.matcher(text == null ? "" : text.trim());
        return m.matches() ? m.group(1) + m.group(2) : null;
    }

    public static boolean isGone(Exception e) {
        return e.getMessage() != null && e.getMessage().startsWith("HTTP 404");
    }

    /** What the page is doing. Waits up to ten seconds for something newer than `version`. */
    public static JSONObject state(Context ctx, String code, long version) throws Exception {
        SharedPreferences p = prefs(ctx);
        String phone = p.getString(KEY_PHONE, null);
        if (phone == null) {
            phone = UUID.randomUUID().toString();
            p.edit().putString(KEY_PHONE, phone).apply();
        }
        String name = Build.MODEL.toLowerCase().startsWith(Build.MANUFACTURER.toLowerCase()) ? Build.MODEL : Build.MANUFACTURER + " " + Build.MODEL;
        return ApiClient.getJson(ctx, "/api/remote/state?code=" + code + "&phone=" + phone
                + "&name=" + URLEncoder.encode(name, "UTF-8") + "&v=" + version);
    }

    public static void join(Context ctx, String code, Result result) {
        Context app = ctx.getApplicationContext();
        LINE.execute(() -> {
            String error = null;
            try {
                state(app, code, 0);
                prefs(app).edit().putString(KEY_CODE, code).apply();
            } catch (Exception e) {
                error = isGone(e) ? "This code does not work any more. Open the remote on the web page again."
                        : "Can't reach the server: " + e.getMessage();
            }
            String said = error;
            ApiClient.MAIN.post(() -> result.done(said));
        });
    }

    public static void send(Context ctx, JSONObject command, Result result) {
        Context app = ctx.getApplicationContext();
        String code = code(app);
        if (code == null) {
            result.done("Not connected to a web page");
            return;
        }
        LINE.execute(() -> {
            String error = null;
            try {
                command.put("code", code);
                ApiClient.postJson(app, "/api/remote/command", command);
            } catch (Exception e) {
                String why = e.getMessage() == null ? "" : e.getMessage();
                error = why.startsWith("HTTP 409") || isGone(e) ? "The web page does not answer" : "Error: " + why;
                if (isGone(e) && code.equals(code(app))) forget(app);
            }
            String said = error;
            ApiClient.MAIN.post(() -> result.done(said));
        });
    }

    public static void leave(Context ctx) {
        Context app = ctx.getApplicationContext();
        String code = code(app), phone = prefs(app).getString(KEY_PHONE, "");
        forget(app);
        if (code == null) return;
        LINE.execute(() -> {
            try {
                ApiClient.postJson(app, "/api/remote/leave", new JSONObject().put("code", code).put("phone", phone));
            } catch (Exception ignored) {}
        });
    }
}
