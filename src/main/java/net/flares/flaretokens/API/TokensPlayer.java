package net.flares.flaretokens.API;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

@Deprecated
public class TokensPlayer {
   private UUID uuid;

   public static TokensPlayer warpPlayer(UUID uuid) {
      TokensPlayer p = new TokensPlayer();
      p.uuid = uuid;
      return p;
   }

   public static TokensPlayer warpPlayer(Player player) {
      return warpPlayer(player.getUniqueId());
   }

   public TokensPlayer() {
   }

   public TokensPlayer(UUID uuid, int tokens) {
      this.uuid = uuid;
   }

   public UUID getPlayer() {
      return this.uuid;
   }

   public void setPlayer(UUID uuid) {
      this.uuid = uuid;
   }

   public int getTokens() {
      long v = FlareTokens.get().tokens().balanceNow(this.uuid);
      return v > 2147483647L ? Integer.MAX_VALUE : (int)v;
   }

   public void setTokens(int tokens) {
      FlareTokens.get().tokens().set(this.uuid, this.name(), tokens, "api (3.x)");
   }

   public void objectSetTokens(int tokens) {
      this.setTokens(tokens);
   }

   public void giveTokens(int tokens) {
      FlareTokens.get().tokens().give(this.uuid, this.name(), tokens, "api (3.x)");
   }

   public void removeTokens(int tokens) {
      FlareTokens.get().tokens().take(this.uuid, this.name(), tokens, false, "api (3.x)");
   }

   private String name() {
      OfflinePlayer p = Bukkit.getOfflinePlayer(this.uuid);
      return p.getName();
   }
}
