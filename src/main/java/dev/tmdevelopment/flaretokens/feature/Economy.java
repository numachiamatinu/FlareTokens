package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The rules that keep the economy healthy, all off by default (config.yml economy):
 * a maximum balance, a daily limit of earned tokens and of sent tokens, a daily interest on the balance and a daily
 * tax on the part of big balances above a line.
 *
 * Earned = tokens created by the server for a player (drops, playtime, quests, votes, daily...): purchases, payments,
 * cheques, refunds, imports and admin commands are not earnings. The counters of the day are kept per player in the
 * storage, so a restart does not reset them.
 */
public final class Economy {
   private final FlareTokens plugin;
   /** uuid -> {day, earned, paid}: the counters of the current day */
   private final Map<UUID, long[]> today = new ConcurrentHashMap<>();
   private final Map<UUID, Boolean> dirty = new ConcurrentHashMap<>();
   private final Map<UUID, Long> warned = new ConcurrentHashMap<>();

   public Economy(FlareTokens plugin) {
      this.plugin = plugin;
   }

   private long cfg(String path) {
      return Math.max(0L, this.plugin.getConfig().getLong("economy." + path, 0L));
   }

   public long maxBalance() {
      return this.cfg("max-balance");
   }

   private static long day() {
      return LocalDate.now().toEpochDay();
   }

   private long[] counters(UUID id) {
      long d = day();
      long[] c = this.today.computeIfAbsent(id, k -> new long[]{d, 0L, 0L});
      if (c[0] != d) {
         c[0] = d;
         c[1] = 0L;
         c[2] = 0L;
      }

      return c;
   }

   /** Reads the counters of the day of a player who joins. */
   public void load(UUID id) {
      if (this.cfg("daily-earn-limit") <= 0L && this.cfg("daily-pay-limit") <= 0L) {
         return;
      }

      this.plugin.tokens().meta("eco-day-" + id).whenComplete((v, error) -> {
         if (v == null || error != null) {
            return;
         }

         String[] p = v.split(":");
         if (p.length == 3 && Num.parseInt(p[0], -1) == day()) {
            long[] c = this.counters(id);
            c[1] = Math.max(c[1], Num.parse(p[1]));
            c[2] = Math.max(c[2], Num.parse(p[2]));
         }
      });
   }

   /** Writes the counters that changed (every few minutes and when a player quits). */
   public void save(UUID only) {
      for (UUID id : only != null ? java.util.Collections.singleton(only) : new java.util.HashSet<>(this.dirty.keySet())) {
         if (this.dirty.remove(id) != null) {
            long[] c = this.counters(id);
            this.plugin.tokens().meta("eco-day-" + id, c[0] + ":" + c[1] + ":" + c[2]);
         }
      }
   }

   public void forget(UUID id) {
      this.save(id);
      this.today.remove(id);
      this.warned.remove(id);
   }

   private static boolean bypass(UUID id, String what) {
      Player p = Bukkit.getPlayer(id);
      return p != null && p.hasPermission("flaretokens.bypass." + what);
   }

   /**
    * How much of a gain may really be given: the daily earn limit for earnings, then the room left under the
    * maximum balance. 0 = nothing. current = the balance now, or -1 when unknown (offline).
    */
   public long allowed(UUID id, long amount, long current, String cause, boolean earning) {
      long ok = amount;
      if (earning && !admin(cause)) {
         long limit = this.cfg("daily-earn-limit");
         if (limit > 0L && !bypass(id, "earn-limit")) {
            long[] c = this.counters(id);
            ok = Math.max(0L, Math.min(ok, limit - c[1]));
            if (ok < amount) {
               this.warn(id, "economy.earn-limit", limit);
            }
         }
      }

      // only earnings are cut at the maximum: payments, cheques and exchanges check the room before (room()),
      // refunds and imports always go through, so no token is ever lost on the way
      long max = this.maxBalance();
      if (earning && max > 0L && current >= 0L && !bypass(id, "max-balance")) {
         long room = Math.max(0L, max - current);
         if (ok > room) {
            ok = room;
            this.warn(id, "economy.max-reached", max);
         }
      }

      return ok;
   }

   /** What a gain of a player online will really be, to show the right amount in messages (0 = nothing). */
   public long preview(Player p, long amount, String cause) {
      if (amount <= 0L || !this.plugin.tokens().isLoaded(p.getUniqueId())) {
         return amount;
      }

      return this.allowed(p.getUniqueId(), amount, this.plugin.tokens().balance(p.getUniqueId()), cause, true);
   }

   /** Tokens that still fit under the maximum balance (Long.MAX_VALUE = no maximum). */
   public long room(UUID id, long current) {
      long max = this.maxBalance();
      if (max <= 0L || bypass(id, "max-balance")) {
         return Long.MAX_VALUE;
      }

      return Math.max(0L, max - current);
   }

