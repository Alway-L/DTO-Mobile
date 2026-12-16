package com.winlator;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;

import androidx.core.content.FileProvider;
import androidx.preference.PreferenceManager;

import com.winlator.container.Container;
import com.winlator.core.Callback;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Log de diagnostico do jogo: grava a saida do Wine, Box64 e DXVK em
 * Download/DTO_Mobile_log.txt (substituido a cada vez que o jogo abre).
 */
public final class M2Log implements Callback<String> {
    public static final String K_LOG = "m2_debug_log", D_LOG = "1";
    public static final String FILE_NAME = "DTO_Mobile_log.txt";

    private BufferedWriter writer;

    private M2Log(Context context) {
        try {
            writer = new BufferedWriter(new FileWriter(file(), false));
            SharedPreferences p = PreferenceManager.getDefaultSharedPreferences(context);
            writer.write("=== DTO Mobile – log de diagnóstico ===\n");
            writer.write("Data: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "\n");
            writer.write("Aparelho: " + Build.MANUFACTURER + " " + Build.MODEL + " · Android " + Build.VERSION.RELEASE +
                " · SoC " + (Build.VERSION.SDK_INT >= 31 ? Build.SOC_MODEL : Build.HARDWARE) + "\n");
            writer.write("Configuração: " + M2SettingsActivity.summary(p) + "\n");
            writer.write("Driver: " + p.getString(M2SettingsActivity.K_GPU, M2SettingsActivity.D_GPU) +
                " · DirectX: " + p.getString(M2SettingsActivity.K_DX, M2SettingsActivity.D_DX) +
                " · Box64: " + p.getString(M2SettingsActivity.K_BOX64, M2SettingsActivity.D_BOX64) + "\n");
            // controles fisicos conectados e se tem mapeamento proprio
            StringBuilder pads = new StringBuilder();
            for (int id : android.view.InputDevice.getDeviceIds()) {
                android.view.InputDevice d = android.view.InputDevice.getDevice(id);
                if (!com.winlator.inputcontrols.ExternalController.isGameController(d)) continue;
                pads.append("\n  - ").append(d.getName()).append(" (VID ").append(Integer.toHexString(d.getVendorId()))
                    .append(" PID ").append(Integer.toHexString(d.getProductId())).append(")");
                java.util.Map<String, String> map = M2PadMap.hasMap(context, d.getDescriptor()) ? M2PadMap.get(d.getDescriptor()) : null;
                pads.append(map == null ? " · mapeamento padrão" : " · mapeamento: " + map);
                StringBuilder axes = new StringBuilder();
                for (android.view.InputDevice.MotionRange r : d.getMotionRanges()) {
                    axes.append(android.view.MotionEvent.axisToString(r.getAxis()).replace("AXIS_", "")).append(' ');
                }
                pads.append("\n    eixos: ").append(axes.toString().trim());
            }
            writer.write("Controles: " + (pads.length() == 0 ? "nenhum conectado" : pads.toString()) + "\n");
            writer.write("==============================================\n\n");
            writer.flush();
            current = this;
        }
        catch (IOException e) {
            writer = null;
        }
    }

    private static M2Log current;

    /** Anota uma linha do app no log (ex.: controles), se o log estiver ligado. */
    public static void note(String line) {
        M2Log log = current;
        if (log == null || log.writer == null) return;
        synchronized (log) {
            try {
                log.writer.write(line + "\n");
                log.writer.flush();
            }
            catch (IOException ignored) {}
        }
    }

    public static File file() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FILE_NAME);
    }

    public static boolean isEnabled(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getString(K_LOG, D_LOG).equals("1");
    }

    /** Chamado pelo XServerDisplayActivity antes de iniciar o Wine. */
    public static M2Log startIfEnabled(Context context) {
        return isEnabled(context) ? new M2Log(context) : null;
    }

    @Override
    public synchronized void call(String line) {
        if (writer == null) return;
        try {
            writer.write(line);
            writer.write('\n');
            writer.flush(); // grava na hora: se o jogo fechar, a ultima linha nao se perde
        }
        catch (IOException e) {
            writer = null;
        }
    }

    /**
     * Ajusta as variaveis de ambiente do container: com o log ligado, o Wine mostra erros,
     * o DXVK mostra informacoes e o Box64 avisa sobre falhas de memoria (SEGV).
     */
    public static void applyTo(Context context, Container container) {
        boolean on = isEnabled(context);
        EnvVars env = new EnvVars(container.getEnvVars());
        for (String k : new String[]{"WINEDEBUG", "DXVK_LOG_LEVEL", "BOX64_SHOWSEGV", "BOX64_LOG"}) env.remove(k);
        if (on) {
            env.put("WINEDEBUG", "fixme-all,err+all,warn+module,+loaddll");
            env.put("DXVK_LOG_LEVEL", "info");
            env.put("BOX64_SHOWSEGV", "1");
        }
        container.setEnvVars(env.toString());
        // o Winlator so le a saida dos processos quando o log do Box64 esta ativo
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt("box64_logs", on ? 1 : 0).apply();
    }

    /** Abre o "compartilhar" do Android com o ultimo log (WhatsApp, Drive, e-mail…). */
    public static boolean share(Activity activity) {
        File src = file();
        if (!src.isFile() || src.length() == 0) return false;
        File dir = new File(activity.getFilesDir(), "share");
        dir.mkdirs();
        File copy = new File(dir, FILE_NAME);
        if (!FileUtils.copy(src, copy)) return false;
        appendLauncherLog(activity, copy);
        Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".FileProvider", copy);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_SUBJECT, "Log do DTO Mobile");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        activity.startActivity(Intent.createChooser(intent, "Enviar log"));
        return true;
    }

    /** Junta o launcher.log do Digital Tales (fica dentro do Wine) no final do log enviado. */
    private static void appendLauncherLog(Context context, File target) {
        try {
            int id = PreferenceManager.getDefaultSharedPreferences(context).getInt("m2_container_id", 0);
            Container c = new com.winlator.container.ContainerManager(context).getContainerById(id);
            if (c == null) return;
            File[] candidates = {
                new File(c.getUserDir(), "AppData/Local/DigitalTales/launcher.log"),
                new File(c.getRootDir(), ".wine/drive_c/Games/DigitalTales/launcher.log")};
            try (BufferedWriter w = new BufferedWriter(new FileWriter(target, true))) {
                for (File f : candidates) {
                    if (!f.isFile()) continue;
                    w.write("\n\n===== " + f.getName() + " (" + f.getParentFile().getName() + ") =====\n");
                    String text = FileUtils.readString(f);
                    if (text.length() > 200000) text = text.substring(text.length() - 200000);
                    w.write(text);
                }
            }
        }
        catch (Exception ignored) {}
    }
}
