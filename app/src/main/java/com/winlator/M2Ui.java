package com.winlator;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Cores e componentes visuais compartilhados das telas do port Mercenarios 2. */
public final class M2Ui {
    public static final int ORANGE = Color.parseColor("#3DB8F5");
    public static final int MUTED = Color.parseColor("#B0B6BE");
    public static final int BUTTON = Color.parseColor("#3A4350");
    public static final int BUTTON_DARK = Color.parseColor("#2A3038");
    public static final int CARD = Color.parseColor("#22FFFFFF");
    public static final int WARNING = Color.parseColor("#FFC107");

    private M2Ui() {}

    public static int dp(Activity a, int v) {
        return (int)(v * a.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable background() {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{Color.parseColor("#1B1F24"), Color.parseColor("#2B1A0E")});
    }

    public static GradientDrawable rounded(Activity a, int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(a, radiusDp));
        return d;
    }

    public static TextView text(Activity a, String s, int sizeSp, int color, boolean bold) {
        TextView tv = new TextView(a);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    public static Button button(Activity a, String label, int bgColor, View.OnClickListener listener) {
        Button bt = new Button(a);
        bt.setText(label);
        bt.setAllCaps(true);
        bt.setTextColor(Color.WHITE);
        bt.setTypeface(Typeface.DEFAULT_BOLD);
        bt.setBackground(rounded(a, bgColor, 8));
        bt.setOnClickListener(listener);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(a, 48));
        lp.topMargin = dp(a, 10);
        bt.setLayoutParams(lp);
        return bt;
    }

    public static LinearLayout card(Activity a) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 14));
        card.setBackground(rounded(a, CARD, 10));
        return card;
    }

    /** Mostra os creditos e licencas (assets/m2_credits.txt). */
    public static void showCredits(Activity a) {
        String text;
        try (java.io.InputStream in = a.getAssets().open("m2_credits.txt")) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
            text = out.toString("UTF-8");
        }
        catch (java.io.IOException e) {
            text = "Créditos indisponíveis.";
        }
        TextView tv = text(a, text, 13, Color.WHITE, false);
        tv.setTextIsSelectable(true);
        tv.setPadding(dp(a, 20), dp(a, 12), dp(a, 20), dp(a, 12));
        android.widget.ScrollView scroll = new android.widget.ScrollView(a);
        scroll.setBackgroundColor(Color.parseColor("#1B1F24"));
        scroll.addView(tv);
        new android.app.AlertDialog.Builder(a)
            .setTitle("Créditos e licenças")
            .setView(scroll)
            .setPositiveButton("Fechar", null)
            .show();
    }

    /**
     * Aviso dentro do app (substitui o Toast do Android, que alguns celulares bloqueiam,
     * como aconteceu no S25: "Suppressing toast from package com.arise.dt").
     */
    private static TextView currentToast;

    public static void toast(final Activity a, final String msg) {
        a.runOnUiThread(() -> {
            if (!(a.getWindow().getDecorView() instanceof android.widget.FrameLayout)) return;
            android.widget.FrameLayout decor = (android.widget.FrameLayout)a.getWindow().getDecorView();
            if (currentToast != null && currentToast.getParent() == decor) decor.removeView(currentToast);

            TextView tv = text(a, msg, 14, Color.WHITE, true);
            tv.setGravity(android.view.Gravity.CENTER);
            tv.setPadding(dp(a, 18), dp(a, 12), dp(a, 18), dp(a, 12));
            tv.setBackground(rounded(a, Color.parseColor("#E6252A31"), 22));
            tv.setElevation(dp(a, 8));
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
            lp.bottomMargin = dp(a, 28);
            lp.leftMargin = lp.rightMargin = dp(a, 24);
            decor.addView(tv, lp);
            currentToast = tv;
            tv.setAlpha(0f);
            tv.animate().alpha(1f).setDuration(180).start();
            tv.postDelayed(() -> tv.animate().alpha(0f).setDuration(250).withEndAction(() -> {
                decor.removeView(tv);
                if (currentToast == tv) currentToast = null;
            }).start(), Math.min(6000, 2200 + msg.length() * 40L));
        });
    }

    /** Maior taxa de atualizacao da tela do celular (60, 90, 120, 144…). */
    public static int maxRefreshRate(Activity a) {
        float max = 60f;
        try {
            android.view.Display d = a.getWindowManager().getDefaultDisplay();
            for (android.view.Display.Mode m : d.getSupportedModes()) max = Math.max(max, m.getRefreshRate());
        }
        catch (Throwable ignored) {}
        return Math.round(max);
    }

    /**
     * Pede ao Android para a tela rodar na taxa indicada (ex.: 120 Hz). Sem isso, muitos
     * celulares deixam apps em 60 Hz e o jogo nunca passaria de 60 FPS na tela.
     * hz = 0 pede a maior taxa disponivel.
     */
    public static void applyRefreshRate(Activity a, int hz) {
        try {
            android.view.Display d = a.getWindowManager().getDefaultDisplay();
            android.view.Display.Mode current = d.getMode();
            android.view.Display.Mode best = null;
            for (android.view.Display.Mode m : d.getSupportedModes()) {
                if (m.getPhysicalWidth() != current.getPhysicalWidth() || m.getPhysicalHeight() != current.getPhysicalHeight()) continue;
                float r = m.getRefreshRate();
                if (hz > 0 && r + 0.5f < hz) continue; // precisa chegar no alvo
                if (best == null || (hz > 0 ? r < best.getRefreshRate() : r > best.getRefreshRate())) best = m;
            }
            if (best == null) { // alvo maior que a tela: usa a maior disponivel
                for (android.view.Display.Mode m : d.getSupportedModes()) {
                    if (m.getPhysicalWidth() != current.getPhysicalWidth() || m.getPhysicalHeight() != current.getPhysicalHeight()) continue;
                    if (best == null || m.getRefreshRate() > best.getRefreshRate()) best = m;
                }
            }
            if (best == null) return;
            android.view.WindowManager.LayoutParams lp = a.getWindow().getAttributes();
            lp.preferredDisplayModeId = best.getModeId();
            lp.preferredRefreshRate = best.getRefreshRate();
            a.getWindow().setAttributes(lp);
        }
        catch (Throwable ignored) {}
    }
}
