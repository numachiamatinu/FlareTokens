package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Who is online on the other servers of a network (MySQL). Every server writes, for each of its players, where he is
 * and when it last saw him (meta "online-&lt;uuid&gt;" = server|name|time), again every 30 seconds; a player not seen
 * for 75 seconds counts as offline. One server alone (sqlite, yaml) only looks at its own players.
 */
public final class Network {
   static final long EVERY_SECONDS = 30L;
   private static final long FRESH_MS = 75_000L;
   private final FlareTokens plugin;

   public Network(FlareTokens plugin) {
      this.plugin = plugin;
   }

   private boolean shared() {
      return this.plugin.tokens() != null && this.plugin.tokens().shared();
   }

   private static String key(UUID id) {
      return "online-" + id;
   }

   /** Every player of this server, written again (the timer). */
   public void beat() {
      if (this.shared()) {
         for (Player p : Bukkit.getOnlinePlayers()) {
            this.join(p);
         }
      }
   }

   public void join(Player p) {
      if (this.shared()) {
         this.plugin.tokens().meta(key(p.getUniqueId()), this.plugin.tokens().serverName() + "|" + p.getName() + "|" + System.currentTimeMillis());
      }
   }

   public void quit(UUID id) {
      if (this.shared()) {
         this.plugin.tokens().meta(key(id), null);
      }
   }

   /** The server the player is on now (this one included), or null when he is offline everywhere. */
   public CompletableFuture<String> where(UUID id) {
      if (Bukkit.getPlayer(id) != null) {
         return CompletableFuture.completedFuture(this.plugin.tokens().serverName());
      }

      if (!this.shared()) {
         return CompletableFuture.completedFuture(null);
      }

      return this.plugin.tokens().meta(key(id)).thenApply(v -> {
         if (v == null || v.isEmpty()) {
            return null;
         }

         String[] f = v.split("\\|");
         try {
            return f.length >= 3 && System.currentTimeMillis() - Long.parseLong(f[2]) < FRESH_MS ? f[0] : null;
         } catch (NumberFormatException e) {
            return null;
         }
      }).exceptionally(e -> null);
   }
}
