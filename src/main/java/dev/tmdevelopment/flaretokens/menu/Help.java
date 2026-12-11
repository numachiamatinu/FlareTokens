package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.Lang;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.Player;

/**
 * What the players (and the staff) do with a part of the plugin: its commands and placeholders, shown on the top item
 * of its settings menu so an admin knows what to tell the players. A click sends them in chat, ready to copy.
 * Commands and placeholders are the same in every language; only the words between &lt; &gt; and the explanations are
 * in the language files (gui.help).
 */
final class Help {
   private Help() {
   }

   enum Kind {
      PLAYER,
      ADMIN,
      DOES,
      PLACEHOLDER
   }

   static final class Line {
      final Kind kind;
      /** the command without its arguments, or the placeholder without %flaretokens_ % */
      final String text;
      /** arguments as &lt;player&gt; &lt;amount&gt;: every word is translated */
      final String args;
      final String desc;

      Line(Kind kind, String text, String args, String desc) {
         this.kind = kind;
         this.text = text;
         this.args = args;
         this.desc = desc;
      }
   }

   private static final Map<String, List<Line>> ALL = new HashMap<>();

   private static Line cmd(String text, String args, String desc) {
      return new Line(Kind.PLAYER, text, args, "gui.help.d." + desc);
   }

   private static Line admin(String text, String args, String desc) {
      return new Line(Kind.ADMIN, text, args, "gui.help.d." + desc);
   }

   private static Line does(String desc) {
      return new Line(Kind.DOES, "", "", "gui.help.d." + desc);
   }

   private static Line ph(String name) {
      return new Line(Kind.PLACEHOLDER, name, "", "gui.help.p." + name);
   }

   private static void put(String key, Line... lines) {
      ALL.put(key, Arrays.asList(lines));
   }

   static {
      put("pay", cmd("/tokens pay", "<player> <amount>", "pay"), cmd("/tokens paytoggle", "", "paytoggle"));
      put("cheques", cmd("/tokens withdraw", "<amount>", "withdraw"));
      put("requests", cmd("/tokens request", "<player> <amount>", "request"));
      put("exchange", cmd("/tokens exchange buy", "<amount>", "exchange-buy"), cmd("/tokens exchange sell", "<amount>", "exchange-sell"),
         cmd("/tokens exchange levels", "<levels>", "exchange-levels"));
      put("signs", does("sign"));
      put("shop-more", cmd("/tokens shop", "[shop]", "shop"));
      put("daily", cmd("/tokens daily", "", "daily"), ph("daily_streak"), ph("daily_ready"), ph("daily_time"));
      put("daily-milestones", cmd("/tokens daily", "", "daily"), ph("daily_streak"));
      put("playtime", does("playtime"), ph("playtime_next"));
      put("votes", cmd("/tokens vote", "", "vote"));
      put("boosters", cmd("/tokens booster", "", "booster-see"), admin("/tokens booster", "<multiplier> <time> [player]", "booster-give"),
         ph("booster"), ph("booster_time"), ph("booster_global"), ph("booster_global_time"));
      put("seasons", cmd("/tokens season", "", "season"));
      put("bounty", cmd("/tokens bounty", "<player> <amount>", "bounty-place"), cmd("/tokens bounty", "", "bounty-list"),
         cmd("/tokens bounty", "<player>", "bounty-show"), ph("bounty_tag"), ph("bounty"), ph("bounty_formatted"), ph("bounties"),
         ph("bounty_top_1_name"), ph("bounty_top_1_amount"));
      put("lottery", cmd("/tokens lottery", "", "lottery-open"), cmd("/tokens lottery buy", "<tickets>", "lottery-buy"));
      put("top", cmd("/tokens top", "", "top"), ph("position"), ph("top_1_name"), ph("top_1_tokens"), ph("top_weekly_1_name"));
      put("history", cmd("/tokens history", "", "history"));
      put("format", ph("tokens"), ph("tokens_formatted"), ph("tokens_commas"));
      put("leaderboards", admin("/tokens leaderboard create", "<name>", "lb-create"));
   }

