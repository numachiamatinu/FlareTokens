package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import dev.tmdevelopment.flaretokens.util.Ver;
import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;

/**
 * The visuals of visuals.yml: toasts, tooltip styles, dialog windows, floating leaderboards and podiums. Each one says
 * what it needs ({@link Need}) and falls back to what the server can do, so the same file works on every version.
 */
public final class Visuals implements Listener {
   /** The client languages the toast header is written for (the header is one text for all of them). */
   private static final String[] LOCALES = {"en_us", "en_gb", "it_it", "ro_ro", "de_de", "es_es", "es_mx", "fr_fr", "fr_ca", "pt_br", "pt_pt",
      "nl_nl", "pl_pl", "ru_ru", "uk_ua", "tr_tr", "id_id", "ja_jp", "ko_kr", "zh_cn", "zh_tw"};
   private final FlareTokens plugin;
   private YamlConfiguration config = new YamlConfiguration();
   private final Toasts toasts;
   private final Tooltips tooltips;
   private final Boards boards;
   private final Flows flows;
   private Sched.Task task;

   public Visuals(FlareTokens plugin) {
      this.plugin = plugin;
      this.toasts = new Toasts(plugin, this);
      this.tooltips = new Tooltips(plugin, this);
      this.boards = new Boards(plugin, this);
      this.flows = new Flows(plugin, this);
   }

   public YamlConfiguration config() {
      return this.config;
   }

   public Toasts toasts() {
      return this.toasts;
   }

   public Boards boards() {
      return this.boards;
   }

   public Flows flows() {
      return this.flows;
   }

   private boolean packListener;
   private boolean cleaned;

   /**
    * The texts of visuals.yml that players see (toasts, dialog windows, leaderboard titles) are written in English in
    * the file. A text still equal to the English one of the jar is shown in the language of the server
    * (lang/<language>.yml visual-texts); a text the admin changed stays as it is.
    */
   private void translateDefaults(YamlConfiguration y) {
      YamlConfiguration en;
      try (Reader r = new InputStreamReader(this.plugin.getResource("lang/en.yml"), StandardCharsets.UTF_8)) {
         en = YamlConfiguration.loadConfiguration(r);
      } catch (Exception e) {
         return;
      }

      org.bukkit.configuration.ConfigurationSection ex = en.getConfigurationSection("visual-texts.exact");
      org.bukkit.configuration.ConfigurationSection parts = en.getConfigurationSection("visual-texts.parts");
      java.util.Map<String, String> exact = new java.util.HashMap<>();
      java.util.Map<String, String> part = new java.util.LinkedHashMap<>();
      if (ex != null) {
         for (String k : ex.getKeys(false)) {
            String to = this.plugin.lang().raw("visual-texts.exact." + k);
            if (to != null && !to.startsWith("&cMissing message")) {
               exact.put(ex.getString(k), to);
            }
         }
      }
      if (parts != null) {
         for (String k : parts.getKeys(false)) {
            String to = this.plugin.lang().raw("visual-texts.parts." + k);
            if (to != null && !to.startsWith("&cMissing message")) {
               part.put(parts.getString(k), to);
            }
         }
      }
      if (exact.isEmpty() && part.isEmpty()) {
         return;
      }

      for (String key : y.getKeys(true)) {
         Object v = y.get(key);
         if (v instanceof String) {
            String t = this.tr((String) v, exact, part);
            if (!t.equals(v)) {
               y.set(key, t);
            }
         } else if (v instanceof java.util.List) {
            java.util.List<Object> out = new java.util.ArrayList<>();
            boolean changed = false;
            for (Object o : (java.util.List<?>) v) {
               if (o instanceof String) {
                  String t = this.tr((String) o, exact, part);
                  changed |= !t.equals(o);
                  out.add(t);
               } else {
                  out.add(o);
               }
            }
            if (changed) {
               y.set(key, out);
            }
         }
      }
   }

   private String tr(String v, java.util.Map<String, String> exact, java.util.Map<String, String> part) {
      String t = exact.get(v);
      if (t != null) {
         return t;
      }
      for (java.util.Map.Entry<String, String> e : part.entrySet()) {
         if (v.contains(e.getKey())) {
            v = v.replace(e.getKey(), e.getValue());
         }
      }
      return v;
   }

