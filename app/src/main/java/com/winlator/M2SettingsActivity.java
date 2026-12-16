package com.winlator;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;

import com.winlator.box64.Box64Preset;
import com.winlator.container.AudioDrivers;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.DXWrappers;
import com.winlator.container.GraphicsDrivers;
import com.winlator.core.FileUtils;
import com.winlator.core.KeyValueSet;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Configuracoes do port com so o essencial. Os valores ficam nas preferencias e sao
 * aplicados no container toda vez que o jogo abre (M2Settings.applyTo).
 */
public class M2SettingsActivity extends AppCompatActivity {

    /** Opcao: rotulo mostrado + valor salvo. */
    private static final class Opt {
        final String label, value;
        Opt(String label, String value) { this.label = label; this.value = value; }
    }

    // ------------------------------------------------------------------ chaves e padroes

    public static final String K_RES = "m2_resolution", D_RES = "1280x720";
    public static final String K_GPU = "m2_gpu_driver", D_GPU = "auto";
    public static final String K_DX = "m2_dx", D_DX = "auto";
    public static final String K_FPS = "m2_fps_limit", D_FPS = "0";
    public static final String K_BOX64 = "m2_box64", D_BOX64 = Box64Preset.DEFAULT;
    public static final String K_HUD = "m2_hud", D_HUD = "0";
    public static final String K_AUDIO = "m2_audio", D_AUDIO = AudioDrivers.ALSA;
    public static final String K_SCREEN = "m2_screen_mode", D_SCREEN = "native";
    public static final String SCREEN_FIT = "fit", SCREEN_STRETCH = "stretch", SCREEN_NATIVE = "native";
    public static final String K_QUALITY = "m2_game_quality", D_QUALITY = "medium";
    public static final String K_CORES = "m2_cpu_cores", D_CORES = "fast";
    public static final String K_LAA = "m2_large_address", D_LAA = "1";

    private static final Opt[] RES = {
        new Opt("854×480", "854x480"), new Opt("960×540", "960x540"), new Opt("1280×720", "1280x720"),
        new Opt("1600×900", "1600x900"), new Opt("1920×1080", "1920x1080"), new Opt("2560×1440 (2K)", "2560x1440")};
    private static final Opt[] GPU = {
        new Opt("Automático", "auto"), new Opt("Turnip (Adreno)", GraphicsDrivers.TURNIP),
        new Opt("Vortek (Mali/outros)", GraphicsDrivers.VORTEK)};
    private static final Opt[] DX = {
        new Opt("Automático", "auto"), new Opt("DXVK 3.1.1 (mais novo)", "3.1.1"), new Opt("DXVK 2.6.1", "2.6.1"),
        new Opt("DXVK 2.4.1", "2.4.1"), new Opt("DXVK 1.10.3 (compatível)", "1.10.3"), new Opt("WineD3D (OpenGL)", DXWrappers.WINED3D)};
    private static final Opt[] FPS = {
        new Opt("Sem limite", "0"), new Opt("30", "30"), new Opt("45", "45"), new Opt("60", "60"),
        new Opt("90", "90"), new Opt("120", "120")};
    private static final Opt[] BOX64 = {
        new Opt("Desempenho", Box64Preset.PERFORMANCE), new Opt("Intermediário", Box64Preset.INTERMEDIATE),
        new Opt("Conservador", Box64Preset.CONSERVATIVE), new Opt("Estabilidade", Box64Preset.STABILITY)};
    private static final Opt[] HUD = {
        new Opt("Desligado", "0"), new Opt("Simples", "1"), new Opt("Completo", "2")};
    private static final Opt[] SCREEN = {
        new Opt("Tela cheia (sem distorção)", SCREEN_NATIVE), new Opt("Esticada", SCREEN_STRETCH),
        new Opt("Original 16:9 (com barras)", SCREEN_FIT)};
    private static final Opt[] QUALITY = {
        new Opt("Baixa (mais FPS)", "low"), new Opt("Média", "medium"), new Opt("Alta", "high"),
        new Opt("Não alterar", "keep")};
    private static final Opt[] CORES = {
        new Opt("Só os rápidos", "fast"), new Opt("Todos", "all")};

    /** Valores do [Render] do Mercs2.ini por qualidade (so chaves que ja existem no arquivo). */
    private static final String[][] QUALITY_KEYS = {
        //  chave                 baixa  media  alta
        {"EnableShadows",         "0",   "1",   "1"},
        {"ViewDistance",          "40",  "60",  "75"},
        {"WaterDetail",           "0",   "1",   "2"},
        {"EnableWaterEffects",    "0",   "1",   "1"},
        {"SkyDetail",             "0",   "1",   "2"},
        {"ParticleDetailLevel",   "0",   "1",   "2"},
        {"ModelDetailLevel",      "1",   "1",   "2"},
        {"DetailLevel",           "0",   "1",   "2"},
        {"MotionBlur",            "0",   "0",   "1"},
        {"FSAA",                  "0",   "0",   "0"},
    };
    private static final Opt[] AUDIO = {
        new Opt("ALSA", AudioDrivers.ALSA), new Opt("PulseAudio", AudioDrivers.PULSEAUDIO)};

    private static final int REQUEST_EXPORT = 21;
    private static final int REQUEST_IMPORT = 22;
    private static final int REQUEST_DLL = 23;

    private static final Opt[] FG_MULT = {
        new Opt("Desligado", "0"), new Opt("2x", "2"), new Opt("3x", "3"), new Opt("4x", "4")};
    private static final Opt[] FG_FLOW = {
        new Opt("Leve", "0.50"), new Opt("Equilibrada", "0.75"), new Opt("Alta", "1.00")};
    private static final Opt[] FG_PERF = {
        new Opt("Ligado", "1"), new Opt("Desligado", "0")};
    /** Pasta dos saves dentro do Wine (igual ao PC: Documentos\My Games\Mercenaries 2). */
    private static final String SAVE_DIR = "Documents/My Games/Mercenaries 2";
    private static final String ZIP_ROOT = "Mercenaries 2/";

