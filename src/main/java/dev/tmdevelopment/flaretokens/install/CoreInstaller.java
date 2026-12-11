package dev.tmdevelopment.flaretokens.install;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

/**
 * FlareCore from the settings menu: asks the TMDevelopment site which version is the newest, downloads that jar,
 * checks it and starts it. Only an admin click starts a download; nothing is ever downloaded by itself.
 *
 * Checks before the file is used: https and our own site only (redirects too), size at most 50 MB, the SHA-256 the
 * site gave, plugin.yml named FlareCore with its main class inside the jar. The file is written next to its final
 * place and moved there only after every check passed.
 */
public final class CoreInstaller {

    public static final String NAME = "FlareCore";
    /** Where the newest version is asked and downloaded from. Fixed: nothing can point it elsewhere. */
    private static final String SITE = "https://tmstudio.dev";
    private static final long MAX_BYTES = 50L * 1024 * 1024;
    private static final long ASK_EVERY_MS = 60L * 60 * 1000;
    private static final Pattern FIELD = Pattern.compile("\"(version|download|sha256|size)\"\\s*:\\s*(?:\"([^\"\\\\]{0,300})\"|(\\d{1,12}))");
    private static final Pattern YAML_NAME = Pattern.compile("^name\\s*:\\s*['\"]?([^'\"#\\s]+)", Pattern.MULTILINE);
    private static final Pattern YAML_MAIN = Pattern.compile("^main\\s*:\\s*['\"]?([A-Za-z0-9_.$]+)", Pattern.MULTILINE);

    /** What the site said last time. */
    public static final class Latest {
        public final String version;
        final String download;
        final String sha256;
        final long size;

        Latest(String version, String download, String sha256, long size) {
            this.version = version;
            this.download = download;
            this.sha256 = sha256;
            this.size = size;
        }
    }

    /** How an install ended. */
    public enum Result { STARTED, RESTART, NOT_AVAILABLE, FAILED, BUSY }

    private static volatile Latest latest;
    private static volatile long asked;
    private static volatile boolean asking;
    private static volatile boolean working;
    /** A new jar is in place and waits for the restart: nothing more to offer until then. */
    private static volatile String waiting;

    private CoreInstaller() {
    }

    /** Newest version known from the site, or null (not asked yet, or the site has none to give). Never blocks. */
    public static Latest latest() {
        return latest;
    }

    /** Version that was downloaded and waits for a restart, or null. */
    public static String waiting() {
        return waiting;
    }

    /** Asks the site again when the last answer is older than an hour. Runs off the main thread. */
    public static void refresh(FlareTokens plugin) {
        long now = System.currentTimeMillis();
        if (asking || now - asked < ASK_EVERY_MS) return;
        asking = true;
        asked = now;
        Sched.async(() -> {
            try {
                latest = ask(plugin, SITE);
            } catch (Throwable t) {
                // the site did not answer: keep what was known
            } finally {
                asking = false;
            }
        });
    }

    /** true when the installed FlareCore is older than the one on the site. */
    public static boolean updateAvailable() {
        Latest l = latest;
        Plugin core = Bukkit.getPluginManager().getPlugin(NAME);
        if (l == null || core == null || waiting != null) return false;
        return compare(l.version, core.getDescription().getVersion()) > 0;
    }

    /**
     * Downloads the newest FlareCore and starts it (or leaves it for the next restart when one is already running).
     * done gets the result and the version, on the main thread.
     */
    public static void install(FlareTokens plugin, BiConsumer<Result, String> done) {
        install(plugin, SITE, done);
    }

