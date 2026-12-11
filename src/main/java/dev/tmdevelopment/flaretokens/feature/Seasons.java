package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

public final class Seasons {
   private static final String STATE = "season";
   private static final String ARCHIVE = "season-";
   private final FlareTokens plugin;
   private volatile int number;
   private volatile long start;
   private volatile long end;
   private volatile boolean ready;
   private volatile boolean ending;
   private Sched.Task task;
   private int polls;

   public Seasons(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public boolean enabled() {
      return this.plugin.getConfig().getBoolean("seasons.enabled", false);
   }

   public int number() {
      return this.number;
   }

   public long endTime() {
      return this.end;
   }

   public long startTime() {
      return this.start;
   }

   public String key() {
      return this.enabled() && this.ready ? "s" + this.number : null;
   }

   public Set<String> keepKeys() {
      Set<String> out = new HashSet<>();
      if (!this.ready) {
         return out;
      } else {
         int keep = Math.max(1, this.plugin.getConfig().getInt("seasons.keep-history", 12));

         for (int i = 0; i < keep && this.number - i > 0; i++) {
            out.add("s" + (this.number - i));
         }

         return out;
      }
   }

   public String name() {
      return this.name(this.number);
   }

   private String name(int n) {
      String t = this.plugin.getConfig().getString("seasons.name", "Season {number}");
      return t.replace("{number}", String.valueOf(n));
   }

   public String timeLeft() {
      return this.enabled() && this.ready ? Sales.format(Math.max(0L, this.end - System.currentTimeMillis())) : "-";
   }

   public void start0() {
      this.stop();
      this.ready = false;
      if (this.enabled()) {
         this.plugin.tokens().meta("season").thenAccept(v -> {
            if (v != null && !v.isEmpty() && this.parse(v)) {
               this.ready = true;
            } else {
               this.beginFirst();
            }

            this.task = Sched.timer(100L, 100L, this::tick);
            this.plugin.menus().renderAll();
         });
      }
   }

   public void stop() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.task = null;
   }

   private boolean parse(String v) {
      try {
         String[] f = v.split("\\|");
         this.number = Integer.parseInt(f[0]);
         this.start = Long.parseLong(f[1]);
         this.end = Long.parseLong(f[2]);
         return this.number > 0;
      } catch (Exception var3) {
         return false;
      }
   }

