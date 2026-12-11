package dev.tmdevelopment.flaretokens.hook;

import dev.tmdevelopment.flaretokens.util.Num;
import java.util.Locale;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

public final class VaultHook {
   private static Object economy;

   private VaultHook() {
   }

   public static void setup() {
      economy = null;
      if (Bukkit.getPluginManager().getPlugin("Vault") != null) {
         try {
            economy = VaultHook.Inner.find();
         } catch (Throwable var1) {
         }
      }
   }

   public static boolean available() {
      if (economy == null) {
         setup();
      }

      return economy != null;
   }

   public static boolean has(Player p, double amount) {
      if (!available()) {
         return false;
      } else {
         try {
            return VaultHook.Inner.has(economy, p, amount);
         } catch (Throwable var4) {
            return false;
         }
      }
   }

   public static void withdraw(Player p, double amount) {
      if (available()) {
         try {
            VaultHook.Inner.withdraw(economy, p, amount);
         } catch (Throwable var4) {
         }
      }
   }

   public static boolean take(Player p, double amount) {
      if (!available()) {
         return false;
      } else {
         try {
            return VaultHook.Inner.take(economy, p, amount);
         } catch (Throwable var4) {
            return false;
         }
      }
   }

   public static double balance(Player p) {
      if (!available()) {
         return 0.0;
      } else {
         try {
            return VaultHook.Inner.balance(economy, p);
         } catch (Throwable var2) {
            return 0.0;
         }
      }
   }

   public static String format(double amount) {
      if (available()) {
         try {
            return VaultHook.Inner.format(economy, amount);
         } catch (Throwable var3) {
         }
      }

      return amount == Math.floor(amount) ? Num.commas((long)amount) : String.format(Locale.ROOT, "%,.2f", amount);
   }

   public static boolean deposit(Player p, double amount) {
      if (!available()) {
         return false;
      } else {
         try {
            return VaultHook.Inner.deposit(economy, p, amount);
         } catch (Throwable var4) {
            return false;
         }
      }
   }

   public static void set(Player p, double amount) {
      if (available()) {
         try {
            double now = VaultHook.Inner.balance(economy, p);
            if (now > amount) {
               VaultHook.Inner.withdraw(economy, p, now - amount);
            } else if (now < amount) {
               VaultHook.Inner.deposit(economy, p, amount - now);
            }
         } catch (Throwable var5) {
         }
      }
   }

   private static final class Inner {
      static Object find() {
         RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
         return rsp == null ? null : rsp.getProvider();
      }

      static boolean has(Object eco, Player p, double amount) {
         return ((Economy)eco).has(p, amount);
      }

      static void withdraw(Object eco, Player p, double amount) {
         ((Economy)eco).withdrawPlayer(p, amount);
      }

      static boolean take(Object eco, Player p, double amount) {
         Economy e = (Economy)eco;
         return !e.has(p, amount) ? false : e.withdrawPlayer(p, amount).transactionSuccess();
      }

      static String format(Object eco, double amount) {
         return ((Economy)eco).format(amount);
      }

      static boolean deposit(Object eco, Player p, double amount) {
         return ((Economy)eco).depositPlayer(p, amount).transactionSuccess();
      }

      static double balance(Object eco, Player p) {
         return ((Economy)eco).getBalance(p);
      }
   }
}
