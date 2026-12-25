package id.situs.fkorea;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.text.InputType;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Scans the code the web page shows, or takes it typed, and connects to that page. */
@SuppressWarnings("deprecation") // the old camera API is enough here and much shorter
public class ScanActivity extends Activity implements TextureView.SurfaceTextureListener {
    private TextureView preview;
    private TextView hint;
    private HandlerThread thread;
    private Handler background;
    private Camera camera; // only on the background thread
    private boolean visible = false, joining = false;
    private volatile boolean reading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ApiClient.applyFullscreen(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#100F12"));
        preview = new TextureView(this);
        preview.setSurfaceTextureListener(this);
        root.addView(preview, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View frame = new View(this);
        GradientDrawable line = new GradientDrawable();
        line.setCornerRadius(dp(24));
        line.setStroke(dp(3), Color.parseColor("#DB2777"));
        frame.setBackground(line);
        root.addView(frame, new FrameLayout.LayoutParams(dp(250), dp(250), Gravity.CENTER));

        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_x);
        close.setColorFilter(Color.WHITE);
        close.setContentDescription("Close");
        close.setPadding(dp(12), dp(12), dp(12), dp(12));
        close.setBackground(ApiClient.roundedBg(Color.argb(180, 16, 15, 18), dp(24)));
        close.setOnClickListener(v -> finish());
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.START);
        cp.setMargins(dp(14), dp(36), 0, 0);
        root.addView(close, cp);

