package dev.tmdevelopment.flaretokens.feature;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

final class ChequeData {
   private ChequeData() {
   }

   static void write(Plugin plugin, ItemMeta meta, long amount) {
      PersistentDataContainer pdc = meta.getPersistentDataContainer();
      if (amount <= 2147483647L) {
         pdc.set(new NamespacedKey(plugin, "token-cheque"), PersistentDataType.INTEGER, (int)amount);
      } else {
         pdc.set(new NamespacedKey(plugin, "token-cheque-long"), PersistentDataType.LONG, amount);
      }
   }

   static void sign(Plugin plugin, ItemMeta meta, String id, String sig) {
      PersistentDataContainer pdc = meta.getPersistentDataContainer();
      pdc.set(new NamespacedKey(plugin, "cheque-id"), PersistentDataType.STRING, id);
      pdc.set(new NamespacedKey(plugin, "cheque-sig"), PersistentDataType.STRING, sig);
   }

   static String[] signature(Plugin plugin, ItemMeta meta) {
      PersistentDataContainer pdc = meta.getPersistentDataContainer();
      String id = (String)pdc.get(new NamespacedKey(plugin, "cheque-id"), PersistentDataType.STRING);
      String sig = (String)pdc.get(new NamespacedKey(plugin, "cheque-sig"), PersistentDataType.STRING);
      return id != null && sig != null ? new String[]{id, sig} : null;
   }

   static long read(Plugin plugin, ItemMeta meta) {
      PersistentDataContainer pdc = meta.getPersistentDataContainer();
      NamespacedKey small = new NamespacedKey(plugin, "token-cheque");
      if (pdc.has(small, PersistentDataType.INTEGER)) {
         Integer v = (Integer)pdc.get(small, PersistentDataType.INTEGER);
         return v == null ? 0L : v.intValue();
      } else {
         NamespacedKey big = new NamespacedKey(plugin, "token-cheque-long");
         if (pdc.has(big, PersistentDataType.LONG)) {
            Long v = (Long)pdc.get(big, PersistentDataType.LONG);
            return v == null ? 0L : v;
         } else {
            return 0L;
         }
      }
   }
}