   static List<Line> of(String key) {
      List<Line> l = ALL.get(key);
      return l == null ? Collections.emptyList() : l;
   }

   private static String args(Lang lang, String args) {
      StringBuilder out = new StringBuilder();
      for (String a : args.trim().split("\\s+")) {
         if (a.isEmpty()) {
            continue;
         }

         char open = a.charAt(0);
         char close = a.charAt(a.length() - 1);
         String word = a.substring(1, a.length() - 1);
         String t = lang.raw("gui.help.args." + word);
         if (t.startsWith("&cMissing message")) {
            t = word;
         }

         out.append(out.length() == 0 ? "" : " ").append(open).append(t).append(close);
      }

      return out.toString();
   }

   private static String plain(String s) {
      return s.replace("'", "’");
   }

   /** Lines for the lore of the top item (empty when there is nothing to tell). */
   static List<String> lore(FlareTokens plugin, String key) {
      List<Line> lines = of(key);
      List<String> out = new ArrayList<>();
      if (lines.isEmpty()) {
         return out;
      }

      Lang lang = plugin.lang();
      Kind last = null;
      for (Line l : lines) {
         Kind group = l.kind == Kind.DOES ? Kind.PLAYER : l.kind;
         if (group != last) {
            out.add("");
            out.add("&#9A95B0<sc>" + lang.raw(group == Kind.PLAYER ? "gui.help.players" : (group == Kind.ADMIN ? "gui.help.admins" : "gui.help.placeholders")) + "</sc>");
            last = group;
         }

         if (l.kind == Kind.PLACEHOLDER) {
            out.add("&#C9A8FF%flaretokens_" + l.text + "%");
         } else if (l.kind != Kind.DOES) {
            String a = args(lang, l.args);
            out.add("&#F4F1FF" + l.text + (a.isEmpty() ? "" : " &#9A95B0" + a));
         }

         for (String d : lang.lines(l.desc)) {
            out.add("&#7D7893 " + d);
         }
      }

      out.add("");
      out.add("&#7D7893[<sc>" + lang.raw("gui.help.click") + "</sc>]");
      return out;
   }

   /** In chat: commands to click (written in the chat bar), placeholders to click (copied). */
   static void chat(FlareTokens plugin, Player p, String key, String title) {
      List<Line> lines = of(key);
      if (lines.isEmpty()) {
         return;
      }

      Lang lang = plugin.lang();
      Lang.deliver(p, "");
      Lang.deliver(p, " &#b57bff" + title + " &8· &7" + lang.raw("gui.help.chat-title"));
      String write = plain(lang.raw("gui.help.hover-write"));
      String copy = plain(lang.raw("gui.help.hover-copy"));
      for (Line l : lines) {
         String desc = String.join(" ", lang.lines(l.desc));
         if (l.kind == Kind.DOES) {
            Lang.deliver(p, " &8▍ &7" + desc);
         } else if (l.kind == Kind.PLACEHOLDER) {
            String ph = "%flaretokens_" + l.text + "%";
            Lang.deliver(p, " &8▍ <click:copy_to_clipboard:'" + ph + "'><hover:show_text:'&7" + copy + "'>&#C9A8FF" + ph + "</hover></click> &8– &7" + desc);
         } else {
            String a = args(lang, l.args);
            String color = l.kind == Kind.ADMIN ? "&#ffb36b" : "&#b57bff";
            Lang.deliver(p, " &8▍ <click:suggest_command:'" + l.text + " '><hover:show_text:'&7" + write + "'>" + color + l.text
               + (a.isEmpty() ? "" : " &7" + a) + "</hover></click> &8– &7" + desc);
         }
      }

      Lang.deliver(p, "");
   }
}
