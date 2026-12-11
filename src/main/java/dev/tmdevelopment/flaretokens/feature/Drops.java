package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Headers;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Text;
import dev.tmdevelopment.flaretokens.util.Ver;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerFishEvent.State;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;

public final class Drops implements Listener {
   private static final String SPAWNER = "flaretokens-spawner";
   private final FlareTokens plugin;
   private boolean enabled;
   private boolean ignoreSpawners;
   private Set<String> ignoredReasons = Collections.emptySet();
   private static final boolean ENTITY_PDC = Ver.atLeast(14);
   private Set<String> disabledWorlds = Collections.emptySet();
   private final Map<String, Double> multipliers = new HashMap<>();
   private final Map<String, Drops.Drop> drops = new HashMap<>();
   private boolean blocksOn;
   private boolean ignoreSilk;
   private final Map<String, Drops.Drop> blocks = new HashMap<>();
   private boolean farmingOn;
   private final Map<String, Drops.Drop> crops = new HashMap<>();
   private Drops.Drop fishing;
   private Object chunkMarks;
   private final Set<String> placed = Collections.newSetFromMap(new LinkedHashMap<String, Boolean>() {
      @Override
      protected boolean removeEldestEntry(Entry<String, Boolean> e) {
         return this.size() > 200000;
      }
   });
   private static final boolean CHUNK_PDC = chunkPdc();
   private static final boolean BLOCK_DATA = classExists("org.bukkit.block.data.Ageable");

