package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.ConfigWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * /tokens leaderboard | podium | toast | pack. Boards are written into visuals.yml (a block per board), so they can
 * also be changed there by hand and /tokens reload.
 */
public final class VisualsCommand {
   /** balance, the earnings of a period (this one or the one before), the season */
   public static final List<String> RANKINGS = Arrays.asList("balance", "daily", "yesterday", "weekly", "last-week", "monthly", "last-month", "yearly",
      "last-year", "alltime", "season");
   private final FlareTokens plugin;

   public VisualsCommand(FlareTokens plugin) {
      this.plugin = plugin;
   }

   private Visuals v() {
      return this.plugin.visuals();
   }

   private void send(CommandSender s, String key, String... pairs) {
      this.plugin.lang().send(s, key, pairs);
   }

   public static boolean validId(String id) {
      return id != null && id.matches("[A-Za-z0-9_-]{1,32}");
   }

   /** /tokens leaderboard create|move|delete|list|ranking|size|style <id> ... */
   public void leaderboard(CommandSender s, String label, String[] args) {
      String what = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
      String id = args.length > 2 ? args[2] : null;
      ConfigurationSection boards = this.v().config().getConfigurationSection("leaderboards.boards");
      if (what.equals("list")) {
         List<String> ids = this.v().boards().ids("leaderboards");
         this.send(s, "visuals.board-list", "{kind}", this.plugin.lang().raw("gui.opt.leaderboards.name"), "{list}", ids.isEmpty() ? "-" : String.join(", ", ids));
         if (!Need.DISPLAY.ok()) {
            this.send(s, "visuals.board-old", "{version}", Need.DISPLAY.version());
         }

         return;
      }

      if (!validId(id)) {
         this.send(s, "visuals.board-usage", "{label}", label);
         return;
      }

      boolean exists = boards != null && boards.isConfigurationSection(id);
      switch (what) {
         case "create":
         case "move": {
            if (!(s instanceof Player)) {
               this.send(s, "general.players-only");
               return;
            }

            if (what.equals("create") && exists) {
               this.send(s, "visuals.board-exists", "{id}", id);
               return;
            }

            if (what.equals("move") && !exists) {
               this.send(s, "visuals.board-missing", "{id}", id);
               return;
            }

            Location at = ((Player) s).getLocation();
            // wrong values are refused with what is allowed, never turned silently into something else
            if (what.equals("create") && args.length > 3 && !RANKINGS.contains(args[3].toLowerCase(Locale.ROOT))) {
               this.send(s, "visuals.bad-ranking", "{input}", args[3], "{list}", String.join(", ", RANKINGS));
               return;
            }

            if (what.equals("create") && args.length > 4 && !this.validSize(s, args[4])) {
               return;
            }

            String ranking = what.equals("create") && args.length > 3 ? args[3].toLowerCase(Locale.ROOT)
               : (exists ? boards.getString(id + ".ranking", "balance") : "balance");
            int size = what.equals("create") && args.length > 4 ? (int) dev.tmdevelopment.flaretokens.util.Num.parse(args[4]) : (exists ? boards.getInt(id + ".size", 10) : 10);
            if (what.equals("create")) {
               this.switchOn(s, "leaderboards");
            }

            this.writeBoard(id, Boards.place(at.clone().add(0.0, 1.0, 0.0)), ranking, size, exists ? boards.getString(id + ".style", "default") : "default",
               !exists || boards.getBoolean(id + ".enabled", true));
            this.send(s, what.equals("create") ? "visuals.board-created" : "visuals.board-moved", "{id}", id, "{ranking}", this.v().boards().rankingName(ranking));
            if (what.equals("create") && !Need.DISPLAY.ok()) {
               this.send(s, "visuals.board-old", "{version}", Need.DISPLAY.version());
            }

            return;
         }
         case "delete":
         case "remove":
            if (!exists) {
               this.send(s, "visuals.board-missing", "{id}", id);
               return;
            }

            ConfigWriter.block(this.plugin, "visuals.yml", "leaderboards.boards." + id, null);
            this.reload();
            this.send(s, "visuals.board-deleted", "{id}", id);
            return;
         case "columns": {
            if (!exists || args.length < 4) {
               this.send(s, exists ? "visuals.board-usage" : "visuals.board-missing", "{id}", id, "{label}", label);
               return;
            }

            String value = args[3].toLowerCase(Locale.ROOT);
            if (!value.matches("auto|[1-4]")) {
               this.send(s, "visuals.bad-columns", "{input}", args[3]);
               return;
            }

            ConfigWriter.put(this.plugin, "visuals.yml", "leaderboards.boards." + id + ".columns", value.equals("auto") ? (Object) "auto" : (Object) Integer.valueOf(value));
            this.reload();
            this.send(s, "visuals.board-changed", "{id}", id);
            return;
         }
         case "ranking":
         case "size":
         case "style": {
            if (!exists || args.length < 4) {
               this.send(s, exists ? "visuals.board-usage" : "visuals.board-missing", "{id}", id, "{label}", label);
               return;
            }

            String value = args[3].toLowerCase(Locale.ROOT);
            String ranking = boards.getString(id + ".ranking", "balance");
            int size = boards.getInt(id + ".size", 10);
            String style = boards.getString(id + ".style", "default");
            if (what.equals("ranking")) {
               if (!RANKINGS.contains(value)) {
                  this.send(s, "visuals.bad-ranking", "{input}", args[3], "{list}", String.join(", ", RANKINGS));
                  return;
               }

               ranking = value;
            } else if (what.equals("size")) {
               if (!this.validSize(s, value)) {
                  return;
               }

               size = (int) dev.tmdevelopment.flaretokens.util.Num.parse(value);
            } else {
               ConfigurationSection styles = this.v().config().getConfigurationSection("leaderboards.styles");
               if (styles == null || !styles.isConfigurationSection(args[3])) {
                  this.send(s, "visuals.bad-style", "{input}", args[3], "{list}", styles == null ? "default" : String.join(", ", styles.getKeys(false)));
                  return;
               }

               style = args[3];
            }

            this.writeBoard(id, boards.getString(id + ".location", ""), ranking, size, style, boards.getBoolean(id + ".enabled", true));
            this.send(s, "visuals.board-changed", "{id}", id);
            return;
         }
         default:
            this.send(s, "visuals.board-usage", "{label}", label);
      }
   }

