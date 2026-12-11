package dev.tmdevelopment.flaretokens.util;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

public final class Sched {
   public static final boolean FOLIA = exists("io.papermc.paper.threadedregions.RegionizedServer");
   private static Plugin plugin;

   private Sched() {
   }

   public static void init(Plugin p) {
      plugin = p;
   }

   private static boolean exists(String cls) {
      try {
         Class.forName(cls);
         return true;
      } catch (Throwable var2) {
         return false;
      }
   }

   private static boolean off() {
      return plugin == null || !plugin.isEnabled();
   }

   public static boolean owns(Player p) {
      return FOLIA ? FoliaSched.owns(p) : Bukkit.isPrimaryThread();
   }

   public static void run(Player p, Runnable r) {
      if (p == null) {
         global(r);
      } else if (owns(p)) {
         r.run();
      } else {
         next(p, r);
      }
   }

   public static void next(Player p, Runnable task) {
      Runnable r = dev.tmdevelopment.flaretokens.feature.Showcase.wrap(p, task);
      if (!off()) {
         if (p == null) {
            globalNext(r);
         } else {
            try {
               if (FOLIA) {
                  FoliaSched.run(plugin, p, r);
               } else {
                  Bukkit.getScheduler().runTask(plugin, r);
               }
            } catch (Throwable var3) {
            }
         }
      }
   }

   public static void later(Player p, long ticks, Runnable task) {
      Runnable r = dev.tmdevelopment.flaretokens.feature.Showcase.wrap(p, task);
      if (!off()) {
         if (p == null) {
            globalLater(ticks, r);
         } else {
            try {
               if (FOLIA) {
                  FoliaSched.later(plugin, p, Math.max(1L, ticks), r);
               } else {
                  Bukkit.getScheduler().runTaskLater(plugin, r, ticks);
               }
            } catch (Throwable var5) {
            }
         }
      }
   }

   public static void global(Runnable r) {
      if (FOLIA ? !FoliaSched.isGlobal() : !Bukkit.isPrimaryThread()) {
         globalNext(r);
      } else {
         r.run();
      }
   }

   public static void globalNext(Runnable r) {
      if (!off()) {
         try {
            if (FOLIA) {
               FoliaSched.global(plugin, r);
            } else {
               Bukkit.getScheduler().runTask(plugin, r);
            }
         } catch (Throwable var2) {
         }
      }
   }

   public static void globalLater(long ticks, Runnable r) {
      if (!off()) {
         try {
            if (FOLIA) {
               FoliaSched.globalLater(plugin, Math.max(1L, ticks), r);
            } else {
               Bukkit.getScheduler().runTaskLater(plugin, r, ticks);
            }
         } catch (Throwable var4) {
         }
      }
   }

   /** Work on the blocks and entities of a place: its region thread on Folia, the main thread elsewhere. */
   public static void at(org.bukkit.Location loc, Runnable r) {
      if (off() || loc == null || loc.getWorld() == null) {
         return;
      }

      if (FOLIA) {
         try {
            FoliaSched.at(plugin, loc, r);
         } catch (Throwable ignored) {
         }
      } else {
         global(r);
      }
   }

   public static Sched.Task timer(long delay, long period, Runnable r) {
      if (FOLIA) {
         return FoliaSched.timer(plugin, Math.max(1L, delay), Math.max(1L, period), r);
      } else {
         BukkitTask t = Bukkit.getScheduler().runTaskTimer(plugin, r, delay, period);
         return t::cancel;
      }
   }

   public static void async(Runnable r) {
      if (!off()) {
         try {
            if (FOLIA) {
               FoliaSched.async(plugin, r);
            } else {
               Bukkit.getScheduler().runTaskAsynchronously(plugin, r);
            }
         } catch (Throwable var2) {
         }
      }
   }

   public static <T> CompletableFuture<T> on(Player p, CompletableFuture<T> f) {
      if (FOLIA && p != null) {
         CompletableFuture<T> out = new CompletableFuture<>();
         f.whenComplete((v, e) -> run(p, () -> {
            if (e != null) {
               out.completeExceptionally(e);
            } else {
               out.complete((T)v);
            }
         }));
         return out;
      } else {
         return f;
      }
   }

   public static void eachPlayer(Consumer<Player> work) {
      for (Player p : Bukkit.getOnlinePlayers()) {
         run(p, () -> work.accept(p));
      }
   }

   public static void console(String command) {
      global(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
   }

   public interface Task {
      void cancel();
   }
}
