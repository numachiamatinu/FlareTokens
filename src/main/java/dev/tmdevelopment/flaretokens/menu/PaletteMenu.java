package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Num;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class PaletteMenu extends Gui {
   private static final String[] GLASS = new String[]{
      "BLACK", "GRAY", "LIGHT_GRAY", "WHITE", "RED", "ORANGE", "YELLOW", "LIME", "LIGHT_BLUE", "PURPLE", "PINK"
   };
   private final EditorSession editor;
   private final int target;

   PaletteMenu(FlareTokens plugin, Player viewer, EditorSession editor, int target) {
      super(plugin, viewer);
      this.editor = editor;
      this.target = target;
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.palette.title").replace("{slot}", String.valueOf(this.target));
   }

   @Override
   protected int rows() {
      return 6;
   }

   private void back() {
      this.editor.openLater();
   }

   @Override
   protected void build() {
      this.editor.reloadDef();
      MenuDef def = this.editor.def;
      this.set(
         11,
         this.button("COMPASS", "gui.palette.link", new String[0]),
         e -> new PaletteMenu.MenuPicker(this.plugin, this.viewer, this.editor, this.target).openLater()
      );
      this.set(
         12,
         this.button("DARK_OAK_DOOR", "gui.palette.back-button", new String[0]),
         e -> {
            this.editor
               .addDecoration(
                  this.target,
                  deco("DARK_OAK_DOOR", this.lang().raw("gui.palette.back-button.item"), new ArrayList<>(), new ArrayList<>(Arrays.asList("[back]")))
               );
            this.back();
         }
      );
      this.set(
         13,
         this.button("BARRIER", "gui.palette.close-button", new String[0]),
         e -> {
            this.editor
               .addDecoration(
                  this.target, deco("BARRIER", this.lang().raw("gui.palette.close-button.item"), new ArrayList<>(), new ArrayList<>(Arrays.asList("[close]")))
               );
            this.back();
         }
      );
      this.set(
         14,
         this.button("PLAYER_HEAD", "gui.palette.balance", new String[0]),
         e -> {
            this.editor
               .addDecoration(
                  this.target,
                  deco("head:{player}", this.lang().raw("gui.palette.balance.item"), this.lang().lines("gui.palette.balance.item-lore"), new ArrayList<>())
               );
            this.back();
         }
      );
      if (!def.builtin) {
         this.set(15, this.button("EMERALD", "gui.palette.sell-hand", new String[0]), e -> {
            ItemStack hand = Compat.hand(this.viewer);
            if (hand != null && !hand.getType().name().endsWith("AIR")) {
               ItemStack exact = EditorSession.clean(hand);
               this.plugin.chatInput().ask(this.viewer, "editor.ask-price", "", text -> {
                  long price = Num.parse(text);
                  if (price < 0L) {
                     this.lang().send(this.viewer, "general.invalid-amount", "{input}", text);
                  } else {
                     this.editor.sell(this.target, exact, price);
                  }

                  this.back();
               }, this::back);
            } else {
               this.lang().send(this.viewer, "editor.empty-hand");
            }
         });
      }

      ItemStack bar = this.item("GRAY_STAINED_GLASS_PANE", " ", null, false, new String[0]);

      for (int i = 18; i < 27; i++) {
         this.set(i, bar.clone());
      }

      if (def.builtin) {
         int slot = 28;

         for (MenuItem it : def.items.values()) {
            if (it.element) {
               if (slot > 34) {
                  break;
               }

               String mat = it.spec.materialUnset() ? "PAPER" : it.spec.material();
               if (mat.contains(":") || mat.startsWith("[")) {
                  mat = "PLAYER_HEAD";
               }

               this.set(
                  slot++,
                  this.item(
                     mat,
                     "{color}" + it.key,
                     this.lang().lines("gui.palette.element.lore"),
                     it.slots.isEmpty(),
                     new String[]{"{amount}", String.valueOf(it.slots.size())}
                  ),
                  e -> {
                     this.editor.clearSlot(this.target);
                     ConfigurationSection s = this.editor.section(it.key);
                     if (s != null) {
                        List<Integer> now = new ArrayList<>(it.slots);
                        now.add(this.target);
                        s.set("slot", null);
                        s.set("slots", MenuDef.formatSlots(now));
                     }

                     this.editor.def = this.plugin.menus().save(this.editor.def);
                     this.back();
                  }
               );
            }
         }
      }

      int g = def.builtin ? 37 : 28;

      for (String color : GLASS) {
         if (g == 35) {
            g = 37;
         }

         if (g > 43) {
            break;
         }

         String mat = color + "_STAINED_GLASS_PANE";
         this.set(g++, this.item(mat, this.lang().raw("gui.palette.glass.name"), this.lang().lines("gui.palette.glass.lore"), false, new String[0]), e -> {
            this.editor.addDecoration(this.target, deco(mat, " ", new ArrayList<>(), new ArrayList<>()));
            this.back();
         });
      }

      this.set(4, this.button("BOOK", "gui.palette.help", new String[0]));
      if (this.editor.paged()) {
         this.set(
            2,
            this.item(
               "ARROW",
               this.lang().raw("gui.palette.page-previous.name"),
               this.lang().lines("gui.palette.page-previous.lore"),
               false,
               new String[]{"{page}", String.valueOf(this.editor.page), "{pages}", String.valueOf(def.pages)}
            ),
            e -> {
               this.editor.turn(-1);
               this.back();
            }
         );
         this.set(
            6,
            this.item(
               "ARROW",
               this.lang().raw("gui.palette.page-next.name"),
               this.lang().lines("gui.palette.page-next.lore"),
               false,
               new String[]{"{page}", String.valueOf(this.editor.page), "{pages}", String.valueOf(def.pages)}
            ),
            e -> {
               this.editor.turn(1);
               this.back();
            }
         );
      }

      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> this.back());
      this.fill();
   }

   static Map<String, Object> deco(String material, String name, List<String> lore, List<String> actions) {
      Map<String, Object> d = new LinkedHashMap<>();
      d.put("material", material);
      d.put("name", name);
      d.put("lore", lore);
      d.put("glow", false);
      d.put("admin-only", false);
      d.put("actions", actions);
      return d;
   }

   static final class MenuPicker extends Gui {
      private final EditorSession editor;
      private final int target;

      MenuPicker(FlareTokens plugin, Player viewer, EditorSession editor, int target) {
         super(plugin, viewer);
         this.editor = editor;
         this.target = target;
      }

      @Override
      protected String title() {
         return this.lang().raw("gui.picker.title");
      }

      @Override
      protected int rows() {
         return 6;
      }

      @Override
      protected void build() {
         int slot = 0;
         List<MenuDef> all = new ArrayList<>(this.plugin.menus().shops());

         for (String id : MenuManager.BUILTIN) {
            if (!id.equals("confirm")) {
               MenuDef d = this.plugin.menus().builtin(id);
               if (d != null) {
                  all.add(d);
               }
            }
         }

         for (MenuDef d : all) {
            if (slot >= 45) {
               break;
            }

            if (!d.id.equalsIgnoreCase(this.editor.def.id)) {
               String title = d.title;
               this.set(
                  slot++,
                  this.item(
                     d.builtin ? "NETHER_STAR" : "BARREL",
                     "{color}" + d.id,
                     this.lang().lines("gui.picker.entry.lore"),
                     false,
                     new String[]{"{title}", title}
                  ),
                  e -> {
                     List<String> lore = new ArrayList<>(this.lang().lines("gui.picker.button-lore"));
                     this.editor
                        .addDecoration(
                           this.target, PaletteMenu.deco(d.builtin ? "NETHER_STAR" : "BARREL", title, lore, new ArrayList<>(Arrays.asList("[open] " + d.id)))
                        );
                     this.editor.openLater();
                  }
               );
            }
         }

         this.set(
            49,
            this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]),
            e -> new PaletteMenu(this.plugin, this.viewer, this.editor, this.target).openLater()
         );
         this.fill();
      }
   }
}
