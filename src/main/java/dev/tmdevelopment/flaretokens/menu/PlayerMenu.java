package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.AdminLog;
import dev.tmdevelopment.flaretokens.feature.Boosters;
import dev.tmdevelopment.flaretokens.feature.Sales;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Everything staff can do to one player in one place: balance (give, take, set), history, personal booster, the
 * bounty on him, and a fresh start for the daily streak, the purchase limits and the missions. Balances go through
 * the same commands as /tokens give, so messages, history and the admin log are the same.
 */
final class PlayerMenu extends Gui {
   private final UUID id;
   private final String name;
   private long balance = -1L;
   private long streak = -1L;
   private long txs = -1L;
   /** the server he is on (any of the network), null = offline */
   private String server;

   private PlayerMenu(FlareTokens plugin, Player viewer, UUID id, String name) {
      super(plugin, viewer);
      this.id = id;
      this.name = name;
   }

   /** Finds the player (online or not) and opens his page; a name nobody has says so. */
   static void open(FlareTokens plugin, Player viewer, String name) {
      Player online = Bukkit.getPlayerExact(name);
      if (online != null) {
         new PlayerMenu(plugin, viewer, online.getUniqueId(), online.getName()).load();
         return;
      }

      Sched.on(viewer, plugin.tokens().find(name)).thenAccept(acc -> {
         if (acc == null) {
            plugin.lang().send(viewer, "general.player-not-found", "{target}", name);
            new PlayerPickMenu(plugin, viewer).openLater();
         } else {
            new PlayerMenu(plugin, viewer, acc.uuid, acc.name == null || acc.name.isEmpty() ? name : acc.name).load();
         }
      });
   }

   /** Reads balance, streak and history count (from the database when he is offline), then opens. */
   private void load() {
      CompletableFuture<Long> bal = this.plugin.tokens().isLoaded(this.id)
         ? CompletableFuture.completedFuture(this.plugin.tokens().balance(this.id))
         : this.plugin.tokens().fetch(this.id);
      CompletableFuture<Long> st = this.plugin.daily().streakOf(this.id);
      CompletableFuture<Long> hc = this.plugin.tokens().historyCount(this.id);
      CompletableFuture<String> at = this.plugin.network().where(this.id);
      CompletableFuture.allOf(bal, st, hc, at).whenComplete((v, error) -> Sched.next(this.viewer, () -> {
         try {
            this.server = at.getNow(null);
         } catch (RuntimeException e) {
            this.server = null;
         }

         this.balance = value(bal);
         this.streak = value(st);
         this.txs = value(hc);
         if (this.viewer.isOnline()) {
            if (this.inventory() != null && this.viewer.getOpenInventory().getTopInventory().getHolder() == this) {
               this.refresh();
            } else {
               this.open();
            }
         }
      }));
   }

   private static long value(CompletableFuture<Long> f) {
      try {
         Long v = f.getNow(null);
         return v == null ? -1L : v;
      } catch (RuntimeException e) {
         return -1L;
      }
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.players.title").replace("{player}", this.name);
   }

   @Override
   protected int rows() {
      return 6;
   }

   private String n(long v) {
      return v < 0L ? "-" : Num.commas(v);
   }

