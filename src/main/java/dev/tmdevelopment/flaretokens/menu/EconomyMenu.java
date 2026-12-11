package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Player;

/**
 * Settings → Players → Economy today: who earned the most tokens today (or this week) and what looks unusual.
 * Only earnings count (drops, playtime, quests, votes, daily...): buying tokens in a store, payments between
 * players, cheques and admin commands are not earnings, so a big purchase is never shown as strange.
 * A player is marked when he earned more than economy.alert-earned-per-day, or ten times the middle player of
 * the list. Click a player: his history.
 */
final class EconomyMenu extends Gui {
   private final boolean week;

   EconomyMenu(FlareTokens plugin, Player viewer) {
      this(plugin, viewer, false);
   }

   EconomyMenu(FlareTokens plugin, Player viewer, boolean week) {
      super(plugin, viewer);
      this.week = week;
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.economy.title");
   }

   @Override
   protected int rows() {
      return 6;
   }

   @Override
   protected void build() {
      List<Storage.Account> top = new ArrayList<>(this.plugin.tokens().top(this.week ? "weekly" : "daily"));
      top.removeIf(a -> a.tokens <= 0L);
      long total = 0L;
      for (Storage.Account a : top) {
         total += a.tokens;
      }

      long middle = top.isEmpty() ? 0L : top.get(top.size() / 2).tokens;
      long alert = this.plugin.getConfig().getLong("economy.alert-earned-per-day", 0L) * (this.week ? 7L : 1L);
      int strange = 0;
      for (Storage.Account a : top) {
         if (unusual(a.tokens, middle, alert, top.size())) {
            strange++;
         }
      }

      this.set(4, this.button(mat("SPYGLASS", "COMPASS"), "gui.economy.info", new String[]{
         "{period}", this.lang().raw(this.week ? "gui.economy.week" : "gui.economy.today"),
         "{total}", Num.commas(total), "{players}", String.valueOf(top.size()), "{strange}", String.valueOf(strange)}));
      int[] slots = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
      for (int i = 0; i < slots.length && i < top.size(); i++) {
         Storage.Account a = top.get(i);
         boolean odd = unusual(a.tokens, middle, alert, top.size());
         String name = a.name == null ? "?" : a.name;
         this.set(slots[i], this.button("head:" + name, odd ? "gui.economy.player-odd" : "gui.economy.player",
            new String[]{"{player}", name, "{place}", String.valueOf(i + 1), "{amount}", Num.commas(a.tokens)}),
            e -> this.plugin.menus().openHistory(this.viewer, a.uuid, name, null));
      }

      if (top.isEmpty()) {
         this.set(22, this.button("GRAY_DYE", "gui.economy.empty", new String[0]));
      }

      this.set(48, this.button("CLOCK", this.week ? "gui.economy.show-today" : "gui.economy.show-week", new String[0]),
         e -> new EconomyMenu(this.plugin, this.viewer, !this.week).openLater());
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.PLAYERS).openLater());
      this.set(50, this.button("BARRIER", "gui.common.close", new String[0]), e -> Sched.next(this.viewer, () -> this.viewer.closeInventory()));
      this.fill();
   }

   /** Over the line set in the config, or (with enough players to compare) ten times the middle one. */
   static boolean unusual(long earned, long middle, long alert, int players) {
      if (alert > 0L) {
         return earned > alert;
      }

      return players >= 4 && middle > 0L && earned > middle * 10L && earned >= 500L;
   }
}
