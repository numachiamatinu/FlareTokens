package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

public final class SkinGate implements Listener {
   private static final int NEEDS_API = 2;
   private static final String CORE = "FlareCore";
   private static FlareTokens plugin;
   private static volatile SkinBridge bridge;
   private static volatile boolean enabled;
   private static volatile SkinGate.Core core = SkinGate.Core.MISSING;

   private SkinGate() {
   }

   public static void init(FlareTokens p) {
      plugin = p;
      Bukkit.getPluginManager().registerEvents(new SkinGate(), p);
   }

   public static void configure() {
      boolean was = enabled;
      enabled = plugin.getConfig().getBoolean("menu-skins.enabled", false);
      int skinned = 0;

      for (MenuDef d : plugin.menus().shops()) {
         if (d.skinGlyph != null) {
            skinned++;
         }
      }

      warnSharedPictures();
      if (!enabled) {
         SkinBridge b = bridge;
         bridge = null;
         if (b != null && was) {
            try {
               b.unregister(plugin);
            } catch (Throwable var4) {
            }
         }

         if (skinned > 0) {
            plugin.getLogger()
               .info(
                  skinned
                     + " menu"
                     + (skinned == 1 ? " has" : "s have")
                     + " a skin, but menu-skins.enabled is false in config.yml: players get the plain menus."
               );
         }
      } else {
         connect(true);
      }
   }

   private static void warnSharedPictures() {
      Map<String, List<String>> by = new TreeMap<>();

      for (MenuDef d : plugin.menus().shops()) {
         if (d.skinGlyph != null) {
            by.computeIfAbsent(d.skinGlyph, k -> new ArrayList<>()).add(d.id);
         }
      }

      for (Entry<String, List<String>> e : by.entrySet()) {
         if (e.getValue().size() > 1) {
            plugin.getLogger()
               .warning(
                  "Menus "
                     + e.getValue()
                     + " use the same skin picture (U+"
                     + Integer.toHexString(e.getKey().charAt(0)).toUpperCase(Locale.ROOT)
                     + "), so they show the same drawing. Open them in the web editor (/tokens web): it gives each one its own picture, then download the pack again."
               );
         }
      }
   }

   private static void connect(boolean warn) {
      bridge = null;
      if (enabled) {
         Plugin core = Bukkit.getPluginManager().getPlugin("FlareCore");
         SkinGate.core = core == null ? SkinGate.Core.MISSING : (!core.isEnabled() ? SkinGate.Core.DISABLED : SkinGate.Core.ERROR);
         if (core != null && core.isEnabled()) {
            try {
               SkinBridge b = (SkinBridge)Class.forName("dev.tmdevelopment.flaretokens.menu.CoreBridge").getDeclaredConstructor().newInstance();
               if (b.apiVersion() < 2) {
                  SkinGate.core = SkinGate.Core.TOO_OLD;
                  if (warn) {
                     plugin.getLogger()
                        .warning(
                           "FlareCore "
                              + core.getDescription().getVersion()
                              + " is too old for the menu skins of this version: update FlareCore.jar. Players get the plain menus."
                        );
                  }

                  return;
               }

               b.register(plugin);
               bridge = b;
               SkinGate.core = SkinGate.Core.READY;
               if (warn) {
                  int known = b.skinFormat();
                  List<String> newer = new ArrayList<>();

                  for (MenuDef d : plugin.menus().shops()) {
                     if (d.skinGlyph != null && d.skinFormat > known) {
                        newer.add(d.id);
                     }
                  }

                  if (!newer.isEmpty()) {
                     plugin.getLogger()
                        .warning(
                           "Menus "
                              + newer
                              + " have a skin made for a newer FlareCore (format above "
                              + known
                              + "): update FlareCore.jar. Until then they show as plain menus."
                        );
                  }
               }
            } catch (Throwable var7) {
               if (warn) {
                  plugin.getLogger().warning("Could not use FlareCore for the menu skins (" + var7 + "). Players get the plain menus.");
               }
            }
         } else {
            if (warn) {
               plugin.getLogger()
                  .warning(
                     "menu-skins.enabled is true, but FlareCore is not "
                        + (core == null ? "installed" : "enabled")
                        + ". Drawn menus need FlareCore.jar in the plugins folder; until then players get the plain menus."
                  );
            }
         }
      }
   }

   /**
    * FlareCore 1.2+ for the one pack (tooltip styles, pictures of the menus), also when the menu skins are off.
    * null when FlareCore is missing, off or older.
    */
   public static Object corePack() {
      return corePack0();
   }

   private static SkinBridge corePack0() {
      SkinBridge b = bridge;
      if (b != null) {
         try {
            return b.apiVersion() >= 3 ? b : null;
         } catch (Throwable e) {
            return null;
         }
      }

      Plugin core = Bukkit.getPluginManager().getPlugin(CORE);
      if (core == null || !core.isEnabled()) {
         return null;
      }

      try {
         SkinBridge any = (SkinBridge) Class.forName("dev.tmdevelopment.flaretokens.menu.CoreBridge").getDeclaredConstructor().newInstance();
         return any.apiVersion() >= 3 ? any : null;
      } catch (Throwable e) {
         return null;
      }
   }

