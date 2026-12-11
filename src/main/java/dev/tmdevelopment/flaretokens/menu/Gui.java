package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.ItemSpec;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

public abstract class Gui implements InventoryHolder {
   protected final FlareTokens plugin;
   protected final Player viewer;
   private Inventory inventory;
   private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();

   protected Gui(FlareTokens plugin, Player viewer) {
      this.plugin = plugin;
      this.viewer = viewer;
   }

   protected abstract String title();

   protected abstract int rows();

   protected abstract void build();

   protected Lang lang() {
      return this.plugin.lang();
   }

   public void open() {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.closedMenu(this, this.viewer)) {
         return;
      }
      String t = Compat.menuTitle(Text.legacy(Placeholders.apply(this.title(), this.viewer)));
      this.inventory = Bukkit.createInventory(this, this.rows() * 9, t);
      this.actions.clear();
      org.bukkit.entity.Player tipBefore = dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(this.viewer);
      try {
         this.build();
      } finally {
         dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(tipBefore);
      }

      this.viewer.openInventory(this.inventory);
   }

   public void openLater() {
      Sched.next(this.viewer, () -> {
         if (this.viewer.isOnline()) {
            this.open();
         }
      });
   }

   public void refresh() {
      if (this.inventory != null) {
         this.inventory.clear();
         this.actions.clear();
         org.bukkit.entity.Player tipBefore = dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(this.viewer);
         try {
            this.build();
         } finally {
            dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(tipBefore);
         }
      }
   }

   protected void set(int slot, ItemStack item, Consumer<InventoryClickEvent> action) {
      if (slot >= 0 && slot < this.inventory.getSize()) {
         this.inventory.setItem(slot, item);
         if (action != null) {
            this.actions.put(slot, action);
         } else {
            this.actions.remove(slot);
         }
      }
   }

   protected void set(int slot, ItemStack item) {
      this.set(slot, item, null);
   }

   protected ItemStack button(String material, String path, String... pairs) {
      return symbol(this.item(material, this.lang().raw(path + ".name"), this.lang().lines(path + ".lore"), false, pairs), material, path);
   }

   /** The symbol of a settings item takes the place of the dot of its values, in the colour of its icon. */
   protected static ItemStack symbol(ItemStack item, String material, String path) {
      String sym = dev.tmdevelopment.flaretokens.util.TitleColors.symbol(path);
      org.bukkit.inventory.meta.ItemMeta meta = item == null ? null : item.getItemMeta();
      if (sym == null || meta == null) {
         return item;
      }

      String colored = dev.tmdevelopment.flaretokens.util.Text.item(dev.tmdevelopment.flaretokens.util.TitleColors.symbolColor(material, path) + sym);
      if (meta.hasLore()) {
         List<String> lore = new java.util.ArrayList<>(meta.getLore());
         for (int i = 0; i < lore.size(); i++) {
            String line = lore.get(i);
            int at = line.indexOf(" \u25aa ");
            if (at >= 0 && at < 20) {
               lore.set(i, line.substring(0, at) + " " + colored + " " + line.substring(at + 3));
            }
         }

         meta.setLore(lore);
      }

      dev.tmdevelopment.flaretokens.util.ItemTags.set(meta, SYMBOL, colored);
      item.setItemMeta(meta);
      return item;
   }

   @SuppressWarnings("deprecation")
   public static final String SYMBOL = "symbol";

   protected ItemStack item(String material, String name, List<String> lore, boolean glow, String... pairs) {
      ItemSpec spec = ItemSpec.simple(material, name, lore);
      if (glow) {
         spec.glow(true);
      }

      return spec.build(s -> Placeholders.apply(s, this.viewer, pairs));
   }

   protected void fill() {
      ItemStack glass = this.item("GRAY_STAINED_GLASS_PANE", " ", null, false);
      int rows = this.inventory.getSize() / 9;

      for (int i = 0; i < this.inventory.getSize(); i++) {
         int row = i / 9;
         int col = i % 9;
         boolean border = row == rows - 1 || col == 0 || col == 8;
         if (border && this.inventory.getItem(i) == null) {
            this.inventory.setItem(i, glass.clone());
         }
      }
   }

   /** Builds the menu without opening it, to read what it shows (the settings home lists what is in each section). */
   /** A material of newer versions, or the fallback on servers that don't have it (1.13 - 1.16). */
   protected static String mat(String preferred, String fallback) {
      return org.bukkit.Material.matchMaterial(preferred) != null ? preferred : fallback;
   }

   protected Inventory preview() {
      this.inventory = Bukkit.createInventory(null, this.rows() * 9, "preview");
      this.actions.clear();
      this.build();
      return this.inventory;
   }

   protected Inventory inventory() {
      return this.inventory;
   }

   public void handleClick(InventoryClickEvent e) {
      e.setCancelled(true);
      int raw = e.getRawSlot();
      if (raw >= 0 && raw < this.inventory.getSize()) {
         Consumer<InventoryClickEvent> a = this.actions.get(raw);
         if (a != null && MenuSession.isBuyClick(e.getClick() == null ? "LEFT" : e.getClick().name())) {
            if (this.clickSound(raw)) {
               Actions.sound(this.viewer, "sounds.click");
            }

            if (this.viewer != null && (this.viewer.hasPermission("flaretokens.admin") || this.viewer.isOp())) {
               if (dev.tmdevelopment.flaretokens.feature.Showcase.in(this.viewer)) {
                  a.accept(e);
               } else {
                  dev.tmdevelopment.flaretokens.data.AdminLog.as(this.viewer.getName(), () -> a.accept(e));
               }
            } else {
               a.accept(e);
            }
         }
      }
   }

   /** false for a slot whose click must stay silent (the sound list plays its own sound). */
   protected boolean clickSound(int slot) {
      return true;
   }

   public void handleDrag(InventoryDragEvent e) {
      e.setCancelled(true);
   }

   public void handleClose(InventoryCloseEvent e) {
   }

   public Inventory getInventory() {
      return this.inventory;
   }
}
