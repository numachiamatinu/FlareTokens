package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

public final class Daily {
   private static final String KEY = "daily-";
   private final FlareTokens plugin;
   private final Map<UUID, long[]> cache = new ConcurrentHashMap<>();
   private final Set<UUID> busy = Collections.newSetFromMap(new ConcurrentHashMap<>());
   private static volatile ZoneId zone = ZoneId.systemDefault();

   public Daily(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public boolean enabled() {
      return this.plugin.getConfig().getBoolean("daily.enabled", true);
   }

   public void reload() {
      String z = this.plugin.getConfig().getString("daily.timezone", "");

      try {
         zone = z != null && !z.trim().isEmpty() ? ZoneId.of(z.trim()) : ZoneId.systemDefault();
      } catch (Exception var3) {
         this.plugin.getLogger().warning("daily.timezone '" + z + "' is not valid (example: Europe/Rome). Using the server time zone.");
         zone = ZoneId.systemDefault();
      }
   }

   static long today() {
      return LocalDate.now(zone).toEpochDay();
   }

   static long untilTomorrow() {
      LocalDateTime now = LocalDateTime.now(zone);
      LocalDateTime next = now.toLocalDate().plusDays(1L).atStartOfDay();
      return Math.max(1000L, Duration.between(now, next).toMillis());
   }

   static long[] parse(String v) {
      if (v != null && !v.isEmpty()) {
         String[] f = v.split("\\|");

         try {
            return new long[]{Long.parseLong(f[0]), f.length > 1 ? Long.parseLong(f[1]) : 1L};
         } catch (NumberFormatException var3) {
            return new long[]{-1L, 0L};
         }
      } else {
         return new long[]{-1L, 0L};
      }
   }

   static long nextStreak(long[] state, long today) {
      return state[0] == today - 1L ? state[1] + 1L : 1L;
   }

   static int index(long streak, int size, boolean repeatLast) {
      if (size <= 0) {
         return -1;
      } else {
         long i = streak - 1L;
         if (i < size) {
            return (int)i;
         } else {
            return repeatLast ? size - 1 : (int)(i % size);
         }
      }
   }

   private List<String> rewards() {
      return this.plugin.getConfig().getStringList("daily.rewards");
   }

   public void load(Player p) {
      this.load(p, true);
   }

   public void load(Player p, boolean remind) {
      if (this.enabled()) {
         UUID id = p.getUniqueId();
         this.plugin
            .tokens()
            .meta("daily-" + id)
            .thenAccept(
               v -> {
                  Player online = Bukkit.getPlayer(id);
                  if (online != null) {
                     long[] state = parse(v);
                     this.cache.put(id, state);
                     if (remind
                        && state[0] != today()
                        && this.plugin.getConfig().getBoolean("daily.remind-on-join", false)
                        && (online.hasPermission("flaretokens.command.daily") || online.hasPermission("flaretokens.admin"))) {
                        Sched.later(online, 60L, () -> {
                           if (online.isOnline()) {
                              this.plugin.lang().send(online, "daily.reminder", "{label}", "tokens", "{day}", String.valueOf(nextStreak(state, today())));
                           }
                        });
                     }
                  }
               }
            );
      }
   }

   public void unload(UUID id) {
      this.cache.remove(id);
   }

   public void claim(Player p, String label) {
      if (!this.enabled()) {
         this.plugin.lang().send(p, "daily.disabled");
      } else {
         List<String> rewards = this.rewards();
         if (rewards.isEmpty()) {
            this.plugin.lang().send(p, "daily.disabled");
         } else if (dev.tmdevelopment.flaretokens.feature.Showcase.in(p)) {
            this.showcaseClaim(p, label, rewards);
         } else {
            UUID id = p.getUniqueId();
            if (this.busy.add(id)) {
               this.plugin.tokens().meta("daily-" + id).whenComplete((v, error) -> Sched.run(p, () -> {
                  boolean keep = false;

                  try {
                     if (!p.isOnline()) {
                        return;
                     }

                     if (error != null) {
                        this.plugin.lang().send(p, "daily.error");
                        return;
                     }

                     long today = today();
                     long[] state = parse(v);
                     if (state[0] != today) {
                        long streak = nextStreak(state, today);
                        this.plugin.tokens().claim(id, "daily-" + id + "-" + today).whenComplete((first, claimError) -> {
                           this.busy.remove(id);
                           if (claimError != null) {
                              this.plugin.lang().send(p, "daily.error");
                           } else if (!Boolean.TRUE.equals(first)) {
                              this.cache.put(id, new long[]{today, Math.max(1L, state[1])});
                              this.plugin.lang().send(p, "daily.already", "{time}", Sales.format(untilTomorrow()), "{streak}", String.valueOf(state[1]));
                              Actions.sound(p, "sounds.error");
                           } else {
                              this.pay(p, label, rewards, today, streak);
                           }
                        });
                        keep = true;
                        return;
                     }

                     this.cache.put(id, state);
                     this.plugin.lang().send(p, "daily.already", "{time}", Sales.format(untilTomorrow()), "{streak}", String.valueOf(state[1]));
                     Actions.sound(p, "sounds.error");
                  } finally {
                     if (!keep) {
                        this.busy.remove(id);
                     }
                  }
               }));
            }
         }
      }
   }

   /** Showcase: every claim counts as the next day so the visitor sees the streak and the milestones; nothing is saved. */
   private void showcaseClaim(Player p, String label, List<String> rewards) {
      long streak = dev.tmdevelopment.flaretokens.feature.Showcase.demoNextDay(p.getUniqueId());
      boolean repeatLast = this.plugin.getConfig().getBoolean("daily.repeat-last", false);
      int at = index(streak, rewards.size(), repeatLast);
      long amount = at < 0 ? 0L : Math.max(0L, Num.roll(rewards.get(at)));
      if (amount > 0L) {
         this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, "daily reward (day " + streak + ")");
      }
      int nextIndex = index(streak + 1L, rewards.size(), repeatLast);
      this.plugin.lang().send(p, "daily.claimed", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount), "{streak}", String.valueOf(streak),
         "{day}", String.valueOf(streak), "{next}", nextIndex < 0 ? "0" : rewards.get(nextIndex), "{label}", label);
      this.plugin.lang().send(p, "showcase.daily-day");
      Titles.show(p, "daily", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount), "{streak}", String.valueOf(streak));
      Actions.sound(p, "sounds.receive");
      this.milestone(p, streak);
   }

   private void pay(Player p, String label, List<String> rewards, long today, long streak) {
      UUID id = p.getUniqueId();
      boolean repeatLast = this.plugin.getConfig().getBoolean("daily.repeat-last", false);
      long base = Math.max(0L, Num.roll(rewards.get(index(streak, rewards.size(), repeatLast))));
      long amount = this.plugin.economy().preview(p, this.plugin.boosters().apply(p, "daily", base), "daily reward");
      long[] now = new long[]{today, streak};
      this.plugin.tokens().meta("daily-" + id, today + "|" + streak);
      this.cache.put(id, now);
      if (amount > 0L) {
         this.plugin.tokens().give(id, p.getName(), amount, "daily reward (day " + streak + ")");
      }

      int nextIndex = index(streak + 1L, rewards.size(), repeatLast);
      this.plugin
         .lang()
         .send(
            p,
            "daily.claimed",
            "{amount}",
            String.valueOf(amount),
            "{amount_commas}",
            Num.commas(amount),
            "{streak}",
            String.valueOf(streak),
            "{day}",
            String.valueOf(streak),
            "{next}",
            nextIndex < 0 ? "0" : rewards.get(nextIndex),
            "{label}",
            label
         );
      if (amount > base) {
         this.plugin
            .lang()
            .send(p, "daily.boosted", "{multiplier}", Boosters.format(this.plugin.boosters().multiplier(p, "daily")), "{base}", Num.commas(base));
      }

      Titles.show(p, "daily", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount), "{streak}", String.valueOf(streak));
      Actions.sound(p, "sounds.receive");
      this.milestone(p, streak);
   }

   private void milestone(Player p, long streak) {
      ConfigurationSection m = this.plugin.getConfig().getConfigurationSection("daily.milestones." + streak);
      if (m != null) {
         String day = String.valueOf(streak);
         List<String> actions = m.getStringList("actions");
         if (!actions.isEmpty()) {
            Actions.run(p, actions, new Actions.Context("daily milestone " + day, null, "{day}", day, "{streak}", day));
         }

         if (m.getBoolean("toast", false)) {
            // the same switch in Settings → Daily reward → Milestones and in Settings → Visuals → Toasts
            this.plugin.visuals().toasts().daily(p, day, m.getString("toast-text", ""));
         }

         if (m.getBoolean("broadcast", false)) {
            String text = this.plugin.lang().raw("daily.milestone-broadcast");
            if (text != null && !text.isEmpty()) {
               if (dev.tmdevelopment.flaretokens.feature.Showcase.in(p)) {
                  // showcase: the visitor sees the broadcast, nobody else does
                  Lang.deliver(p, Placeholders.apply(text, p, "{day}", day, "{streak}", day));
               } else {
                  Lang.broadcast(Placeholders.apply(text, p, "{day}", day, "{streak}", day));
               }
            }
         }
      }
   }

   /** The streak of a player starts again from day 1 and today's reward can be taken again. */
   public void reset(UUID id) {
      this.plugin.tokens().meta(KEY + id, null);
      if (this.cache.containsKey(id)) {
         this.cache.put(id, new long[]{-1L, 0L});
      }
   }

   /** The streak saved for a player who may be offline. */
   public java.util.concurrent.CompletableFuture<Long> streakOf(UUID id) {
      if (this.cache.containsKey(id) || dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return java.util.concurrent.CompletableFuture.completedFuture(this.streak(id));
      }

      return this.plugin.tokens().meta(KEY + id).thenApply(v -> {
         long[] s = parse(v);
         long today = today();
         return s[0] != today && s[0] != today - 1L ? 0L : s[1];
      });
   }

   public long streak(UUID id) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return dev.tmdevelopment.flaretokens.feature.Showcase.demoStreak(id);
      }
      long[] s = this.cache.get(id);
      if (s == null) {
         return 0L;
      } else {
         long today = today();
         return s[0] != today && s[0] != today - 1L ? 0L : s[1];
      }
   }

   public boolean ready(UUID id) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return true;
      }
      long[] s = this.cache.get(id);
      return s != null && s[0] != today();
   }

   public String timeLeft(UUID id) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return "-";
      }
      long[] s = this.cache.get(id);
      return s != null && s[0] == today() ? Sales.format(untilTomorrow()) : "-";
   }
}
