package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.util.ItemSpec;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

final class Purchase {
   private static final Set<UUID> busy = Collections.newSetFromMap(new ConcurrentHashMap<>());

   private Purchase() {
   }

   static String key(MenuDef def, MenuItem item) {
      String k = def.id.toLowerCase(Locale.ROOT) + "." + item.key;
      return k.length() <= 100 ? k : k.substring(0, 80) + "#" + Integer.toHexString(k.hashCode());
   }

   static String period(String reset) {
      LocalDate d = LocalDate.now();
      String r = reset == null ? "never" : reset;
      if (!r.equals("hourly") && !r.matches("\\d{1,3}h")) {
         switch (r) {
            case "daily":
            case "day":
               return d.toString();
            case "weekly":
            case "week":
               return d.get(IsoFields.WEEK_BASED_YEAR) + "-W" + d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
            case "monthly":
            case "month":
               return d.getYear() + "-" + d.getMonthValue();
            default:
               return "all";
         }
      } else {
         long hours = r.equals("hourly") ? 1L : Math.max(1L, Long.parseLong(r.substring(0, r.length() - 1)));
         return "h" + System.currentTimeMillis() / 3600000L / hours + "-" + hours;
      }
   }

   static void start(MenuSession s, MenuItem item, int qty) {
      FlareTokens plugin = FlareTokens.get();
      Player p = s.player;
      MenuItem.Product pr = item.product;
      if (pr.permission != null && !p.hasPermission(pr.permission)) {
         fail(s, "shop.no-permission-item", item);
      } else {
         qty = Math.max(1, qty);
         long price = plugin.sales().price(s.def.id, pr) * qty;
         if (pr.limit > 0 && s.bought.getOrDefault(item.key, 0) >= pr.limit) {
            fail(s, "shop.limit-reached", item);
         } else if (pr.stock > 0 && s.sold.getOrDefault(item.key, 0) >= pr.stock) {
            fail(s, "shop.sold-out", item);
         } else if (plugin.tokens().balance(p.getUniqueId()) < price) {
            long has = plugin.tokens().balance(p.getUniqueId());
            plugin.lang()
               .send(
                  p,
                  "shop.not-enough",
                  "{price}",
                  Num.commas(price),
                  "{amount}",
                  Num.commas(price),
                  "{missing}",
                  Num.commas(Math.max(0L, price - has)),
                  "{product}",
                  name(s, item)
               );
            Actions.sound(p, "sounds.error");
         } else {
            long confirmAbove = plugin.getConfig().getLong("shop.confirm-above", 0L);
            boolean confirm = dev.tmdevelopment.flaretokens.feature.Showcase.in(p) || (pr.confirm != null ? pr.confirm : confirmAbove > 0L && price >= confirmAbove);
            int count = qty;
            if (confirm && buyDialog(plugin, s, item, price, count)) {
               return;
            }

            if (!confirm || !plugin.menus().openConfirm(s, item, price, count)) {
               Sched.next(p, () -> {
                  if (p.isOnline()) {
                     execute(s, item, -1L, count);
                  }
               });
            }
         }
      }
   }