    private SharedPreferences prefs;

    // ------------------------------------------------------------------ aplicar no container

    /** Escreve as configuracoes escolhidas no container do jogo. */
    public static void applyTo(AppCompatActivity activity, Container container) {
        M2Recommend.applyIfRecommended(activity); // modo Recomendado: garante os valores indicados
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(activity);

        container.setScreenSize(screenSize(activity));

        String gpu = p.getString(K_GPU, D_GPU);
        if (gpu.startsWith("vortek:") && !M2Drivers.installed(activity).contains(gpu.substring(7))) gpu = D_GPU; // driver removido
        if (gpu.startsWith("vortek:")) {
            // driver personalizado (AdrenoTools) carregado pelo Vortek
            container.setGraphicsDriver(GraphicsDrivers.VORTEK + "," + GraphicsDrivers.DEFAULT_OPENGL_DRIVER);
            container.setGraphicsDriverConfig(new KeyValueSet().put("adrenotoolsDriver", gpu.substring(7)).toString() + "|"); // vulkan|opengl
        }
        else {
            container.setGraphicsDriver(gpu.equals("auto")
                ? GraphicsDrivers.getDefaultDriver(activity)
                : gpu + "," + GraphicsDrivers.DEFAULT_OPENGL_DRIVER);
            container.setGraphicsDriverConfig("");
        }

        String dx = p.getString(K_DX, D_DX);
        String fps = p.getString(K_FPS, D_FPS);
        if (dx.equals(DXWrappers.WINED3D)) {
            container.setDXWrapper(DXWrappers.WINED3D);
            container.setDXWrapperConfig("");
        }
        else {
            container.setDXWrapper(DXWrappers.DXVK);
            KeyValueSet config = new KeyValueSet();
            if (!dx.equals("auto")) config.put("version", dx);
            if (!fps.equals("0")) config.put("framerate", fps);
            container.setDXWrapperConfig(config.toString());
        }

        container.setBox64Preset(p.getString(K_BOX64, D_BOX64));
        container.setHUDMode(Byte.parseByte(p.getString(K_HUD, D_HUD)));
        container.setAudioDriver(p.getString(K_AUDIO, D_AUDIO));
        String cores = p.getString(K_CORES, D_CORES).equals("fast") ? fastCores() : null;
        container.setCPUList(cores);
        container.setCPUListWoW64(cores); // o Mercenarios 2 e 32 bits: e essa lista que ele usa

        M2FrameGen.applyTo(activity, container);
        M2Log.applyTo(activity, container);
    }

    /**
     * Nucleos "rapidos" do processador: os que chegam a pelo menos 75% da frequencia maxima.
     * Tira os nucleos de economia, que deixam o Box64 lento e causam travadinhas.
     * Retorna null (todos) se nao conseguir ler ou sobrarem menos de 4.
     */
    public static String fastCores() {
        int n = Runtime.getRuntime().availableProcessors();
        long[] freq = new long[n];
        long max = 0;
        for (int i = 0; i < n; i++) {
            try {
                String v = FileUtils.readString(new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq")).trim();
                freq[i] = Long.parseLong(v);
                max = Math.max(max, freq[i]);
            }
            catch (Exception e) {
                return null;
            }
        }
        if (max <= 0) return null;
        StringBuilder list = new StringBuilder();
        int count = 0;
        for (int i = 0; i < n; i++) {
            if (freq[i] >= max * 0.75) {
                if (list.length() > 0) list.append(',');
                list.append(i);
                count++;
            }
        }
        return count >= 4 ? list.toString() : null;
    }

    /** Resumo curto para a tela inicial, ex.: "1280×720 · GPU automática · DXVK automático". */
    public static String summary(SharedPreferences p) {
        String gpu = p.getString(K_GPU, D_GPU);
        String dx = p.getString(K_DX, D_DX);
        String fps = p.getString(K_FPS, D_FPS);
        String mode = p.getString(K_SCREEN, D_SCREEN);
        String profile = p.getString(M2Recommend.K_PROFILE, M2Recommend.D_PROFILE).equals(M2Recommend.RECOMMENDED)
            ? "Recomendado · " : "Manual · ";
        return profile + p.getString(K_RES, D_RES).replace("x", "×") +
            (mode.equals(SCREEN_NATIVE) ? " cheia" : mode.equals(SCREEN_STRETCH) ? " esticada" : " 16:9") + " · " +
            (gpu.equals("auto") ? "GPU automática" : gpu.startsWith("vortek:") ? gpu.substring(7) : labelOf(GPU, gpu)) + " · " +
            (dx.equals("auto") ? "DXVK automático" : labelOf(DX, dx)) +
            (fps.equals("0") ? "" : " · " + fps + " FPS");
    }

    /**
     * Tamanho da tela do Wine. Em "Tela cheia" mantem a altura escolhida e calcula a largura
     * pelo formato real do celular (ex.: 1080 de altura num 20:9 -> 2400x1080).
     */
    public static String screenSize(android.app.Activity activity) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(activity);
        String res = p.getString(K_RES, D_RES);
        if (!p.getString(K_SCREEN, D_SCREEN).equals(SCREEN_NATIVE)) return res;

        int h = Integer.parseInt(res.substring(res.indexOf('x') + 1));
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        activity.getWindowManager().getDefaultDisplay().getRealMetrics(dm);
        int longSide = Math.max(dm.widthPixels, dm.heightPixels);
        int shortSide = Math.min(dm.widthPixels, dm.heightPixels);
        if (shortSide <= 0) return res;
        int w = Math.round(h * (longSide / (float)shortSide));
        w -= w % 8;
        w = Math.max(w, h * 16 / 9);
        return Math.min(w, 4096) + "x" + h;
    }

    public static boolean isStretch(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getString(K_SCREEN, D_SCREEN).equals(SCREEN_STRETCH);
    }

