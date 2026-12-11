package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flarecore.api.FlareCoreApi;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

final class CoreBridge implements SkinBridge {
   private final FlareCoreApi api = (FlareCoreApi)Bukkit.getServicesManager().load(FlareCoreApi.class);

   CoreBridge() {
      if (this.api == null) {
         throw new IllegalStateException("FlareCore is enabled but its service is not registered");
      }
   }

   @Override
   public int apiVersion() {
      return this.api.apiVersion();
   }

   @Override
   public int skinFormat() {
      return this.api.skinFormat();
   }

   @Override
   public void register(Plugin plugin) {
      this.api.registerSkins(plugin);
   }

   @Override
   public void unregister(Plugin plugin) {
      this.api.unregisterSkins(plugin);
   }

   @Override
   public boolean sees(Player player) {
      return this.api.seesSkins(player);
   }

   @Override
   public boolean ownFont() {
      return this.api.ownFont();
   }

   @Override
   public Inventory create(InventoryHolder holder, int size, String glyph, String legacyTitle) {
      return this.api.createMenu(holder, size, glyph, legacyTitle);
   }

   @Override
   public String legacyTitle(String glyph, String legacyTitle) {
      return this.api.legacyTitle(glyph, legacyTitle);
   }

   // FlareCore 1.1 (skin format 2); an older one has no such methods: the caller asks for format 2 first
   @Override
   public String windowTitle(String window, String glyph, String title) {
      return this.api.skinFormat() >= 2 ? this.api.windowTitle(window, glyph, title) : this.api.legacyTitle(glyph, title);
   }

   @Override
   public Inventory createWindow(InventoryHolder holder, String window, String glyph, String title) {
      return this.api.skinFormat() >= 2 ? this.api.createWindow(holder, window, glyph, title) : null;
   }

   @Override
   public String packState(Player player) {
      return this.api.packState(player).name();
   }

   @Override
   public String delivery() {
      return this.api.delivery();
   }

   @Override
   public String packProblem() {
      return this.api.packProblem();
   }

   @Override
   public java.io.File packFolder(Plugin plugin) {
      return this.api.apiVersion() >= 3 ? this.api.packFolder(plugin) : null;
   }

   @Override
   public void rebuildPack() {
      if (this.api.apiVersion() >= 3) {
         this.api.rebuildPack();
      }
   }

   @Override
   public void setupPack(java.util.function.Consumer<String> report) {
      if (this.api.apiVersion() >= 3) {
         this.api.setupPack(report);
      }
   }

   @Override
   public String previewPack(Player player, Plugin plugin, java.util.Map<String, byte[]> files) {
      return this.api.apiVersion() >= 3 ? this.api.previewPack(player, plugin, files) : "@core-too-old";
   }

   @Override
   public void endPreview(Player player) {
      if (this.api.apiVersion() >= 3) {
         this.api.endPreview(player);
      }
   }

   @Override
   public String packMode() {
      return this.api.apiVersion() >= 3 ? this.api.packMode() : this.api.delivery();
   }
}