   /** The purchase confirmed in a dialog window (visuals.yml dialogs.buy), where the server has them. */
   private static boolean buyDialog(FlareTokens plugin, MenuSession s, MenuItem item, long price, int count) {
      Player p = s.player;
      org.bukkit.inventory.ItemStack shown = null;
      if (!item.slots.isEmpty() && s.getInventory() != null) {
         org.bukkit.inventory.ItemStack inMenu = s.getInventory().getItem(item.slots.get(0));
         shown = inMenu == null ? null : inMenu.clone();
      }

      // in the dialog the item shows only its own lore: the price, stock and "click - buy" lines of the shop stay in the chest
      if (shown != null && item.product != null && shown.hasItemMeta() && shown.getItemMeta().hasLore()) {
         org.bukkit.inventory.meta.ItemMeta meta = shown.getItemMeta();
         java.util.List<String> lore = new java.util.ArrayList<>(meta.getLore());
         int added = s.productLines(item).size();
         int keep = Math.max(0, lore.size() - added);
         java.util.List<String> own = new java.util.ArrayList<>(lore.subList(0, keep));
         while (!own.isEmpty() && org.bukkit.ChatColor.stripColor(own.get(own.size() - 1)).trim().isEmpty()) {
            own.remove(own.size() - 1);
         }

         meta.setLore(own);
         shown.setItemMeta(meta);
      }

      String product = name(s, item);
      String[] pairs = new String[]{"{product}", product, "{price}", Num.commas(price), "{amount}", String.valueOf(count),
         "{balance}", Num.commas(plugin.tokens().balance(p.getUniqueId())), "{menu}", s.def.id};
      MenuSession shop = s;
      return plugin.visuals().flows().confirm(p, "buy", shown, pairs, () -> {
         MenuSession now = plugin.menus().reopen(p, shop);
         MenuItem same = now.def.items.get(item.key);
         if (same != null && same.product != null) {
            execute(now, same, price, count);
         }
      }, () -> plugin.menus().reopen(p, shop));
   }

