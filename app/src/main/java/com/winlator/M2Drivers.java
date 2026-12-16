package com.winlator;

import android.content.Context;
import android.net.Uri;

import com.winlator.core.FileUtils;
import com.winlator.core.GeneralComponents;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Drivers de GPU personalizados (formato AdrenoTools: .zip com meta.json + libvulkan_*.so).
 * Eles rodam pelo Vortek, que ja carrega drivers AdrenoTools no Winlator 11.
 * Ficam em files/installed_components/adrenotools_driver/<nome>/ dentro do app.
 */
public final class M2Drivers {
    /** Fontes: nome, repositorio no GitHub, descricao. */
    public static final String[][] SOURCES = {
        {"Banners Turnip", "The412Banner/Banners-Turnip", "Builds da comunidade, atualizadas com frequência. Adreno 6xx a 8xx"},
        {"StevenMXZ Turnip", "StevenMXZ/freedreno_turnip-CI", "Acompanha o Mesa mais recente. Bom para Adreno 7xx e 8xx"},
        {"Purple Turnip", "MrPurple666/purple-turnip", "Focado em estabilidade e compatibilidade"},
        {"K11MCH1 AdrenoTools", "K11MCH1/AdrenoToolsDrivers", "Coleção de drivers, inclusive para aparelhos mais antigos"},
        {"whitebelyash Turnip", "whitebelyash/freedreno_turnip-CI", "Várias versões de Turnip para escolher"},
    };

    private static final long MAX_DRIVER_SIZE = 256L * 1024 * 1024;

    /** Um arquivo de driver disponivel para baixar. */
    public static final class Asset {
        public final String release, name, url;
        public final long size;
        Asset(String release, String name, String url, long size) {
            this.release = release; this.name = name; this.url = url; this.size = size;
        }
        public String sizeText() {
            return size >= 1024 * 1024 ? String.format(Locale.US, "%.1f MB", size / (1024f * 1024f)) : (size / 1024) + " KB";
        }
    }

    /** Progresso do download: 0..100, ou -1 quando o tamanho e desconhecido. */
    public interface Progress { void update(int percent); }

    private M2Drivers() {}

    public static File dir(Context context) {
        return GeneralComponents.getComponentDir(GeneralComponents.Type.ADRENOTOOLS_DRIVER, context);
    }

    /** Nomes dos drivers instalados (o mesmo nome que o Vortek usa em "adrenotoolsDriver"). */
    public static ArrayList<String> installed(Context context) {
        ArrayList<String> list = new ArrayList<>();
        File[] files = dir(context).listFiles();
        if (files != null) for (File f : files) if (f.isDirectory()) list.add(f.getName());
        Collections.sort(list, String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    /** Tamanho ocupado por um driver instalado, para mostrar na tela. */
    public static long installedSize(Context context, String name) {
        return folderSize(new File(dir(context), name));
    }

    private static long folderSize(File f) {
        if (f.isFile()) return f.length();
        long total = 0;
        File[] files = f.listFiles();
        if (files != null) for (File c : files) total += folderSize(c);
        return total;
    }

    public static void remove(Context context, String name) {
        FileUtils.delete(new File(dir(context), name));
    }

    /** Lista os .zip/.adpkg das ultimas releases de um repositorio (chamar fora da UI thread). */
    public static ArrayList<Asset> fetchAssets(String repo) throws IOException {
        String json = httpGetString("https://api.github.com/repos/" + repo + "/releases?per_page=12");
        ArrayList<Asset> result = new ArrayList<>();
        try {
            JSONArray releases = new JSONArray(json);
            for (int i = 0; i < releases.length(); i++) {
                JSONObject rel = releases.getJSONObject(i);
                String relName = rel.optString("name", "");
                if (relName.isEmpty()) relName = rel.optString("tag_name", "");
                JSONArray assets = rel.optJSONArray("assets");
                if (assets == null) continue;
                for (int j = 0; j < assets.length(); j++) {
                    JSONObject a = assets.getJSONObject(j);
                    String name = a.optString("name", "");
                    String lower = name.toLowerCase(Locale.ENGLISH);
                    if (!lower.endsWith(".zip") && !lower.endsWith(".adpkg")) continue;
                    // builds para Linux de desktop (glibc/Wayland/X11) nao sao AdrenoTools: nao servem no Android
                    if (lower.contains("linux") || lower.contains("wayland") || lower.contains("x11")) continue;
                    result.add(new Asset(relName, name, a.optString("browser_download_url", ""), a.optLong("size", 0)));
                }
            }
        }
        catch (Exception e) {
            throw new IOException("resposta inesperada do GitHub");
        }
        return result;
    }

    /** Baixa e instala um driver. Retorna o nome instalado. */
    public static String download(Context context, Asset asset, Progress progress) throws IOException {
        File tmp = new File(context.getCacheDir(), "driver_download.zip");
        FileUtils.delete(tmp);
        HttpURLConnection conn = open(asset.url);
        long total = conn.getContentLengthLong();
        if (total <= 0) total = asset.size;
        try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
            copy(in, out, total, progress);
        }
        finally {
            conn.disconnect();
        }
        try {
            return installZip(context, tmp);
        }
        finally {
            FileUtils.delete(tmp);
        }
    }

    /** Instala um .zip escolhido pelo jogador. */
    public static String importZip(Context context, Uri uri) throws IOException {
        File tmp = new File(context.getCacheDir(), "driver_import.zip");
        FileUtils.delete(tmp);
        try (InputStream in = context.getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(tmp)) {
            if (in == null) throw new IOException("não consegui abrir o arquivo");
            copy(in, out, 0, null);
        }
        try {
            return installZip(context, tmp);
        }
        finally {
            FileUtils.delete(tmp);
        }
    }

    /**
     * Confere o meta.json do AdrenoTools e extrai para installed_components/adrenotools_driver/<nome>.
     * Aceita zips em que os arquivos estao dentro de uma subpasta (a subpasta e removida).
     */
    private static String installZip(Context context, File zip) throws IOException {
        String prefix = null, manifest = null;
        try (ZipFile zf = new ZipFile(zip)) {
            java.util.Enumeration<? extends ZipEntry> entries = zf.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                String n = e.getName().replace('\\', '/');
                if (e.isDirectory() || !n.toLowerCase(Locale.ENGLISH).endsWith(".json")) continue;
                int slash = n.lastIndexOf('/');
                String p = slash == -1 ? "" : n.substring(0, slash + 1);
                if (prefix != null && p.length() >= prefix.length()) continue; // prefere o json mais raso
                try (InputStream in = zf.getInputStream(e)) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    copy(in, out, 0, null);
                    String text = out.toString("UTF-8");
                    if (text.contains("libraryName")) {
                        prefix = p;
                        manifest = text;
                    }
                }
            }
        }
        catch (IOException e) {
            throw new IOException("o arquivo baixado não é um zip válido");
        }
        if (manifest == null) throw new IOException("esse arquivo não é um driver AdrenoTools (falta o meta.json)");

