package dev.tmdevelopment.flaretokens.feature;

import java.util.Arrays;
import org.bukkit.Chunk;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

final class ChunkMarks {
   private static final int MAX = 16384;
   private final NamespacedKey key;
   private final NamespacedKey full;

   ChunkMarks(Plugin plugin) {
      this.key = new NamespacedKey(plugin, "placed");
      this.full = new NamespacedKey(plugin, "placed-full");
   }

   private static int pack(Block b) {
      return b.getX() & 15 | (b.getZ() & 15) << 4 | b.getY() + 2048 << 8;
   }

   private int[] get(Chunk c) {
      int[] v = (int[])c.getPersistentDataContainer().get(this.key, PersistentDataType.INTEGER_ARRAY);
      return v == null ? new int[0] : v;
   }

   boolean has(Block b) {
      if (b.getChunk().getPersistentDataContainer().has(this.full, PersistentDataType.BYTE)) {
         return true;
      } else {
         int p = pack(b);

         for (int v : this.get(b.getChunk())) {
            if (v == p) {
               return true;
            }
         }

         return false;
      }
   }

   void add(Block b) {
      int p = pack(b);
      int[] old = this.get(b.getChunk());

      for (int v : old) {
         if (v == p) {
            return;
         }
      }

      if (old.length >= 16384) {
         b.getChunk().getPersistentDataContainer().set(this.full, PersistentDataType.BYTE, (byte)1);
      } else {
         int[] now = Arrays.copyOf(old, old.length + 1);
         now[old.length] = p;
         b.getChunk().getPersistentDataContainer().set(this.key, PersistentDataType.INTEGER_ARRAY, now);
      }
   }

   void remove(Block b) {
      int p = pack(b);
      int[] old = this.get(b.getChunk());
      int n = 0;
      int[] now = new int[old.length];

      for (int v : old) {
         if (v != p) {
            now[n++] = v;
         }
      }

      if (n != old.length) {
         PersistentDataContainer pdc = b.getChunk().getPersistentDataContainer();
         if (n == 0) {
            pdc.remove(this.key);
         } else {
            pdc.set(this.key, PersistentDataType.INTEGER_ARRAY, Arrays.copyOf(now, n));
         }
      }
   }
}
