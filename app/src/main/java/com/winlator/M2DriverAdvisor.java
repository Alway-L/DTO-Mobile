package com.winlator;

import android.content.Context;
import android.os.Build;

import com.winlator.core.GPUHelper;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Analisa o aparelho (fabricante, processador e GPU) e indica qual driver baixar.
 *
 * As regras sao uma recomendacao de ponto de partida, baseadas em compatibilidade conhecida
 * de cada familia de GPU Adreno: o jogador sempre pode comparar com o Turnip embutido.
 */
public final class M2DriverAdvisor {

    /** Resultado da analise. */
    public static final class Advice {
        public String device, soc, gpu;
        public int adreno;
        public String title, reason;
        /** Indice em M2Drivers.SOURCES, ou -1 quando nao ha driver para baixar. */
        public int sourceIndex = -1;
        /** Palavras que o nome do arquivo recomendado deve ter, em ordem de preferencia. */
        public String[] prefer = new String[0];
        /** true = recomenda Vortek com o driver do sistema (GPU que nao e Adreno). */
        public boolean useVortek;
        /** true = o recomendado e o Turnip embutido; o driver da internet vira alternativa experimental. */
        public boolean builtinFirst;
    }

    private M2DriverAdvisor() {}

    public static Advice analyze(Context context) {
        Advice a = new Advice();
        a.device = cap(Build.MANUFACTURER) + " " + Build.MODEL;
        String socModel = Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : Build.HARDWARE;
        a.soc = socName(socModel);
        try {
            a.adreno = GPUHelper.getAdrenoModelId(context);
        }
        catch (Throwable e) {
            a.adreno = 0;
        }
        String renderer = "";
        try {
            renderer = GPUHelper.glGetRenderer(context);
        }
        catch (Throwable ignored) {}
        a.gpu = a.adreno > 0 ? "Adreno " + a.adreno : (renderer == null || renderer.isEmpty() ? "GPU desconhecida" : renderer);

        boolean samsung = Build.MANUFACTURER.toLowerCase(Locale.ENGLISH).contains("samsung");

        if (a.adreno == 0) {
            a.useVortek = true;
            a.title = "Use o Vortek com o driver do sistema";
            a.reason = "Sua GPU não é Adreno (Snapdragon). Os drivers Turnip só funcionam em Adreno, " +
                       "então o melhor caminho é o Vortek, que usa o driver que já vem no celular.";
        }
        else if (a.adreno >= 800) {
            if (samsung) {
                a.sourceIndex = indexOf("The412Banner/Banners-Turnip");
                a.prefer = new String[]{"oneui", "a8", "8xx", "8g"};
                a.title = "Banners Turnip (versão One UI)";
                a.reason = "Adreno " + a.adreno + " é da geração mais nova e precisa de um Turnip recente. " +
                           "O Banners publica builds próprias para a One UI da Samsung.";
            }
            else {
                a.sourceIndex = indexOf("StevenMXZ/freedreno_turnip-CI");
                a.prefer = new String[]{"a8", "8xx", "a830", "a825"};
                a.title = "StevenMXZ Turnip (mais recente)";
                a.reason = "Adreno " + a.adreno + " é da geração mais nova; o suporte melhora a cada versão do Mesa, " +
                           "e o StevenMXZ acompanha o Mesa mais recente.";
            }
        }
        else if (a.adreno >= 700) {
            if (samsung) {
                a.sourceIndex = indexOf("The412Banner/Banners-Turnip");
                a.prefer = new String[]{"oneui", "a7", "7xx"};
                a.title = "Banners Turnip (versão One UI)";
                a.reason = "Adreno " + a.adreno + " tem bom suporte no Turnip, e o Banners tem builds para a One UI.";
            }
            else {
                a.sourceIndex = indexOf("StevenMXZ/freedreno_turnip-CI");
                a.prefer = new String[]{"a7", "7xx"};
                a.title = "StevenMXZ Turnip";
                a.reason = "Adreno " + a.adreno + " tem bom suporte no Turnip; versões recentes costumam render mais.";
            }
        }
        else if (a.adreno >= 600) {
            a.sourceIndex = indexOf("MrPurple666/purple-turnip");
            a.prefer = new String[]{"a6", "6xx"};
            a.title = "Purple Turnip (foco em estabilidade)";
            a.reason = "Para Adreno " + a.adreno + ", builds focadas em estabilidade costumam dar menos problemas.";
        }
        else {
            a.sourceIndex = indexOf("K11MCH1/AdrenoToolsDrivers");
            a.prefer = new String[]{"a5", "legacy", "old"};
            a.title = "K11MCH1 (drivers para Adreno antigo)";
            a.reason = "Adreno " + a.adreno + " é de uma geração antiga; a coleção do K11MCH1 tem builds para esses aparelhos.";
        }
        // Testes reais: Turnip embutido (26.2) rodou bem no Poco F7 (Adreno 825) e a 60 FPS no Galaxy S25
        // (Adreno 830). Drivers da comunidade causaram chiado/artefatos e quedas de FPS no S25.
        // Por isso, de Adreno 6xx em diante o embutido e a recomendacao e o da internet fica como teste.
        if (a.adreno >= 600) {
            a.builtinFirst = true;
            String alt = a.title;
            a.title = "Turnip embutido (já vem no app)";
            a.reason = (a.adreno == 830 || a.adreno == 825
                ? "Testado neste tipo de aparelho: rodou a 60 FPS sem defeitos na imagem. "
                : "É o driver mais testado com este port. ")
                + "Drivers da comunidade mudam a cada versão e podem causar chiado na imagem ou quedas de FPS." +
                "\nAlternativa para testar: " + alt + ".";
        }
        return a;
    }

