package dev.tmdevelopment.flaretokens.data;

import dev.tmdevelopment.flaretokens.FlareTokens;
import org.bukkit.command.CommandSender;

/**
 * What the admins did: tokens given, taken or set, codes, imports, editor changes, settings changed in the menus.
 * Shown in Settings -> Admin log. Saved in the storage (shared by the servers of a network with MySQL).
 */
public final class AdminLog {
   private static FlareTokens plugin;
   /** who is changing settings right now (set around a menu click or a chat answer) */
   private static final ThreadLocal<String> ACTOR = new ThreadLocal<>();

   private AdminLog() {
   }

   public static void init(FlareTokens p) {
      plugin = p;
   }

   public static void as(String who, Runnable r) {
      String before = ACTOR.get();
      ACTOR.set(who);
      try {
         r.run();
      } finally {
         if (before == null) {
            ACTOR.remove();
         } else {
            ACTOR.set(before);
         }
      }
   }

   public static void log(CommandSender by, String action, String target, long amount, String detail) {
      log(by == null ? "?" : by.getName(), action, target, amount, detail);
   }

   public static void log(String by, String action, String target, long amount, String detail) {
      FlareTokens p = plugin;
      if (p == null || p.tokens() == null || !p.getConfig().getBoolean("admin-log.enabled", true)) {
         return;
      }
      Storage.AdminEntry e = new Storage.AdminEntry(System.currentTimeMillis(), by, action, target, amount, detail, p.tokens().serverName());
      p.tokens().adminLog(e);
   }

   /** A setting changed through a menu: logged only when an admin is behind it. */
   public static void setting(String file, String path, String value) {
      String who = ACTOR.get();
      if (who != null) {
         String v = value == null ? "" : value;
         log(who, "setting", ("config.yml".equals(file) ? "" : file + ": ") + path, 0L, v.length() > 120 ? v.substring(0, 117) + "..." : v);
      }
   }
}