   public Drops(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public void load() {
      File file = new File(this.plugin.getDataFolder(), "drops.yml");
      if (!file.exists()) {
         this.plugin.saveResource("drops.yml", false);
      }

      Headers.sync(this.plugin, file, "drops.yml");
      this.addSections(file);
      YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
      this.enabled = cfg.getBoolean("enabled", false);
      this.ignoreSpawners = cfg.getBoolean("ignore-spawner-mobs", true);
      this.ignoredReasons = new HashSet<>();

      for (String r : cfg.isList("ignored-spawn-reasons")
         ? cfg.getStringList("ignored-spawn-reasons")
         : Arrays.asList("SPAWNER", "SPAWNER_EGG", "DISPENSE_EGG", "TRIAL_SPAWNER")) {
         this.ignoredReasons.add(r.trim().toUpperCase(Locale.ROOT));
      }

      this.disabledWorlds = new HashSet<>();

      for (String w : cfg.getStringList("disabled-worlds")) {
         this.disabledWorlds.add(w.toLowerCase(Locale.ROOT));
      }

      this.multipliers.clear();
      ConfigurationSection mult = cfg.getConfigurationSection("multipliers");
      if (mult != null) {
         for (String k : mult.getKeys(true)) {
            if (!mult.isConfigurationSection(k)) {
               this.multipliers.put(k, mult.getDouble(k, 1.0));
            }
         }
      }

      this.drops.clear();
      readList(cfg.getConfigurationSection("entity"), this.drops);
      this.blocksOn = cfg.getBoolean("blocks.enabled", false);
      this.ignoreSilk = cfg.getBoolean("blocks.ignore-silk-touch", true);
      this.blocks.clear();
      readList(cfg.getConfigurationSection("blocks.list"), this.blocks);
      this.farmingOn = cfg.getBoolean("farming.enabled", false);
      this.crops.clear();
      readList(cfg.getConfigurationSection("farming.list"), this.crops);
      ConfigurationSection f = cfg.getConfigurationSection("fishing");
      this.fishing = f != null && f.getBoolean("enabled", false) ? read(f) : null;
      if (this.chunkMarks == null && (this.blocksOn || this.farmingOn) && CHUNK_PDC) {
         try {
            this.chunkMarks = new ChunkMarks(this.plugin);
         } catch (Throwable var7) {
         }
      }
   }

   private void addSections(File file) {
      try {
         YamlConfiguration now = new YamlConfiguration();
         now.loadFromString(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
         InputStream in = this.plugin.getResource("drops.yml");
         if (in == null) {
            return;
         }

         String def = new String(readAll(in), StandardCharsets.UTF_8);
         StringBuilder add = new StringBuilder();

         for (String sec : new String[]{"blocks", "farming", "fishing"}) {
            if (!now.isSet(sec)) {
               String part = section(def, sec);
               if (part != null) {
                  add.append('\n').append(part);
               }
            }
         }

         if (add.length() == 0) {
            return;
         }

         String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
         Files.write(file.toPath(), (text.replaceAll("\\s+$", "") + "\n" + add).getBytes(StandardCharsets.UTF_8));
      } catch (Exception var11) {
         this.plugin.getLogger().warning("Could not add the new sections to drops.yml: " + var11.getMessage());
      }
   }

   private static byte[] readAll(InputStream in) throws IOException {
      InputStream i = in;

      byte[] var5;
      try {
         ByteArrayOutputStream out = new ByteArrayOutputStream();

         try {
            byte[] buf = new byte[8192];

            int n;
            while ((n = i.read(buf)) > 0) {
               out.write(buf, 0, n);
            }

            var5 = out.toByteArray();
         } catch (Throwable var8) {
            try {
               out.close();
            } catch (Throwable var7) {
               var8.addSuppressed(var7);
            }

            throw var8;
         }

         out.close();
      } catch (Throwable var9) {
         if (i != null) {
            try {
               i.close();
            } catch (Throwable var6) {
               var9.addSuppressed(var6);
            }
         }

         throw var9;
      }

      if (i != null) {
         i.close();
      }

      return var5;
   }

   static String section(String def, String name) {
      String[] lines = def.split("\n", -1);
      int start = -1;

      for (int i = 0; i < lines.length; i++) {
         if (lines[i].startsWith(name + ":")) {
            start = i;
         }
      }

      if (start < 0) {
         return null;
      } else {
         int from = start;

         while (from > 0 && lines[from - 1].startsWith("#")) {
            from--;
         }

         int end = start + 1;

         while (end < lines.length && (lines[end].isEmpty() || lines[end].startsWith(" ") || lines[end].startsWith("\t"))) {
            end++;
         }

         StringBuilder sb = new StringBuilder();

         for (int ix = from; ix < end; ix++) {
            sb.append(lines[ix]).append('\n');
         }

         return sb.toString().replaceAll("\\s+$", "") + "\n";
      }
   }

   private static boolean chunkPdc() {
      try {
         Class<?> holder = Class.forName("org.bukkit.persistence.PersistentDataHolder");
         return holder.isAssignableFrom(Chunk.class);
      } catch (Throwable var1) {
         return false;
      }
   }

   private static boolean classExists(String name) {
      try {
         Class.forName(name);
         return true;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static Drops.Drop read(ConfigurationSection s) {
      Drops.Drop d = new Drops.Drop();
      d.chance = s.getDouble("chance", 100.0);
      d.amount = s.getString("amount", s.getString("drop_value", "1"));
      d.actions = s.isList("actions") ? s.getStringList("actions") : s.getStringList("drop_action");
      d.give = s.getBoolean("give", !s.isSet("drop_action"));
      return d;
   }

   private static void readList(ConfigurationSection sec, Map<String, Drops.Drop> into) {
      if (sec != null) {
         for (String key : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(key);
            if (s != null) {
               into.put(key.toUpperCase(Locale.ROOT), read(s));
            }
         }
      }
   }

   public boolean enabled() {
      return this.enabled;
   }

   public boolean anyEnabled() {
      return this.enabled || this.blocksOn || this.farmingOn || this.fishing != null;
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onSpawn(CreatureSpawnEvent e) {
      if (this.enabled && this.ignoreSpawners && this.ignoredReasons.contains(e.getSpawnReason().name())) {
         e.getEntity().setMetadata("flaretokens-spawner", new FixedMetadataValue(this.plugin, true));
         if (ENTITY_PDC) {
            try {
               EntityMarks.mark(this.plugin, e.getEntity());
            } catch (Throwable var3) {
            }
         }
      }
   }

   private boolean marked(LivingEntity e) {
      try {
         return EntityMarks.has(this.plugin, e);
      } catch (Throwable var3) {
         return false;
      }
   }

   private boolean tracked(Block b) {
      String type = b.getType().name();
      return this.blocksOn && this.blocks.containsKey(type) ? true : this.farmingOn && this.crops.containsKey(type) && !aged(b);
   }

   private static boolean aged(Block b) {
      String var1 = b.getType().name();
      switch (var1) {
         case "WHEAT":
         case "CARROTS":
         case "POTATOES":
         case "BEETROOTS":
         case "NETHER_WART":
         case "SWEET_BERRY_BUSH":
         case "TORCHFLOWER_CROP":
         case "PITCHER_CROP":
            return !BLOCK_DATA || CropAge.ripe(b) != null;
         case "CROPS":
         case "CARROT":
         case "POTATO":
         case "NETHER_WARTS":
         case "BEETROOT_BLOCK":
         case "COCOA":
            return true;
         default:
            return false;
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onDeath(EntityDeathEvent e) {
      if (this.enabled) {
         LivingEntity entity = e.getEntity();
         if (!(entity instanceof Player)) {
            Player killer = entity.getKiller();
            if (killer != null) {
               if (!this.disabledWorlds.contains(entity.getWorld().getName().toLowerCase(Locale.ROOT))) {
                  if (!this.ignoreSpawners || !entity.hasMetadata("flaretokens-spawner") && (!ENTITY_PDC || !this.marked(entity))) {
                     Drops.Drop d = this.drops.get(entity.getType().name());
                     if (d == null) {
                        d = this.drops.get("DEFAULT");
                     }

                     if (d != null) {
                        this.reward(killer, d, "drop " + entity.getType().name(), entity.getType().name());
                     }
                  }
               }
            }
         }
      }
   }

   private void reward(Player p, Drops.Drop d, String cause, String what) {
      if (!(d.chance < 100.0) || !(ThreadLocalRandom.current().nextDouble(100.0) >= d.chance)) {
         long amount = Num.roll(d.amount);
         double best = 1.0;

         for (Entry<String, Double> m : this.multipliers.entrySet()) {
            if (m.getValue() > best && p.isPermissionSet(m.getKey()) && p.hasPermission(m.getKey())) {
               best = m.getValue();
            }
         }

         amount = this.plugin.boosters().apply(p, "drops", Math.round(amount * best));
         if (d.give) {
            // the daily earn limit and the maximum balance can make it smaller: the message shows what is given
            amount = this.plugin.economy().preview(p, amount, cause);
         }

         if (amount > 0L) {
            String a = String.valueOf(amount);
            if (d.give) {
               this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, cause);
            }

            if (d.actions != null && !d.actions.isEmpty()) {
               Actions.run(
                  p, d.actions, new Actions.Context(cause, null, "{amount}", a, "{mobcoins}", a, "{tokens_dropped}", a, "{mob}", what, "{block}", what)
               );
            } else {
               String msg = this.plugin.lang().raw("drops.received");
               if (!msg.isEmpty()) {
                  Compat.actionBar(p, Text.legacy(Placeholders.apply(msg, p, "{amount}", a)));
               }
            }
         }
      }
   }

   private boolean skip(Player p) {
      return p.getGameMode() == GameMode.CREATIVE ? true : this.disabledWorlds.contains(p.getWorld().getName().toLowerCase(Locale.ROOT));
   }

   private static String key(Block b) {
      return b.getWorld().getName() + ':' + b.getX() + ':' + b.getY() + ':' + b.getZ();
   }

   private boolean isPlaced(Block b) {
      return this.chunkMarks != null ? ((ChunkMarks)this.chunkMarks).has(b) : this.placed.contains(key(b));
   }

   private void mark(Block b) {
      if (this.chunkMarks != null) {
         ((ChunkMarks)this.chunkMarks).add(b);
      } else {
         this.placed.add(key(b));
      }
   }

   private void unmark(Block b) {
      if (this.chunkMarks != null) {
         ((ChunkMarks)this.chunkMarks).remove(b);
      } else {
         this.placed.remove(key(b));
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onPlace(BlockPlaceEvent e) {
      if (this.blocksOn || this.farmingOn) {
         Block b = e.getBlockPlaced();
         if (this.tracked(b)) {
            this.mark(b);
         }
      }
   }

   private void moved(List<Block> list, BlockFace dir) {
      if ((this.blocksOn || this.farmingOn) && !list.isEmpty()) {
         List<Block> marked = new ArrayList<>();

         for (Block b : list) {
            if (this.tracked(b) && this.isPlaced(b)) {
               marked.add(b);
            }
         }

         for (Block bx : marked) {
            this.unmark(bx);
         }

         for (Block bx : marked) {
            this.mark(bx.getRelative(dir));
         }
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onPush(BlockPistonExtendEvent e) {
      this.moved(e.getBlocks(), e.getDirection());
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onPull(BlockPistonRetractEvent e) {
      if (this.blocksOn || this.farmingOn) {
         try {
            this.moved(e.getBlocks(), e.getDirection());
         } catch (NoSuchMethodError var4) {
            Block b = e.getBlock().getRelative(e.getDirection(), 2);
            this.moved(Collections.singletonList(b), e.getDirection().getOppositeFace());
         }
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onExplode(EntityExplodeEvent e) {
      if (this.blocksOn || this.farmingOn) {
         for (Block b : e.blockList()) {
            if (this.tracked(b)) {
               this.unmark(b);
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onBurn(BlockBurnEvent e) {
      if ((this.blocksOn || this.farmingOn) && this.tracked(e.getBlock())) {
         this.unmark(e.getBlock());
      }
   }

   private File placedFile() {
      return new File(this.plugin.getDataFolder(), "data/placed-blocks.txt");
   }

   public void loadPlaced() {
      if (this.chunkMarks == null && !CHUNK_PDC) {
         File f = this.placedFile();
         if (f.isFile()) {
            try {
               for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                  if (!line.trim().isEmpty()) {
                     this.placed.add(line.trim());
                  }
               }
            } catch (Exception var4) {
               this.plugin.getLogger().warning("Could not read data/placed-blocks.txt: " + var4.getMessage());
            }
         }
      }
   }

   public void savePlaced() {
      if (this.chunkMarks == null && !CHUNK_PDC) {
         File f = this.placedFile();

         try {
            if (this.placed.isEmpty() && !f.exists()) {
               return;
            }

            f.getParentFile().mkdirs();
            Files.write(f.toPath(), new ArrayList<>(this.placed), StandardCharsets.UTF_8);
         } catch (Exception var3) {
            this.plugin.getLogger().warning("Could not save data/placed-blocks.txt: " + var3.getMessage());
         }
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onBreak(BlockBreakEvent e) {
      if (this.blocksOn || this.farmingOn) {
         Block b = e.getBlock();
         Player p = e.getPlayer();
         String type = b.getType().name();
         if (this.farmingOn) {
            Drops.Drop crop = this.crops.get(type);
            if (crop != null) {
               if (!aged(b)) {
                  if (this.isPlaced(b)) {
                     this.unmark(b);
                     return;
                  }

                  if (!this.skip(p)) {
                     this.reward(p, crop, "farming " + type, type);
                  }

                  return;
               }

               if (!this.skip(p) && ripe(b)) {
                  this.reward(p, crop, "farming " + type, type);
               }

               return;
            }
         }

         if (this.blocksOn) {
            Drops.Drop d = this.blocks.get(type);
            if (d != null) {
               if (this.isPlaced(b)) {
                  this.unmark(b);
               } else if (!this.skip(p)) {
                  if (this.ignoreSilk) {
                     ItemStack tool = Compat.hand(p);
                     if (tool != null && tool.containsEnchantment(Enchantment.SILK_TOUCH)) {
                        return;
                     }
                  }

                  this.reward(p, d, "mining " + type, type);
               }
            }
         }
      }
   }

   private static boolean ripe(Block b) {
      if (!BLOCK_DATA) {
         int data = b.getData();
         String var2 = b.getType().name();
         switch (var2) {
            case "CROPS":
            case "CARROT":
            case "POTATO":
               return data >= 7;
            case "NETHER_WARTS":
            case "BEETROOT_BLOCK":
               return data >= 3;
            case "COCOA":
               return data >> 2 >= 2;
            default:
               return true;
         }
      } else {
         Boolean r = CropAge.ripe(b);
         return r == null || r;
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onFish(PlayerFishEvent e) {
      if (this.fishing != null && e.getState() == State.CAUGHT_FISH) {
         if (!this.skip(e.getPlayer())) {
            this.reward(e.getPlayer(), this.fishing, "fishing", "FISH");
         }
      }
   }

   private static final class Drop {
      double chance;
      String amount;
      List<String> actions;
      boolean give;

      private Drop() {
      }
   }
}
