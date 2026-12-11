package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class LayoutListMenu extends Gui {
   private int page;
   private static final String[] ICONS = new String[]{"NETHER_STAR", "BEACON", "WRITABLE_BOOK", "TRIPWIRE_HOOK"};

   public LayoutListMenu(FlareTokens plugin, Player viewer) {
      super(plugin, viewer);
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.menus.title");
   }

   @Override
   protected int rows() {
      return 6;
   }

   @Override
   protected void build() {
      int[] top = new int[]{10, 12, 14, 16};
      int n = 0;

      for (String id : MenuManager.BUILTIN) {
         MenuDef d = this.plugin.menus().builtin(id);
         if (d != null && n < top.length) {
            this.set(
               top[n],
               this.button(
                  ICONS[Math.min(n, ICONS.length - 1)],
                  "gui.menus.builtin",
                  new String[]{
                     "{menu}",
                     id,
                     "{title}",
                     d.title,
                     "{description}",
                     this.lang().raw("gui.menus.descriptions." + id),
                     "{state}",
                     this.lang().raw(d.enabled ? "gui.common.on" : "gui.common.off")
                  }
               ),
               e -> this.edit(d, e.isRightClick())
            );
            n++;
         }
      }

      ItemStack bar = this.item("GRAY_STAINED_GLASS_PANE", " ", null, false, new String[0]);

      for (int i = 18; i < 27; i++) {
         this.set(i, bar.clone());
      }

      List<MenuDef> shops = new ArrayList<>(this.plugin.menus().shops());
      int[] grid = new int[]{28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
      int perPage = grid.length;
      int from = this.page * perPage;

      for (int i = 0; i < grid.length && from + i < shops.size(); i++) {
         MenuDef d = shops.get(from + i);
         int products = 0;

         for (MenuItem it : d.items.values()) {
            if (it.product != null) {
               products++;
            }
         }

         boolean main = d.id.equalsIgnoreCase(this.plugin.menus().mainShop());
         this.set(
            grid[i],
            this.button(
               main ? "ENDER_CHEST" : "BARREL",
               "gui.menus.shop",
               new String[]{
                  "{menu}",
                  d.id,
                  "{title}",
                  d.title,
                  "{items}",
                  String.valueOf(d.items.size()),
                  "{products}",
                  String.valueOf(products),
                  "{commands}",
                  d.openCommands.isEmpty() ? "-" : "/" + String.join(", /", d.openCommands),
                  "{state}",
                  this.lang().raw(d.enabled ? "gui.common.on" : "gui.common.off")
               }
            ),
            e -> this.edit(d, e.isRightClick())
         );
      }

      if (this.page > 0) {
         this.set(27, this.button("ARROW", "gui.common.previous", new String[0]), e -> {
            this.page--;
            this.refresh();
         });
      }

      if (from + perPage < shops.size()) {
         this.set(35, this.button("ARROW", "gui.common.next", new String[0]), e -> {
            this.page++;
            this.refresh();
         });
      }

      this.set(49, this.button("BOOK", "gui.menus.help", new String[0]));
      this.set(48, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.SHOPS).openLater());
      this.set(50, this.button("EMERALD", "gui.menus.new", new String[0]), e -> this.plugin.chatInput().ask(this.viewer, "editor.ask-new-menu", "", text -> {
         MenuDef dx = this.plugin.menus().create(text);
         if (dx == null) {
            this.lang().send(this.viewer, "editor.new-menu-taken", "{menu}", text);
            this.openLater();
         } else {
            this.lang().send(this.viewer, "editor.new-menu", "{menu}", dx.id);
            new EditorSession(this.plugin, this.viewer, dx).openLater();
         }
      }, this::openLater));
      this.fill();
   }

   private void edit(MenuDef d, boolean preview) {
      if (preview) {
         if (!d.builtin || !d.id.equals("confirm")) {
            this.plugin.menus().openLater(this.viewer, d.id, null);
         }
      } else {
         new EditorSession(this.plugin, this.viewer, d).openLater();
      }
   }
}