   public void load() {
      if (!this.packListener && Need.TOOLTIP.ok()) {
         this.packListener = true;
         org.bukkit.Bukkit.getPluginManager().registerEvents(new PackListener(), this.plugin);
      }

      File f = new File(this.plugin.getDataFolder(), "visuals.yml");
      if (!f.exists()) {
         this.plugin.saveResource("visuals.yml", false);
      }

      YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
      try (Reader r = new InputStreamReader(this.plugin.getResource("visuals.yml"), StandardCharsets.UTF_8)) {
         // what is missing in the file of the server reads from the one in the jar
         y.setDefaults(YamlConfiguration.loadConfiguration(r));
      } catch (Exception ignored) {
      }

      this.translateDefaults(y);
      if (y.getDefaults() instanceof YamlConfiguration) {
         this.translateDefaults((YamlConfiguration) y.getDefaults());
      }

      this.config = y;
      if (!this.cleaned && !Ver.atLeast(13)) {
         // a crash leaves our armor stands in the chunks that are loaded before the plugin (spawn)
         this.cleaned = true;
         for (org.bukkit.World w : org.bukkit.Bukkit.getWorlds()) {
            for (org.bukkit.Chunk c : w.getLoadedChunks()) {
               this.boards.clean(c);
            }
         }
      }
      this.tooltips.load();
      if (Need.TOOLTIP.ok()) {
         // styles turned on / off: the items of the players online follow
         for (org.bukkit.entity.Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
            Sched.run(p, () -> Tooltips.adapt(p, p.getInventory()));
         }
      }
      this.writePack();
      this.restart();
      this.toasts.prepare();
   }

   private void restart() {
      if (this.task != null) {
         this.task.cancel();
      }

      // nothing is taken away here: the next refresh redraws only what changed and removes boards that are gone
      long every = Math.max(5L, this.config.getLong("leaderboards.refresh-seconds", 30L)) * 20L;
      this.task = Sched.timer(2L, every, this.boards::refresh);
   }

   /** The rankings of earnings the boards and podiums show (daily, last-week, alltime...). */
   public java.util.Set<String> rankingsNeeded() {
      java.util.Set<String> out = new java.util.HashSet<>();
      for (String kind : new String[]{"leaderboards", "podiums"}) {
         org.bukkit.configuration.ConfigurationSection b = this.config.getConfigurationSection(kind + ".boards");
         if (b != null) {
            for (String k : b.getKeys(false)) {
               String r = dev.tmdevelopment.flaretokens.data.Periods.kind(b.getString(k + ".ranking", "balance"));
               if (r != null) {
                  out.add(r);
               }
            }
         }
      }

      return out;
   }

   /** The most places a board or podium of visuals.yml shows (the ranking is read that long). */
   public int placesNeeded() {
      int most = 0;
      org.bukkit.configuration.ConfigurationSection b = this.config.getConfigurationSection("leaderboards.boards");
      if (b != null) {
         for (String k : b.getKeys(false)) {
            most = Math.max(most, b.getInt(k + ".size", 10));
         }
      }

      org.bukkit.configuration.ConfigurationSection p = this.config.getConfigurationSection("podiums.boards");
      if (p != null) {
         for (String k : p.getKeys(false)) {
            org.bukkit.configuration.ConfigurationSection places = p.getConfigurationSection(k + ".places");
            if (places != null) {
               for (String n : places.getKeys(false)) {
                  try {
                     most = Math.max(most, Integer.parseInt(n.trim()));
                  } catch (NumberFormatException ignored) {
                  }
               }
            }
         }
      }

      return Math.min(100, most);
   }

   public void stop() {
      if (this.task != null) {
         this.task.cancel();
         this.task = null;
      }

      this.boards.removeAll();
      this.toasts.clear();
   }

   /** A text of visuals.yml with its placeholders, coloured for the game. */
   public String text(String raw, Player p, String... pairs) {
      return Text.legacy(Placeholders.apply(raw == null ? "" : raw, p, pairs));
   }

   /** Writes plugins/FlareTokens/resourcepack/ and FlareTokens-pack.zip: tooltip pictures and the toast header. */
   public File writePack() {
      Map<String, byte[]> files = new LinkedHashMap<>();
      if (this.config.getBoolean("tooltips.enabled", false)) {
         files.putAll(this.tooltips.files());
      }

      String header = this.config.getString("toasts.header.text", "");
      String frame = this.config.getString("toasts.header.frame", "goal").toLowerCase(Locale.ROOT);
      if (header != null && !header.trim().isEmpty()) {
         // the line above the toast text is a text of the game: a resource pack can change it (for all toasts of that kind)
         String h = Text.console(header).replace("\\", "\\\\").replace("\"", "\\\"");
         byte[] json = ("{\"advancements.toast." + frame + "\":\"" + h + "\"}").getBytes(StandardCharsets.UTF_8);
         for (String l : LOCALES) {
            files.put("assets/minecraft/lang/" + l + ".json", json);
         }
      }

      this.toCore(files);
      return Tooltips.write(this.plugin, files);
   }

