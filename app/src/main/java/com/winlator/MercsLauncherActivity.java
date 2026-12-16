package com.winlator;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.preference.PreferenceManager;

import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.core.FileUtils;
import com.winlator.core.PreloaderDialog;
import com.winlator.inputcontrols.InputControlsManager;
import com.winlator.xenvironment.RootFS;
import com.winlator.xenvironment.RootFSInstaller;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Locale;

/**
 * Tela inicial do port Mercenarios 2 (Dev Alway-l).
 *
 * O APK NAO contem nenhum arquivo do jogo: o jogador escolhe a pasta da propria instalacao
 * (copiada do PC) e o app monta tudo sozinho em cima do Wine + Box64 + DXVK do Winlator:
 *  - container Wine dedicado, com DirectX 9 (d3dx9), VC++ 2005/2010 x86, XAudio e DirectSound
 *  - unidade G: apontando para a pasta do jogo
 *  - atalho com o perfil de controles por toque "Mercenarios 2" ja ativo
 */
public class MercsLauncherActivity extends AppCompatActivity {
    private static final int REQUEST_PERMISSIONS = 10;
    private static final int REQUEST_PICK_FOLDER = 11;

    public static final int CONTROLS_PROFILE_ID = 5;
    private static final String GAME_DRIVE = "G";
    private static final String SHORTCUT_NAME = "Mercenarios 2";

    /** Nomes conhecidos do executavel (minusculo). */
    private static final String[] KNOWN_EXE_NAMES = {"mercenaries2.exe", "mercs2.exe", "merc2.exe"};

    /** Componentes do Windows instalados no container (o "DirectX + Visual C++ 32 bits"). */
    private static final String M2_WINCOMPONENTS =
        "direct3d=1,directsound=1,directmusic=1,directshow=0,directplay=0,xaudio=1,vcrun2005=1,vcrun2010=1,wmdecoder=1";

    /**
     * xinput1_3=b: a pasta do jogo traz um xinput1_3.dll proprio; forcamos o builtin do Wine
     * para o gamepad virtual (toque) e os controles Bluetooth funcionarem.
     */
    private static final String M2_ENV_VARS = Container.DEFAULT_ENV_VARS + " WINEDLLOVERRIDES=xinput1_3=b";

    private SharedPreferences prefs;
    private final PreloaderDialog preloaderDialog = new PreloaderDialog(this);
    private boolean systemReady = false;

