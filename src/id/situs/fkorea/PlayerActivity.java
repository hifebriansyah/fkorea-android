package id.situs.fkorea;

import android.app.Activity;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class PlayerActivity extends Activity {
    private static final String KEY_SUBS = "subs";

    private String dramaTitle;
    private int[] ids; // all episodes in their order
    private String[] numbers;
    private boolean[] there; // which ones are downloaded
    private String[] early; // addresses of those that are still being downloaded
    private int at; // the one that plays
    private TextView subsTv, subsBtn;
    private final List<String> languages = new ArrayList<>();
    private Subtitles subtitles;
    private VideoView videoView;
    private FrameLayout controlsOverlay;
    private LinearLayout actionWrap;
    private TextView titleTv, timeTv, speedBtn, jumpLeftTv, jumpRightTv;
    private SeekBar seekBar;
    private ImageView playPauseBtn, prevEpBtn, nextEpBtn;
    private FrameLayout root;
    private MediaPlayer mediaPlayer;
    private float playbackSpeed = 1.0f;
    private static final float[] SPEEDS = {1.0f, 1.25f, 1.5f, 2.0f, 0.75f};
    private int speedIdx = 0;
    private int videoW = 0, videoH = 0;
    private boolean fillScreen = false;
    private int countdownSec = 0;
    private boolean isDestroyed = false;
    private boolean seeking = false;
    private double partHere = 1; // of the playing episode, less than 1 while it is still being downloaded

    private final Runnable hideControlsTask = () -> {
        if (!isDestroyed && videoView.isPlaying() && controlsOverlay != null) {
            controlsOverlay.setVisibility(View.GONE);
        }
    };

    private final Runnable tickTask = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed) return;
            updateProgressUI();
            ApiClient.MAIN.postDelayed(this, 500);
        }
    };

    private final Runnable subsTask = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed) return;
            String now = subtitles == null ? "" : subtitles.at(videoView.getCurrentPosition());
            if (!now.contentEquals(subsTv.getText())) subsTv.setText(now);
            subsTv.setVisibility(now.isEmpty() ? View.GONE : View.VISIBLE);
            subsTv.setTranslationY(controlsOverlay.getVisibility() == View.VISIBLE ? -dp(40) : 0); // above the seek bar
            ApiClient.MAIN.postDelayed(this, 100);
        }
    };

    /** How much of an unfinished episode is on the server. Stops when the download is over. */
    private final Runnable partTask = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed || partHere >= 1) return;
            int ep = ids[at];
            ApiClient.EXEC.execute(() -> {
                try {
                    JSONObject answer = ApiClient.getJson(PlayerActivity.this, "/api/downloads");
                    JSONArray waiting = answer.getJSONArray("waiting");
                    double part = 1;
                    for (int i = 0; i < waiting.length(); i++) {
                        JSONObject j = waiting.getJSONObject(i);
                        if (j.optInt("epId") == ep && j.optLong("total") > 0) part = Math.min(0.999, j.optDouble("done") / j.optLong("total"));
                    }
                    final double now = part;
                    ApiClient.MAIN.post(() -> { if (ids[at] == ep) partHere = now; });
                } catch (Exception ignored) {} // the next round asks again
            });
            ApiClient.MAIN.postDelayed(this, 2000);
        }
    };

    private final Runnable countdownTask = new Runnable() {
        @Override
        public void run() {
            if (isDestroyed || countdownSec <= 0) return;
            countdownSec--;
            if (countdownSec <= 0) {
                playEpisode(at + 1);
            } else {
                showNextCountdownUI();
                ApiClient.MAIN.postDelayed(this, 1000);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);

        dramaTitle = getIntent().getStringExtra("title");
        ids = getIntent().getIntArrayExtra("ids");
        numbers = getIntent().getStringArrayExtra("numbers");
        there = getIntent().getBooleanArrayExtra("there");
        early = getIntent().getStringArrayExtra("early");
        at = getIntent().getIntExtra("at", 0);
        if (ids == null || numbers == null || there == null || early == null || at < 0 || at >= ids.length) {
            finish();
            return;
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        videoView = new VideoView(this);
        root.addView(videoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.CENTER));

        subsTv = new TextView(this);
        subsTv.setTextColor(Color.WHITE);
        subsTv.setTextSize(20f);
        subsTv.setTypeface(Typeface.DEFAULT_BOLD);
        subsTv.setGravity(Gravity.CENTER);
        subsTv.setShadowLayer(dp(3), 0, dp(1), Color.BLACK);
        subsTv.setPadding(dp(10), dp(3), dp(10), dp(3));
        subsTv.setBackground(ApiClient.roundedBg(Color.argb(90, 0, 0, 0), dp(6)));
        subsTv.setVisibility(View.GONE);
        FrameLayout.LayoutParams sup = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sup.setMargins(dp(60), 0, dp(60), dp(28));
        root.addView(subsTv, sup);

        // Double-tap (-5s / +5s) feedback labels
        jumpLeftTv = makeJumpPill("-5s");
        FrameLayout.LayoutParams jlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.START);
        jlp.setMargins(dp(48), 0, 0, 0);
        root.addView(jumpLeftTv, jlp);

        jumpRightTv = makeJumpPill("+5s");
        FrameLayout.LayoutParams jrp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.END);
        jrp.setMargins(0, 0, dp(48), 0);
        root.addView(jumpRightTv, jrp);

        // Controls overlay (title shows only when controls are visible)
        controlsOverlay = new FrameLayout(this);
        controlsOverlay.setBackgroundColor(Color.argb(115, 0, 0, 0));

        // Top bar: Close button + Title
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        ImageView closeBtn = new ImageView(this);
        closeBtn.setImageResource(R.drawable.ic_x);
        closeBtn.setColorFilter(Color.WHITE);
        int cp = dp(10);
        closeBtn.setPadding(cp, cp, cp, cp);
        GradientDrawable cBg = new GradientDrawable();
        cBg.setShape(GradientDrawable.OVAL);
        cBg.setColor(Color.argb(160, 16, 15, 18));
        closeBtn.setBackground(cBg);
        closeBtn.setOnClickListener(v -> finish());
        topBar.addView(closeBtn, new LinearLayout.LayoutParams(dp(42), dp(42)));

        titleTv = new TextView(this);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(15f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setSingleLine(true);
        titleTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleTv.setPadding(dp(12), 0, dp(16), 0);
        topBar.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        tlp.setMargins(dp(18), dp(16), dp(18), 0);
        controlsOverlay.addView(topBar, tlp);

        // Center controls: Previous Ep | Play/Pause | Next Ep
        LinearLayout centerBar = new LinearLayout(this);
        centerBar.setOrientation(LinearLayout.HORIZONTAL);
        centerBar.setGravity(Gravity.CENTER);

        prevEpBtn = makeCircleIconBtn(R.drawable.ic_prev, 52, 13);
        prevEpBtn.setOnClickListener(v -> {
            if (hasPrevEp()) playEpisode(at - 1);
            scheduleAutoHide();
        });
        centerBar.addView(prevEpBtn);

        playPauseBtn = makeCircleIconBtn(R.drawable.ic_pause, 62, 15);
        LinearLayout.LayoutParams pplp = (LinearLayout.LayoutParams) playPauseBtn.getLayoutParams();
        pplp.setMargins(dp(24), 0, dp(24), 0);
        playPauseBtn.setOnClickListener(v -> {
            if (videoView.isPlaying()) {
                videoView.pause();
                playPauseBtn.setImageResource(R.drawable.ic_play);
                ApiClient.MAIN.removeCallbacks(hideControlsTask);
            } else {
                videoView.start();
                playPauseBtn.setImageResource(R.drawable.ic_pause);
                scheduleAutoHide();
            }
        });
        centerBar.addView(playPauseBtn);

        nextEpBtn = makeCircleIconBtn(R.drawable.ic_next, 52, 13);
        nextEpBtn.setOnClickListener(v -> {
            if (hasNextEp()) playEpisode(at + 1);
            scheduleAutoHide();
        });
        centerBar.addView(nextEpBtn);

        controlsOverlay.addView(centerBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        // Bottom time + seekbar + speed
        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        bottomBar.setPadding(dp(18), dp(10), dp(18), dp(16));

        timeTv = new TextView(this);
        timeTv.setText("00:00 / 00:00");
        timeTv.setTextColor(Color.WHITE);
        timeTv.setTextSize(12f);
        timeTv.setPadding(0, 0, dp(10), 0);
        bottomBar.addView(timeTv);

        seekBar = new SeekBar(this);
        seekBar.setProgressTintList(ColorStateList.valueOf(Color.parseColor("#DB2777")));
        seekBar.setSecondaryProgressTintList(ColorStateList.valueOf(Color.WHITE)); // what is on the server
        seekBar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.WHITE));
        seekBar.getThumb().setColorFilter(Color.parseColor("#DB2777"), PorterDuff.Mode.SRC_IN);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser) timeTv.setText(fmtTime(progress) + " / " + fmtTime(sb.getMax()));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {
                seeking = true;
                ApiClient.MAIN.removeCallbacks(hideControlsTask);
            }
            @Override public void onStopTrackingTouch(SeekBar sb) {
                seeking = false;
                seekTo(sb.getProgress());
                scheduleAutoHide();
            }
        });
        bottomBar.addView(seekBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        subsBtn = makeSmallBtn("Subtitles");
        subsBtn.setVisibility(View.GONE);
        subsBtn.setOnClickListener(v -> {
            nextLanguage();
            scheduleAutoHide();
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(dp(10), 0, 0, 0);
        bottomBar.addView(subsBtn, slp);

        speedBtn = makeSmallBtn("1x");
        speedBtn.setOnClickListener(v -> {
            speedIdx = (speedIdx + 1) % SPEEDS.length;
            playbackSpeed = SPEEDS[speedIdx];
            speedBtn.setText(fmtSpeed(playbackSpeed));
            applyPlaybackSpeed();
            scheduleAutoHide();
        });
        bottomBar.addView(speedBtn, new LinearLayout.LayoutParams(slp));

        controlsOverlay.addView(bottomBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        root.addView(controlsOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // The next episode
        actionWrap = new LinearLayout(this);
        actionWrap.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams ap = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        ap.setMargins(0, 0, dp(20), dp(64));
        root.addView(actionWrap, ap);

        // Gesture detector for single-tap toggle & YouTube double-tap -5s / +5s
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (controlsOverlay.getVisibility() == View.VISIBLE) {
                    controlsOverlay.setVisibility(View.GONE);
                    ApiClient.MAIN.removeCallbacks(hideControlsTask);
                } else {
                    controlsOverlay.setVisibility(View.VISIBLE);
                    scheduleAutoHide();
                }
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                int dur = videoView.getDuration();
                int pos = videoView.getCurrentPosition();
                if (dur <= 0) return true;
                if (e.getX() < root.getWidth() / 2f) {
                    seekTo(pos - 5000);
                    flashJump(jumpLeftTv);
                } else {
                    seekTo(pos + 5000);
                    flashJump(jumpRightTv);
                }
                updateProgressUI();
                return true;
            }
        });

        final ScaleGestureDetector sgd = new ScaleGestureDetector(this, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                float sf = detector.getScaleFactor();
                if (sf > 1.12f && !fillScreen) {
                    applyFillMode(true);
                } else if (sf < 0.88f && fillScreen) {
                    applyFillMode(false);
                }
                return true;
            }
        });

        root.setOnTouchListener((v, ev) -> {
            sgd.onTouchEvent(ev);
            if (!sgd.isInProgress()) {
                gd.onTouchEvent(ev);
            }
            return true;
        });

        setContentView(root);
        ApiClient.applyFullscreen(this);
        playEpisode(at);
    }

    private String fmtSpeed(float s) {
        if (s == 1.0f) return "1x";
        if (s == 2.0f) return "2x";
        return s + "x";
    }

    private void applyPlaybackSpeed() {
        if (mediaPlayer == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        try {
            boolean wasPlaying = videoView.isPlaying();
            PlaybackParams params = mediaPlayer.getPlaybackParams();
            params.setSpeed(playbackSpeed);
            mediaPlayer.setPlaybackParams(params);
            if (!wasPlaying) {
                videoView.pause();
            }
        } catch (Exception ignored) {}
    }

    private TextView makeSmallBtn(String words) {
        TextView tv = new TextView(this);
        tv.setText(words);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(12f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable bg = ApiClient.roundedBg(Color.argb(165, 16, 15, 18), dp(8));
        bg.setStroke(dp(1), Color.argb(90, 255, 255, 255));
        tv.setBackground(bg);
        return tv;
    }

    // --- Subtitles: the chosen language is kept for the next episode

    private String wantedLanguage() {
        String kept = getSharedPreferences(ApiClient.PREFS, MODE_PRIVATE).getString(KEY_SUBS, "en");
        return "off".equals(kept) || languages.contains(kept) ? kept
                : languages.contains("en") ? "en" : languages.isEmpty() ? "off" : languages.get(0);
    }

    private void nextLanguage() {
        if (languages.isEmpty()) return;
        List<String> all = new ArrayList<>(languages);
        all.add("off");
        String next = all.get((all.indexOf(wantedLanguage()) + 1) % all.size());
        getSharedPreferences(ApiClient.PREFS, MODE_PRIVATE).edit().putString(KEY_SUBS, next).apply();
        loadSubtitles();
    }

    private void findLanguages() {
        int ep = ids[at];
        languages.clear();
        subtitles = null;
        subsBtn.setVisibility(View.GONE);
        ApiClient.EXEC.execute(() -> {
            try {
                JSONArray found = ApiClient.getJson(this, "/api/subs/" + ep).getJSONArray("langs");
                ApiClient.MAIN.post(() -> {
                    if (isDestroyed || ids[at] != ep) return;
                    for (int i = 0; i < found.length(); i++) languages.add(found.optString(i));
                    subsBtn.setVisibility(View.VISIBLE);
                    subsBtn.setEnabled(!languages.isEmpty());
                    subsBtn.setAlpha(languages.isEmpty() ? 0.5f : 1f);
                    if (languages.isEmpty()) subsBtn.setText("No subtitles");
                    else loadSubtitles();
                });
            } catch (Exception ignored) {} // plays without subtitles
        });
    }

    private void loadSubtitles() {
        int ep = ids[at];
        String language = wantedLanguage();
        subtitles = null;
        subsBtn.setText("off".equals(language) ? "Subtitles off" : Subtitles.language(language));
        if ("off".equals(language)) return;
        ApiClient.EXEC.execute(() -> {
            try {
                Subtitles found = new Subtitles(ApiClient.getText(this, "/sub/" + ep + "/" + language));
                ApiClient.MAIN.post(() -> {
                    if (!isDestroyed && ids[at] == ep && language.equals(wantedLanguage())) subtitles = found;
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    if (!isDestroyed && ids[at] == ep) Toast.makeText(this, "Subtitles: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void flashJump(TextView tv) {
        tv.setVisibility(View.VISIBLE);
        tv.setAlpha(1f);
        tv.animate().alpha(0f).setDuration(600).withEndAction(() -> tv.setVisibility(View.GONE)).start();
    }

    private TextView makeJumpPill(String txt) {
        TextView tv = new TextView(this);
        tv.setText(txt);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(16f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(180, 16, 15, 18));
        bg.setCornerRadius(dp(99));
        tv.setBackground(bg);
        tv.setVisibility(View.GONE);
        return tv;
    }

    private void applyFillMode(boolean fill) {
        fillScreen = fill;
        if (!fill) {
            videoView.animate().scaleX(1f).scaleY(1f).setDuration(180).start();
            return;
        }
        float rw = root.getWidth();
        float rh = root.getHeight();
        float vw = videoView.getWidth();
        float vh = videoView.getHeight();
        float scale = 1.25f;
        if (rw > 0 && rh > 0 && vw > 0 && vh > 0) {
            scale = Math.max(rw / vw, rh / vh);
            if (scale < 1.05f && videoW > 0 && videoH > 0) {
                float screenAspect = rw / rh;
                float videoAspect = (float) videoW / videoH;
                scale = screenAspect > videoAspect ? screenAspect / videoAspect : videoAspect / screenAspect;
            }
        }
        videoView.animate().scaleX(scale).scaleY(scale).setDuration(180).start();
    }

    private ImageView makeCircleIconBtn(int resId, int sizeDp, int padDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setColorFilter(Color.WHITE);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = dp(padDp);
        iv.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(Color.argb(165, 16, 15, 18));
        bg.setStroke(dp(1), Color.argb(90, 255, 255, 255));
        iv.setBackground(bg);
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return iv;
    }

    private void scheduleAutoHide() {
        ApiClient.MAIN.removeCallbacks(hideControlsTask);
        if (videoView.isPlaying()) {
            ApiClient.MAIN.postDelayed(hideControlsTask, 3000);
        }
    }

    private boolean hasPrevEp() {
        return at > 0 && there[at - 1];
    }

    private boolean hasNextEp() {
        return at + 1 < there.length && there[at + 1];
    }

    private void updateEpNavButtons() {
        prevEpBtn.setAlpha(hasPrevEp() ? 1f : 0.35f);
        prevEpBtn.setEnabled(hasPrevEp());
        nextEpBtn.setAlpha(hasNextEp() ? 1f : 0.35f);
        nextEpBtn.setEnabled(hasNextEp());
    }

    private void playEpisode(int index) {
        countdownSec = 0;
        ApiClient.MAIN.removeCallbacks(countdownTask);
        at = index;
        if (titleTv != null) {
            titleTv.setText((dramaTitle != null ? dramaTitle : "") + " - Ep " + numbers[at]);
        }
        actionWrap.removeAllViews();
        updateEpNavButtons();
        playPauseBtn.setImageResource(R.drawable.ic_pause);
        controlsOverlay.setVisibility(View.VISIBLE);

        findLanguages();
        try {
            String whole = "/video/" + ids[at], address = early[at].isEmpty() ? whole : early[at];
            partHere = early[at].isEmpty() ? 1 : 0;
            boolean[] tried = {false};
            ApiClient.MAIN.removeCallbacks(partTask);
            ApiClient.MAIN.post(partTask);
            videoView.setOnErrorListener((mp, what, extra) -> {
                if (address.equals(whole) || tried[0]) return false;
                // The server forgets the pieces some time after the download: go on with the MP4.
                int reached = videoView.getCurrentPosition();
                tried[0] = true;
                videoView.setVideoURI(Uri.parse(ApiClient.getBaseUrl(this) + whole));
                videoView.seekTo(reached);
                return true;
            });
            videoView.setVideoURI(Uri.parse(ApiClient.getBaseUrl(this) + address));
            videoView.setOnPreparedListener(mp -> {
                mediaPlayer = mp;
                videoW = mp.getVideoWidth();
                videoH = mp.getVideoHeight();
                if (fillScreen) applyFillMode(true);
                videoView.start();
                if (playbackSpeed != 1.0f) applyPlaybackSpeed();
                playPauseBtn.setImageResource(R.drawable.ic_pause);
                scheduleAutoHide();
            });
            videoView.setOnCompletionListener(mp -> {
                playPauseBtn.setImageResource(R.drawable.ic_play);
                if (hasNextEp()) {
                    countdownSec = 5;
                    showNextCountdownUI();
                    ApiClient.MAIN.postDelayed(countdownTask, 1000);
                }
            });
        } catch (Exception ignored) {}

    }

    /** While the episode is still being downloaded, only the part that is on the server can be reached. */
    private void seekTo(int ms) {
        int end = videoView.getDuration();
        if (partHere < 1) end = Math.max(videoView.getCurrentPosition(), (int) (end * partHere) - 30000);
        videoView.seekTo(Math.max(0, Math.min(ms, end)));
    }

    private void updateProgressUI() {
        if (seeking) return;
        int dur = videoView.getDuration();
        int pos = videoView.getCurrentPosition();
        if (dur > 0) {
            seekBar.setMax(dur);
            seekBar.setProgress(pos);
            seekBar.setSecondaryProgress(partHere < 1 ? (int) (dur * partHere) : 0);
            timeTv.setText(fmtTime(pos) + " / " + fmtTime(dur));
        }
    }

    private String fmtTime(int ms) {
        int sec = Math.max(0, ms / 1000);
        return sec >= 3600 ? String.format("%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60)
                : String.format("%02d:%02d", sec / 60, sec % 60);
    }

    private void showNextCountdownUI() {
        actionWrap.removeAllViews();
        Button playNow = makePill("Next: Ep " + numbers[at + 1] + " (" + countdownSec + "s) — Play");
        playNow.setOnClickListener(v -> playEpisode(at + 1));
        actionWrap.addView(playNow);

        Button cancel = makePill("Cancel");
        cancel.setOnClickListener(v -> {
            countdownSec = 0;
            ApiClient.MAIN.removeCallbacks(countdownTask);
            actionWrap.removeAllViews();
        });
        actionWrap.addView(cancel);
    }

    private Button makePill(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(13f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(14), dp(8), dp(14), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.argb(220, 16, 15, 18));
        g.setCornerRadius(dp(10));
        g.setStroke(dp(1), Color.parseColor("#DB2777"));
        b.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    @Override
    protected void onResume() {
        super.onResume();
        ApiClient.applyFullscreen(this);
        if (isFinishing()) return;
        ApiClient.MAIN.post(tickTask);
        ApiClient.MAIN.post(partTask);
        ApiClient.MAIN.post(subsTask);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ApiClient.MAIN.removeCallbacks(tickTask);
        ApiClient.MAIN.removeCallbacks(partTask);
        ApiClient.MAIN.removeCallbacks(subsTask);
        ApiClient.MAIN.removeCallbacks(countdownTask);
        ApiClient.MAIN.removeCallbacks(hideControlsTask);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        isDestroyed = true;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
