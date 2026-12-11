package dev.tmdevelopment.flaretokens.hook;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.feature.Boosters;
import dev.tmdevelopment.flaretokens.feature.Sales;
import dev.tmdevelopment.flaretokens.util.Num;
import java.util.List;
import java.util.Locale;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

public final class PapiExpansion extends PlaceholderExpansion {
   private final FlareTokens plugin;

   public PapiExpansion(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public String getIdentifier() {
      return "flaretokens";
   }

   public String getAuthor() {
      return "TMDevelopment";
   }

   public String getVersion() {
      return this.plugin.getDescription().getVersion();
   }

   public boolean persist() {
      return true;
   }

   public boolean canRegister() {
      return true;
   }

   public String onRequest(OfflinePlayer player, String params) {
      String p = params.toLowerCase(Locale.ROOT);
      if (!p.startsWith("top_")) {
         if (p.equals("accounts")) {
            return String.valueOf(this.plugin.tokens().accounts());
         } else if (p.equals("sale") || p.equals("sale_percent")) {
            return String.valueOf(this.plugin.sales().percentNow());
         } else if (p.equals("sale_time")) {
            return this.plugin.sales().timeLeft();
         } else if (p.equals("booster_global")) {
            Boosters.Entry g = this.plugin.boosters().global();
            return g == null ? "1" : Boosters.format(g.multiplier);
         } else if (p.equals("booster_global_time")) {
            Boosters.Entry g = this.plugin.boosters().global();
            return g == null ? "-" : Sales.format(g.until - System.currentTimeMillis());
         } else if (p.equals("bounties")) {
            return String.valueOf(this.plugin.social().bounties().count());
         } else if (p.startsWith("bounty_top_")) {
            String[] parts = p.substring(11).split("_", 2);
            int pos;
            try {
               pos = Integer.parseInt(parts[0]);
            } catch (NumberFormatException e) {
               return "-";
            }

            String[] e = this.plugin.social().bounties().top(pos);
            String what = parts.length > 1 ? parts[1] : "name";
            if (what.equals("name")) {
               return e == null ? "-" : e[0];
            }

            long v = e == null ? 0L : Long.parseLong(e[1]);
            return what.equals("amount_formatted") ? Num.shortFormat(v) : (what.equals("amount_commas") ? Num.commas(v) : String.valueOf(v));
         } else if (player == null) {
            return "";
         } else {
            long t = this.plugin.tokens().balanceForDisplay(player.getUniqueId());
            switch (p) {
               case "tokens":
               case "get_tokens":
               case "balance":
                  return String.valueOf(t);
               case "tokens_formatted":
               case "get_formatted_tokens":
               case "formatted":
                  return Num.shortFormat(t);
               case "tokens_commas":
               case "get_commas_tokens":
               case "commas":
                  return Num.commas(t);
               case "booster": {
                  Boosters.Entry e = this.plugin.boosters().active(player.getUniqueId());
                  return e == null ? "1" : Boosters.format(e.multiplier);
               }
               case "booster_time": {
                  Boosters.Entry e = this.plugin.boosters().active(player.getUniqueId());
                  return e == null ? "-" : Sales.format(e.until - System.currentTimeMillis());
               }
               case "bounty":
                  return String.valueOf(this.plugin.social().bounties().on(player.getUniqueId()));
               case "bounty_formatted":
                  return Num.shortFormat(this.plugin.social().bounties().on(player.getUniqueId()));
               case "bounty_commas":
                  return Num.commas(this.plugin.social().bounties().on(player.getUniqueId()));
               case "bounty_tag":
                  return this.plugin.social().bounties().tag(player.getUniqueId());
               case "daily_streak":
                  return String.valueOf(this.plugin.daily().streak(player.getUniqueId()));
               case "daily_ready":
                  return this.plugin.lang().raw(this.plugin.daily().ready(player.getUniqueId()) ? "daily.placeholder-ready" : "daily.placeholder-claimed");
               case "daily_time":
                  return this.plugin.daily().timeLeft(player.getUniqueId());
               case "playtime_next":
                  return String.valueOf(this.plugin.playtime().minutesLeft(player.getUniqueId()));
               case "position":
                  List<Storage.Account> top = this.plugin.tokens().top();

                  for (int i = 0; i < top.size(); i++) {
                     if (top.get(i).uuid.equals(player.getUniqueId())) {
                        return String.valueOf(i + 1);
                     }
                  }

                  return "-";
               default:
                  return null;
            }
         }
      } else {
         String kind = null;

         for (String k : new String[]{"daily", "weekly", "monthly"}) {
            if (p.startsWith("top_" + k + "_")) {
               kind = k;
               p = "top_" + p.substring(5 + k.length());
            }
         }

         String[] parts = p.split("_", 3);
         if (parts.length < 3) {
            return "";
         } else {
            int pos;
            try {
               pos = Integer.parseInt(parts[1]);
            } catch (NumberFormatException var12) {
               return "-";
            }

            List<Storage.Account> top = this.plugin.tokens().top(kind);
            boolean exists = pos >= 1 && pos <= top.size();
            Storage.Account a = exists ? top.get(pos - 1) : null;
            String var10 = parts[2];
            switch (var10) {
               case "name":
                  return a != null && a.name != null ? a.name : "-";
               case "tokens":
                  return a == null ? "0" : String.valueOf(a.tokens);
               case "tokens_formatted":
                  return a == null ? "0" : Num.shortFormat(a.tokens);
               case "tokens_commas":
                  return a == null ? "0" : Num.commas(a.tokens);
               default:
                  return "";
            }
         }
      }
   }
}
