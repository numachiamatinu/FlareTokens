package dev.tmdevelopment.flaretokens.config;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Currency;
import dev.tmdevelopment.flaretokens.util.Headers;
import dev.tmdevelopment.flaretokens.util.J8;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Text;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

public final class Lang {
   private static final String[] BUNDLED = new String[]{"en", "it", "es", "pt", "de", "fr", "ru", "pl", "tr", "nl", "ro", "uk", "zh", "ja", "ko", "id"};
   private final FlareTokens plugin;
   private YamlConfiguration cfg = new YamlConfiguration();
   private YamlConfiguration admin = new YamlConfiguration();
   private String prefix = "";
   private String fileName = "en.yml";
   private static final String[][] OLD_DEFAULTS = new String[][]{
      {
            "help.lines.version",
            " <click:run_command:'/{label} version'><hover:show_text:'&7Click to check'>&#b57bff/{label} version</hover></click> &7- version and updates"
      }
   };

   public Lang(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public void load() {
      File dir = new File(this.plugin.getDataFolder(), "lang");
      if (!dir.exists() && !dir.mkdirs()) {
         this.plugin.getLogger().warning("Could not create the lang folder");
      }

      for (String b : BUNDLED) {
         if (!new File(dir, b + ".yml").exists()) {
            this.plugin.saveResource("lang/" + b + ".yml", false);
         } else {
            this.updateUntouched(dir, b);
         }
         this.keepOriginal(dir, b);
      }

      String language = this.plugin.getConfig().getString("language", "en");
      File file = new File(dir, language + ".yml");
      if (!file.exists()) {
         String base = language.split("[_-]")[0].toLowerCase(Locale.ROOT);
         if (!base.isEmpty() && new File(dir, base + ".yml").exists()) {
            file = new File(dir, base + ".yml");
         }
      }

      if (!file.exists()) {
         this.plugin.getLogger().warning("lang/" + language + ".yml not found, using en.yml");
         file = new File(dir, "en.yml");
      }

      String mistake = SafeYaml.problem(file);
      if (mistake != null) {
         File copy = SafeYaml.backup(file, this.plugin.getLogger());
         this.plugin
            .getLogger()
            .warning(
               "lang/"
                  + file.getName()
                  + " has a mistake ("
                  + mistake
                  + "), the file was not changed"
                  + (copy != null ? " (copy: " + copy.getName() + ")" : "")
                  + ". Using the built-in messages until it is fixed."
            );
         String res = this.plugin.getResource("lang/" + file.getName()) != null ? "lang/" + file.getName() : "lang/en.yml";

         try {
            label171: {
               InputStream in = this.plugin.getResource(res);

               label153: {
                  try {
                     if (in != null) {
                        this.cfg = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
                        break label153;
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
                  break label171;
               }

               if (in != null) {
                  in.close();
               }

               return;
            }
         } catch (Exception var17) {
         }
      }

      String bundled = this.plugin.getResource("lang/" + file.getName()) != null ? "lang/" + file.getName() : "lang/en.yml";
      Headers.sync(this.plugin, file, bundled);
      this.cfg = YamlConfiguration.loadConfiguration(file);

      try {
         InputStream in = this.plugin.getResource("lang/en.yml");

         try {
            if (in != null) {
               YamlConfiguration defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
               this.cfg.setDefaults(defaults);
               if (this.replaceOld(file, defaults)) {
                  this.cfg = YamlConfiguration.loadConfiguration(file);
                  this.cfg.setDefaults(defaults);
               }

               if (!bundled.equals("lang/en.yml") && this.translateEnglish(file, bundled, defaults)) {
                  this.cfg = YamlConfiguration.loadConfiguration(file);
                  this.cfg.setDefaults(defaults);
               }

               List<String> missing = new ArrayList<>();

               for (String key : defaults.getKeys(true)) {
                  if (!defaults.isConfigurationSection(key) && !this.cfg.isSet(key)) {
                     missing.add(key);
                  }
               }

               if (!missing.isEmpty()) {
                  String text = ConfigUpdater.resource(this.plugin, bundled);
                  if (text != null && ConfigUpdater.addMissing(file, text, missing, this.plugin.getLogger())) {
                     this.cfg = YamlConfiguration.loadConfiguration(file);
                     this.cfg.setDefaults(defaults);
                  } else {
                     for (String keyx : missing) {
                        this.cfg.set(keyx, defaults.get(keyx));
                     }

                     this.cfg.save(file);
                  }

                  this.plugin.getLogger().info("New messages added to lang/" + file.getName());
               }
            }
         } catch (Throwable var14) {
            if (in != null) {
               try {
                  in.close();
               } catch (Throwable var12) {
                  var14.addSuppressed(var12);
               }
            }

            throw var14;
         }

         if (in != null) {
            in.close();
         }
      } catch (Exception var15) {
         this.plugin.getLogger().warning("Could not read the default messages: " + var15.getMessage());
      }

      this.prefix = Currency.rewrite(this.cfg.getString("prefix", ""));
      this.fileName = file.getName();
      this.loadAdmin();
   }

   /** Messages an older version wrote in English into this language file, now translated in the jar: replaced with the translation. */
   private boolean translateEnglish(File file, String bundled, YamlConfiguration english) {
      try {
         YamlConfiguration translated = this.bundled(bundled);
         if (translated == null) {
            return false;
         }

         String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
         String changed = text;
         int done = 0;
         java.util.Map<String, Object> rest = new java.util.LinkedHashMap<>();
         for (String key : english.getKeys(true)) {
            if (english.isConfigurationSection(key) || !this.cfg.isSet(key) || !translated.isSet(key)) {
               continue;
            }

            Object mine = this.cfg.get(key);
            Object en = english.get(key);
            Object tr = translated.get(key);
            if (mine == null || !mine.equals(en) || tr.equals(en)) {
               continue;
            }

            String next;
            if (tr instanceof List) {
               List<String> lines = new ArrayList<>();
               for (Object o : (List<?>) tr) {
                  lines.add(String.valueOf(o));
               }
               next = YamlPatch.setList(changed, key, lines);
            } else if (tr instanceof String) {
               String written = YamlPatch.quote((String) tr);
               next = YamlPatch.setKeepComment(changed, key, written);
               if (next == null) {
                  next = YamlPatch.set(changed, key, written);
               }
            } else {
               continue;
            }

            YamlConfiguration check = new YamlConfiguration();
            boolean ok = false;
            if (next != null && !next.equals(changed)) {
               try {
                  check.loadFromString(next);
                  ok = tr.equals(check.get(key));
               } catch (Exception ignored) {
               }
            }

            if (ok) {
               changed = next;
            } else {
               rest.put(key, tr);
            }
            done++;
         }

         if (done == 0) {
            return false;
         }

         J8.write(file.toPath(), changed, StandardCharsets.UTF_8);
         if (!rest.isEmpty()) {
            // lines the text patch could not change (folded by an older save): written by the YAML library
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            for (java.util.Map.Entry<String, Object> e : rest.entrySet()) {
               y.set(e.getKey(), e.getValue());
            }
            y.save(file);
         }
         this.plugin.getLogger().info("Translated " + done + " messages that were still in English in lang/" + file.getName());
         return true;
      } catch (Exception e) {
         return false;
      }
   }

   private boolean replaceOld(File file, YamlConfiguration defaults) {
      try {
         String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
         String changed = replaceOld(text, this.cfg, defaults);
         if (changed == null) {
            return false;
         } else {
            J8.write(file.toPath(), changed, StandardCharsets.UTF_8);
            this.plugin.getLogger().info("Updated the default messages of an older version in lang/" + file.getName());
            return true;
         }
      } catch (Exception var5) {
         return false;
      }
   }

   static String replaceOld(String text, YamlConfiguration user, YamlConfiguration defaults) {
      try {
         String changed = text.replace("\r\n", "\n");
         List<String> done = new ArrayList<>();

         for (String[] old : OLD_DEFAULTS) {
            String now = defaults.getString(old[0]);
            if (now != null && user.isSet(old[0]) && old[1].equals(user.getString(old[0]))) {
               String written = YamlPatch.quote(now);
               String next = YamlPatch.setKeepComment(changed, old[0], written);
               if (next == null) {
                  next = YamlPatch.set(changed, old[0], written);
               }

               if (!next.equals(changed)) {
                  changed = next;
                  done.add(old[0]);
               }
            }
         }

         if (done.isEmpty()) {
            return null;
         } else {
            YamlConfiguration before = new YamlConfiguration();
            before.loadFromString(text);
            YamlConfiguration after = new YamlConfiguration();
            after.loadFromString(changed);

            for (String key : before.getKeys(true)) {
               if (!before.isConfigurationSection(key)) {
                  Object want = done.contains(key) ? defaults.getString(key) : before.get(key);
                  if (!Objects.equals(String.valueOf(want), String.valueOf(after.get(key)))) {
                     return null;
                  }
               }
            }

            return after.getKeys(true).size() != before.getKeys(true).size() ? null : changed;
         }
      } catch (Exception var12) {
         return null;
      }
   }

   /**
    * New texts of the jar reach the files of the server: a line still equal to what the jar had before (the copy in
    * lang/.originals/) takes the new text; a line the admin changed stays his. Without that copy (a file made by 4.1.1
    * or older) the texts of 4.1.1 shipped in the jar (upgrade/4.1.1/lang/) are what "untouched" means; when the jar has
    * none for that language the file is left as it is.
    */
   private void updateUntouched(File dir, String code) {
      File f = new File(dir, code + ".yml");
      File o = new File(new File(dir, ".originals"), code + ".yml");
      YamlConfiguration jar = this.bundled("lang/" + code + ".yml");
      if (jar == null) {
         return;
      }

      try {
         YamlConfiguration cur = YamlConfiguration.loadConfiguration(f);
         YamlConfiguration orig = o.isFile() ? YamlConfiguration.loadConfiguration(o) : this.bundled("upgrade/4.1.1/lang/" + code + ".yml");
         if (orig == null) {
            // no record of the texts this file started from: every line may be the admin's, nothing is replaced
            return;
         }
         String text = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8);
         String before = text;
         int n = 0;
         List<String> skipped = new ArrayList<>();
         for (String key : jar.getKeys(true)) {
            if (jar.isConfigurationSection(key)) {
               continue;
            }
            Object jv = jar.get(key);
            Object ov = orig.get(key);
            Object cv = cur.get(key);
            if (ov != null && java.util.Objects.equals(cv, ov) && !java.util.Objects.equals(jv, ov)) {
               String changed = null;
               if (jv instanceof String) {
                  changed = YamlPatch.setScalar(text, key, YamlPatch.quote((String) jv));
               } else if (jv instanceof List) {
                  List<String> l = new ArrayList<>();
                  for (Object x : (List<?>) jv) {
                     l.add(String.valueOf(x));
                  }
                  changed = YamlPatch.setList(text, key, l);
               }
               if (changed != null && !changed.equals(text)) {
                  // one line at a time: a line that would break the file is skipped, the others go in
                  try {
                     YamlConfiguration test = new YamlConfiguration();
                     test.loadFromString(changed);
                     if (java.util.Objects.equals(test.get(key), jv)) {
                        text = changed;
                        n++;
                     } else {
                        skipped.add(key);
                     }
                  } catch (Exception bad) {
                     skipped.add(key);
                  }
               }
            }
         }
         if (!text.equals(before)) {
            YamlConfiguration check = new YamlConfiguration();
            check.loadFromString(text);
            java.nio.file.Files.write(f.toPath(), text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            this.plugin.getLogger().info("lang/" + code + ".yml: " + n + " text(s) updated to the new version (lines you changed were kept).");
         }
         if (!skipped.isEmpty()) {
            this.plugin.getLogger().warning("lang/" + code + ".yml: could not update " + skipped + " (delete the file to get the new one).");
         }
      } catch (Exception e) {
         this.plugin.getLogger().warning("Could not update lang/" + code + ".yml: " + e.getMessage());
      }
   }

   private void keepOriginal(File dir, String code) {
      try (InputStream in = this.plugin.getResource("lang/" + code + ".yml")) {
         if (in == null) {
            return;
         }
         File d = new File(dir, ".originals");
         if (!d.isDirectory() && !d.mkdirs()) {
            return;
         }
         java.nio.file.Files.copy(in, new File(d, code + ".yml").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      } catch (Exception ignored) {
      }
   }

   private void loadAdmin() {
      String language = String.valueOf(this.plugin.getConfig().getString("language", "en")).toLowerCase(Locale.ROOT);
      String code = language.split("[_-]")[0];
      YamlConfiguration english = this.bundled("lang/gui/en.yml");
      YamlConfiguration chosen = code.equals("en") ? english : this.bundled("lang/gui/" + code + ".yml");
      if (chosen == null) {
         chosen = english;
      }

      if (chosen == null) {
         this.admin = new YamlConfiguration();
      } else {
         if (english != null && chosen != english) {
            chosen.setDefaults(english);
         }

         this.admin = chosen;
      }
   }

   private YamlConfiguration bundled(String resource) {
      try {
         InputStream in = this.plugin.getResource(resource);

         YamlConfiguration var8;
         label48: {
            try {
               if (in == null) {
                  var8 = null;
                  break label48;
               }

               var8 = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            } catch (Throwable var6) {
               if (in != null) {
                  try {
                     in.close();
                  } catch (Throwable var5) {
                     var6.addSuppressed(var5);
                  }
               }

               throw var6;
            }

            if (in != null) {
               in.close();
            }

            return var8;
         }

         if (in != null) {
            in.close();
         }

         return var8;
      } catch (Exception var7) {
         return null;
      }
   }

   private Object value(String path) {
      return path.startsWith("gui.") ? this.admin.get(path.substring(4)) : this.cfg.get(path);
   }

   public String fileName() {
      return this.fileName;
   }

   public String prefixRaw() {
      return this.cfg.getString("prefix", "");
   }

   public String prefix() {
      return this.prefix;
   }

   /**
    * A reason that comes from the code ("@key|arg0|arg1" = reasons.key of the language file, {0} {1} filled).
    * Anything else (the text of an exception of Java, a database...) is shown as it is.
    */
   public String reason(String s) {
      if (s == null || !s.startsWith("@")) {
         return s == null ? "" : s;
      }
      String[] p = s.substring(1).split("\\|", -1);
      String t = this.raw("reasons." + p[0]);
      if (t.startsWith("&cMissing message")) {
         return s.substring(1);
      }
      for (int i = 1; i < p.length; i++) {
         t = t.replace("{" + (i - 1) + "}", p[i]);
      }
      return t;
   }

   public String raw(String path) {
      Object v = this.value(path);
      if (v instanceof List) {
         List<?> l = (List<?>)v;
         return l.isEmpty() ? "" : String.valueOf(l.get(0));
      } else {
         return v == null ? "&cMissing message: " + path : String.valueOf(v);
      }
   }

   public List<String> lines(String path) {
      List<String> out = new ArrayList<>();
      Object v = this.value(path);
      if (v instanceof List) {
         for (Object o : (List)v) {
            out.add(String.valueOf(o));
         }
      } else if (v == null) {
         out.add("&cMissing message: " + path);
      } else if (!String.valueOf(v).isEmpty()) {
         out.add(String.valueOf(v));
      }

      return out;
   }

   public List<String> lines(String path, String... pairs) {
      List<String> out = new ArrayList<>();

      for (String l : this.lines(path)) {
         out.add(Placeholders.pairs(l, pairs));
      }

      return out;
   }

   public boolean isSet(String path) {
      return this.cfg.isSet(path);
   }

   public void send(CommandSender to, String path, String... pairs) {
      for (String line : this.lines(path)) {
         chat(to, line, pairs);
      }
   }

   public void sendAbout(CommandSender to, OfflinePlayer about, String path, String... pairs) {
      for (String line : this.lines(path)) {
         String s = Placeholders.apply(line, about, pairs);
         deliver(to, s);
      }
   }

   public static void chat(CommandSender to, String line, String... pairs) {
      if (to != null && line != null) {
         OfflinePlayer p = to instanceof Player ? (Player)to : null;
         deliver(to, Placeholders.apply(line, p, pairs));
      }
   }

   public static void deliver(CommandSender to, String resolved) {
      if (to instanceof Player) {
         ((Player)to).spigot().sendMessage(Text.component(resolved));
      } else if (to != null) {
         to.sendMessage(Text.console(resolved));
      }
   }

   public static void broadcast(String resolved) {
      for (Player p : Bukkit.getOnlinePlayers()) {
         deliver(p, resolved);
      }

      deliver(Bukkit.getConsoleSender(), resolved);
   }
}
