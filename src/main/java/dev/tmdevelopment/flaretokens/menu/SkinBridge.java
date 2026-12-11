package dev.tmdevelopment.flaretokens.menu;

import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

interface SkinBridge {
   int apiVersion();

   int skinFormat();

   void register(Plugin var1);

   void unregister(Plugin var1);

   boolean sees(Player var1);

   boolean ownFont();

   Inventory create(InventoryHolder var1, int var2, String var3, String var4);

   String legacyTitle(String var1, String var2);

   // skin format 2 (FlareCore 1.1): drawn menus in the other windows
   default String windowTitle(String window, String glyph, String title) {
      return this.legacyTitle(glyph, title);
   }

   default Inventory createWindow(InventoryHolder holder, String window, String glyph, String title) {
      return null;
   }

   String packState(Player var1);

   String delivery();

   String packProblem();

   // FlareCore 1.2 (API 3): the one pack built and given by FlareCore
   default java.io.File packFolder(Plugin plugin) {
      return null;
   }

   default void rebuildPack() {
   }

   default void setupPack(java.util.function.Consumer<String> report) {
   }

   default String packMode() {
      return this.delivery();
   }

   default String previewPack(Player player, Plugin plugin, java.util.Map<String, byte[]> files) {
      return "@core-too-old";
   }

   default void endPreview(Player player) {
   }
}
