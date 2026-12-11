package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;

public final class Playtime implements Listener {
   private final FlareTokens plugin;
   private final Map<UUID, Playtime.State> players = new ConcurrentHashMap<>();

   public Playtime(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public boolean enabled() {
      return this.plugin.getConfig().getBoolean("playtime.enabled", false);
   }

   public void join(Player p) {
      this.players.put(p.getUniqueId(), new Playtime.State());
   }

   public void quit(UUID id) {
      this.players.remove(id);
   }

   private static String look(Player p) {
      Location l = p.getLocation();
      return Math.round(l.getYaw()) + " " + Math.round(l.getPitch());
   }

   private void active(Player p) {
      Playtime.State s = this.players.get(p.getUniqueId());
      if (s != null) {
         s.lastActive = System.currentTimeMillis();
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onChat(AsyncPlayerChatEvent e) {
      this.active(e.getPlayer());
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onCommand(PlayerCommandPreprocessEvent e) {
      this.active(e.getPlayer());
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onInteract(PlayerInteractEvent e) {
      if (e.getAction() != Action.PHYSICAL) {
         this.active(e.getPlayer());
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onClick(InventoryClickEvent e) {
      if (e.getWhoClicked() instanceof Player) {
         this.active((Player)e.getWhoClicked());
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onBreak(BlockBreakEvent e) {
      this.active(e.getPlayer());
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onPlace(BlockPlaceEvent e) {
      this.active(e.getPlayer());
   }

   private static String where(Player p) {
      Location l = p.getLocation();
      return l.getWorld().getName()
         + ' '
         + l.getBlockX()
         + ' '
         + l.getBlockY()
         + ' '
         + l.getBlockZ()
         + ' '
         + Math.round(l.getYaw())
         + ' '
         + Math.round(l.getPitch());
   }

   public void tick() {
      if (this.enabled()) {
         int every = Math.max(1, this.plugin.getConfig().getInt("playtime.every-minutes", 30));
         long afk = Math.max(0L, this.plugin.getConfig().getLong("playtime.afk-minutes", 5L)) * 60000L;
         long now = System.currentTimeMillis();
         boolean strict = !"simple".equalsIgnoreCase(this.plugin.getConfig().getString("playtime.afk-check", "strict"));
         Sched.eachPlayer(p -> {
            Playtime.State s = this.players.computeIfAbsent(p.getUniqueId(), k -> new Playtime.State());
            String w = strict ? look(p) : where(p);
            if (!w.equals(strict ? s.look : s.where)) {
               if (strict) {
                  s.look = w;
               } else {
                  s.where = w;
               }

               s.lastActive = now;
            }

            if (afk <= 0L || now - s.lastActive < afk) {
               if (++s.minutes >= every) {
                  s.minutes = 0;
                  this.reward(p, every);
               }
            }
         });
      }
   }

   long amountFor(Player p) {
      long best = Num.roll(this.plugin.getConfig().getString("playtime.amount", "10"));
      ConfigurationSection ranks = this.plugin.getConfig().getConfigurationSection("playtime.ranks");
      if (ranks != null) {
         for (String rank : ranks.getKeys(false)) {
            String node = "flaretokens.playtime." + rank;
            if (p.isPermissionSet(node) && p.hasPermission(node)) {
               long v = Num.roll(ranks.getString(rank));
               if (v > best) {
                  best = v;
               }
            }
         }
      }

      return Math.max(0L, best);
   }

   private void reward(Player p, int minutes) {
      long base = this.amountFor(p);
      if (base > 0L) {
         long amount = this.plugin.economy().preview(p, this.plugin.boosters().apply(p, "playtime", base), "playtime");
         if (amount <= 0L) {
            return;
         }

         this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, "playtime (" + minutes + " minutes)");
         String a = String.valueOf(amount);
         String text = this.plugin.lang().raw("playtime.reward");
         if (text != null && !text.isEmpty()) {
            String[] pairs = new String[]{"{amount}", a, "{amount_commas}", Num.commas(amount), "{minutes}", String.valueOf(minutes)};
            if ("chat".equalsIgnoreCase(this.plugin.getConfig().getString("playtime.message", "actionbar"))) {
               this.plugin.lang().send(p, "playtime.reward", pairs);
            } else if (!"none".equalsIgnoreCase(this.plugin.getConfig().getString("playtime.message", "actionbar"))) {
               Compat.actionBar(p, Text.legacy(Placeholders.apply(text.replace("{prefix}", ""), p, pairs)));
            }

            Titles.show(p, "playtime", pairs);
            Actions.sound(p, "sounds.receive");
         }
      }
   }

   public int minutesLeft(UUID id) {
      Playtime.State s = this.players.get(id);
      int every = Math.max(1, this.plugin.getConfig().getInt("playtime.every-minutes", 30));
      return s == null ? every : Math.max(1, every - s.minutes);
   }

   private static final class State {
      int minutes;
      volatile long lastActive = System.currentTimeMillis();
      String where;
      String look;

      private State() {
      }
   }
}
