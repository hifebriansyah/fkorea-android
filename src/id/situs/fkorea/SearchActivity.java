package id.situs.fkorea;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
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
import android.view.animation.LinearInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class SearchActivity extends Activity {
    private static class Item {
        int id;
        String title, cover;
    }

    private final List<Item> results = new ArrayList<>();
    private GridAdapter adapter;
    private EditText input;
    private TextView statusText;
    private ImageView loaderView;
    private ObjectAnimator loaderAnim;
    private PullToRefreshLayout pullRefresh;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApiClient.applyFullscreen(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#100F12"));

        // Top bar (seamless like FM)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#100F12"));
        topBar.setPadding(dp(10), dp(12), dp(12), dp(10));

        int bp = dp(8);
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_x);
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        back.setPadding(bp, bp, bp, bp);
        back.setOnClickListener(v -> finish());
        topBar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView title = new TextView(this);
        title.setText("Search");
        title.setTextColor(Color.WHITE);
        title.setTextSize(19f);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        topBar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(topBar);

        // Search input + search icon button (matching FM)
        LinearLayout searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.HORIZONTAL);
        searchBar.setPadding(dp(12), dp(4), dp(12), dp(6));
        searchBar.setGravity(Gravity.CENTER_VERTICAL);

        input = new EditText(this);
        input.setHint("Search Korean dramas...");
        input.setHintTextColor(Color.parseColor("#64748B"));
        input.setTextColor(Color.WHITE);
        input.setTextSize(13f);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        GradientDrawable inBg = new GradientDrawable();
        inBg.setColor(Color.parseColor("#18171C"));
        inBg.setCornerRadius(dp(8));
        input.setBackground(inBg);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setOnEditorActionListener((v, actionId, event) -> {
            doSearch(false);
            return true;
        });
        searchBar.addView(input, new LinearLayout.LayoutParams(0, dp(36), 1f));

        ImageView goBtn = new ImageView(this);
        goBtn.setImageResource(R.drawable.ic_search);
        goBtn.setScaleType(ImageView.ScaleType.FIT_CENTER);
        goBtn.setColorFilter(Color.WHITE);
        int gp = dp(8);
        goBtn.setPadding(gp, gp, gp, gp);
        GradientDrawable goBg = new GradientDrawable();
        goBg.setColor(Color.parseColor("#DB2777"));
        goBg.setCornerRadius(dp(8));
        goBtn.setBackground(goBg);
        goBtn.setOnClickListener(v -> doSearch(false));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(36), dp(36));
        glp.setMargins(dp(8), 0, 0, 0);
        searchBar.addView(goBtn, glp);
        root.addView(searchBar);

        statusText = new TextView(this);
        statusText.setTextColor(Color.parseColor("#9893A5"));
        statusText.setTextSize(12f);
        statusText.setPadding(dp(14), dp(4), dp(14), dp(4));
        statusText.setVisibility(View.GONE);
        root.addView(statusText);

        GridView grid = new GridView(this);
        grid.setNumColumns(2);
        grid.setHorizontalSpacing(dp(10));
        grid.setVerticalSpacing(dp(12));
        grid.setPadding(dp(12), dp(8), dp(12), dp(12));
        grid.setClipToPadding(false);
        adapter = new GridAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            Item it = results.get(pos);
            Intent i = new Intent(this, DramaActivity.class);
            i.putExtra("id", it.id);
            i.putExtra("title", it.title);
            i.putExtra("cover", it.cover);
            startActivity(i);
        });
        pullRefresh = new PullToRefreshLayout(this, grid, () -> doSearch(true));
        FrameLayout contentWrap = new FrameLayout(this);
        contentWrap.addView(pullRefresh, new FrameLayout.LayoutParams(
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
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, R.anim.slide_out_bottom);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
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

    private void doSearch(boolean fromPull) {
        String q = input.getText().toString().trim();
        if (q.isEmpty()) {
            if (fromPull) pullRefresh.setRefreshing(false);
            return;
        }
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        statusText.setVisibility(View.GONE);
        if (!fromPull) showLoader(true);

        ApiClient.EXEC.execute(() -> {
            try {
                JSONObject res = ApiClient.getJson(this, "/api/search?q=" + URLEncoder.encode(q, "UTF-8"));
                JSONArray arr = res.optJSONArray("items");
                List<Item> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        Item it = new Item();
                        it.id = o.optInt("id");
                        it.title = o.optString("title", "");
                        it.cover = "/cover/" + it.id;
                        out.add(it);
                    }
                }
                ApiClient.MAIN.post(() -> {
                    showLoader(false);
                    results.clear();
                    results.addAll(out);
                    adapter.notifyDataSetChanged();
                    statusText.setVisibility(out.isEmpty() ? View.VISIBLE : View.GONE);
                    if (out.isEmpty()) statusText.setText("No results found.");
                    if (fromPull) pullRefresh.setRefreshing(false);
                });
            } catch (Exception e) {
                ApiClient.MAIN.post(() -> {
                    showLoader(false);
                    statusText.setText("Search error: " + e.getMessage());
                    statusText.setVisibility(View.VISIBLE);
                    if (fromPull) pullRefresh.setRefreshing(false);
                });
            }
        });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private class GridAdapter extends BaseAdapter {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int pos) { return results.get(pos); }
        @Override public long getItemId(int pos) { return results.get(pos).id; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            Item it = results.get(pos);
            FrameLayout card = new FrameLayout(SearchActivity.this);
            card.setBackground(ApiClient.roundedBg(Color.parseColor("#18171C"), dp(12)));
            ApiClient.clipRounded(card, dp(12));

            ImageView iv = new ImageView(SearchActivity.this);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundColor(Color.parseColor("#222028"));
            card.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ApiClient.cardHeight(SearchActivity.this)));
            ApiClient.loadImage(it.cover, iv);

            View grad = new View(SearchActivity.this);
            GradientDrawable scrim = new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x00000000, 0xCC000000});
            grad.setBackground(scrim);
            card.addView(grad, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(70), Gravity.BOTTOM));

            TextView tv = new TextView(SearchActivity.this);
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
            return card;
        }
    }
}
