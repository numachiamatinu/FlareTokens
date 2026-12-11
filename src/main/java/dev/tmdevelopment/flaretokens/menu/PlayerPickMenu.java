package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/** Settings > Players > Manage a player: the players online (click one), and a search for anyone who ever joined. */
final class PlayerPickMenu extends Gui {
   private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
   private int page;

   PlayerPickMenu(FlareTokens plugin, Player viewer) {
      super(plugin, viewer);
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.settings.title").replace("{page}/{pages}", plain(this.lang().raw("gui.players.pick.name")));
   }

   static String plain(String s) {
      return s.replaceAll("\\{color!?\\}", "").replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "");
   }

   @Override
   protected int rows() {
      return 6;
   }

   @Override
   protected void build() {
      List<String> info = new ArrayList<>();
      for (String l : this.lang().lines("gui.players.pick.info")) {
         info.add("&#CFCADF" + l);
      }

      this.set(4, symbol(this.item("PLAYER_HEAD", "{color!}" + this.lang().raw("gui.players.pick.name"), info, false), "PLAYER_HEAD", "gui.settings.opt.players-manage"));
      List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
      online.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
      int pages = Math.max(1, (online.size() + SLOTS.length - 1) / SLOTS.length);
      this.page = Math.max(0, Math.min(this.page, pages - 1));
      for (int i = 0; i < SLOTS.length; i++) {
         int at = this.page * SLOTS.length + i;
         if (at >= online.size()) {
            break;
         }

         Player p = online.get(at);
         long bal = this.plugin.tokens().balance(p.getUniqueId());
         this.set(SLOTS[i], this.button("head:" + p.getName(), "gui.players.pick.player", "{player}", p.getName(), "{tokens}", Num.commas(Math.max(0L, bal))),
            e -> PlayerMenu.open(this.plugin, this.viewer, p.getName()));
      }

      if (online.isEmpty()) {
         this.set(22, this.button("GRAY_DYE", "gui.players.pick.nobody", new String[0]));
      }

      if (this.page > 0) {
         this.set(45, this.button("ARROW", "gui.common.previous", new String[0]), e -> {
            this.page--;
            this.refresh();
         });
      }

      if (this.page < pages - 1) {
         this.set(53, this.button("ARROW", "gui.common.next", new String[0]), e -> {
            this.page++;
            this.refresh();
         });
      }

      this.set(47, this.button("NAME_TAG", "gui.players.pick.search", new String[0]), e -> this.plugin.chatInput().ask(this.viewer, "settings.ask-player", "", text -> {
         String name = text.trim();
         if (!name.matches("[A-Za-z0-9_.*-]{1,36}")) {
            this.lang().send(this.viewer, "general.player-not-found", "{target}", name);
            this.openLater();
            return;
         }

         PlayerMenu.open(this.plugin, this.viewer, name);
      }, this::openLater));
      this.set(48, this.button("LIME_DYE", "gui.players.refresh", new String[0]), e -> this.refresh());
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.PLAYERS).openLater());
      this.set(50, this.button("BARRIER", "gui.common.close", new String[0]), e -> Sched.next(this.viewer, () -> this.viewer.closeInventory()));
      this.fill();
   }
}
