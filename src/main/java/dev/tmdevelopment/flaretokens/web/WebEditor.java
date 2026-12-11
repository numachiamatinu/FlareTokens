package dev.tmdevelopment.flaretokens.web;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.menu.MenuDef;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

public final class WebEditor {
   private static final Pattern PATH = Pattern.compile("^(menus|shops)(/[a-z0-9_-]{1,40}){1,2}\\.yml$");
   private static final int MAX_FILE = 262144;
   private static final int MAX_FILES = 100;
   private static final long COOLDOWN = 30000L;
   private static final int KEEP_BACKUPS = 10;
   private final FlareTokens plugin;
   private final TMDWeb web;
   private final Map<String, WebEditor.Pending> pending = new ConcurrentHashMap<>();
   private final Map<String, File> lastBackup = new ConcurrentHashMap<>();
   private final Map<String, Long> lastOpen = new ConcurrentHashMap<>();
   private final Map<String, Map<String, String>> based = new ConcurrentHashMap<>();
   private static final char GLYPH_FIRST = '\ue900';
   private static final int GLYPH_COUNT = 200;
   private static final Pattern GLYPH_LINE = Pattern.compile("(?m)^(\\s*glyph:\\s*).*$");

   public WebEditor(FlareTokens plugin) {
      this.plugin = plugin;
      this.web = new TMDWeb("flaretokens", "menucraft", plugin.getDescription().getVersion());
   }

   public static List<String> words() {
      return Arrays.asList("apply", "try", "confirm", "cancel", "undo", "close");
   }

   public void shutdown() {
      this.web.closeAll();
   }

   private static String owner(CommandSender s) {
      return s instanceof Player ? s.getName() : "console";
   }

   private void say(CommandSender to, String key, String... pairs) {
      this.plugin.lang().send(to, "web." + key, pairs);
   }

   private static String clean(String s) {
      return s == null ? "" : s.replace("'", "").replace("<", "").replace(">", "");
   }

   public void handle(CommandSender sender, String label, String[] args) {
      if (!sender.hasPermission("flaretokens.admin.web") && !sender.hasPermission("flaretokens.admin")) {
         this.plugin.lang().send(sender, "general.no-permission");
      } else if (!this.plugin.getConfig().getBoolean("web-editor.enabled", true)) {
         this.say(sender, "disabled");
      } else {
         String who = owner(sender);
         String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
         if (!sub.isEmpty() && !java.util.Arrays.asList("apply", "confirm", "cancel", "undo", "close", "try").contains(sub) && this.menuFile(sub) != null) {
            // /tokens web <menu>: the editor opens on that menu
            this.open(sender, who, label, sub);
            return;
         }

         switch (sub) {
            case "":
               this.open(sender, who, label);
               return;
            case "apply":
               if (args.length < 3) {
                  this.say(sender, "usage-apply", "{label}", label);
                  return;
               }

               this.apply(sender, who, label, args[2], args.length > 3 && args[3].equalsIgnoreCase("force"));
               return;
            case "try":
               this.tryOut(sender, who);
               return;
            case "confirm":
               this.confirm(sender, who);
               return;
            case "cancel":
               if (sender instanceof Player) {
                  dev.tmdevelopment.flaretokens.menu.SkinGate.endPreview((Player) sender);
               }

               if (this.pending.remove(who) == null) {
                  this.say(sender, "nothing-pending");
               } else {
                  this.say(sender, "cancelled");
               }

               return;
            case "undo":
               this.undo(sender, who);
               return;
            case "close":
               Sched.async(() -> {
                  boolean had = this.web.close(who);
                  this.based.remove(who);
                  this.log(who, "close", "", "");
                  this.say(sender, had ? "closed" : "nothing-close");
               });
               return;
            default:
               this.say(sender, "usage", "{label}", label);
         }
      }
   }

   /** menus/<id>.yml or shops/<id>.yml, or null. */
   private String menuFile(String id) {
      if (!id.matches("[a-z0-9_-]{1,40}")) {
         return null;
      }

      File root = this.plugin.getDataFolder();
      if (new File(root, "menus/" + id + ".yml").isFile()) {
         return "menus/" + id + ".yml";
      }

      return new File(root, "shops/" + id + ".yml").isFile() ? "shops/" + id + ".yml" : null;
   }

