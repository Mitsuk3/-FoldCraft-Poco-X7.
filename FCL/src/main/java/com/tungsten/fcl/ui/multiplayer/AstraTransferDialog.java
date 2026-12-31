package com.tungsten.fcl.ui.multiplayer;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tela de progresso do envio e do download de mods da sala, no visual roxo do Astra:
 * etapa atual, barra, MB feitos/total, velocidade, tempo restante e botão de cancelar.
 * Pode ser atualizada de qualquer thread.
 */
final class AstraTransferDialog {
    private static final int BACKGROUND = 0xF0160F26, BORDER = 0xFF7C3AED, ACCENT = 0xFFA855F7,
            TRACK = 0xFF2A1F45, TEXT = 0xFFFFFFFF, MUTED = 0xFFC4B5FD;
    private final Activity activity;
    private final Dialog dialog;
    private final TextView title, stage, amount, speed, remaining;
    private final ProgressBar bar;
    private final Button cancel;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final Object lock = new Object();
    private long windowAt, windowDone, lastUi;
    private double bytesPerSecond = -1;

    AstraTransferDialog(Activity activity, String heading, Runnable onCancel) {
        this.activity = activity;
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (22 * density);
        root.setPadding(pad, pad, pad, (int) (16 * density));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(BACKGROUND);
        shape.setCornerRadius(18 * density);
        shape.setStroke((int) Math.max(1, 1.5f * density), BORDER);
        root.setBackground(shape);

        TextView brand = text(activity, "◆ ASTRA", 13, ACCENT, true);
        brand.setLetterSpacing(0.12f);
        root.addView(brand);
        title = text(activity, heading, 20, TEXT, true);
        title.setPadding(0, (int) (4 * density), 0, 0);
        root.addView(title);
        stage = text(activity, "Preparando", 14, MUTED, false);
        stage.setPadding(0, (int) (6 * density), 0, (int) (14 * density));
        root.addView(stage);

        bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setIndeterminate(true);
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(TRACK));
        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int) (10 * density)));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, (int) (10 * density), 0, 0);
        amount = text(activity, "", 14, TEXT, true);
        row.addView(amount, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        speed = text(activity, "", 14, ACCENT, true);
        speed.setGravity(Gravity.END);
        row.addView(speed);
        root.addView(row);
        remaining = text(activity, "", 13, MUTED, false);
        remaining.setPadding(0, (int) (4 * density), 0, (int) (14 * density));
        root.addView(remaining);

        cancel = new Button(activity);
        cancel.setText("Cancelar");
        cancel.setAllCaps(false);
        cancel.setTextColor(TEXT);
        GradientDrawable button = new GradientDrawable();
        button.setColor(0x00000000);
        button.setCornerRadius(12 * density);
        button.setStroke((int) Math.max(1, density), BORDER);
        cancel.setBackground(button);
        cancel.setOnClickListener(v -> {
            if (cancelled.compareAndSet(false, true)) {
                cancel.setEnabled(false);
                cancel.setText("Cancelando…");
                if (onCancel != null) onCancel.run();
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (int) (42 * density));
        lp.gravity = Gravity.END;
        root.addView(cancel, lp);

        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(root);
        dialog.setCancelable(false);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(activity.getResources().getDisplayMetrics().widthPixels - (int) (32 * density), (int) (460 * density));
            window.setLayout(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
        if (window != null) {
            int width = Math.min(activity.getResources().getDisplayMetrics().widthPixels - (int) (32 * density), (int) (460 * density));
            window.setLayout(width, LinearLayout.LayoutParams.WRAP_CONTENT);
        }
    }

    private static TextView text(Activity a, String value, int sp, int color, boolean bold) {
        TextView view = new TextView(a);
        view.setText(value);
        view.setTextSize(sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private boolean alive() {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    boolean cancelled() {
        return cancelled.get();
    }

    /** Nova etapa sem medida de bytes (conferindo, instalando…). */
    void stage(String text) {
        synchronized (lock) {
            windowAt = 0;
            bytesPerSecond = -1;
        }
        activity.runOnUiThread(() -> {
            if (!alive()) return;
            stage.setText(text);
            bar.setIndeterminate(true);
            amount.setText("");
            speed.setText("");
            remaining.setText("");
        });
    }

    /** Etapa medida em bytes: mostra MB feitos/total, velocidade e tempo restante. */
    void stage(String text, long done, long total) {
        synchronized (lock) {
            windowAt = SystemClock.elapsedRealtime();
            windowDone = done;
            bytesPerSecond = -1;
            lastUi = 0;
        }
        activity.runOnUiThread(() -> {
            if (alive()) stage.setText(text);
        });
        progress(done, total);
    }

    void progress(long done, long total) {
        long now = SystemClock.elapsedRealtime();
        double rate;
        synchronized (lock) {
            if (windowAt == 0) {
                windowAt = now;
                windowDone = done;
            }
            long elapsed = now - windowAt;
            if (elapsed >= 1000) {
                double sample = (done - windowDone) * 1000.0 / elapsed;
                bytesPerSecond = bytesPerSecond < 0 ? sample : bytesPerSecond * 0.7 + sample * 0.3;
                windowAt = now;
                windowDone = done;
            }
            if (done < total && now - lastUi < 250) return;
            lastUi = now;
            rate = bytesPerSecond;
        }
        int permille = total <= 0 ? 0 : (int) Math.min(1000, done * 1000 / total);
        String amountText = mb(done) + " de " + mb(total);
        String speedText = rate < 0 ? "" : mb((long) rate) + "/s";
        String remainingText = rate <= 0 || done >= total ? "" : "Faltam " + duration((long) ((total - done) / rate));
        activity.runOnUiThread(() -> {
            if (!alive()) return;
            bar.setIndeterminate(false);
            bar.setProgress(permille);
            amount.setText(amountText);
            speed.setText(speedText);
            remaining.setText(remainingText);
        });
    }

    void dismiss() {
        activity.runOnUiThread(() -> {
            if (alive() && dialog.isShowing()) dialog.dismiss();
        });
    }

    static String mb(long bytes) {
        return String.format(new Locale("pt", "BR"), "%.1f MB", bytes / 1048576.0);
    }

    static String duration(long seconds) {
        if (seconds < 60) return seconds + " s";
        if (seconds < 3600) return (seconds / 60) + " min " + (seconds % 60) + " s";
        return (seconds / 3600) + " h " + (seconds % 3600 / 60) + " min";
    }
}
