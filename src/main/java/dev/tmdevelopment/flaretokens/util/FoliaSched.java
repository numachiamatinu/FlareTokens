package dev.tmdevelopment.flaretokens.util;

import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

final class FoliaSched {
   private FoliaSched() {
   }

   static boolean owns(Player p) {
      return Bukkit.isOwnedByCurrentRegion(p);
   }

   static boolean isGlobal() {
      return Bukkit.isGlobalTickThread();
   }

   static void run(Plugin plugin, Player p, Runnable r) {
      p.getScheduler().run(plugin, t -> r.run(), () -> global(plugin, r));
   }

   static void later(Plugin plugin, Player p, long ticks, Runnable r) {
      p.getScheduler().runDelayed(plugin, t -> r.run(), null, ticks);
   }

   static void global(Plugin plugin, Runnable r) {
      Bukkit.getGlobalRegionScheduler().run(plugin, t -> r.run());
   }

   static void globalLater(Plugin plugin, long ticks, Runnable r) {
      Bukkit.getGlobalRegionScheduler().runDelayed(plugin, t -> r.run(), ticks);
   }

   static Sched.Task timer(Plugin plugin, long delay, long period, Runnable r) {
      ScheduledTask task = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, t -> r.run(), delay, period);
      return task::cancel;
   }

   static void at(Plugin plugin, org.bukkit.Location loc, Runnable r) {
      if (Bukkit.isOwnedByCurrentRegion(loc)) {
         r.run();
      } else {
         Bukkit.getRegionScheduler().execute(plugin, loc, r);
      }
   }

   static void async(Plugin plugin, Runnable r) {
      Bukkit.getAsyncScheduler().runNow(plugin, t -> r.run());
   }
}
