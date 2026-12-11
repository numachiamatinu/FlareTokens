package dev.tmdevelopment.flaretokens.action;

import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarFlag;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;

final class BossBars {
   private static final Pattern KV = Pattern.compile("(\\w+)=\"([^\"]*)\"");

   private BossBars() {
   }

   static void show(Player p, String arg) {
      String text = arg;
      double seconds = 5.0;
      String color = "PURPLE";
      String style = "SOLID";
      if (arg.contains("=\"")) {
         Matcher m = KV.matcher(arg);

         while (m.find()) {
            String k = m.group(1).toLowerCase(Locale.ROOT);
            String v = m.group(2);
            if (k.equals("message")) {
               text = v;
            } else if (k.equals("screen_time")) {
               seconds = parse(v, 5.0);
            } else if (k.equals("bar_color")) {
               color = v;
            } else if (k.equals("bar_style")) {
               style = v;
            }
         }
      } else {
         String[] parts = arg.split(";");
         text = parts[0];
         if (parts.length > 1) {
            seconds = parse(parts[1], 5.0);
         }

         if (parts.length > 2) {
            color = parts[2].trim();
         }

         if (parts.length > 3) {
            style = parts[3].trim();
         }
      }

      if (seconds <= 0.0) {
         seconds = 5.0;
      }

      BarColor c;
      try {
         c = BarColor.valueOf(color.toUpperCase(Locale.ROOT));
      } catch (Exception var13) {
         c = BarColor.PURPLE;
      }

      BarStyle s;
      try {
         s = BarStyle.valueOf(style.toUpperCase(Locale.ROOT));
      } catch (Exception var12) {
         s = BarStyle.SOLID;
      }

      BossBar bar = Bukkit.createBossBar(Text.legacy(text), c, s, new BarFlag[0]);
      bar.addPlayer(p);
      bar.setVisible(true);
      long ticks = Math.max(1L, Math.round(seconds * 20.0));
      Sched.globalLater(ticks, bar::removeAll);
   }

   private static double parse(String s, double def) {
      try {
         return Double.parseDouble(s.trim());
      } catch (Exception var4) {
         return def;
      }
   }
}
