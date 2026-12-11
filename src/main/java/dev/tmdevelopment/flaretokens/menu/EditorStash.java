package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * Keeps the inventory of a player who edits a menu in game: the 36 slots (and the cursor) go to a file,
 * the editor puts its tools there, and everything comes back when the editor closes, the player quits or
 * dies, the plugin stops, or (after a crash) the next time the player joins.
 */
public final class EditorStash implements Listener {
   static final int CURSOR = 36;
   private final FlareTokens plugin;
   private final File dir;
   private final Map<UUID, ItemStack[]> held = new ConcurrentHashMap<>();
   private final Map<UUID, EditorSession> previewing = new ConcurrentHashMap<>();

   public EditorStash(FlareTokens plugin) {
      this.plugin = plugin;
      this.dir = new File(plugin.getDataFolder(), "editor-inventories");
   }

   public boolean enabled() {
      return this.plugin.getConfig().getBoolean("editor.toolbar", true);
   }

   private File file(UUID id) {
      return new File(this.dir, id + ".yml");
   }

   /** The items kept for this player (36 slots + cursor), or null. */
   ItemStack[] stashed(Player p) {
      return this.held.get(p.getUniqueId());
   }

   boolean holds(Player p) {
      return this.held.containsKey(p.getUniqueId());
   }

   /** Keeps the inventory in a file, then empties it. false = nothing was touched. */
   boolean stash(Player p) {
      UUID id = p.getUniqueId();
      if (this.held.containsKey(id)) {
         return true;
      }

      if (this.file(id).exists()) {
         // a file left from before (a crash): it is settled first, so nothing is written over it
         this.recover(p);
         if (this.file(id).exists()) {
            return false;
         }
      }

      PlayerInventory inv = p.getInventory();
      ItemStack[] items = new ItemStack[CURSOR + 1];
      int count = 0;

      for (int i = 0; i < CURSOR; i++) {
         ItemStack it = inv.getItem(i);
         if (!empty(it) && !isTool(it)) {
            items[i] = it.clone();
            count++;
         }
      }

      ItemStack cursor = p.getItemOnCursor();
      if (!empty(cursor) && !isTool(cursor)) {
         items[CURSOR] = cursor.clone();
         count++;
      }

      File f = this.file(id);
      File tmp = new File(this.dir, id + ".tmp");

      try {
         if (!this.dir.isDirectory() && !this.dir.mkdirs()) {
            throw new IllegalStateException("cannot create " + this.dir);
         }

         YamlConfiguration y = new YamlConfiguration();
         y.set("player", p.getName());
         y.set("time", System.currentTimeMillis());
         y.set("count", count);

         for (int i = 0; i <= CURSOR; i++) {
            if (items[i] != null) {
               y.set("slots." + i, items[i]);
            }
         }

         y.save(tmp);

         try {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (Exception var11) {
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
         }

         ItemStack[] back = read(f);
         if (back == null || countOf(back) != count) {
            throw new IllegalStateException("the file does not read back the same");
         }
      } catch (Throwable var12) {
         tmp.delete();
         f.delete();
         this.plugin.getLogger().warning("Menu editor: could not keep the inventory of " + p.getName() + " (" + var12.getMessage() + "), the editor opens without tools.");
         return false;
      }

      this.held.put(id, items);

      for (int i = 0; i < CURSOR; i++) {
         inv.setItem(i, null);
      }

      p.setItemOnCursor(null);
      return true;
   }

   /** Gives back what stash() took and removes every tool. Safe to call at any time. */
   void restore(Player p) {
      UUID id = p.getUniqueId();
      File f = this.file(id);
      ItemStack[] items = this.held.remove(id);
      if (items == null && f.exists()) {
         items = read(f);
         if (items == null) {
            this.plugin.getLogger().severe("Menu editor: " + f.getPath() + " cannot be read; it is kept, nothing is lost. Give the items back by hand.");
            sweep(p);
            return;
         }
      }

      sweep(p);
      if (items != null) {
         PlayerInventory inv = p.getInventory();
         List<ItemStack> extra = new ArrayList<>();

         for (int i = 0; i < CURSOR; i++) {
            if (items[i] != null) {
               if (empty(inv.getItem(i))) {
                  inv.setItem(i, items[i]);
               } else {
                  extra.add(items[i]);
               }
            }
         }

         if (items[CURSOR] != null) {
            extra.add(items[CURSOR]);
         }

         for (ItemStack it : extra) {
            for (ItemStack left : inv.addItem(new ItemStack[]{it}).values()) {
               p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
         }

         try {
            p.updateInventory();
         } catch (Throwable var9) {
         }
      }

      if (items != null) {
         saveData(p);
      }

      if (f.exists() && !f.delete()) {
         this.plugin.getLogger().warning("Menu editor: could not delete " + f.getPath() + " (the items are already back: delete it by hand).");
      }
   }

   /**
    * Writes the player's file of the server now. With the tools in it, a crash leaves a file that says "editing":
    * the next join gives the kept items back. With the items back in it, the kept file can go.
    */
   static void saveData(Player p) {
      try {
         p.saveData();
      } catch (Throwable var2) {
      }
   }

   /** After a crash or a reload: the kept items come back only if the player's own data still has the tools. */
   private void recover(Player p) {
      File f = this.file(p.getUniqueId());
      if (!f.exists()) {
         sweep(p);
         return;
      }

      if (hasTools(p)) {
         this.restore(p);
         this.plugin.lang().send(p, "editor.inventory-back");
      } else {
         // the items were already back when the server stopped (or the tools never reached the player's data)
         sweep(p);
         if (!f.delete()) {
            this.plugin.getLogger().warning("Menu editor: could not delete " + f.getPath());
         }
      }
   }

   static boolean hasTools(Player p) {
      PlayerInventory inv = p.getInventory();

      for (int i = 0; i < inv.getSize(); i++) {
         if (isTool(inv.getItem(i))) {
            return true;
         }
      }

      return isTool(p.getItemOnCursor());
   }

   /** Removes every editor tool the player still has, wherever it is. */
   static void sweep(Player p) {
      PlayerInventory inv = p.getInventory();

      for (int i = 0; i < inv.getSize(); i++) {
         if (isTool(inv.getItem(i))) {
            inv.setItem(i, null);
         }
      }

      if (isTool(p.getItemOnCursor())) {
         p.setItemOnCursor(null);
      }
   }

   static boolean isTool(ItemStack it) {
      return EditorSession.toolOf(it) != null;
   }

   private static boolean empty(ItemStack it) {
      return it == null || it.getType().name().endsWith("AIR") || it.getAmount() <= 0;
   }

   private static int countOf(ItemStack[] items) {
      int n = 0;

      for (ItemStack it : items) {
         if (it != null) {
            n++;
         }
      }

      return n;
   }

   private static ItemStack[] read(File f) {
      try {
         YamlConfiguration y = new YamlConfiguration();
         y.load(f);
         ItemStack[] items = new ItemStack[CURSOR + 1];

         for (int i = 0; i <= CURSOR; i++) {
            Object o = y.get("slots." + i);
            if (o instanceof ItemStack) {
               items[i] = (ItemStack)o;
            } else if (o != null) {
               return null;
            }
         }

         if (y.isSet("count") && countOf(items) != y.getInt("count")) {
            return null;
         }

         return items;
      } catch (Throwable var4) {
         return null;
      }
   }

   void preview(Player p, EditorSession s) {
      this.previewing.put(p.getUniqueId(), s);
   }

   void stopPreview(Player p) {
      this.previewing.remove(p.getUniqueId());
   }

   /** Called when a menu closes: after a preview, the editor opens again. */
   void menuClosed(Player p) {
      if (this.previewing.containsKey(p.getUniqueId())) {
         Sched.later(p, 2L, () -> {
            if (p.isOnline()) {
               InventoryHolder h = Compat.topHolder(p);
               if (!(h instanceof MenuSession) && !(h instanceof Gui) && !(h instanceof EditorSession)) {
                  EditorSession s = this.previewing.remove(p.getUniqueId());
                  if (s != null) {
                     s.openLater();
                  }
               }
            }
         });
      }
   }

   /** After a reload: players who were editing get their items back. */
   public void start() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         if (this.file(p.getUniqueId()).exists()) {
            Sched.next(p, () -> {
               if (p.isOnline() && !this.held.containsKey(p.getUniqueId())) {
                  this.recover(p);
               }
            });
         }
      }
   }

