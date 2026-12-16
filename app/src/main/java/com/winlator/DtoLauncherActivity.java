package com.winlator;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.PreloaderDialog;
import com.winlator.inputcontrols.InputControlsManager;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.RootFSInstaller;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tela inicial do DTO Mobile (Dev Alway-L).
 *
 * Launcher direto para o cliente de PC do Digital Tales Origin que o proprio jogador instala.
 * O APK nao contem nenhum arquivo do jogo. Na 1a vez o jogador indica a pasta do jogo
 * (a que tem o DigitalTalesLauncher.exe); o app MOVE para dentro do Wine (C:\Games\DigitalTales), arquivo por
 * arquivo, apagando a origem de cada um assim que ele e copiado (o jogo nunca fica duas vezes no celular),
 * porque o launcher nao consegue atualizar arquivos direto no armazenamento do Android.
 * Depois disso o app abre direto no launcher do jogo.
 *
 * O app nao mexe no cliente nem no anti-cheat: so abre o DigitalTalesLauncher.exe, que e quem
 * atualiza o jogo e inicia o start_protected_game.exe do jeito normal.
 */
public class DtoLauncherActivity extends AppCompatActivity {
    private static final int REQUEST_PERMISSIONS = 10;
    private static final int REQUEST_PICK_FOLDER = 11;

    public static final int CONTROLS_PROFILE_ID = 6;
    public static final String PREF_AUTOPLAY = "m2_autoplay_once";
    private static final String VERSION = "Versão 0.3 Beta";
    private static final String SHORTCUT_NAME = "Digital Tales";
    private static final String LAUNCHER_EXE = "digitaltaleslauncher.exe";

    /** Pasta do jogo dentro do Wine: C:\Games\DigitalTales */
    private static final String GAME_SUBDIR = ".wine/drive_c/Games/DigitalTales";
    private static final String GAME_DOS_DIR = "C:\\Games\\DigitalTales";
    private static final String DIRECT_DRIVE = "G";

    private static final String K_MODE = "dto_mode";          // "copy" (recomendado) ou "direct"
    private static final String K_SOURCE = "dto_source_dir";  // pasta escolhida no celular
    private static final String K_EXE = "dto_exe_rel";        // exe relativo a pasta do jogo
    private static final String K_AUTOSTART = "dto_autostart";

    private static final String WINCOMPONENTS =
        "direct3d=1,directsound=1,directmusic=0,directshow=0,directplay=0,xaudio=1,vcrun2005=0,vcrun2010=1,wmdecoder=0";

    /** ncrypt=n,b: usa a ncrypt.dll corrigida (feita do Wine) que o launcher precisa para validar a assinatura. */
    private static final String DLL_OVERRIDES = "ncrypt=n,b";

    private SharedPreferences prefs;
    private final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private boolean systemReady = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int countdown = -1;
    private boolean autostartChecked = false;

    private TextView tvSystem, tvGame, tvFix, tvConfig, tvWarning;
    private Button btPlay;

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        buildUI();

