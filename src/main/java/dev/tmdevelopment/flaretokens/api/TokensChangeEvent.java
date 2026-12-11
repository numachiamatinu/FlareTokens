package dev.tmdevelopment.flaretokens.api;

import java.util.UUID;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public final class TokensChangeEvent extends Event implements Cancellable {
   private static final HandlerList HANDLERS = new HandlerList();
   private final UUID player;
   private final long before;
   private final long after;
   private final TokensChangeEvent.Type type;
   private final String cause;
   private boolean cancelled;

   public TokensChangeEvent(UUID player, long before, long after, TokensChangeEvent.Type type, String cause) {
      this.player = player;
      this.before = before;
      this.after = after;
      this.type = type;
      this.cause = cause;
   }

   public UUID getPlayer() {
      return this.player;
   }

   public long getBefore() {
      return this.before;
   }

   public long getAfter() {
      return this.after;
   }

   public long getDifference() {
      return this.after - this.before;
   }

   public TokensChangeEvent.Type getType() {
      return this.type;
   }

   public String getCause() {
      return this.cause;
   }

   public boolean isCancelled() {
      return this.cancelled;
   }

   public void setCancelled(boolean cancel) {
      this.cancelled = cancel;
   }

   public HandlerList getHandlers() {
      return HANDLERS;
   }

   public static HandlerList getHandlerList() {
      return HANDLERS;
   }

   public static enum Type {
      GIVE,
      TAKE,
      SET;
   }
}
