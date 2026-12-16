package com.winlator;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tela de drivers de GPU: instalados (usar/remover) e download direto do GitHub de cada autor.
 * Baixar = instala e ja seleciona, sem o jogador precisar mexer em pastas.
 */
public class M2DriversActivity extends AppCompatActivity {
    private static final int REQUEST_ZIP = 31;
    private static final int GREEN = Color.parseColor("#3FB950");

    private SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private LinearLayout installedBox;
    /** Cache das listas ja carregadas, por repositorio. */
    private final HashMap<String, ArrayList<M2Drivers.Asset>> cache = new HashMap<>();
    /** Downloads em andamento (url -> botao), para nao baixar duas vezes. */
    private final HashMap<String, Button> downloading = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        build();
    }

    private int dp(int v) {
        return M2Ui.dp(this, v);
    }

    private String selected() {
        return prefs.getString(M2SettingsActivity.K_GPU, M2SettingsActivity.D_GPU);
    }

    // ------------------------------------------------------------------ tela

    private void build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(M2Ui.background());
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(20), dp(24), dp(32));
        scroll.addView(root);

        // cabecalho
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = pill("←  Voltar", M2Ui.BUTTON, Color.WHITE);
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-2, -2);
        blp.rightMargin = dp(16);
        header.addView(back, blp);
        header.addView(M2Ui.text(this, "DRIVERS DE GPU", 24, M2Ui.ORANGE, true), new LinearLayout.LayoutParams(0, -2, 1f));
        TextView importBt = pill("Importar ZIP", M2Ui.BUTTON, Color.WHITE);
        importBt.setOnClickListener(v -> pickZip());
        header.addView(importBt);
        root.addView(header);

        TextView hint = M2Ui.text(this,
            "Drivers Turnip da comunidade, só para Snapdragon (Adreno). Toque em BAIXAR: o app instala e já deixa o driver em uso. " +
            "Eles ficam guardados dentro do próprio app, não precisa mexer em pastas. Se o jogo não abrir, volte para o Turnip embutido.",
            13, M2Ui.MUTED, false);
        hint.setPadding(0, dp(6), 0, dp(4));
        root.addView(hint);

        root.addView(section("RECOMENDADO PARA O SEU APARELHO"));
        root.addView(recommendationCard());

        root.addView(section("INSTALADOS"));
        installedBox = new LinearLayout(this);
        installedBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(installedBox);
        refreshInstalled();

        root.addView(section("BAIXAR DA INTERNET"));
        for (String[] source : M2Drivers.SOURCES) root.addView(sourceCard(source));

        setContentView(scroll);
    }

    private TextView section(String title) {
        TextView tv = M2Ui.text(this, title, 15, M2Ui.ORANGE, true);
        tv.setPadding(0, dp(20), 0, dp(8));
        return tv;
    }

    private TextView pill(String label, int bg, int fg) {
        TextView tv = M2Ui.text(this, label, 13, fg, true);
        tv.setPadding(dp(16), dp(9), dp(16), dp(9));
        tv.setBackground(M2Ui.rounded(this, bg, 18));
        tv.setGravity(Gravity.CENTER);
        return tv;
    }

    private Button smallButton(String label, int bg, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(true);
        b.setTextSize(12);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setBackground(M2Ui.rounded(this, bg, 8));
        b.setMinWidth(dp(110));
        b.setMinimumWidth(dp(110));
        b.setPadding(dp(14), 0, dp(14), 0);
        b.setOnClickListener(l);
        return b;
    }

    // ------------------------------------------------------------------ recomendacao

    /** Analisa o aparelho e mostra o driver indicado, com botao de instalar direto. */
    private View recommendationCard() {
        final M2DriverAdvisor.Advice advice = M2DriverAdvisor.analyze(this);
        LinearLayout card = M2Ui.card(this);
        card.setBackground(M2Ui.rounded(this, Color.parseColor("#26F28C28"), 10));

        card.addView(M2Ui.text(this, "📱 " + advice.device + "  ·  " + advice.soc + "  ·  " + advice.gpu, 13, M2Ui.MUTED, false));
        TextView title = M2Ui.text(this, "★ " + advice.title, 17, Color.WHITE, true);
        title.setPadding(0, dp(6), 0, dp(2));
        card.addView(title);
        card.addView(M2Ui.text(this, advice.reason, 13, Color.parseColor("#D6DAE0"), false));

        final LinearLayout action = new LinearLayout(this);
        action.setGravity(Gravity.CENTER_VERTICAL);
        action.setPadding(0, dp(10), 0, 0);
        card.addView(action);

        if (advice.useVortek) {
            boolean inUse = selected().equals("vortek");
            action.addView(M2Ui.text(this, inUse ? "Já está em uso." : "Não precisa baixar nada.", 13, M2Ui.MUTED, false),
                new LinearLayout.LayoutParams(0, -2, 1f));
            if (!inUse) action.addView(smallButton("Usar Vortek", M2Ui.ORANGE, v -> {
                use("vortek");
                action.removeAllViews();
                action.addView(M2Ui.text(this, "✔ Vortek em uso.", 13, GREEN, true));
            }), new LinearLayout.LayoutParams(-2, dp(42)));
            return card;
        }

        if (advice.builtinFirst) {
            boolean inUse = !selected().startsWith("vortek");
            action.addView(M2Ui.text(this, inUse ? "✔ Já está em uso." : "Não precisa baixar nada.", 13,
                inUse ? GREEN : M2Ui.MUTED, inUse), new LinearLayout.LayoutParams(0, -2, 1f));
            if (!inUse) action.addView(smallButton("Usar o embutido", M2Ui.ORANGE, v -> {
                use(M2SettingsActivity.D_GPU);
                action.removeAllViews();
                action.addView(M2Ui.text(this, "✔ Turnip embutido em uso.", 13, GREEN, true));
            }), new LinearLayout.LayoutParams(-2, dp(42)));
            // segunda linha: alternativa experimental
            final LinearLayout altRow = new LinearLayout(this);
            altRow.setGravity(Gravity.CENTER_VERTICAL);
            altRow.setPadding(0, dp(10), 0, 0);
            card.addView(altRow);
            fillDownloadRow(advice, altRow, true);
            return card;
        }

        fillDownloadRow(advice, action, false);

        TextView tip = M2Ui.text(this,
            "Dica: depois de instalar, compare o FPS na mesma cena; se piorar ou não abrir, volte para o embutido logo abaixo.",
            12, M2Ui.MUTED, false);
        tip.setPadding(0, dp(8), 0, 0);
        card.addView(tip);
        return card;
    }

    /** Linha com o driver da internet indicado e o botao de baixar. */
    private void fillDownloadRow(final M2DriverAdvisor.Advice advice, final LinearLayout action, final boolean experimental) {
        final TextView status = M2Ui.text(this, "Procurando a versão mais indicada…", 13, M2Ui.MUTED, false);
        action.addView(status, new LinearLayout.LayoutParams(0, -2, 1f));
        if (advice.sourceIndex < 0) {
            status.setText("Nenhuma fonte disponível para essa GPU. Use o Turnip embutido.");
            return;
        }
        final String[] source = M2Drivers.SOURCES[advice.sourceIndex];
        io.execute(() -> {
            try {
                ArrayList<M2Drivers.Asset> assets = M2Drivers.fetchAssets(source[1]);
                cache.put(source[1], assets);
                final M2Drivers.Asset best = M2DriverAdvisor.pick(advice, assets);
                main.post(() -> {
                    if (best == null) {
                        status.setText("Não achei uma versão compatível agora. O Turnip embutido continua funcionando.");
                        return;
                    }
                    status.setText((experimental ? "Experimental · " : "") + source[0] + ": " + best.name.replaceAll("\\.(zip|adpkg)$", "") +
                        "\n" + (best.release.isEmpty() ? "" : best.release + " · ") + best.sizeText());
                    Button bt = smallButton(experimental ? "Testar" : "Baixar e instalar", experimental ? M2Ui.BUTTON : M2Ui.ORANGE, null);
                    bt.setOnClickListener(v -> startDownload(best, bt));
                    action.addView(bt, new LinearLayout.LayoutParams(-2, dp(42)));
                });
            }
            catch (IOException e) {
                main.post(() -> status.setText("Não deu para consultar o GitHub: " + e.getMessage()));
            }
        });
    }

    // ------------------------------------------------------------------ instalados

    private void refreshInstalled() {
        installedBox.removeAllViews();
        boolean builtinInUse = !selected().startsWith("vortek:");
        installedBox.addView(installedRow("Turnip embutido (padrão)", "Vem com o app · recomendado se algo der errado",
            builtinInUse, () -> use(M2SettingsActivity.D_GPU), null));

        for (final String name : M2Drivers.installed(this)) {
            long size = M2Drivers.installedSize(this, name);
            String info = String.format(java.util.Locale.US, "Baixado · %.1f MB", size / (1024f * 1024f));
            installedBox.addView(installedRow(name, info, selected().equals("vortek:" + name),
                () -> use("vortek:" + name), () -> confirmRemove(name)));
        }
    }

    private View installedRow(String name, String info, boolean inUse, Runnable onUse, Runnable onRemove) {
        LinearLayout card = M2Ui.card(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        if (inUse) card.setBackground(M2Ui.rounded(this, Color.parseColor("#33F28C28"), 10));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = dp(8);
        card.setLayoutParams(clp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(M2Ui.text(this, name, 15, Color.WHITE, true));
        texts.addView(M2Ui.text(this, info, 12, M2Ui.MUTED, false));
        card.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));

        if (inUse) {
            card.addView(pill("✔ EM USO", M2Ui.ORANGE, Color.parseColor("#1B1F24")));
        }
        else {
            card.addView(smallButton("Usar", M2Ui.BUTTON, v -> onUse.run()), new LinearLayout.LayoutParams(-2, dp(40)));
        }
        if (onRemove != null) {
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, dp(40));
            rlp.leftMargin = dp(10);
            card.addView(smallButton("Remover", M2Ui.BUTTON_DARK, v -> onRemove.run()), rlp);
        }
        return card;
    }

    private void use(String value) {
        prefs.edit().putString(M2SettingsActivity.K_GPU, value).apply();
        refreshInstalled();
        M2Ui.toast(this, "Driver selecionado. Vale na próxima vez que tocar em Jogar.");
    }

    private void confirmRemove(String name) {
        new AlertDialog.Builder(this)
            .setTitle("Remover " + name + "?")
            .setPositiveButton("Remover", (d, w) -> {
                M2Drivers.remove(this, name);
                if (selected().equals("vortek:" + name)) prefs.edit().putString(M2SettingsActivity.K_GPU, M2SettingsActivity.D_GPU).apply();
                refreshInstalled();
                M2Ui.toast(this, "Driver removido");
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    // ------------------------------------------------------------------ fontes para baixar

    private View sourceCard(final String[] source) {
        final LinearLayout card = M2Ui.card(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        clp.bottomMargin = dp(8);
        card.setLayoutParams(clp);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(M2Ui.text(this, source[0], 16, Color.WHITE, true));
        texts.addView(M2Ui.text(this, source[2], 12, M2Ui.MUTED, false));
        head.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView arrow = M2Ui.text(this, "▸", 20, M2Ui.ORANGE, true);
        head.addView(arrow);
        card.addView(head);

        final LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);
        card.addView(body);

        head.setOnClickListener(v -> {
            boolean open = body.getVisibility() != View.VISIBLE;
            body.setVisibility(open ? View.VISIBLE : View.GONE);
            arrow.setText(open ? "▾" : "▸");
            if (open && body.getChildCount() == 0) loadAssets(source, body);
        });
        return card;
    }

    private void loadAssets(final String[] source, final LinearLayout body) {
        final TextView status = M2Ui.text(this, "Carregando lista do GitHub…", 13, M2Ui.MUTED, false);
        status.setPadding(0, dp(10), 0, 0);
        body.addView(status);

        ArrayList<M2Drivers.Asset> cached = cache.get(source[1]);
        if (cached != null) {
            showAssets(body, cached, 8);
            return;
        }
        io.execute(() -> {
            try {
                ArrayList<M2Drivers.Asset> assets = M2Drivers.fetchAssets(source[1]);
                cache.put(source[1], assets);
                main.post(() -> showAssets(body, assets, 8));
            }
            catch (IOException e) {
                main.post(() -> {
                    body.removeAllViews();
                    TextView err = M2Ui.text(this, "Não deu para carregar: " + e.getMessage() + ". Toque para tentar de novo.",
                        13, M2Ui.WARNING, false);
                    err.setPadding(0, dp(10), 0, 0);
                    err.setOnClickListener(v -> {
                        body.removeAllViews();
                        loadAssets(source, body);
                    });
                    body.addView(err);
                });
            }
        });
    }

    private void showAssets(final LinearLayout body, final ArrayList<M2Drivers.Asset> assets, final int limit) {
        body.removeAllViews();
        if (assets.isEmpty()) {
            TextView none = M2Ui.text(this, "Nenhum driver publicado nesse repositório.", 13, M2Ui.MUTED, false);
            none.setPadding(0, dp(10), 0, 0);
            body.addView(none);
            return;
        }
        int n = Math.min(limit, assets.size());
        for (int i = 0; i < n; i++) body.addView(assetRow(assets.get(i)));
        if (assets.size() > n) {
            TextView more = M2Ui.text(this, "Mostrar mais " + (assets.size() - n) + " versões", 13, M2Ui.ORANGE, true);
            more.setPadding(0, dp(12), 0, dp(4));
            more.setOnClickListener(v -> showAssets(body, assets, assets.size()));
            body.addView(more);
        }
    }

    private View assetRow(final M2Drivers.Asset asset) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(M2Ui.rounded(this, Color.parseColor("#14FFFFFF"), 8));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, -2);
        rlp.topMargin = dp(8);
        row.setLayoutParams(rlp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView name = M2Ui.text(this, asset.name.replaceAll("\\.(zip|adpkg)$", ""), 14, Color.WHITE, true);
        texts.addView(name);
        texts.addView(M2Ui.text(this, (asset.release.isEmpty() ? "" : asset.release + " · ") + asset.sizeText(), 12, M2Ui.MUTED, false));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, -2, 1f);
        tlp.rightMargin = dp(12);
        row.addView(texts, tlp);

        final Button bt = smallButton("Baixar", M2Ui.ORANGE, null);
        Button running = downloading.get(asset.url);
        if (running != null) bt.setText(running.getText());
        bt.setOnClickListener(v -> startDownload(asset, bt));
        row.addView(bt, new LinearLayout.LayoutParams(-2, dp(40)));
        return row;
    }

    private void startDownload(final M2Drivers.Asset asset, final Button bt) {
        if (downloading.containsKey(asset.url)) return;
        downloading.put(asset.url, bt);
        bt.setEnabled(false);
        bt.setText("0%");
        io.execute(() -> {
            try {
                String installedName = M2Drivers.download(this, asset, pct ->
                    main.post(() -> bt.setText(pct >= 0 ? pct + "%" : "Baixando…")));
                prefs.edit().putString(M2SettingsActivity.K_GPU, "vortek:" + installedName).apply();
                main.post(() -> {
                    downloading.remove(asset.url);
                    bt.setText("✔ Instalado");
                    bt.setBackground(M2Ui.rounded(this, GREEN, 8));
                    refreshInstalled();
                    M2Ui.toast(this, "✔ " + installedName + " instalado e em uso");
                });
            }
            catch (IOException e) {
                main.post(() -> {
                    downloading.remove(asset.url);
                    bt.setEnabled(true);
                    bt.setText("Tentar de novo");
                    new AlertDialog.Builder(this)
                        .setTitle("Não deu para instalar")
                        .setMessage(asset.name + "\n\n" + e.getMessage())
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                });
            }
        });
    }

    // ------------------------------------------------------------------ importar zip

    private void pickZip() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_ZIP);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_ZIP || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        M2Ui.toast(this, "Instalando driver…");
        io.execute(() -> {
            try {
                String name = M2Drivers.importZip(this, uri);
                prefs.edit().putString(M2SettingsActivity.K_GPU, "vortek:" + name).apply();
                main.post(() -> {
                    refreshInstalled();
                    M2Ui.toast(this, "✔ " + name + " instalado e em uso");
                });
            }
            catch (IOException e) {
                main.post(() -> new AlertDialog.Builder(this)
                    .setTitle("Não deu para instalar")
                    .setMessage(e.getMessage())
                    .setPositiveButton(android.R.string.ok, null)
                    .show());
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