        if (hasStoragePermission()) onPermissionsGranted();
        else ActivityCompat.requestPermissions(this, new String[]{
            Manifest.permission.WRITE_EXTERNAL_STORAGE, Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST_PERMISSIONS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUI();
    }

    @Override
    protected void onPause() {
        super.onPause();
        cancelCountdown();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_PERMISSIONS) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) onPermissionsGranted();
        else {
            new AlertDialog.Builder(this)
                .setMessage("Sem a permissão de armazenamento o app não consegue ler a pasta do jogo.")
                .setPositiveButton(android.R.string.ok, (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .show();
        }
    }

    private boolean hasStoragePermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
               ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void onPermissionsGranted() {
        // 1a vez: extrai Wine/Box64/DXVK (pode levar alguns minutos)
        boolean installing = RootFSInstaller.installIfNeeded(this, () -> {
            systemReady = true;
            refreshUI();
            afterSystemReady();
        });
        if (!installing) {
            systemReady = true;
            refreshUI();
            afterSystemReady();
        }
    }

    private void afterSystemReady() {
        // reiniciado pelo menu do jogo para aplicar configuracoes: volta direto para o jogo
        if (prefs.getBoolean(PREF_AUTOPLAY, false)) {
            prefs.edit().remove(PREF_AUTOPLAY).apply();
            btPlay.post(this::play);
            return;
        }
        if (autostartChecked) return;
        autostartChecked = true;
        if (gameExe() != null) {
            if (prefs.getBoolean(K_AUTOSTART, true)) startCountdown();
        }
        else autoDetect();
    }

    // ------------------------------------------------------------------ interface

    private int dp(int v) {
        return M2Ui.dp(this, v);
    }

    private TextView text(String s, int sizeSp, int color, boolean bold) {
        return M2Ui.text(this, s, sizeSp, color, bold);
    }

    private Button button(String label, int bgColor, View.OnClickListener listener) {
        return M2Ui.button(this, label, bgColor, listener);
    }

    private void buildUI() {
        final int accent = M2Ui.ORANGE;

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(M2Ui.background());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(24), dp(20), dp(24), dp(20));
        scroll.addView(root);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        root.addView(left, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(56), dp(56));
        ilp.rightMargin = dp(14);
        header.addView(icon, ilp);
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(text("DTO MOBILE", 30, accent, true));
        android.text.SpannableString subText = new android.text.SpannableString("Digital Tales Origin · Launcher Android · " + VERSION);
        subText.setSpan(new android.text.style.ForegroundColorSpan(accent), subText.length() - VERSION.length(), subText.length(), 0);
        subText.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), subText.length() - VERSION.length(), subText.length(), 0);
        TextView sub = text("", 15, Color.WHITE, false);
        sub.setText(subText);
        titles.addView(sub);
        header.addView(titles);
        left.addView(header);

        android.text.SpannableString creditText = new android.text.SpannableString("Dev Alway-L  |  Projeto de fã, não oficial  |  Créditos");
        int cStart = creditText.length() - "Créditos".length();
        creditText.setSpan(new android.text.style.UnderlineSpan(), cStart, creditText.length(), 0);
        creditText.setSpan(new android.text.style.ForegroundColorSpan(accent), cStart, creditText.length(), 0);
        TextView credit = text("", 12, M2Ui.MUTED, false);
        credit.setText(creditText);
        credit.setOnClickListener(v -> M2Ui.showCredits(this));
        credit.setPadding(0, dp(2), 0, dp(16));
        left.addView(credit);

        LinearLayout card = M2Ui.card(this);
        left.addView(card);
        tvSystem = text("", 14, Color.WHITE, false);
        tvGame = text("", 14, Color.WHITE, false);
        tvFix = text("", 14, Color.WHITE, false);
        tvConfig = text("", 14, Color.WHITE, false);
        for (TextView tv : new TextView[]{tvSystem, tvGame, tvFix, tvConfig}) {
            tv.setPadding(0, dp(4), 0, dp(4));
            card.addView(tv);
        }

        tvWarning = text("", 13, M2Ui.WARNING, false);
        tvWarning.setPadding(0, dp(10), 0, 0);
        left.addView(tvWarning);

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f);
        rlp.leftMargin = dp(24);
        root.addView(right, rlp);

        btPlay = button("▶  Jogar", accent, v -> {
            cancelCountdown();
            play();
        });
        btPlay.setTextSize(18);
        btPlay.getLayoutParams().height = dp(64);
        right.addView(btPlay);
        right.addView(button("Pasta do jogo", M2Ui.BUTTON, v -> {
            cancelCountdown();
            chooseFolderDialog();
        }));
        right.addView(button("Controles", M2Ui.BUTTON, v -> {
            cancelCountdown();
            chooseControls();
        }));
        right.addView(button("Configurações", M2Ui.BUTTON_DARK, v -> {
            cancelCountdown();
            startActivity(new Intent(this, M2SettingsActivity.class));
        }));
        right.addView(button("Enviar log", M2Ui.BUTTON_DARK, v -> {
            cancelCountdown();
            if (!M2Log.share(this)) M2Ui.toast(this, "Ainda não há log. Toque em Jogar uma vez e volte aqui.");
        }));

        setContentView(scroll);
    }

    private void refreshUI() {
        if (tvSystem == null) return;
        String exe = gameExe();
        boolean copyMode = !prefs.getString(K_MODE, "copy").equals("direct");

        tvSystem.setText(systemReady ? "✔  Sistema pronto (Wine · Box64 · DXVK)" : "…  Instalando o sistema");
        if (exe != null) tvGame.setText("✔  Jogo: " + (copyMode ? "instalado no app (C:\\Games\\DigitalTales)" : "lendo direto da pasta " + prefs.getString(K_SOURCE, "")));
        else tvGame.setText("✖  Jogo: escolha a pasta com o DigitalTalesLauncher.exe");
        tvFix.setText("✔  Correção do launcher (ncrypt do Wine) incluída");
        M2Recommend.applyIfRecommended(this);
        tvConfig.setText("⚙  " + M2SettingsActivity.summary(prefs) + (M2Log.isEnabled(this) ? " · log ligado" : ""));

        String warning = "";
        if (exe == null && prefs.getString(K_SOURCE, "").length() > 0 && copyMode)
            warning = "⚠ O jogo não foi encontrado dentro do app. Toque em \"Pasta do jogo\" e escolha a pasta de novo.";
        tvWarning.setText(warning);
        tvWarning.setVisibility(warning.isEmpty() ? View.GONE : View.VISIBLE);

        boolean canPlay = systemReady && exe != null;
        btPlay.setEnabled(canPlay);
        btPlay.setBackground(M2Ui.rounded(this, canPlay ? M2Ui.ORANGE : Color.parseColor("#2C4A5C"), 8));
        btPlay.setTextColor(canPlay ? Color.WHITE : Color.parseColor("#9FB3C0"));
        if (countdown < 0) btPlay.setText("▶  Jogar");
    }

    // ------------------------------------------------------------------ abrir direto

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (countdown < 0) return;
            if (countdown == 0) {
                countdown = -1;
                btPlay.setText("▶  Jogar");
                play();
                return;
            }
            btPlay.setText("▶  Abrindo em " + countdown + "…");
            countdown--;
            handler.postDelayed(this, 1000);
        }
    };

    private void startCountdown() {
        countdown = 3;
        handler.removeCallbacks(tick);
        handler.post(tick);
        M2Ui.toast(this, "Abrindo o Digital Tales… toque em qualquer botão para ficar no menu");
    }

    private void cancelCountdown() {
        if (countdown < 0) return;
        countdown = -1;
        handler.removeCallbacks(tick);
        if (btPlay != null) btPlay.setText("▶  Jogar");
    }

    // ------------------------------------------------------------------ jogo

    private Container getContainer() {
        return new ContainerManager(this).getContainerById(prefs.getInt("m2_container_id", 0));
    }

    /** Pasta do jogo no Android: a copia dentro do Wine, ou a pasta escolhida (modo direto). */
    private File gameRoot() {
        if (prefs.getString(K_MODE, "copy").equals("direct")) {
            String src = prefs.getString(K_SOURCE, "");
            return src.isEmpty() ? null : new File(src);
        }
        Container c = getContainer();
        return c != null ? new File(c.getRootDir(), GAME_SUBDIR) : null;
    }

    /** Caminho do exe do launcher no Android, ou null se nao estiver pronto. */
    private String gameExe() {
        File root = gameRoot();
        String rel = prefs.getString(K_EXE, "");
        if (root == null || rel.isEmpty()) return null;
        File exe = new File(root, rel);
        return exe.isFile() ? exe.getPath() : null;
    }

    /** Procura a pasta do jogo nos lugares mais comuns do celular. */
    private void autoDetect() {
        final File storage = Environment.getExternalStorageDirectory();
        Executors.newSingleThreadExecutor().execute(() -> {
            File found = findLauncher(storage, 0);
            handler.post(() -> {
                if (isFinishing()) return;
                if (found != null) {
                    File dir = found.getParentFile();
                    new AlertDialog.Builder(this)
                        .setTitle("Digital Tales encontrado")
                        .setMessage("Achei o jogo em:\n" + dir.getPath() + "\n\nUsar esta pasta?")
                        .setPositiveButton("Usar", (d, w) -> onFolderChosen(dir.getPath()))
                        .setNegativeButton("Escolher outra", (d, w) -> chooseFolderDialog())
                        .show();
                }
                else chooseFolderDialog();
            });
        });
    }

    private static File findLauncher(File dir, int depth) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.ENGLISH).equals(LAUNCHER_EXE)) return f;
        }
        if (depth >= 3) return null;
        for (File f : files) {
            String n = f.getName();
            if (!f.isDirectory() || n.startsWith(".") || n.equals("Android") || n.equalsIgnoreCase("DCIM")) continue;
            File r = findLauncher(f, depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private void chooseFolderDialog() {
        new AlertDialog.Builder(this)
            .setTitle("Pasta do jogo")
            .setMessage("Escolha a pasta do Digital Tales (a que tem o DigitalTalesLauncher.exe).\n\n" +
                        "O app MOVE o jogo para dentro dele (não duplica: cada arquivo sai da pasta original assim que " +
                        "entra no app), porque o launcher não consegue atualizar arquivos direto no armazenamento do Android.\n\n" +
                        "Basta a pasta do launcher: ele mesmo baixa o resto do jogo.")
            .setPositiveButton("Escolher pasta", (d, w) -> pickFolder())
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        startActivityForResult(intent, REQUEST_PICK_FOLDER);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK_FOLDER || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        String path = treeUriToPath(data.getData());
        if (path == null || !new File(path).isDirectory()) {
            alert("Não consegui abrir essa pasta. Escolha uma pasta do armazenamento interno ou do cartão SD (não use Google Drive/nuvem).");
            return;
        }
        onFolderChosen(path);
    }

    private static String treeUriToPath(Uri treeUri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            int colon = docId.indexOf(':');
            if (colon == -1) return null;
            String volume = docId.substring(0, colon);
            String relative = docId.substring(colon + 1);
            String base = volume.equalsIgnoreCase("primary")
                ? Environment.getExternalStorageDirectory().getPath()
                : "/storage/" + volume;
            return relative.isEmpty() ? base : base + "/" + relative;
        }
        catch (Exception e) {
            return null;
        }
    }

    private void onFolderChosen(String path) {
        final File dir = new File(path);
        File exe = findLauncherShallow(dir);
        if (exe != null) {
            askMode(dir, relative(dir, exe));
            return;
        }
        final ArrayList<File> exes = new ArrayList<>();
        collectExes(dir, 0, exes);
        if (exes.isEmpty()) {
            alert("Não encontrei o DigitalTalesLauncher.exe nessa pasta. Escolha a pasta onde o Digital Tales foi instalado.");
            return;
        }
        String[] names = new String[exes.size()];
        for (int i = 0; i < exes.size(); i++) names[i] = relative(dir, exes.get(i));
        new AlertDialog.Builder(this)
            .setTitle("Qual é o launcher do jogo?")
            .setItems(names, (d, which) -> askMode(dir, names[which]))
            .show();
    }

    private static String relative(File dir, File f) {
        return f.getPath().substring(dir.getPath().length() + 1);
    }

    private static File findLauncherShallow(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) if (f.isFile() && f.getName().toLowerCase(Locale.ENGLISH).equals(LAUNCHER_EXE)) return f;
        for (File f : files) {
            if (!f.isDirectory()) continue;
            File[] inner = f.listFiles();
            if (inner == null) continue;
            for (File g : inner) if (g.isFile() && g.getName().toLowerCase(Locale.ENGLISH).equals(LAUNCHER_EXE)) return g;
        }
        return null;
    }

    /** Lista os .exe da pasta, sem o do anti-cheat (o jogo tem que ser aberto pelo launcher). */
    private static void collectExes(File dir, int depth, ArrayList<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.ENGLISH);
            if (f.isDirectory()) {
                if (depth < 1 && !name.equals("easyanticheat")) collectExes(f, depth + 1, out);
            }
            else if (name.endsWith(".exe") && !name.startsWith("unins") && !name.startsWith("start_protected")
                     && !name.contains("easyanticheat") && !name.startsWith("vc_redist") && !name.startsWith("crash")) {
                out.add(f);
            }
        }
    }

    private void askMode(final File dir, final String exeRel) {
        new AlertDialog.Builder(this)
            .setTitle("Como usar o jogo?")
            .setItems(new String[]{
                "Mover para dentro do app (recomendado, não duplica)",
                "Usar direto da pasta (sem copiar, pode dar erro ao atualizar)"}, (d, which) -> {
                prefs.edit().putString(K_SOURCE, dir.getPath()).putString(K_EXE, exeRel).apply();
                if (which == 1) {
                    prefs.edit().putString(K_MODE, "direct").apply();
                    refreshUI();
                    M2Ui.toast(this, "Pronto! Toque em Jogar.");
                }
                else {
                    prefs.edit().putString(K_MODE, "copy").apply();
                    withContainer(c -> copyGame(dir, new File(c.getRootDir(), GAME_SUBDIR)));
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    // ------------------------------------------------------------------ copia

    private static long sizeOf(File f) {
        if (f.isFile()) return f.length();
        long total = 0;
        File[] files = f.listFiles();
        if (files != null) for (File c : files) total += sizeOf(c);
        return total;
    }

    private static String gb(long bytes) {
        return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024));
    }

    private void copyGame(final File src, final File dst) {
        final AtomicBoolean cancel = new AtomicBoolean(false);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));
        final TextView label = text("Calculando o tamanho…", 14, Color.BLACK, false);
        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        box.addView(label);
        box.addView(bar);
        final AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Movendo o Digital Tales para o app")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("Cancelar", (d, w) -> cancel.set(true))
            .show();

        Executors.newSingleThreadExecutor().execute(() -> {
            String error = null;
            try {
                final long total = sizeOf(src);
                long free = new StatFs(getFilesDir().getPath()).getAvailableBytes();
                // movendo arquivo por arquivo, so precisa de espaco para o maior arquivo de cada vez
                long biggest = largestFile(src);
                if (biggest > free - 512L * 1024 * 1024) {
                    error = "Sem espaço: o maior arquivo do jogo tem " + gb(biggest) + " e há só " + gb(free) + " livres.";
                }
                else {
                    final long[] done = {0};
                    final long[] last = {0};
                    copyTree(src, dst, cancel, bytes -> {
                        done[0] += bytes;
                        long now = System.currentTimeMillis();
                        if (now - last[0] > 250) {
                            last[0] = now;
                            final long d = done[0];
                            handler.post(() -> {
                                label.setText(gb(d) + " de " + gb(total));
                                bar.setProgress(total > 0 ? (int)(d * 1000 / total) : 0);
                            });
                        }
                    });
                    if (cancel.get()) error = "Cancelado. O que já foi movido está no app; toque em \"Pasta do jogo\" e escolha a mesma pasta para terminar.";
                }
            }
            catch (IOException e) {
                error = "Erro ao mover: " + e.getMessage();
            }
            final String err = error;
            handler.post(() -> {
                dialog.dismiss();
                refreshUI();
                if (err != null) alert(err);
                else {
                    new AlertDialog.Builder(this)
                        .setTitle("Jogo movido ✔")
                        .setMessage("Tudo pronto. O jogo agora fica só dentro do app (sem cópia duplicada).")
                        .setPositiveButton("Jogar agora", (d, w) -> play())
                        .setNegativeButton("Depois", null)
                        .show();
                }
            });
        });
    }

    private interface Progress { void add(long bytes); }

    private static long largestFile(File f) {
        if (f.isFile()) return f.length();
        long max = 0;
        File[] files = f.listFiles();
        if (files != null) for (File c : files) max = Math.max(max, largestFile(c));
        return max;
    }

    /**
     * Move a pasta inteira para dentro do app: cada arquivo e copiado e, so depois de completo, apagado da origem.
     * Assim o jogo nunca ocupa o dobro. Arquivos que ja estao no app com o mesmo tamanho sao so apagados da origem
     * (limpa uma copia antiga duplicada e permite continuar depois de cancelar).
     */
    private static void copyTree(File src, File dst, AtomicBoolean cancel, Progress progress) throws IOException {
        if (cancel.get()) return;
        if (src.isDirectory()) {
            if (!dst.isDirectory() && !dst.mkdirs()) throw new IOException("não consegui criar " + dst.getName());
            File[] files = src.listFiles();
            if (files == null) return;
            for (File f : files) copyTree(f, new File(dst, f.getName()), cancel, progress);
            if (!cancel.get()) src.delete(); // so apaga se a pasta ficou vazia
            return;
        }
        if (dst.isFile() && dst.length() == src.length()) {
            progress.add(src.length());
            src.delete();
            return;
        }
        long size = src.length();
        if (src.renameTo(dst)) { // mesmo disco: instantaneo
            progress.add(size);
            return;
        }
        byte[] buf = new byte[1024 * 1024];
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            int r;
            while ((r = in.read(buf)) != -1) {
                if (cancel.get()) break;
                out.write(buf, 0, r);
                progress.add(r);
            }
        }
        if (cancel.get() || dst.length() != size) {
            dst.delete();
            if (!cancel.get()) throw new IOException("cópia incompleta de " + src.getName());
            return;
        }
        dst.setLastModified(src.lastModified());
        src.delete();
    }

    // ------------------------------------------------------------------ container Wine

    private interface ContainerReady {
        void onReady(Container container);
    }

    private String drives() {
        if (prefs.getString(K_MODE, "copy").equals("direct"))
            return DIRECT_DRIVE + ":" + prefs.getString(K_SOURCE, "") + Container.DEFAULT_DRIVES;
        return Container.DEFAULT_DRIVES;
    }

    /** Pega (ou cria na 1a vez) o container do Digital Tales. */
    private void withContainer(ContainerReady callback) {
        final ContainerManager manager = new ContainerManager(this);
        Container container = manager.getContainerById(prefs.getInt("m2_container_id", 0));
        if (container != null) {
            callback.onReady(container);
            return;
        }

        JSONObject data = new JSONObject();
        try {
            data.put("name", "Digital Tales");
            data.put("screenSize", "1280x720");
            data.put("envVars", envVars(Container.DEFAULT_ENV_VARS));
            data.put("wincomponents", WINCOMPONENTS);
            data.put("dxwrapper", "dxvk");
            data.put("drives", drives());
        }
        catch (JSONException e) {
            return;
        }

        preloaderDialog.show(R.string.m2_preparing_wine);
        manager.createContainerAsync(data, (created) -> {
            preloaderDialog.close();
            if (created == null) {
                alert("Falha ao criar o ambiente Wine. Veja se há espaço livre (precisa de ~1 GB) e tente de novo.");
                return;
            }
            prefs.edit().putInt("m2_container_id", created.id).apply();
            callback.onReady(created);
        });
    }

    private static String envVars(String current) {
        EnvVars env = new EnvVars(current);
        env.put("WINEDLLOVERRIDES", DLL_OVERRIDES);
        return env.toString();
    }

    private void applyGameSettings(Container container) {
        container.setDrives(drives());
        container.setWinComponents(WINCOMPONENTS);
        M2SettingsActivity.applyTo(this, container);
        container.setEnvVars(envVars(container.getEnvVars()));
        container.saveData();
        installNcrypt(container);
    }

    /** Copia a ncrypt.dll corrigida para system32 (64 bits) e syswow64 (32 bits) do Wine. */
    private void installNcrypt(Container container) {
        File windows = new File(container.getRootDir(), ".wine/drive_c/windows");
        copyAsset("dto/ncrypt64.dll", new File(windows, "system32/ncrypt.dll"));
        copyAsset("dto/ncrypt32.dll", new File(windows, "syswow64/ncrypt.dll"));
    }

    private void copyAsset(String asset, File dst) {
        try (InputStream in = getAssets().open(asset)) {
            byte[] data = new byte[in.available() > 0 ? in.available() : 512 * 1024];
            int len = 0, r;
            while ((r = in.read(data, len, data.length - len)) > 0) {
                len += r;
                if (len == data.length) data = java.util.Arrays.copyOf(data, data.length * 2);
            }
            if (dst.isFile() && dst.length() == len) return;
            dst.getParentFile().mkdirs();
            try (OutputStream out = new FileOutputStream(dst)) {
                out.write(data, 0, len);
            }
        }
        catch (IOException e) {
            M2Ui.toast(this, "Não consegui instalar a correção do launcher: " + e.getMessage());
        }
    }

    /** Caminho do Windows (C:\Games\DigitalTales\... ou G:\...) para o exe. */
    private String toDosPath() {
        String rel = prefs.getString(K_EXE, "").replace("/", "\\");
        if (prefs.getString(K_MODE, "copy").equals("direct")) return DIRECT_DRIVE + ":\\" + rel;
        return GAME_DOS_DIR + "\\" + rel;
    }

    /** Escreve o atalho .desktop no formato que o Winlator le (Shortcut.java). */
    private File writeShortcut(Container container, String exePath) {
        File desktopDir = new File(container.getUserDir(), "Desktop");
        desktopDir.mkdirs();
        File file = new File(desktopDir, SHORTCUT_NAME + ".desktop");
        String escaped = toDosPath().replace("\\", "\\\\\\\\").replace(" ", "\\ ");
        String content =
            "[Desktop Entry]\n" +
            "Name=" + SHORTCUT_NAME + "\n" +
            "Exec=env WINEPREFIX=\"/home/" + RootFS.USER + "/.wine\" wine " + escaped + "\n" +
            "Type=Application\n" +
            "StartupNotify=true\n" +
            "StartupWMClass=" + new File(exePath).getName().toLowerCase(Locale.ENGLISH) + "\n" +
            "\n[Extra Data]\n" +
            "controlsProfile=" + CONTROLS_PROFILE_ID + "\n" +
            "m2Stretch=" + (M2SettingsActivity.isStretch(this) ? "1" : "0") + "\n";
        FileUtils.writeString(file, content);
        return file;
    }

    /** Garante o perfil de toque do Digital Tales (tambem em quem atualizou de uma versao antiga). */
    private void ensureControlsProfile() {
        File dir = InputControlsManager.getProfilesDir(this);
        File target = new File(dir, "controls-" + CONTROLS_PROFILE_ID + ".icp");
        if (!target.isFile()) FileUtils.copy(this, "inputcontrols/profiles/controls-" + CONTROLS_PROFILE_ID + ".icp", target);
        new InputControlsManager(this).getProfiles();
    }

    // ------------------------------------------------------------------ acoes

    private void play() {
        final String exe = gameExe();
        if (exe == null) {
            chooseFolderDialog();
            return;
        }
        ensureControlsProfile();
        withContainer(container -> {
            applyGameSettings(container);
            File shortcut = writeShortcut(container, exe);
            Intent intent = new Intent(this, XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            intent.putExtra("shortcut_path", shortcut.getPath());
            startActivity(intent);
        });
    }

    private void chooseControls() {
        boolean auto = prefs.getBoolean(K_AUTOSTART, true);
        new AlertDialog.Builder(this)
            .setTitle("Controles")
            .setItems(new String[]{"✋  Controles de toque (na tela)", "🎮  Controle físico (Bluetooth / USB)",
                (auto ? "⏻  Abrir o jogo direto ao iniciar: ligado" : "⏻  Abrir o jogo direto ao iniciar: desligado")}, (d, which) -> {
                if (which == 0) editControls();
                else if (which == 1) startActivity(new Intent(this, M2GamepadActivity.class));
                else {
                    prefs.edit().putBoolean(K_AUTOSTART, !auto).apply();
                    M2Ui.toast(this, !auto ? "O app vai abrir o jogo direto" : "O app vai parar no menu");
                }
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void editControls() {
        ensureControlsProfile();
        Intent intent = new Intent(this, ControlsEditorActivity.class);
        intent.putExtra("profile_id", CONTROLS_PROFILE_ID);
        startActivity(intent);
    }

    private void alert(String msg) {
        new AlertDialog.Builder(this).setMessage(msg).setPositiveButton(android.R.string.ok, null).show();
    }
}
