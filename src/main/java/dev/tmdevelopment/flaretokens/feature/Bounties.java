package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/**
 * Bounties: tokens on a player's head, the one who kills him takes them. Kept in bounties.yml.
 * <p>
 * The tokens are taken from the one who places a bounty before it exists, and a bounty is removed before it is paid
 * out or given back, so the same tokens can never be used twice. Every change of the data happens under the lock of
 * this object; the placeholders read it from other threads too.
 */
public final class Bounties {
   public static final String EXEMPT = "flaretokens.bounty.exempt";
   private static final long DAY = 86_400_000L;
   private final FlareTokens plugin;
   private final Map<UUID, Target> targets = new LinkedHashMap<>();
   private final Set<UUID> exempt = new HashSet<>();
   /** players placing a bounty right now: one at a time */
   private final Set<UUID> busy = ConcurrentHashMap.newKeySet();
   private final Map<UUID, Long> lastPlaced = new ConcurrentHashMap<>();

   private static final class Entry {
      final UUID by;
      final String byName;
      final long amount;
      final long at;

      Entry(UUID by, String byName, long amount, long at) {
         this.by = by;
         this.byName = byName;
         this.amount = amount;
         this.at = at;
      }
   }

   private static final class Target {
      String name;
      final List<Entry> entries = new ArrayList<>();

      long total() {
         long t = 0L;
         for (Entry e : this.entries) {
            t += e.amount;
         }

         return t;
      }
   }

   Bounties(FlareTokens plugin) {
      this.plugin = plugin;
   }

   private File file() {
      return new File(this.plugin.getDataFolder(), "bounties.yml");
   }

   private FileConfiguration cfg() {
      return this.plugin.getConfig();
   }

   private Lang lang() {
      return this.plugin.lang();
   }

   private static String n(long v) {
      return Num.commas(v);
   }

   public synchronized void load() {
      this.targets.clear();
      this.exempt.clear();
      YamlConfiguration y = YamlConfiguration.loadConfiguration(this.file());
      ConfigurationSection all = y.getConfigurationSection("bounties");
      long now = System.currentTimeMillis();
      if (all != null) {
         for (String k : all.getKeys(false)) {
            UUID id = uuid(k);
            if (id == null) {
               continue;
            }

            Target t = new Target();
            t.name = all.getString(k + ".name", "?");
            List<Map<?, ?>> list = all.getMapList(k + ".entries");
            if (list.isEmpty()) {
               // made before 4.2.0: one pot without who put it
               long amount = all.getLong(k + ".amount", 0L);
               if (amount > 0L) {
                  t.entries.add(new Entry(null, null, amount, now));
               }
            } else {
               for (Map<?, ?> m : list) {
                  long amount = number(m.get("amount"));
                  if (amount > 0L) {
                     Object by = m.get("by");
                     Object byName = m.get("by-name");
                     long at = number(m.get("at"));
                     t.entries.add(new Entry(by == null ? null : uuid(by.toString()), byName == null ? null : byName.toString(), amount, at > 0L ? at : now));
                  }
               }
            }

            if (!t.entries.isEmpty()) {
               this.targets.put(id, t);
            }
         }
      }

      for (String s : y.getStringList("exempt")) {
         UUID id = uuid(s);
         if (id != null) {
            this.exempt.add(id);
         }
      }
   }

   private static long number(Object o) {
      if (o instanceof Number) {
         return ((Number) o).longValue();
      }

      try {
         return o == null ? 0L : Long.parseLong(o.toString());
      } catch (NumberFormatException e) {
         return 0L;
      }
   }

   private static UUID uuid(String s) {
      try {
         return UUID.fromString(s);
      } catch (IllegalArgumentException e) {
         return null;
      }
   }

   /** Must hold the lock. */
   private void save() {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.actorIn()) {
         return;
      }
      YamlConfiguration y = new YamlConfiguration();
      for (Map.Entry<UUID, Target> e : this.targets.entrySet()) {
         String base = "bounties." + e.getKey();
         y.set(base + ".name", e.getValue().name);
         y.set(base + ".amount", e.getValue().total());
         List<Map<String, Object>> list = new ArrayList<>();
         for (Entry en : e.getValue().entries) {
            Map<String, Object> m = new LinkedHashMap<>();
            if (en.by != null) {
               m.put("by", en.by.toString());
               m.put("by-name", en.byName);
            }

            m.put("amount", en.amount);
            m.put("at", en.at);
            list.add(m);
         }

         y.set(base + ".entries", list);
      }

