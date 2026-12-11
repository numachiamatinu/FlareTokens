package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarFlag;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;

final class BoosterBars {
   private static final Map<UUID, BossBar> BARS = new ConcurrentHashMap<>();

   private BoosterBars() {
   }

   static void update(FlareTokens plugin, Boosters boosters) {
      boolean on = plugin.getConfig().getBoolean("booster.enabled", true) && plugin.getConfig().getBoolean("booster.bossbar.enabled", true);
      if (!on) {
         clear();
      } else {
         BarColor color = color(plugin.getConfig().getString("booster.bossbar.color", "PURPLE"));
         BarStyle style = style(plugin.getConfig().getString("booster.bossbar.style", "SOLID"));
         long now = System.currentTimeMillis();
         Boosters.Entry global = boosters.global();
         Sched.eachPlayer(
            p -> {
               Boosters.Entry e = boosters.active(p.getUniqueId());
               if (e == null) {
                  remove(p.getUniqueId());
               } else {
                  String key = e == global ? "booster.bossbar-global" : "booster.bossbar-personal";
                  String raw = plugin.lang().raw(key);
                  if (raw != null && !raw.isEmpty()) {
                     String title = Text.legacy(
                        Placeholders.apply(
                           raw.replace("{prefix}", ""),
                           p,
                           "{multiplier}",
                           Boosters.format(e.multiplier),
                           "{time}",
                           Sales.format(Math.max(1000L, e.until - now))
                        )
                     );
                     BossBar bar = BARS.get(p.getUniqueId());
                     if (bar == null) {
                        bar = Bukkit.createBossBar(title, color, style, new BarFlag[0]);
                        bar.addPlayer(p);
                        BARS.put(p.getUniqueId(), bar);
                     } else {
                        if (!title.equals(bar.getTitle())) {
                           bar.setTitle(title);
                        }

                        if (bar.getColor() != color) {
                           bar.setColor(color);
                        }

                        if (bar.getStyle() != style) {
                           bar.setStyle(style);
                        }
                     }

                     bar.setProgress(e.progress(now));
                     bar.setVisible(true);
                  } else {
                     remove(p.getUniqueId());
                  }
               }
            }
         );
         Iterator<Entry<UUID, BossBar>> it = BARS.entrySet().iterator();

         while (it.hasNext()) {
            Entry<UUID, BossBar> en = it.next();
            if (Bukkit.getPlayer(en.getKey()) == null) {
               en.getValue().removeAll();
               it.remove();
            }
         }
      }
   }

   static void remove(UUID id) {
      BossBar bar = BARS.remove(id);
      if (bar != null) {
         bar.removeAll();
      }
   }

   static void clear() {
      for (BossBar bar : BARS.values()) {
         bar.removeAll();
      }

      BARS.clear();
   }

   private static BarColor color(String s) {
      try {
         return BarColor.valueOf(s.trim().toUpperCase(Locale.ROOT));
      } catch (Exception var2) {
         return BarColor.PURPLE;
      }
   }

   private static BarStyle style(String s) {
      try {
         return BarStyle.valueOf(s.trim().toUpperCase(Locale.ROOT));
      } catch (Exception var2) {
         return BarStyle.SOLID;
      }
   }
}
