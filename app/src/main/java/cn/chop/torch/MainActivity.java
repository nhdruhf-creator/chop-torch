package cn.chop.torch;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Home page follows the Motorola reference layout and logic:
 * back / more at the top, phone illustration in the middle, title and
 * subtitle, black pill toggle, gear (settings page) bottom-left and
 * try-it (guided test page) bottom-right.
 */
public class MainActivity extends Activity {

    private static final int INK = Color.rgb(17, 20, 24);

    private SharedPreferences prefs;
    private Switch mainSwitch;
    private PhoneView phoneView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, 400);
        }
    };


    /** ColorOS 17 style switch: green when on, grey when off. */
    static void tintSwitch(Switch s) {
        float d = s.getResources().getDisplayMetrics().density;
        // Custom track/thumb: stock Switch applies alpha to the tint,
        // which washed the ColorOS green out to pale mint.
        android.graphics.drawable.StateListDrawable track =
                new android.graphics.drawable.StateListDrawable();
        track.addState(new int[]{android.R.attr.state_checked},
                switchTrack(Color.rgb(10, 132, 255), d));
        track.addState(new int[]{},
                switchTrack(Color.rgb(203, 208, 216), d));
        android.graphics.drawable.GradientDrawable thumb =
                new android.graphics.drawable.GradientDrawable();
        thumb.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        thumb.setColor(Color.WHITE);
        thumb.setStroke((int) (1 * d), Color.rgb(150, 156, 166));
        thumb.setSize((int) (26 * d), (int) (26 * d));
        s.setTrackDrawable(track);
        s.setThumbDrawable(thumb);
        s.setSwitchMinWidth((int) (56 * d));
        s.setThumbTextPadding(0);
    }

    private static android.graphics.drawable.GradientDrawable switchTrack(int color, float d) {
        android.graphics.drawable.GradientDrawable g =
                new android.graphics.drawable.GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(14 * d);
        g.setSize((int) (52 * d), (int) (28 * d));
        return g;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("chop", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setPadding(dp(24), dp(14), dp(24), dp(28));

        // Top bar: back / more, like the reference.
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 26, INK, false);
        back.setPadding(0, dp(4), dp(20), dp(4));
        back.setOnClickListener(v -> finish());
        topRow.addView(back);
        View topSpacer = new View(this);
        topRow.addView(topSpacer, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView more = text("⋮", 26, INK, true);
        more.setPadding(dp(20), dp(4), 0, dp(4));
        more.setOnClickListener(v -> showMenu());
        topRow.addView(more);
        root.addView(topRow);

        // Phone illustration fills the middle.
        phoneView = new PhoneView(this);
        root.addView(phoneView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        root.addView(text("切切开手电", 32, INK, true));
        TextView sub = text("切动两次可打开/关闭手电筒", 16, Color.rgb(60, 64, 70), false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(8);
        root.addView(sub, subLp);

        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(rounded(INK, 30));
        pill.setPadding(dp(22), dp(17), dp(18), dp(17));
        pill.addView(text("使用切切开手电", 17, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        mainSwitch = new Switch(this);
        tintSwitch(mainSwitch);
        mainSwitch.setChecked(prefs.getBoolean("enabled", false));
        mainSwitch.setOnCheckedChangeListener((b, checked) -> setEnabled(checked));
        pill.addView(mainSwitch);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        pillLp.topMargin = dp(26);
        root.addView(pill, pillLp);

        LinearLayout bottomRow = new LinearLayout(this);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        bottomRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageButton gear = new android.widget.ImageButton(this);
        gear.setImageResource(R.drawable.ic_gear);
        gear.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        gear.setBackground(rounded(Color.rgb(238, 239, 241), 26));
        gear.setElevation(dp(1));
        gear.setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        bottomRow.addView(gear, new LinearLayout.LayoutParams(dp(52), dp(52)));
        View spacer = new View(this);
        bottomRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        Button tryBtn = new Button(this);
        tryBtn.setText("试一试  →");
        tryBtn.setAllCaps(false);
        tryBtn.setTextSize(15);
        tryBtn.setTextColor(INK);
        tryBtn.setBackground(rounded(Color.rgb(238, 233, 226), 26));
        tryBtn.setPadding(dp(22), dp(12), dp(22), dp(12));
        tryBtn.setOnClickListener(v ->
                startActivity(new Intent(this, TryActivity.class)));
        bottomRow.addView(tryBtn);
        LinearLayout.LayoutParams bottomLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        bottomLp.topMargin = dp(22);
        root.addView(bottomRow, bottomLp);

                // Status-bar adaptation: pad below the system status bar.
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int statusTop = insets.getInsets(
                    android.view.WindowInsets.Type.statusBars()).top;
            v.setPadding(v.getPaddingLeft(), statusTop + dp(14),
                    v.getPaddingRight(), v.getPaddingBottom());
            return insets;
        });
        setContentView(root);
        showCrashLogIfAny();

        // First launch: permission wizard before anything else.
        if (!prefs.getBoolean("wizardDone", false)) {
            startActivity(new Intent(this, WizardActivity.class));
        }
    }

    private void showMenu() {
        new AlertDialog.Builder(this)
                .setItems(new String[]{"发送开关到控制中心", "关于"}, (d, which) -> {
                    if (which == 0) {
                        Torch.requestAddTile(this);
                    } else {
                        new AlertDialog.Builder(this)
                                .setTitle("切切开手电 1.0.1")
                                .setMessage("切动两次开关手电。\n\n开源地址：\ngithub.com/nhdruhf-creator/chop-torch")
                                .setPositiveButton("打开 GitHub", (dd, ww) -> {
                                    try {
                                        startActivity(new Intent(Intent.ACTION_VIEW,
                                                android.net.Uri.parse(
                                                        "https://github.com/nhdruhf-creator/chop-torch")));
                                    } catch (Exception ignored) {
                                    }
                                })
                                .setNegativeButton("关闭", null)
                                .show();
                    }
                })
                .show();
    }

    private void setEnabled(boolean enabled) {
        prefs.edit().putBoolean("enabled", enabled).apply();
        if (enabled) {
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
            }
            ChopService.start(this);
            Toast.makeText(this, "已开启，握紧手机切动两次试试", Toast.LENGTH_SHORT).show();
        } else {
            ChopService.stop(this);
            Toast.makeText(this, "已关闭", Toast.LENGTH_SHORT).show();
        }
        refresh();
    }

    private void refresh() {
        if (phoneView != null) {
            phoneView.setTorchOn(prefs.getBoolean("torchOn", false));
        }
        boolean enabled = prefs.getBoolean("enabled", false);
        if (mainSwitch != null && mainSwitch.isChecked() != enabled) {
            mainSwitch.setChecked(enabled);
        }
    }

    private void showCrashLogIfAny() {
        try {
            java.io.File f = new java.io.File(getFilesDir(), "crash.txt");
            if (!f.exists()) return;
            String text = new String(java.nio.file.Files.readAllBytes(f.toPath()),
                    java.nio.charset.StandardCharsets.UTF_8);
            android.widget.ScrollView scroll = new android.widget.ScrollView(this);
            TextView tv = text(text, 12, INK, false);
            tv.setPadding(dp(20), dp(12), dp(20), dp(12));
            scroll.addView(tv);
            new android.app.AlertDialog.Builder(this)
                    .setTitle("上次崩溃日志")
                    .setView(scroll)
                    .setPositiveButton("知道了", null)
                    .show();
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs.getBoolean("enabled", false) && !ChopService.running) {
            ChopService.start(this);
        }
        handler.post(ticker);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }
}