   /** Counts a gain that was given. */
   public void given(UUID id, long amount, String cause, boolean earning) {
      long alert = this.cfg("alert-earned-per-day");
      if (earning && amount > 0L && !admin(cause) && (this.cfg("daily-earn-limit") > 0L || alert > 0L)) {
         long[] c = this.counters(id);
         long before = c[1];
         c[1] += amount;
         this.dirty.put(id, true);
         // unusual earnings: the staff online is told once, when the line is crossed
         if (alert > 0L && before <= alert && c[1] > alert) {
            Player p = Bukkit.getPlayer(id);
            String name = p != null ? p.getName() : id.toString();
            long now = c[1];
            Sched.global(() -> {
               for (Player staff : Bukkit.getOnlinePlayers()) {
                  if (staff.hasPermission("flaretokens.admin")) {
                     this.plugin.lang().send(staff, "economy.alert", "{player}", name, "{amount}", Num.commas(now), "{line}", Num.commas(alert));
                  }
               }

               this.plugin.getLogger().info(name + " earned " + now + " tokens today (over economy.alert-earned-per-day " + alert + ").");
            });
         }
      }
   }

   private static boolean admin(String cause) {
      if (cause == null) {
         return false;
      }

      String c = cause.toLowerCase(Locale.ROOT);
      return c.startsWith("command by") || c.startsWith("console") || c.startsWith("redeem") || c.startsWith("lottery") || c.startsWith("bounty")
         || c.startsWith("interest") || c.startsWith("undo");
   }

   /** Tokens a player may still send today (Long.MAX_VALUE = no limit). */
   public long payLeft(UUID id) {
      long limit = this.cfg("daily-pay-limit");
      if (limit <= 0L || bypass(id, "pay-limit")) {
         return Long.MAX_VALUE;
      }

      return Math.max(0L, limit - this.counters(id)[2]);
   }

   public long payLimit() {
      return this.cfg("daily-pay-limit");
   }

   public void paid(UUID id, long amount) {
      if (this.cfg("daily-pay-limit") > 0L) {
         this.counters(id)[2] += amount;
         this.dirty.put(id, true);
      }
   }

   private void warn(UUID id, String path, long value) {
      Player p = Bukkit.getPlayer(id);
      if (p == null) {
         return;
      }

      // once a minute at most: drops can come many times a second
      long now = System.currentTimeMillis();
      Long last = this.warned.get(id);
      if (last != null && now - last < 60000L) {
         return;
      }

      this.warned.put(id, now);
      Sched.next(p, () -> this.plugin.lang().send(p, path, "{max}", Num.commas(value), "{limit}", Num.commas(value)));
   }

   // ---- interest and wealth tax: once a day per player, when he is online

   /** Called for every online player every minute and on join. */
   public void daily(Player p) {
      boolean interest = this.plugin.getConfig().getBoolean("economy.interest.enabled", false);
      boolean tax = this.plugin.getConfig().getBoolean("economy.wealth-tax.enabled", false);
      if (!interest && !tax || !this.plugin.tokens().isLoaded(p.getUniqueId())) {
         return;
      }

      UUID id = p.getUniqueId();
      long d = day();
      String key = "eco-interest-" + id;
      this.plugin.tokens().meta(key).whenComplete((v, error) -> {
         if (error != null || v != null && Num.parse(v) == d) {
            return;
         }

         this.plugin.tokens().meta(key, String.valueOf(d));
         Sched.next(p, () -> this.apply(p, interest, tax));
      });
   }

   private void apply(Player p, boolean interest, boolean tax) {
      if (!p.isOnline()) {
         return;
      }

      UUID id = p.getUniqueId();
      long balance = this.plugin.tokens().balance(id);
      if (interest) {
         double percent = this.plugin.getConfig().getDouble("economy.interest.percent", 1.0);
         long min = this.cfg("interest.min-balance");
         long most = this.cfg("interest.max");
         if (percent > 0.0 && balance >= Math.max(1L, min)) {
            long gain = (long) Math.floor(balance * Math.min(percent, 100.0) / 100.0);
            if (most > 0L) {
               gain = Math.min(gain, most);
            }

            // the maximum balance can make it smaller
            gain = this.allowed(id, gain, balance, "interest", true);
            if (gain > 0L) {
               this.plugin.tokens().give(id, p.getName(), gain, "interest");
               this.plugin.lang().send(p, "economy.interest", "{amount}", Num.commas(gain), "{percent}", trim(percent));
               balance += gain;
            }
         }
      }

      if (tax && !p.hasPermission("flaretokens.bypass.wealth-tax")) {
         double percent = this.plugin.getConfig().getDouble("economy.wealth-tax.percent", 1.0);
         long above = this.cfg("wealth-tax.above");
         if (percent > 0.0 && above > 0L && balance > above) {
            long cut = (long) Math.floor((balance - above) * Math.min(percent, 100.0) / 100.0);
            if (cut > 0L) {
               this.plugin.tokens().take(id, p.getName(), cut, false, "wealth tax");
               this.plugin.lang().send(p, "economy.wealth-tax", "{amount}", Num.commas(cut), "{percent}", trim(percent), "{above}", Num.commas(above));
            }
         }
      }
   }

   private static String trim(double d) {
      return d == Math.floor(d) ? String.valueOf((long) d) : String.valueOf(d);
   }
}
