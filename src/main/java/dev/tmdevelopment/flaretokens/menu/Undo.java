package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.util.Num;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.entity.Player;

/**
 * Undoing a line of the history, from the history menu of a player (admins, shift + right click, then confirm).
 * A payment is undone on both sides: the sender gets his tokens back and the receiver loses what he got.
 * Every line can be undone once (also across servers); a balance set by an admin and an undo cannot be undone.
 */
final class Undo {
   private static final Pattern PAY_TO = Pattern.compile("^pay to (\\S+)(?: \\(tax (\\d+)\\))?$");
   private static final Pattern PAY_FROM = Pattern.compile("^pay from (\\S+)$");

   private Undo() {
   }

   static boolean allowed(Player viewer) {
      return viewer.hasPermission("flaretokens.admin") || viewer.hasPermission("flaretokens.command.undo");
   }

   static boolean undoable(Storage.Tx t) {
      String kind = t.action == null ? "" : t.action.toLowerCase(Locale.ROOT);
      String cause = t.cause == null ? "" : t.cause.toLowerCase(Locale.ROOT);
      return (kind.equals("take") || kind.equals("give")) && t.amount > 0L && !cause.startsWith("undo") && !cause.startsWith("import");
   }

   private static String key(Storage.Tx t) {
      return "undo-" + t.uuid + "-" + t.time + "-" + t.action + "-" + t.amount;
   }

   /**
    * Shift + right click on a line: a chest menu asks to confirm, with the player, the line and its date. Only "confirm" undoes; closing it or "keep" changes nothing.
    */
   static void click(MenuSession s, Storage.Tx t) {
      FlareTokens plugin = FlareTokens.get();
      Player admin = s.player;
      String date = new java.text.SimpleDateFormat("dd MMM yyyy HH:mm", java.util.Locale.ROOT).format(new java.util.Date(t.time));
      String[] pairs = new String[]{"{target}", s.targetName == null ? "?" : s.targetName, "{line}", line(t), "{date}", date,
         "{cause}", t.cause == null ? "-" : t.cause, "{amount}", Num.commas(t.amount)};
      Runnable yes = () -> confirmed(plugin, s, t);
      Runnable back = () -> {
         if (admin.isOnline()) {
            plugin.menus().reopen(admin, s);
         }
      };
      org.bukkit.inventory.ItemStack thing = dev.tmdevelopment.flaretokens.util.ItemSpec.simple(
         "PAPER", plugin.lang().raw("gui.undo-confirm.item.name"), plugin.lang().lines("gui.undo-confirm.item.lore"))
         .build(x -> dev.tmdevelopment.flaretokens.util.Placeholders.apply(x, admin, pairs));
      new ConfirmMenu(plugin, admin, "gui.undo-confirm", thing, pairs, yes, back).openLater();
   }

   private static void confirmed(FlareTokens plugin, MenuSession s, Storage.Tx t) {
      Player admin = s.player;
      String key = key(t);
      plugin.tokens().claim(admin.getUniqueId(), key).whenComplete((first, error) -> {
         if (error != null) {
            plugin.lang().send(admin, "undo.error");
            return;
         }

         if (!Boolean.TRUE.equals(first)) {
            plugin.lang().send(admin, "undo.already");
            return;
         }

         run(plugin, admin, s.target, s.targetName, t);
         // back to the history, with the new line
         dev.tmdevelopment.flaretokens.util.Sched.later(admin, 5L, () -> {
            if (admin.isOnline()) {
               plugin.menus().reopen(admin, s);
            }
         });
      });
   }

   private static String line(Storage.Tx t) {
      String kind = t.action == null ? "" : t.action.toLowerCase(Locale.ROOT);
      return (kind.equals("take") ? "-" : "+") + Num.commas(t.amount) + " · " + (t.cause == null ? "-" : t.cause);
   }

   private static void run(FlareTokens plugin, Player admin, UUID target, String targetName, Storage.Tx t) {
      String kind = t.action.toLowerCase(Locale.ROOT);
      String cause = t.cause == null ? "" : t.cause;
      String why = "undo: " + cause + " (by " + admin.getName() + ")";
      if (kind.equals("take")) {
         // tokens the player lost come back; a payment is also taken back from who received it
         plugin.tokens().give(target, targetName, t.amount, why);
         Matcher m = PAY_TO.matcher(cause);
         if (m.matches()) {
            long net = t.amount - (m.group(2) == null ? 0L : Long.parseLong(m.group(2)));
            other(plugin, admin, m.group(1), net, false, why);
         }
      } else {
         plugin.tokens().take(target, targetName, t.amount, false, why);
         Matcher m = PAY_FROM.matcher(cause);
         if (m.matches()) {
            other(plugin, admin, m.group(1), t.amount, true, why);
         }
      }

      plugin.lang().send(admin, "undo.done", "{line}", line(t), "{target}", targetName);
      dev.tmdevelopment.flaretokens.data.AdminLog.log(admin, "undo", targetName, t.amount, line(t));
      plugin.getLogger().info(admin.getName() + " undid a history line of " + targetName + ": " + line(t));
   }

   private static void other(FlareTokens plugin, Player admin, String name, long amount, boolean give, String why) {
      plugin.tokens().find(name).thenAccept(acc -> {
         if (acc == null) {
            plugin.lang().send(admin, "undo.other-missing", "{target}", name);
            return;
         }

         if (give) {
            plugin.tokens().give(acc.uuid, acc.name, amount, why);
         } else {
            plugin.tokens().take(acc.uuid, acc.name, amount, false, why);
         }

         plugin.lang().send(admin, "undo.other", "{target}", acc.name == null ? name : acc.name, "{amount}", (give ? "+" : "-") + Num.commas(amount));
      });
   }
}
