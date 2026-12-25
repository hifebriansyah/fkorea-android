package id.situs.fkorea;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class DramaActivity extends Activity {
    private static class EpItem {
        int id;
        String number;
        boolean downloaded;
        long sizeBytes;
        String state = "";
        int percent;
        long downloadedBytes;
        long totalBytes;
        double speedBps;
        String error = "";
        String play = ""; // still being downloaded, but it can be played from this address

        boolean playable() { return downloaded || !play.isEmpty(); }
    }

    private int dramaId;
    private String dramaTitle = "";
    private final List<EpItem> episodes = new ArrayList<>();
    private EpAdapter adapter;
    private TextView titleView, metaView, descView;
    private ImageView coverView, libBtn;
    private PullToRefreshLayout pullRefresh;
    private boolean inList = false;
    private boolean sortDesc = true;
    private boolean polling = false;
    private volatile boolean asking = false; // the first answer can take longer than the time between two questions

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!polling) return;
            if (!asking) fetchDetail(false);
            ApiClient.MAIN.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient.applyFullscreen(this);
        dramaId = getIntent().getIntExtra("id", 0);
        dramaTitle = getIntent().getStringExtra("title");
        if (dramaTitle == null) dramaTitle = "Drama " + dramaId;
        String cover = getIntent().getStringExtra("cover");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#100F12"));

        // Top Bar (seamless like FM)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#100F12"));
        topBar.setPadding(dp(10), dp(12), dp(12), dp(10));

        int bp = dp(8);
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_arrow_left);
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        back.setPadding(bp, bp, bp, bp);
        back.setOnClickListener(v -> finish());
        topBar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        View spacer = new View(this);
        topBar.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        ImageView downloadBtn = new ImageView(this);
        downloadBtn.setImageResource(R.drawable.ic_download);
        downloadBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        downloadBtn.setPadding(bp, bp, bp, bp);
        downloadBtn.setOnClickListener(v -> showDownloadDialog());
        topBar.addView(downloadBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        ImageView sortBtn = new ImageView(this);
        sortBtn.setImageResource(R.drawable.ic_arrow_up_down);
        sortBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sortBtn.setPadding(bp, bp, bp, bp);
        sortBtn.setOnClickListener(v -> {
            sortDesc = !sortDesc;
            Collections.reverse(episodes);
            adapter.notifyDataSetChanged();
        });
        topBar.addView(sortBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));

        libBtn = new ImageView(this);
        libBtn.setImageResource(R.drawable.ic_bookmark);
        libBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        libBtn.setPadding(bp, bp, bp, bp);
        libBtn.setOnClickListener(v -> toggleList());
        topBar.addView(libBtn, new LinearLayout.LayoutParams(dp(40), dp(40)));
        root.addView(topBar);

        // Header card (cover left, title + meta + desc in right column, matching FM)
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setPadding(dp(12), dp(12), dp(12), dp(12));
        GradientDrawable hdrBg = new GradientDrawable();
        hdrBg.setColor(Color.TRANSPARENT);
        hdrBg.setCornerRadius(dp(12));
        hdrBg.setStroke(dp(1), Color.parseColor("#DB2777"));
        header.setBackground(hdrBg);

        coverView = new ImageView(this);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setBackgroundColor(Color.parseColor("#222028"));
        coverView.setClipToOutline(true);
        GradientDrawable covBg = new GradientDrawable();
        covBg.setCornerRadius(dp(8));
        coverView.setBackground(covBg);
        header.addView(coverView, new LinearLayout.LayoutParams(dp(136), dp(77)));
        if (cover != null) ApiClient.loadImage(cover, coverView);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(12), 0, 0, 0);

        titleView = new TextView(this);
        titleView.setText(dramaTitle);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(16f);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        info.addView(titleView);

        metaView = new TextView(this);
        metaView.setText("Loading...");
        metaView.setTextColor(Color.parseColor("#9893A5"));
        metaView.setTextSize(12f);
        metaView.setPadding(0, dp(4), 0, dp(6));
        info.addView(metaView);

        descView = new TextView(this);
        descView.setTextColor(Color.parseColor("#CBD5E1"));
        descView.setTextSize(12f);
        descView.setMaxLines(4);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(descView);

        header.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.setMargins(dp(12), dp(4), dp(12), dp(8));
        root.addView(header, hdrLp);

        ListView listView = new ListView(this);
        adapter = new EpAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((p, v, pos, id) -> {
            EpItem ep = episodes.get(pos);
            if (ep.playable()) {
                if (Remote.code(this) != null) playOnWebPage(ep);
                else openPlayer(ep);
            } else if (!"downloading".equals(ep.state) && !"queued".equals(ep.state)) {
                List<Integer> one = new ArrayList<>();
                one.add(ep.id);
                queueEpisodes(one);
            }
        });
        pullRefresh = new PullToRefreshLayout(this, listView, () -> fetchDetail(true));
        root.addView(pullRefresh, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        ApiClient.applyFullscreen(this);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        polling = true;
        ApiClient.MAIN.post(pollTask);
    }

    @Override
    protected void onPause() {
        super.onPause();
        polling = false;
        ApiClient.MAIN.removeCallbacks(pollTask);
    }

    private void fetchDetail(boolean fromPull) {
        asking = true;
        ApiClient.EXEC.execute(() -> {
            try {
                JSONObject res = ApiClient.getJson(this, "/api/drama/" + dramaId);
                JSONObject a = res.optJSONObject("drama");
                String desc = (a == null ? "" : a.optString("description", "")).replaceAll("<[^>]+>", "").trim();
                JSONArray epsArr = res.optJSONArray("episodes");
                List<EpItem> parsed = new ArrayList<>();
                if (epsArr != null) {
                    for (int i = 0; i < epsArr.length(); i++) {
                        JSONObject eo = epsArr.optJSONObject(i);
                        EpItem it = new EpItem();
                        it.id = eo.optInt("id");
                        it.number = ApiClient.number(eo.optDouble("number"));
                        JSONObject j = eo.optJSONObject("job");
                        if (j != null) {
                            it.state = j.optString("state", "");
                            it.downloaded = "done".equals(it.state);
                            it.sizeBytes = j.optLong("size");
                            it.downloadedBytes = j.optLong("done", 0);
                            it.totalBytes = j.optLong("total", 0);
                            it.percent = it.totalBytes > 0 ? (int) (it.downloadedBytes * 100 / it.totalBytes) : 0;
                            it.speedBps = j.optDouble("speed", 0);
                            it.error = j.optString("error", "");
                            it.play = j.optString("play", "");
                        }
                        parsed.add(it);
                    }
                }
                if (sortDesc) Collections.reverse(parsed);
                final boolean resInList = a != null && a.optBoolean("inList");
                ApiClient.MAIN.post(() -> {
                    inList = resInList;
                    updateLibBtn();
                    if (a != null) {
                        dramaTitle = a.optString("title", dramaTitle);
                        titleView.setText(dramaTitle);
                        StringBuilder line = new StringBuilder();
                        for (String key : new String[]{"country", "released", "status"}) {
                            String part = a.optString(key, "");
                            if ("released".equals(key) && part.length() > 4) part = part.substring(0, 4);
                            if (!part.isEmpty()) line.append(line.length() > 0 ? " • " : "").append(part);
                        }
                        metaView.setText(line);
                        descView.setText(desc);
                    }
                    episodes.clear();
                    episodes.addAll(parsed);
                    adapter.notifyDataSetChanged();
                    if (fromPull) pullRefresh.setRefreshing(false);
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    if (fromPull) pullRefresh.setRefreshing(false);
                    if (episodes.isEmpty()) metaView.setText("Error: " + e.getMessage());
                });
            } finally {
                asking = false;
            }
        });
    }

    private void updateLibBtn() {
        libBtn.setImageResource(inList ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
    }

    private void toggleList() {
        final boolean target = !inList;
        libBtn.setEnabled(false);
        ApiClient.EXEC.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("id", dramaId).put("on", target);
                ApiClient.postJson(this, "/api/list", body);
                ApiClient.MAIN.post(() -> {
                    inList = target;
                    updateLibBtn();
                    libBtn.setEnabled(true);
                    Toast.makeText(this, target ? "Added to My List" : "Removed from My List", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    libBtn.setEnabled(true);
                    Toast.makeText(this, "List update failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void showDownloadDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Download Episodes")
                .setItems(new String[]{"All Missing Episodes", "Latest Episode Only"}, (d, which) -> {
                    List<Integer> list = new ArrayList<>();
                    // `episodes` may be newest first; downloads go from the first to the last
                    for (EpItem ep : episodes) {
                        if (!ep.downloaded && !"queued".equals(ep.state) && !"downloading".equals(ep.state)) list.add(ep.id);
                        else if (which == 1) list.add(0);
                    }
                    if (sortDesc) Collections.reverse(list);
                    if (which == 1 && !list.isEmpty()) {
                        int last = list.get(list.size() - 1);
                        list.clear();
                        if (last > 0) list.add(last);
                    }
                    if (list.isEmpty()) {
                        Toast.makeText(this, "Nothing new to download", Toast.LENGTH_SHORT).show();
                    } else {
                        queueEpisodes(list);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void queueEpisodes(List<Integer> eps) {
        ApiClient.EXEC.execute(() -> {
            try {
                JSONObject body = new JSONObject();
                body.put("dramaId", dramaId);
                JSONArray arr = new JSONArray();
                for (int e : eps) arr.put(e);
                body.put("episodes", arr);
                ApiClient.postJson(this, "/api/download", body);
                ApiClient.MAIN.post(() -> {
                    Toast.makeText(this, "Queued " + eps.size() + " ep(s)", Toast.LENGTH_SHORT).show();
                    fetchDetail(false);
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        });
    }

    /** Connected as a remote: the episode plays there. If the page is gone, it plays here. */
    private void playOnWebPage(EpItem ep) {
        try {
            JSONObject command = new JSONObject().put("do", "open").put("id", dramaId).put("ep", ep.id);
            Remote.send(this, command, error -> {
                if (!polling) return; // another screen is open by now
                if (error == null) {
                    startActivity(new Intent(this, RemoteActivity.class));
                    return;
                }
                Toast.makeText(this, error, Toast.LENGTH_SHORT).show();
                if (Remote.code(this) == null) openPlayer(ep);
            });
        } catch (org.json.JSONException ignored) {}
    }

    /** The player gets all episodes in their order, so it knows which one is next to which. */
    private void openPlayer(EpItem ep) {
        List<EpItem> all = new ArrayList<>(episodes);
        if (sortDesc) Collections.reverse(all);
        int[] ids = new int[all.size()];
        String[] numbers = new String[all.size()];
        boolean[] there = new boolean[all.size()];
        String[] early = new String[all.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = all.get(i).id;
            numbers[i] = all.get(i).number;
            there[i] = all.get(i).playable();
            early[i] = all.get(i).downloaded ? "" : all.get(i).play;
        }
        Intent intent = new Intent(this, PlayerActivity.class);
        intent.putExtra("title", dramaTitle);
        intent.putExtra("at", all.indexOf(ep));
        intent.putExtra("ids", ids);
        intent.putExtra("numbers", numbers);
        intent.putExtra("there", there);
        intent.putExtra("early", early);
        startActivity(intent);
    }

    private String fmtMB(long b) {
        return String.format("%.1f MB", b / (1024.0 * 1024.0));
    }

    private String fmtSpeed(double bps) {
        if (bps <= 0) return "";
        double mb = bps / (1024.0 * 1024.0);
        return mb >= 1.0 ? String.format("%.1f MB/s", mb) : String.format("%.0f KB/s", bps / 1024.0);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private class EpAdapter extends BaseAdapter {
        @Override public int getCount() { return episodes.size(); }
        @Override public Object getItem(int pos) { return episodes.get(pos); }
        @Override public long getItemId(int pos) { return episodes.get(pos).id; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            LinearLayout row;
            TextView t1, t2;
            ProgressBar pb;
            if (convertView == null) {
                row = new LinearLayout(DramaActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(14), dp(12), dp(14), dp(12));
                t1 = new TextView(DramaActivity.this);
                t1.setTextSize(14f);
                t2 = new TextView(DramaActivity.this);
                t2.setTextSize(11f);
                pb = new ProgressBar(DramaActivity.this, null, android.R.attr.progressBarStyleHorizontal);
                pb.setMax(100);
                LinearLayout.LayoutParams pbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
                pbp.setMargins(0, dp(6), 0, 0);
                row.addView(t1);
                row.addView(t2);
                row.addView(pb, pbp);
                row.setTag(new Object[]{t1, t2, pb});
            } else {
                row = (LinearLayout) convertView;
                Object[] tags = (Object[]) row.getTag();
                t1 = (TextView) tags[0];
                t2 = (TextView) tags[1];
                pb = (ProgressBar) tags[2];
            }

            EpItem ep = episodes.get(pos);
            t1.setText("Episode " + ep.number);
            t1.setTextColor(Color.parseColor(ep.playable() ? "#F3F2F7" : "#9893A5"));

            pb.setVisibility(View.GONE);
            if (ep.downloaded) {
                t2.setText("Downloaded • " + fmtMB(ep.sizeBytes));
                t2.setTextColor(Color.parseColor("#64748B"));
            } else if ("downloading".equals(ep.state)) {
                t2.setText(ep.totalBytes > 0 ? ep.percent + "% • " + fmtMB(ep.downloadedBytes) + " / " + fmtMB(ep.totalBytes) + " • " + fmtSpeed(ep.speedBps)
                        + (ep.playable() ? " • Tap to play" : "") : "Starting...");
                t2.setTextColor(Color.parseColor("#93C5FD"));
                pb.setVisibility(View.VISIBLE);
                pb.setProgress(ep.percent);
            } else if ("queued".equals(ep.state)) {
                t2.setText("Queued");
                t2.setTextColor(Color.parseColor("#FCD34D"));
            } else if ("error".equals(ep.state)) {
                t2.setText("Error: " + ep.error);
                t2.setTextColor(Color.parseColor("#FCA5A5"));
            } else {
                t2.setText("Tap to download");
                t2.setTextColor(Color.parseColor("#64748B"));
            }
            return row;
        }
    }
}