   @Override
   protected void build() {
      String where = Bukkit.getPlayer(this.id) != null || this.server != null
         ? this.lang().raw("gui.players.online").replace("{server}", this.server == null ? this.plugin.tokens().serverName() : this.server)
         : this.lang().raw("gui.players.offline");
      long bounty = this.plugin.social().bounties().on(this.id);
      Boosters.Entry boost = this.plugin.boosters().personal(this.id);
      boolean boosted = boost != null && boost.until > System.currentTimeMillis();
      String[] pairs = new String[]{
         "{player}", this.name,
         "{tokens}", this.n(this.balance),
         "{state}", where,
         "{history}", this.n(this.txs),
         "{streak}", this.n(this.streak),
         "{bounty}", Num.commas(bounty),
         "{booster}", boosted ? Boosters.format(boost.multiplier) + "x · " + Sales.format(boost.until - System.currentTimeMillis()) : this.lang().raw("gui.common.off"),
         "{uuid}", this.id.toString()
      };
      this.set(4, this.button("head:" + this.name, "gui.players.head", pairs));
      this.set(19, this.button("GOLD_INGOT", "gui.players.give", pairs), e -> this.amount("give"));
      this.set(20, this.button("REDSTONE", "gui.players.take", pairs), e -> this.amount("remove"));
      this.set(21, this.button("ANVIL", "gui.players.set", pairs), e -> this.amount("set"));
      this.set(23, this.button("BOOK", "gui.players.history", pairs), e -> Sched.next(this.viewer, () -> {
         if (!this.plugin.menus().openHistory(this.viewer, this.id, this.name, null)) {
            this.lang().send(this.viewer, "general.no-permission");
         }
      }));
      this.set(24, this.button(boosted ? "BLAZE_POWDER" : "GRAY_DYE", "gui.players.booster", pairs), e -> {
         if (e.isRightClick()) {
            this.command("booster stop " + this.name);
            this.reopen();
            return;
         }

         this.plugin.chatInput().ask(this.viewer, "settings.ask-booster", "", text -> {
            String[] p = text.trim().split("\\s+");
            if (p.length == 2) {
               this.command("booster " + p[0] + " " + p[1] + " " + this.name);
            } else {
               this.lang().send(this.viewer, "settings.option-invalid", "{input}", text, "{hint}", this.lang().raw("gui.players.booster-hint"));
            }

            this.reopen();
         }, this::openLater, "{player}", this.name);
      });
      this.set(25, this.button(bounty > 0L ? "IRON_SWORD" : "GRAY_DYE", "gui.players.bounty", pairs), e -> {
         if (bounty <= 0L) {
            this.lang().send(this.viewer, "players.no-bounty", "{target}", this.name);
            return;
         }

         this.confirm("gui.players.bounty", pairs, () -> {
            long total = this.plugin.social().bounties().cancel(this.id, true, this.viewer.getName());
            AdminLog.log(this.viewer, "bounty-remove", this.name, total, "refunded");
            this.lang().send(this.viewer, "players.bounty-removed", "{target}", this.name, "{amount}", Num.commas(total));
         });
      });
      this.set(30, this.button("CLOCK", "gui.players.daily", pairs), e -> this.confirm("gui.players.daily", pairs, () -> {
         this.plugin.daily().reset(this.id);
         AdminLog.log(this.viewer, "daily-reset", this.name, 0L, "");
         this.lang().send(this.viewer, "players.daily-reset", "{target}", this.name);
      }));
      this.set(31, this.button("CHEST", "gui.players.limits", pairs), e -> this.confirm("gui.players.limits", pairs, () ->
         Sched.on(this.viewer, this.plugin.tokens().resetBought(this.id.toString())).thenAccept(count -> {
            AdminLog.log(this.viewer, "limits-reset", this.name, 0L, count + " rows");
            this.lang().send(this.viewer, "players.limits-reset", "{target}", this.name, "{count}", String.valueOf(count));
         })));
      this.set(32, this.button("WRITTEN_BOOK", "gui.players.quests", pairs), e -> this.confirm("gui.players.quests", pairs, () -> {
         this.plugin.quests().reset(this.id);
         AdminLog.log(this.viewer, "quests-reset", this.name, 0L, "");
         this.lang().send(this.viewer, "players.quests-reset", "{target}", this.name);
      }));
      this.set(48, this.button("LIME_DYE", "gui.players.refresh", new String[0]), e -> this.load());
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new PlayerPickMenu(this.plugin, this.viewer).openLater());
      this.set(50, this.button("BARRIER", "gui.common.close", new String[0]), e -> Sched.next(this.viewer, () -> this.viewer.closeInventory()));
      this.fill();
   }

   /** give / remove / set: asks the amount in chat and runs the same command as /tokens. */
   private void amount(String what) {
      this.plugin.chatInput().ask(this.viewer, "settings.ask-player-" + what, "", text -> {
         String a = text.trim().replace(",", "").replace(".", "").replace(" ", "");
         if (!a.matches("\\d{1,18}")) {
            this.lang().send(this.viewer, "general.invalid-amount", "{input}", text.trim());
            this.openLater();
            return;
         }

         this.command(what + " " + this.name + " " + a);
         this.reopen();
      }, this::openLater, "{player}", this.name);
   }

   private void command(String args) {
      Bukkit.dispatchCommand(this.viewer, "flaretokens " + args);
   }

   /** The page again a moment later, when the change reached the database. */
   private void reopen() {
      Sched.later(this.viewer, 10L, () -> new PlayerMenu(this.plugin, this.viewer, this.id, this.name).load());
   }

   private void confirm(String path, String[] pairs, Runnable yes) {
      ItemStack thing = this.button("head:" + this.name, path, pairs);
      new ConfirmMenu(this.plugin, this.viewer, path + "-confirm", thing, pairs, () -> {
         yes.run();
         this.reopen();
      }, this::openLater).openLater();
   }
}
