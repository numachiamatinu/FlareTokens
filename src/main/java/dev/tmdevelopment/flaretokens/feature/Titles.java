package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Text;
import org.bukkit.entity.Player;

public final class Titles {
   private Titles() {
   }

   public static void show(Player p, String kind, String... pairs) {
      FlareTokens plugin = FlareTokens.get();
      if (p != null && p.isOnline() && plugin.getConfig().getBoolean("titles.enabled", true)) {
         if (plugin.getConfig().getBoolean("titles.show." + kind, !kind.equals("playtime"))) {
            String title = plugin.lang().raw("titles." + kind + ".title");
            String sub = plugin.lang().raw("titles." + kind + ".subtitle");
            if (title != null && !title.isEmpty() || sub != null && !sub.isEmpty()) {
               title = title == null ? "" : Text.legacy(Placeholders.apply(title.replace("{prefix}", ""), p, pairs));
               sub = sub == null ? "" : Text.legacy(Placeholders.apply(sub.replace("{prefix}", ""), p, pairs));
               Compat.title(
                  p,
                  title,
                  sub,
                  plugin.getConfig().getInt("titles.fade-in", 6),
                  plugin.getConfig().getInt("titles.stay", 40),
                  plugin.getConfig().getInt("titles.fade-out", 12)
               );
            }
         }
      }
   }
}