   private boolean validSize(CommandSender s, String raw) {
      long n = raw.matches("\\d{1,4}") ? Long.parseLong(raw) : -1L;
      if (n < 1L || n > 100L) {
         this.send(s, "visuals.bad-size", "{input}", raw);
         return false;
      }

      return true;
   }

   public void writeBoard(String id, String location, String ranking, int size, String style, boolean enabled) {
      List<String> b = new ArrayList<>();
      b.add(id + ":");
      b.add("  enabled: " + enabled);
      b.add("  location: \"" + location + "\"");
      b.add("  ranking: " + ranking);
      b.add("  size: " + size);
      b.add("  style: " + style);
      // more groups of places side by side on long boards: auto, 1, 2, 3 or 4
      b.add("  columns: " + this.v().config().getString("leaderboards.boards." + id + ".columns", "auto"));
      ConfigWriter.block(this.plugin, "visuals.yml", "leaderboards.boards." + id, b);
      this.reload();
      this.plugin.tokens().refreshTop();
      this.v().boards().redraw(id);
   }

   /** /tokens podium create|place|title|delete|list|ranking <id> ... */
   public void podium(CommandSender s, String label, String[] args) {
      String what = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "list";
      String id = args.length > 2 ? args[2] : null;
      ConfigurationSection all = this.v().config().getConfigurationSection("podiums.boards");
      if (what.equals("list")) {
         List<String> ids = this.v().boards().ids("podiums");
         this.send(s, "visuals.board-list", "{kind}", this.plugin.lang().raw("gui.opt.podiums.name"), "{list}", ids.isEmpty() ? "-" : String.join(", ", ids));
         if (!Need.MANNEQUIN.ok()) {
            this.send(s, "visuals.podium-old", "{version}", Need.MANNEQUIN.version());
         }

         return;
      }

      if (!validId(id)) {
         this.send(s, "visuals.podium-usage", "{label}", label);
         return;
      }

      ConfigurationSection c = all == null ? null : all.getConfigurationSection(id);
      boolean exists = c != null;
      switch (what) {
         case "create":
         case "place":
         case "title": {
            if (!(s instanceof Player)) {
               this.send(s, "general.players-only");
               return;
            }

            if (what.equals("create") && exists) {
               this.send(s, "visuals.board-exists", "{id}", id);
               return;
            }

            if (!what.equals("create") && !exists) {
               this.send(s, "visuals.board-missing", "{id}", id);
               return;
            }

            if (what.equals("create") && args.length > 3 && !RANKINGS.contains(args[3].toLowerCase(Locale.ROOT))) {
               this.send(s, "visuals.bad-ranking", "{input}", args[3], "{list}", String.join(", ", RANKINGS));
               return;
            }

            Location at = ((Player) s).getLocation();
            // statues look where the admin looks: stand on the block, look at the players
            java.util.Map<String, String> places = new java.util.TreeMap<>();
            String ranking = what.equals("create") && args.length > 3 && RANKINGS.contains(args[3].toLowerCase(Locale.ROOT)) ? args[3].toLowerCase(Locale.ROOT) : "balance";
            String title = null;
            boolean enabled = true;
            if (exists) {
               ranking = c.getString("ranking", "balance");
               enabled = c.getBoolean("enabled", true);
               title = c.getString("title.location", null);
               ConfigurationSection pl = c.getConfigurationSection("places");
               if (pl != null) {
                  for (String k : pl.getKeys(false)) {
                     places.put(k, pl.getString(k));
                  }
               }
            }

            if (what.equals("title")) {
               title = args.length > 3 && args[3].equalsIgnoreCase("auto") ? null : Boards.place(at.clone().add(0.0, 1.0, 0.0));
            } else {
               int n = what.equals("create") ? 1 : (args.length > 3 && args[3].matches("\\d{1,3}") ? Integer.parseInt(args[3]) : -1);
               if (n < 1 || n > 100) {
                  this.send(s, "visuals.podium-usage", "{label}", label);
                  return;
               }

               Location feet = at.getBlock().getLocation().add(0.5, 0.0, 0.5);
               feet.setYaw(Math.round(at.getYaw() / 45.0F) * 45.0F);
               String spot = Boards.place(feet);
               if (!this.freeSpot(s, places, n, feet)) {
                  return;
               }

               places.put(String.valueOf(n), spot);
            }

            if (what.equals("create")) {
               this.switchOn(s, "podiums");
            }

            this.writePodium(id, enabled, ranking, places, title);
            boolean auto = what.equals("title") && title == null;
            this.send(s, what.equals("create") ? "visuals.podium-created" : (what.equals("title") ? (auto ? "visuals.podium-title-auto" : "visuals.podium-title") : "visuals.podium-placed"),
               "{id}", id, "{place}", args.length > 3 ? args[3] : "1", "{label}", label);
            if (what.equals("create") && !Need.MANNEQUIN.ok()) {
               this.send(s, "visuals.podium-old", "{version}", Need.MANNEQUIN.version());
            }

            return;
         }
         case "unplace": {
            int n = args.length > 3 ? (int) dev.tmdevelopment.flaretokens.util.Num.parse(args[3]) : -1;
            if (!exists || n < 1) {
               this.send(s, exists ? "visuals.podium-usage" : "visuals.board-missing", "{id}", id, "{label}", label);
               return;
            }

            java.util.Map<String, String> places = new java.util.TreeMap<>();
            ConfigurationSection pl = c.getConfigurationSection("places");
            if (pl == null || !pl.isSet(String.valueOf(n))) {
               this.send(s, "visuals.no-place", "{id}", id, "{place}", String.valueOf(n));
               return;
            }

            for (String k : pl.getKeys(false)) {
               if (!k.equals(String.valueOf(n))) {
                  places.put(k, pl.getString(k));
               }
            }

            this.writePodium(id, c.getBoolean("enabled", true), c.getString("ranking", "balance"), places, c.getString("title.location", null));
            this.send(s, "visuals.board-changed", "{id}", id);
            return;
         }
         case "tool":
            if (!(s instanceof Player)) {
               this.send(s, "general.players-only");
            } else {
               this.tool((Player) s, id);
            }

            return;
         case "ranking": {
            if (!exists || args.length < 4 || !RANKINGS.contains(args[3].toLowerCase(Locale.ROOT))) {
               this.send(s, exists ? "visuals.podium-usage" : "visuals.board-missing", "{id}", id, "{label}", label);
               return;
            }

            java.util.Map<String, String> places = new java.util.TreeMap<>();
            ConfigurationSection pl = c.getConfigurationSection("places");
            if (pl != null) {
               for (String k : pl.getKeys(false)) {
                  places.put(k, pl.getString(k));
               }
            }

            this.writePodium(id, c.getBoolean("enabled", true), args[3].toLowerCase(Locale.ROOT), places, c.getString("title.location", null));
            this.send(s, "visuals.board-changed", "{id}", id);
            return;
         }
         case "delete":
         case "remove":
            if (!exists) {
               this.send(s, "visuals.board-missing", "{id}", id);
               return;
            }

            ConfigWriter.block(this.plugin, "visuals.yml", "podiums.boards." + id, null);
            this.reload();
            this.send(s, "visuals.board-deleted", "{id}", id);
            return;
         default:
            this.send(s, "visuals.podium-usage", "{label}", label);
      }
   }

