package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.data.Periods;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.File;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerFishEvent.State;

public final class Quests implements Listener {
   public static final List<String> TYPES = Collections.unmodifiableList(
      Arrays.asList("kill", "break", "place", "fish", "craft", "play", "vote", "earn", "spend", "buy", "login", "chat", "command")
   );
   public static final List<String> CYCLES = Collections.unmodifiableList(Arrays.asList("daily", "weekly", "monthly", "season", "once"));
   private final FlareTokens plugin;
   private final Map<String, Quests.Quest> quests = new LinkedHashMap<>();
   private final Map<UUID, Map<String, long[]>> players = new ConcurrentHashMap<>();
   private final Set<UUID> dirty = ConcurrentHashMap.newKeySet();
   private volatile boolean enabled;
   private final Map<String, Integer> rotation = new LinkedHashMap<>();
   private Sched.Task task;
   private int minute;

   public Quests(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public boolean enabled() {
      return this.enabled;
   }

   public Quests.Quest get(String id) {
      return id == null ? null : this.quests.get(id.toLowerCase(Locale.ROOT));
   }

   public Collection<Quests.Quest> all() {
      return Collections.unmodifiableCollection(this.quests.values());
   }

   public void load() {
      File file = new File(this.plugin.getDataFolder(), "quests.yml");
      if (!file.exists()) {
         this.plugin.saveResource("quests.yml", false);
      }

      YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
      this.quests.clear();
      this.rotation.clear();
      this.enabled = y.getBoolean("enabled", false);
      ConfigurationSection rot = y.getConfigurationSection("rotation");
      if (rot != null) {
         for (String k : rot.getKeys(false)) {
            this.rotation.put(k.toLowerCase(Locale.ROOT), Math.max(0, rot.getInt(k)));
         }
      }

      ConfigurationSection list = y.getConfigurationSection("quests");
      if (list != null) {
         for (String id : list.getKeys(false)) {
            ConfigurationSection s = list.getConfigurationSection(id);
            if (s != null) {
               if (!id.matches("[A-Za-z0-9_-]{1,40}")) {
                  this.plugin.getLogger().warning("Quests: the id '" + id + "' can only have letters, numbers, - and _.");
               } else {
                  Quests.Quest q = new Quests.Quest();
                  q.id = id.toLowerCase(Locale.ROOT);
                  q.enabled = s.getBoolean("enabled", true);
                  q.name = s.getString("name", id);
                  q.description = s.getStringList("description");
                  q.icon = s.getString("icon", "PAPER");
                  q.type = s.getString("type", "kill").toLowerCase(Locale.ROOT);

                  for (String t : s.getStringList("targets")) {
                     q.targets.add(t.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
                  }

                  String single = s.getString("target");
                  if (single != null && !single.isEmpty()) {
                     q.targets.add(single.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
                  }

                  q.targets.remove("ANY");
                  q.targets.remove("*");
                  q.amount = Math.max(1L, s.getLong("amount", 1L));
                  q.cycle = s.getString("cycle", "daily").toLowerCase(Locale.ROOT);

                  for (String w : s.getStringList("worlds")) {
                     q.worlds.add(w);
                  }

                  q.permission = s.getString("permission", "");
                  q.claimByClick = s.getString("claim", "auto").equalsIgnoreCase("click");
                  q.tokens = Math.max(0L, s.getLong("rewards.tokens", 0L));
                  q.commands = s.getStringList("rewards.commands");
                  q.message = s.getString("rewards.message", "");
                  if (!TYPES.contains(q.type)) {
                     this.plugin.getLogger().warning("Quests: '" + id + "' has an unknown type '" + q.type + "' (" + String.join(", ", TYPES) + ").");
                  } else if (!CYCLES.contains(q.cycle)) {
                     this.plugin.getLogger().warning("Quests: '" + id + "' has an unknown cycle '" + q.cycle + "' (" + String.join(", ", CYCLES) + ").");
                  } else {
                     this.quests.put(q.id, q);
                  }
               }
            }
         }
      }

      if (this.enabled && this.task == null) {
         this.task = Sched.timer(1200L, 1200L, this::tick);
      }

      if (!this.enabled && this.task != null) {
         this.task.cancel();
         this.task = null;
      }

      if (this.enabled) {
         for (Player p : Bukkit.getOnlinePlayers()) {
            if (!this.players.containsKey(p.getUniqueId())) {
               this.join(p);
            }
         }
      }
   }

   public void stop() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.task = null;

      for (UUID id : new ArrayList<>(this.dirty)) {
         this.save(id);
      }
   }

   private String periodKey(String cycle) {
      switch (cycle) {
         case "once":
            return "once";
         case "season":
            return this.plugin.seasons().key();
         default:
            return Periods.key(cycle);
      }
   }

   public boolean active(Quests.Quest q) {
      if (this.enabled && q.enabled) {
         String key = this.periodKey(q.cycle);
         if (key == null) {
            return false;
         } else {
            int keep = this.rotation.getOrDefault(q.cycle, 0);
            if (keep <= 0) {
               return true;
            } else {
               List<String> pool = new ArrayList<>();

               for (Quests.Quest o : this.quests.values()) {
                  if (o.enabled && o.cycle.equals(q.cycle)) {
                     pool.add(o.id);
                  }
               }

               if (pool.size() <= keep) {
                  return true;
               } else {
                  Collections.sort(pool);
                  Collections.shuffle(pool, new Random((key + q.cycle).hashCode() * 31L + pool.size()));
                  return pool.subList(0, keep).contains(q.id);
               }
            }
         }
      } else {
         return false;
      }
   }

   public String timeLeft(String cycle) {
      LocalDateTime now = LocalDateTime.now();
      LocalDateTime end;
      switch (cycle) {
         case "daily":
            end = now.toLocalDate().plusDays(1L).atStartOfDay();
            break;
         case "weekly":
            end = now.toLocalDate().with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atStartOfDay();
            break;
         case "monthly":
            end = now.toLocalDate().with(TemporalAdjusters.firstDayOfNextMonth()).atStartOfDay();
            break;
         case "season":
            return this.plugin.seasons().timeLeft();
         default:
            return "";
      }

      long m = Math.max(0L, ChronoUnit.MINUTES.between(now, end));
      long d = m / 1440L;
      long h = m % 1440L / 60L;
      long mm = m % 60L;
      return d > 0L ? d + "d " + h + "h" : (h > 0L ? h + "h " + mm + "m" : mm + "m");
   }

   private static String metaKey(UUID id) {
      return "quests-" + id;
   }

   public void join(Player p) {
      if (this.enabled) {
         UUID id = p.getUniqueId();
         this.plugin.tokens().meta(metaKey(id)).whenComplete((text, error) -> {
            Map<String, long[]> map = new ConcurrentHashMap<>();
            if (error == null && text != null) {
               for (String part : text.split(";")) {
                  int eq = part.indexOf(61);
                  if (eq >= 1) {
                     String[] v = part.substring(eq + 1).split("/");

                     try {
                        map.put(part.substring(0, eq), new long[]{Long.parseLong(v[0]), v.length > 1 && v[1].equals("1") ? 1L : 0L});
                     } catch (NumberFormatException var12) {
                     }
                  }
               }
            }

            map.keySet().removeIf(k -> {
               int at = k.indexOf(64);
               if (at < 0) {
                  return true;
               } else {
                  Quests.Quest q = this.quests.get(k.substring(0, at));
                  if (q == null) {
                     return false;
                  } else {
                     String now = this.periodKey(q.cycle);
                     return now != null && !k.substring(at + 1).equals(now) && !q.cycle.equals("once");
                  }
               }
            });
            this.players.put(id, map);
            Sched.global(() -> {
               Player online = Bukkit.getPlayer(id);
               if (online != null) {
                  this.add(online, "login", null, 1L);
               }
            });
         });
      }
   }

   /** Every mission of a player starts again from zero (finished and collected ones included). */
   public void reset(UUID id) {
      this.dirty.remove(id);
      if (this.players.containsKey(id)) {
         this.players.put(id, new ConcurrentHashMap<>());
      }

      this.plugin.tokens().meta(metaKey(id), null);
   }

   public void quit(UUID id) {
      this.save(id);
      this.players.remove(id);
   }

   private void save(UUID id) {
      this.dirty.remove(id);
      Map<String, long[]> map = this.players.get(id);
      if (map != null) {
         StringBuilder sb = new StringBuilder();

         for (Entry<String, long[]> e : map.entrySet()) {
            if (e.getValue()[0] > 0L || e.getValue()[1] != 0L) {
               if (sb.length() > 0) {
                  sb.append(';');
               }

               sb.append(e.getKey()).append('=').append(e.getValue()[0]).append('/').append(e.getValue()[1]);
            }
         }

         this.plugin.tokens().meta(metaKey(id), sb.length() == 0 ? null : sb.toString());
      }
   }

   private void tick() {
      this.minute++;

      for (Player p : Bukkit.getOnlinePlayers()) {
         Sched.run(p, () -> this.add(p, "play", null, 1L));
      }

      if (this.minute % 2 == 0) {
         for (UUID id : new ArrayList<>(this.dirty)) {
            this.save(id);
         }
      }
   }

   public Quests.View view(Player p, Quests.Quest q) {
      Quests.View v = new Quests.View();
      v.quest = q;
      v.period = this.periodKey(q.cycle);
      Map<String, long[]> map = this.players.get(p.getUniqueId());
      long[] s = map != null && v.period != null ? map.get(q.id + "@" + v.period) : null;
      v.progress = s == null ? 0L : Math.min(q.amount, s[0]);
      v.done = v.progress >= q.amount;
      v.claimed = s != null && s[1] == 1L;
      return v;
   }

   public List<Quests.View> views(Player p) {
      List<Quests.View> out = new ArrayList<>();
      if (!this.enabled) {
         return out;
      } else {
         for (Quests.Quest q : this.quests.values()) {
            if (this.active(q) && (q.permission.isEmpty() || p.hasPermission(q.permission))) {
               out.add(this.view(p, q));
            }
         }

         return out;
      }
   }

   public void add(Player p, String type, String target, long amount) {
      if (this.enabled && amount > 0L && p != null) {
         Map<String, long[]> map = this.players.get(p.getUniqueId());
         if (map != null) {
            String t = target == null ? null : target.toUpperCase(Locale.ROOT);

            for (Quests.Quest q : this.quests.values()) {
               if (q.type.equals(type)
                  && this.active(q)
                  && (q.targets.isEmpty() || t != null && q.targets.contains(t))
                  && (q.worlds.isEmpty() || q.worlds.contains(p.getWorld().getName()))
                  && (q.permission.isEmpty() || p.hasPermission(q.permission))) {
                  String period = this.periodKey(q.cycle);
                  if (period != null) {
                     long[] s = map.computeIfAbsent(q.id + "@" + period, k -> new long[2]);
                     if (s[1] != 1L && s[0] < q.amount) {
                        s[0] = Math.min(q.amount, s[0] + amount);
                        this.dirty.add(p.getUniqueId());
                        if (s[0] >= q.amount) {
                           if (q.claimByClick) {
                              this.plugin.lang().send(p, "quests.ready", "{quest}", q.name);
                              Actions.sound(p, "sounds.receive");
                           } else {
                              this.claim(p, q);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   public boolean claim(Player p, Quests.Quest q) {
      if (this.enabled && this.active(q)) {
         Map<String, long[]> map = this.players.get(p.getUniqueId());
         String period = this.periodKey(q.cycle);
         if (map != null && period != null) {
            long[] s = map.get(q.id + "@" + period);
            if (s != null && s[0] >= q.amount && s[1] != 1L) {
               boolean visitor = dev.tmdevelopment.flaretokens.feature.Showcase.in(p);
               if (!visitor) {
                  // showcase: a visitor's claim is not saved on his real account
                  s[1] = 1L;
                  this.dirty.add(p.getUniqueId());
               }
               String[] pairs = new String[]{
                  "{player}",
                  p.getName(),
                  "{quest}",
                  q.name,
                  "{amount}",
                  Num.commas(q.tokens),
                  "{tokens}",
                  Num.commas(q.tokens),
                  "{amount_commas}",
                  Num.commas(q.tokens)
               };
               if (q.tokens > 0L) {
                  this.plugin.tokens().give(p.getUniqueId(), p.getName(), q.tokens, "quest " + q.id);
               }

               if (visitor && !q.commands.isEmpty()) {
                  dev.tmdevelopment.flaretokens.feature.Showcase.skippedNotice(p);
               }
               for (String cmd : visitor ? java.util.Collections.<String>emptyList() : q.commands) {
                  String line = Placeholders.pairs(cmd, pairs).trim();
                  if (line.startsWith("/")) {
                     line = line.substring(1);
                  }

                  if (!line.isEmpty()) {
                     Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
                  }
               }

               String msg = q.message != null && !q.message.isEmpty() ? q.message : this.plugin.lang().raw("quests.done");
               if (msg != null && !msg.isEmpty()) {
                  Lang.chat(p, msg, pairs);
               }

               Titles.show(p, "quest", pairs);
               Actions.sound(p, "sounds.receive");
               return true;
            } else {
               return false;
            }
         } else {
            return false;
         }
      } else {
         return false;
      }
   }

   public int waiting(Player p) {
      int n = 0;

      for (Quests.View v : this.views(p)) {
         if (v.done && !v.claimed) {
            n++;
         }
      }

      return n;
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onKill(EntityDeathEvent e) {
      Player p = e.getEntity().getKiller();
      if (p != null && !(e.getEntity() instanceof Player)) {
         this.add(p, "kill", e.getEntityType().name(), 1L);
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onBreak(BlockBreakEvent e) {
      this.add(e.getPlayer(), "break", e.getBlock().getType().name(), 1L);
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onPlace(BlockPlaceEvent e) {
      this.add(e.getPlayer(), "place", e.getBlockPlaced().getType().name(), 1L);
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onFish(PlayerFishEvent e) {
      if (e.getState() == State.CAUGHT_FISH) {
         Entity c = e.getCaught();
         this.add(e.getPlayer(), "fish", c instanceof Item ? ((Item)c).getItemStack().getType().name() : null, 1L);
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onCraft(CraftItemEvent e) {
      if (e.getWhoClicked() instanceof Player && e.getRecipe() != null) {
         this.add((Player)e.getWhoClicked(), "craft", e.getRecipe().getResult().getType().name(), Math.max(1, e.getRecipe().getResult().getAmount()));
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onChat(AsyncPlayerChatEvent e) {
      Player p = e.getPlayer();
      Sched.run(p, () -> this.add(p, "chat", null, 1L));
   }

   @EventHandler(
      priority = EventPriority.MONITOR,
      ignoreCancelled = true
   )
   public void onCommand(PlayerCommandPreprocessEvent e) {
      String m = e.getMessage();
      if (m.length() >= 2) {
         String first = m.substring(1).split(" ")[0].toUpperCase(Locale.ROOT);
         this.add(e.getPlayer(), "command", first, 1L);
      }
   }

   public void event(UUID id, String type, String target, long amount) {
      if (this.enabled) {
         Player p = Bukkit.getPlayer(id);
         if (p != null) {
            Sched.run(p, () -> this.add(p, type, target, amount));
         }
      }
   }

   public static final class Quest {
      public String id;
      public String name;
      public List<String> description = new ArrayList<>();
      public String icon = "PAPER";
      public String type = "kill";
      public Set<String> targets = new HashSet<>();
      public long amount = 1L;
      public String cycle = "daily";
      public Set<String> worlds = new HashSet<>();
      public String permission = "";
      public boolean claimByClick;
      public long tokens;
      public List<String> commands = new ArrayList<>();
      public String message = "";
      public boolean enabled = true;
   }

   public static final class View {
      public Quests.Quest quest;
      public long progress;
      public boolean done;
      public boolean claimed;
      public String period;
   }
}
