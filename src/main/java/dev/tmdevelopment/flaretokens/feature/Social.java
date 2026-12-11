package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.File;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;

/**
 * Things players do with tokens together: redeem codes, payment requests, bounties and the lottery.
 * Codes live in codes.yml, bounties in bounties.yml and the running lottery in lottery.yml (data folder).
 */
public final class Social implements Listener {
   private final FlareTokens plugin;
   private final Map<UUID, Long> lastRedeem = new ConcurrentHashMap<>();
   /** target -> requester -> {amount, time} */
   private final Map<UUID, Map<UUID, long[]>> requests = new ConcurrentHashMap<>();
   private final Map<UUID, String> requestNames = new ConcurrentHashMap<>();
   private YamlConfiguration codes;
   private final java.util.Set<java.util.UUID> networkChecked = java.util.concurrent.ConcurrentHashMap.newKeySet();
   private final Bounties bountyData;
   private YamlConfiguration lottery;

   public Social(FlareTokens plugin) {
      this.plugin = plugin;
      this.bountyData = new Bounties(plugin);
      this.load();
   }

   public void load() {
      this.codes = YamlConfiguration.loadConfiguration(this.file("codes.yml"));
      this.bountyData.load();
      this.lottery = YamlConfiguration.loadConfiguration(this.file("lottery.yml"));
   }

   private File file(String name) {
      return new File(this.plugin.getDataFolder(), name);
   }

