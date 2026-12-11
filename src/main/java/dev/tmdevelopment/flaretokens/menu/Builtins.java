package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.feature.Quests;
import dev.tmdevelopment.flaretokens.hook.LuckPermsHook;
import dev.tmdevelopment.flaretokens.util.ItemSpec;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;

final class Builtins {
   static final String MAIN = "tokens";
   static final String TOP = "top";
   static final String HISTORY = "history";
   static final String CONFIRM = "confirm";
   static final String QUESTS = "quests";

   private Builtins() {
   }

   static boolean isList(MenuSession s, MenuItem item) {
      return s.def.builtin && item.element
         ? item.key.equals("entries") && (s.def.id.equals("top") || s.def.id.equals("history") || s.def.id.equals("quests"))
         : false;
   }

   static void drawList(MenuSession s, MenuItem item) {
      List<Integer> slots = item.slots;
      if (!slots.isEmpty()) {
         if (s.def.id.equals("quests")) {
            drawQuests(s, item);
         } else if (s.def.id.equals("top")) {
            List<Storage.Account> top = FlareTokens.get().tokens().top(s.period);
            int n = Math.min(slots.size(), top.size());
            List<UUID> offline = new ArrayList<>();

            for (int i = 0; i < n; i++) {
               Storage.Account a = top.get(i);
               String name = a.name != null && !a.name.isEmpty() ? a.name : "?";
               String[] extra = new String[]{
                  "{position}",
                  String.valueOf(i + 1),
                  "{name}",
                  name,
                  "{amount}",
                  String.valueOf(a.tokens),
                  "{amount_commas}",
                  Num.commas(a.tokens),
                  "{amount_formatted}",
                  Num.shortFormat(a.tokens)
               };
               OfflinePlayer who = (OfflinePlayer)(a.uuid == null ? s.player : Bukkit.getOfflinePlayer(a.uuid));
               if (a.uuid != null && !who.isOnline()) {
                  offline.add(a.uuid);
               }

               s.set(slots.get(i), s.build(item, slots.get(i), extra, who), null);
            }

            if (top.isEmpty()) {
               empty(s, item);
            }

            boolean placeholders = String.valueOf(item.spec.name()).contains("%")
               || item.spec.lore() != null && String.join("\n", item.spec.lore()).contains("%");
            if (placeholders) {
               LuckPermsHook.load(offline, () -> {
                  if (s.isOpen()) {
                     s.render();
                  }
               });
            }
         } else if (!s.loading) {
            List<Storage.Tx> list = s.entries;
            SimpleDateFormat date = new SimpleDateFormat(s.def.text("date-format", "dd/MM/yyyy HH:mm"), Locale.ROOT);
            int n = Math.min(slots.size(), list.size());

            for (int i = 0; i < n; i++) {
               Storage.Tx t = list.get(i);
               String kind = t.action == null ? "" : t.action.toLowerCase(Locale.ROOT);
               String sign = kind.equals("take") ? "-" : (kind.equals("set") ? "=" : "+");
               String[] extra = new String[]{
                  "{action}",
                  s.def.text("actions." + kind, kind),
                  "{sign}",
                  sign,
                  "{amount}",
                  Num.commas(t.amount),
                  "{balance}",
                  Num.commas(t.balance),
                  "{cause}",
                  t.cause != null && !t.cause.isEmpty() ? t.cause : "-",
                  "{date}",
                  date.format(new Date(t.time)),
                  "{server}",
                  t.server != null && !t.server.isEmpty() ? t.server : "-",
                  "{material}",
                  s.def.text("materials." + kind, "PAPER")
               };
               ItemStack stack = s.build(withMaterial(item, s.def.text("materials." + kind, null)), slots.get(i), extra);
               if (Undo.allowed(s.player) && Undo.undoable(t)) {
                  // admins undo a line with shift + right click (twice)
                  org.bukkit.inventory.meta.ItemMeta meta = stack.getItemMeta();
                  if (meta != null) {
                     java.util.List<String> lore = meta.hasLore() ? new java.util.ArrayList<>(meta.getLore()) : new java.util.ArrayList<>();
                     lore.add("");
                     lore.add(dev.tmdevelopment.flaretokens.util.Text.item(FlareTokens.get().lang().raw("undo.hint")));
                     meta.setLore(lore);
                     stack.setItemMeta(meta);
                  }

                  Storage.Tx tx = t;
                  s.set(slots.get(i), stack, (ss, click) -> {
                     if (click.equals("SHIFT_RIGHT")) {
                        Undo.click(ss, tx);
                     }
                  });
               } else {
                  s.set(slots.get(i), stack, null);
               }
            }

            if (list.isEmpty()) {
               empty(s, item);
            }
         }
      }
   }

