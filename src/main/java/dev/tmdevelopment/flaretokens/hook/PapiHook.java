package dev.tmdevelopment.flaretokens.hook;

import me.clip.placeholderapi.PlaceholderAPI;
import org.bukkit.OfflinePlayer;

public final class PapiHook {
   private PapiHook() {
   }

   public static String apply(OfflinePlayer player, String text) {
      try {
         return PlaceholderAPI.setPlaceholders(player, text);
      } catch (Throwable var3) {
         return text;
      }
   }
}