   private void save(YamlConfiguration y, String name) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.actorIn()) {
         return;
      }
      try {
         y.save(this.file(name));
      } catch (Exception e) {
         this.plugin.getLogger().warning("Could not save " + name + ": " + e.getMessage());
      }
   }

   private Lang lang() {
      return this.plugin.lang();
   }

   private static String n(long v) {
      return Num.commas(v);
   }

   // ---------------------------------------------------------------- redeem codes

   /** /tokens redeem CODE */
   public void redeem(Player p, String raw) {
      long now = System.currentTimeMillis();
      Long last = this.lastRedeem.get(p.getUniqueId());
      if (last != null && now - last < 2000L) {
         this.lang().send(p, "codes.slow");
         return;
      }

      this.lastRedeem.put(p.getUniqueId(), now);
      String code = raw.trim().toUpperCase(Locale.ROOT);
      ConfigurationSection c = this.codes.getConfigurationSection("codes." + code);
      if (!this.networkChecked.remove(p.getUniqueId()) && code.matches("[A-Z0-9_\\-]{1,32}") && this.plugin.tokens().shared()) {
         // a network on one database: the code may have been made, changed or deleted on another server
         Sched.on(p, this.plugin.tokens().meta("codedef-" + code)).whenComplete((v, e) -> {
            if (!p.isOnline()) {
               return;
            }

            if (e == null && v != null) {
               if (v.isEmpty()) {
                  if (this.codes.isConfigurationSection("codes." + code)) {
                     this.codes.set("codes." + code, null);
                     this.save(this.codes, "codes.yml");
                  }
               } else {
                  this.learn(code, v);
               }
            }

            this.lastRedeem.remove(p.getUniqueId());
            this.networkChecked.add(p.getUniqueId());
            this.redeem(p, code);
         });
         return;
      }

      if (c == null || !code.matches("[A-Z0-9_\\-]{1,32}")) {
         this.lang().send(p, "codes.unknown");
         Actions.sound(p, "sounds.error");
         return;
      }

      long expires = c.getLong("expires", 0L);
      if (expires > 0L && now > expires) {
         this.lang().send(p, "codes.expired");
         Actions.sound(p, "sounds.error");
         return;
      }

      long amount = Math.max(0L, c.getLong("amount", 0L));
      int uses = Math.max(0, c.getInt("uses", 0));
      String perm = c.getString("permission", "");
      if (!perm.isEmpty() && !p.hasPermission(perm)) {
         this.lang().send(p, "general.no-permission");
         return;
      }

      // once per player (also on other servers), then one of the uses of the code
      this.plugin.tokens().claim(p.getUniqueId(), "code-" + code + "-" + p.getUniqueId()).whenComplete((first, error) -> {
         if (error != null || !p.isOnline()) {
            return;
         }

         if (!Boolean.TRUE.equals(first)) {
            this.lang().send(p, "codes.already");
            Actions.sound(p, "sounds.error");
            return;
         }

         Runnable give = () -> {
            this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, "redeem " + code);
            this.lang().send(p, "codes.redeemed", "{code}", code, "{amount}", n(amount));
            Actions.sound(p, "sounds.receive");
            for (String cmd : c.getStringList("commands")) {
               Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", p.getName()));
            }
         };
         if (uses <= 0) {
            give.run();
         } else {
            Sched.on(p, this.plugin.tokens().reserve("*", "code." + code, "all", uses)).whenComplete((ok, e2) -> {
               if (!p.isOnline()) {
                  return;
               }

               if (Boolean.TRUE.equals(ok)) {
                  give.run();
               } else {
                  this.lang().send(p, "codes.used-up");
                  Actions.sound(p, "sounds.error");
               }
            });
         }
      });
   }

   /** A code made on another server of the network (amount|uses|expires|by), kept in codes.yml from now on. */
   private boolean learn(String code, String v) {
      String[] f = v.split("\\|", 4);
      if (f.length < 3) {
         return false;
      }

      try {
         String base = "codes." + code + ".";
         this.codes.set(base + "amount", Long.parseLong(f[0]));
         this.codes.set(base + "uses", Integer.parseInt(f[1]));
         this.codes.set(base + "expires", Long.parseLong(f[2]));
         this.codes.set(base + "created-by", f.length > 3 ? f[3] : "network");
         this.save(this.codes, "codes.yml");
         return true;
      } catch (NumberFormatException e) {
         return false;
      }
   }

   /** The codes of codes.yml (for the settings menu). */
   public ConfigurationSection codesSection() {
      return this.codes == null ? null : this.codes.getConfigurationSection("codes");
   }

   public int codeCount() {
      ConfigurationSection c = this.codesSection();
      return c == null ? 0 : c.getKeys(false).size();
   }

   /** /tokens code create|delete|list */
   public void codeCommand(CommandSender s, String label, String[] args) {
      String what = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "list";
      if (what.equals("create") && args.length >= 4) {
         String code = args[2].toUpperCase(Locale.ROOT);
         long amount = Num.parse(args[3]);
         int uses = args.length >= 5 ? (int) Math.max(0L, Num.parse(args[4])) : 0;
         long days = args.length >= 6 ? Math.max(0L, Num.parse(args[5])) : 0L;
         if (!code.matches("[A-Z0-9_\\-]{1,32}") || amount <= 0L) {
            this.lang().send(s, "codes.usage", "{label}", label);
            return;
         }

         if (this.codes.isConfigurationSection("codes." + code)) {
            // never overwritten by mistake
            this.lang().send(s, "codes.exists", "{code}", code, "{label}", label);
            return;
         }

         String base = "codes." + code + ".";
         this.codes.set(base + "amount", amount);
         this.codes.set(base + "uses", uses);
         this.codes.set(base + "expires", days > 0L ? System.currentTimeMillis() + days * 86400000L : 0L);
         this.codes.set(base + "created-by", s.getName());
         this.save(this.codes, "codes.yml");
         if (this.plugin.tokens().shared()) {
            this.plugin.tokens().meta("codedef-" + code, amount + "|" + uses + "|" + this.codes.getLong(base + "expires") + "|" + s.getName());
         }
         dev.tmdevelopment.flaretokens.data.AdminLog.log(s, "code-create", code, amount, (uses == 0 ? "∞" : String.valueOf(uses)) + " uses" + (days > 0L ? ", " + days + "d" : ""));
         this.lang().send(s, "codes.created", "{code}", code, "{amount}", n(amount), "{uses}", uses == 0 ? "∞" : String.valueOf(uses),
            "{days}", days == 0L ? "∞" : String.valueOf(days));
      } else if (what.equals("delete") && args.length >= 3) {
         String code = args[2].toUpperCase(Locale.ROOT);
         if (this.codes.getConfigurationSection("codes." + code) == null) {
            this.lang().send(s, "codes.unknown");
            return;
         }

         this.codes.set("codes." + code, null);
         this.save(this.codes, "codes.yml");
         if (this.plugin.tokens().shared()) {
            this.plugin.tokens().meta("codedef-" + code, "");
         }
         dev.tmdevelopment.flaretokens.data.AdminLog.log(s, "code-delete", code, 0L, "");
         this.lang().send(s, "codes.deleted", "{code}", code);
      } else if (what.equals("list") && this.plugin.tokens().shared() && !(args.length > 2 && args[2].equals("\u0000"))) {
         // a network on one database: codes made or deleted on the other servers first
         this.plugin.tokens().metaPrefix("codedef-").whenComplete((all, e) -> {
            if (e == null && all != null) {
               for (java.util.Map.Entry<String, String> en : all.entrySet()) {
                  String code = en.getKey().substring("codedef-".length());
                  if (en.getValue() == null || en.getValue().isEmpty()) {
                     if (this.codes.isConfigurationSection("codes." + code)) {
                        this.codes.set("codes." + code, null);
                        this.save(this.codes, "codes.yml");
                     }
                  } else if (!this.codes.isConfigurationSection("codes." + code)) {
                     this.learn(code, en.getValue());
                  }
               }
            }
            this.codeCommand(s, label, new String[]{args[0], "list", "\u0000"});
         });
      } else if (what.equals("list")) {
         ConfigurationSection all = this.codes.getConfigurationSection("codes");
         if (all == null || all.getKeys(false).isEmpty()) {
            this.lang().send(s, "codes.none");
            return;
         }

         this.lang().send(s, "codes.list-header");
         for (String code : all.getKeys(false)) {
            ConfigurationSection c = all.getConfigurationSection(code);
            long exp = c.getLong("expires", 0L);
            String left = exp <= 0L ? "∞" : (exp < System.currentTimeMillis() ? "0" : String.valueOf((exp - System.currentTimeMillis()) / 86400000L + 1L));
            this.lang().send(s, "codes.list-line", "{code}", code, "{amount}", n(c.getLong("amount")), "{uses}",
               c.getInt("uses") == 0 ? "∞" : String.valueOf(c.getInt("uses")), "{days}", left);
         }
      } else {
         this.lang().send(s, "codes.usage", "{label}", label);
      }
   }

   // ---------------------------------------------------------------- payment requests

   /** /tokens request <player> <amount> | accept <player> | deny <player> */
   public void request(Player p, String label, String[] args) {
      if (!this.plugin.getConfig().getBoolean("requests.enabled", false)) {
         this.lang().send(p, "requests.disabled");
         return;
      }

      if (args.length >= 3 && (args[1].equalsIgnoreCase("accept") || args[1].equalsIgnoreCase("deny"))) {
         this.answer(p, label, args[2], args[1].equalsIgnoreCase("accept"));
         return;
      }

      if (args.length < 3) {
         this.lang().send(p, "requests.usage", "{label}", label);
         return;
      }

      Player target = Bukkit.getPlayerExact(args[1]);
      long amount = Num.parse(args[2]);
      if (target == null || !p.canSee(target)) {
         this.lang().send(p, "general.player-not-found", "{target}", args[1]);
         return;
      }

      if (target.equals(p)) {
         this.lang().send(p, "requests.self");
         return;
      }

      if (amount <= 0L) {
         this.lang().send(p, "general.invalid-amount", "{input}", args[2]);
         return;
      }

      Map<UUID, long[]> mine = this.requests.computeIfAbsent(target.getUniqueId(), k -> new ConcurrentHashMap<>());
      this.expire(mine);
      long[] old = mine.get(p.getUniqueId());
      if (old != null) {
         this.lang().send(p, "requests.pending", "{target}", target.getName());
         return;
      }

      if (mine.size() >= 5) {
         this.lang().send(p, "requests.busy", "{target}", target.getName());
         return;
      }

      mine.put(p.getUniqueId(), new long[]{amount, System.currentTimeMillis()});
      this.requestNames.put(p.getUniqueId(), p.getName());
      this.lang().send(p, "requests.sent", "{target}", target.getName(), "{amount}", n(amount));
      this.lang().send(target, "requests.received", "{player}", p.getName(), "{amount}", n(amount), "{label}", label,
         "{seconds}", String.valueOf(this.expireSeconds()));
      Actions.sound(target, "sounds.receive");
   }

   private long expireSeconds() {
      return Math.max(10L, this.plugin.getConfig().getLong("requests.expire-seconds", 120L));
   }

   private void expire(Map<UUID, long[]> mine) {
      long limit = System.currentTimeMillis() - this.expireSeconds() * 1000L;
      mine.values().removeIf(v -> v[1] < limit);
   }

   private void answer(Player p, String label, String fromName, boolean accept) {
      Map<UUID, long[]> mine = this.requests.get(p.getUniqueId());
      if (mine != null) {
         this.expire(mine);
      }

      UUID from = null;
      if (mine != null) {
         for (UUID id : mine.keySet()) {
            String name = this.requestNames.get(id);
            if (name != null && name.equalsIgnoreCase(fromName)) {
               from = id;
            }
         }
      }

      if (from == null) {
         this.lang().send(p, "requests.none", "{player}", fromName);
         return;
      }

      long[] r = mine.remove(from);
      Player requester = Bukkit.getPlayer(from);
      String name = this.requestNames.getOrDefault(from, fromName);
      if (!accept) {
         this.lang().send(p, "requests.denied", "{player}", name);
         if (requester != null) {
            this.lang().send(requester, "requests.denied-you", "{target}", p.getName(), "{amount}", n(r[0]));
         }

         return;
      }

      // the normal payment, with all its checks (balance, limits, tax, maximum balance)
      p.performCommand(label + " pay " + name + " " + r[0]);
   }

   // ---------------------------------------------------------------- bounties

   public boolean bountiesOn() {
      return this.plugin.getConfig().getBoolean("bounty.enabled", false);
   }

   public Bounties bounties() {
      return this.bountyData;
   }

   /** /tokens bounty [player [amount]] */
   public void bounty(CommandSender s, String label, String[] args) {
      if (!this.bountiesOn()) {
         this.lang().send(s, "bounty.disabled");
         return;
      }

      if (args.length < 2) {
         this.bountyData.list(s);
         return;
      }

      if (args.length < 3) {
         this.bountyData.show(s, args[1]);
         return;
      }

      if (!(s instanceof Player)) {
         this.lang().send(s, "general.players-only");
         return;
      }

      this.bountyData.place((Player) s, args[1], args[2]);
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onDeath(PlayerDeathEvent e) {
      if (this.bountiesOn()) {
         this.bountyData.killed(e.getEntity(), e.getEntity().getKiller());
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
      this.bountyData.seen(e.getPlayer());
   }

   // ---------------------------------------------------------------- lottery

   public boolean lotteryOn() {
      return this.plugin.getConfig().getBoolean("lottery.enabled", false);
   }

   private long ticketPrice() {
      return Math.max(1L, this.plugin.getConfig().getLong("lottery.ticket-price", 100L));
   }

   private long pot() {
      long pot = 0L;
      ConfigurationSection t = this.lottery.getConfigurationSection("tickets");
      if (t != null) {
         for (String k : t.getKeys(false)) {
            pot += t.getLong(k + ".count") * this.ticketPrice();
         }
      }

      return pot + Math.max(0L, this.plugin.getConfig().getLong("lottery.start-pot", 0L));
   }

   /** When the next draw is, from lottery.draw-times (e.g. ["20:00"]). */
   private LocalDateTime nextDraw() {
      LocalDateTime now = LocalDateTime.now();
      LocalDateTime best = null;
      for (String t : this.plugin.getConfig().getStringList("lottery.draw-times")) {
         try {
            LocalTime lt = LocalTime.parse(t.trim().length() == 4 ? "0" + t.trim() : t.trim());
            LocalDateTime at = LocalDateTime.of(LocalDate.now(), lt);
            if (!at.isAfter(now)) {
               at = at.plusDays(1L);
            }

            if (best == null || at.isBefore(best)) {
               best = at;
            }
         } catch (Exception ignored) {
         }
      }

      return best == null ? now.plusDays(1L).withHour(20).withMinute(0).withSecond(0) : best;
   }

   private String timeLeft() {
      long s = java.time.Duration.between(LocalDateTime.now(), this.nextDraw()).getSeconds();
      long h = s / 3600L;
      long m = s % 3600L / 60L;
      return h > 0L ? h + "h " + m + "m" : m + "m";
   }

   /** /tokens lottery [buy <tickets>] */
   public void lottery(CommandSender s, String label, String[] args) {
      if (!this.lotteryOn()) {
         this.lang().send(s, "lottery.disabled");
         return;
      }

      if (args.length >= 3 && args[1].equalsIgnoreCase("buy") && s instanceof Player) {
         Player p = (Player) s;
         long count = Num.parse(args[2]);
         long max = Math.max(1L, this.plugin.getConfig().getLong("lottery.max-tickets", 10L));
         String base = "tickets." + p.getUniqueId();
         long have = this.lottery.getLong(base + ".count", 0L);
         if (count <= 0L) {
            this.lang().send(p, "general.invalid-amount", "{input}", args[2]);
            return;
         }

         if (have + count > max) {
            this.lang().send(p, "lottery.max", "{max}", n(max), "{have}", n(have));
            return;
         }

         long cost = count * this.ticketPrice();
         this.plugin.tokens().spend(p, cost, "lottery tickets (" + count + ")", paid -> {
            if (!paid) {
               this.lang().send(p, "pay.not-enough", "{amount}", String.valueOf(cost), "{amount_commas}", n(cost));
               return;
            }

            long now = this.lottery.getLong(base + ".count", 0L) + count;
            this.lottery.set(base + ".count", now);
            this.lottery.set(base + ".name", p.getName());
            this.save(this.lottery, "lottery.yml");
            this.lang().send(p, "lottery.bought", "{tickets}", n(count), "{cost}", n(cost), "{have}", n(now), "{pot}", n(this.pot()), "{time}", this.timeLeft());
            Actions.sound(p, "sounds.buy");
         });
         return;
      }

      long mine = s instanceof Player ? this.lottery.getLong("tickets." + ((Player) s).getUniqueId() + ".count", 0L) : 0L;
      this.lang().send(s, "lottery.info", "{pot}", n(this.pot()), "{price}", n(this.ticketPrice()), "{have}", n(mine), "{time}", this.timeLeft(), "{label}", label);
   }

   /** Every minute: draws when the time has come. */
   public void tick() {
      if (this.bountiesOn()) {
         this.bountyData.tick();
      }

      if (!this.lotteryOn()) {
         return;
      }

      String key = this.nextDrawKeyPassed();
      if (key == null || key.equals(this.lottery.getString("last-draw", ""))) {
         return;
      }

      this.lottery.set("last-draw", key);
      this.draw();
   }

   /** The draw time that has just passed (within the last minute), as a key, or null. */
   private String nextDrawKeyPassed() {
      LocalDateTime now = LocalDateTime.now();
      for (String t : this.plugin.getConfig().getStringList("lottery.draw-times")) {
         try {
            LocalTime lt = LocalTime.parse(t.trim().length() == 4 ? "0" + t.trim() : t.trim());
            LocalDateTime at = LocalDateTime.of(LocalDate.now(), lt);
            long diff = java.time.Duration.between(at, now).getSeconds();
            if (diff >= 0L && diff < 120L) {
               return LocalDate.now() + " " + lt;
            }
         } catch (Exception ignored) {
         }
      }

      return null;
   }

   /** Draws a winner now (also /tokens lottery draw for admins). */
   public void draw() {
      ConfigurationSection t = this.lottery.getConfigurationSection("tickets");
      Map<String, Long> entries = new LinkedHashMap<>();
      long total = 0L;
      if (t != null) {
         for (String k : t.getKeys(false)) {
            long c = t.getLong(k + ".count", 0L);
            if (c > 0L) {
               entries.put(k, c);
               total += c;
            }
         }
      }

      long minPlayers = Math.max(1L, this.plugin.getConfig().getLong("lottery.min-players", 2L));
      if (entries.size() < minPlayers) {
         // too few players: the tickets stay for the next draw
         this.save(this.lottery, "lottery.yml");
         if (!entries.isEmpty()) {
            Lang.broadcast(dev.tmdevelopment.flaretokens.util.Placeholders.apply(this.lang().raw("lottery.postponed"), null, "{min}", String.valueOf(minPlayers)));
         }

         return;
      }

      long pick = ThreadLocalRandom.current().nextLong(total);
      String winner = null;
      for (Map.Entry<String, Long> e : entries.entrySet()) {
         pick -= e.getValue();
         if (pick < 0L) {
            winner = e.getKey();
            break;
         }
      }

      long pot = this.pot();
      double cut = Math.max(0.0, Math.min(100.0, this.plugin.getConfig().getDouble("lottery.house-cut-percent", 0.0)));
      long prize = (long) Math.floor(pot * (100.0 - cut) / 100.0);
      String name = t.getString(winner + ".name", "?");
      UUID id = UUID.fromString(winner);
      long tickets = entries.get(winner);
      this.lottery.set("tickets", null);
      this.save(this.lottery, "lottery.yml");
      this.plugin.tokens().give(id, name, prize, "lottery win");
      Lang.broadcast(dev.tmdevelopment.flaretokens.util.Placeholders.apply(this.lang().raw("lottery.winner"), null,
         "{player}", name, "{amount}", n(prize), "{tickets}", n(tickets), "{total}", n(total)));
   }
}
