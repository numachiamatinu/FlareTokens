package dev.tmdevelopment.flaretokens.feature;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

final class EntityMarks {
   private EntityMarks() {
   }

   static void mark(Plugin plugin, Entity e) {
      e.getPersistentDataContainer().set(new NamespacedKey(plugin, "no-drop"), PersistentDataType.BYTE, (byte)1);
   }

   static boolean has(Plugin plugin, Entity e) {
      return e.getPersistentDataContainer().has(new NamespacedKey(plugin, "no-drop"), PersistentDataType.BYTE);
   }
}