   private void open(CommandSender sender, String who, String label) {
      this.open(sender, who, label, null);
   }

   private void open(CommandSender sender, String who, String label, String menu) {
      long now = System.currentTimeMillis();
      Long last = this.lastOpen.get(who);
      if (last != null && now - last < 30000L) {
         this.say(sender, "cooldown", "{time}", String.valueOf((30000L - (now - last) + 999L) / 1000L));
      } else {
         this.lastOpen.put(who, now);
         int minutes = Math.max(5, Math.min(1440, this.plugin.getConfig().getInt("web-editor.link-minutes", 120)));
         this.say(sender, "opening");
         Sched.async(() -> {
            try {
               Map<String, Object> bundle = this.bundle();
               if (menu != null && bundle.get("meta") instanceof Map) {
                  ((Map<String, Object>) bundle.get("meta")).put("open", menu);
               }

               TMDWeb.Session s = this.web.open(who, bundle, minutes);
               Map<String, String> seen = new HashMap<>();

               for (Entry<?, ?> e : ((Map<?, ?>)bundle.get("menus")).entrySet()) {
                  seen.put(String.valueOf(e.getKey()), hash(String.valueOf(e.getValue())));
               }

               this.based.put(who, seen);
               this.log(who, "open", s.id, ((Map)bundle.get("menus")).size() + " files");
               String time = minutes % 60 == 0 ? minutes / 60 + " h" : minutes + " min";
               if (sender instanceof Player) {
                  this.say(sender, "link", "{link}", s.link, "{time}", time);
               } else {
                  this.say(sender, "link-console", "{link}", s.link, "{time}", time);
               }
            } catch (TMDWeb.WebException var9) {
               this.fail(sender, var9);
            } catch (Throwable var10) {
               this.say(sender, "failed", "{error}", clean(String.valueOf(var10.getMessage())));
            }
         });
      }
   }

   private void fail(CommandSender sender, TMDWeb.WebException e) {
      switch (e.status) {
         case 400:
         case 503:
            this.say(sender, "error-refused");
            break;
         case 413:
            this.say(sender, "error-large");
            break;
         case 429:
            this.say(sender, "error-busy");
            break;
         default:
            this.say(sender, "error-network");
      }
   }

   private Map<String, Object> bundle() throws IOException {
      File root = this.plugin.getDataFolder();
      Map<String, String> menus = new LinkedHashMap<>();
      this.collect(root, "menus", menus);
      this.collect(root, "shops", menus);
      Map<String, Object> buttons = new LinkedHashMap<>();
      Iterator meta = menus.entrySet().iterator();

      while (true) {
         Entry<String, String> e;
         YamlConfiguration y;
         while (true) {
            if (!meta.hasNext()) {
               Map<String, Object> metax = new LinkedHashMap<>();
               metax.put("name", "FlareTokens");
               metax.put("command", "/tokens");
               metax.put("color", "#8E2DE2");
               metax.put("color2", "#C471F5");
               String server = String.valueOf(Bukkit.getBukkitVersion()).split("-")[0];
               if (server.matches("[0-9.]{1,12}")) {
                  metax.put("server", server);
               }

               // "open" only when a menu was asked for (/tokens web <menu>): the editor then starts on it
               List<Object> actions = new ArrayList<>();
               actions.add(action("booster", "multiplier time", "A token booster for the player"));
               actions.add(action("next-page", "", "Next page of the menu"));
               actions.add(action("previous-page", "", "Previous page of the menu"));
               actions.add(action("page", "number", "Go to a page"));
               Map<String, Object> out = new LinkedHashMap<>();
               out.put("version", this.plugin.getDescription().getVersion());
               out.put("lang", String.valueOf(this.plugin.getConfig().getString("language", "en")));
               out.put("meta", metax);
               out.put("menus", menus);
               out.put("buttons", buttons);
               out.put("actions", actions);
               out.put(
                  "placeholders",
                  Arrays.asList(
                     "{player}", "{tokens}", "{tokens_formatted}", "{tokens_commas}", "{daily_streak}", "{daily_status}", "{price}", "{limit}", "{stock}"
                  )
               );
               return out;
            }

            e = (Entry<String, String>)meta.next();
            if (e.getKey().startsWith("menus/")) {
               y = new YamlConfiguration();

               try {
                  y.loadFromString(e.getValue());
                  break;
               } catch (Exception var12) {
               }
            }
         }

         ConfigurationSection el = y.getConfigurationSection("elements");
         if (el != null) {
            List<Object> list = new ArrayList<>();

            for (String id : el.getKeys(false)) {
               if (id.matches("[A-Za-z0-9_-]{1,40}")) {
                  Map<String, Object> b = new LinkedHashMap<>();
                  b.put("id", id);
                  b.put("name", id.replace('-', ' '));
                  b.put("placeholders", Arrays.asList("{player}", "{tokens}", "{tokens_formatted}", "{tokens_commas}"));
                  b.put("required", true);
                  b.put("list", false);
                  list.add(b);
               }
            }

            buttons.put(e.getKey(), list);
         }
      }
   }

