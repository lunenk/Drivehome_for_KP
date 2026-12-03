package kr.drive.home;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Profile-name long press. Sampling exists only while a visible consumer needs it. */
final class LabsMenu {
    private static final String KEY = "labs_performance_overlay";
    private static final int YELLOW = 0xffffd45c, RED = 0xffed766d, GREEN = 0xff7bc69c;
    private final Activity activity;
    private final DriveFace face;
    private final Handler main = new Handler();
    private final float scale;
    private final Typeface font;
    private final List<Dialog> dialogs = new ArrayList<>();
    private ScheduledExecutorService sampler;
    private int generation;
    private boolean visible, overlay;
    private TextView live;

    LabsMenu(Activity activity, DriveFace face) {
        this.activity = activity; this.face = face; this.font = face.korean;
        Point size = new Point(); activity.getWindowManager().getDefaultDisplay().getRealSize(size);
        scale = Math.min(size.x / 760f, Math.min(size.y / 460f, 1f));
        overlay = activity.getSharedPreferences("home_ui", 0).getBoolean(KEY, false);
    }
    void start() { visible = true; updateSampling(); }
    void stop() {
        visible = false;
        for (Dialog dialog : new ArrayList<Dialog>(dialogs)) dialog.dismiss();
        live = null;
        updateSampling();
    }
    static boolean needsSampling(boolean visible, boolean overlay, boolean popup) { return visible && (overlay || popup); }
    private void updateSampling() {
        face.performance(visible && overlay ? "CPU 확인 중  Memory 확인 중" : null);
        if (!needsSampling(visible, overlay, live != null)) {
            generation++;
            if (sampler != null) sampler.shutdownNow();
            sampler = null;
            return;
        }
        if (sampler != null) return;
        final int token = ++generation;
        sampler = Executors.newSingleThreadScheduledExecutor();
        sampler.scheduleWithFixedDelay(new Runnable() {
            private PerformanceStats.Cpu previous;
            public void run() {
                PerformanceStats.Cpu next = PerformanceStats.cpu(PerformanceStats.read("/proc/stat", true));
                final double cpu = PerformanceStats.cpuPercent(previous, next);
                previous = next;
                final double memory = PerformanceStats.memoryPercent(PerformanceStats.read("/proc/meminfo", false));
                main.post(new Runnable() {
                    public void run() {
                        if (!visible || token != generation) return;
                        if (overlay) face.performance("CPU " + PerformanceStats.percent(cpu) + "  Memory " + PerformanceStats.percent(memory));
                        if (live != null) live.setText("CPU  " + PerformanceStats.percent(cpu) + "\nMemory  " + PerformanceStats.percent(memory));
                    }
                });
            }
        }, 0, 2, TimeUnit.SECONDS);
    }
    void show() {
        final Dialog dialog = dialog("실험실");
        LinearLayout panel = panel(dialog, "실험실");
        TextView warning = text("이 기능은 헤드유닛의 성능을 저하시킬 수 있습니다.", 20, YELLOW);
        warning.setSingleLine(false);
        warning.setPadding(0, px(4), 0, px(18));
        panel.addView(warning);
        button(panel, "CPU 및 메모리 사용량 모니터링", GREEN, new View.OnClickListener() {
            public void onClick(View v) { monitoringMenu(); }
        });
        close(panel, dialog); present(dialog);
    }
    private void monitoringMenu() {
        final Dialog dialog = dialog("CPU 및 메모리 사용량 모니터링");
        LinearLayout panel = panel(dialog, "CPU 및 메모리 사용량 모니터링");
        button(panel, "현재 CPU 및 Memory 사용량", YELLOW, new View.OnClickListener() {
            public void onClick(View v) { current(); }
        });
        button(panel, "CPU 및 Memory 사용량 모니터링", GREEN, new View.OnClickListener() {
            public void onClick(View v) { toggle(); }
        });
        close(panel, dialog); present(dialog);
    }
    private void current() {
        final Dialog dialog = dialog("현재 CPU 및 Memory 사용량");
        LinearLayout panel = panel(dialog, "현재 CPU 및 Memory 사용량");
        final TextView values = text("CPU  확인 중\nMemory  확인 중", 26, Color.WHITE);
        values.setSingleLine(false); values.setPadding(0, px(16), 0, px(16)); panel.addView(values);
        TextView note = text("헤드유닛 전체 사용량 · 2초 간격\n이 창을 닫으면 현재 사용량 수집이 종료됩니다.", 17, YELLOW);
        note.setSingleLine(false); panel.addView(note);
        close(panel, dialog);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) {
                dialogs.remove(dialog);
                if (live == values) live = null;
                updateSampling();
            }
        });
        live = values; present(dialog); updateSampling();
    }
    private void toggle() {
        final Dialog dialog = dialog("CPU 및 Memory 사용량 모니터링");
        LinearLayout panel = panel(dialog, "CPU 및 Memory 사용량 모니터링");
        final RadioGroup group = new RadioGroup(activity);
        for (int i = 0; i < 2; i++) {
            RadioButton option = new RadioButton(activity);
            option.setId(i == 0 ? 1 : 2); option.setText(i == 0 ? "On" : "Off");
            option.setTypeface(font); option.setTextColor(i == 0 ? GREEN : RED);
            option.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(23));
            group.addView(option, new RadioGroup.LayoutParams(-1, px(56)));
        }
        group.check(overlay ? 1 : 2); panel.addView(group);
        group.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup g, int id) {
                boolean on = id == 1;
                if (activity.getSharedPreferences("home_ui", 0).edit().putBoolean(KEY, on).commit()) {
                    overlay = on; updateSampling(); dialog.dismiss();
                } else Toast.makeText(activity, "모니터링 설정을 저장하지 못했습니다.", Toast.LENGTH_SHORT).show();
            }
        });
        // Only On/Off controls; Back/outside dismisses. This preference takes effect immediately.
        present(dialog);
    }
    private Dialog dialog(String title) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE); dialog.setTitle(title);
        dialog.setCanceledOnTouchOutside(true); dialogs.add(dialog);
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            public void onDismiss(DialogInterface d) { dialogs.remove(dialog); }
        });
        return dialog;
    }
    private LinearLayout panel(Dialog dialog, String title) {
        LinearLayout panel = new LinearLayout(activity); panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(px(22), px(18), px(22), px(18));
        GradientDrawable background = new GradientDrawable(); background.setColor(0xff241f22);
        background.setCornerRadius(px(13)); background.setStroke(px(2), RED); panel.setBackground(background);
        TextView heading = text(title, 25, YELLOW); heading.setPadding(0, 0, 0, px(16)); panel.addView(heading);
        LinearLayout stripe = new LinearLayout(activity);
        for (int color : new int[]{YELLOW, RED, GREEN}) { View segment = new View(activity); segment.setBackgroundColor(color); stripe.addView(segment, new LinearLayout.LayoutParams(0, px(4), 1)); }
        panel.addView(stripe); dialog.setContentView(panel); return panel;
    }
    private void button(LinearLayout panel, String title, int color, View.OnClickListener action) {
        TextView row = text(title, 21, color); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(16), 0, px(16), 0); row.setBackgroundColor(0xff343037);
        row.setFocusable(true); row.setClickable(true); row.setOnClickListener(action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, px(56)); params.topMargin = px(12);
        panel.addView(row, params);
    }
    private void close(LinearLayout panel, final Dialog dialog) { button(panel, "닫기", RED, new View.OnClickListener() { public void onClick(View v) { dialog.dismiss(); } }); }
    private TextView text(String value, int size, int color) {
        TextView text = new TextView(activity); text.setText(value); text.setTypeface(font); text.setTextColor(color);
        text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(size)); return text;
    }
    private void present(Dialog dialog) {
        Window window = dialog.getWindow(); window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        WindowManager.LayoutParams params = window.getAttributes(); params.width = px(700); params.height = -2;
        params.gravity = Gravity.CENTER; params.dimAmount = 0.68f; window.setAttributes(params); dialog.show();
    }
    private int px(float value) { return Math.round(value * scale); }
}
