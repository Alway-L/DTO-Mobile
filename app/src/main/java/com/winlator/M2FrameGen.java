package com.winlator;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.preference.PreferenceManager;

import com.winlator.container.Container;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.xenvironment.RootFS;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/**
 * Frame generation (LSFG - Lossless Scaling Frame Generation, via lsfg-vk).
 *
 * O app NAO traz a Lossless.dll: ela e do programa pago "Lossless Scaling" (Steam).
 * O jogador seleciona a propria copia uma vez; ela e guardada em files/lsfg/Lossless.dll.
 *
 * Esta classe guarda a DLL e as escolhas (multiplicador, qualidade, modo desempenho) e
 * escreve o conf.toml do lsfg-vk + variaveis de ambiente no container. A camada Vulkan
 * (liblsfg-vk-layer) que de fato gera os quadros e integrada na fase 2, testando no celular.
 */
public final class M2FrameGen {
    public static final String K_MULT = "m2_fg_multiplier", D_MULT = "0";     // 0 = desligado, 2/3/4
    public static final String K_FLOW = "m2_fg_flow", D_FLOW = "0.75";       // qualidade do fluxo optico
    public static final String K_PERF = "m2_fg_perf", D_PERF = "1";          // modo desempenho

    private static final String DLL_NAME = "Lossless.dll";
    private static final String CONFIG_REL = ".config/lsfg-vk/conf.toml";
    private static final String PROCESS_ID = "m2-lsfg";
    private static final long MIN_DLL_SIZE = 200 * 1024;      // a DLL real tem varios MB
    private static final long MAX_DLL_SIZE = 300L * 1024 * 1024;

    private M2FrameGen() {}

    public static File dllFile(Context context) {
        return new File(new File(context.getFilesDir(), "lsfg"), DLL_NAME);
    }

    public static boolean hasDll(Context context) {
        File f = dllFile(context);
        return f.isFile() && f.length() >= MIN_DLL_SIZE;
    }

    public static void removeDll(Context context) {
        FileUtils.delete(dllFile(context));
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString(K_MULT, "0").apply();
    }

    /**
     * Copia a DLL escolhida pelo jogador. Confere se e um arquivo do Windows (cabecalho "MZ")
     * de tamanho plausivel. Lanca IOException com a mensagem para o jogador se nao for.
     */
    public static long importDll(Context context, Uri uri) throws IOException {
        File target = dllFile(context);
        File tmp = new File(target.getParentFile(), DLL_NAME + ".tmp");
        target.getParentFile().mkdirs();

        long size = 0;
        byte[] buf = new byte[256 * 1024];
        try (InputStream in = context.getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(tmp)) {
            if (in == null) throw new IOException("não consegui abrir o arquivo");
            int r;
            boolean first = true;
            while ((r = in.read(buf)) != -1) {
                if (first) {
                    if (r < 2 || buf[0] != 'M' || buf[1] != 'Z') {
                        throw new IOException("esse arquivo não é uma DLL do Windows");
                    }
                    first = false;
                }
                size += r;
                if (size > MAX_DLL_SIZE) throw new IOException("arquivo grande demais para ser a Lossless.dll");
                out.write(buf, 0, r);
            }
        }
        catch (IOException e) {
            FileUtils.delete(tmp);
            throw e;
        }

        if (size < MIN_DLL_SIZE) {
            FileUtils.delete(tmp);
            throw new IOException("arquivo pequeno demais para ser a Lossless.dll");
        }
        FileUtils.delete(target);
        if (!tmp.renameTo(target)) {
            FileUtils.delete(tmp);
            throw new IOException("não consegui salvar a DLL");
        }
        return size;
    }

