package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A yes / no chest menu about one thing: the thing in the middle, three green panes to confirm on the left, three red
 * ones to go back on the right. Closing it is the same as no: nothing happens.
 */
final class ConfirmMenu extends Gui {
   private final String titlePath;
   private final ItemStack thing;
   private final String[] pairs;
   private final Runnable yes;
   private final Runnable no;

   ConfirmMenu(FlareTokens plugin, Player viewer, String titlePath, ItemStack thing, String[] pairs, Runnable yes, Runnable no) {
      super(plugin, viewer);
      this.titlePath = titlePath;
      this.thing = thing;
      this.pairs = pairs;
      this.yes = yes;
      this.no = no;
   }

   @Override
   protected String title() {
      return dev.tmdevelopment.flaretokens.util.Placeholders.apply(this.lang().raw(this.titlePath + ".title"), this.viewer, this.pairs);
   }

   @Override
   protected int rows() {
      return 3;
   }

   @Override
   protected void build() {
      ItemStack yesItem = this.item("LIME_STAINED_GLASS_PANE", this.lang().raw(this.titlePath + ".confirm.name"), this.lang().lines(this.titlePath + ".confirm.lore"), false, this.pairs);
      ItemStack noItem = this.item("RED_STAINED_GLASS_PANE", this.lang().raw(this.titlePath + ".cancel.name"), this.lang().lines(this.titlePath + ".cancel.lore"), false, this.pairs);
      for (int s = 10; s <= 12; s++) {
         this.set(s, yesItem.clone(), e -> {
            dev.tmdevelopment.flaretokens.util.Sched.next(this.viewer, () -> this.viewer.closeInventory());
            if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(this.viewer)) {
               this.no.run();
               return;
            }
            this.yes.run();
         });
      }

      for (int s = 14; s <= 16; s++) {
         this.set(s, noItem.clone(), e -> {
            if (this.no != null) {
               this.no.run();
            } else {
               dev.tmdevelopment.flaretokens.util.Sched.next(this.viewer, () -> this.viewer.closeInventory());
            }
         });
      }

      if (this.thing != null) {
         this.set(13, this.thing);
      }

      ItemStack glass = this.item("GRAY_STAINED_GLASS_PANE", " ", (List<String>) null, false);
      for (int s = 0; s < 27; s++) {
         if (this.inventory().getItem(s) == null) {
            this.set(s, glass.clone());
         }
      }
   }
}
