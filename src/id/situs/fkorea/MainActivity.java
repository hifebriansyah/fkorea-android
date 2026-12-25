package id.situs.fkorea;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.view.animation.LinearInterpolator;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static class DramaItem {
        int id;
        String title;
        String cover;
        int mp4Count;
    }

    private static final String[] TABS = {"List", "New", "Popular"}, KEYS = {"list", "new", "popular"};

    private final List<List<DramaItem>> lists = new ArrayList<>();
    private final DramaGridAdapter[] adapters = new DramaGridAdapter[3];
    private final PullToRefreshLayout[] pulls = new PullToRefreshLayout[3];
    private final TextView[] tabViews = new TextView[3];
    private final String[] errors = new String[3];
    private final boolean[] loading = new boolean[3];
    private int activeTab = 0;
    private SwipePager pager;
    private TextView diskBadge, statusText;
    private ImageView loaderView, castBtn;
    private ObjectAnimator loaderAnim;
    private String diskTooltip = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient.applyFullscreen(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#100F12"));

        // Top Bar (seamless with background)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#100F12"));
        topBar.setPadding(dp(16), dp(14), dp(10), dp(12));

        ImageView logoView = new ImageView(this);
        logoView.setImageResource(R.mipmap.ic_launcher);
        logoView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        ApiClient.clipRounded(logoView, dp(8));
        topBar.addView(logoView, new LinearLayout.LayoutParams(dp(32), dp(32)));

        View titleSpacer = new View(this);
        topBar.addView(titleSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        diskBadge = new TextView(this);
        diskBadge.setText("--%");
        diskBadge.setTextColor(Color.parseColor("#F3F2F7"));
        diskBadge.setTextSize(11f);
        diskBadge.setTypeface(Typeface.DEFAULT_BOLD);
        diskBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable dBg = new GradientDrawable();
        dBg.setColor(Color.TRANSPARENT);
        dBg.setCornerRadius(dp(99));
        dBg.setStroke(dp(1), Color.parseColor("#DB2777"));
        diskBadge.setBackground(dBg);
        diskBadge.setOnClickListener(v -> {
            if (!diskTooltip.isEmpty()) Toast.makeText(this, diskTooltip, Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.setMargins(0, 0, dp(6), 0);
        topBar.addView(diskBadge, dLp);

        castBtn = makeIconBtn(R.drawable.ic_cast);
        castBtn.setContentDescription("Remote control");
        castBtn.setOnClickListener(v -> startActivity(new Intent(this,
                Remote.code(this) != null ? RemoteActivity.class : ScanActivity.class)));
        topBar.addView(castBtn);

        ImageView gearBtn = makeIconBtn(R.drawable.ic_settings);
        gearBtn.setOnClickListener(v -> showSettingsDialog());
        topBar.addView(gearBtn);

        ImageView searchBtn = makeIconBtn(R.drawable.ic_search);
        searchBtn.setOnClickListener(v -> {
            startActivity(new Intent(this, SearchActivity.class));
            overridePendingTransition(R.anim.slide_in_bottom, R.anim.hold);
        });
        topBar.addView(searchBtn);

        root.addView(topBar);

        // Tabs
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(12), dp(4), dp(12), dp(6));
        for (int i = 0; i < TABS.length; i++) {
            tabViews[i] = makeTab(TABS[i], i);
            tabs.addView(tabViews[i], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(tabs);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#9893A5"));
        statusText.setTextSize(12f);
        statusText.setPadding(dp(14), dp(4), dp(14), dp(4));
        statusText.setVisibility(View.GONE);
        root.addView(statusText);

        pager = new SwipePager(this);
        for (int i = 0; i < TABS.length; i++) {
            lists.add(new ArrayList<>());
            adapters[i] = new DramaGridAdapter(lists.get(i));
            pulls[i] = makeTabPage(lists.get(i), adapters[i]);
            pager.addView(pulls[i]);
        }
        pager.setOnPageChangeListener(page -> {
            activeTab = page;
            updateTabsUI();
            showState();
        });
        FrameLayout contentWrap = new FrameLayout(this);
        contentWrap.addView(pager, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        loaderView = new ImageView(this);
        loaderView.setImageResource(R.drawable.ic_loader);
        loaderView.setColorFilter(Color.parseColor("#DB2777"));
        loaderView.setVisibility(View.GONE);
        contentWrap.addView(loaderView, new FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER));

        loaderAnim = ObjectAnimator.ofFloat(loaderView, "rotation", 0f, 360f);
        loaderAnim.setDuration(850);
        loaderAnim.setRepeatCount(ValueAnimator.INFINITE);
        loaderAnim.setInterpolator(new LinearInterpolator());

        root.addView(contentWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        ApiClient.applyFullscreen(this);
        updateTabsUI();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        castBtn.setColorFilter(Color.parseColor(Remote.code(this) != null ? "#DB2777" : "#F3F2F7"));
        loadAll();
    }

    private PullToRefreshLayout makeTabPage(List<DramaItem> list, DramaGridAdapter ad) {
        GridView grid = new GridView(this);
        grid.setNumColumns(2);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(12));
        grid.setPadding(dp(12), dp(8), dp(12), dp(12));
        grid.setClipToPadding(false);
        grid.setAdapter(ad);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            DramaItem it = list.get(pos);
            Intent intent = new Intent(this, DramaActivity.class);
            intent.putExtra("id", it.id);
            intent.putExtra("title", it.title);
            intent.putExtra("cover", it.cover);
            startActivity(intent);
        });
        return new PullToRefreshLayout(this, grid, this::loadAll);
    }

    private TextView makeTab(String label, int idx) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(8), dp(8), dp(8), dp(8));
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setOnClickListener(v -> {
            activeTab = idx;
            updateTabsUI();
            showState();
            pager.setCurrentPage(idx, true);
        });
        return tv;
    }

    private void updateTabsUI() {
        TextView[] arr = tabViews;
        for (int i = 0; i < arr.length; i++) {
            boolean act = (i == activeTab);
            arr[i].setTextColor(act ? Color.WHITE : Color.parseColor("#9893A5"));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(8));
            bg.setColor(act ? Color.parseColor("#DB2777") : Color.TRANSPARENT);
            arr[i].setBackground(bg);
        }
    }

    private void showLoader(boolean show) {
        if (show) {
            loaderView.setVisibility(View.VISIBLE);
            if (!loaderAnim.isRunning()) loaderAnim.start();
        } else {
            loaderAnim.cancel();
            loaderView.setVisibility(View.GONE);
        }
    }

    /** The loader or the error of the open tab. */
    private void showState() {
        boolean empty = lists.get(activeTab).isEmpty();
        showLoader(empty && loading[activeTab]);
        String words = errors[activeTab] != null ? "Error: " + errors[activeTab]
                : empty && !loading[activeTab] ? (activeTab == 0 ? "Your list is empty. Search for a drama to add it." : "No dramas found.") : null;
        statusText.setText(words);
        statusText.setVisibility(words == null ? View.GONE : View.VISIBLE);
    }

    private void loadAll() {
        for (int i = 0; i < TABS.length; i++) load(i);
        ApiClient.EXEC.execute(() -> {
            try {
                JSONObject disk = ApiClient.getJson(this, "/api/disk");
                ApiClient.MAIN.post(() -> showDisk(disk));
            } catch (Exception ignored) {}
        });
        showState();
    }

    private void load(int tab) {
        if (loading[tab]) return;
        loading[tab] = true;
        ApiClient.EXEC.execute(() -> {
            List<DramaItem> found = null;
            String error = null;
            try {
                found = parseArray(ApiClient.getJson(this, "/api/lists?tab=" + KEYS[tab]).optJSONArray("items"));
            } catch (Exception e) {
                error = e.getMessage();
            }
            List<DramaItem> items = found;
            String said = error;
            ApiClient.MAIN.post(() -> {
                loading[tab] = false;
                errors[tab] = items == null ? String.valueOf(said) : null;
                pulls[tab].setRefreshing(false);
                if (items != null) {
                    lists.get(tab).clear();
                    lists.get(tab).addAll(items);
                    adapters[tab].notifyDataSetChanged();
                }
                showState();
            });
        });
    }

    private void showDisk(JSONObject disk) {
        int pct = disk.optInt("freePercent", 0);
        double gb = 1024.0 * 1024.0 * 1024.0;
        diskTooltip = String.format("HDD Free: %.1f / %.1f GB (%d%%)", disk.optDouble("freeBytes", 0) / gb, disk.optDouble("totalBytes", 0) / gb, pct);
        diskBadge.setText(pct + "%");
        diskBadge.setTextColor(Color.parseColor(pct < 10 ? "#FCA5A5" : pct < 30 ? "#FCD34D" : "#F3F2F7"));
        GradientDrawable bg = ApiClient.roundedBg(Color.TRANSPARENT, dp(99));
        bg.setStroke(dp(1), Color.parseColor(pct < 10 ? "#EF4444" : pct < 30 ? "#F59E0B" : "#DB2777"));
        diskBadge.setBackground(bg);
    }

    private List<DramaItem> parseArray(JSONArray arr) {
        List<DramaItem> out = new ArrayList<>();
        for (int i = 0; arr != null && i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            DramaItem it = new DramaItem();
            it.id = o.optInt("id");
            it.title = o.optString("title");
            it.cover = "/cover/" + it.id;
            it.mp4Count = o.optInt("downloaded");
            out.add(it);
        }
        return out;
    }

    private void showSettingsDialog() {
        ApiClient.EXEC.execute(() -> {
            JSONObject cfg = null;
            try { cfg = ApiClient.getJson(this, "/api/settings"); } catch (Exception ignored) {}
            final JSONObject fCfg = cfg;
            ApiClient.MAIN.post(() -> {
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                int pad = dp(20);
                box.setPadding(pad, dp(12), pad, 0);

                TextView l1 = new TextView(this); l1.setText("Server URL"); box.addView(l1);
                EditText urlIn = new EditText(this);
                urlIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
                urlIn.setText(ApiClient.getBaseUrl(this));
                box.addView(urlIn);

                TextView l3 = new TextView(this); l3.setText("Speed Limit"); box.addView(l3);
                Spinner rateSpin = new Spinner(this);
                String[] labels = {"500 KB/s", "1 MB/s (Default)", "2 MB/s", "Unlimited"};
                final int[] vals = {512, 1024, 2048, 0};
                rateSpin.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels));
                int curRate = fCfg != null ? fCfg.optInt("limitKb", 1024) : 1024;
                for (int i = 0; i < vals.length; i++) if (vals[i] == curRate) rateSpin.setSelection(i);
                box.addView(rateSpin);

                CheckBox autoChk = new CheckBox(this);
                autoChk.setText("Download new episodes of My List");
                autoChk.setChecked(fCfg == null || fCfg.optBoolean("auto", true));
                box.addView(autoChk);

                new AlertDialog.Builder(this)
                        .setTitle("FK Settings")
                        .setView(box)
                        .setPositiveButton("Save", (d, w) -> {
                            String u = urlIn.getText().toString().trim();
                            if (!u.isEmpty()) ApiClient.setBaseUrl(this, u);
                            int r = vals[rateSpin.getSelectedItemPosition()];
                            boolean en = autoChk.isChecked();
                            // without an answer from the server its settings are unknown, so they stay as they are
                            if (fCfg != null) ApiClient.EXEC.execute(() -> {
                                try {
                                    JSONObject patch = new JSONObject();
                                    patch.put("limitKb", r);
                                    patch.put("auto", en);
                                    ApiClient.postJson(this, "/api/settings", patch);
                                } catch (Exception ignored) {}
                            });
                            loadAll();
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });
        });
    }

    private ImageView makeIconBtn(int resId) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setColorFilter(Color.parseColor("#F3F2F7"));
        int p = dp(8);
        iv.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(36));
        lp.setMargins(dp(4), 0, 0, 0);
        iv.setLayoutParams(lp);
        return iv;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private class DramaGridAdapter extends BaseAdapter {
        private final List<DramaItem> items;
        DramaGridAdapter(List<DramaItem> items) { this.items = items; }
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return items.get(pos).id; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            DramaItem it = items.get(pos);
            FrameLayout card = new FrameLayout(MainActivity.this);
            card.setBackground(ApiClient.roundedBg(Color.parseColor("#18171C"), dp(12)));
            ApiClient.clipRounded(card, dp(12));

            ImageView iv = new ImageView(MainActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(Color.parseColor("#222028"));
            card.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ApiClient.cardHeight(MainActivity.this)));
            ApiClient.loadImage(it.cover, iv);

            View grad = new View(MainActivity.this);
            GradientDrawable scrim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0xCC000000});
            grad.setBackground(scrim);
            card.addView(grad, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(70), Gravity.BOTTOM));

            TextView tv = new TextView(MainActivity.this);
            tv.setText(it.title);
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(13.5f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setMaxLines(2);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setPadding(dp(10), dp(8), dp(10), dp(10));
            card.addView(tv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM));

            if (it.mp4Count > 0) {
                TextView badge = new TextView(MainActivity.this);
                badge.setText(String.valueOf(it.mp4Count));
                badge.setTextColor(Color.WHITE);
                badge.setTextSize(11f);
                badge.setTypeface(Typeface.DEFAULT_BOLD);
                badge.setPadding(dp(7), dp(3), dp(7), dp(3));
                badge.setBackground(ApiClient.roundedBg(Color.parseColor("#DB2777"), dp(6)));
                FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.TOP | Gravity.START);
                bp.setMargins(dp(8), dp(8), 0, 0);
                card.addView(badge, bp);
            }

            return card;
        }
    }
}