   /**
    * FlareCore 1.2+: the same files go in the one pack it builds and gives to the players (with the pictures of the menus),
    * so nothing has to be merged by hand. The files written last time are listed in .visuals and replaced.
    */
   private void toCore(Map<String, byte[]> files) {
      java.io.File dir = dev.tmdevelopment.flaretokens.menu.SkinGate.packFolder();
      if (dir == null) {
         return;
      }

      try {
         java.io.File list = new java.io.File(dir, ".visuals");
         java.util.List<String> before = list.isFile() ? java.nio.file.Files.readAllLines(list.toPath(), StandardCharsets.UTF_8) : java.util.Collections.emptyList();
         boolean changed = !new java.util.HashSet<>(before).equals(files.keySet());
         for (String old : before) {
            if (!files.containsKey(old) && !old.contains("..")) {
               new java.io.File(dir, old).delete();
            }
         }

         for (Map.Entry<String, byte[]> e : files.entrySet()) {
            java.io.File f = new java.io.File(dir, e.getKey());
            if (!f.isFile() || !java.util.Arrays.equals(java.nio.file.Files.readAllBytes(f.toPath()), e.getValue())) {
               f.getParentFile().mkdirs();
               java.nio.file.Files.write(f.toPath(), e.getValue());
               changed = true;
            }
         }

         java.nio.file.Files.write(list.toPath(), new java.util.ArrayList<>(files.keySet()), StandardCharsets.UTF_8);
         if (changed) {
            dev.tmdevelopment.flaretokens.menu.SkinGate.rebuildPack();
         }
      } catch (java.io.IOException e) {
         this.plugin.getLogger().warning("Could not put the tooltip styles in the pack of FlareCore: " + e.getMessage());
      }
   }

   // ---- what the settings show

   public boolean dialog(String which) {
      return Need.DIALOG.ok() && this.config.getBoolean("dialogs.enabled", false) && this.config.getBoolean("dialogs." + which + ".enabled", true);
   }

   /** The podium tool: right click a block puts the next place there; sneak + right click in the air puts it away. */
   @EventHandler(ignoreCancelled = false)
   public void onTool(org.bukkit.event.player.PlayerInteractEvent e) {
      org.bukkit.inventory.ItemStack it = e.getItem();
      if (it == null || !it.hasItemMeta()) {
         return;
      }

      String id = dev.tmdevelopment.flaretokens.util.ItemTags.get(it.getItemMeta(), "podium-tool");
      if (id == null) {
         return;
      }

      e.setCancelled(true);
      Player p = e.getPlayer();
      if (!p.hasPermission("flaretokens.command.visuals")) {
         return;
      }

      try {
         if (e.getHand() != null && !e.getHand().name().equals("HAND")) {
            return;
         }
      } catch (Throwable ignored) {
         // 1.8: one hand
      }

      String action = e.getAction().name();
      if (action.equals("RIGHT_CLICK_BLOCK") && e.getClickedBlock() != null) {
         new VisualsCommand(this.plugin).toolPlace(p, id, e.getClickedBlock());
      } else if (action.equals("RIGHT_CLICK_AIR") && p.isSneaking()) {
         it.setAmount(0);
         p.getInventory().remove(it);
         this.plugin.lang().send(p, "visuals.tool-done", "{id}", id);
      }
   }

   /** Chunks loaded on servers that cannot keep our entities out of the save (before 1.13). */
   @EventHandler
   public void onChunk(ChunkLoadEvent e) {
      if (!Ver.atLeast(13)) {
         this.boards.clean(e.getChunk());
      }

      // a board or a statue in this chunk: drawn now, not at the next refresh
      if (!this.redrawSoon && this.boards.hasPlaceIn(e.getChunk())) {
         this.redrawSoon = true;
         Sched.globalLater(2L, () -> {
            this.redrawSoon = false;
            this.boards.refresh();
         });
      }
   }

   private volatile boolean redrawSoon;
}
