package dev.tmdevelopment.flaretokens.menu;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

/** The anvil menus: their event exists from 1.9, so it lives apart and is registered only where it exists. */
public final class AnvilListener implements Listener {
   private final MenuListener menus;

   public AnvilListener(MenuListener menus) {
      this.menus = menus;
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onAnvil(org.bukkit.event.inventory.PrepareAnvilEvent e) {
      MenuSession s = e.getViewers().isEmpty() ? null : this.menus.anvilOf(e.getViewers().get(0), e.getInventory());
      if (s != null) {
         s.typed = dev.tmdevelopment.flaretokens.util.Compat.anvilText(e);
         dev.tmdevelopment.flaretokens.util.Compat.anvilFree(e);
         ItemStack r = s.anvilResult();
         e.setResult(r == null ? null : r.clone());
      }
   }

}