   /** Two places on the same block would put two statues into each other. */
   private boolean freeSpot(CommandSender s, java.util.Map<String, String> places, int n, Location feet) {
      for (java.util.Map.Entry<String, String> e : places.entrySet()) {
         Location o = Boards.place(e.getValue());
         if (!e.getKey().equals(String.valueOf(n)) && o != null && o.getWorld().equals(feet.getWorld()) && o.getBlockX() == feet.getBlockX()
            && o.getBlockY() == feet.getBlockY() && o.getBlockZ() == feet.getBlockZ()) {
            this.send(s, "visuals.place-taken", "{place}", e.getKey());
            return false;
         }
      }

      return true;
   }

   /** The podium tool: right click a block to put the next place on it, the statue facing you. */
   public void tool(Player p, String id) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(p)) {
         return;
      }
      org.bukkit.inventory.ItemStack wand = dev.tmdevelopment.flaretokens.util.ItemSpec.simple("BLAZE_ROD",
         this.plugin.lang().raw("visuals.tool-name").replace("{id}", id), this.plugin.lang().lines("visuals.tool-lore")).buildReal(x -> x.replace("{id}", id));
      org.bukkit.inventory.meta.ItemMeta m = wand.getItemMeta();
      dev.tmdevelopment.flaretokens.util.ItemTags.set(m, "podium-tool", id);
      wand.setItemMeta(m);
      p.getInventory().addItem(wand);
      this.send(p, "visuals.tool-given", "{id}", id);
   }

   /** A right click with the tool: the next free place of the podium on the block above the clicked one. */
   public void toolPlace(Player p, String id, org.bukkit.block.Block clicked) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(p)) {
         return;
      }
      ConfigurationSection c = this.v().config().getConfigurationSection("podiums.boards." + id);
      java.util.Map<String, String> places = new java.util.TreeMap<>();
      if (c != null && c.getConfigurationSection("places") != null) {
         for (String k : c.getConfigurationSection("places").getKeys(false)) {
            places.put(k, c.getString("places." + k));
         }
      }

      int n = 1;
      while (places.containsKey(String.valueOf(n))) {
         n++;
      }

      Location feet = clicked.getLocation().add(0.5, 1.0, 0.5);
      // the statue looks at the admin who placed it
      feet.setYaw(Math.round((p.getLocation().getYaw() + 180.0F) / 45.0F) * 45.0F);
      if (!this.freeSpot(p, places, n, feet)) {
         return;
      }

      places.put(String.valueOf(n), Boards.place(feet));
      if (c == null) {
         this.switchOn(p, "podiums");
      }

      this.writePodium(id, c == null || c.getBoolean("enabled", true), c == null ? "balance" : c.getString("ranking", "balance"), places,
         c == null ? null : c.getString("title.location", null));
      this.send(p, "visuals.podium-placed", "{id}", id, "{place}", String.valueOf(n));
   }

   public void writePodium(String id, boolean enabled, String ranking, java.util.Map<String, String> places, String titleLocation) {
      List<String> b = new ArrayList<>();
      b.add(id + ":");
      b.add("  enabled: " + enabled);
      b.add("  ranking: " + ranking);
      // what the commands do not change stays as it is: the style and the title written by hand
      ConfigurationSection old = this.v().config().getConfigurationSection("podiums.boards." + id);
      b.add("  style: " + (old == null ? "default" : old.getString("style", "default")));
      ConfigurationSection oldTitle = old == null ? null : old.getConfigurationSection("title");
      if (titleLocation != null || oldTitle != null) {
         b.add("  title:");
         if (titleLocation != null) {
            b.add("    location: \"" + titleLocation + "\"");
         }

         if (oldTitle != null) {
            for (String k : oldTitle.getKeys(false)) {
               if (!k.equals("location")) {
                  Object v = oldTitle.get(k);
                  b.add("    " + k + ": " + (v instanceof String ? "\"" + ((String) v).replace("\"", "\\\"") + "\"" : String.valueOf(v)));
               }
            }
         }
      }

      b.add("  places:");
      for (java.util.Map.Entry<String, String> e : places.entrySet()) {
         b.add("    \"" + e.getKey() + "\": \"" + e.getValue() + "\"");
      }

      ConfigWriter.block(this.plugin, "visuals.yml", "podiums.boards." + id, b);
      this.reload();
      this.plugin.tokens().refreshTop();
      this.v().boards().redraw(id);
   }

   /** /tokens toast <player> <text...>: shows a toast (to try texts and icons). */
   public void toast(CommandSender s, String label, String[] args) {
      if (args.length < 3) {
         this.send(s, "visuals.toast-usage", "{label}", label);
         return;
      }

      Player p = org.bukkit.Bukkit.getPlayerExact(args[1]);
      if (p == null) {
         this.send(s, "general.player-offline", "{target}", args[1]);
         return;
      }

      if (!this.v().toasts().on()) {
         this.send(s, "visuals.toast-off");
         return;
      }

      String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
      String icon = this.v().config().getString("toasts.milestones.icon", "GOLD_INGOT");
      if (text.startsWith("[") && text.indexOf(']') > 1) {
         icon = text.substring(1, text.indexOf(']'));
         text = text.substring(text.indexOf(']') + 1).trim();
         if (org.bukkit.Material.matchMaterial(icon) == null) {
            this.send(s, "visuals.bad-item", "{input}", icon);
            return;
         }
      }

      this.v().toasts().show(p, icon, text, this.v().config().getString("toasts.milestones.frame", "goal"));
      this.send(s, "visuals.toast-sent", "{player}", p.getName());
   }

   /** /tokens pack: writes the resource pack files again and says where they are. */
   public void pack(CommandSender s) {
      if (s instanceof Player && dev.tmdevelopment.flaretokens.feature.Showcase.deny((Player)s)) {
         return;
      }
      java.io.File zip = this.v().writePack();
      String sha1 = "?";
      try {
         byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(java.nio.file.Files.readAllBytes(zip.toPath()));
         StringBuilder b = new StringBuilder();
         for (byte x : h) {
            b.append(String.format("%02x", x));
         }

         sha1 = b.toString();
      } catch (Exception ignored) {
      }

      this.send(s, "visuals.pack-written", "{sha1}", sha1, "{zip}", "plugins/" + this.plugin.getDataFolder().getName() + "/" + zip.getName(),
         "{folder}", "plugins/" + this.plugin.getDataFolder().getName() + "/resourcepack/");
   }

   /** Everything starts off: making a board is the admin asking for it, so that part turns on. */
   private void switchOn(CommandSender s, String kind) {
      if (!this.v().config().getBoolean(kind + ".enabled", false)) {
         ConfigWriter.put(this.plugin, "visuals.yml", kind + ".enabled", true);
         this.send(s, "visuals.turned-on", "{kind}", this.plugin.lang().raw("gui.opt." + kind + ".name"));
      }
   }

   private void reload() {
      this.v().load();
   }
}
