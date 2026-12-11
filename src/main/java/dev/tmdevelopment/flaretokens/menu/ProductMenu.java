package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Num;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class ProductMenu extends Gui {
   private static final String[] RESETS = new String[]{"never", "hourly", "daily", "weekly", "monthly"};
   private final EditorSession editor;
   private final String key;

   ProductMenu(FlareTokens plugin, Player viewer, EditorSession editor, String key) {
      super(plugin, viewer);
      this.editor = editor;
      this.key = key;
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.product.title").replace("{item}", this.key);
   }

   @Override
   protected int rows() {
      return 5;
   }

   private ConfigurationSection s() {
      return this.editor.section(this.key);
   }

   private void change(Consumer<ConfigurationSection> edit) {
      this.editor.reloadDef();
      ConfigurationSection now = this.s();
      if (now == null) {
         this.editor.openLater();
      } else {
         edit.accept(now);
         this.editor.def = this.plugin.menus().save(this.editor.def);
         this.openLater();
      }
   }

   private void ask(String prompt, String current, BiConsumer<ConfigurationSection, String> answer) {
      this.plugin.chatInput().ask(this.viewer, prompt, current, text -> this.change(now -> answer.accept(now, text)), this::openLater);
   }

   private static String next(String now) {
      for (int i = 0; i < RESETS.length; i++) {
         if (RESETS[i].equals(now)) {
            return RESETS[(i + 1) % RESETS.length];
         }
      }

      return RESETS[0];
   }

   private String onOff(boolean v) {
      return this.lang().raw(v ? "gui.common.on" : "gui.common.off");
   }

   @Override
   protected void build() {
      this.editor.reloadDef();
      ConfigurationSection s = this.s();
      if (s == null) {
         this.editor.openLater();
      } else {
         boolean product = s.isSet("price");
         long price = s.getLong("price", 0L);
         this.set(
            4,
            this.button(
               "NAME_TAG",
               "gui.product.info",
               new String[]{
                  "{item}",
                  this.key,
                  "{name}",
                  String.valueOf(s.getString("name", this.key)),
                  "{state}",
                  this.lang().raw(product ? "gui.product.for-sale" : "gui.product.not-for-sale")
               }
            )
         );
         this.set(11, this.button("GOLD_INGOT", "gui.product.price", new String[]{"{value}", product ? Num.commas(price) : "-"}), e -> {
            if (e.isRightClick() && product) {
               this.change(now -> now.set("price", null));
            } else {
               this.ask("editor.ask-price", product ? String.valueOf(price) : "", (now, text) -> {
                  long v = Num.parse(text);
                  if (v < 0L) {
                     this.lang().send(this.viewer, "general.invalid-amount", "{input}", text);
                  } else {
                     now.set("price", v);
                  }
               });
            }
         });
         boolean confirm = s.getBoolean("confirm", false);
         this.set(
            15,
            this.button(confirm ? "LIME_DYE" : "GRAY_DYE", "gui.product.confirm", new String[]{"{value}", this.onOff(confirm)}),
            e -> this.change(now -> now.set("confirm", !now.getBoolean("confirm", false)))
         );
         int limit = s.getInt("limit", 0);
         String limitReset = s.getString("limit-reset", "never").toLowerCase(Locale.ROOT);
         this.set(
            12,
            this.button(
               "HOPPER",
               "gui.product.limit",
               new String[]{"{value}", limit <= 0 ? "-" : String.valueOf(limit), "{reset}", this.lang().raw("gui.product.resets." + limitReset)}
            ),
            e -> {
               if (e.isRightClick()) {
                  this.change(now -> now.set("limit-reset", next(now.getString("limit-reset", "never").toLowerCase(Locale.ROOT))));
               } else {
                  this.ask("editor.ask-limit", String.valueOf(limit), (now, text) -> now.set("limit", (int)Math.max(0L, Num.parse(text))));
               }
            }
         );
         int stock = s.getInt("stock", 0);
         String stockReset = s.getString("stock-reset", "never").toLowerCase(Locale.ROOT);
         this.set(
            13,
            this.button(
               "CHEST",
               "gui.product.stock",
               new String[]{"{value}", stock <= 0 ? "-" : String.valueOf(stock), "{reset}", this.lang().raw("gui.product.resets." + stockReset)}
            ),
            e -> {
               if (e.isRightClick()) {
                  this.change(now -> now.set("stock-reset", next(now.getString("stock-reset", "never").toLowerCase(Locale.ROOT))));
               } else {
                  this.ask("editor.ask-stock", String.valueOf(stock), (now, text) -> now.set("stock", (int)Math.max(0L, Num.parse(text))));
               }
            }
         );
         String perm = s.getString("permission", "");
         this.set(14, this.button("TRIPWIRE_HOOK", "gui.product.permission", new String[]{"{value}", perm != null && !perm.isEmpty() ? perm : "-"}), e -> {
            if (e.isRightClick()) {
               this.change(now -> now.set("permission", ""));
            } else {
               this.ask("editor.ask-permission", perm, (now, text) -> now.set("permission", text.equalsIgnoreCase("none") ? "" : text.trim()));
            }
         });
         boolean sale = s.getBoolean("sale", true);
         ConfigurationSection dyn = s.getConfigurationSection("dynamic");
         String mode = dyn != null && dyn.getBoolean("enabled", true)
            ? (dyn.isList("mode") ? String.join("+", dyn.getStringList("mode")) : dyn.getString("mode", "demand"))
            : "off";
         if (product) {
            this.set(
               29,
               this.button(
                  mode.equals("off") ? "GRAY_DYE" : "GOLD_BLOCK",
                  "gui.product.dynamic",
                  new String[]{
                     "{value}",
                     mode,
                     "{min}",
                     dyn == null ? "50" : String.valueOf((int)dyn.getDouble("min", 50.0)),
                     "{max}",
                     dyn == null ? "200" : String.valueOf((int)dyn.getDouble("max", 200.0))
                  }
               ),
               e -> {
                  if (e.isRightClick()) {
                     this.ask(
                        "editor.ask-dynamic-range",
                        (dyn == null ? "50" : String.valueOf((int)dyn.getDouble("min", 50.0)))
                           + " "
                           + (dyn == null ? "200" : String.valueOf((int)dyn.getDouble("max", 200.0))),
                        (now, text) -> {
                           String[] p = text.trim().split("\\s+");
                           double lo = p.length > 0 ? Num.parse(p[0].replace("%", "")) : 50.0;
                           double hi = p.length > 1 ? Num.parse(p[1].replace("%", "")) : 200.0;
                           if (lo < 1.0) {
                              lo = 1.0;
                           }

                           if (hi < lo) {
                              hi = lo;
                           }

                           now.set("dynamic.min", lo);
                           now.set("dynamic.max", hi);
                        }
                     );
                  } else if (!e.isShiftClick()) {
                     String next = mode.equals("off") ? "demand" : (mode.equals("demand") ? "random" : (mode.equals("random") ? "schedule" : "off"));
                     this.change(now -> {
                        if (next.equals("off")) {
                           now.set("dynamic.enabled", false);
                        } else {
                           now.set("dynamic.enabled", null);
                           now.set("dynamic.mode", next);
                        }
                     });
                  } else {
                     boolean random = mode.contains("random") && !mode.contains("demand");
                     this.ask(random ? "editor.ask-dynamic-swing" : "editor.ask-dynamic-demand", random ? "20" : "3 2", (now, text) -> {
                        String[] p = text.trim().split("\\s+");
                        if (random) {
                           now.set("dynamic.swing", Math.max(0L, Num.parse(p[0].replace("%", ""))));
                        } else {
                           now.set("dynamic.step", Math.max(0L, Num.parse(p[0].replace("%", ""))));
                           if (p.length > 1) {
                              now.set("dynamic.recover", Math.max(0L, Num.parse(p[1].replace("%", ""))));
                           }
                        }
                     });
                  }
               }
            );
         }

         this.set(
            23,
            this.button(sale ? "LIME_DYE" : "GRAY_DYE", "gui.product.sale", new String[]{"{value}", this.onOff(sale)}),
            e -> this.change(now -> now.set("sale", !now.getBoolean("sale", true)))
         );
         boolean adminOnly = s.getBoolean("admin-only", false);
         this.set(
            24,
            this.button(adminOnly ? "REDSTONE_TORCH" : "LEVER", "gui.product.admin-only", new String[]{"{value}", this.onOff(adminOnly)}),
            e -> this.change(now -> now.set("admin-only", !now.getBoolean("admin-only", false)))
         );
         this.set(
            20,
            this.button("OAK_SIGN", "gui.product.name", new String[]{"{value}", String.valueOf(s.getString("name", ""))}),
            e -> this.ask("editor.ask-name", s.getString("name", ""), (now, text) -> now.set("name", text))
         );
         List<String> cmds = new ArrayList<>(s.getStringList("commands"));
         this.set(
            21,
            this.button(
               "COMMAND_BLOCK",
               "gui.product.commands",
               new String[]{"{value}", String.valueOf(cmds.size()), "{last}", cmds.isEmpty() ? "-" : cmds.get(cmds.size() - 1)}
            ),
            e -> {
               if (e.isRightClick()) {
                  this.change(now -> {
                     List<String> list = new ArrayList<>(now.getStringList("commands"));
                     if (!list.isEmpty()) {
                        list.remove(list.size() - 1);
                     }

                     now.set("commands", list);
                  });
               } else {
                  this.ask("editor.ask-command", "", (now, text) -> {
                     String c = text.trim();
                     if (c.startsWith("/")) {
                        c = c.substring(1);
                     }

                     List<String> list = new ArrayList<>(now.getStringList("commands"));
                     list.add(c);
                     now.set("commands", list);
                  });
               }
            }
         );
         List<?> give = s.getList("give");
         List<Object> giveList = give == null ? new ArrayList<>() : new ArrayList<>((Collection<? extends Object>)give);
         this.set(22, this.button("CHEST_MINECART", "gui.product.give", new String[]{"{value}", String.valueOf(giveList.size())}), e -> {
            if (e.isRightClick()) {
               this.change(now -> {
                  List<Object> list = now.getList("give") == null ? new ArrayList<>() : new ArrayList<>(now.getList("give"));
                  if (!list.isEmpty()) {
                     list.remove(list.size() - 1);
                  }

                  now.set("give", list);
               });
            } else {
               ItemStack hand = Compat.hand(this.viewer);
               if (hand != null && !hand.getType().name().endsWith("AIR")) {
                  ItemStack item = EditorSession.clean(hand);
                  this.change(now -> {
                     List<Object> list = now.getList("give") == null ? new ArrayList<>() : new ArrayList<>(now.getList("give"));
                     list.add(item);
                     now.set("give", list);
                  });
               } else {
                  this.lang().send(this.viewer, "editor.empty-hand");
               }
            }
         });
         this.set(41, this.button("BARRIER", "gui.product.delete", new String[0]), e -> {
            if (!e.isShiftClick()) {
               this.lang().send(this.viewer, "editor.delete-shift");
            } else {
               this.editor.reloadDef();
               this.editor.def.yaml.set("items." + this.key, null);
               this.editor.def = this.plugin.menus().save(this.editor.def);
               this.lang().send(this.viewer, "editor.deleted", "{item}", this.key);
               this.editor.openLater();
            }
         });
         this.set(39, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> this.editor.openLater());
         this.fill();
      }
   }
}