   private void save() {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.actorIn()) {
         return;
      }
      this.plugin.tokens().meta("season", this.number + "|" + this.start + "|" + this.end);
   }

   private void beginFirst() {
      this.number = 1;
      this.start = this.firstStart();
      this.end = this.endFor(this.start);
      this.ready = true;
      this.save();
      this.plugin.getLogger().info("Seasons: " + this.name() + " started, it ends in " + this.timeLeft() + ".");
   }

   private long firstStart() {
      String s = this.plugin.getConfig().getString("seasons.start", "");
      if (s != null && !s.trim().isEmpty()) {
         try {
            return LocalDate.parse(s.trim()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
         } catch (Exception var3) {
            this.plugin.getLogger().warning("seasons.start '" + s + "' is not a date (example: 2026-12-01). Starting now.");
         }
      }

      return System.currentTimeMillis();
   }

   private long endFor(long from) {
      String mode = this.plugin.getConfig().getString("seasons.mode", "length").toLowerCase(Locale.ROOT);
      ZoneId zone = ZoneId.systemDefault();
      LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(from), zone);
      switch (mode) {
         case "weekly":
            LocalDate monday = at.toLocalDate().plusDays(8 - at.getDayOfWeek().getValue());
            return monday.atStartOfDay(zone).toInstant().toEpochMilli();
         case "monthly":
            return at.toLocalDate().withDayOfMonth(1).plusMonths(1L).atStartOfDay(zone).toInstant().toEpochMilli();
         case "date":
            try {
               long t = LocalDate.parse(this.plugin.getConfig().getString("seasons.end-date", "").trim())
                  .plusDays(1L)
                  .atStartOfDay(zone)
                  .toInstant()
                  .toEpochMilli();
               if (t > from) {
                  return t;
               }
            } catch (Exception var10) {
            }
         default:
            long len = length(this.plugin.getConfig().getString("seasons.length", "30d"));
            return from + len;
      }
   }

   static long length(String text) {
      long total = 0L;
      Matcher m = Pattern.compile("(\\d+)\\s*([wdhm])").matcher(String.valueOf(text).toLowerCase(Locale.ROOT));

      while (m.find()) {
         long n = Long.parseLong(m.group(1));
         String var6 = m.group(2);
         switch (var6) {
            case "w":
               total += n * 7L * 86400000L;
               break;
            case "d":
               total += n * 86400000L;
               break;
            case "h":
               total += n * 3600000L;
               break;
            default:
               total += n * 60000L;
         }
      }

      return total > 0L ? total : 2592000000L;
   }

   private void tick() {
      if (this.enabled() && this.ready) {
         if (this.plugin.tokens().storage().shared() && ++this.polls % 3 == 0) {
            this.plugin.tokens().meta("season").thenAccept(v -> {
               if (v != null) {
                  int old = this.number;
                  if (this.parse(v) && this.number != old) {
                     this.plugin.menus().renderAll();
                  }
               }
            });
         }

         if (System.currentTimeMillis() >= this.end && !this.ending) {
            this.finish(false);
         }
      }
   }

   public void finish(boolean early) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return;
      }
      if (this.enabled() && this.ready && !this.ending) {
         this.ending = true;
         int n = this.number;
         long from = this.start;
         String title = this.name(n);
         boolean balance = "balance".equalsIgnoreCase(this.plugin.getConfig().getString("seasons.ranking", "earned"));
         int size = Math.max(1, this.plugin.getConfig().getInt("seasons.top-size", 10));
         this.plugin.tokens().claim(new UUID(0L, 0L), "season-end-" + n).thenAccept(first -> {
            if (!first) {
               this.ending = false;
               this.tick();
            } else {
               Sched.async(() -> {
                  List<Storage.Account> top = new ArrayList<>();

                  try {
                     this.plugin.tokens().storage().flush();
                     top = balance ? this.plugin.tokens().storage().top(size) : this.plugin.tokens().storage().topEarned("s" + n, size);
                  } catch (Throwable var10) {
                     this.plugin.getLogger().warning("Seasons: could not read the ranking: " + var10.getMessage());
                  }

                  List<Storage.Account> winners = top;
                  Sched.global(() -> this.conclude(n, from, title, winners, early));
               });
            }
         });
      }
   }

   private void conclude(int n, long from, String title, List<Storage.Account> winners, boolean early) {
      long now = System.currentTimeMillis();
      StringBuilder sb = new StringBuilder(title.replace("|", "/")).append('|').append(from).append('|').append(now).append('|');

      for (int i = 0; i < winners.size(); i++) {
         Storage.Account a = winners.get(i);
         if (i > 0) {
            sb.append(';');
         }

         sb.append(a.uuid).append(':').append(a.name == null ? "?" : a.name.replace(":", "").replace(";", "")).append(':').append(a.tokens);
      }

      this.plugin.tokens().meta("season-" + n, sb.toString());
      this.rewards(n, title, winners);
      this.applyReset();
      this.number = n + 1;
      this.start = now;
      this.end = this.endFor(now);
      this.save();
      this.ending = false;
      if (this.plugin.getConfig().getBoolean("seasons.announce", true)) {
         this.announceEnd(n, title, winners);
      }

      this.plugin.tokens().refreshTop(true);
      this.plugin.menus().renderAll();
      this.plugin.getLogger().info("Seasons: " + title + " ended" + (early ? " early" : "") + ". " + this.name() + " started.");
   }

   private void rewards(int n, String title, List<Storage.Account> winners) {
      ConfigurationSection rewards = this.plugin.getConfig().getConfigurationSection("seasons.rewards");

      for (int i = 0; i < winners.size(); i++) {
         Storage.Account a = winners.get(i);
         if (a.uuid != null) {
            int place = i + 1;
            ConfigurationSection r = rewards == null ? null : rewards.getConfigurationSection(String.valueOf(place));
            if (r == null && rewards != null) {
               r = rewards.getConfigurationSection("default");
            }

            if (r != null) {
               this.pay(a.uuid, a.name, place, a.tokens, title, r);
            }
         }
      }

      ConfigurationSection part = this.plugin.getConfig().getConfigurationSection("seasons.participation");
      if (part != null && part.getLong("tokens", 0L) > 0L) {
         long need = part.getLong("min-earned", 1L);
         long give = part.getLong("tokens", 0L);
         int skip = winners.size();
         Sched.async(() -> {
            try {
               for (Storage.Account a : this.plugin.tokens().storage().topEarned("s" + n, 5000)) {
                  if ((skip <= 0 || !winners.stream().anyMatch(w -> w.uuid != null && w.uuid.equals(a.uuid))) && a.tokens >= need && a.uuid != null) {
                     this.plugin.tokens().give(a.uuid, a.name, give, "season " + n + " participation");
                  }
               }
            } catch (Throwable var10x) {
               this.plugin.getLogger().warning("Seasons: participation rewards failed: " + var10x.getMessage());
            }
         });
      }
   }

   private void pay(UUID id, String name, int place, long amount, String title, ConfigurationSection r) {
      long tokens = r.getLong("tokens", 0L);
      if (tokens > 0L) {
         this.plugin.tokens().give(id, name, tokens, "season reward #" + place);
      }

      String[] pairs = new String[]{
         "{player}",
         name == null ? "" : name,
         "{place}",
         String.valueOf(place),
         "{amount}",
         Num.commas(amount),
         "{season}",
         title,
         "{reward}",
         Num.commas(tokens)
      };

      for (String cmd : r.getStringList("commands")) {
         String line = Placeholders.pairs(cmd, pairs).trim();
         if (line.startsWith("/")) {
            line = line.substring(1);
         }

         if (!line.isEmpty()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
         }
      }

      Player online = Bukkit.getPlayer(id);
      String msg = r.getString("message", this.plugin.lang().raw("seasons.reward"));
      if (online != null) {
         Titles.show(online, "season", pairs);
      }

      if (online != null && msg != null && !msg.isEmpty()) {
         Lang.chat(online, msg, pairs);
      } else if (online == null) {
         this.plugin.tokens().meta("season-note-" + id, Placeholders.pairs(msg, pairs));
      }
   }

   private void applyReset() {
      String reset = this.plugin.getConfig().getString("seasons.reset", "none").toLowerCase(Locale.ROOT);
      if (!reset.equals("none")) {
         int keep = reset.equals("percent") ? Math.max(0, Math.min(100, this.plugin.getConfig().getInt("seasons.keep-percent", 0))) : 0;
         long first = this.plugin.getConfig().getLong("first-join-tokens", 0L);
         Sched.async(() -> {
            try {
               for (Storage.Account a : this.plugin.tokens().storage().all()) {
                  long value = reset.equals("percent") ? a.tokens * keep / 100L : first;
                  if (value != a.tokens) {
                     this.plugin.tokens().set(a.uuid, a.name, value, "season reset");
                  }
               }
            } catch (Throwable var9) {
               this.plugin.getLogger().warning("Seasons: reset of the balances failed: " + var9.getMessage());
            }
         });
      }
   }

   private void announceEnd(int n, String title, List<Storage.Account> winners) {
      for (String line : this.plugin.lang().lines("seasons.ended", "{season}", title, "{next}", this.name(), "{time}", this.timeLeft())) {
         Lang.broadcast(Placeholders.apply(line, null));
      }

      int shown = Math.min(3, winners.size());

      for (int i = 0; i < shown; i++) {
         Storage.Account a = winners.get(i);

         for (String line : this.plugin
            .lang()
            .lines("seasons.winner", "{place}", String.valueOf(i + 1), "{player}", a.name == null ? "?" : a.name, "{amount}", Num.commas(a.tokens))) {
            Lang.broadcast(Placeholders.apply(line, null));
         }
      }
   }

   public CompletableFuture<String[]> archived(int n) {
      return this.plugin.tokens().meta("season-" + n).thenApply(v -> v == null ? null : v.split("\\|", 4));
   }

   public void notes(Player p) {
      String key = "season-note-" + p.getUniqueId();
      this.plugin.tokens().meta(key).thenAccept(v -> {
         if (v != null && !v.isEmpty()) {
            this.plugin.tokens().meta(key, null);
            Lang.chat(p, v);
         }
      });
   }
}