    /**
     * Ajusta o Mercs2.ini da pasta do jogo para a resolucao escolhida (ScrW/ScrH/Widescreen),
     * assim o jogo ja abre no tamanho certo. Mantem todas as outras linhas.
     */
    public static void syncGameIni(Context context, String gameDir, String screenSize) {
        int fpsTarget = 0;
        try {
            fpsTarget = Integer.parseInt(PreferenceManager.getDefaultSharedPreferences(context).getString(K_FPS, D_FPS));
        }
        catch (NumberFormatException ignored) {}
        String quality = PreferenceManager.getDefaultSharedPreferences(context).getString(K_QUALITY, D_QUALITY);
        int qi = quality.equals("low") ? 1 : quality.equals("medium") ? 2 : quality.equals("high") ? 3 : 0;
        File ini = new File(gameDir, "Mercs2.ini");
        if (!ini.isFile() || !ini.canWrite()) return;
        int x = screenSize.indexOf('x');
        String w = screenSize.substring(0, x), h = screenSize.substring(x + 1);
        boolean wide = Integer.parseInt(w) * 3 > Integer.parseInt(h) * 4 + 8;

        StringBuilder out = new StringBuilder();
        boolean inRender = false;
        for (String line : FileUtils.readLines(ini)) {
            String t = line.trim();
            if (t.startsWith("[")) inRender = t.equalsIgnoreCase("[Render]");
            else if (inRender) {
                if (t.startsWith("ScrW=")) line = "ScrW=" + w;
                else if (t.startsWith("ScrH=")) line = "ScrH=" + h;
                else if (t.startsWith("Widescreen=")) line = "Widescreen=" + (wide ? "1" : "0");
                // acima de 60: tira a espera pela sincronia de 60 Hz do jogo; quem segura o FPS e o limitador do DXVK
                else if (t.startsWith("PresentImmediate=")) line = "PresentImmediate=" + (fpsTarget > 60 ? "1" : "0");
                else if (qi > 0) {
                    for (String[] q : QUALITY_KEYS) {
                        if (t.startsWith(q[0] + "=")) {
                            line = q[0] + "=" + q[qi];
                            break;
                        }
                    }
                }
            }
            out.append(line).append("\r\n");
        }
        FileUtils.writeString(ini, out.toString());
    }

    private static String labelOf(Opt[] opts, String value) {
        for (Opt o : opts) if (o.value.equals(value)) return o.label;
        return value;
    }

