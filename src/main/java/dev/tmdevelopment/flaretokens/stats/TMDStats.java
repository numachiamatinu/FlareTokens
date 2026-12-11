package dev.tmdevelopment.flaretokens.stats;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public final class TMDStats {
   private static final String ENDPOINT = "https://tmstudio.dev/t/v1/ping";
   private static final int PROTOCOL = 1;
   private static final long PERIOD_MINUTES = 30L;
   private static final int MAX_CUSTOM = 10;
   private final Plugin plugin;
   private final String pluginId;
   private final Map<String, Supplier<?>> custom = new LinkedHashMap<>();
   private final ScheduledExecutorService scheduler;
   private final String serverUuid;
   private final boolean logErrors;
   private volatile boolean stopped;
   private static final Pattern MC_VERSION = Pattern.compile("^(\\d+\\.\\d+(?:\\.\\d+)?)");

   public TMDStats(Plugin plugin, String pluginId) {
      this(plugin, pluginId, true);
   }

   public TMDStats(Plugin plugin, String pluginId, boolean pluginAllows) {
      if (plugin == null) {
         throw new IllegalArgumentException("plugin");
      } else if (pluginId != null && pluginId.matches("[a-z0-9][a-z0-9-]{1,39}")) {
         this.plugin = plugin;
         this.pluginId = pluginId;
         TMDStats.Settings s = TMDStats.Settings.load(new File(plugin.getDataFolder().getParentFile(), "TMDStats"), plugin);
         this.serverUuid = s.serverUuid;
         this.logErrors = s.logErrors;
         if (s.enabled && pluginAllows) {
            this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
               Thread t = new Thread(r, "TMDStats-" + plugin.getName());
               t.setDaemon(true);
               t.setPriority(1);
               return t;
            });
            long first = TimeUnit.MINUTES.toMillis(3L) + ThreadLocalRandom.current().nextLong(TimeUnit.MINUTES.toMillis(3L));
            this.scheduler.scheduleAtFixedRate(this::sendSafely, first, TimeUnit.MINUTES.toMillis(30L), TimeUnit.MILLISECONDS);
         } else {
            this.scheduler = null;
            this.stopped = true;
         }
      } else {
         throw new IllegalArgumentException("pluginId: lowercase letters, numbers and dashes only (e.g. flarereferrals)");
      }
   }

   public TMDStats addValue(String key, Supplier<?> value) {
      if (key != null && key.matches("[a-z][a-z0-9_]{0,31}") && value != null) {
         synchronized (this.custom) {
            if (this.custom.size() >= 10 && !this.custom.containsKey(key)) {
               throw new IllegalStateException("max 10 values");
            } else {
               this.custom.put(key, value);
               return this;
            }
         }
      } else {
         throw new IllegalArgumentException("key/value");
      }
   }

   public boolean isEnabled() {
      return !this.stopped;
   }

   public void shutdown() {
      this.stopped = true;
      if (this.scheduler != null) {
         this.scheduler.shutdownNow();
      }
   }

   private void sendSafely() {
      if (!this.stopped) {
         try {
            send(this.buildJson());
         } catch (Throwable var2) {
            if (this.logErrors) {
               this.plugin.getLogger().log(Level.WARNING, "[TMDStats] Send failed: " + var2.getMessage());
            }
         }
      }
   }

   String buildJson() {
      StringBuilder sb = new StringBuilder(512);
      sb.append('{');
      field(sb, "protocol", 1);
      field(sb, "plugin", this.pluginId);
      field(sb, "server", this.serverUuid);
      field(sb, "pluginVersion", this.plugin.getDescription().getVersion());
      field(sb, "mcVersion", mcVersion());
      field(sb, "software", Bukkit.getName());
      field(sb, "javaVersion", javaVersion());
      field(sb, "cores", Runtime.getRuntime().availableProcessors());
      field(sb, "players", players());
      field(sb, "onlineMode", Bukkit.getOnlineMode());
      List<String> pairs = new ArrayList<>();
      synchronized (this.custom) {
         for (Entry<String, Supplier<?>> e : this.custom.entrySet()) {
            Object v;
            try {
               v = e.getValue().get();
            } catch (Throwable var9) {
               continue;
            }

            if (v != null) {
               String text = String.valueOf(v);
               if (!text.isEmpty()) {
                  if (text.length() > 64) {
                     text = text.substring(0, 64);
                  }

                  pairs.add(quote(e.getKey()) + ':' + (v instanceof Number ? text : quote(text)));
               }
            }
         }
      }

      sb.append("\"custom\":{").append(String.join(",", pairs)).append('}');
      sb.append('}');
      return sb.toString();
   }

   private static void send(String json) throws IOException {
      byte[] body = json.getBytes(StandardCharsets.UTF_8);
      HttpURLConnection c = (HttpURLConnection)new URL("https://tmstudio.dev/t/v1/ping").openConnection();

      try {
         c.setRequestMethod("POST");
         c.setConnectTimeout(5000);
         c.setReadTimeout(5000);
         c.setDoOutput(true);
         c.setUseCaches(false);
         c.setInstanceFollowRedirects(false);
         c.setRequestProperty("Content-Type", "application/json");
         c.setRequestProperty("User-Agent", "TMDStats/1");
         c.setFixedLengthStreamingMode(body.length);
         OutputStream out = c.getOutputStream();

         try {
            out.write(body);
         } catch (Throwable var15) {
            if (out != null) {
               try {
                  out.close();
               } catch (Throwable var14) {
                  var15.addSuppressed(var14);
               }
            }

            throw var15;
         }

         if (out != null) {
            out.close();
         }

         int code = c.getResponseCode();
         InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();

         try {
            if (in != null) {
               while (in.read() != -1) {
               }
            }
         } catch (Throwable var16) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var13) {
                  var16.addSuppressed(var13);
               }
            }

            throw var16;
         }

         if (in != null) {
            in.close();
         }

         if (code == 404) {
            throw new IOException("unknown plugin or statistics turned off in the panel");
         }

         if (code >= 400) {
            throw new IOException("response " + code);
         }
      } finally {
         c.disconnect();
      }
   }

   private static String mcVersion() {
      String v = Bukkit.getBukkitVersion();
      Matcher m = MC_VERSION.matcher(v);
      if (m.find()) {
         return m.group(1);
      } else {
         int dash = v.indexOf(45);
         return dash > 0 ? v.substring(0, dash) : v;
      }
   }

   private static int javaVersion() {
      String v = System.getProperty("java.version", "0");

      try {
         if (v.startsWith("1.")) {
            return Integer.parseInt(v.substring(2, 3));
         } else {
            int dot = v.indexOf(46);
            return Integer.parseInt(dot > 0 ? v.substring(0, dot) : v.replaceAll("\\D.*", ""));
         }
      } catch (RuntimeException var2) {
         return 0;
      }
   }

   private static int players() {
      try {
         return Bukkit.getOnlinePlayers().size();
      } catch (Throwable var1) {
         return 0;
      }
   }

   private static void field(StringBuilder sb, String key, Object value) {
      sb.append(quote(key)).append(':');
      if (!(value instanceof Number) && !(value instanceof Boolean)) {
         sb.append(quote(String.valueOf(value)));
      } else {
         sb.append(value);
      }

      sb.append(',');
   }

   private static String quote(String s) {
      StringBuilder b = new StringBuilder(s.length() + 2).append('"');

      for (int i = 0; i < s.length(); i++) {
         char ch = s.charAt(i);
         switch (ch) {
            case '\t':
               b.append("\\t");
               break;
            case '\n':
               b.append("\\n");
               break;
            case '\r':
               b.append("\\r");
               break;
            case '"':
               b.append("\\\"");
               break;
            case '\\':
               b.append("\\\\");
               break;
            default:
               if (ch < ' ') {
                  b.append(String.format("\\u%04x", Integer.valueOf(ch)));
               } else {
                  b.append(ch);
               }
         }
      }

      return b.append('"').toString();
   }

   private static final class Settings {
      boolean enabled = true;
      boolean logErrors = false;
      String serverUuid;

      static TMDStats.Settings load(File dir, Plugin plugin) {
         TMDStats.Settings s = new TMDStats.Settings();
         File file = new File(dir, "config.yml");

         try {
            if (!file.exists()) {
               if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
                  throw new IOException("folder not created");
               }

               s.serverUuid = UUID.randomUUID().toString();

               try {
                  Files.write(file.toPath(), template(s.serverUuid).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                  plugin.getLogger()
                     .info(
                        "[TMDStats] This server sends anonymous usage statistics to TMDevelopment (versions and player count, no personal data). Turn them off in plugins/TMDStats/config.yml"
                     );
                  return s;
               } catch (FileAlreadyExistsException var10) {
               }
            }

            for (String raw : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
               String line = raw.trim();
               if (!line.isEmpty() && !line.startsWith("#")) {
                  int colon = line.indexOf(58);
                  if (colon >= 0) {
                     String key = line.substring(0, colon).trim();
                     String val = line.substring(colon + 1).trim().replace("\"", "").replace("'", "");
                     if (key.equals("enabled")) {
                        s.enabled = !val.equalsIgnoreCase("false");
                     } else if (key.equals("log-errors")) {
                        s.logErrors = val.equalsIgnoreCase("true");
                     } else if (key.equals("server-uuid")) {
                        s.serverUuid = val;
                     }
                  }
               }
            }

            if (s.serverUuid == null || !s.serverUuid.matches("[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")) {
               s.serverUuid = UUID.randomUUID().toString();
               Files.write(file.toPath(), template(s.serverUuid, s.enabled, s.logErrors).getBytes(StandardCharsets.UTF_8));
            }
         } catch (IOException var11) {
            s.enabled = false;
            s.serverUuid = UUID.randomUUID().toString();
         }

         return s;
      }

      static String template(String uuid) {
         return template(uuid, true, false);
      }

      static String template(String uuid, boolean enabled, boolean logErrors) {
         return "# TMDStats - anonymous usage statistics for TMDevelopment plugins\n#\n# Every 30 minutes the TMDevelopment plugins on this server send: plugin id and version,\n# Minecraft version, server software, Java version, CPU cores, online player COUNT,\n# online/offline mode and the random id below. No player names, no IP addresses\n# (they are never stored), no chat or world data. It helps us see which versions to support.\n#\n# Set enabled to false to turn it off for ALL TMDevelopment plugins on this server.\n# Restart the server after changing this file.\n\nenabled: "
            + enabled
            + "\n\n# Random id of this server (not linked to you). Delete the line to get a new one.\nserver-uuid: "
            + uuid
            + "\n\n# Write errors in the console when sending fails (useful only for debugging).\nlog-errors: "
            + logErrors
            + "\n";
      }
   }
}
