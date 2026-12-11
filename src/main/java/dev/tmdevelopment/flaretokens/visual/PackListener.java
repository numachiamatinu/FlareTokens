package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.util.Sched;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/**
 * Who has the pictures of the tooltip styles: players whose client loaded the resource pack of the server. Their items
 * get the styles, everyone else's lose them (registered only on 1.21.2+, where styles exist).
 */
final class PackListener implements Listener {
   @EventHandler(priority = EventPriority.MONITOR)
   public void onPack(PlayerResourcePackStatusEvent e) {
      String status = e.getStatus().name();
      if (status.equals("SUCCESSFULLY_LOADED")) {
         Tooltips.packLoaded(e.getPlayer(), true);
      } else if (status.equals("DECLINED") || status.equals("FAILED_DOWNLOAD") || status.equals("INVALID_URL") || status.equals("FAILED_RELOAD")
         || status.equals("DISCARDED")) {
         Tooltips.packLoaded(e.getPlayer(), false);
      } else {
         return;
      }

      Player p = e.getPlayer();
      Sched.run(p, () -> Tooltips.adapt(p, p.getInventory()));
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      Sched.later(p, 2L, () -> Tooltips.adapt(p, p.getInventory()));
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      Tooltips.packLoaded(e.getPlayer(), false);
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onOpen(InventoryOpenEvent e) {
      if (e.getPlayer() instanceof Player) {
         Player p = (Player) e.getPlayer();
         Tooltips.adapt(p, e.getInventory());
         Tooltips.adapt(p, p.getInventory());
      }
   }

   @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
   public void onPickup(EntityPickupItemEvent e) {
      if (e.getEntity() instanceof Player) {
         Player p = (Player) e.getEntity();
         Sched.later(p, 1L, () -> Tooltips.adapt(p, p.getInventory()));
      }
   }
}