    /**
     * Se o jogador deixou a propria Lossless.dll na pasta Download do celular, importa sozinho
     * (sem precisar tocar em "Selecionar"). Retorna true se importou.
     */
    public static boolean autoImportFromDownloads(Context context) {
        if (hasDll(context)) return false;
        File candidate = new File(android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOWNLOADS), DLL_NAME);
        if (!candidate.isFile()) return false;
        try {
            importDll(context, Uri.fromFile(candidate));
            return true;
        }
        catch (IOException e) {
            return false;
        }
    }

    /**
     * Procura arquivos "Lossless.dll" no armazenamento do celular (interno e cartao SD).
     * Pula pastas ocultas e Android/data|obb. Profundidade maxima 8.
     */
    public static java.util.ArrayList<File> searchPhone() {
        java.util.ArrayList<File> found = new java.util.ArrayList<>();
        java.util.LinkedHashSet<File> roots = new java.util.LinkedHashSet<>();
        roots.add(android.os.Environment.getExternalStorageDirectory());
        File[] volumes = new File("/storage").listFiles();
        if (volumes != null) {
            for (File v : volumes) {
                String n = v.getName();
                if (v.isDirectory() && !n.equals("emulated") && !n.equals("self")) roots.add(v);
            }
        }
        for (File root : roots) searchDir(root, 0, found);
        return found;
    }

    private static void searchDir(File dir, int depth, java.util.ArrayList<File> found) {
        if (depth > 8 || found.size() >= 20) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            String name = f.getName();
            if (f.isDirectory()) {
                if (name.startsWith(".")) continue;
                if (depth == 1 && dir.getName().equals("Android") && (name.equals("data") || name.equals("obb"))) continue;
                searchDir(f, depth + 1, found);
            }
            else if (name.equalsIgnoreCase(DLL_NAME) && f.length() >= MIN_DLL_SIZE) {
                found.add(f);
            }
        }
    }

    /** Multiplicador efetivo: 0 se desligado ou sem DLL. */
    public static int multiplier(Context context) {
        if (!hasDll(context)) return 0;
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
        try {
            int m = Integer.parseInt(p.getString(K_MULT, D_MULT));
            return (m >= 2 && m <= 4) ? m : 0;
        }
        catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Texto curto para o resumo da tela inicial ("" quando desligado). */
    public static String summary(Context context) {
        int m = multiplier(context);
        return m == 0 ? "" : " · Frame Gen " + m + "x";
    }

    /**
     * Escreve o conf.toml do lsfg-vk no HOME do container e ajusta as variaveis de ambiente
     * (LSFG_CONFIG / LSFG_PROCESS, ou DISABLE_LSFG=1 quando desligado).
     */
    public static void applyTo(Context context, Container container) {
        SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
        int mult = multiplier(context);
        boolean enabled = mult > 0;

        EnvVars env = new EnvVars(container.getEnvVars());
        env.remove("LSFG_CONFIG");
        env.remove("LSFG_PROCESS");
        env.remove("DISABLE_LSFG");

        if (enabled) {
            String flow = p.getString(K_FLOW, D_FLOW);
            boolean perf = p.getString(K_PERF, D_PERF).equals("1");
            String toml =
                "version = 1\n\n" +
                "[global]\n" +
                "dll = \"" + dllFile(context).getAbsolutePath() + "\"\n" +
                "no_fp16 = false\n\n" +
                "[[game]]\n" +
                "exe = \"" + PROCESS_ID + "\"\n" +
                "multiplier = " + mult + "\n" +
                "flow_scale = " + String.format(Locale.US, "%.2f", Float.parseFloat(flow)) + "\n" +
                "performance_mode = " + perf + "\n" +
                "hdr_mode = false\n" +
                "experimental_present_mode = \"mailbox\"\n";

            File config = new File(container.getRootDir(), CONFIG_REL);
            config.getParentFile().mkdirs();
            FileUtils.writeString(config, toml);

            env.put("LSFG_CONFIG", "/home/" + RootFS.USER + "/" + CONFIG_REL);
            env.put("LSFG_PROCESS", PROCESS_ID);
        }
        else {
            env.put("DISABLE_LSFG", "1");
        }
        container.setEnvVars(env.toString());
    }
}
