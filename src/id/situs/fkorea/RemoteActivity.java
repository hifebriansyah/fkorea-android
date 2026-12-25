package id.situs.fkorea;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

/** The buttons for the web page this phone is connected to. */
public class RemoteActivity extends Activity {
    private ImageView cover, playBtn, prevBtn, nextBtn, muteBtn;
    private TextView titleTv, epTv, noteTv, timeTv, lengthTv, rateBtn, fullBtn, subsBtn;
    private SeekBar seekBar, volumeBar;
    private LinearLayout player;

    private JSONObject state = new JSONObject();
    private long stateAt; // SystemClock.elapsedRealtime() at which `state` was true
    private boolean seeking = false, turning = false;
    private Thread listener;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            showTime();
            ApiClient.MAIN.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient.applyFullscreen(this);

        LinearLayout root = column();
        root.setBackgroundColor(Color.parseColor("#100F12"));

        LinearLayout top = row();
        top.setPadding(dp(10), dp(12), dp(12), dp(10));
        ImageView back = icon(R.drawable.ic_arrow_left, "Back", 40, 8);
        back.setOnClickListener(v -> finish());
        top.addView(back);
        TextView heading = text("Remote", 16f, true);
        heading.setPadding(dp(6), 0, 0, 0);
        top.addView(heading, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView leave = pill("Disconnect");
        leave.setOnClickListener(v -> {
            Remote.leave(this);
            finish();
        });
        top.addView(leave);
        root.addView(top);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout page = column();
        page.setGravity(Gravity.CENTER);
        page.setPadding(dp(22), dp(8), dp(22), dp(28));

        cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackgroundColor(Color.parseColor("#222028"));
        ApiClient.clipRounded(cover, dp(14));
        page.addView(cover, new LinearLayout.LayoutParams(dp(288), dp(162)));

        titleTv = text("", 17f, true);
        titleTv.setGravity(Gravity.CENTER);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleTv.setPadding(0, dp(16), 0, dp(4));
        page.addView(titleTv);
        epTv = text("", 13f, false);
        epTv.setTextColor(Color.parseColor("#9893A5"));
        page.addView(epTv);
        noteTv = text("Connecting...", 13f, false);
        noteTv.setTextColor(Color.parseColor("#FCD34D"));
        noteTv.setGravity(Gravity.CENTER);
        noteTv.setPadding(0, dp(8), 0, 0);
        page.addView(noteTv);

        player = column();
        player.setGravity(Gravity.CENTER_HORIZONTAL);

        seekBar = bar(1000);
        seekBar.setContentDescription("Position");
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) timeTv.setText(fmtTime(progress));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { seeking = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                seeking = false;
                expect("time", sb.getProgress());
                send("seek", sb.getProgress());
            }
        });
        LinearLayout.LayoutParams sp = wide();
        sp.setMargins(0, dp(18), 0, 0);
        player.addView(seekBar, sp);
        LinearLayout times = row();
        times.setPadding(dp(14), 0, dp(14), 0);
        timeTv = text("0:00", 12f, false);
        lengthTv = text("0:00", 12f, false);
        times.addView(timeTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        times.addView(lengthTv);
        player.addView(times, wide());

        LinearLayout main = row();
        main.setGravity(Gravity.CENTER);
        main.setPadding(0, dp(14), 0, dp(10));
        TextView less = round("-10", "10 seconds back");
        less.setOnClickListener(v -> jump(-10));
        prevBtn = circle(R.drawable.ic_prev, "Previous episode", 52, 15);
        prevBtn.setOnClickListener(v -> send("prev", 0));
        playBtn = circle(R.drawable.ic_play, "Play", 72, 21);
        playBtn.setBackground(ApiClient.roundedBg(Color.parseColor("#DB2777"), dp(36)));
        playBtn.setOnClickListener(v -> {
            expect("playing", !state.optBoolean("playing"));
            send("toggle", 0);
        });
        nextBtn = circle(R.drawable.ic_next, "Next episode", 52, 15);
        nextBtn.setOnClickListener(v -> send("next", 0));
        TextView more = round("+10", "10 seconds on");
        more.setOnClickListener(v -> jump(10));
        for (View v : new View[]{less, prevBtn, playBtn, nextBtn, more}) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
            lp.setMargins(dp(5), 0, dp(5), 0);
            main.addView(v, lp);
        }
        player.addView(main);

        subsBtn = pill("Subtitles");
        subsBtn.setTextSize(14f);
        subsBtn.setOnClickListener(v -> send("subs", 0));
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kp.setMargins(0, dp(4), 0, dp(4));
        player.addView(subsBtn, kp);

        LinearLayout sound = row();
        muteBtn = icon(R.drawable.ic_volume, "Mute", 44, 11);
        muteBtn.setOnClickListener(v -> {
            expect("muted", !state.optBoolean("muted"));
            send("mute", 0);
        });
        sound.addView(muteBtn);
        volumeBar = bar(100);
        volumeBar.setContentDescription("Volume");
        volumeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {}
            @Override public void onStartTrackingTouch(SeekBar sb) { turning = true; }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                turning = false;
                setVolume(sb.getProgress() / 100.0);
            }
        });
        sound.addView(volumeBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams vp = wide();
        vp.setMargins(0, dp(6), 0, dp(10));
        player.addView(sound, vp);

        LinearLayout extra = row();
        extra.setGravity(Gravity.CENTER);
        rateBtn = pill("1x");
        rateBtn.setContentDescription("Playback speed");
        rateBtn.setOnClickListener(v -> send("rate", 0));
        fullBtn = pill("Full screen");
        fullBtn.setOnClickListener(v -> send("full", 0));
        TextView stop = pill("Stop");
        stop.setOnClickListener(v -> send("close", 0));
        for (TextView v : new TextView[]{rateBtn, fullBtn, stop}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(5), 0, dp(5), 0);
            extra.addView(v, lp);
        }
        player.addView(extra);
        page.addView(player, wide());

        scroll.addView(page);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        ApiClient.applyFullscreen(this);
        cover.setVisibility(View.GONE);
        player.setVisibility(View.GONE);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        String code = Remote.code(this);
        if (code == null) {
            gone();
            return;
        }
        listener = new Thread(() -> listen(code), "remote");
        listener.start();
        ApiClient.MAIN.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (listener != null) listener.interrupt();
        listener = null;
        ApiClient.MAIN.removeCallbacks(tick);
    }

    private void listen(String code) {
        long version = 0;
        Thread me = Thread.currentThread();
        while (!me.isInterrupted()) {
            try {
                JSONObject news = Remote.state(this, code, version);
                version = news.optLong("version");
                ApiClient.MAIN.post(() -> { if (listener == me) show(news); });
            } catch (Exception e) {
                version = 0;
                boolean over = Remote.isGone(e);
                ApiClient.MAIN.post(() -> {
                    if (listener != me) return;
                    if (over) {
                        Remote.forget(this);
                        gone();
                    } else note("Can't reach the server. Trying again...");
                });
                if (over) return;
                try { Thread.sleep(2000); } catch (InterruptedException stop) { return; }
            }
        }
    }

    private void gone() {
        Toast.makeText(this, "The web page was disconnected", Toast.LENGTH_SHORT).show();
        finish();
    }

    private void note(String words) {
        noteTv.setText(words == null ? "" : words);
        noteTv.setVisibility(words == null ? View.GONE : View.VISIBLE);
    }

    private void show(JSONObject news) {
        JSONObject now = news.optJSONObject("state");
        state = now == null ? new JSONObject() : now;
        stateAt = SystemClock.elapsedRealtime() - news.optLong("ageMs");
        boolean online = news.optBoolean("online"), on = state.optInt("id") > 0;
        cover.setVisibility(on ? View.VISIBLE : View.GONE);
        player.setVisibility(on ? View.VISIBLE : View.GONE);
        titleTv.setText(on ? state.optString("title") : "Connected");
        epTv.setText(on ? "Episode " + ApiClient.number(state.optDouble("ep", 0)) : "Choose a downloaded episode in this app.\nIt plays on the web page.");
        epTv.setGravity(Gravity.CENTER);
        note(!online ? "The web page is closed or does not answer."
                : !on ? null
                : state.optBoolean("blocked") ? "Click once on the web page to let it play."
                : state.optBoolean("failed") ? "This episode could not be played." : null);
        if (on && !state.optString("cover").equals(cover.getTag())) ApiClient.loadImage(state.optString("cover"), cover);
        showControls();
    }

    private void showControls() {
        boolean playing = state.optBoolean("playing"), muted = state.optBoolean("muted");
        playBtn.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        playBtn.setContentDescription(playing ? "Pause" : "Play");
        for (ImageView v : new ImageView[]{prevBtn, nextBtn}) {
            boolean there = state.optBoolean(v == prevBtn ? "prev" : "next");
            v.setEnabled(there);
            v.setAlpha(there ? 1f : 0.35f);
        }
        String subs = state.optString("subs");
        subsBtn.setVisibility(subs.isEmpty() ? View.INVISIBLE : View.VISIBLE); // the buttons around it stay in place
        subsBtn.setText("Subtitles: " + subs);
        muteBtn.setImageResource(muted ? R.drawable.ic_volume_x : R.drawable.ic_volume);
        muteBtn.setContentDescription(muted ? "Unmute" : "Mute");
        if (!turning) volumeBar.setProgress(muted ? 0 : (int) Math.round(state.optDouble("volume", 1) * 100));
        rateBtn.setText(String.valueOf(state.optDouble("rate", 1)).replaceAll("\\.0$", "") + "x");
        fullBtn.setText(state.optBoolean("full") ? "Exit full screen" : "Full screen");
        showTime();
    }

    /** Where the video is by now: the page tells it only now and then. */
    private double position() {
        double t = state.optDouble("time", 0), length = state.optDouble("length", 0);
        if (state.optBoolean("playing")) t += (SystemClock.elapsedRealtime() - stateAt) / 1000.0 * state.optDouble("rate", 1);
        return length > 0 ? Math.min(t, length) : t;
    }

    private void showTime() {
        int length = (int) state.optDouble("length", 0);
        lengthTv.setText(fmtTime(length));
        seekBar.setEnabled(length > 0);
        if (seeking) return;
        seekBar.setMax(Math.max(1, length));
        seekBar.setProgress((int) position());
        timeTv.setText(fmtTime((int) position()));
    }

    /** Shows a change at once; the page's answer follows. */
    private void expect(String name, Object value) {
        try {
            double t = position();
            stateAt = SystemClock.elapsedRealtime();
            state.put("time", t);
            state.put(name, value);
        } catch (JSONException ignored) {}
        showControls();
    }

    private void jump(int seconds) {
        double length = state.optDouble("length", 0);
        expect("time", Math.max(0, Math.min(position() + seconds, length)));
        send("jump", seconds);
    }

    private void setVolume(double volume) {
        expect("muted", false);
        expect("volume", volume);
        send("volume", volume);
    }

    /** The phone's volume buttons change the volume of the web page. */
    @Override
    public boolean onKeyDown(int key, KeyEvent event) {
        boolean up = key == KeyEvent.KEYCODE_VOLUME_UP;
        if ((!up && key != KeyEvent.KEYCODE_VOLUME_DOWN) || state.optInt("id") == 0) return super.onKeyDown(key, event);
        double now = state.optBoolean("muted") ? 0 : state.optDouble("volume", 1);
        setVolume(Math.max(0, Math.min(1, Math.round(now * 20 + (up ? 1 : -1)) / 20.0)));
        return true;
    }

    @Override
    public boolean onKeyUp(int key, KeyEvent event) {
        boolean volume = key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN;
        return volume && state.optInt("id") > 0 || super.onKeyUp(key, event);
    }

    private void send(String what, double value) {
        try {
            Remote.send(this, new JSONObject().put("do", what).put("value", value), error -> {
                if (error != null && listener != null) Toast.makeText(this, error, Toast.LENGTH_SHORT).show();
            });
        } catch (JSONException ignored) {}
    }

    // --- Parts of the screen

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView text(String words, float size, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(words);
        tv.setTextColor(Color.parseColor("#F3F2F7"));
        tv.setTextSize(size);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private TextView pill(String words) {
        TextView tv = text(words, 13f, true);
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(dp(56));
        tv.setPadding(dp(16), dp(11), dp(16), dp(11));
        GradientDrawable bg = ApiClient.roundedBg(Color.parseColor("#222028"), dp(22));
        bg.setStroke(dp(1), Color.parseColor("#2C2935"));
        tv.setBackground(bg);
        return tv;
    }

    private TextView round(String words, String label) {
        TextView tv = text(words, 14f, true);
        tv.setGravity(Gravity.CENTER);
        tv.setContentDescription(label);
        tv.setBackground(ApiClient.roundedBg(Color.parseColor("#222028"), dp(26)));
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(52)));
        return tv;
    }

    private ImageView icon(int drawing, String label, int size, int padding) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(drawing);
        iv.setContentDescription(label);
        iv.setPadding(dp(padding), dp(padding), dp(padding), dp(padding));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return iv;
    }

    private ImageView circle(int drawing, String label, int size, int padding) {
        ImageView iv = icon(drawing, label, size, padding);
        iv.setBackground(ApiClient.roundedBg(Color.parseColor("#222028"), dp(size) / 2f));
        return iv;
    }

    private SeekBar bar(int max) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.getProgressDrawable().setColorFilter(Color.parseColor("#DB2777"), PorterDuff.Mode.SRC_IN);
        sb.getThumb().setColorFilter(Color.parseColor("#DB2777"), PorterDuff.Mode.SRC_IN);
        return sb;
    }

    private static String fmtTime(int s) {
        return s >= 3600 ? String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format("%d:%02d", s / 60, s % 60);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