      List<String> ex = new ArrayList<>();
      for (UUID id : this.exempt) {
         ex.add(id.toString());
      }

      y.set("exempt", ex);
      try {
         y.save(this.file());
      } catch (Exception ex2) {
         this.plugin.getLogger().warning("Could not save bounties.yml: " + ex2.getMessage());
      }
   }

   // ---------------------------------------------------------------- reading (any thread)

   public synchronized long on(UUID target) {
      Target t = this.targets.get(target);
      return t == null ? 0L : t.total();
   }

   /** Place 1, 2... of the biggest bounties: {name, amount}, or null. */
   public synchronized String[] top(int place) {
      List<String[]> list = new ArrayList<>();
      for (Target t : this.targets.values()) {
         list.add(new String[]{t.name, String.valueOf(t.total())});
      }

      list.sort((a, b) -> Long.compare(Long.parseLong(b[1]), Long.parseLong(a[1])));
      return place >= 1 && place <= list.size() ? list.get(place - 1) : null;
   }

   public synchronized int count() {
      return this.targets.size();
   }

   /** The text for the name in TAB or above the head: empty without a bounty. */
   /**
    * Takes every bounty off a player (staff). Removed and saved first, then the tokens go back to who placed them when
    * refund is true. Returns the total that was on the player.
    */
   public long cancel(UUID target, boolean refund, String by) {
      Target t;
      synchronized (this) {
         t = this.targets.remove(target);
         if (t == null) {
            return 0L;
         }

         this.save();
      }

      if (refund) {
         for (Entry e : t.entries) {
            if (e.by != null) {
               this.plugin.tokens().give(e.by, e.byName, e.amount, "refund: bounty on " + t.name + " removed by " + by);
            }
         }
      }

      return t.total();
   }

   public String tag(UUID target) {
      long pot = this.on(target);
      if (pot <= 0L) {
         return "";
      }

      // real colours (§), so TAB and name-tag plugins that do not read & show it right too
      return dev.tmdevelopment.flaretokens.util.Text.legacy(this.cfg().getString("bounty.tag", " &c☠ {amount}")
         .replace("{amount}", Num.shortFormat(pot))
         .replace("{amount_commas}", n(pot)));
   }

   // ---------------------------------------------------------------- commands

   public void list(CommandSender s) {
      List<String[]> list = new ArrayList<>();
      for (int i = 1; i <= 10; i++) {
         String[] e = this.top(i);
         if (e == null) {
            break;
         }

         list.add(e);
      }

      if (list.isEmpty()) {
         this.lang().send(s, "bounty.none");
         return;
      }

      this.lang().send(s, "bounty.list-header");
      for (int i = 0; i < list.size(); i++) {
         this.lang().send(s, "bounty.list-line", "{place}", String.valueOf(i + 1), "{target}", list.get(i)[0], "{amount}", n(Long.parseLong(list.get(i)[1])));
      }
   }

   public void show(CommandSender s, String name) {
      this.plugin.tokens().find(name).thenAccept(acc -> {
         if (acc == null) {
            this.lang().send(s, "general.player-not-found", "{target}", name);
            return;
         }
         this.lang().send(s, "bounty.on-player", "{target}", acc.name, "{amount}", n(this.on(acc.uuid)));
      });
   }

   private long tax(long amount) {
      double pct = Math.max(0.0, Math.min(100.0, this.cfg().getDouble("bounty.tax-percent", 0.0)));
      return (long) Math.floor(amount * pct / 100.0);
   }

   public void place(Player p, String targetName, String amountText) {
      long amount = Num.parse(amountText);
      long min = Math.max(1L, this.cfg().getLong("bounty.min-amount", 100L));
      long max = this.cfg().getLong("bounty.max-amount", 0L);
      if (amount < min) {
         this.lang().send(p, "bounty.min", "{min}", n(min));
         return;
      }

      if (max > 0L && amount > max) {
         this.lang().send(p, "bounty.max", "{max}", n(max));
         return;
      }

      long cooldown = Math.max(0L, this.cfg().getLong("bounty.cooldown-seconds", 0L)) * 1000L;
      Long last = this.lastPlaced.get(p.getUniqueId());
      long now = System.currentTimeMillis();
      if (cooldown > 0L && last != null && last + cooldown > now) {
         this.lang().send(p, "bounty.cooldown", "{time}", Sales.format(last + cooldown - now));
         return;
      }

      if (!this.busy.add(p.getUniqueId())) {
         this.lang().send(p, "bounty.busy");
         return;
      }

      // where he is (any server of the network), for only-online
      this.plugin.tokens().find(targetName).thenCompose(found -> found == null
         ? java.util.concurrent.CompletableFuture.completedFuture(new Object[]{null, null})
         : this.plugin.network().where(found.uuid).thenApply(server -> new Object[]{found, server})
      ).thenAccept(r -> Sched.run(p, () -> {
         dev.tmdevelopment.flaretokens.data.Storage.Account acc = (dev.tmdevelopment.flaretokens.data.Storage.Account) r[0];
         String server = (String) r[1];
         boolean handedOver = false;
         try {
            if (!p.isOnline()) {
               return;
            }

            if (acc == null) {
               this.lang().send(p, "general.player-not-found", "{target}", targetName);
               return;
            }

            if (acc.uuid.equals(p.getUniqueId())) {
               this.lang().send(p, "bounty.self");
               return;
            }

            String name = acc.name == null ? targetName : acc.name;
            Player online = Bukkit.getPlayer(acc.uuid);
            if (server == null && this.cfg().getBoolean("bounty.only-online", false)) {
               this.lang().send(p, "bounty.offline", "{target}", name);
               return;
            }

            if (this.isExempt(acc.uuid, online)) {
               this.lang().send(p, "bounty.exempt", "{target}", name);
               return;
            }

            long net = amount - this.tax(amount);
            String refused = this.refuse(p, acc.uuid, net);
            if (refused != null) {
               this.lang().send(p, refused.substring(0, refused.indexOf('|')), "{max}", refused.substring(refused.indexOf('|') + 1), "{target}", name);
               return;
            }

            // the time is taken now, so a second command right after waits too
            Long before = this.lastPlaced.put(p.getUniqueId(), System.currentTimeMillis());
            handedOver = true;
            this.plugin.tokens().spend(p, amount, "bounty on " + name, paid -> {
               this.busy.remove(p.getUniqueId());
               if (!paid) {
                  if (before == null) {
                     this.lastPlaced.remove(p.getUniqueId());
                  } else {
                     this.lastPlaced.put(p.getUniqueId(), before);
                  }

                  this.lang().send(p, "pay.not-enough", "{amount}", String.valueOf(amount), "{amount_commas}", n(amount));
                  return;
               }

               long total;
               String late;
               synchronized (this) {
                  // someone else may have put one on him in the meantime
                  late = this.refuse(p, acc.uuid, net);
                  total = 0L;
                  if (late == null) {
                     Target t = this.targets.computeIfAbsent(acc.uuid, k -> new Target());
                     t.name = name;
                     t.entries.add(new Entry(p.getUniqueId(), p.getName(), net, System.currentTimeMillis()));
                     total = t.total();
                     this.save();
                  }
               }

               if (late != null) {
                  this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, "refund: bounty on " + name);
                  this.lang().send(p, late.substring(0, late.indexOf('|')), "{max}", late.substring(late.indexOf('|') + 1), "{target}", name);
                  return;
               }

               String line = this.lang().raw("bounty.placed");
               String[] pairs = new String[]{"{player}", p.getName(), "{target}", name, "{amount}", n(net), "{total}", n(total)};
               if (this.cfg().getBoolean("bounty.announce", true)) {
                  Lang.broadcast(Placeholders.apply(line, null, pairs));
               } else {
                  this.lang().send(p, "bounty.placed-you", pairs);
               }
            });
         } finally {
            if (!handedOver) {
               this.busy.remove(p.getUniqueId());
            }
         }
      }));
   }

   /** "langkey|max" when a limit says no, null when the bounty can be placed. */
   private synchronized String refuse(Player p, UUID target, long net) {
      long maxTotal = this.cfg().getLong("bounty.max-total", 0L);
      Target t = this.targets.get(target);
      long now = t == null ? 0L : t.total();
      if (maxTotal > 0L && now + net > maxTotal) {
         return "bounty.max-total|" + n(Math.max(0L, maxTotal - now));
      }

      int maxActive = this.cfg().getInt("bounty.max-active", 0);
      if (maxActive > 0) {
         int mine = 0;
         boolean already = false;
         for (Map.Entry<UUID, Target> e : this.targets.entrySet()) {
            for (Entry en : e.getValue().entries) {
               if (p.getUniqueId().equals(en.by)) {
                  mine++;
                  already |= e.getKey().equals(target);
                  break;
               }
            }
         }

         if (!already && mine >= maxActive) {
            return "bounty.max-active|" + maxActive;
         }
      }

      return null;
   }

   private synchronized boolean isExempt(UUID id, Player online) {
      return online != null ? online.hasPermission(EXEMPT) : this.exempt.contains(id);
   }

   /** On join: remember who is protected, so it is known while he is offline too, and his name. */
   public void seen(Player p) {
      boolean ex = p.hasPermission(EXEMPT);
      synchronized (this) {
         boolean changed = ex ? this.exempt.add(p.getUniqueId()) : this.exempt.remove(p.getUniqueId());
         Target t = this.targets.get(p.getUniqueId());
         if (t != null && !p.getName().equals(t.name)) {
            t.name = p.getName();
            changed = true;
         }

         if (changed) {
            this.save();
         }
      }
   }

   // ---------------------------------------------------------------- kill and time

   public void killed(Player dead, Player killer) {
      if (killer == null || killer.equals(dead)) {
         return;
      }

      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(killer) || dev.tmdevelopment.flaretokens.feature.Showcase.in(dead)) {
         // showcase: the bounty stays for a real kill
         return;
      }

      if (this.cfg().getBoolean("bounty.block-same-ip", true) && killer.getAddress() != null && dead.getAddress() != null
         && killer.getAddress().getAddress().equals(dead.getAddress().getAddress())) {
         return;
      }

      long pot;
      synchronized (this) {
         Target t = this.targets.remove(dead.getUniqueId());
         if (t == null) {
            return;
         }

         pot = t.total();
         this.save();
      }

      if (pot <= 0L) {
         return;
      }

      this.plugin.tokens().give(killer.getUniqueId(), killer.getName(), pot, "bounty on " + dead.getName());
      Lang.broadcast(Placeholders.apply(this.lang().raw("bounty.claimed"), null,
         "{player}", killer.getName(), "{target}", dead.getName(), "{amount}", n(pot)));
   }

   /** Every minute: bounties older than bounty.expire-days go back to who put them. */
   public void tick() {
      long days = this.cfg().getLong("bounty.expire-days", 0L);
      if (days <= 0L) {
         return;
      }

      long limit = System.currentTimeMillis() - days * DAY;
      List<Object[]> back = new ArrayList<>();
      synchronized (this) {
         Iterator<Map.Entry<UUID, Target>> it = this.targets.entrySet().iterator();
         while (it.hasNext()) {
            Target t = it.next().getValue();
            Iterator<Entry> ei = t.entries.iterator();
            while (ei.hasNext()) {
               Entry e = ei.next();
               if (e.at < limit) {
                  ei.remove();
                  if (e.by != null) {
                     back.add(new Object[]{e, t.name});
                  }
               }
            }

            if (t.entries.isEmpty()) {
               it.remove();
            }
         }

         if (!back.isEmpty()) {
            this.save();
         }
      }

      // removed and saved first: given back once
      for (Object[] o : back) {
         Entry e = (Entry) o[0];
         String target = (String) o[1];
         this.plugin.tokens().give(e.by, e.byName, e.amount, "bounty expired on " + target);
         Player by = Bukkit.getPlayer(e.by);
         if (by != null) {
            this.lang().send(by, "bounty.expired", "{target}", target, "{amount}", n(e.amount));
         }
      }
   }
}
