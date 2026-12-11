package dev.tmdevelopment.flaretokens.install;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

public final class DependencyInstaller {
   private static final Pattern MODRINTH_URL = Pattern.compile("\"url\"\\s*:\\s*\"(https://cdn\\.modrinth\\.com/[^\"]+?\\.jar)\"");
   private static final Pattern GITHUB_ASSET = Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]+?\\.jar)\"");
   private static final Pattern YAML_NAME = Pattern.compile("^name\\s*:\\s*['\"]?([^'\"#\\s]+)", 8);
   private final FlareTokens plugin;

   public DependencyInstaller(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public void run(Consumer<String> onLoaded) {
      ConfigurationSection sec = this.plugin.getConfig().getConfigurationSection("auto-install");
      if (sec != null && sec.getBoolean("enabled", true)) {
         ConfigurationSection plugins = sec.getConfigurationSection("plugins");
         if (plugins != null) {
            for (String name : plugins.getKeys(false)) {
               ConfigurationSection p = plugins.getConfigurationSection(name);
               if (p != null && p.getBoolean("enabled", true) && Bukkit.getPluginManager().getPlugin(name) == null) {
                  File existing = this.findJar(name);
                  if (existing != null) {
                     this.plugin
                        .getLogger()
                        .warning(name + " jar found (" + existing.getName() + ") but the plugin is not loaded. Check the console for its errors.");
                  } else {
                     List<String> sources = p.getStringList("sources");
                     if (!sources.isEmpty()) {
                        this.plugin.getLogger().info(name + " is missing, downloading it automatically...");
                        Sched.async(
                           () -> {
                              File jar = this.download(name, sources);
                              if (jar == null) {
                                 this.plugin
                                    .getLogger()
                                    .warning("Could not download " + name + ". Install it manually or disable it in config.yml > auto-install.");
                              } else {
                                 Sched.globalNext(() -> this.load(name, jar, onLoaded));
                              }
                           }
                        );
                     }
                  }
               }
            }
         }
      }
   }

   private File download(String name, List<String> sources) {
      File pluginsDir = this.plugin.getDataFolder().getParentFile();

      for (String source : sources) {
         int idx = source.indexOf(58);
         if (idx > 0) {
            String type = source.substring(0, idx).trim().toLowerCase(Locale.ROOT);
            String value = source.substring(idx + 1).trim();

            try {
               String url;
               if (type.equals("modrinth")) {
                  url = this.modrinthUrl(value);
               } else if (type.equals("hangar")) {
                  url = this.hangarUrl(value);
               } else if (type.equals("github")) {
                  url = this.githubUrl(value);
               } else if (type.equals("url")) {
                  url = value;
               } else {
                  url = null;
               }

               if (url != null) {
                  File tmp = new File(pluginsDir, name + ".jar.download");
                  HttpURLConnection con = this.open(url);
                  int code = con.getResponseCode();
                  if (code != 200) {
                     con.disconnect();
                     this.plugin.getLogger().info(name + ": " + type + " answered " + code + ", trying next source.");
                  } else {
                     InputStream in = con.getInputStream();

                     try {
                        Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                     } catch (Throwable var17) {
                        if (in != null) {
                           try {
                              in.close();
                           } catch (Throwable var16) {
                              var17.addSuppressed(var16);
                           }
                        }

                        throw var17;
                     }

                     if (in != null) {
                        in.close();
                     }

                     String realName = this.pluginName(tmp);
                     if (realName != null && realName.equalsIgnoreCase(name)) {
                        File jar = new File(pluginsDir, name + ".jar");
                        Files.move(tmp.toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
                        this.plugin.getLogger().info("Downloaded " + name + " from " + type + ".");
                        return jar;
                     }

                     Files.deleteIfExists(tmp.toPath());
                     this.plugin.getLogger().info(name + ": file from " + type + " is not a valid " + name + " jar, trying next source.");
                  }
               }
            } catch (Exception var18) {
               this.plugin
                  .getLogger()
                  .info(
                     name
                        + ": "
                        + type
                        + " failed ("
                        + var18.getClass().getSimpleName()
                        + (var18.getMessage() == null ? "" : ": " + var18.getMessage())
                        + "), trying next source."
                  );
            }
         }
      }

      return null;
   }

   private HttpURLConnection open(String url) throws Exception {
      String current = url;

      for (int i = 0; i < 6; i++) {
         HttpURLConnection con = (HttpURLConnection)new URL(current).openConnection();
         con.setInstanceFollowRedirects(false);
         con.setConnectTimeout(15000);
         con.setReadTimeout(60000);
         con.setRequestProperty("User-Agent", "TMDevelopment/FlareTokens/" + this.plugin.getDescription().getVersion());
         int code = con.getResponseCode();
         if (code < 300 || code >= 400 || con.getHeaderField("Location") == null) {
            return con;
         }

         current = new URL(new URL(current), con.getHeaderField("Location")).toString();
         con.disconnect();
      }

      throw new IllegalStateException("too many redirects");
   }

   private String get(String url) throws Exception {
      HttpURLConnection con = this.open(url);
      if (con.getResponseCode() != 200) {
         con.disconnect();
         return null;
      } else {
         InputStream in = con.getInputStream();

         String var7;
         try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];

            int n;
            while ((n = in.read(buf)) > 0) {
               out.write(buf, 0, n);
            }

            var7 = new String(out.toByteArray(), StandardCharsets.UTF_8);
         } catch (Throwable var9) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var8) {
                  var9.addSuppressed(var8);
               }
            }

            throw var9;
         }

         if (in != null) {
            in.close();
         }

         return var7;
      }
   }

   private String modrinthUrl(String slug) throws Exception {
      String loaders = URLEncoder.encode("[\"paper\",\"spigot\",\"bukkit\"]", "UTF-8");
      String body = this.get("https://api.modrinth.com/v2/project/" + slug + "/version?loaders=" + loaders);
      if (body == null) {
         return null;
      } else {
         Matcher m = MODRINTH_URL.matcher(body);
         return m.find() ? m.group(1) : null;
      }
   }

   private String hangarUrl(String slug) throws Exception {
      String version = this.get("https://hangar.papermc.io/api/v1/projects/" + slug + "/latestrelease");
      return version != null && !version.trim().isEmpty()
         ? "https://hangar.papermc.io/api/v1/projects/"
            + slug
            + "/versions/"
            + URLEncoder.encode(version.trim(), "UTF-8").replace("+", "%20")
            + "/PAPER/download"
         : null;
   }

   private String githubUrl(String repo) throws Exception {
      String body = this.get("https://api.github.com/repos/" + repo + "/releases/latest");
      if (body == null) {
         return null;
      } else {
         Matcher m = GITHUB_ASSET.matcher(body);
         return m.find() ? m.group(1) : null;
      }
   }

   private String pluginName(File jar) {
      try {
         ZipFile zip = new ZipFile(jar);

         Object var13;
         label63: {
            String line;
            try {
               ZipEntry e = zip.getEntry("plugin.yml");
               if (e == null) {
                  e = zip.getEntry("paper-plugin.yml");
               }

               if (e == null) {
                  var13 = null;
                  break label63;
               }

               StringBuilder sb = new StringBuilder();
               BufferedReader r = new BufferedReader(new InputStreamReader(zip.getInputStream(e), StandardCharsets.UTF_8));

               try {
                  while ((line = r.readLine()) != null) {
                     sb.append(line).append('\n');
                  }
               } catch (Throwable var10) {
                  try {
                     r.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }

                  throw var10;
               }

               r.close();
               Matcher m = YAML_NAME.matcher(sb);
               line = m.find() ? m.group(1) : null;
            } catch (Throwable var11) {
               try {
                  zip.close();
               } catch (Throwable var8) {
                  var11.addSuppressed(var8);
               }

               throw var11;
            }

            zip.close();
            return line;
         }

         zip.close();
         return (String)var13;
      } catch (Exception var12) {
         return null;
      }
   }

   private File findJar(String name) {
      File dir = this.plugin.getDataFolder().getParentFile();
      File[] files = dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".jar"));
      if (files == null) {
         return null;
      } else {
         List<File> candidates = new ArrayList<>();

         for (File f : files) {
            if (f.getName().toLowerCase(Locale.ROOT).startsWith(name.toLowerCase(Locale.ROOT))) {
               candidates.add(f);
            }
         }

         for (File fx : candidates) {
            String n = this.pluginName(fx);
            if (n != null && n.equalsIgnoreCase(name)) {
               return fx;
            }
         }

         return null;
      }
   }

   private static boolean paperLoadsPlugins() {
      try {
         Class.forName("io.papermc.paper.plugin.bootstrap.PluginBootstrap");
         return true;
      } catch (Throwable var1) {
         return false;
      }
   }

   private void load(String name, File jar, Consumer<String> onLoaded) {
      if (Bukkit.getPluginManager().getPlugin(name) == null) {
         try {
            Plugin p = Bukkit.getPluginManager().loadPlugin(jar);
            if (p == null) {
               throw new IllegalStateException("invalid plugin file");
            }

            if (!paperLoadsPlugins()) {
               p.onLoad();
            }

            Bukkit.getPluginManager().enablePlugin(p);
            if (!p.isEnabled()) {
               throw new IllegalStateException("plugin did not enable");
            }

            this.plugin.getLogger().info(name + " installed and enabled, no restart needed.");
            onLoaded.accept(name);
         } catch (Throwable var5) {
            this.plugin
               .getLogger()
               .warning(name + " was downloaded but could not be started now (" + var5.getMessage() + "). It will be active after the next restart.");
         }
      }
   }
}