        String name, library;
        try {
            JSONObject json = new JSONObject(manifest);
            library = json.optString("libraryName", "");
            name = json.optString("name", library);
        }
        catch (Exception e) {
            throw new IOException("meta.json inválido");
        }
        if (library.isEmpty() || !library.endsWith(".so") || library.contains("/")) throw new IOException("o driver não informa a biblioteca .so");

        name = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (name.isEmpty() || name.equalsIgnoreCase("System")) name = library.replace(".so", "");

        File target = new File(dir(context), name);
        if (target.isDirectory()) FileUtils.delete(target);
        target.mkdirs();
        if (!safeExtract(zip, prefix, target) || !new File(target, library).isFile()) {
            FileUtils.delete(target);
            throw new IOException("falha ao extrair o driver");
        }
        return name;
    }

    /** Extrai so o que esta dentro de "prefix", sem permitir "../" nem links (o zip vem da internet). */
    private static boolean safeExtract(File zip, String prefix, File target) {
        try (java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new FileInputStream(zip))) {
            String root = target.getCanonicalPath() + File.separator;
            ZipEntry e;
            byte[] buf = new byte[128 * 1024];
            long total = 0;
            while ((e = in.getNextEntry()) != null) {
                String n = e.getName().replace('\\', '/');
                if (!n.startsWith(prefix)) continue;
                n = n.substring(prefix.length());
                if (n.isEmpty()) continue;
                File f = new File(target, n);
                if (!f.getCanonicalPath().startsWith(root)) return false;
                if (e.isDirectory()) {
                    f.mkdirs();
                    continue;
                }
                f.getParentFile().mkdirs();
                try (OutputStream out = new FileOutputStream(f)) {
                    int r;
                    while ((r = in.read(buf)) != -1) {
                        total += r;
                        if (total > MAX_DRIVER_SIZE * 2) return false;
                        out.write(buf, 0, r);
                    }
                }
                FileUtils.chmod(f, 0771);
            }
            return true;
        }
        catch (IOException ex) {
            return false;
        }
    }

    // ------------------------------------------------------------------ http

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection)new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(30000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "Mercenarios2-Port");
        conn.setRequestProperty("Accept", "application/vnd.github+json, */*");
        int code;
        try {
            code = conn.getResponseCode();
        }
        catch (IOException e) {
            throw new IOException("sem conexão com a internet");
        }
        if (code == 403 || code == 429) throw new IOException("o GitHub limitou as consultas; espere alguns minutos e tente de novo");
        if (code == 404) throw new IOException("repositório não encontrado");
        if (code != 200) throw new IOException("erro " + code + " ao acessar o GitHub");
        return conn;
    }

    private static String httpGetString(String url) throws IOException {
        HttpURLConnection conn = open(url);
        try (InputStream in = conn.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            copy(in, out, 0, null);
            return out.toString("UTF-8");
        }
        finally {
            conn.disconnect();
        }
    }

    private static void copy(InputStream in, OutputStream out, long expected, Progress progress) throws IOException {
        byte[] buf = new byte[128 * 1024];
        long total = 0;
        int last = -2, r;
        while ((r = in.read(buf)) != -1) {
            total += r;
            if (total > MAX_DRIVER_SIZE) throw new IOException("arquivo grande demais");
            out.write(buf, 0, r);
            if (progress != null) {
                int pct = expected > 0 ? (int)Math.min(100, total * 100 / expected) : -1;
                if (pct != last) {
                    progress.update(pct);
                    last = pct;
                }
            }
        }
    }
}
