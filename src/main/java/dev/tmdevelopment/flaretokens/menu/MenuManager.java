package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import org.bukkit.inventory.ItemStack;
import dev.tmdevelopment.flaretokens.config.YamlKeeper;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Headers;
import dev.tmdevelopment.flaretokens.util.J8;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;

public final class MenuManager {
   public static final List<String> BUILTIN = Collections.unmodifiableList(Arrays.asList("tokens", "top", "quests", "history", "confirm"));
   private final FlareTokens plugin;
   private final Map<String, MenuDef> shops = new LinkedHashMap<>();
   private final Map<String, MenuDef> builtins = new LinkedHashMap<>();
   private final Map<UUID, MenuSession> open = new ConcurrentHashMap<>();
   private final Map<String, String> active = new ConcurrentHashMap<>();
   private final List<Command> registered = new ArrayList<>();
   private Sched.Task ticker;
   private YamlConfiguration shopTexts;

   public MenuManager(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public File shopDir() {
      return new File(this.plugin.getDataFolder(), "shops");
   }

   public File menuDir() {
      return new File(this.plugin.getDataFolder(), "menus");
   }

   public void load() {
      this.shops.clear();
      this.builtins.clear();
      this.shopTexts = this.resource("shop-texts.yml");
      File dir = this.shopDir();
      if (!dir.exists()) {
         for (String f : new String[]{"main", "ranks", "items"}) {
            this.plugin.saveResource("shops/" + f + ".yml", false);
         }
      }

      this.loadShops(dir, "");
      this.loadBuiltins();
      this.registerCommands();
      if (this.ticker != null) {
         this.ticker.cancel();
      }

      long every = Math.max(5L, this.plugin.getConfig().getLong("shop.update-ticks", 20L));
      this.ticker = Sched.timer(every, every, () -> {
         for (MenuSession s : new ArrayList<>(this.open.values())) {
            if (!s.player().isOnline()) {
               this.open.remove(s.player().getUniqueId());
            } else {
               Sched.run(s.player(), () -> {
                  try {
                     s.tick();
                  } catch (Throwable var3) {
                     this.plugin.getLogger().warning("Error updating menu " + s.def.id + ": " + var3.getMessage());
                  }
               });
            }
         }
      });
   }

   public String resetDefaults() throws IOException {
      String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
      File backup = new File(this.plugin.getDataFolder(), "menus-backup-" + stamp);
      String[] files = new String[]{
         "menus/tokens.yml",
         "menus/top.yml",
         "menus/quests.yml",
         "menus/history.yml",
         "menus/confirm.yml",
         "shops/main.yml",
         "shops/ranks.yml",
         "shops/items.yml"
      };

      for (String path : files) {
         File src = new File(this.plugin.getDataFolder(), path);
         if (src.exists()) {
            File dst = new File(backup, path);
            File parent = dst.getParentFile();
            if (!parent.exists() && !parent.mkdirs()) {
               throw new IOException("cannot create " + parent.getName());
            }

            Files.copy(src.toPath(), dst.toPath());
         }
      }

      for (String pathx : files) {
         this.plugin.saveResource(pathx, true);
      }

      this.load();
      return backup.getName();
   }

   private void loadShops(File dir, String prefix) {
      File[] files = dir.listFiles();
      if (files != null) {
         Arrays.sort((Object[])files);

         for (File f : files) {
            if (f.isDirectory()) {
               if (!f.getName().startsWith(".")) {
                  this.loadShops(f, prefix);
               }
            } else {
               String n = f.getName();
               if (n.toLowerCase(Locale.ROOT).endsWith(".yml")) {
                  String id = n.substring(0, n.length() - 4);
                  YamlConfiguration yml = this.read(f, "shops/" + n);
                  if (yml != null) {
                     try {
                        this.shops.put(id.toLowerCase(Locale.ROOT), MenuDef.load(id, f, false, yml, this.shopTexts(), this.plugin.getLogger()));
                     } catch (Throwable var12) {
                        this.plugin.getLogger().warning("Could not load shops/" + n + ": " + var12.getMessage());
                     }
                  }
               }
            }
         }
      }
   }

   private void loadBuiltins() {
      File dir = this.menuDir();
      if (!dir.exists() && !dir.mkdirs()) {
         this.plugin.getLogger().warning("Could not create the menus folder");
      }

      for (String id : BUILTIN) {
         File f = new File(dir, id + ".yml");
         if (!f.exists()) {
            this.plugin.saveResource("menus/" + id + ".yml", false);
         }

         Headers.sync(this.plugin, f, "menus/" + id + ".yml");
         YamlConfiguration yml = this.read(f, "menus/" + id + ".yml");
         YamlConfiguration def = this.resource("menus/" + id + ".yml");
         boolean broken = yml == null;
         if (broken) {
            yml = def == null ? new YamlConfiguration() : def;
         } else if (def != null && this.complete(id, yml, def)) {
            this.save(f, "menus/" + id + ".yml", yml);
         }

         ConfigurationSection texts = def == null ? null : def.getConfigurationSection("texts");
         MenuDef loaded = MenuDef.load(id, f, true, yml, texts, this.plugin.getLogger());
         loaded.broken = broken;
         this.builtins.put(id, loaded);
      }
   }

   /** Default elements every menu of 4.1.1 had: on a server coming from 4.1.1, one of these that is missing was removed by the admin. */
   private static final Map<String, List<String>> OFFERED_411 = new HashMap<>();

   static {
      OFFERED_411.put("tokens", Arrays.asList("balance", "shop", "top", "history", "daily", "close"));
      OFFERED_411.put("top", Arrays.asList("entries", "back"));
      OFFERED_411.put("history", Arrays.asList("info", "entries", "previous", "back", "next"));
      OFFERED_411.put("confirm", Arrays.asList("product", "confirm", "cancel"));
      OFFERED_411.put("admin", new ArrayList<>());
   }

   /**
    * New default elements reach the menu files of the server, once: data/menus-offered.yml remembers the elements already
    * offered, so one the admin removed never comes back. An element goes on its own slot when that is free and inside
    * the menu; otherwise on the free slot of the menu closest to it; with no free slot it is left out (console note).
    */
   private boolean complete(String id, YamlConfiguration yml, YamlConfiguration def) {
      boolean changed = false;
      File offeredFile = new File(new File(this.plugin.getDataFolder(), "data"), "menus-offered.yml");
      YamlConfiguration offeredYml = YamlConfiguration.loadConfiguration(offeredFile);
      Set<String> offered = new HashSet<>();
      boolean known = offeredYml.isList(id);
      if (known) {
         offered.addAll(offeredYml.getStringList(id));
      } else {
         // first start of this version: the file came from an older one
         List<String> old = OFFERED_411.get(id);
         if (old != null) {
            offered.addAll(old);
         }
      }

      ConfigurationSection els = def.getConfigurationSection("elements");
      int size = yml.isSet("rows") ? yml.getInt("rows") * 9 : (yml.isSet("size") ? yml.getInt("size") : (def.isSet("rows") ? def.getInt("rows") * 9 : def.getInt("size", 27)));
      size = Math.max(9, Math.min(54, size));
      if (els != null) {
         Set<Integer> used = new HashSet<>();
         Set<Integer> deco = new HashSet<>();
         ConfigurationSection mine = yml.getConfigurationSection("elements");
         if (mine != null) {
            for (String k : mine.getKeys(false)) {
               offered.add(k);
               used.addAll(MenuDef.parseSlots(mine.get(k + ".slots"), 54));
               used.addAll(MenuDef.parseSlots(mine.get(k + ".slot"), 54));
            }
         }

         List<?> decos = yml.getList("decorations");
         if (decos != null) {
            for (Object o : decos) {
               if (o instanceof Map) {
                  deco.addAll(MenuDef.parseSlots(((Map<?, ?>)o).get("slots"), 54));
                  deco.addAll(MenuDef.parseSlots(((Map<?, ?>)o).get("slot"), 54));
               }
            }
         }

         for (String key : els.getKeys(false)) {
            if (yml.isConfigurationSection("elements." + key) || offered.contains(key)) {
               offered.add(key);
               continue;
            }

            offered.add(key);
            List<Integer> slots = new ArrayList<>(MenuDef.parseSlots(els.get(key + ".slots"), 54));
            slots.addAll(MenuDef.parseSlots(els.get(key + ".slot"), 54));
            if (slots.isEmpty()) {
               // an element without slots (e.g. lists drawn by the menu itself)
               yml.set("elements." + key, els.getConfigurationSection(key));
               changed = true;
               continue;
            }

            boolean fits = true;
            for (int sl : slots) {
               if (sl >= size || used.contains(sl)) {
                  fits = false;
               }
            }

            if (fits) {
               used.addAll(slots);
               yml.set("elements." + key, els.getConfigurationSection(key));
               changed = true;
            } else if (slots.size() == 1) {
               int want = slots.get(0);
               int best = -1;
               int bestDist = Integer.MAX_VALUE;
               for (int sl = 0; sl < size; sl++) {
                  if (used.contains(sl) || deco.contains(sl)) {
                     continue;
                  }

                  int row = Math.min(want / 9, size / 9 - 1);
                  int d = Math.abs(sl / 9 - row) * 9 + Math.abs(sl % 9 - want % 9);
                  if (d < bestDist) {
                     bestDist = d;
                     best = sl;
                  }
               }

               if (best >= 0) {
                  used.add(best);
                  yml.set("elements." + key, els.getConfigurationSection(key));
                  yml.set("elements." + key + ".slots", null);
                  yml.set("elements." + key + ".slot", best);
                  changed = true;
               } else {
                  this.plugin.getLogger().info("menus/" + id + ".yml: no free slot for the new button '" + key + "'. Add it with /tokens editor " + id + " if you want it.");
               }
            } else {
               this.plugin.getLogger().info("menus/" + id + ".yml: the new element '" + key + "' does not fit. Add it with /tokens editor " + id + " if you want it.");
            }
         }
      }

      List<String> keep = new ArrayList<>(offered);
      Collections.sort(keep);
      if (!known || !new HashSet<>(offeredYml.getStringList(id)).equals(offered)) {
         offeredYml.set(id, keep);
         try {
            offeredFile.getParentFile().mkdirs();
            offeredYml.options().header("Default menu elements already offered to this server (FlareTokens). An element removed from a menu is not added again. Do not edit.");
            offeredYml.save(offeredFile);
         } catch (IOException e) {
            this.plugin.getLogger().warning("Could not save data/menus-offered.yml: " + e.getMessage());
         }
      }

      ConfigurationSection ts = def.getConfigurationSection("texts");
      if (ts != null) {
         for (String k : ts.getKeys(true)) {
            if (!ts.isConfigurationSection(k) && !yml.isSet("texts." + k)) {
               yml.set("texts." + k, ts.get(k));
               changed = true;
            }
         }
      }

      for (String kx : new String[]{"enabled", "open-commands", "open-permission"}) {
         if (!yml.isSet(kx) && def.isSet(kx)) {
            yml.set(kx, def.get(kx));
            changed = true;
         }
      }

      return changed;
   }

   YamlConfiguration read(File f, String name) {
      YamlConfiguration y = new YamlConfiguration();

      try {
         y.load(f);
         return y;
      } catch (InvalidConfigurationException var5) {
         this.plugin.getLogger().warning(name + " has a mistake and was not loaded: " + firstLine(var5.getMessage()));
      } catch (Exception var6) {
         this.plugin.getLogger().warning("Could not read " + name + ": " + var6.getMessage());
      }

      return null;
   }

   private static String firstLine(String s) {
      if (s == null) {
         return "?";
      } else {
         String t = s.replace("\r", "");
         int nl = t.indexOf(10);
         String first = nl < 0 ? t : t.substring(0, nl);
         Matcher m = Pattern.compile("line (\\d+)").matcher(t);
         return m.find() ? "line " + m.group(1) + ": " + first : first;
      }
   }

   private ConfigurationSection shopTexts() {
      return this.shopTexts == null ? null : this.shopTexts.getConfigurationSection("texts");
   }

   YamlConfiguration resource(String path) {
      try {
         InputStream in = this.plugin.getResource(path);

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

   void save(File f, String resource, YamlConfiguration yml) {
      if (f.isFile()) {
         try {
            String old = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            String patched = YamlKeeper.patch(old, yml);
            if (patched != null) {
               if (!patched.equals(old.replace("\r\n", "\n"))) {
                  J8.write(f.toPath(), patched, StandardCharsets.UTF_8);
               }

               return;
            }
         } catch (Exception var8) {
         }
      }

      String header = Headers.of(this.plugin, resource);
      String body = Headers.split(yml.saveToString())[1];

      try {
         J8.write(f.toPath(), header + body, StandardCharsets.UTF_8);
      } catch (Exception var7) {
         this.plugin.getLogger().severe("Could not save " + f.getName() + ": " + var7.getMessage());
      }
   }

   public MenuDef save(MenuDef def) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return def;
      }
      if (def.broken) {
         return def;
      } else {
         String resource = def.builtin ? "menus/" + def.id + ".yml" : "shops/main.yml";
         this.save(def.file, resource, def.yaml);
         YamlConfiguration yml = this.read(def.file, def.file.getName());
         if (yml == null) {
            return def;
         } else {
            ConfigurationSection texts = def.builtin
               ? (this.resource("menus/" + def.id + ".yml") == null ? null : this.resource("menus/" + def.id + ".yml").getConfigurationSection("texts"))
               : this.shopTexts();
            MenuDef fresh = MenuDef.load(def.id, def.file, def.builtin, yml, texts, this.plugin.getLogger());
            if (def.builtin) {
               this.builtins.put(def.id, fresh);
            } else {
               this.shops.put(def.id.toLowerCase(Locale.ROOT), fresh);
            }

            // the server's command list changes only when the open commands do (every change would rebuild it for all players)
            if (!fresh.openCommands().equals(def.openCommands())) {
               this.registerCommands();
            }

            return fresh;
         }
      }
   }

   public MenuDef create(String name) {
      String id = name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
      if (!id.isEmpty() && !this.shops.containsKey(id) && !BUILTIN.contains(id)) {
         File f = new File(this.shopDir(), id + ".yml");
         if (f.exists()) {
            return null;
         } else {
            YamlConfiguration yml = new YamlConfiguration();
            yml.set("enabled", true);
            yml.set("title", "<gradient:#8e2de2:#c471f5><bold>" + id.toUpperCase(Locale.ROOT) + "</bold></gradient>");
            yml.set("rows", 3);
            yml.set("open-commands", new ArrayList());
            yml.set("open-permission", "");
            yml.createSection("items");
            yml.set("decorations", new ArrayList());
            if (this.shopTexts != null && this.shopTexts.isConfigurationSection("texts")) {
               yml.set("texts", this.shopTexts.getConfigurationSection("texts"));
            }

            this.save(f, "shops/main.yml", yml);
            MenuDef def = MenuDef.load(id, f, false, yml, this.shopTexts(), this.plugin.getLogger());
            this.shops.put(id, def);
            return def;
         }
      } else {
         return null;
      }
   }

   public Collection<String> names() {
      List<String> out = new ArrayList<>();

      for (MenuDef m : this.shops.values()) {
         out.add(m.id());
      }

      return out;
   }

   public int size() {
      return this.shops.size();
   }

   public MenuDef get(String name) {
      return name == null ? null : this.shops.get(name.toLowerCase(Locale.ROOT));
   }

   public MenuDef def(String name) {
      if (name == null) {
         return null;
      } else {
         MenuDef d = this.shops.get(name.toLowerCase(Locale.ROOT));
         return d != null ? d : this.builtins.get(name.toLowerCase(Locale.ROOT));
      }
   }

   public Collection<MenuDef> shops() {
      return Collections.unmodifiableCollection(this.shops.values());
   }

   public MenuDef builtin(String id) {
      return this.builtins.get(id);
   }

   public String mainShop() {
      return this.plugin.getConfig().getString("shop.main-shop", "main");
   }

   public boolean canOpen(CommandSender s, String what) {
      if (s.hasPermission("flaretokens.admin")) {
         return true;
      } else {
         return !this.plugin.getConfig().getBoolean("player-access." + what, true) ? false : s.hasPermission("flaretokens.command." + what);
      }
   }

   private static String accessOf(String builtinId) {
      switch (builtinId) {
         case "tokens":
            return "menu";
         case "top":
            return "top";
         case "history":
            return "history";
         case "quests":
            return "quests";
         default:
            return "shop";
      }
   }

   public boolean open(Player p, String name, boolean check) {
      return this.open(p, name, check, null);
   }

   static String nextPeriod;

   public boolean openTop(Player p, String period) {
      // the period is set before the first draw: the title and the items are right from the start
      nextPeriod = period == null || period.equals("all") ? null : period;
      try {
         return this.open(p, "top", true);
      } finally {
         nextPeriod = null;
      }
   }

   /**
    * A menu not saved yet (from the web editor), opened only for this player: "Try" before "Apply".
    * path: menus/<id>.yml or shops/<id>.yml; text: its YAML. False when it cannot be read.
    */
   public boolean openPreview(Player p, String path, String text) {
      try {
         YamlConfiguration yml = new YamlConfiguration();
         yml.loadFromString(text);
         boolean builtin = path.startsWith("menus/");
         String id = path.replaceAll("^.*/", "").replaceAll("\\.ya?ml$", "");
         if (builtin && (id.equals("history") || id.equals("confirm"))) {
            return false;
         }

         ConfigurationSection texts = builtin
            ? (this.resource("menus/" + id + ".yml") == null ? null : this.resource("menus/" + id + ".yml").getConfigurationSection("texts"))
            : this.shopTexts();
         MenuDef def = MenuDef.load(id, new java.io.File(this.plugin.getDataFolder(), path), builtin, yml, texts, this.plugin.getLogger());
         MenuSession session = new MenuSession(def, p, null);
         this.show(p, session);
         session.loadCounters();
         return true;
      } catch (Exception e) {
         return false;
      }
   }

   public boolean open(Player p, String name, boolean check, MenuSession parent) {
      MenuDef menu = this.def(name);
      if (menu == null) {
         this.plugin.lang().send(p, "shop.not-found", "{shop}", name == null ? "" : name);
         return false;
      } else if (menu.builtin && menu.id.equals("history")) {
         return this.openHistory(p, p.getUniqueId(), p.getName(), parent);
      } else if (menu.builtin && menu.id.equals("confirm")) {
         return false;
      } else if (!menu.builtin && !this.plugin.getConfig().getBoolean("shop.enabled", true) && !p.hasPermission("flaretokens.admin")) {
         this.plugin.lang().send(p, "shop.disabled");
         return false;
      } else if (!menu.enabled && !p.hasPermission("flaretokens.admin")) {
         this.plugin.lang().send(p, "shop.disabled");
         return false;
      } else if (check && !this.gate(p, menu)) {
         return false;
      } else {
         if (menu.builtin && "top".equals(menu.id)) {
            this.plugin.tokens().refreshTop();
         }

         MenuSession session = new MenuSession(menu, p, parent);
         this.show(p, session);
         session.loadCounters();
         if (!menu.openActions.isEmpty()) {
            Actions.run(p, menu.openActions, session.context());
         }

         return true;
      }
   }

   private boolean gate(Player p, MenuDef menu) {
      Actions.Context ctx = new Actions.Context("shop " + menu.id(), null, "{menu}", menu.id());
      if (!this.canOpen(p, menu.builtin ? accessOf(menu.id) : "shop")) {
         this.plugin.lang().send(p, "general.no-permission");
         return false;
      } else if (menu.permission != null && !p.hasPermission(menu.permission) && !p.hasPermission("flaretokens.admin")) {
         if (menu.denyActions.isEmpty()) {
            this.plugin.lang().send(p, "general.no-permission");
         } else {
            Actions.run(p, menu.denyActions, ctx);
         }

         return false;
      } else if (!Actions.check(p, menu.openRequirements, ctx)) {
         if (menu.denyActions.isEmpty()) {
            this.plugin.lang().send(p, "shop.requirements");
         } else {
            Actions.run(p, menu.denyActions, ctx);
         }

         return false;
      } else {
         return true;
      }
   }

   private void show(Player p, MenuSession session) {
      if (session.anvil) {
         // the game's own anvil: open it first (its inventory comes with it), then put the items in
         this.open.put(p.getUniqueId(), session);
         if (session.top() == null || !this.isOpenNow(p, session)) {
            session.openAnvil();
         }

         this.open.put(p.getUniqueId(), session);
         session.render();
         ItemStack r = session.top() == null ? null : session.top().getItem(2);
         session.anvilResult = r == null ? null : r.clone();
         Actions.sound(p, "sounds.open-shop");
         return;
      }

      session.render();
      this.open.put(p.getUniqueId(), session);
      p.openInventory(session.getInventory());
      this.open.put(p.getUniqueId(), session);
      Actions.sound(p, "sounds.open-shop");
   }

   public void openLater(Player p, String name, MenuSession parent) {
      Sched.next(p, () -> {
         if (p.isOnline()) {
            this.open(p, name, true, parent);
         }
      });
   }

   public MenuSession reopen(Player p, MenuSession s) {
      if (s.def.builtin && s.def.id.equals("history")) {
         this.show(p, s);
         this.loadHistory(s);
         return s;
      } else {
         MenuDef now = this.def(s.def.id);
         if (now != null && now != s.def) {
            MenuSession fresh = new MenuSession(now, p, s.parent);
            this.show(p, fresh);
            fresh.loadCounters();
            return fresh;
         } else {
            this.show(p, s);
            s.loadCounters();
            return s;
         }
      }
   }

   boolean openConfirm(MenuSession shop, MenuItem item, long price, int qty) {
      MenuDef menu = this.builtins.get("confirm");
      if (menu != null && menu.enabled) {
         MenuSession s = new MenuSession(menu, shop.player, shop);
         s.pendingItem = item;
         s.pendingFrom = shop;
         s.pendingPrice = price;
         s.pendingQty = qty;
         Sched.next(shop.player, () -> {
            if (shop.player.isOnline()) {
               this.show(shop.player, s);
            }
         });
         return true;
      } else {
         return false;
      }
   }

   public boolean openHistory(Player viewer, UUID target, String name, MenuSession parent) {
      MenuDef menu = this.builtins.get("history");
      if (menu == null) {
         return false;
      } else {
         boolean own = viewer.getUniqueId().equals(target);
         if (own ? this.canOpen(viewer, "history") : viewer.hasPermission("flaretokens.command.history.others") || viewer.hasPermission("flaretokens.admin")) {
            if (!menu.enabled && !viewer.hasPermission("flaretokens.admin")) {
               this.plugin.lang().send(viewer, "shop.disabled");
               return false;
            } else {
               MenuSession s = new MenuSession(menu, viewer, parent);
               s.target = target;
               s.targetName = name;
               // opened once, already "loading"; the lines arrive in the same screen
               s.loading = true;
               Sched.next(viewer, () -> {
                  if (viewer.isOnline()) {
                     this.show(viewer, s);
                     this.loadHistory(s, false);
                  }
               });
               return true;
            }
         } else {
            this.plugin.lang().send(viewer, "general.no-permission");
            return false;
         }
      }
   }

   void loadHistory(MenuSession s) {
      this.loadHistory(s, true);
   }

   void loadHistory(MenuSession s, boolean drawLoading) {
      int size = Math.max(1, Builtins.pageSize(s));
      s.loading = true;
      if (drawLoading && this.isOpen(s.player, s)) {
         s.render();
      }

      Sched.on(s.player, this.plugin.tokens().history(s.target, s.page * size, size + 1)).whenComplete((list, error) -> {
         s.entries = list == null ? Collections.emptyList() : list;
         s.loading = false;
         if (s.player.isOnline() && this.isOpen(s.player, s)) {
            s.render();
            s.retitle();
         }
      });
      if (Compat.canRetitle()) {
         Sched.on(s.player, this.plugin.tokens().historyCount(s.target)).whenComplete((n, error) -> {
            if (n != null) {
               s.total = n;
               if (s.player.isOnline() && this.isOpen(s.player, s)) {
                  s.retitle();
               }
            }
         });
      }
   }

   /** The player is looking at that session's anvil right now. */
   private boolean isOpenNow(Player p, MenuSession s) {
      try {
         Object view = p.getOpenInventory();
         Object top = view.getClass().getMethod("getTopInventory").invoke(view);
         return top != null && (top == s.top() || top.equals(s.top()));
      } catch (Throwable var5) {
         return false;
      }
   }

   public boolean isOpen(Player p, MenuSession s) {
      return this.open.get(p.getUniqueId()) == s;
   }

   MenuSession session(Player p) {
      return this.open.get(p.getUniqueId());
   }

   void closed(Player p, MenuSession s) {
      this.open.remove(p.getUniqueId(), s);
   }

   public void renderAll() {
      for (MenuSession s : new ArrayList<>(this.open.values())) {
         if (s.player().isOnline()) {
            Sched.run(s.player(), s::render);
         }
      }
   }

   public void closeAll() {
      for (MenuSession s : new ArrayList<>(this.open.values())) {
         this.close(s.player());
      }

      this.open.clear();

      for (Player p : Bukkit.getOnlinePlayers()) {
         try {
            InventoryHolder h = Compat.topHolder(p);
            if (h instanceof Gui || h instanceof EditorSession) {
               this.close(p);
            }
         } catch (Throwable var4) {
         }
      }
   }

   private void close(Player p) {
      try {
         if (Sched.FOLIA && this.plugin.isEnabled() && !Sched.owns(p)) {
            Sched.run(p, p::closeInventory);
         } else {
            p.closeInventory();
         }
      } catch (Throwable var3) {
      }
   }

   public void shutdown() {
      if (this.ticker != null) {
         this.ticker.cancel();
      }

      this.closeAll();
      this.unregisterCommands();
   }

   private void registerCommands() {
      this.unregisterCommands();
      Map<String, String> wanted = new HashMap<>();
      Object main = this.plugin.getConfig().get("shop.open-command");

      for (String c : main instanceof List
         ? this.plugin.getConfig().getStringList("shop.open-command")
         : (main == null ? Collections.<String>emptyList() : Collections.<String>singletonList(String.valueOf(main)))) {
         put(wanted, c, this.mainShop());
      }

      for (MenuDef m : this.shops.values()) {
         for (String c : m.openCommands()) {
            put(wanted, c, m.id());
         }
      }

      for (MenuDef m : this.builtins.values()) {
         for (String c : m.openCommands()) {
            put(wanted, c, m.id());
         }
      }

      this.active.clear();
      this.active.putAll(wanted);
      if (wanted.isEmpty()) {
         Compat.syncCommands();
      } else {
         for (Entry<String, String> e : wanted.entrySet()) {
            final String label = e.getKey();
            String target = e.getValue();
            Command cmd = new Command(label, "Opens the " + target + " menu", "/" + label, new ArrayList()) {
               public boolean execute(CommandSender sender, String l, String[] args) {
                  if (!(sender instanceof Player)) {
                     MenuManager.this.plugin.lang().send(sender, "general.players-only");
                     return true;
                  } else {
                     String now = MenuManager.this.active.get(label);
                     if (now == null) {
                        sender.sendMessage(MenuManager.unknownCommand());
                        return true;
                     } else {
                        MenuDef d = MenuManager.this.def(now);
                        if (d != null && !d.builtin && !MenuManager.this.canOpen(sender, "shop")) {
                           MenuManager.this.plugin.lang().send(sender, "general.no-permission");
                           return true;
                        } else {
                           MenuManager.this.open((Player)sender, now, true);
                           return true;
                        }
                     }
                  }
               }
            };

            try {
               Compat.commandMap().register("flaretokens", cmd);
               this.registered.add(cmd);
            } catch (Throwable var10) {
               this.plugin.getLogger().warning("Could not register /" + label + ": " + var10.getMessage());
            }
         }

         Compat.syncCommands();
      }
   }

   private static String unknownCommand() {
      try {
         String m = Bukkit.spigot().getConfig().getString("messages.unknown-command");
         if (m != null) {
            return ChatColor.translateAlternateColorCodes('&', m);
         }
      } catch (Throwable var1) {
      }

      return "Unknown command. Type \"/help\" for help.";
   }

   private static void put(Map<String, String> map, String cmd, String shop) {
      if (cmd != null) {
         String c = cmd.trim().toLowerCase(Locale.ROOT);
         if (c.startsWith("/")) {
            c = c.substring(1);
         }

         if (!c.isEmpty() && !c.contains(" ")) {
            map.putIfAbsent(c, shop);
         }
      }
   }

   private void unregisterCommands() {
      for (Command c : this.registered) {
         Compat.removeKnown(c);
      }

      this.registered.clear();
   }
}