   static void execute(MenuSession shop, MenuItem item, long agreed, int qty) {
      FlareTokens plugin = FlareTokens.get();
      Player p = shop.player;
      MenuItem.Product pr = item.product;
      if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(p)) {
         // showcase: the visitor saw the price and the confirm; nothing is charged or delivered
         if (plugin.menus().isOpen(p, shop)) {
            shop.render();
         }
      } else if (pr.permission != null && !p.hasPermission(pr.permission)) {
         fail(shop, "shop.no-permission-item", item);
      } else if (busy.add(p.getUniqueId())) {
         int count = pr.bulk > 1 ? Math.max(1, Math.min(qty, pr.bulk)) : 1;
         long now = plugin.sales().price(shop.def.id, pr) * count;
         if (agreed >= 0L && now > agreed) {
            busy.remove(p.getUniqueId());
            fail(shop, "shop.price-changed", item);
         } else {
            String key = key(shop.def, item);
            String who = p.getUniqueId().toString();
            String limitPeriod = period(pr.limitReset);
            String stockPeriod = period(pr.stockReset);
            CompletableFuture<Boolean> limitOk = pr.limit > 0
               ? Sched.on(p, plugin.tokens().reserve(who, key, limitPeriod, pr.limit))
               : CompletableFuture.completedFuture(true);
            limitOk.whenComplete(
               (okLimit, e1) -> {
                  if (e1 == null && Boolean.TRUE.equals(okLimit)) {
                     CompletableFuture<Boolean> stockOk = pr.stock > 0
                        ? Sched.on(p, plugin.tokens().reserve("*", key, stockPeriod, pr.stock))
                        : CompletableFuture.completedFuture(true);
                     stockOk.whenComplete(
                        (okStock, e2) -> {
                           if (e2 == null && Boolean.TRUE.equals(okStock)) {
                              Runnable notPaid = () -> {
                                 busy.remove(p.getUniqueId());
                                 if (pr.limit > 0) {
                                    plugin.tokens().release(who, key, limitPeriod);
                                 }

                                 if (pr.stock > 0) {
                                    plugin.tokens().release("*", key, stockPeriod);
                                 }

                                 if (p.isOnline()) {
                                    long has = plugin.tokens().balance(p.getUniqueId());
                                    plugin.lang()
                                       .send(
                                          p,
                                          "shop.not-enough",
                                          "{price}",
                                          Num.commas(now),
                                          "{amount}",
                                          Num.commas(now),
                                          "{missing}",
                                          Num.commas(Math.max(0L, now - has)),
                                          "{product}",
                                          name(shop, item)
                                       );
                                    Actions.sound(p, "sounds.error");
                                    if (plugin.menus().isOpen(p, shop)) {
                                       shop.render();
                                    }
                                 }
                              };
                              if (!p.isOnline()) {
                                 notPaid.run();
                              } else {
                                 Sched.run(
                                    p, () -> plugin.tokens().spend(p, now, "shop " + shop.def.id + ": " + item.key + (count > 1 ? " x" + count : ""), paid -> {
                                       if (!paid) {
                                          notPaid.run();
                                       } else {
                                          try {
                                             if (pr.limit > 0) {
                                                shop.bought.merge(item.key, 1, Integer::sum);
                                             }

                                             if (pr.stock > 0) {
                                                shop.sold.merge(item.key, 1, Integer::sum);
                                             }

                                             deliver(shop, item, now, count);

                                             for (int i = 0; i < count; i++) {
                                                plugin.prices().bought(pr.ref(), pr.dynamic());
                                             }

                                             plugin.quests().event(p.getUniqueId(), "buy", null, count);
                                             plugin.quests().event(p.getUniqueId(), "spend", null, now);
                                          } finally {
                                             busy.remove(p.getUniqueId());
                                             if (p.isOnline() && plugin.menus().isOpen(p, shop)) {
                                                shop.render();
                                             }
                                          }
                                       }
                                    })
                                 );
                              }
                           } else {
                              busy.remove(p.getUniqueId());
                              if (pr.limit > 0) {
                                 plugin.tokens().release(who, key, limitPeriod);
                              }

                              if (e2 == null) {
                                 shop.sold.put(item.key, pr.stock);
                                 fail(shop, "shop.sold-out", item);
                              } else {
                                 fail(shop, "shop.error", item);
                              }
                           }
                        }
                     );
                  } else {
                     busy.remove(p.getUniqueId());
                     if (e1 == null) {
                        shop.bought.put(item.key, pr.limit);
                        fail(shop, "shop.limit-reached", item);
                     } else {
                        fail(shop, "shop.error", item);
                     }
                  }
               }
            );
         }
      }
   }

   private static void deliver(MenuSession s, MenuItem item, long price, int count) {
      FlareTokens plugin = FlareTokens.get();
      Player p = s.player;
      MenuItem.Product pr = item.product;
      String[] pairs = s.pairs(item, -1, new String[]{"{uuid}", p.getUniqueId().toString()});

      for (int rep = 0; rep < count; rep++) {
         for (Object o : pr.give) {
            ItemStack stack = o instanceof ItemStack ? ((ItemStack)o).clone() : ((ItemSpec)o).buildReal(x -> Placeholders.apply(x, p, pairs));
            if (stack != null) {
               Map<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack[]{stack});

               for (ItemStack it : left.values()) {
                  p.getWorld().dropItemNaturally(p.getLocation(), it);
               }
            }
         }

         for (String cmd : pr.commands) {
            String c = Placeholders.apply(cmd, p, pairs).trim();
            if (c.startsWith("/")) {
               c = c.substring(1);
            }

            if (!c.isEmpty()) {
               Sched.console(c);
            }
         }

         List<String> actions = MenuSession.actionsFor(item, "LEFT");
         if (!actions.isEmpty()) {
            Actions.run(p, actions, new Actions.Context("shop " + s.def.id, s, pairs));
         }
      }

      plugin.lang().send(p, "shop.bought", "{product}", name(s, item) + (count > 1 ? " &rx" + count : ""), "{price}", Num.commas(price));
      Actions.sound(p, "sounds.buy");
      plugin.discord().purchase(p.getName(), name(s, item), price);
   }

   private static void fail(MenuSession s, String message, MenuItem item) {
      FlareTokens plugin = FlareTokens.get();
      plugin.lang().send(s.player, message, "{product}", name(s, item));
      Actions.sound(s.player, "sounds.error");
      if (s.player.isOnline() && plugin.menus().isOpen(s.player, s)) {
         s.render();
      }
   }

   static String name(MenuSession s, MenuItem item) {
      String n = item.spec.name();
      return n != null && !Text.plain(n).trim().isEmpty() ? Placeholders.apply(n, s.player, "{menu}", s.def.id) : item.key;
   }
}