   /** The plugin stops: items go back now when it is safe, otherwise the file gives them back at the next join. */
   public void shutdown() {
      Iterator<UUID> it = this.held.keySet().iterator();

      while (it.hasNext()) {
         UUID id = it.next();
         Player p = Bukkit.getPlayer(id);
         if (p != null && p.isOnline() && (!Sched.FOLIA || Sched.owns(p))) {
            try {
               this.restore(p);
            } catch (Throwable var5) {
               this.plugin.getLogger().warning("Menu editor: items of " + p.getName() + " stay in " + this.file(id).getPath() + " (" + var5 + ")");
            }
         }
      }

      this.held.clear();
      this.previewing.clear();
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      // a crash while editing: a second, so plugins that load inventories finish first
      Sched.later(p, 20L, () -> {
         if (p.isOnline() && !this.held.containsKey(p.getUniqueId()) && !(Compat.topHolder(p) instanceof EditorSession)) {
            this.recover(p);
         }
      });
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onQuit(PlayerQuitEvent e) {
      this.previewing.remove(e.getPlayer().getUniqueId());
      if (this.held.containsKey(e.getPlayer().getUniqueId())) {
         this.restore(e.getPlayer());
      }
   }

   @EventHandler(
      priority = EventPriority.HIGHEST
   )
   public void onDeath(PlayerDeathEvent e) {
      Player p = e.getEntity();
      e.getDrops().removeIf(EditorStash::isTool);
      ItemStack[] items = this.held.get(p.getUniqueId());
      if (items != null) {
         if (keepsInventory(e)) {
            Sched.next(p, () -> this.restore(p));
         } else {
            for (ItemStack it : items) {
               if (it != null) {
                  e.getDrops().add(it);
               }
            }

            this.held.remove(p.getUniqueId());
            File f = this.file(p.getUniqueId());
            if (f.exists()) {
               f.delete();
            }
         }
      }
   }

   private static boolean keepsInventory(PlayerDeathEvent e) {
      try {
         return e.getKeepInventory();
      } catch (Throwable var2) {
         return false;
      }
   }

   @EventHandler(
      priority = EventPriority.LOWEST
   )
   public void onDrop(PlayerDropItemEvent e) {
      if (isTool(e.getItemDrop().getItemStack())) {
         e.getItemDrop().remove();
      }
   }
}