   private static Map<String, Object> action(String id, String arg, String help) {
      Map<String, Object> a = new LinkedHashMap<>();
      a.put("id", id);
      a.put("arg", arg);
      a.put("help", help);
      return a;
   }

   private void collect(File root, String folder, Map<String, String> out) throws IOException {
      File dir = new File(root, folder);
      File[] files = dir.listFiles();
      if (files != null) {
         Arrays.sort((Object[])files);

         for (File f : files) {
            if (out.size() >= 100) {
               return;
            }

            String rel = folder + "/" + f.getName();
            if (f.isDirectory()) {
               if (folder.chars().filter(c -> c == 47).count() < 1L) {
                  this.collect(root, rel, out);
               }
            } else if (PATH.matcher(rel).matches() && f.length() <= 262144L) {
               out.put(rel, new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            }
         }
      }
   }

   private static String hash(String text) {
      try {
         byte[] d = MessageDigest.getInstance("SHA-1").digest(text.getBytes(StandardCharsets.UTF_8));
         StringBuilder b = new StringBuilder();

         for (byte x : d) {
            b.append(String.format("%02x", x));
         }

         return b.toString();
      } catch (Exception var7) {
         return String.valueOf(text.hashCode());
      }
   }

   private static Character glyphOf(String text) {
      try {
         YamlConfiguration y = new YamlConfiguration();
         y.loadFromString(text);
         String g = y.getString("skin.glyph", "");
         return g.length() == 1 && g.charAt(0) >= '\ue000' && g.charAt(0) <= '\uf6ff' ? g.charAt(0) : null;
      } catch (Exception var3) {
         return null;
      }
   }

   private List<String> fixGlyphs(File root, Map<String, String> files) {
      Map<Character, String> taken = new HashMap<>();

      for (String folder : new String[]{"menus", "shops"}) {
         Map<String, String> disk = new LinkedHashMap<>();

         try {
            this.collect(root, folder, disk);
         } catch (IOException var12) {
         }

         for (Entry<String, String> e : disk.entrySet()) {
            if (!files.containsKey(e.getKey())) {
               Character g = glyphOf(e.getValue());
               if (g != null) {
                  taken.putIfAbsent(g, e.getKey());
               }
            }
         }
      }

      List<String> moved = new ArrayList<>();

      for (Entry<String, String> ex : files.entrySet()) {
         Character g = glyphOf(ex.getValue());
         if (g != null) {
            if (!taken.containsKey(g)) {
               taken.put(g, ex.getKey());
            } else {
               char free = 0;

               for (int i = 0; i < 200 && free == 0; i++) {
                  if (!taken.containsKey((char)(59648 + i))) {
                     free = (char)(59648 + i);
                  }
               }

               if (free != 0) {
                  String text = GLYPH_LINE.matcher(ex.getValue()).replaceFirst("$1\"\\\\u" + String.format("%04X", Integer.valueOf(free)) + "\"");
                  if (free == (glyphOf(text) == null ? 0 : glyphOf(text))) {
                     ex.setValue(text);
                     taken.put(free, ex.getKey());
                     moved.add(ex.getKey());
                  }
               }
            }
         }
      }

      return moved;
   }

   private void apply(CommandSender sender, String who, String label, String code, boolean force) {
      if (this.web.session(who) == null) {
         this.say(sender, "no-session", "{label}", label);
      } else {
         this.say(sender, "fetching");
         Sched.async(() -> {
            Map<String, Object> changes;
            try {
               changes = this.web.changes(who, code);
            } catch (TMDWeb.WebException var24) {
               if (var24.status == 404) {
                  this.say(sender, "bad-code");
               } else if (var24.status == -1) {
                  this.say(sender, "no-session", "{label}", label);
               } else {
                  this.fail(sender, var24);
               }

               return;
            } catch (Throwable var25) {
               this.say(sender, "failed", "{error}", clean(String.valueOf(var25.getMessage())));
               return;
            }

            Object m = changes.get("menus");
            int[] tooBig = new int[1];
            Map<String, byte[]> pictures = pictures(changes.get("pack"), tooBig);
            if (!(m instanceof Map) && !pictures.isEmpty()) {
               m = new LinkedHashMap<>();
            }

            if (m instanceof Map && (!((Map)m).isEmpty() || !pictures.isEmpty())) {
               WebEditor.Pending p = new WebEditor.Pending();
               p.pack.putAll(pictures);
               List<String[]> lines = new ArrayList<>();
               File root = this.plugin.getDataFolder();
               Map<String, String> was = this.based.getOrDefault(who, Collections.emptyMap());
               int conflicts = 0;

               for (Entry<?, ?> e : ((Map<?, ?>)m).entrySet()) {
                  String path = String.valueOf(e.getKey());
                  String text = e.getValue() instanceof String ? (String)e.getValue() : null;
                  String problem = this.check(root, path, text);
                  if (problem != null) {
                     lines.add(new String[]{"change-bad", path, problem});
                  } else {
                     File f = new File(root, path);
                     String old = null;

                     try {
                        old = f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : null;
                     } catch (IOException var23) {
                     }

                     if (old == null || !same(old, text)) {
                        String then = was.get(path);
                        String now = old == null ? null : hash(old);
                        boolean changedSince = then == null ? now != null && !was.isEmpty() : !then.equals(now);
                        if (changedSince && !force) {
                           lines.add(new String[]{"change-conflict", path, ""});
                           conflicts++;
                        } else {
                           p.files.put(path, text);
                           lines.add(new String[]{old == null ? "change-new" : "change-changed", path, ""});
                        }
                     }
                  }
               }

               for (String path : this.fixGlyphs(root, p.files)) {
                  lines.add(new String[]{"change-glyph", path, ""});
               }

               if (!p.pack.isEmpty()) {
                  lines.add(new String[]{"change-pictures", String.valueOf(p.pack.size()), ""});
               }

               if (tooBig[0] > 0) {
                  lines.add(new String[]{"change-pictures-too-big", String.valueOf(tooBig[0]), ""});
               }

               if (lines.isEmpty()) {
                  this.say(sender, "changes-same");
               } else {
                  int fileLines = 0;

                  for (String[] l : lines) {
                     if (!"change-glyph".equals(l[0]) && !"change-pictures-too-big".equals(l[0])) {
                        fileLines++;
                     }
                  }

                  this.say(sender, "changes-header", "{count}", String.valueOf(fileLines));

                  for (String[] lx : lines) {
                     this.say(sender, lx[0], "{file}", clean(lx[1]), "{reason}", clean(this.plugin.lang().reason(lx[2])));
                  }

                  if (conflicts > 0) {
                     this.say(sender, "conflicts", "{count}", String.valueOf(conflicts), "{label}", label, "{code}", clean(code));
                  }

                  if (p.files.isEmpty() && p.pack.isEmpty()) {
                     this.say(sender, "nothing-good");
                  } else {
                     this.pending.put(who, p);
                     this.log(who, "apply-check", this.web.session(who) == null ? "" : this.web.session(who).id, String.join(",", p.files.keySet()));
                     this.say(sender, "confirm", "{count}", String.valueOf(p.files.size() + (p.pack.isEmpty() ? 0 : 1)), "{label}", "tokens");
                     if (sender instanceof Player && this.previewable(p) != null) {
                        this.say(sender, "try-hint", "{label}", "tokens");
                     }
                  }
               }
            } else {
               this.say(sender, "nothing-good");
            }
         });
      }
   }

   private static boolean same(String a, String b) {
      try {
         YamlConfiguration x = new YamlConfiguration();
         YamlConfiguration y = new YamlConfiguration();
         x.loadFromString(a);
         y.loadFromString(b);
         return x.saveToString().equals(y.saveToString());
      } catch (Exception var4) {
         return a.equals(b);
      }
   }

   private String check(File root, String path, String text) {
      if (text == null) {
         return "@web-not-text";
      } else if (PATH.matcher(path).matches() && !path.contains("..")) {
         if (text.length() > 262144) {
            return "@web-too-large";
         } else {
            YamlConfiguration y = new YamlConfiguration();

            try {
               y.loadFromString(text);
            } catch (Exception var17) {
               return "@web-bad-yaml";
            }

            int rows = y.getInt("rows", 3);
            if (rows >= 1 && rows <= 6) {
               File old = new File(root, path);
               if (path.startsWith("menus/") && old.isFile()) {
                  YamlConfiguration o = YamlConfiguration.loadConfiguration(old);
                  ConfigurationSection el = o.getConfigurationSection("elements");
                  if (el != null) {
                     for (String id : el.getKeys(false)) {
                        if (!y.isConfigurationSection("elements." + id)) {
                           return "@web-button-missing|" + id;
                        }
                     }
                  }
               }

               for (String sect : new String[]{"elements", "items"}) {
                  ConfigurationSection s = y.getConfigurationSection(sect);
                  if (s != null) {
                     for (String idx : s.getKeys(false)) {
                        ConfigurationSection it = s.getConfigurationSection(idx);
                        if (it != null) {
                           for (int slot : MenuDef.parseSlots(it.get("slots"), rows * 9)) {
                              if (slot < 0 || slot >= rows * 9) {
                                 return "@web-slot-out";
                              }
                           }

                           if (it.getInt("price", 0) < 0 || it.getInt("bulk", 0) < 0 || it.getInt("limit", 0) < 0 || it.getInt("stock", 0) < 0) {
                              return "@web-negative";
                           }
                        }
                     }
                  }
               }

               return null;
            } else {
               return "@web-rows";
            }
         }
      } else {
         return "@web-name";
      }
   }

   private void confirm(CommandSender sender, String who) {
      WebEditor.Pending p = this.pending.get(who);
      if (sender instanceof Player) {
         dev.tmdevelopment.flaretokens.menu.SkinGate.endPreview((Player) sender);
      }

      if (p != null && System.currentTimeMillis() - p.at <= 600000L) {
         this.pending.remove(who);
         Sched.async(() -> {
            File root = this.plugin.getDataFolder();
            File backup = new File(root, "backups/menus-web-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()));

            try {
               for (String path : p.files.keySet()) {
                  File cur = new File(root, path);
                  if (cur.isFile()) {
                     copy(cur, new File(backup, path));
                  }
               }

               if (!backup.exists() && !backup.mkdirs()) {
                  throw new IOException("cannot create the backup folder");
               }

               for (Entry<String, String> e : p.files.entrySet()) {
                  write(new File(root, e.getKey()), e.getValue());
               }

               File core = menusFolder();
               if (!p.pack.isEmpty() && core != null) {
                  // every save sends the pictures of all the drawn menus: the ones of menus that are gone are taken away
                  File list = new File(core, ".pictures");
                  // for undo: the list as it was ("#none" = there was none) and the pictures this save adds
                  List<String> before = list.isFile() ? Files.readAllLines(list.toPath(), StandardCharsets.UTF_8) : new ArrayList<>(java.util.Collections.singletonList("#none"));
                  Files.write(new File(backup, "pack-list.txt").toPath(), before, StandardCharsets.UTF_8);
                  List<String> added = new ArrayList<>();
                  for (String key : p.pack.keySet()) {
                     if (!new File(core, key).isFile()) {
                        added.add(key);
                     }
                  }

                  Files.write(new File(backup, "pack-new.txt").toPath(), added, StandardCharsets.UTF_8);
                  if (list.isFile()) {
                     for (String old : Files.readAllLines(list.toPath(), StandardCharsets.UTF_8)) {
                        if (!p.pack.containsKey(old) && !old.contains("..")) {
                           File gone = new File(core, old);
                           if (gone.isFile()) {
                              copy(gone, new File(backup, "pack/" + old));
                              gone.delete();
                           }
                        }
                     }
                  }

                  for (Entry<String, byte[]> e : p.pack.entrySet()) {
                     File cur = new File(core, e.getKey());
                     if (cur.isFile()) {
                        copy(cur, new File(backup, "pack/" + e.getKey()));
                     }
                  }

                  for (Entry<String, byte[]> e : p.pack.entrySet()) {
                     File to = new File(core, e.getKey());
                     to.getParentFile().mkdirs();
                     Files.write(to.toPath(), e.getValue());
                  }

                  Files.write(list.toPath(), new ArrayList<>(p.pack.keySet()), StandardCharsets.UTF_8);
               }

               this.lastBackup.put(who, backup);
               this.trim(new File(root, "backups"));
            } catch (Throwable var9) {
               this.log(who, "apply-failed", "", clean(String.valueOf(var9.getMessage())));
               this.say(sender, "failed", "{error}", clean(String.valueOf(var9.getMessage())));
               return;
            }

            TMDWeb.Session s = this.web.session(who);
            this.log(who, "apply", s == null ? "" : s.id, String.join(",", p.files.keySet()));
            boolean pictures = !p.pack.isEmpty();
            boolean noCore = pictures && menusFolder() == null;
            Sched.global(() -> {
               this.reload();
               dev.tmdevelopment.flaretokens.data.AdminLog.log(sender, "web-apply", String.join(", ", p.files.keySet()), p.files.size(), backup.getName());
               this.say(sender, "applied", "{count}", String.valueOf(p.files.size()), "{backup}", clean(backup.getName()));
               this.skinsOn(sender, p.files);
               if (pictures && !noCore) {
                  dev.tmdevelopment.flaretokens.menu.SkinGate.rebuildPack();
                  this.say(sender, "pictures-sent");
               } else if (noCore) {
                  this.say(sender, "pictures-no-core");
               }
            });
         });
      } else {
         this.pending.remove(who);
         this.say(sender, "nothing-pending");
      }
   }

   private void undo(CommandSender sender, String who) {
      File backup = this.lastBackup.remove(who);
      if (backup != null && backup.isDirectory()) {
         Sched.async(() -> {
            File root = this.plugin.getDataFolder();
            List<String> done = new ArrayList<>();

            try {
               for (String folder : new String[]{"menus", "shops"}) {
                  this.restore(new File(backup, folder), root, folder, done);
               }

               File core = menusFolder();
               File pics = new File(backup, "pack");
               boolean packChanged = false;
               // the pictures that the save added go away again, and the list of pictures is the old one
               File added = new File(backup, "pack-new.txt");
               if (core != null && added.isFile()) {
                  for (String key : Files.readAllLines(added.toPath(), StandardCharsets.UTF_8)) {
                     if (PICTURE.matcher(key).matches() && !key.contains("..")) {
                        File f = new File(core, key);
                        if (f.isFile() && f.delete()) {
                           packChanged = true;
                        }
                     }
                  }
               }

               File oldList = new File(backup, "pack-list.txt");
               if (core != null && oldList.isFile()) {
                  List<String> lines = Files.readAllLines(oldList.toPath(), StandardCharsets.UTF_8);
                  File list = new File(core, ".pictures");
                  if (lines.size() == 1 && "#none".equals(lines.get(0))) {
                     list.delete();
                  } else {
                     Files.write(list.toPath(), lines, StandardCharsets.UTF_8);
                  }

                  packChanged = true;
               }

               if (packChanged && !(pics.isDirectory())) {
                  Sched.global(dev.tmdevelopment.flaretokens.menu.SkinGate::rebuildPack);
               }

               if (core != null && pics.isDirectory()) {
                  java.nio.file.Path base = pics.toPath();
                  try (java.util.stream.Stream<java.nio.file.Path> walk = Files.walk(base)) {
                     for (java.nio.file.Path f : (Iterable<java.nio.file.Path>) walk.filter(Files::isRegularFile)::iterator) {
                        File to = new File(core, base.relativize(f).toString());
                        to.getParentFile().mkdirs();
                        Files.copy(f, to.toPath(), StandardCopyOption.REPLACE_EXISTING);
                     }
                  }

                  Sched.global(dev.tmdevelopment.flaretokens.menu.SkinGate::rebuildPack);
               }
            } catch (Throwable var10) {
               this.say(sender, "failed", "{error}", clean(String.valueOf(var10.getMessage())));
               return;
            }

            this.log(who, "undo", "", String.join(",", done));
            Sched.global(() -> {
               this.reload();
               dev.tmdevelopment.flaretokens.data.AdminLog.log(sender, "web-undo", "", 0L, "");
               this.say(sender, "undone");
            });
         });
      } else {
         this.say(sender, "nothing-undo");
      }
   }

   private void restore(File from, File root, String rel, List<String> done) throws IOException {
      File[] files = from.listFiles();
      if (files != null) {
         for (File f : files) {
            String r = rel + "/" + f.getName();
            if (f.isDirectory()) {
               this.restore(f, root, r, done);
            } else if (PATH.matcher(r).matches()) {
               write(new File(root, r), new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
               done.add(r);
            }
         }
      }
   }

   private void reload() {
      try {
         this.plugin.menus().closeAll();
         this.plugin.menus().load();
      } catch (Throwable var2) {
         this.plugin.getLogger().warning("Menus not reloaded after the web editor: " + var2.getMessage());
      }
   }

   private static void copy(File from, File to) throws IOException {
      File parent = to.getParentFile();
      if (!parent.exists() && !parent.mkdirs()) {
         throw new IOException("cannot create " + parent.getName());
      } else {
         Files.copy(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private static void write(File target, String text) throws IOException {
      File parent = target.getParentFile();
      if (!parent.exists() && !parent.mkdirs()) {
         throw new IOException("cannot create " + parent.getName());
      } else {
         File tmp = new File(parent, target.getName() + ".web-tmp");
         Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));

         try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (IOException var5) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
         }
      }
   }

   private void trim(File dir) {
      File[] all = dir.listFiles((d, n) -> n.startsWith("menus-web-"));
      if (all != null && all.length > 10) {
         Arrays.sort((Object[])all);

         for (int i = 0; i < all.length - 10; i++) {
            deleteTree(all[i]);
         }
      }
   }

   private static void deleteTree(File f) {
      File[] kids = f.listFiles();
      if (kids != null) {
         for (File k : kids) {
            deleteTree(k);
         }
      }

      if (!f.delete()) {
         f.deleteOnExit();
      }
   }

   private synchronized void log(String who, String what, String session, String files) {
      try {
         File f = new File(this.plugin.getDataFolder(), "logs/web-editor.log");
         File parent = f.getParentFile();
         if (!parent.exists() && !parent.mkdirs()) {
            return;
         }

         String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date())
            + " "
            + who
            + " "
            + what
            + (session.isEmpty() ? "" : " session=" + session)
            + (files.isEmpty() ? "" : " " + files)
            + "\n";
         Files.write(f.toPath(), line.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      } catch (IOException var8) {
      }
   }

   /** The first changed menu that can be opened (a drawn one first), or null. */
   private String previewable(WebEditor.Pending p) {
      String any = null;
      for (Entry<String, String> e : p.files.entrySet()) {
         String path = e.getKey();
         if (path.endsWith("history.yml") || path.endsWith("confirm.yml")) {
            continue;
         }

         if (e.getValue() != null && e.getValue().matches("(?s).*\\n\\s*glyph:\\s*\\S.*")) {
            return path;
         }

         if (any == null) {
            any = path;
         }
      }

      return any;
   }

   /** /tokens web try: the changes seen first by this admin only (menu opened from the new file, new pictures in a pack for him). */
   private void tryOut(CommandSender sender, String who) {
      if (!(sender instanceof Player)) {
         this.say(sender, "try-player");
         return;
      }

      Player pl = (Player) sender;
      WebEditor.Pending p = this.pending.get(who);
      String path = p == null ? null : this.previewable(p);
      if (path == null) {
         this.say(sender, "nothing-pending");
         return;
      }

      String text = p.files.get(path);
      if (p.pack.isEmpty()) {
         Sched.run(pl, () -> this.openTry(pl, path, text));
         return;
      }

      this.say(sender, "try-sending");
      Sched.async(() -> {
         String why = dev.tmdevelopment.flaretokens.menu.SkinGate.previewPack(pl, p.pack);
         if (why != null) {
            this.say(sender, "try-no-pack", "{reason}", clean(this.plugin.lang().reason(why)));
         }

         // the client needs a moment to load the pack before the menu is opened
         Sched.later(pl, why == null ? 60L : 1L, () -> this.openTry(pl, path, text));
      });
   }

   private void openTry(Player pl, String path, String text) {
      if (!pl.isOnline()) {
         return;
      }

      if (this.plugin.menus().openPreview(pl, path, text)) {
         this.say(pl, "trying", "{label}", "tokens");
      } else {
         this.say(pl, "try-failed");
      }
   }

   private static final java.util.regex.Pattern PICTURE = java.util.regex.Pattern.compile(
      "assets/flare/[a-z0-9_./-]{1,120}\\.(png|json|mcmeta)|assets/minecraft/(font/default\\.json|models/item/firework_star\\.json|items/firework_star\\.json|lang/[a-z_]{2,8}\\.json)");

   /** The pictures sent with the menus: {"assets/flare/...": base64}. Only the folders of the drawn menus, size-capped. */
   private static Map<String, byte[]> pictures(Object raw, int[] tooBig) {
      Map<String, byte[]> out = new LinkedHashMap<>();
      if (!(raw instanceof Map)) {
         return out;
      }

      long total = 0L;
      for (Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
         String path = String.valueOf(e.getKey());
         if (!PICTURE.matcher(path).matches() || path.contains("..") || !(e.getValue() instanceof String)) {
            continue;
         }

         try {
            byte[] data = java.util.Base64.getDecoder().decode((String) e.getValue());
            // over 2 MB, or past 16 MB in all: left out, and the admin is told how many
            if (data.length > 2097152 || total + data.length > 16777216L) {
               tooBig[0]++;
               continue;
            }

            total += data.length;
            out.put(path, data);
         } catch (IllegalArgumentException ignored) {
            // not base64
         }
      }

      return out;
   }

   /** The folder of the drawn menus' pictures in the pack of FlareCore (next to the tooltip styles), or null. */
   private static File menusFolder() {
      File part = dev.tmdevelopment.flaretokens.menu.SkinGate.packFolder();
      if (part == null) {
         return null;
      }

      File dir = new File(part.getParentFile(), part.getName() + "-menus");
      dir.mkdirs();
      return dir;
   }

   /** A drawn menu was applied while the menu skins are off: they are turned on (the admin asked for a picture). */
   private void skinsOn(CommandSender sender, Map<String, String> files) {
      if (this.plugin.getConfig().getBoolean("menu-skins.enabled", false)) {
         return;
      }

      boolean any = false;
      for (String text : files.values()) {
         if (text != null && text.matches("(?s).*\\n\\s*glyph:\\s*\\S.*")) {
            any = true;
            break;
         }
      }

      if (any && dev.tmdevelopment.flaretokens.config.ConfigWriter.set(this.plugin, "config.yml", "menu-skins.enabled", true)) {
         this.plugin.applyConfig();
         dev.tmdevelopment.flaretokens.menu.SkinGate.configure();
         this.say(sender, "skins-turned-on");
      }
   }

   private static final class Pending {
      final Map<String, String> files = new LinkedHashMap<>();
      /** pictures of the menus for the pack of FlareCore (assets/flare/...) */
      final Map<String, byte[]> pack = new LinkedHashMap<>();
      final long at = System.currentTimeMillis();

      private Pending() {
      }
   }
}