   /** The folder of FlareTokens in the pack of FlareCore, or null. */
   public static java.io.File packFolder() {
      SkinBridge b = corePack0();
      try {
         return b == null ? null : b.packFolder(plugin);
      } catch (Throwable e) {
         return null;
      }
   }

   public static void rebuildPack() {
      SkinBridge b = corePack0();
      try {
         if (b != null) {
            b.rebuildPack();
         }
      } catch (Throwable ignored) {
      }
   }

   /** The "set up automatically" button; false when FlareCore cannot do it (missing or older). */
   public static boolean setupPack(java.util.function.Consumer<String> report) {
      SkinBridge b = corePack0();
      try {
         if (b == null) {
            return false;
         }

         b.setupPack(report);
         return true;
      } catch (Throwable e) {
         return false;
      }
   }

   /** Try before apply: the new pictures for this player only. null = sent, else why not. Off the main thread. */
   public static String previewPack(Player p, java.util.Map<String, byte[]> files) {
      SkinBridge b = corePack0();
      try {
         return b == null ? "@core-needed" : b.previewPack(p, plugin, files);
      } catch (Throwable e) {
         return String.valueOf(e.getMessage());
      }
   }

   public static void endPreview(Player p) {
      SkinBridge b = corePack0();
      try {
         if (b != null) {
            b.endPreview(p);
         }
      } catch (Throwable ignored) {
      }
   }

   public static String packMode() {
      SkinBridge b = corePack0();
      try {
         return b == null ? null : b.packMode();
      } catch (Throwable e) {
         return null;
      }
   }

   public static boolean active() {
      return bridge != null;
   }

   public static boolean enabled() {
      return enabled;
   }

   static int format() {
      SkinBridge b = bridge;

      try {
         return b == null ? 0 : b.skinFormat();
      } catch (Throwable var2) {
         return 0;
      }
   }

   static boolean sees(Player p) {
      SkinBridge b = bridge;
      if (b == null) {
         return false;
      } else {
         try {
            return b.sees(p);
         } catch (Throwable var3) {
            bridge = null;
            return false;
         }
      }
   }

   static boolean ownFont() {
      SkinBridge b = bridge;

      try {
         return b != null && b.ownFont();
      } catch (Throwable var2) {
         return false;
      }
   }

   static Inventory create(InventoryHolder holder, int size, String glyph, String legacyTitle) {
      SkinBridge b = bridge;
      if (b == null) {
         return null;
      } else {
         try {
            return b.create(holder, size, glyph, legacyTitle);
         } catch (Throwable var6) {
            return null;
         }
      }
   }

   static Inventory createWindow(InventoryHolder holder, String window, String glyph, String legacyTitle) {
      SkinBridge b = bridge;

      try {
         return b == null ? null : b.createWindow(holder, window, glyph, legacyTitle);
      } catch (Throwable var6) {
         return null;
      }
   }

   static String windowTitle(String window, String glyph, String legacyTitle) {
      SkinBridge b = bridge;

      try {
         return b == null ? legacyTitle : b.windowTitle(window, glyph, legacyTitle);
      } catch (Throwable var5) {
         return legacyTitle;
      }
   }

   static String legacyTitle(String glyph, String legacyTitle) {
      SkinBridge b = bridge;

      try {
         return b == null ? legacyTitle : b.legacyTitle(glyph, legacyTitle);
      } catch (Throwable var4) {
         return legacyTitle;
      }
   }

   public static SkinGate.Core core() {
      Plugin p = Bukkit.getPluginManager().getPlugin("FlareCore");
      if (p == null) {
         return SkinGate.Core.MISSING;
      } else if (!p.isEnabled()) {
         return SkinGate.Core.DISABLED;
      } else if (bridge != null) {
         return SkinGate.Core.READY;
      } else {
         return enabled ? core : SkinGate.Core.READY;
      }
   }

   public static String coreVersion() {
      Plugin p = Bukkit.getPluginManager().getPlugin("FlareCore");
      return p == null ? "" : p.getDescription().getVersion();
   }

   public static String delivery() {
      SkinBridge b = bridge;

      try {
         return b == null ? null : b.delivery();
      } catch (Throwable var2) {
         return null;
      }
   }

   public static String packProblem() {
      SkinBridge b = bridge;

      try {
         return b == null ? null : b.packProblem();
      } catch (Throwable var2) {
         return null;
      }
   }

   public static int skinnedMenus() {
      int n = 0;

      for (MenuDef d : plugin.menus().shops()) {
         if (d.skinGlyph != null) {
            n++;
         }
      }

      return n;
   }

   public static String packState(Player p) {
      SkinBridge b = bridge;

      try {
         return b == null ? null : b.packState(p);
      } catch (Throwable var3) {
         return null;
      }
   }

   @EventHandler
   public void onDisable(PluginDisableEvent e) {
      if ("FlareCore".equals(e.getPlugin().getName())) {
         if (bridge != null) {
            plugin.getLogger().info("FlareCore was disabled: players get the plain menus.");
         }

         bridge = null;
      }
   }

   @EventHandler
   public void onEnable(PluginEnableEvent e) {
      if ("FlareCore".equals(e.getPlugin().getName()) && enabled) {
         connect(true);
         if (bridge != null) {
            plugin.getLogger().info("FlareCore is back: menu skins are on again.");
         }
      }
   }

   public static enum Core {
      MISSING,
      DISABLED,
      TOO_OLD,
      ERROR,
      READY;
   }
}
