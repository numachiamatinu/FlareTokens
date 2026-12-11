package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public final class MenuListener implements Listener {
   private final FlareTokens plugin;

   public MenuListener(FlareTokens plugin) {
      this.plugin = plugin;
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onClick(InventoryClickEvent e) {
      if (e.getWhoClicked() instanceof Player && dev.tmdevelopment.flaretokens.feature.Showcase.in((Player)e.getWhoClicked())) {
         dev.tmdevelopment.flaretokens.feature.Showcase.as((Player)e.getWhoClicked(), () -> this.click(e));
      } else {
         this.click(e);
      }
   }

   private void click(InventoryClickEvent e) {
      Inventory top = e.getInventory();
      InventoryHolder h = top.getHolder();
      MenuSession anvil = this.anvilOf(e.getWhoClicked(), top);
      if (anvil != null) {
         // a menu in the game's own anvil: every click stays in the menu; the result runs the menu's input actions
         e.setCancelled(true);
         if (e.getRawSlot() >= 0 && e.getRawSlot() < 3) {
            try {
               if (e.getRawSlot() == 2 && !anvil.def().inputActions.isEmpty()) {
                  anvil.runInput();
               } else {
                  anvil.click(e.getRawSlot(), e.getClick() == null ? "LEFT" : e.getClick().name());
               }
            } catch (Throwable var7) {
               this.plugin.getLogger().warning("Error in menu " + anvil.def().id() + " (slot " + e.getRawSlot() + "): " + var7);
            }
         }
      } else if (h instanceof EditorSession) {
         ((EditorSession)h).handleClick(e);
      } else if (h instanceof Gui) {
         ((Gui)h).handleClick(e);
      } else if (h instanceof MenuSession) {
         e.setCancelled(true);
         if (e.getWhoClicked() instanceof Player) {
            MenuSession s = (MenuSession)h;
            Inventory clicked = e.getClickedInventory();
            if (clicked != null && clicked.getHolder() == s) {
               if (e.getRawSlot() >= 0 && e.getRawSlot() < top.getSize()) {
                  String click = e.getClick() == null ? "LEFT" : e.getClick().name();

                  try {
                     s.click(e.getRawSlot(), click);
                  } catch (Throwable var8) {
                     this.plugin.getLogger().warning("Error in menu " + s.def().id() + " (slot " + e.getRawSlot() + "): " + var8);
                  }
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onDrag(InventoryDragEvent e) {
      if (this.anvilOf(e.getWhoClicked(), e.getInventory()) != null) {
         e.setCancelled(true);
         return;
      }

      InventoryHolder h = e.getInventory().getHolder();
      if (h instanceof EditorSession) {
         ((EditorSession)h).handleDrag(e);
      } else {
         if (h instanceof Gui) {
            ((Gui)h).handleDrag(e);
         } else if (h instanceof MenuSession) {
            e.setCancelled(true);
         }
      }
   }

   @EventHandler
   public void onClose(InventoryCloseEvent e) {
      MenuSession anvil = this.anvilOf(e.getPlayer(), e.getInventory());
      if (anvil != null) {
         // the game gives back what is in an anvil when it closes: the menu's items must not reach the player
         e.getInventory().clear();
         if (e.getPlayer() instanceof Player) {
            this.plugin.menus().closed((Player)e.getPlayer(), anvil);
            this.plugin.editorStash().menuClosed((Player)e.getPlayer());
         }

         return;
      }

      InventoryHolder h = e.getInventory().getHolder();
      if (h instanceof EditorSession) {
         ((EditorSession)h).handleClose(e);
      } else if (h instanceof Gui) {
         ((Gui)h).handleClose(e);
      } else if (h instanceof MenuSession) {
         if (e.getPlayer() instanceof Player) {
            this.plugin.menus().closed((Player)e.getPlayer(), (MenuSession)h);
            this.plugin.editorStash().menuClosed((Player)e.getPlayer());
         }
      }
   }

   /** The words typed in the anvil of a menu, and the menu's own result instead of the game's. */
   /** The menu session whose anvil this inventory is, or null. */
   MenuSession anvilOf(org.bukkit.entity.HumanEntity who, Inventory top) {
      if (!(who instanceof Player) || top == null) {
         return null;
      } else {
         MenuSession s = this.plugin.menus().session((Player)who);
         return s != null && s.anvil && s.top() != null && (s.top() == top || s.top().equals(top)) ? s : null;
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      MenuSession s = this.plugin.menus().session(e.getPlayer());
      if (s != null) {
         this.plugin.menus().closed(e.getPlayer(), s);
      }
   }
}
