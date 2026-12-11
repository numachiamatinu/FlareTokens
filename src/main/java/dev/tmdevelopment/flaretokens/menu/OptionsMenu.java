package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Player;

/**
 * A submenu of /tokens settings: the options of one thing (payments, interest, a dialog window...). Same look as the
 * sections: the thing at the top, its options side by side in the middle, reload / back / close at the bottom.
 */
final class OptionsMenu extends Gui {
   /** Columns for n items on a row, as in the sections: centred, an even row keeps the middle free. */
   private static final int[][] SPREAD = new int[][]{{}, {4}, {3, 5}, {3, 4, 5}, {2, 3, 5, 6}, {2, 3, 4, 5, 6}, {1, 2, 3, 5, 6, 7}, {1, 2, 3, 4, 5, 6, 7}};
   private final String id;
   /** a list longer than 21 items goes on pages */
   private int page;

   OptionsMenu(FlareTokens plugin, Player viewer, String id) {
      super(plugin, viewer);
      this.id = id;
   }

   private Options.Sub sub() {
      return Options.get(this.plugin, this.id);
   }

   @Override
   protected String title() {
      Options.Sub s = this.sub();
      String raw = this.lang().raw("gui.settings.title");
      String name = s == null ? this.id : s.title(this.plugin);
      // the chest title has room for about 30 letters: a long name goes alone
      String full = raw.replace("{page}/{pages}", name);
      String plain = full.replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "");
      return plain.length() > 30 ? "&#9A95B0" + name : full;
   }

   @Override
   protected int rows() {
      return 6;
   }

   /** Slots of n items: one row up to 7, two rows up to 14, three rows up to 21. */
   static int[] slots(int n) {
      int rows = n <= 7 ? 1 : (n <= 14 ? 2 : 3);
      int[] out = new int[Math.min(n, 21)];
      int at = 0;
      int left = Math.min(n, 21);
      for (int r = 0; r < rows; r++) {
         int inRow = rows == 3 ? Math.min(7, left) : (r == 0 ? (left + (rows - r) - 1) / (rows - r) : left);
         for (int i = 0; i < inRow; i++) {
            out[at++] = (2 + r) * 9 + SPREAD[inRow][i];
         }

         left -= inRow;
      }

      return out;
   }

   @Override
   protected void build() {
      Options.Sub s = this.sub();
      if (s == null) {
         this.set(22, this.button("BARRIER", "gui.opt-common.gone", new String[0]));
         this.bottom(null);
         this.fill();
         return;
      }

      // the thing itself at the top: what it is and what the server is missing for it
      List<String> lore = new ArrayList<>();
      for (String l : this.lang().lines("gui.opt." + s.key + ".info")) {
         lore.add("&#CFCADF" + l);
      }

      if (s.need != null) {
         lore.addAll(s.need.missing(this.plugin));
      }

      if (s.pack && (s.need == null || s.need.ok())) {
         lore.add(this.lang().raw("gui.need.pack"));
      }

      List<String> help = Help.lore(this.plugin, s.key);
      lore.addAll(help);
      String name = s.name != null ? s.name : this.lang().raw("gui.opt." + s.key + ".name");
      if (help.isEmpty()) {
         this.set(4, symbol(this.item(s.icon, "{color!}" + name, lore, false), s.icon, "gui.settings.opt." + s.key));
      } else {
         String title = s.title(this.plugin);
         this.set(4, symbol(this.item(s.icon, "{color!}" + name, lore, false), s.icon, "gui.settings.opt." + s.key),
            e -> Sched.next(this.viewer, () -> {
               this.viewer.closeInventory();
               Help.chat(this.plugin, this.viewer, s.key, title);
            }));
      }
      List<Opt> all = s.opts.get();
      int pages = Math.max(1, (all.size() + 20) / 21);
      this.page = Math.max(0, Math.min(this.page, pages - 1));
      List<Opt> opts = all.subList(this.page * 21, Math.min(all.size(), this.page * 21 + 21));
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

      int[] slots = slots(opts.size());
      for (int i = 0; i < slots.length; i++) {
         Opt o = opts.get(i);
         o.owner = s.title(this.plugin);
         this.set(slots[i], OptView.render(this, this.plugin, o), e -> OptView.click(this, this.plugin, o, e));
      }

      this.bottom(s);
      this.fill();
   }

   private void bottom(Options.Sub s) {
      this.set(48, this.button("LIME_DYE", "gui.settings.reload", new String[0]), e -> Sched.next(this.viewer, () -> {
         if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(this.viewer)) {
            return;
         }
         if (!this.plugin.reloadAll()) {
            this.viewer.closeInventory();
            this.lang().send(this.viewer, "general.config-broken");
         } else {
            this.lang().send(this.viewer, "general.reloaded", "{shops}", String.valueOf(this.plugin.menus().size()));
            this.open();
         }
      }));
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> {
         if (s != null && s.back != null) {
            s.back.accept(this.viewer);
         } else {
            new SettingsMenu(this.plugin, this.viewer).openLater();
         }
      });
      this.set(50, this.button("BARRIER", "gui.common.close", new String[0]), e -> Sched.next(this.viewer, () -> this.viewer.closeInventory()));
   }
}
