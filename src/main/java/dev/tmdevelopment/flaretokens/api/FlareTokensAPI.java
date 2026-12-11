package dev.tmdevelopment.flaretokens.api;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.TokenManager;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class FlareTokensAPI {
   private FlareTokensAPI() {
   }

   private static TokenManager tokens() {
      FlareTokens plugin = FlareTokens.get();
      if (plugin != null && plugin.tokens() != null) {
         return plugin.tokens();
      } else {
         throw new IllegalStateException("FlareTokens is not enabled");
      }
   }

   public static long getTokens(Player player) {
      return tokens().balance(player.getUniqueId());
   }

   public static long getTokens(UUID uuid) {
      return tokens().balance(uuid);
   }

   public static CompletableFuture<Long> fetchTokens(UUID uuid) {
      return tokens().fetch(uuid);
   }

   public static boolean hasTokens(Player player, long amount) {
      return getTokens(player) >= amount;
   }

   public static CompletableFuture<Long> giveTokens(OfflinePlayer player, long amount) {
      return tokens().give(player.getUniqueId(), player.getName(), amount, "api");
   }

   public static boolean takeTokens(Player player, long amount) {
      return tokens().spend(player, amount, "api");
   }

   public static CompletableFuture<Long> takeTokens(OfflinePlayer player, long amount) {
      return tokens().take(player.getUniqueId(), player.getName(), amount, true, "api");
   }

   public static CompletableFuture<Long> setTokens(OfflinePlayer player, long amount) {
      return tokens().set(player.getUniqueId(), player.getName(), amount, "api");
   }

   public static CompletableFuture<Long> setTokens(UUID uuid, long amount) {
      OfflinePlayer p = Bukkit.getOfflinePlayer(uuid);
      return tokens().set(uuid, p.getName(), amount, "api");
   }
}
