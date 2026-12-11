package dev.tmdevelopment.flaretokens.feature;

import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;

final class CropAge {
   private CropAge() {
   }

   static Boolean ripe(Block b) {
      BlockData d = b.getBlockData();
      if (!(d instanceof Ageable)) {
         return null;
      } else {
         Ageable a = (Ageable)d;
         return a.getAge() >= a.getMaximumAge();
      }
   }
}