   private static void drawQuests(MenuSession s, MenuItem item) {
      FlareTokens plugin = FlareTokens.get();
      List<Quests.View> views = plugin.quests().views(s.player);
      List<Integer> slots = item.slots;
      int n = Math.min(slots.size(), views.size());
      List<String> template = (List<String>)(item.spec.lore() == null ? new ArrayList<>() : item.spec.lore());

      for (int i = 0; i < n; i++) {
         Quests.View v = views.get(i);
         Quests.Quest q = v.quest;
         int percent = (int)Math.min(100L, v.progress * 100L / Math.max(1L, q.amount));
         int filled = percent / 10;
         StringBuilder bar = new StringBuilder();

         for (int b = 0; b < 10; b++) {
            bar.append(b < filled ? s.def.text("bar.full", "&a▌") : s.def.text("bar.empty", "&8▌"));
         }

         String state = v.claimed
            ? s.def.text("state.claimed", "&7Done")
            : (v.done ? s.def.text(q.claimByClick ? "state.ready" : "state.done", "&aFinished") : s.def.text("state.progress", "&7In progress"));
         String time = plugin.quests().timeLeft(q.cycle);
         String[] extra = new String[]{
            "{quest}",
            q.name,
            "{progress}",
            Num.commas(v.progress),
            "{amount}",
            Num.commas(q.amount),
            "{percent}",
            String.valueOf(percent),
            "{bar}",
            bar.toString(),
            "{state}",
            state,
            "{tokens}",
            Num.commas(q.tokens),
            "{cycle}",
            s.def.text("cycles." + q.cycle, q.cycle),
            "{time}",
            time.isEmpty() ? s.def.text("cycles.never", "-") : time,
            "{id}",
            q.id,
            "{type}",
            s.def.text("types." + q.type, q.type)
         };
         List<String> lore = new ArrayList<>();

         for (String line : template) {
            if (line.trim().equals("{description}")) {
               lore.addAll(q.description);
            } else if (!line.contains("{tokens}") || q.tokens > 0L || !q.commands.isEmpty()) {
               lore.add(line);
            }
         }

         MenuItem copy = new MenuItem();
         copy.key = item.key;
         copy.element = true;
         copy.spec = ItemSpec.simple(q.icon, item.spec.name(), lore);
         int slot = slots.get(i);
         s.set(slot, s.build(copy, slot, extra), (sess, c) -> {
            if (v.done && !v.claimed && q.claimByClick && plugin.quests().claim(sess.player, q)) {
               sess.render();
            }
         });
      }

      if (views.isEmpty()) {
         empty(s, item);
      }
   }

   private static MenuItem withMaterial(MenuItem item, String material) {
      if (material != null && (item.spec.materialUnset() || "{material}".equals(item.spec.material()))) {
         MenuItem copy = new MenuItem();
         copy.key = item.key;
         copy.element = true;
         copy.spec = ItemSpec.simple(material, item.spec.name(), item.spec.lore());
         return copy;
      } else {
         return item;
      }
   }

   private static void empty(MenuSession s, MenuItem item) {
      String name = s.def.text("empty.name", null);
      if (name != null) {
         ItemSpec spec = ItemSpec.simple(s.def.text("empty.material", "BARRIER"), name, s.def.lines("empty.lore"));
         int slot = s.def.id.equals("top") ? item.slots.get(0) : center(item.slots);
         s.set(slot, spec.build(x -> Placeholders.apply(x, s.player)), null);
      }
   }