    private TextView tvSystem, tvFolder, tvExe, tvRuntimes, tvConfig, tvWarning;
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
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_PERMISSIONS) return;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) onPermissionsGranted();
        else {
            new AlertDialog.Builder(this)
                .setMessage("Sem a permissão de armazenamento o jogo não consegue ler a pasta.")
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
        });
        if (!installing) systemReady = true;
        refreshUI();

        // reiniciado pelo menu do jogo para aplicar configuracoes: volta direto para o jogo
        if (systemReady && prefs.getBoolean(PREF_AUTOPLAY, false)) {
            prefs.edit().remove(PREF_AUTOPLAY).apply();
            btPlay.post(this::play);
        }
    }

    public static final String PREF_AUTOPLAY = "m2_autoplay_once";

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
        final int orange = Color.parseColor("#F28C28");
        final int muted = Color.parseColor("#B0B6BE");

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(M2Ui.background());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setPadding(dp(24), dp(20), dp(24), dp(20));
        scroll.addView(root);

        // coluna esquerda: titulo + status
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
        titles.addView(text("MERCENÁRIOS 2", 30, orange, true));
        // Versao do port ao lado do subtitulo (em laranja)
        String version = "Versão 0.2 Beta";
        android.text.SpannableString subText = new android.text.SpannableString("World in Flames · Port Android · " + version);
        subText.setSpan(new android.text.style.ForegroundColorSpan(orange), subText.length() - version.length(), subText.length(), 0);
        subText.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), subText.length() - version.length(), subText.length(), 0);
        TextView sub = text("", 15, Color.WHITE, false);
        sub.setText(subText);
        titles.addView(sub);
        header.addView(titles);
        left.addView(header);
        // "Créditos" sublinhado e clicavel (abre a lista completa, com o Winlator e os demais projetos)
        android.text.SpannableString creditText = new android.text.SpannableString("Dev Alway-L  |  Mercenários 2 Fork  |  Créditos");
        int cStart = creditText.length() - "Créditos".length();
        creditText.setSpan(new android.text.style.UnderlineSpan(), cStart, creditText.length(), 0);
        creditText.setSpan(new android.text.style.ForegroundColorSpan(orange), cStart, creditText.length(), 0);
        TextView credit = text("", 12, muted, false);
        credit.setText(creditText);
        credit.setOnClickListener(v -> M2Ui.showCredits(this));
        credit.setPadding(0, dp(2), 0, dp(16));
        left.addView(credit);

        LinearLayout card = M2Ui.card(this);
        left.addView(card);

        tvSystem = text("", 14, Color.WHITE, false);
        tvFolder = text("", 14, Color.WHITE, false);
        tvExe = text("", 14, Color.WHITE, false);
        tvRuntimes = text("", 14, Color.WHITE, false);
        tvConfig = text("", 14, Color.WHITE, false);
        for (TextView tv : new TextView[]{tvSystem, tvFolder, tvExe, tvRuntimes, tvConfig}) {
            tv.setPadding(0, dp(4), 0, dp(4));
            card.addView(tv);
        }

        tvWarning = text("", 13, Color.parseColor("#FFC107"), false);
        tvWarning.setPadding(0, dp(10), 0, 0);
        left.addView(tvWarning);

        // coluna direita: botoes
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f);
        rlp.leftMargin = dp(24);
        root.addView(right, rlp);

        btPlay = button("▶  Jogar", orange, v -> play());
        btPlay.setTextSize(18);
        btPlay.getLayoutParams().height = dp(64);
        right.addView(btPlay);
        right.addView(button("Escolher pasta do jogo", Color.parseColor("#3A4350"), v -> pickFolder()));
        right.addView(button("Configurar controles", Color.parseColor("#3A4350"), v -> chooseControls()));
        right.addView(button("Configurações", Color.parseColor("#2A3038"), v -> startActivity(new Intent(this, M2SettingsActivity.class))));

        setContentView(scroll);
        animateIntro(left, right);
    }

    /** Entrada suave: titulo e status sobem da esquerda, botoes da direita, um depois do outro. */
    private void animateIntro(LinearLayout left, LinearLayout right) {
        int delay = 0;
        for (int i = 0; i < left.getChildCount(); i++, delay += 70) {
            View v = left.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationX(-dp(24));
            v.animate().alpha(1f).translationX(0).setStartDelay(delay).setDuration(380)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
        delay = 120;
        for (int i = 0; i < right.getChildCount(); i++, delay += 60) {
            View v = right.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationX(dp(24));
            v.animate().alpha(1f).translationX(0).setStartDelay(delay).setDuration(380)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        }
    }

    private void refreshUI() {
        if (tvSystem == null) return;
        String gameDir = prefs.getString("m2_game_dir", "");
        String exe = prefs.getString("m2_exe_path", "");

        tvSystem.setText(systemReady ? "✔  Sistema pronto" : "…  Instalando o sistema");
        tvFolder.setText(gameDir.isEmpty() ? "✖  Pasta do jogo: não escolhida" : "✔  Pasta do jogo: " + gameDir);
        tvExe.setText(exe.isEmpty() ? "✖  Executável: não encontrado" : "✔  Executável: " + new File(exe).getName());
        tvRuntimes.setText("✔  DirectX 9 · VC++ x86 · XAudio incluídos");
        M2Recommend.applyIfRecommended(this);
        tvConfig.setText("⚙  " + M2SettingsActivity.summary(prefs) + M2FrameGen.summary(this));

        String warning = "";
        if (!gameDir.isEmpty() && !new File(gameDir).canWrite()) {
            warning = "⚠ A pasta não tem permissão de escrita (comum em cartão SD). O jogo grava o Mercs2.ini nela; " +
                      "se der erro, copie a pasta para o armazenamento interno (ex.: Download/Mercenaries2).";
        }
        tvWarning.setText(warning);
        tvWarning.setVisibility(warning.isEmpty() ? View.GONE : View.VISIBLE);

        boolean canPlay = systemReady && !exe.isEmpty() && new File(exe).isFile();
        btPlay.setEnabled(canPlay);
        btPlay.setBackground(M2Ui.rounded(this, canPlay ? M2Ui.ORANGE : Color.parseColor("#6B4A2A"), 8));
        btPlay.setTextColor(canPlay ? Color.WHITE : Color.parseColor("#B8A898"));
    }

    // ------------------------------------------------------------------ pasta do jogo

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
        if (path.contains(":")) {
            alert("O caminho da pasta não pode conter ':'. Renomeie a pasta e tente de novo.");
            return;
        }
        setGameFolder(path);
    }

    /** Converte content://...tree/primary:Download/Mercs2 em /storage/emulated/0/Download/Mercs2 */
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

    private void setGameFolder(String gameDir) {
        File dir = new File(gameDir);
        File exe = findKnownExe(dir, 0);
        if (exe != null) {
            saveGame(dir, exe);
            return;
        }

        // nome diferente: deixa o jogador escolher entre os .exe da pasta
        final ArrayList<File> exes = new ArrayList<>();
        collectExes(dir, 0, exes);
        if (exes.isEmpty()) {
            alert("Não encontrei o Mercenaries2.exe nessa pasta. Escolha a pasta onde o jogo foi instalado no PC (a que tem a pasta \"data\").");
            return;
        }
        String[] names = new String[exes.size()];
        for (int i = 0; i < exes.size(); i++) names[i] = exes.get(i).getPath().substring(gameDir.length() + 1);
        new AlertDialog.Builder(this)
            .setTitle("Qual é o executável do jogo?")
            .setItems(names, (d, which) -> saveGame(dir, exes.get(which)))
            .show();
    }

    private static File findKnownExe(File dir, int depth) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (!f.isFile()) continue;
            String name = f.getName().toLowerCase(Locale.ENGLISH);
            for (String known : KNOWN_EXE_NAMES) if (name.equals(known)) return f;
        }
        if (depth >= 2) return null;
        for (File f : files) {
            if (f.isDirectory()) {
                File found = findKnownExe(f, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void collectExes(File dir, int depth, ArrayList<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.ENGLISH);
            if (f.isDirectory()) {
                if (depth < 1 && !name.startsWith("_redist") && !name.equals("support")) collectExes(f, depth + 1, out);
            }
            else if (name.endsWith(".exe") && !name.startsWith("unins") && !name.startsWith("setup")
                     && !name.startsWith("vcredist") && !name.startsWith("dx")) {
                out.add(f);
            }
        }
    }

    private void saveGame(File gameDir, File exe) {
        prefs.edit()
            .putString("m2_game_dir", gameDir.getPath())
            .putString("m2_exe_path", exe.getPath())
            .apply();
        refreshUI();
        M2Ui.toast(this, "Jogo encontrado: " + exe.getName());
    }

    // ------------------------------------------------------------------ container Wine

    private interface ContainerReady {
        void onReady(Container container);
    }

    /** Pega (ou cria na 1a vez) o container do Mercenarios 2 e aponta G: para a pasta do jogo. */
    private void withContainer(ContainerReady callback) {
        final String gameDir = prefs.getString("m2_game_dir", "");
        final ContainerManager manager = new ContainerManager(this);
        Container container = manager.getContainerById(prefs.getInt("m2_container_id", 0));

        if (container != null) {
            applyGameSettings(container, gameDir);
            callback.onReady(container);
            return;
        }

        JSONObject data = new JSONObject();
        try {
            data.put("name", "Mercenarios 2");
            data.put("screenSize", "1280x720");
            data.put("envVars", M2_ENV_VARS);
            data.put("wincomponents", M2_WINCOMPONENTS);
            data.put("dxwrapper", "dxvk");
            data.put("drives", GAME_DRIVE + ":" + gameDir + Container.DEFAULT_DRIVES);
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
            applyGameSettings(created, gameDir);
            callback.onReady(created);
        });
    }

    private void applyGameSettings(Container container, String gameDir) {
        container.setDrives(GAME_DRIVE + ":" + gameDir + Container.DEFAULT_DRIVES);
        container.setWinComponents(M2_WINCOMPONENTS);
        if (!container.getEnvVars().contains("WINEDLLOVERRIDES")) container.setEnvVars(M2_ENV_VARS);
        M2SettingsActivity.applyTo(this, container);
        container.saveData();
    }

    /** "G:\Mercenaries2.exe" a partir do caminho Android do exe. */
    private String toGameDosPath(String unixPath) {
        String gameDir = prefs.getString("m2_game_dir", "");
        String relative = unixPath.substring(gameDir.length()).replace("/", "\\");
        if (!relative.startsWith("\\")) relative = "\\" + relative;
        return GAME_DRIVE + ":" + relative;
    }

    /** Escreve o atalho .desktop no formato que o Winlator le (Shortcut.java). */
    private File writeShortcut(Container container, String exePath) {
        File desktopDir = new File(container.getUserDir(), "Desktop");
        desktopDir.mkdirs();
        File file = new File(desktopDir, SHORTCUT_NAME + ".desktop");

        String dosPath = toGameDosPath(exePath);
        String escaped = dosPath.replace("\\", "\\\\\\\\").replace(" ", "\\ ");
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

    // ------------------------------------------------------------------ acoes

    private void play() {
        final String exe = prefs.getString("m2_exe_path", "");
        if (!new File(exe).isFile()) {
            alert("O executável não está mais na pasta escolhida. Escolha a pasta do jogo de novo.");
            return;
        }
        new InputControlsManager(this).getProfiles(); // copia o perfil de controles na 1a vez

        withContainer(container -> {
            M2SettingsActivity.syncGameIni(this, prefs.getString("m2_game_dir", ""), container.getScreenSize());
            boolean laa = prefs.getString(M2SettingsActivity.K_LAA, M2SettingsActivity.D_LAA).equals("1");
            String laaError = M2Exe.setLargeAddressAware(new File(exe), laa);
            if (laaError != null && laa) M2Ui.toast(this, "Memória estendida não aplicada: " + laaError);
            File shortcut = writeShortcut(container, exe);
            Intent intent = new Intent(this, XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            intent.putExtra("shortcut_path", shortcut.getPath());
            startActivity(intent);
        });
    }

    /** Roda o vcredist_x86.exe que vem em _Redist (opcional: o app ja traz o VC++ 2005/2010). */
    private void runRedistInstaller() {
        String gameDir = prefs.getString("m2_game_dir", "");
        if (gameDir.isEmpty()) {
            alert("Escolha a pasta do jogo primeiro.");
            return;
        }
        final ArrayList<File> installers = new ArrayList<>();
        findRedists(new File(gameDir), 0, installers);
        if (installers.isEmpty()) {
            alert("Não achei instaladores do VC++ (vcredist_x86.exe) na pasta do jogo.\n\n" +
                  "Tudo bem: o app já instala DirectX 9 e VC++ 2005/2010 x86 sozinho.");
            return;
        }

        String[] names = new String[installers.size()];
        for (int i = 0; i < installers.size(); i++) names[i] = installers.get(i).getPath().substring(gameDir.length() + 1);
        new AlertDialog.Builder(this)
            .setTitle("Instalar runtime (opcional)")
            .setItems(names, (d, which) -> withContainer(container -> {
                Intent intent = new Intent(this, XServerDisplayActivity.class);
                intent.putExtra("container_id", container.id);
                intent.putExtra("exec_path", installers.get(which).getPath());
                startActivity(intent);
            }))
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private static void findRedists(File dir, int depth, ArrayList<File> out) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.ENGLISH);
            if (f.isDirectory()) {
                if (depth < 3) findRedists(f, depth + 1, out);
            }
            // dxwebsetup.exe precisa de internet do Windows e nao funciona aqui: o DirectX ja vem no app
            else if (name.startsWith("vcredist") && name.endsWith(".exe")) {
                out.add(f);
            }
        }
    }

    /** Escolhe entre os controles de toque e o controle fisico (Bluetooth/USB). */
    private void chooseControls() {
        new AlertDialog.Builder(this)
            .setTitle("Configurar controles")
            .setItems(new String[]{"✋  Controles de toque (na tela)", "🎮  Controle físico (Bluetooth / USB)"}, (d, which) -> {
                if (which == 0) editControls();
                else startActivity(new Intent(this, M2GamepadActivity.class));
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void editControls() {
        new InputControlsManager(this).getProfiles(); // garante que o perfil existe
        Intent intent = new Intent(this, ControlsEditorActivity.class);
        intent.putExtra("profile_id", CONTROLS_PROFILE_ID);
        startActivity(intent);
    }

    private void alert(String msg) {
        new AlertDialog.Builder(this).setMessage(msg).setPositiveButton(android.R.string.ok, null).show();
    }
}
