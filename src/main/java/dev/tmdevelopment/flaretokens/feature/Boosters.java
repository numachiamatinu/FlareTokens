package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

public final class Boosters {
   private static final String GLOBAL = "booster";
   private static final String PERSONAL = "booster-";
   private final FlareTokens plugin;
   private volatile Boosters.Entry global;
   private volatile String globalId;
   private final Map<UUID, List<Boosters.Entry>> personal = new ConcurrentHashMap<>();
   private Sched.Task task;
   private int polls;
   private static final boolean BAR_SUPPORT = classExists("org.bukkit.boss.BossBar");
   private static final CompletableFuture<Void> DONE = CompletableFuture.completedFuture(null);
   private final Map<UUID, CompletableFuture<Void>> pending = new ConcurrentHashMap<>();

   public Boosters(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public void start() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.read(false);
      this.task = Sched.timer(40L, 40L, () -> {
         long now = System.currentTimeMillis();
         Boosters.Entry g = this.global;
         if (g != null && !g.active(now)) {
            this.expired();
         }

         for (Map.Entry<UUID, List<Boosters.Entry>> e : this.personal.entrySet()) {
            List<Boosters.Entry> list = e.getValue();
            boolean had = !list.isEmpty();
            prune(list, now);
            if (had && list.isEmpty()) {
               Player p = Bukkit.getPlayer(e.getKey());
               if (p != null) {
                  this.plugin.lang().send(p, "booster.personal-ended");
               }
            }
         }

         if (this.plugin.tokens().storage().shared() && ++this.polls % 2 == 0) {
            this.read(true);
         }

         if (BAR_SUPPORT) {
            BoosterBars.update(this.plugin, this);
         }
      });
   }

