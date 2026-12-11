package dev.tmdevelopment.flaretokens.util;

import org.bukkit.Bukkit;

public final class Ver {
   private static int major = 1;
   private static int minor = 21;
   private static int patch = 0;

   private Ver() {
   }

   public static boolean atLeast(int minor) {
      return major > 1 || Ver.minor >= minor;
   }

   public static boolean atLeast(int minor, int patch) {
      return major > 1 ? true : Ver.minor > minor || Ver.minor == minor && Ver.patch >= patch;
   }

   public static boolean hex() {
      return atLeast(16);
   }

   public static boolean flat() {
      return atLeast(13);
   }

   public static String text() {
      return major + "." + minor + (patch > 0 ? "." + patch : "");
   }

   static {
      try {
         String v = Bukkit.getBukkitVersion();
         int dash = v.indexOf(45);
         if (dash > 0) {
            v = v.substring(0, dash);
         }

         String[] p = v.split("\\.");
         major = Integer.parseInt(p[0].replaceAll("\\D", ""));
         if (p.length > 1) {
            minor = Integer.parseInt(p[1].replaceAll("\\D", ""));
         }

         if (p.length > 2) {
            patch = Integer.parseInt(p[2].replaceAll("\\D", ""));
         }
      } catch (Throwable var3) {
      }
   }
}