    /** Escolhe o arquivo mais indicado da lista (as releases vem da mais nova para a mais antiga). */
    public static M2Drivers.Asset pick(Advice advice, ArrayList<M2Drivers.Asset> assets) {
        if (assets == null || assets.isEmpty()) return null;
        for (String word : advice.prefer) {
            for (M2Drivers.Asset asset : assets) {
                if (asset.name.toLowerCase(Locale.ENGLISH).contains(word)) return asset;
            }
        }
        return assets.get(0);
    }

    private static int indexOf(String repo) {
        for (int i = 0; i < M2Drivers.SOURCES.length; i++) if (M2Drivers.SOURCES[i][1].equals(repo)) return i;
        return -1;
    }

    private static String cap(String s) {
        return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    /** Nome comercial dos Snapdragon mais comuns (codigo SM####). */
    private static String socName(String model) {
        if (model == null || model.isEmpty()) return "Processador desconhecido";
        String m = model.toUpperCase(Locale.ENGLISH);
        String[][] names = {
            {"SM8850", "Snapdragon 8 Elite Gen 5"}, {"SM8750", "Snapdragon 8 Elite"}, {"SM8735", "Snapdragon 8s Gen 4"},
            {"SM8650", "Snapdragon 8 Gen 3"}, {"SM8635", "Snapdragon 8s Gen 3"}, {"SM8550", "Snapdragon 8 Gen 2"},
            {"SM8475", "Snapdragon 8+ Gen 1"}, {"SM8450", "Snapdragon 8 Gen 1"}, {"SM8350", "Snapdragon 888"},
            {"SM8250", "Snapdragon 865/870"}, {"SM8150", "Snapdragon 855/860"}, {"SM7675", "Snapdragon 7+ Gen 3"},
            {"SM7550", "Snapdragon 7 Gen 3"}, {"SM7475", "Snapdragon 7+ Gen 2"}, {"SM7450", "Snapdragon 7 Gen 1"},
            {"SM7325", "Snapdragon 778G"}, {"SM6375", "Snapdragon 695"},
        };
        for (String[] n : names) if (m.contains(n[0])) return n[1] + " (" + n[0] + ")";
        return model;
    }
}