   static int center(List<Integer> slots) {
      double r = 0.0;
      double c = 0.0;

      for (int x : slots) {
         r += x / 9;
         c += x % 9;
      }

      r /= slots.size();
      c /= slots.size();
      int best = slots.get(0);
      double bestDist = Double.MAX_VALUE;

      for (int x : slots) {
         double d = Math.pow(x / 9 - r, 2.0) + Math.pow(x % 9 - c, 2.0);
         if (d < bestDist - 1.0E-9) {
            bestDist = d;
            best = x;
         }
      }

      return best;
   }

   static boolean click(MenuSession s, MenuItem item, String clickType) {
      if (!item.element || !s.def.builtin) {
         return false;
      } else if (item.clickAny.isEmpty() && item.clickBy.isEmpty()) {
         FlareTokens plugin = FlareTokens.get();
         MenuManager menus = plugin.menus();
         String var5 = item.key;
         switch (var5) {
            case "close":
               Actions.closeLater(s.player);
               return true;
            case "back":
               s.back();
               return true;
            case "period":
               String[] order = plugin.seasons().key() != null
                  ? new String[]{"all", "daily", "weekly", "monthly", "season"}
                  : new String[]{"all", "daily", "weekly", "monthly"};
               int at = Arrays.asList(order).indexOf(s.period);
               s.period = order[(at + 1) % order.length];
               plugin.tokens().refreshTop();
               s.render();
               s.retitle();
               return true;
            case "shop":
               menus.openLater(s.player, menus.mainShop(), s);
               return true;
            case "quests":
               if (plugin.quests().enabled()) {
                  menus.openLater(s.player, "quests", s);
               }

               return true;
            case "claimall":
               for (Quests.View v : plugin.quests().views(s.player)) {
                  if (v.done && !v.claimed) {
                     plugin.quests().claim(s.player, v.quest);
                  }
               }

               s.render();
               return true;
            case "top":
               menus.openLater(s.player, "top", s);
               return true;
            case "history":
               menus.openHistory(s.player, s.player.getUniqueId(), s.player.getName(), s);
               return true;
            case "previous":
               if (!s.loading && s.page > 0) {
                  s.page--;
                  menus.loadHistory(s);
               }

               return true;
            case "next":
               if (!s.loading && s.entries.size() > pageSize(s)) {
                  s.page++;
                  menus.loadHistory(s);
               }

               return true;
            case "confirm":
               if (s.pendingItem != null && s.pendingFrom != null) {
                  MenuSession shop = s.pendingFrom;
                  MenuItem product = s.pendingItem;
                  s.pendingItem = null;
                  long agreed = s.pendingPrice;
                  int qty = s.pendingQty;
                  Sched.next(s.player, () -> {
                     if (s.player.isOnline()) {
                        MenuSession now = menus.reopen(s.player, shop);
                        MenuItem same = now.def.items.get(product.key);
                        if (same != null && same.product != null) {
                           Purchase.execute(now, same, agreed, qty);
                        }
                     }
                  });
               }

               return true;
            case "cancel":
               Sched.next(s.player, () -> {
                  if (s.player.isOnline()) {
                     if (s.pendingFrom != null) {
                        menus.reopen(s.player, s.pendingFrom);
                     } else {
                        s.player.closeInventory();
                     }
                  }
               });
               return true;
            default:
               return false;
         }
      } else {
         return false;
      }
   }

   static boolean drawSpecial(MenuSession s, MenuItem item, int slot) {
      if (s.def.builtin && s.def.id.equals("confirm") && item.key.equals("product") && s.pendingItem != null) {
         MenuSession shop = s.pendingFrom;
         ItemStack stack = shop.build(s.pendingItem, slot, null);
         s.set(slot, stack, null);
         return true;
      } else {
         return false;
      }
   }

   static int pageSize(MenuSession s) {
      MenuItem e = s.def.items.get("entries");
      return e == null ? 0 : e.slots.size();
   }
}
