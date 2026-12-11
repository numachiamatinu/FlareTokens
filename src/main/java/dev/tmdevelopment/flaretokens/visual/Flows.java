package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * The three windows: pay, confirm a purchase, confirm an undo. Each one opens as a dialog window where the server can
 * (Paper 1.21.7+) and the visuals.yml switch is on; otherwise the caller keeps its own way (chat command, chest menu).
 */
public final class Flows {
   private final FlareTokens plugin;
   private final Visuals visuals;

   Flows(FlareTokens plugin, Visuals visuals) {
      this.plugin = plugin;
      this.visuals = visuals;
   }

   private ConfigurationSection c(String which) {
      ConfigurationSection s = this.visuals.config().getConfigurationSection("dialogs." + which);
      return s == null ? this.visuals.config().createSection("dialogs." + which) : s;
   }

   private List<String> lines(List<String> raw, Player p, String[] pairs) {
      List<String> out = new ArrayList<>();
      for (String l : raw) {
         out.add(this.visuals.text(l, p, pairs));
      }

      return out;
   }

   /**
    * The pay window: a box for the player and the amount (a slider up to the balance, or a box). Send runs
    * /tokens pay as the player himself, so every rule of payments stays the same (limits, cooldown, offline...).
    * false: the window cannot open here (the caller shows the usage).
    */
   public boolean pay(Player p, String target) {
      if (!this.visuals.dialog("pay")) {
         return false;
      }

      ConfigurationSection c = this.c("pay");
      long balance = this.plugin.tokens().balance(p.getUniqueId());
      long need = Math.max(1L, this.plugin.getConfig().getLong("pay.min-amount", 1L));
      if (balance < need) {
         // nothing to send: no window with empty boxes
         this.plugin.lang().send(p, "visuals.pay-none", "{min}", Num.commas(need));
         return true;
      }

      long min = Math.max(1L, this.plugin.getConfig().getLong("pay.min-amount", 1L));
      String[] pairs = new String[]{"{balance}", Num.commas(balance), "{min}", Num.commas(min), "{target}", target == null ? "" : target};
      dev.tmdevelopment.flaretokens.modern.Dialogs.Spec s = new dev.tmdevelopment.flaretokens.modern.Dialogs.Spec();
      s.title = this.visuals.text(c.getString("title", "&#FFC83D&lPay tokens"), p, pairs);
      s.body = this.lines(c.getStringList("body"), p, pairs);
      s.width = Math.max(100, Math.min(1024, c.getInt("width", 240)));
      s.textKey = "player";
      s.textLabel = this.visuals.text(c.getString("player-label", "&#D9B8FFPlayer"), p, pairs);
      s.textInitial = target == null ? "" : target;
      s.amountKey = "amount";
      s.amountLabel = this.visuals.text(c.getString("amount-label", "&#FFC83DAmount"), p, pairs);
      String maxRaw = c.getString("slider-max", "balance");
      long max = "balance".equalsIgnoreCase(maxRaw) ? balance : Math.min(balance, Math.max(1L, Num.parse(maxRaw)));
      String input = c.getString("amount-input", "auto").toLowerCase(java.util.Locale.ROOT);
      long limit = Math.max(2L, c.getLong("slider-limit", 100000L));
      // a slider needs room (max above min) and stays precise only up to a point: a box beyond it
      s.slider = max > min && (input.equals("slider") || input.equals("auto") && max <= limit);
      if (s.slider) {
         s.sliderMin = min;
         s.sliderMax = max;
         s.sliderStep = Math.max(1L, c.getLong("slider-step", 1L));
         long start = Num.parse(c.getString("start-amount", "10%").replace("%", "")) ;
         s.sliderInitial = c.getString("start-amount", "10%").endsWith("%") ? Math.max(min, Math.round(max * Math.max(0, Math.min(100, start)) / 100.0)) : Math.max(min, start);
      } else {
         s.amountInitial = c.getString("box-start", "");
      }

      s.yes = this.visuals.text(c.getString("send", "&aSend"), p, pairs);
      s.yesTooltip = this.visuals.text(c.getString("send-tooltip", ""), p, pairs);
      s.no = this.visuals.text(c.getString("cancel", "&cCancel"), p, pairs);
      s.buttonWidth = Math.max(40, Math.min(1024, c.getInt("button-width", 150)));
      s.escape = c.getBoolean("close-with-escape", true);
      this.show(p, s, answer -> {
         String who = answer.text("player").trim();
         String amount = answer.text("amount").trim();
         if (who.isEmpty() || amount.isEmpty()) {
            // an answer for the window: what is missing, and the window again with what was written
            this.plugin.lang().send(p, who.isEmpty() ? "visuals.pay-no-player" : "visuals.pay-no-amount");
            Sched.later(p, 2L, () -> this.pay(p, who.isEmpty() ? null : who));
            return;
         }

         p.performCommand("flaretokens pay " + who.split("\\s+")[0] + " " + amount.split("\\s+")[0]);
      }, null);
      return true;
   }

   /**
    * A yes / no window about one thing (a purchase, an undo). which: buy or undo (dialogs.buy, dialogs.undo).
    * false: the window cannot open here (the caller uses its chest menu).
    */
   public boolean confirm(Player p, String which, ItemStack item, String[] pairs, Runnable yes, Runnable no) {
      if (!this.visuals.dialog(which)) {
         return false;
      }

      ConfigurationSection c = this.c(which);
      dev.tmdevelopment.flaretokens.modern.Dialogs.Spec s = new dev.tmdevelopment.flaretokens.modern.Dialogs.Spec();
      s.title = this.visuals.text(c.getString("title", ""), p, pairs);
      s.body = this.lines(c.getStringList("body"), p, pairs);
      s.width = Math.max(100, Math.min(1024, c.getInt("width", 240)));
      if (item != null && c.getBoolean("show-item", true)) {
         s.item = item;
         s.itemText = this.lines(c.getStringList("item-text"), p, pairs);
      }

      s.yes = this.visuals.text(c.getString("confirm", "&aYes"), p, pairs);
      s.yesTooltip = this.visuals.text(c.getString("confirm-tooltip", ""), p, pairs);
      s.no = this.visuals.text(c.getString("cancel", "&cNo"), p, pairs);
      s.noTooltip = this.visuals.text(c.getString("cancel-tooltip", ""), p, pairs);
      s.buttonWidth = Math.max(40, Math.min(1024, c.getInt("button-width", 150)));
      s.escape = c.getBoolean("close-with-escape", true);
      this.show(p, s, a -> yes.run(), no);
      return true;
   }

   private void show(Player p, dev.tmdevelopment.flaretokens.modern.Dialogs.Spec s, Consumer<dev.tmdevelopment.flaretokens.modern.Dialogs.Answer> yes, Runnable no) {
      Sched.run(p, () -> {
         // a dialog over an open chest would leave the chest open behind it on the server
         if (p.getOpenInventory() != null && p.getOpenInventory().getTopInventory() != null
            && p.getOpenInventory().getTopInventory().getType() != org.bukkit.event.inventory.InventoryType.CRAFTING) {
            p.closeInventory();
         }

         try {
            dev.tmdevelopment.flaretokens.modern.Dialogs.show(p, s,
               a -> Sched.run(p, () -> {
                  if (p.isOnline()) {
                     yes.accept(a);
                  }
               }),
               no == null ? null : () -> Sched.run(p, () -> {
                  if (p.isOnline()) {
                     no.run();
                  }
               }));
         } catch (Throwable e) {
            this.plugin.getLogger().warning("Could not open a dialog window: " + e);
         }
      });
   }
}
