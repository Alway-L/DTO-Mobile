package com.winlator;

import android.app.ActivityManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import com.winlator.container.GraphicsDrivers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Modo Recomendado: analisa o celular (GPU, processador, memoria e tela) e escolhe sozinho
 * driver, DirectX, resolucao, FPS, qualidade e CPU. No modo Manual o jogador escolhe tudo.
 *
 * As faixas vem dos testes reais: Galaxy S25 (Adreno 830) a 60 FPS em 1600x900 com o Turnip
 * embutido; Poco F7 (Adreno 825) entre 30 e 48 FPS em 1280x720.
 */
public final class M2Recommend {

    public static final String K_PROFILE = "m2_profile";
    public static final String RECOMMENDED = "recommended", MANUAL = "manual";
    public static final String D_PROFILE = RECOMMENDED;

    /** Opcoes que o modo Recomendado controla (HUD, audio e Frame Gen ficam por conta do jogador). */
    public static final String[] MANAGED = {
        M2SettingsActivity.K_SCREEN, M2SettingsActivity.K_RES, M2SettingsActivity.K_GPU, M2SettingsActivity.K_DX,
        M2SettingsActivity.K_FPS, M2SettingsActivity.K_QUALITY, M2SettingsActivity.K_CORES,
        M2SettingsActivity.K_LAA, M2SettingsActivity.K_BOX64};

    public static final class Result {
        public final Map<String, String> values = new LinkedHashMap<>();
        public final ArrayList<String> reasons = new ArrayList<>();
        public String device, gpu, soc, tierName;
        public int ramGb, refreshHz;
    }

    private static Result cached;

    private M2Recommend() {}

    public static boolean isRecommended(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getString(K_PROFILE, D_PROFILE).equals(RECOMMENDED);
    }

    public static boolean isManaged(String key) {
        for (String k : MANAGED) if (k.equals(key)) return true;
        return false;
    }

    /** Analisa o aparelho (resultado guardado: o celular nao muda enquanto o app esta aberto). */
    public static synchronized Result analyze(Context context) {
        if (cached != null) return cached;
        Result r = new Result();
        M2DriverAdvisor.Advice advice = M2DriverAdvisor.analyze(context);
        r.device = advice.device;
        r.gpu = advice.gpu;
        r.soc = advice.soc;

        ActivityManager am = (ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        r.ramGb = (int)Math.round(mi.totalMem / (1024.0 * 1024 * 1024));
        r.refreshHz = context instanceof android.app.Activity ? M2Ui.maxRefreshRate((android.app.Activity)context) : 60;

        int adreno = advice.adreno;
        // nivel do aparelho: 3 = topo, 2 = forte, 1 = intermediario, 0 = basico
        int tier;
        if (adreno >= 830) tier = 3;
        else if (adreno >= 740) tier = 2;
        else if (adreno >= 650) tier = 1;
        else tier = 0;
        boolean lowRam = r.ramGb > 0 && r.ramGb < 6;
        if (lowRam && tier > 0) tier--;
        r.tierName = new String[]{"básico", "intermediário", "forte", "topo de linha"}[tier];

        Map<String, String> v = r.values;
        String[] res = {"854x480", "960x540", "1280x720", "1600x900"};
        String[] fps = {"30", "30", "45", "60"};
        String[] quality = {"low", "low", "medium", "medium"};
        v.put(M2SettingsActivity.K_SCREEN, M2SettingsActivity.SCREEN_NATIVE);
        v.put(M2SettingsActivity.K_RES, res[tier]);
        v.put(M2SettingsActivity.K_GPU, adreno > 0 ? GraphicsDrivers.TURNIP : GraphicsDrivers.VORTEK);
        v.put(M2SettingsActivity.K_DX, adreno >= 600 ? "auto" : "1.10.3");
        v.put(M2SettingsActivity.K_FPS, fps[tier]);
        v.put(M2SettingsActivity.K_QUALITY, quality[tier]);
        v.put(M2SettingsActivity.K_CORES, M2SettingsActivity.fastCores() != null ? "fast" : "all");
        v.put(M2SettingsActivity.K_LAA, "1");
        v.put(M2SettingsActivity.K_BOX64, M2SettingsActivity.D_BOX64);

        r.reasons.add("Aparelho " + r.tierName + ": " + r.gpu + (lowRam ? " com pouca memória" : "") + ".");
        r.reasons.add(adreno > 0
            ? "Driver: Turnip embutido — o mais testado com este port (os da internet podem causar chiado e quedas de FPS)."
            : "Driver: Vortek — sua GPU não é Adreno, então usa o driver do próprio celular.");
        r.reasons.add("Resolução " + res[tier].replace("x", "×") + " em tela cheia, sem distorcer a imagem.");
        r.reasons.add("Limite de " + fps[tier] + " FPS: mais estável, com menos calor e bateria" +
            (tier == 3 ? "." : " (FPS que sobe e desce parece mais travado que um FPS fixo)."));
        r.reasons.add("Qualidade " + (quality[tier].equals("low") ? "baixa" : "média") +
            ", memória estendida ligada e só os núcleos rápidos da CPU.");
        cached = r;
        return r;
    }

    /** No modo Recomendado, grava os valores indicados. Retorna true se algo mudou. */
    public static boolean applyIfRecommended(Context context) {
        if (!isRecommended(context)) return false;
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
        SharedPreferences.Editor e = p.edit();
        boolean changed = false;
        for (Map.Entry<String, String> it : analyze(context).values.entrySet()) {
            if (!it.getValue().equals(p.getString(it.getKey(), null))) {
                e.putString(it.getKey(), it.getValue());
                changed = true;
            }
        }
        if (changed) e.apply();
        return changed;
    }

    public static void setMode(Context context, String mode) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(K_PROFILE, mode).apply();
        if (mode.equals(RECOMMENDED)) applyIfRecommended(context);
    }
}