    // ------------------------------------------------------------------ tela

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        build();
    }

    private boolean rebuildOnResume = false;

    @Override
    protected void onResume() {
        super.onResume();
        if (rebuildOnResume) {
            rebuildOnResume = false;
            build(); // volta da tela de drivers com a lista atualizada
        }
    }

    private void build() {
        final boolean inGame = getIntent().getBooleanExtra(EXTRA_IN_GAME, false);
        final ScrollView scroll = new ScrollView(this);
        currentScroll = scroll;
        scroll.setBackground(M2Ui.background());

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = M2Ui.dp(this, 24);
        root.setPadding(pad, M2Ui.dp(this, 20), pad, M2Ui.dp(this, 24));
        scroll.addView(root);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = M2Ui.text(this, "←  Voltar", 14, Color.WHITE, true);
        back.setPadding(M2Ui.dp(this, 14), M2Ui.dp(this, 8), M2Ui.dp(this, 16), M2Ui.dp(this, 8));
        back.setBackground(M2Ui.rounded(this, M2Ui.BUTTON, 18));
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.rightMargin = M2Ui.dp(this, 16);
        header.addView(back, blp);
        header.addView(M2Ui.text(this, "CONFIGURAÇÕES", 24, M2Ui.ORANGE, true));
        root.addView(header);

        TextView hint = M2Ui.text(this, inGame
            ? "Aberto durante o jogo (pausado). Ao voltar, se algo mudou, o app oferece reiniciar o jogo para aplicar."
            : "Valem a partir da próxima vez que você tocar em Jogar.", 13, inGame ? M2Ui.WARNING : M2Ui.MUTED, false);
        hint.setPadding(0, M2Ui.dp(this, 4), 0, M2Ui.dp(this, 14));
        root.addView(hint);

        buildProfile(root);

        LinearLayout card = M2Ui.card(this);
        root.addView(card);
        addRow(card, "Modo de tela", "Tela cheia usa o formato do seu celular sem esticar (o app ajusta o jogo sozinho)",
            K_SCREEN, D_SCREEN, SCREEN);
        addRow(card, "Resolução", "Menor = mais FPS (em Tela cheia vale a altura: 1080, 720…). 2K deixa a imagem mais nítida, mas pesa bem mais na GPU", K_RES, D_RES, RES);
        addRow(card, "Driver de vídeo", "Turnip para Snapdragon, Vortek para Mali/Exynos/Dimensity. Drivers baixados aparecem aqui",
            K_GPU, D_GPU, gpuOptions());
        addRow(card, "DirectX → Vulkan", "Mais novo costuma ter menos travadas; se abrir com tela preta ou gráfico quebrado, volte para o 1.10.3", K_DX, D_DX, DX);
        int screenHz = M2Ui.maxRefreshRate(this);
        addRow(card, "Limite de FPS", "Sua tela vai até " + screenHz + " Hz. 90 e 120 só aparecem na tela se ela chegar nisso; " +
            "30 deixa estável e esquenta menos (não vale no WineD3D)", K_FPS, D_FPS, FPS);
        addRow(card, "Qualidade gráfica do jogo", "Ajusta sombras, distância de visão, água e partículas no Mercs2.ini. Baixa = bem mais FPS",
            K_QUALITY, D_QUALITY, QUALITY);
        addRow(card, "Núcleos da CPU", "Só os rápidos evita os núcleos de economia e reduz as quedas de FPS",
            K_CORES, D_CORES, CORES);
        addRow(card, "Memória estendida (4 GB)",
            "Corrige o erro \"insufficient RAM (610 MB Required)\": deixa o jogo usar 4 GB em vez de 2 GB. Recomendado ligado",
            K_LAA, D_LAA, new Opt[]{new Opt("Ligada", "1"), new Opt("Desligada", "0")});
        addRow(card, "Box64 (CPU)", "Se o jogo travar ou fechar, use Estabilidade", K_BOX64, D_BOX64, BOX64);
        addRow(card, "Contador de FPS", null, K_HUD, D_HUD, HUD);
        addRow(card, "Áudio", "Se o som picotar, teste PulseAudio", K_AUDIO, D_AUDIO, AUDIO);

        buildDrivers(root);
        final View frameGenAnchor = buildFrameGen(root);

        TextView savesTitle = M2Ui.text(this, "SAVES", 18, M2Ui.ORANGE, true);
        savesTitle.setPadding(0, M2Ui.dp(this, 20), 0, M2Ui.dp(this, 8));
        root.addView(savesTitle);
        LinearLayout saves = M2Ui.card(this);
        root.addView(saves);
        saves.addView(M2Ui.text(this, "Exporte para guardar um backup ou levar para outro celular. " +
            "Também dá para restaurar o save do PC: compacte em .zip a pasta Documentos\\My Games\\Mercenaries 2 e escolha esse zip.",
            12, M2Ui.MUTED, false));
        LinearLayout saveButtons = new LinearLayout(this);
        saveButtons.setOrientation(LinearLayout.HORIZONTAL);
        saves.addView(saveButtons);
        LinearLayout.LayoutParams s1 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
        s1.topMargin = M2Ui.dp(this, 10);
        s1.rightMargin = M2Ui.dp(this, 8);
        saveButtons.addView(M2Ui.button(this, "Exportar saves", M2Ui.BUTTON, v -> exportSaves()), s1);
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
        s2.topMargin = M2Ui.dp(this, 10);
        s2.leftMargin = M2Ui.dp(this, 8);
        if (!inGame) saveButtons.addView(M2Ui.button(this, "Restaurar saves", M2Ui.BUTTON, v -> importSaves()), s2); // nao com o jogo aberto

        TextView sysTitle = M2Ui.text(this, "SISTEMA", 18, M2Ui.ORANGE, true);
        sysTitle.setPadding(0, M2Ui.dp(this, 20), 0, 0);
        root.addView(sysTitle);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp.topMargin = M2Ui.dp(this, 8);
        root.addView(actions, alp);

        android.widget.Button reset = M2Ui.button(this, "Restaurar padrões", M2Ui.BUTTON, v -> resetDefaults());
        android.widget.Button reinstall = M2Ui.button(this, "Reinstalar ambiente Wine", M2Ui.BUTTON_DARK, v -> confirmReinstall());
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
        half.topMargin = M2Ui.dp(this, 10);
        half.rightMargin = M2Ui.dp(this, 8);
        actions.addView(reset, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
        half2.topMargin = M2Ui.dp(this, 10);
        half2.leftMargin = M2Ui.dp(this, 8);
        if (inGame) reinstall.setVisibility(View.GONE); // nao apagar o Wine com o jogo aberto
        actions.addView(reinstall, half2);

        TextView diagTitle = M2Ui.text(this, "DIAGNÓSTICO", 18, M2Ui.ORANGE, true);
        diagTitle.setPadding(0, M2Ui.dp(this, 20), 0, M2Ui.dp(this, 8));
        root.addView(diagTitle);
        LinearLayout diag = M2Ui.card(this);
        root.addView(diag);
        addRow(diag, "Gerar log do jogo",
            "Ligue só para investigar um problema: grava o que o Wine, o Box64 e o DXVK dizem em Download/" + M2Log.FILE_NAME +
            ". Deixa o jogo um pouco mais lento.", M2Log.K_LOG, M2Log.D_LOG,
            new Opt[]{new Opt("Desligado", "0"), new Opt("Ligado", "1")});
        java.io.File logFile = M2Log.file();
        diag.addView(M2Ui.text(this, logFile.isFile()
            ? "Último log: " + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US).format(new java.util.Date(logFile.lastModified())) +
              " · " + Math.max(1, logFile.length() / 1024) + " KB"
            : "Nenhum log gerado ainda.", 12, M2Ui.MUTED, false));
        diag.addView(M2Ui.button(this, "Enviar último log", M2Ui.BUTTON, v -> {
            if (!M2Log.share(this)) toast("Ainda não há log. Ligue \"Gerar log do jogo\", toque em Jogar e volte aqui.");
        }));

        android.widget.Button credits = M2Ui.button(this, "Créditos e licenças", M2Ui.BUTTON, v -> M2Ui.showCredits(this));
        root.addView(credits);


        setContentView(scroll);

        // aberto pelo menu do jogo em "Frame Gen": rola direto ate a secao
        if (getIntent().getBooleanExtra(EXTRA_SCROLL_FRAMEGEN, false) && frameGenAnchor != null) {
            scroll.post(() -> scroll.scrollTo(0, Math.max(0, frameGenAnchor.getTop() - M2Ui.dp(this, 12))));
        }
    }

    public static final String EXTRA_IN_GAME = "m2_in_game";

    /** Opcoes que o jogo aplica sem reiniciar. */
    private static final java.util.List<String> LIVE_KEYS = java.util.Arrays.asList(K_HUD, K_CORES, K_SCREEN);

    private static java.util.Map<String, String> parseSnapshot(String snap) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (String part : snap.split(";")) {
            int i = part.indexOf('=');
            if (i > 0) m.put(part.substring(0, i), part.substring(i + 1));
        }
        return m;
    }

    private static java.util.List<String> changedKeys(Context context, String before) {
        java.util.Map<String, String> a = parseSnapshot(before), b = parseSnapshot(snapshot(context));
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String k : b.keySet()) if (!String.valueOf(a.get(k)).equals(b.get(k))) out.add(k);
        return out;
    }

    /** Modo de tela so e "ao vivo" entre Esticada e 16:9; entrar/sair da Tela cheia muda a resolucao. */
    private static boolean screenChangeIsLive(String before, Context context) {
        String old = String.valueOf(parseSnapshot(before).get(K_SCREEN));
        String now = PreferenceManager.getDefaultSharedPreferences(context).getString(K_SCREEN, D_SCREEN);
        return !old.equals(SCREEN_NATIVE) && !now.equals(SCREEN_NATIVE);
    }

    public static java.util.List<String> liveChanges(Context context, String before) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String k : changedKeys(context, before)) {
            if (k.equals(K_SCREEN) && !screenChangeIsLive(before, context)) continue;
            if (LIVE_KEYS.contains(k)) out.add(k);
        }
        return out;
    }

    public static java.util.List<String> restartChanges(Context context, String before) {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String k : changedKeys(context, before)) {
            if (k.equals(K_SCREEN) && !screenChangeIsLive(before, context)) out.add(k);
            else if (!LIVE_KEYS.contains(k)) out.add(k);
        }
        return out;
    }

    /** Nomes legiveis das opcoes, para os avisos. */
    public static String labels(java.util.List<String> keys) {
        java.util.Map<String, String> n = new java.util.HashMap<>();
        n.put(K_RES, "resolução"); n.put(K_SCREEN, "modo de tela"); n.put(K_GPU, "driver de vídeo");
        n.put(K_DX, "DirectX"); n.put(K_FPS, "limite de FPS"); n.put(K_QUALITY, "qualidade gráfica");
        n.put(K_CORES, "núcleos da CPU"); n.put(K_LAA, "memória estendida"); n.put(K_BOX64, "Box64");
        n.put(K_HUD, "contador de FPS"); n.put(K_AUDIO, "áudio"); n.put(M2FrameGen.K_MULT, "Frame Gen");
        n.put(M2FrameGen.K_FLOW, "Frame Gen"); n.put(M2FrameGen.K_PERF, "Frame Gen"); n.put(M2Log.K_LOG, "log");
        n.put("dll", "Frame Gen");
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (String k : keys) out.add(n.containsKey(k) ? n.get(k) : k);
        return String.join(", ", out);
    }
    public static final String EXTRA_SCROLL_FRAMEGEN = "m2_scroll_framegen";

    /** Fotografia das configuracoes, para saber se algo mudou enquanto o jogo estava aberto. */
    public static String snapshot(Context context) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
        StringBuilder sb = new StringBuilder();
        // valores efetivos (com o padrao quando nunca foi escolhido), para nao acusar mudanca falsa
        String[][] keys = {
            {K_RES, D_RES}, {K_SCREEN, D_SCREEN}, {K_GPU, D_GPU}, {K_DX, D_DX}, {K_FPS, D_FPS}, {K_QUALITY, D_QUALITY},
            {K_CORES, D_CORES}, {K_LAA, D_LAA}, {K_BOX64, D_BOX64}, {K_HUD, D_HUD}, {K_AUDIO, D_AUDIO},
            {M2FrameGen.K_MULT, M2FrameGen.D_MULT}, {M2FrameGen.K_FLOW, M2FrameGen.D_FLOW},
            {M2FrameGen.K_PERF, M2FrameGen.D_PERF}, {M2Log.K_LOG, M2Log.D_LOG}};
        for (String[] k : keys) sb.append(k[0]).append('=').append(p.getString(k[0], k[1])).append(';');
        sb.append("dll=").append(M2FrameGen.hasDll(context));
        return sb.toString();
    }

    private ScrollView currentScroll;

    /** Reconstroi a tela sem perder a posicao da rolagem. */
    private void keepScroll() {
        final int y = currentScroll != null ? currentScroll.getScrollY() : 0;
        build();
        if (currentScroll != null) currentScroll.post(() -> currentScroll.scrollTo(0, y));
    }

    /** Cartao do topo: Recomendado (o app escolhe pelo celular) ou Manual (o jogador escolhe). */
    private void buildProfile(LinearLayout root) {
        final boolean rec = M2Recommend.isRecommended(this);
        LinearLayout card = M2Ui.card(this);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = M2Ui.dp(this, 14);
        root.addView(card, clp);

        card.addView(M2Ui.text(this, "Modo de configuração", 15, Color.WHITE, true));
        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(modes);
        LinearLayout.LayoutParams m1 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 52), 1f);
        m1.topMargin = M2Ui.dp(this, 8);
        m1.rightMargin = M2Ui.dp(this, 8);
        android.widget.Button bRec = M2Ui.button(this, "★  Recomendado", rec ? M2Ui.ORANGE : M2Ui.BUTTON, v -> {
            if (rec) return;
            M2Recommend.setMode(this, M2Recommend.RECOMMENDED);
            toast("Modo Recomendado: configurações ajustadas para o seu celular");
            keepScroll();
        });
        if (rec) bRec.setTextColor(Color.parseColor("#1B1F24"));
        modes.addView(bRec, m1);
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 52), 1f);
        m2.topMargin = M2Ui.dp(this, 8);
        m2.leftMargin = M2Ui.dp(this, 8);
        android.widget.Button bMan = M2Ui.button(this, "✎  Manual", rec ? M2Ui.BUTTON : M2Ui.ORANGE, v -> {
            if (!rec) return;
            M2Recommend.setMode(this, M2Recommend.MANUAL);
            toast("Modo Manual: agora você escolhe tudo");
            keepScroll();
        });
        if (!rec) bMan.setTextColor(Color.parseColor("#1B1F24"));
        modes.addView(bMan, m2);

        if (rec) {
            M2Recommend.Result r = M2Recommend.analyze(this);
            TextView dev = M2Ui.text(this, r.device + "  ·  " + r.soc + "  ·  " + r.gpu +
                (r.ramGb > 0 ? "  ·  " + r.ramGb + " GB de RAM" : ""), 13, M2Ui.ORANGE, true);
            dev.setPadding(0, M2Ui.dp(this, 12), 0, M2Ui.dp(this, 4));
            card.addView(dev);
            for (String reason : r.reasons) {
                TextView t = M2Ui.text(this, "•  " + reason, 12, Color.WHITE, false);
                t.setPadding(0, M2Ui.dp(this, 2), 0, M2Ui.dp(this, 2));
                card.addView(t);
            }
            TextView tip = M2Ui.text(this, "As opções abaixo foram escolhidas pelo app. Mexer em qualquer uma passa para o modo Manual. " +
                "Contador de FPS, áudio e Frame Gen continuam livres.", 12, M2Ui.MUTED, false);
            tip.setPadding(0, M2Ui.dp(this, 8), 0, 0);
            card.addView(tip);
        }
        else {
            TextView tip = M2Ui.text(this, "Você escolhe cada opção. Toque em Recomendado para o app ajustar tudo pelo seu celular.",
                12, M2Ui.MUTED, false);
            tip.setPadding(0, M2Ui.dp(this, 8), 0, 0);
            card.addView(tip);
        }
    }

    /** Opcoes de driver: as fixas + uma por driver personalizado instalado. */
    private Opt[] gpuOptions() {
        java.util.ArrayList<Opt> list = new java.util.ArrayList<>(java.util.Arrays.asList(GPU));
        for (String name : M2Drivers.installed(this)) list.add(new Opt(name, "vortek:" + name));
        return list.toArray(new Opt[0]);
    }

    /** Secao de drivers: mostra o driver em uso e abre a tela de drivers. */
    private void buildDrivers(LinearLayout root) {
        TextView title = M2Ui.text(this, "DRIVERS DE GPU", 18, M2Ui.ORANGE, true);
        title.setPadding(0, M2Ui.dp(this, 20), 0, M2Ui.dp(this, 8));
        root.addView(title);

        LinearLayout card = M2Ui.card(this);
        root.addView(card);
        String gpu = prefs.getString(K_GPU, D_GPU);
        int count = M2Drivers.installed(this).size();
        card.addView(M2Ui.text(this, "Em uso: " + (gpu.startsWith("vortek:") ? gpu.substring(7) : "Turnip embutido (" + labelOf(GPU, gpu) + ")"),
            15, Color.WHITE, true));
        card.addView(M2Ui.text(this, count == 0 ? "Nenhum driver baixado ainda."
            : count + (count == 1 ? " driver baixado." : " drivers baixados."), 12, M2Ui.MUTED, false));
        card.addView(M2Ui.button(this, "Baixar e gerenciar drivers", M2Ui.ORANGE, v -> {
            rebuildOnResume = true;
            startActivity(new Intent(this, M2DriversActivity.class));
        }));
    }

    /** Secao Frame Gen: primeiro a Lossless.dll, depois liberam 2x/3x/4x. */
    private View buildFrameGen(LinearLayout root) {
        TextView title = M2Ui.text(this, "FRAME GEN (LSFG)", 18, M2Ui.ORANGE, true);
        title.setPadding(0, M2Ui.dp(this, 20), 0, M2Ui.dp(this, 8));
        root.addView(title);

        LinearLayout card = M2Ui.card(this);
        root.addView(card);

        if (M2FrameGen.autoImportFromDownloads(this)) toast("✔ Lossless.dll encontrada na pasta Download e carregada");
        boolean hasDll = M2FrameGen.hasDll(this);
        String status = hasDll
            ? "✔  Lossless.dll carregada (" + (M2FrameGen.dllFile(this).length() / (1024 * 1024)) + " MB)"
            : "✖  Lossless.dll não selecionada";
        card.addView(M2Ui.text(this, status, 15, Color.WHITE, true));
        card.addView(M2Ui.text(this,
            "Usa a Lossless.dll do seu Lossless Scaling (Steam). No PC ela fica em " +
            "steamapps\\common\\Lossless Scaling\\Lossless.dll. Copie para o celular e toque em Buscar no celular.",
            12, M2Ui.MUTED, false));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(buttons);
        LinearLayout.LayoutParams b0 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
        b0.topMargin = M2Ui.dp(this, 10);
        b0.rightMargin = M2Ui.dp(this, 16);
        buttons.addView(M2Ui.button(this, "🔍 Buscar no celular",
            hasDll ? M2Ui.BUTTON : M2Ui.ORANGE, v -> searchDll()), b0);
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
        b1.topMargin = M2Ui.dp(this, 10);
        buttons.addView(M2Ui.button(this, hasDll ? "Escolher outra" : "Escolher manualmente",
            M2Ui.BUTTON, v -> pickDll()), b1);
        if (hasDll) {
            LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, M2Ui.dp(this, 48), 1f);
            b2.topMargin = M2Ui.dp(this, 10);
            b2.leftMargin = M2Ui.dp(this, 16);
            buttons.addView(M2Ui.button(this, "Remover", M2Ui.BUTTON_DARK, v -> {
                M2FrameGen.removeDll(this);
                build();
            }), b2);
        }

        String locked = "Selecione a Lossless.dll primeiro";
        addRow(card, "Multiplicador", "2x = dobra os quadros. Mais alto = mais fluido, porém mais atraso e calor",
            M2FrameGen.K_MULT, M2FrameGen.D_MULT, FG_MULT, hasDll, locked);
        addRow(card, "Qualidade", "Leve gasta menos GPU; Alta deixa a imagem gerada mais limpa",
            M2FrameGen.K_FLOW, M2FrameGen.D_FLOW, FG_FLOW, hasDll, locked);
        addRow(card, "Modo desempenho", "Recomendado ligado no celular",
            M2FrameGen.K_PERF, M2FrameGen.D_PERF, FG_PERF, hasDll, locked);

        TextView exp = M2Ui.text(this,
            "⚠ Experimental: o motor de frame gen ainda está sendo integrado e será testado no celular. " +
            "As escolhas já ficam salvas e são aplicadas assim que ele estiver pronto.",
            12, M2Ui.WARNING, false);
        exp.setPadding(0, M2Ui.dp(this, 6), 0, 0);
        card.addView(exp);
        return title;
    }

    /** Varre o celular atras da Lossless.dll; 1 achado = carrega, varios = pergunta qual. */
    private void searchDll() {
        final Handler main = new Handler(Looper.getMainLooper());
        toast("Procurando a Lossless.dll no celular…");
        Executors.newSingleThreadExecutor().execute(() -> {
            final java.util.ArrayList<java.io.File> found = M2FrameGen.searchPhone();
            main.post(() -> {
                if (found.isEmpty()) {
                    new AlertDialog.Builder(this)
                        .setTitle("Não encontrei a Lossless.dll")
                        .setMessage("Copie a Lossless.dll do PC para o celular (qualquer pasta, ex.: Download) e busque de novo. " +
                                    "Se ela estiver no Google Drive, use \"Escolher manualmente\".")
                        .setPositiveButton(android.R.string.ok, null)
                        .show();
                }
                else if (found.size() == 1) {
                    importDll(Uri.fromFile(found.get(0)));
                }
                else {
                    String[] names = new String[found.size()];
                    for (int i = 0; i < names.length; i++) {
                        java.io.File f = found.get(i);
                        names[i] = f.getPath().replace(android.os.Environment.getExternalStorageDirectory().getPath(), "Interno") +
                                   "  (" + (f.length() / (1024 * 1024)) + " MB)";
                    }
                    new AlertDialog.Builder(this)
                        .setTitle("Encontrei " + names.length + " arquivos. Qual usar?")
                        .setItems(names, (d, which) -> importDll(Uri.fromFile(found.get(which))))
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                }
            });
        });
    }

    private void pickDll() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        startActivityForResult(intent, REQUEST_DLL);
    }

    private void importDll(final Uri uri) {
        final Handler main = new Handler(Looper.getMainLooper());
        toast("Copiando a Lossless.dll…");
        Executors.newSingleThreadExecutor().execute(() -> {
            String msg;
            try {
                long size = M2FrameGen.importDll(this, uri);
                msg = "✔ Lossless.dll carregada (" + (size / (1024 * 1024)) + " MB). Escolha 2x, 3x ou 4x.";
            }
            catch (IOException e) {
                msg = "Não deu: " + e.getMessage();
            }
            final String m = msg;
            main.post(() -> {
                toast(m);
                build();
            });
        });
    }

    /** Linha com titulo, dica e "pilulas" de opcoes (a escolhida fica laranja). */
    private void addRow(LinearLayout parent, String title, String help, final String key, final String def, final Opt[] opts) {
        addRow(parent, title, help, key, def, opts, true, null);
    }

    /** Variante que pode vir bloqueada (cinza): ao tocar mostra lockedMsg. */
    private void addRow(LinearLayout parent, String title, String help, final String key, final String def, final Opt[] opts,
                        final boolean enabled, final String lockedMsg) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, M2Ui.dp(this, 8), 0, M2Ui.dp(this, 8));
        parent.addView(row);

        if (getIntent().getBooleanExtra(EXTRA_IN_GAME, false)) {
            // durante o jogo: mostra o que muda na hora e o que pede reinicio
            title += LIVE_KEYS.contains(key) ? "   ⚡ aplica na hora" : "   ↻ ao reiniciar";
        }
        row.addView(M2Ui.text(this, title, 15, Color.WHITE, true));
        if (help != null) row.addView(M2Ui.text(this, help, 12, M2Ui.MUTED, false));

        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout pills = new LinearLayout(this);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.setPadding(0, M2Ui.dp(this, 6), 0, 0);
        hs.addView(pills);
        row.addView(hs);

        final TextView[] views = new TextView[opts.length];
        for (int i = 0; i < opts.length; i++) {
            final Opt opt = opts[i];
            TextView pill = M2Ui.text(this, opt.label, 13, Color.WHITE, true);
            pill.setPadding(M2Ui.dp(this, 14), M2Ui.dp(this, 8), M2Ui.dp(this, 14), M2Ui.dp(this, 8));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = M2Ui.dp(this, 8);
            pills.addView(pill, lp);
            views[i] = pill;
            pill.setOnClickListener(v -> {
                if (!enabled) {
                    toast(lockedMsg);
                    return;
                }
                if (M2Recommend.isManaged(key) && M2Recommend.isRecommended(this)) {
                    // mexeu numa opcao do Recomendado: passa para o Manual mantendo o resto como estava
                    if (opt.value.equals(prefs.getString(key, def))) return;
                    M2Recommend.setMode(this, M2Recommend.MANUAL);
                    prefs.edit().putString(key, opt.value).apply();
                    toast("Modo Manual ativado: agora você escolhe tudo");
                    keepScroll();
                    return;
                }
                prefs.edit().putString(key, opt.value).apply();
                paint(views, opts, opt.value);
            });
        }
        paint(views, opts, enabled ? prefs.getString(key, def) : def);
        if (!enabled) row.setAlpha(0.4f);
        else if (M2Recommend.isManaged(key) && M2Recommend.isRecommended(this)) row.setAlpha(0.6f);
    }

    private void paint(TextView[] views, Opt[] opts, String selected) {
        for (int i = 0; i < views.length; i++) {
            boolean on = opts[i].value.equals(selected);
            views[i].setBackground(M2Ui.rounded(this, on ? M2Ui.ORANGE : M2Ui.BUTTON, 18));
            views[i].setTextColor(on ? Color.parseColor("#1B1F24") : Color.WHITE);
        }
    }

    private void resetDefaults() {
        prefs.edit().remove(K_RES).remove(K_GPU).remove(K_DX).remove(K_FPS)
            .remove(K_BOX64).remove(K_HUD).remove(K_AUDIO).remove(K_SCREEN).remove(K_QUALITY).remove(K_CORES).remove(K_LAA)
            .remove(M2FrameGen.K_MULT).remove(M2FrameGen.K_FLOW).remove(M2FrameGen.K_PERF)
            .remove(M2Recommend.K_PROFILE).commit();
        M2Recommend.applyIfRecommended(this); // padrao = modo Recomendado
        build();
        toast("Configurações padrão restauradas");
    }

    private void confirmReinstall() {
        new AlertDialog.Builder(this)
            .setTitle("Reinstalar ambiente Wine?")
            .setMessage("Apaga o Wine do jogo (DirectX, VC++, registro). Os arquivos do jogo na sua pasta NÃO são apagados.\n\n" +
                        "Os saves ficam dentro do Wine e também serão apagados. Use \"Exportar saves\" antes, se quiser guardar.")
            .setPositiveButton("Reinstalar", (d, w) -> reinstall())
            .setNeutralButton("Exportar saves", (d, w) -> exportSaves())
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void reinstall() {
        int id = prefs.getInt("m2_container_id", 0);
        ContainerManager manager = new ContainerManager(this);
        Container container = manager.getContainerById(id);
        prefs.edit().remove("m2_container_id").apply();
        if (container == null) {
            toast("Pronto. Ele será criado de novo ao tocar em Jogar.");
            return;
        }
        manager.removeContainerAsync(container, () ->
            toast("Pronto. Ele será criado de novo ao tocar em Jogar."));
    }

    // ------------------------------------------------------------------ saves

    private File getSaveDir() {
        Container container = new ContainerManager(this).getContainerById(prefs.getInt("m2_container_id", 0));
        return container != null ? new File(container.getUserDir(), SAVE_DIR) : null;
    }

    private void exportSaves() {
        File dir = getSaveDir();
        if (dir == null || !dir.isDirectory() || FileUtils.isEmpty(dir)) {
            toast("Ainda não há saves. Jogue e salve pelo menos uma vez.");
            return;
        }
        String name = "Mercenarios2_saves_" + new SimpleDateFormat("yyyy-MM-dd_HHmm", Locale.US).format(new Date()) + ".zip";
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE, name);
        startActivityForResult(intent, REQUEST_EXPORT);
    }

    private void importSaves() {
        if (getSaveDir() == null) {
            toast("Toque em Jogar uma vez antes, para o app preparar o Wine. Depois restaure.");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
        startActivityForResult(intent, REQUEST_IMPORT);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (requestCode == REQUEST_DLL) importDll(uri);
        else if (requestCode == REQUEST_EXPORT) runIO(() -> doExport(uri), "Saves exportados ✔");
        else if (requestCode == REQUEST_IMPORT) {
            new AlertDialog.Builder(this)
                .setTitle("Restaurar saves?")
                .setMessage("Os saves atuais do celular serão substituídos pelos do arquivo escolhido.")
                .setPositiveButton("Restaurar", (d, w) -> runIO(() -> doImport(uri), "Saves restaurados ✔"))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        }
    }

    private interface IOTask { int run() throws IOException; }

    /** Roda fora da tela principal e avisa o resultado (a tarefa devolve quantos arquivos processou). */
    private void runIO(IOTask task, String okMsg) {
        final Handler main = new Handler(Looper.getMainLooper());
        Executors.newSingleThreadExecutor().execute(() -> {
            String msg;
            try {
                int n = task.run();
                msg = n > 0 ? okMsg + " (" + n + " arquivo" + (n > 1 ? "s" : "") + ")" : "Nenhum arquivo de save encontrado nesse zip.";
            }
            catch (Exception e) {
                msg = "Erro: " + e.getMessage();
            }
            final String m = msg;
            main.post(() -> toast(m));
        });
    }

    private int doExport(Uri uri) throws IOException {
        File dir = getSaveDir();
        int[] count = {0};
        try (OutputStream out = getContentResolver().openOutputStream(uri);
             ZipOutputStream zip = new ZipOutputStream(out)) {
            zipDir(zip, dir, ZIP_ROOT, count);
        }
        return count[0];
    }

    private static void zipDir(ZipOutputStream zip, File dir, String prefix, int[] count) throws IOException {
        File[] files = dir.listFiles();
        if (files == null) return;
        byte[] buf = new byte[64 * 1024];
        for (File f : files) {
            if (f.isDirectory()) {
                zipDir(zip, f, prefix + f.getName() + "/", count);
            }
            else {
                zip.putNextEntry(new ZipEntry(prefix + f.getName()));
                try (InputStream in = new FileInputStream(f)) {
                    int r;
                    while ((r = in.read(buf)) != -1) zip.write(buf, 0, r);
                }
                zip.closeEntry();
                count[0]++;
            }
        }
    }

    /**
     * Aceita zip exportado pelo app ou feito no PC. O caminho e normalizado para dentro de
     * "Mercenaries 2": tudo antes de "Mercenaries 2/" e descartado; arquivos soltos vao para SaveGames/.
     */
    private int doImport(Uri uri) throws IOException {
        File dir = getSaveDir();
        File tmp = new File(getCacheDir(), "m2_import");
        FileUtils.delete(tmp);
        tmp.mkdirs();
        String tmpCanonical = tmp.getCanonicalPath() + File.separator;

        int count = 0;
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = getContentResolver().openInputStream(uri);
             ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String name = entry.getName().replace('\\', '/');
                int idx = name.toLowerCase(Locale.ENGLISH).lastIndexOf("mercenaries 2/");
                if (idx != -1) name = name.substring(idx + "mercenaries 2/".length());
                if (name.isEmpty() || name.startsWith("__MACOSX")) continue;
                if (!name.contains("/")) name = "SaveGames/" + name;

                File target = new File(tmp, name);
                if (!target.getCanonicalPath().startsWith(tmpCanonical)) continue; // protege contra "../"
                target.getParentFile().mkdirs();
                try (OutputStream out = new FileOutputStream(target)) {
                    int r;
                    while ((r = zip.read(buf)) != -1) out.write(buf, 0, r);
                }
                count++;
            }
        }

        if (count > 0) {
            FileUtils.delete(dir);
            dir.getParentFile().mkdirs();
            if (!tmp.renameTo(dir)) {
                FileUtils.copy(tmp, dir);
                FileUtils.delete(tmp);
            }
        }
        else FileUtils.delete(tmp);
        return count;
    }

    private void toast(String msg) {
        M2Ui.toast(this, msg);
    }
}