    /** The same with the site given: only this class and its tests reach it. */
    static void install(FlareTokens plugin, String site, BiConsumer<Result, String> done) {
        if (working) {
            done.accept(Result.BUSY, "");
            return;
        }
        working = true;
        Sched.async(() -> {
            Result result = Result.FAILED;
            String version = "";
            File ready = null;
            boolean running = false;
            try {
                Latest l = ask(plugin, site);
                latest = l;
                asked = System.currentTimeMillis();
                if (l == null) {
                    result = Result.NOT_AVAILABLE;
                } else {
                    version = l.version;
                    File plugins = plugin.getDataFolder().getParentFile();
                    File tmp = new File(plugins, NAME + ".jar.download");
                    fetch(plugin, site, l, tmp);
                    Plugin now = Bukkit.getPluginManager().getPlugin(NAME);
                    running = now != null;
                    File target;
                    if (running) {
                        // a running jar is never replaced: the server swaps it in from the update folder at the next start
                        File current = jarOf(now);
                        File update = Bukkit.getUpdateFolderFile();
                        if (update == null) update = new File(plugins, "update");
                        if (!update.isDirectory() && !update.mkdirs()) throw new IllegalStateException("could not create " + update.getName());
                        target = new File(update, current != null ? current.getName() : NAME + ".jar");
                    } else {
                        File old = find(plugins);
                        target = old != null ? old : new File(plugins, NAME + ".jar");
                    }
                    Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    ready = target;
                    result = Result.RESTART;
                }
            } catch (Throwable t) {
                plugin.getLogger().warning("FlareCore could not be downloaded (" + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ": " + t.getMessage()) + "). Nothing was changed.");
                try {
                    Files.deleteIfExists(new File(plugin.getDataFolder().getParentFile(), NAME + ".jar.download").toPath());
                } catch (Throwable ignored) {
                    // nothing to clean
                }
            }
            Result r = result;
            String v = version;
            File jar = ready;
            boolean wasRunning = running;
            Sched.globalNext(() -> {
                Result end = r;
                try {
                    if (r == Result.RESTART && jar != null) {
                        if (!wasRunning && Bukkit.getPluginManager().getPlugin(NAME) == null && start(plugin, jar)) {
                            end = Result.STARTED;
                        } else {
                            waiting = v;
                        }
                    }
                } finally {
                    working = false;
                }
                done.accept(end, v);
            });
        });
    }

    // ---------------------------------------------------------------- the site

    private static boolean allowed(String url, String site) {
        return url != null && url.startsWith(site + "/");
    }

    private static HttpURLConnection open(FlareTokens plugin, String site, String url) throws Exception {
        String current = url;
        for (int i = 0; i < 4; i++) {
            if (!allowed(current, site)) throw new IllegalStateException("address not allowed");
            HttpURLConnection con = (HttpURLConnection) new URL(current).openConnection();
            con.setInstanceFollowRedirects(false);
            con.setConnectTimeout(10000);
            con.setReadTimeout(30000);
            con.setRequestProperty("User-Agent", "TMDevelopment/FlareTokens/" + plugin.getDescription().getVersion());
            int code = con.getResponseCode();
            String to = con.getHeaderField("Location");
            if (code < 300 || code >= 400 || to == null) return con;
            current = new URL(new URL(current), to).toString();
            con.disconnect();
        }
        throw new IllegalStateException("too many redirects");
    }

    /** The newest release on the site, or null when the site offers no direct download. */
    private static Latest ask(FlareTokens plugin, String site) throws Exception {
        HttpURLConnection con = open(plugin, site, site + "/v/" + NAME.toLowerCase(Locale.ROOT));
        try {
            if (con.getResponseCode() != 200) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = con.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > 16384) throw new IllegalStateException("answer too long");
                }
            }
            String body = new String(out.toByteArray(), StandardCharsets.UTF_8);
            String version = null, download = null, sha = null;
            long size = 0;
            Matcher m = FIELD.matcher(body);
            while (m.find()) {
                String k = m.group(1);
                if (k.equals("version")) version = m.group(2);
                else if (k.equals("download")) download = m.group(2);
                else if (k.equals("sha256")) sha = m.group(2);
                else if (k.equals("size") && m.group(3) != null) size = Long.parseLong(m.group(3));
            }
            if (version == null || !version.matches("[0-9A-Za-z.+-]{1,40}")) return null;
            if (download == null || sha == null || !sha.matches("[0-9a-fA-F]{64}") || !allowed(download, site)) return null;
            if (size > MAX_BYTES) return null;
            return new Latest(version, download, sha.toLowerCase(Locale.ROOT), size);
        } finally {
            con.disconnect();
        }
    }

    /** Downloads into tmp and checks everything; throws when anything is off (tmp is deleted then). */
    private static void fetch(FlareTokens plugin, String site, Latest l, File tmp) throws Exception {
        HttpURLConnection con = open(plugin, site, l.download);
        try {
            if (con.getResponseCode() != 200) throw new IllegalStateException("the site answered " + con.getResponseCode());
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (InputStream in = con.getInputStream(); OutputStream out = Files.newOutputStream(tmp.toPath())) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) throw new IllegalStateException("file too large");
                    md.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            StringBuilder hex = new StringBuilder();
            for (byte b : md.digest()) hex.append(String.format("%02x", b));
            if (!hex.toString().equals(l.sha256)) throw new IllegalStateException("the file does not match its SHA-256");
            if (l.size > 0 && total != l.size) throw new IllegalStateException("the file has the wrong size");
            if (!isCore(tmp)) throw new IllegalStateException("the file is not a FlareCore jar");
        } catch (Exception e) {
            Files.deleteIfExists(tmp.toPath());
            throw e;
        } finally {
            con.disconnect();
        }
    }

    // ---------------------------------------------------------------- the jar

    /** plugin.yml says FlareCore and its main class is in the jar. */
    private static boolean isCore(File jar) {
        try (ZipFile zip = new ZipFile(jar)) {
            ZipEntry e = zip.getEntry("plugin.yml");
            if (e == null || e.getSize() > 65536) return false;
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(zip.getInputStream(e), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            Matcher name = YAML_NAME.matcher(sb);
            Matcher main = YAML_MAIN.matcher(sb);
            if (!name.find() || !NAME.equals(name.group(1)) || !main.find()) return false;
            return zip.getEntry(main.group(1).replace('.', '/') + ".class") != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /** A FlareCore jar already in the plugins folder (not loaded), or null. */
    private static File find(File plugins) {
        File[] files = plugins.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".jar"));
        if (files == null) return null;
        for (File f : files) if (f.getName().toLowerCase(Locale.ROOT).startsWith("flarecore") && isCore(f)) return f;
        return null;
    }

    private static File jarOf(Plugin p) {
        try {
            return new File(p.getClass().getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean start(FlareTokens plugin, File jar) {
        try {
            Plugin p = Bukkit.getPluginManager().loadPlugin(jar);
            if (p == null) return false;
            boolean paperLoads;
            try {
                Class.forName("io.papermc.paper.plugin.bootstrap.PluginBootstrap");
                paperLoads = true;
            } catch (Throwable t) {
                paperLoads = false;
            }
            if (!paperLoads) p.onLoad();
            Bukkit.getPluginManager().enablePlugin(p);
            return p.isEnabled();
        } catch (Throwable t) {
            plugin.getLogger().warning("FlareCore was downloaded but could not be started now (" + t.getMessage() + "). It will be active after the next restart.");
            return false;
        }
    }

    /** Compares 1.0.10 with 1.0.9 the way people read them. */
    static int compare(String a, String b) {
        String[] x = a.split("[.+-]"), y = b.split("[.+-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0", q = i < y.length ? y[i] : "0";
            boolean pn = p.matches("\\d{1,9}"), qn = q.matches("\\d{1,9}");
            int c = pn && qn ? Integer.compare(Integer.parseInt(p), Integer.parseInt(q)) : p.compareTo(q);
            if (c != 0) return c;
        }
        return 0;
    }
}