   public void stop() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.task = null;
      if (BAR_SUPPORT) {
         BoosterBars.clear();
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

   public void unloadBar(UUID id) {
      if (BAR_SUPPORT) {
         BoosterBars.remove(id);
      }
   }

   private void read(boolean announce) {
      this.plugin.tokens().meta("booster").thenAccept(v -> {
         String oldId = this.globalId;
         this.parseGlobal(v);
         if (announce) {
            if (this.globalId != null && !this.globalId.equals(oldId)) {
               this.announce(this.global, length(this.globalId));
            } else if (this.globalId == null && oldId != null) {
               this.broadcast("booster.ended");
            }
         }
      });
   }

   private void parseGlobal(String v) {
      this.global = null;
      this.globalId = null;
      if (v != null && !v.isEmpty()) {
         String[] f = v.split("\\|");
         if (f.length >= 3) {
            try {
               long until = Long.parseLong(f[2]);
               long length = Sales.lengthOf(f[0]);
               Boosters.Entry e = new Boosters.Entry(Double.parseDouble(f[1]), until, length > 0L ? until - length : 0L);
               if (!e.active(System.currentTimeMillis()) || e.multiplier <= 0.0) {
                  return;
               }

               this.global = e;
               this.globalId = f[0];
            } catch (NumberFormatException var8) {
            }
         }
      }
   }

   public boolean beginGlobal(double multiplier, long millis) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return true;
      }
      Boosters.Entry now = this.global();
      if (now != null && now.multiplier > multiplier) {
         return false;
      } else {
         long until = System.currentTimeMillis() + millis;
         this.global = new Boosters.Entry(multiplier, until, until - millis);
         this.globalId = UUID.randomUUID().toString().substring(0, 8) + "." + millis;
         this.plugin.tokens().meta("booster", this.globalId + "|" + multiplier + "|" + until);
         this.announce(this.global, millis);
         this.plugin.discord().booster(format(multiplier), Sales.format(millis));
         return true;
      }
   }

   public boolean endGlobal() {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return false;
      }
      if (this.globalId == null) {
         return false;
      } else {
         this.global = null;
         this.globalId = null;
         this.plugin.tokens().meta("booster", null);
         this.broadcast("booster.ended");
         return true;
      }
   }

   private void expired() {
      String old = this.globalId;
      this.global = null;
      this.globalId = null;
      this.broadcast("booster.ended");
      this.plugin.tokens().meta("booster").thenAccept(v -> {
         if (v != null && v.startsWith(old + "|")) {
            this.plugin.tokens().meta("booster", null);
         }
      });
   }

   private static long length(String id) {
      return Sales.lengthOf(id);
   }

   private void announce(Boosters.Entry e, long millis) {
      String text = this.plugin.lang().raw("booster.started");
      if (text != null && !text.isEmpty() && e != null) {
         Lang.broadcast(
            Placeholders.apply(
               text,
               null,
               "{multiplier}",
               format(e.multiplier),
               "{time}",
               millis > 0L ? Sales.format(millis) : Sales.format(e.until - System.currentTimeMillis())
            )
         );
      }
   }

   private void broadcast(String key) {
      String text = this.plugin.lang().raw(key);
      if (text != null && !text.isEmpty()) {
         Lang.broadcast(Placeholders.apply(text, null));
      }
   }

   public void load(Player p) {
      UUID id = p.getUniqueId();
      this.plugin.tokens().meta("booster-" + id).thenAccept(v -> {
         if (Bukkit.getPlayer(id) != null) {
            List<Boosters.Entry> list = parse(v);
            prune(list, System.currentTimeMillis());
            this.personal.putIfAbsent(id, Collections.synchronizedList(list));
         }
      });
   }

   public void unload(UUID id) {
      this.personal.remove(id);
      this.unloadBar(id);
   }

   static List<Boosters.Entry> parse(String v) {
      List<Boosters.Entry> out = new ArrayList<>();
      if (v != null && !v.isEmpty()) {
         for (String part : v.split(";")) {
            String[] f = part.split("\\|");
            if (f.length >= 2) {
               try {
                  double m = Double.parseDouble(f[0]);
                  if (m > 0.0) {
                     out.add(new Boosters.Entry(m, Long.parseLong(f[1]), f.length > 2 ? Long.parseLong(f[2]) : 0L));
                  }
               } catch (NumberFormatException var9) {
               }
            }
         }

         return out;
      } else {
         return out;
      }
   }

   static String write(List<Boosters.Entry> list) {
      StringBuilder sb = new StringBuilder();

      for (Boosters.Entry e : list) {
         if (sb.length() > 0) {
            sb.append(';');
         }

         sb.append(e.multiplier).append('|').append(e.until);
         if (e.start > 0L) {
            sb.append('|').append(e.start);
         }
      }

      return sb.toString();
   }

   private static void prune(List<Boosters.Entry> list, long now) {
      synchronized (list) {
         list.removeIf(e -> !e.active(now));
      }
   }

   static List<Boosters.Entry> add(List<Boosters.Entry> list, double multiplier, long millis, long now) {
      List<Boosters.Entry> out = new ArrayList<>();
      boolean merged = false;

      for (Boosters.Entry e : list) {
         if (e.active(now)) {
            if (!merged && e.multiplier == multiplier) {
               out.add(new Boosters.Entry(multiplier, e.until + millis, e.start));
               merged = true;
            } else {
               out.add(e);
            }
         }
      }

      if (!merged) {
         out.add(new Boosters.Entry(multiplier, now + millis, now));
      }

      return out;
   }

   public void givePersonal(UUID id, double multiplier, long millis) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return;
      }
      this.edit(
         id,
         list -> add(list, multiplier, millis, System.currentTimeMillis()),
         list -> {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
               long now = System.currentTimeMillis();
               Boosters.Entry best = best(list, now);
               this.plugin
                  .lang()
                  .send(
                     p,
                     "booster.personal",
                     "{multiplier}",
                     format(multiplier),
                     "{time}",
                     Sales.format(millis),
                     "{time_left}",
                     Sales.format((best == null ? now + millis : best.until) - now)
                  );
            }
         }
      );
   }

   public void clearPersonal(UUID id) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return;
      }
      this.edit(id, list -> new ArrayList<>(), list -> {});
   }

   private void edit(UUID id, Function<List<Boosters.Entry>, List<Boosters.Entry>> change, Consumer<List<Boosters.Entry>> then) {
      List<Boosters.Entry> loaded = this.personal.get(id);
      if (loaded != null && Bukkit.getPlayer(id) != null) {
         List<Boosters.Entry> list;
         synchronized (loaded) {
            list = change.apply(new ArrayList<>(loaded));
         }

         this.personal.put(id, Collections.synchronizedList(list));
         this.plugin.tokens().meta("booster-" + id, list.isEmpty() ? null : write(list));
         then.accept(list);
      } else {
         CompletableFuture<Void> next = new CompletableFuture<>();
         CompletableFuture<Void> previous = this.pending.put(id, next);
         (previous == null ? DONE : previous).whenComplete((x, y) -> this.plugin.tokens().meta("booster-" + id).whenComplete((v, error) -> {
            try {
               if (error == null) {
                  List<Boosters.Entry> list = change.apply(parse(v));
                  this.plugin.tokens().meta("booster-" + id, list.isEmpty() ? null : write(list));
                  if (Bukkit.getPlayer(id) != null) {
                     this.personal.put(id, Collections.synchronizedList(list));
                  }

                  then.accept(list);
                  return;
               }

               this.plugin.getLogger().warning("Could not change the token boosters of " + id + ": " + error.getMessage());
            } finally {
               this.pending.remove(id, next);
               next.complete(null);
            }
         }));
      }
   }

   private static Boosters.Entry best(List<Boosters.Entry> list, long now) {
      Boosters.Entry best = null;
      if (list == null) {
         return null;
      } else {
         synchronized (list) {
            for (Boosters.Entry e : list) {
               if (e.active(now) && (best == null || e.multiplier > best.multiplier)) {
                  best = e;
               }
            }

            return best;
         }
      }
   }

   private Set<String> appliesTo() {
      List<String> l = this.plugin.getConfig().getStringList("booster.applies-to");
      Set<String> out = new HashSet<>();

      for (String s : l) {
         out.add(s.toLowerCase(Locale.ROOT).trim());
      }

      return out;
   }

   public Boosters.Entry active(UUID id) {
      long now = System.currentTimeMillis();
      Boosters.Entry g = this.global;
      if (g != null && !g.active(now)) {
         g = null;
      }

      Boosters.Entry p = id == null ? null : best(this.personal.get(id), now);
      if (g == null) {
         return p;
      } else if (p == null) {
         return g;
      } else {
         return p.multiplier > g.multiplier ? p : g;
      }
   }

   public Boosters.Entry global() {
      Boosters.Entry g = this.global;
      return g != null && g.active(System.currentTimeMillis()) ? g : null;
   }

   public Boosters.Entry personal(UUID id) {
      return best(this.personal.get(id), System.currentTimeMillis());
   }

   public double multiplier(Player p, String source) {
      if (!this.plugin.getConfig().getBoolean("booster.enabled", true)) {
         return 1.0;
      } else if (!this.appliesTo().contains(source)) {
         return 1.0;
      } else {
         Boosters.Entry e = this.active(p == null ? null : p.getUniqueId());
         return e == null ? 1.0 : Math.max(1.0, e.multiplier);
      }
   }

   public long apply(Player p, String source, long amount) {
      double m = this.multiplier(p, source);
      return m <= 1.0 ? amount : Math.round(amount * m);
   }

   public static String format(double m) {
      if (m == Math.floor(m) && !Double.isInfinite(m)) {
         return String.valueOf((long)m);
      } else {
         String s = String.format(Locale.ROOT, "%.2f", m);

         while (s.endsWith("0")) {
            s = s.substring(0, s.length() - 1);
         }

         return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
      }
   }

   public static double parseMultiplier(String text, double max) {
      if (text == null) {
         return -1.0;
      } else {
         String t = text.toLowerCase(Locale.ROOT).trim();
         if (t.endsWith("x")) {
            t = t.substring(0, t.length() - 1);
         }

         try {
            double m = Double.parseDouble(t);
            return !Double.isNaN(m) && !(m <= 1.0) && !(m > max) ? Math.round(m * 100.0) / 100.0 : -1.0;
         } catch (NumberFormatException var6) {
            return -1.0;
         }
      }
   }

   public static final class Entry {
      public final double multiplier;
      public final long until;
      public final long start;

      Entry(double multiplier, long until) {
         this(multiplier, until, 0L);
      }

      Entry(double multiplier, long until, long start) {
         this.multiplier = multiplier;
         this.until = until;
         this.start = start;
      }

      public double progress(long now) {
         return this.start > 0L && this.until > this.start ? Math.max(0.0, Math.min(1.0, (double)(this.until - now) / (this.until - this.start))) : 1.0;
      }

      boolean active(long now) {
         return this.until > now;
      }
   }
}
