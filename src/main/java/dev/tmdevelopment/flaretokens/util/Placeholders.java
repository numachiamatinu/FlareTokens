package dev.tmdevelopment.flaretokens.util;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.feature.Boosters;
import dev.tmdevelopment.flaretokens.feature.Sales;
import dev.tmdevelopment.flaretokens.hook.LuckPermsHook;
import dev.tmdevelopment.flaretokens.hook.PapiHook;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class Placeholders {
   private static final Pattern MISSING = Pattern.compile("\\{missing:([0-9.,kKmMbB]+)}");
   private static boolean papi;

   private Placeholders() {
   }

   public static void setPapi(boolean enabled) {
      papi = enabled;
   }

   public static boolean papi() {
      return papi;
   }

   public static String pairs(String s, String... pairs) {
      if (s == null) {
         return "";
      } else {
         for (int i = 0; i + 1 < pairs.length; i += 2) {
            String k = pairs[i];
            String v = pairs[i + 1] == null ? "" : pairs[i + 1];
            if (s.indexOf(k) >= 0) {
               s = s.replace(k, v);
            }

            if (k.length() > 2 && k.charAt(0) == '{' && k.charAt(k.length() - 1) == '}') {
               String old = "%pl_" + k.substring(1, k.length() - 1) + "%";
               if (s.indexOf(old) >= 0) {
                  s = s.replace(old, v);
               }
            }
         }

         return s;
      }
   }

   private static String extras(FlareTokens plugin, OfflinePlayer p, String s) {
      UUID id = p.getUniqueId();
      Boosters.Entry b = plugin.boosters() == null ? null : plugin.boosters().active(id);
      return pairs(
         s,
         "{daily_streak}",
         plugin.daily() == null ? "0" : String.valueOf(plugin.daily().streak(id)),
         "{daily_status}",
         plugin.daily() == null ? "" : plugin.lang().raw(plugin.daily().ready(id) ? "daily.placeholder-ready" : "daily.placeholder-claimed"),
         "{daily_time}",
         plugin.daily() == null ? "-" : plugin.daily().timeLeft(id),
         "{booster_time}",
         b == null ? "-" : Sales.format(b.until - System.currentTimeMillis()),
         "{booster}",
         b == null ? "1" : Boosters.format(b.multiplier)
      );
   }

   public static String apply(String s, OfflinePlayer p, String... pairs) {
      if (s != null && !s.isEmpty()) {
         s = Currency.rewrite(s);
         s = pairs(s, pairs);
         s = Currency.one(s);
         FlareTokens plugin = FlareTokens.get();
         if (plugin != null) {
            s = pairs(s, "{prefix}", plugin.lang().prefix(), "{version}", plugin.getDescription().getVersion());
            if (s.contains("{season") && plugin.seasons() != null) {
               s = pairs(
                  s,
                  "{season}",
                  plugin.seasons().name(),
                  "{season_number}",
                  String.valueOf(plugin.seasons().number()),
                  "{season_left}",
                  plugin.seasons().timeLeft()
               );
            }

            if (p != null && (s.indexOf(123) >= 0 || s.contains("%pl_"))) {
               long t = plugin.tokens() == null ? 0L : plugin.tokens().balanceForDisplay(p.getUniqueId());
               s = pairs(
                  s,
                  "{player}",
                  p.getName(),
                  "{tokens_formatted}",
                  Num.shortFormat(t),
                  "{tokens_commas}",
                  Num.commas(t),
                  "{tokens}",
                  String.valueOf(t),
                  "{world}",
                  p instanceof Player ? ((Player)p).getWorld().getName() : ""
               );
               if (s.contains("{daily_") || s.contains("{booster")) {
                  s = extras(plugin, p, s);
               }

               if (s.contains("{missing:")) {
                  Matcher m = MISSING.matcher(s);
                  StringBuffer sb = new StringBuffer();

                  while (m.find()) {
                     long need = Num.parse(m.group(1));
                     m.appendReplacement(sb, Num.commas(Math.max(0L, need - t)));
                  }

                  m.appendTail(sb);
                  s = sb.toString();
               }
            }
         }

         if (p != null && s.contains("%luckperms_") && (!papi || !p.isOnline())) {
            s = LuckPermsHook.fill(p.getUniqueId(), s);
         }

         if (papi && p != null && s.indexOf(37) >= 0) {
            s = PapiHook.apply(p, s);
         }

         return s;
      } else {
         return s == null ? "" : s;
      }
   }
}