        LinearLayout below = new LinearLayout(this);
        below.setOrientation(LinearLayout.VERTICAL);
        below.setGravity(Gravity.CENTER_HORIZONTAL);
        below.setPadding(dp(24), dp(18), dp(24), dp(36));
        below.setBackgroundColor(Color.argb(190, 16, 15, 18));
        hint = new TextView(this);
        hint.setTextColor(Color.parseColor("#F3F2F7"));
        hint.setTextSize(14f);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 0, 0, dp(14));
        below.addView(hint);
        TextView type = new TextView(this);
        type.setText("Type the code");
        type.setTextColor(Color.WHITE);
        type.setGravity(Gravity.CENTER);
        type.setTextSize(14f);
        type.setTypeface(Typeface.DEFAULT_BOLD);
        type.setPadding(dp(22), dp(13), dp(22), dp(13));
        type.setBackground(ApiClient.roundedBg(Color.parseColor("#DB2777"), dp(24)));
        type.setOnClickListener(v -> typeCode());
        below.addView(type);
        root.addView(below, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        setContentView(root);
        ApiClient.applyFullscreen(this);
        say(null);

        // The phone's own camera app opens fkorea://remote/123456 here.
        Uri link = getIntent().getData();
        String code = link == null ? null : Remote.codeIn(link.toString());
        if (code != null) join(code);
        else if (!mayUseCamera() && savedInstanceState == null) requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }

    private boolean mayUseCamera() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void say(String problem) {
        hint.setText(problem != null ? problem : mayUseCamera()
                ? "Open fkorea in the browser, press the same icon there, and point the camera at the code."
                : "To scan the code, allow the camera for FK in the phone's settings. You can also type the code.");
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        say(null);
        startCamera();
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        thread = new HandlerThread("scan");
        thread.start();
        background = new Handler(thread.getLooper());
        startCamera();
    }

    @Override
    protected void onPause() {
        super.onPause();
        visible = false;
        reading = false;
        background.post(this::closeCamera);
        thread.quitSafely();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) ApiClient.applyFullscreen(this);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { startCamera(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) {}

    private void startCamera() {
        if (!visible || !mayUseCamera() || !preview.isAvailable()) return;
        SurfaceTexture surface = preview.getSurfaceTexture();
        int turned = getWindowManager().getDefaultDisplay().getRotation() * 90;
        reading = !joining;
        background.post(() -> openCamera(surface, turned));
    }

    private void openCamera(SurfaceTexture surface, int turned) {
        if (camera != null) return;
        try {
            Camera.CameraInfo info = new Camera.CameraInfo();
            int id = 0;
            for (int i = 0; i < Camera.getNumberOfCameras(); i++) {
                Camera.getCameraInfo(i, info);
                if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
                    id = i;
                    break;
                }
            }
            Camera.getCameraInfo(id, info);
            camera = Camera.open(id);
            Camera.Parameters p = camera.getParameters();
            Camera.Size best = null;
            for (Camera.Size s : p.getSupportedPreviewSizes()) {
                if (best == null || Math.abs(s.width * s.height - 1280 * 720) < Math.abs(best.width * best.height - 1280 * 720)) best = s;
            }
            p.setPreviewSize(best.width, best.height);
            p.setPreviewFormat(ImageFormat.NV21); // starts with the brightness
            List<String> focus = p.getSupportedFocusModes();
            if (focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            int angle = info.facing == Camera.CameraInfo.CAMERA_FACING_FRONT
                    ? (720 - info.orientation - turned) % 360 : (info.orientation - turned + 360) % 360;
            camera.setDisplayOrientation(angle);
            camera.setPreviewTexture(surface);
            int w = best.width, h = best.height;
            camera.addCallbackBuffer(new byte[w * h * 3 / 2]);
            camera.setPreviewCallbackWithBuffer((data, cam) -> {
                String code = reading ? Remote.codeIn(QrReader.read(data, w, h)) : null;
                if (code != null) {
                    reading = false;
                    ApiClient.MAIN.post(() -> join(code));
                }
                if (camera != null) cam.addCallbackBuffer(data);
            });
            camera.startPreview();
            ApiClient.MAIN.post(() -> fill(angle % 180 == 0 ? w : h, angle % 180 == 0 ? h : w));
        } catch (Exception e) {
            closeCamera();
            ApiClient.MAIN.post(() -> say("The camera does not work now. You can type the code."));
        }
    }

    private void closeCamera() {
        if (camera == null) return;
        camera.setPreviewCallbackWithBuffer(null);
        camera.stopPreview();
        camera.release();
        camera = null;
    }

    /** The picture fills the view and keeps its proportions; what does not fit is cut off. */
    private void fill(int w, int h) {
        float vw = preview.getWidth(), vh = preview.getHeight(), scale = Math.max(vw / w, vh / h);
        Matrix m = new Matrix();
        m.setScale(w * scale / vw, h * scale / vh, vw / 2, vh / 2);
        preview.setTransform(m);
    }

    private void typeCode() {
        EditText in = new EditText(this);
        in.setInputType(InputType.TYPE_CLASS_NUMBER);
        in.setHint("123456");
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(in);
        new AlertDialog.Builder(this)
                .setTitle("Code on the web page")
                .setView(box)
                .setPositiveButton("Connect", (d, w) -> {
                    String code = Remote.codeIn(in.getText().toString());
                    if (code == null) Toast.makeText(this, "The code has six digits", Toast.LENGTH_SHORT).show();
                    else join(code);
                })
                .setNegativeButton("Cancel", null)
                .show();
        in.requestFocus();
    }

    private void join(String code) {
        if (joining) return;
        joining = true;
        reading = false;
        hint.setText("Connecting...");
        Remote.join(this, code, error -> {
            joining = false;
            if (isFinishing() || isDestroyed()) return;
            if (error == null) {
                Intent remote = new Intent(this, RemoteActivity.class);
                if (getIntent().getData() == null) startActivity(remote);
                else startActivities(new Intent[]{ // from another app: Back leads to the lists
                        new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP), remote});
                finish();
                return;
            }
            say(error);
            // The same code is still in front of the camera: give the message time to be read.
            ApiClient.MAIN.postDelayed(() -> { if (visible && !joining) reading = true; }, 3000);
        });
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
