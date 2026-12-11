package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Text;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.ChatColor;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class ShopSigns implements Listener {
   private final FlareTokens plugin;
   private final Map<UUID, Long> lastClick = new ConcurrentHashMap<>();

   public ShopSigns(FlareTokens plugin) {
      this.plugin = plugin;
   }

   private boolean on() {
      return this.plugin.getConfig().getBoolean("signs.enabled", true);
   }

   private String header() {
      return this.plugin.getConfig().getString("signs.header", "[Tokens]").trim();
   }

   private String line(String key, String shop) {
      return Text.legacy(this.plugin.lang().raw(key).replace("{shop}", shop).replace("{prefix}", ""));
   }

   @EventHandler(
      priority = EventPriority.HIGH,
      ignoreCancelled = true
   )
   public void onWrite(SignChangeEvent e) {
      if (this.on() && dev.tmdevelopment.flaretokens.feature.Showcase.in(e.getPlayer())) {
         String head = ChatColor.stripColor(e.getLine(0) == null ? "" : e.getLine(0)).trim();
         if (head.equalsIgnoreCase(this.header())) {
            dev.tmdevelopment.flaretokens.feature.Showcase.deny(e.getPlayer());
            e.setCancelled(true);
         }
      } else if (this.on()) {
         String first = ChatColor.stripColor(e.getLine(0) == null ? "" : e.getLine(0)).trim();
         if (first.equalsIgnoreCase(this.header())) {
            if (!e.getPlayer().hasPermission("flaretokens.admin.signs") && !e.getPlayer().hasPermission("flaretokens.admin")) {
               this.plugin.lang().send(e.getPlayer(), "general.no-permission");
               e.setLine(0, "");
            } else {
               String shop = e.getLine(1) == null ? "" : ChatColor.stripColor(e.getLine(1)).trim();
               if (!shop.isEmpty() && !shop.matches("[A-Za-z0-9_\\-]{1,32}")) {
                  this.plugin.lang().send(e.getPlayer(), "signs.unknown-shop", "{shop}", shop);
               } else {
                  if (shop.isEmpty()) {
                     shop = this.plugin.getConfig().getString("shop.main-shop", "main");
                  }

                  if (this.plugin.menus().def(shop.toLowerCase(Locale.ROOT)) == null && this.plugin.menus().def(shop) == null) {
                     this.plugin.lang().send(e.getPlayer(), "signs.unknown-shop", "{shop}", shop);
                  } else {
                     e.setLine(0, this.line("signs.line-1", shop));
                     e.setLine(1, this.line("signs.line-2", shop));
                     e.setLine(2, this.line("signs.line-3", shop));
                     e.setLine(3, this.line("signs.line-4", shop));
                     this.plugin.lang().send(e.getPlayer(), "signs.created", "{shop}", shop);
                  }
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST,
      ignoreCancelled = true
   )
   public void onFake(SignChangeEvent e) {
      if (this.on() && e.getLine(0) != null) {
         if (!e.getPlayer().hasPermission("flaretokens.admin.signs") && !e.getPlayer().hasPermission("flaretokens.admin")) {
            String first = ChatColor.stripColor(e.getLine(0)).trim();
            String shop = e.getLine(1) == null ? "" : ChatColor.stripColor(e.getLine(1)).trim();
            if (!first.isEmpty()) {
               if (first.equalsIgnoreCase(this.header()) || first.equalsIgnoreCase(ChatColor.stripColor(this.line("signs.line-1", shop)).trim())) {
                  e.setLine(0, "");
               }
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGH
   )
   public void onClick(PlayerInteractEvent e) {
      if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && this.on()) {
         if (e.getClickedBlock().getType().name().contains("SIGN")) {
            BlockState state = e.getClickedBlock().getState();
            if (state instanceof Sign) {
               Sign sign = (Sign)state;
               String first = sign.getLine(0);
               String shop = ChatColor.stripColor(sign.getLine(1)).trim();
               if (first != null && !shop.isEmpty() && first.indexOf(167) >= 0) {
                  if (ChatColor.stripColor(first).equals(ChatColor.stripColor(this.line("signs.line-1", shop)))) {
                     if (shop.matches("[A-Za-z0-9_\\-]{1,32}")) {
                        e.setCancelled(true);
                        long now = System.currentTimeMillis();
                        Long last = this.lastClick.get(e.getPlayer().getUniqueId());
                        if (last == null || now - last >= 500L) {
                           this.lastClick.put(e.getPlayer().getUniqueId(), now);
                           if (!e.getPlayer().hasPermission("flaretokens.signs.use")) {
                              this.plugin.lang().send(e.getPlayer(), "general.no-permission");
                           } else {
                              e.getPlayer().performCommand("tokens shop " + shop);
                           }
                        }
                     }
                  }
               }
            }
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.lastClick.remove(e.getPlayer().getUniqueId());
   }
}
