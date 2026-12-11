package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.ItemSpec;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import dev.tmdevelopment.flaretokens.util.Ver;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

public final class EditorSession implements InventoryHolder {
   static final String MARK = "⚙ ft:";
   private final FlareTokens plugin;
   final Player viewer;
   MenuDef def;
   private Inventory inventory;
   private final Set<String> rendered = new HashSet<>();
   private final Map<Integer, Set<Integer>> hiddenDeco = new HashMap<>();
   private final Map<String, Set<Integer>> shadowed = new HashMap<>();
   private int pickedFrom = -1;
   private boolean reopening;
   private boolean greeted;
   private boolean quiet;
   boolean tools;
   private String tool = "move";
   private String tab = "add";
   /** The slot of the menu picked with a right click (-1 = none): the panel below shows what can be done there. */
   private int sel = -1;
   /** What the panel shows for an empty slot: "add" (buttons), "items" (own items) or "parts" (parts of a built-in menu). */
   private String view = "add";
   /** Copy picked: the next click on a slot of the menu puts the copy there. */
   private boolean copying;
   private String color = "GRAY";
   private int itemsPage;
   private String copied;
   private Map<String, Object> copiedDeco;
   private final java.util.Deque<String> undo = new java.util.ArrayDeque<>();
   int page = 1;

   boolean paged() {
      return !this.def.builtin && this.def.pages > 1;
   }

   void turn(int by) {
      int n = Math.max(1, this.def.pages);
      this.page = ((this.page - 1 + by) % n + n) % n + 1;
   }

   public EditorSession(FlareTokens plugin, Player viewer, MenuDef def) {
      this.plugin = plugin;
      this.viewer = viewer;
      this.def = def;
   }

   public void open() {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(this.viewer)) {
         return;
      }
      if (this.def.broken) {
         this.plugin.lang().send(this.viewer, "editor.broken", "{menu}", this.def.id);
      } else {
         if (this.page > this.def.pages) {
            this.page = 1;
         }

         String title = Compat.menuTitle(
            Text.legacy(
               Placeholders.apply(this.plugin.lang().raw("gui.editor.title"), this.viewer, "{menu}", this.def.id)
                  + (
                     this.paged()
                        ? " "
                           + Text.legacy(
                              Placeholders.apply(
                                 this.plugin.lang().raw("gui.editor.page"),
                                 this.viewer,
                                 "{page}",
                                 String.valueOf(this.page),
                                 "{pages}",
                                 String.valueOf(this.def.pages)
                              )
                           )
                        : ""
                  )
            )
         );
         this.inventory = Bukkit.createInventory(this, Math.max(9, (this.def.size + 8) / 9 * 9), title);
         this.build();
         // the old window (other size or page) closes inside openInventory: that close has nothing to save
         this.reopening = true;
         try {
            this.viewer.openInventory(this.inventory);
         } finally {
            this.reopening = false;
         }
         boolean first = !this.greeted;
         this.greeted = true;
         EditorStash st = this.plugin.editorStash();
         this.tools = false;
         if (st.enabled()) {
            if (Compat.topHolder(this.viewer) == this) {
               if (st.stash(this.viewer)) {
                  st.stopPreview(this.viewer);
                  this.tools = true;
                  this.drawTools();
                  // the player's data now holds the tools: after a crash the kept items come back
                  EditorStash.saveData(this.viewer);
               } else if (first) {
                  this.plugin.lang().send(this.viewer, "editor.toolbar-failed");
               }
            } else if (st.holds(this.viewer)) {
               // another plugin stopped the editor from opening: the items go back at once
               st.restore(this.viewer);
            }
         }

         if (first) {
            this.plugin.lang().send(this.viewer, this.tools ? "editor.editing-tools" : "editor.editing", "{menu}", this.def.id);
         }
      }
   }

   public void openLater() {
      Sched.next(this.viewer, () -> {
         if (this.viewer.isOnline()) {
            MenuDef fresh = this.plugin.menus().def(this.def.id);
            if (fresh != null) {
               this.def = fresh;
            }

            this.open();
         }
      });
   }

   public Inventory getInventory() {
      return this.inventory;
   }

   private void build() {
      this.inventory.clear();
      this.rendered.clear();
      this.hiddenDeco.clear();
      this.shadowed.clear();
      Map<Integer, Integer> decoAt = new HashMap<>();

      for (MenuDef.Deco d : this.def.decorations) {
         String[] ex = this.samples(-1);
         ItemStack base = d.item != null ? d.item.clone() : d.spec.build(s -> Placeholders.apply(s, this.viewer, ex));
         if (base != null) {
            if (d.item == null && hasPlaceholder(d.spec)) {
               base = this.addLore(base, this.plugin.lang().lines("gui.editor.example"));
            }

            if (d.adminOnly) {
               base = this.addLore(base, this.plugin.lang().lines("gui.editor.admin-only-tag"));
            }

            if (!d.actions.isEmpty()) {
               base = this.addLore(base, this.plugin.lang().lines("gui.editor.actions-tag", "{actions}", String.join(", ", d.actions)));
            }

            ItemStack tagged = tag(base, "d:" + d.index);

            for (int slot : d.slots) {
               if (slot < this.inventory.getSize()) {
                  this.inventory.setItem(slot, tagged.clone());
                  decoAt.put(slot, d.index);
               }
            }
         }
      }

      for (Entry<Integer, List<MenuItem>> e : this.def.slots.entrySet()) {
         int slotx = e.getKey();
         if (slotx < this.inventory.getSize() && !e.getValue().isEmpty()) {
            List<MenuItem> here = new ArrayList<>();

            for (MenuItem c : e.getValue()) {
               if (!this.paged() || c.onPage(this.page)) {
                  here.add(c);
               }
            }

            if (!here.isEmpty()) {
               MenuItem item = here.get(0);
               this.rendered.add(item.key);

               for (int k = 1; k < here.size(); k++) {
                  this.shadowed.computeIfAbsent(here.get(k).key, x -> new HashSet<>()).add(slotx);
               }

               Integer under = decoAt.get(slotx);
               if (under != null) {
                  this.hiddenDeco.computeIfAbsent(under, x -> new HashSet<>()).add(slotx);
               }

               if (item.element && this.def.builtin && item.key.equals("entries")) {
                  int n = item.slots.indexOf(slotx) + 1;
                  ItemStack marker = ItemSpec.simple(
                        "LIGHT_BLUE_STAINED_GLASS_PANE",
                        this.plugin.lang().raw("gui.editor.list-slot.name"),
                        this.plugin.lang().lines("gui.editor.list-slot.lore")
                     )
                     .amount(Math.max(1, Math.min(64, n)))
                     .build(s -> Placeholders.apply(s, this.viewer, "{number}", String.valueOf(n)));
                  this.inventory.setItem(slotx, tag(marker, "l:" + item.key));
               } else if (item.element && this.def.builtin && this.def.id.equals("confirm") && item.key.equals("product")) {
                  ItemStack frame = ItemSpec.simple(
                        "ITEM_FRAME", this.plugin.lang().raw("gui.editor.product-slot.name"), this.plugin.lang().lines("gui.editor.product-slot.lore")
                     )
                     .build(x -> Placeholders.apply(x, this.viewer));
                  this.inventory.setItem(slotx, tag(frame, "i:" + item.key));
               } else {
                  String[] ex = this.samples(slotx);
                  ItemStack stack = item.exact != null && item.spec.materialUnset()
                     ? item.exact.clone()
                     : withSampleMaterial(item).spec.build(s -> Placeholders.apply(s, this.viewer, ex));
                  if (stack != null) {
                     List<String> extra = new ArrayList<>();
                     if (hasPlaceholder(item.spec)) {
                        extra.addAll(this.plugin.lang().lines("gui.editor.example"));
                     }

                     if (here.size() > 1) {
                        extra.addAll(this.plugin.lang().lines("gui.editor.more-tag", "{count}", String.valueOf(here.size() - 1)));
                     }

                     if (item.product != null) {
                        extra.addAll(this.plugin.lang().lines("gui.editor.product-tag", "{price}", Num.commas(item.product.price)));
                     }

                     if (item.adminOnly) {
                        extra.addAll(this.plugin.lang().lines("gui.editor.admin-only-tag"));
                     }

                     stack = this.addLore(stack, extra);
                     this.inventory.setItem(slotx, tag(stack, "i:" + item.key));
                  }
               }
            }
         }
      }

      this.markSelected();
   }

   private String[] samples(int slot) {
      long bal = this.plugin.tokens().balance(this.viewer.getUniqueId());
      return new String[]{
         "{menu}",
         this.def.id,
         "{slot}",
         String.valueOf(slot),
         "{product}",
         "&bDiamond",
         "{price}",
         "500",
         "{price_raw}",
         "500",
         "{original_price}",
         "625",
         "{sale}",
         "20",
         "{sale_ends}",
         "1h 30m",
         "{limit}",
         "1",
         "{bought}",
         "0",
         "{left}",
         "1",
         "{stock}",
         "10",
         "{stock_left}",
         "7",
         "{missing}",
         "250",
         "{position}",
         "1",
         "{name}",
         this.viewer.getName(),
         "{amount}",
         "12500",
         "{amount_commas}",
         "12,500",
         "{amount_formatted}",
         "12.5k",
         "{target}",
         this.viewer.getName(),
         "{target_tokens}",
         Num.commas(bal),
         "{page}",
         "1",
         "{action}",
         "Received",
         "{sign}",
         "+",
         "{balance}",
         "1,000",
         "{cause}",
         "shop items: diamonds",
         "{date}",
         new SimpleDateFormat("dd/MM/yyyy HH:mm").format(new Date()),
         "{server}",
         this.plugin.tokens().serverName(),
         "{material}",
         "PAPER"
      };
   }

   private static MenuItem withSampleMaterial(MenuItem item) {
      if (!item.spec.materialUnset() && !"{material}".equals(item.spec.material())) {
         return item;
      } else {
         MenuItem c = new MenuItem();
         c.key = item.key;
         c.spec = ItemSpec.simple("PAPER", item.spec.name(), item.spec.lore());
         return c;
      }
   }

   private static boolean hasPlaceholder(ItemSpec spec) {
      if (spec == null) {
         return false;
      } else if (spec.name() != null && spec.name().indexOf(123) >= 0) {
         return true;
      } else {
         for (String l : spec.lore()) {
            if (l.indexOf(123) >= 0) {
               return true;
            }
         }

         return false;
      }
   }

   private ItemStack addLore(ItemStack it, List<String> lines) {
      if (lines.isEmpty()) {
         return it;
      } else {
         ItemStack c = it.clone();
         ItemMeta m = c.getItemMeta();
         if (m == null) {
            return c;
         } else {
            List<String> lore = m.hasLore() && m.getLore() != null ? new ArrayList<>(m.getLore()) : new ArrayList<>();

            for (String l : lines) {
               lore.add(Text.item(Placeholders.apply(l, this.viewer)));
            }

            m.setLore(lore);
            c.setItemMeta(m);
            return c;
         }
      }
   }

   private static boolean isEmpty(ItemStack it) {
      return it == null || it.getType().name().endsWith("AIR");
   }

   static String hide(String text) {
      StringBuilder b = new StringBuilder();

      for (byte x : text.getBytes(StandardCharsets.UTF_8)) {
         String hex = String.format("%02x", x & 255);
         b.append('§').append(hex.charAt(0)).append('§').append(hex.charAt(1));
      }

      return b.toString();
   }

   static String unhide(String line) {
      if (line != null && !line.isEmpty() && line.length() % 4 == 0) {
         byte[] out = new byte[line.length() / 4];
         int i = 0;

         while (i < line.length()) {
            if (line.charAt(i) == 167 && line.charAt(i + 2) == 167) {
               int hi = Character.digit(line.charAt(i + 1), 16);
               int lo = Character.digit(line.charAt(i + 3), 16);
               if (hi >= 0 && lo >= 0) {
                  out[i / 4] = (byte)(hi * 16 + lo);
                  i += 4;
                  continue;
               }

               return null;
            }

            return null;
         }

         return new String(out, StandardCharsets.UTF_8);
      } else {
         return null;
      }
   }

   private static String markOf(String line) {
      String plain = unhide(line);
      if (plain == null || !plain.startsWith("⚙ ft:")) {
         plain = ChatColor.stripColor(line);
      }

      return plain != null && plain.startsWith("⚙ ft:") ? plain.substring("⚙ ft:".length()).trim() : null;
   }

   static ItemStack tag(ItemStack it, String id) {
      ItemStack c = it.clone();
      ItemMeta m = c.getItemMeta();
      if (m == null) {
         return c;
      } else if (Compat.setData(FlareTokens.get(), m, "editor", id)) {
         c.setItemMeta(m);
         return c;
      } else {
         List<String> lore = m.hasLore() && m.getLore() != null ? new ArrayList<>(m.getLore()) : new ArrayList<>();
         lore.add(hide("⚙ ft:" + id));
         m.setLore(lore);
         c.setItemMeta(m);
         return c;
      }
   }

   static String tagOf(ItemStack it) {
      if (it != null && it.hasItemMeta()) {
         ItemMeta m = it.getItemMeta();
         if (m == null) {
            return null;
         } else {
            String data = Compat.getData(FlareTokens.get(), m, "editor");
            if (data == null || !data.startsWith("i:") && !data.startsWith("d:") && !data.startsWith("l:")) {
               if (m.hasLore() && m.getLore() != null) {
                  for (String line : m.getLore()) {
                     String id = markOf(line);
                     if (id != null && (id.startsWith("i:") || id.startsWith("d:") || id.startsWith("l:"))) {
                        return id;
                     }
                  }

                  return null;
               } else {
                  return null;
               }
            } else {
               return data;
            }
         }
      } else {
         return null;
      }
   }

   static boolean isEditorItem(ItemStack it) {
      return tagOf(it) != null;
   }

   public void handleClick(InventoryClickEvent e) {
      if (this.tools) {
         this.toolClick(e);
      } else {
         this.classicClick(e);
      }
   }

   private void classicClick(InventoryClickEvent e) {
      InventoryAction action = e.getAction();
      if (action.name().startsWith("DROP")) {
         e.setCancelled(true);
      } else {
         int raw = e.getRawSlot();
         int size = this.inventory.getSize();
         if (raw >= 0 && raw < size && !e.isShiftClick()) {
            ItemStack here = e.getCurrentItem();
            if (here != null && !here.getType().name().endsWith("AIR")) {
               this.pickedFrom = raw;
            }
         }

         if (raw >= 0 && raw < size && e.isShiftClick()) {
            ItemStack current = e.getCurrentItem();
            boolean empty = current == null || current.getType().name().endsWith("AIR");
            if (e.isRightClick()) {
               e.setCancelled(true);
               if (empty) {
                  new PaletteMenu(this.plugin, this.viewer, this, raw).openLater();
               } else {
                  this.toggleAdminOnly(raw, current);
               }
            } else {
               if (e.isLeftClick() && !empty && !this.def.builtin) {
                  e.setCancelled(true);
                  String tag = tagOf(current);
                  if (tag != null && tag.startsWith("i:")) {
                     String key = tag.substring(2);
                     new ProductMenu(this.plugin, this.viewer, this, key).openLater();
                  } else {
                     ItemStack exact = clean(current);
                     this.plugin.chatInput().ask(this.viewer, "editor.ask-price", "", text -> {
                        long price = Num.parse(text);
                        if (price < 0L) {
                           this.plugin.lang().send(this.viewer, "general.invalid-amount", "{input}", text);
                        } else {
                           this.sell(raw, exact, price);
                        }

                        this.openLater();
                     }, this::openLater);
                  }
               }
            }
         }
      }
   }

   private void toggleAdminOnly(int slot, ItemStack current) {
      this.save();
      String tag = tagOf(current);
      Boolean now = null;
      if (tag != null && tag.startsWith("i:")) {
         ConfigurationSection s = this.section(tag.substring(2));
         if (s != null) {
            now = !s.getBoolean("admin-only", false);
            s.set("admin-only", now);
         }
      } else {
         List<Map<String, Object>> decos = this.decorations();

         for (Map<String, Object> d : decos) {
            if (decoSlots(d).contains(slot)) {
               now = !Boolean.TRUE.equals(d.get("admin-only"));
               d.put("admin-only", now);
               break;
            }
         }

         this.def.yaml.set("decorations", decos);
      }

      this.def = this.plugin.menus().save(this.def);
      if (now != null) {
         this.plugin.lang().send(this.viewer, now ? "editor.admin-only-on" : "editor.admin-only-off");
      }

      this.build();
   }

   public void handleClose(InventoryCloseEvent e) {
      // not an identity check on the inventory: 1.8 and 1.12 give the close event a new wrapper object,
      // so "e.getInventory() != this.inventory" was always true there and the editor never saved
      if (this.reopening) {
         // this editor opened again (other size or page): the old window has nothing left to save
         this.returnCursor();
         return;
      }

      this.returnCursor();
      this.save();
      Inventory inv = this.viewer.getInventory();

      for (int i = 0; i < inv.getSize(); i++) {
         if (isEditorItem(inv.getItem(i))) {
            inv.setItem(i, null);
         }
      }

      if (isEditorItem(this.viewer.getItemOnCursor())) {
         this.viewer.setItemOnCursor(null);
      }

      if (this.tools) {
         this.tools = false;
         this.plugin.editorStash().restore(this.viewer);
      }

      if (!this.quiet) {
         this.plugin.lang().send(this.viewer, "editor.saved", "{menu}", this.def.id);
      }

      this.quiet = false;
   }

   /** A menu item held on the cursor goes back where it was taken from (or the first free slot). */
   private void returnCursor() {
      ItemStack cursor = this.viewer.getItemOnCursor();
      if (isEditorItem(cursor) && this.inventory != null) {
         int slot = this.pickedFrom >= 0 && this.pickedFrom < this.inventory.getSize() && isEmpty(this.inventory.getItem(this.pickedFrom))
            ? this.pickedFrom
            : this.inventory.firstEmpty();
         if (slot >= 0) {
            this.inventory.setItem(slot, cursor);
            this.viewer.setItemOnCursor(null);
         }
      }
   }

   ConfigurationSection section(String key) {
      ConfigurationSection s = this.def.yaml.getConfigurationSection("items." + key);
      if (s == null) {
         s = this.def.yaml.getConfigurationSection("elements." + key);
      }

      return s;
   }

   List<Map<String, Object>> decorations() {
      List<Map<String, Object>> out = new ArrayList<>();
      List<?> list = this.def.yaml.getList("decorations");
      if (list != null) {
         for (Object o : list) {
            if (o instanceof Map) {
               out.add(new LinkedHashMap<>((Map<? extends String, ? extends Object>)o));
            }
         }
      }

      return out;
   }

   static List<Integer> decoSlots(Map<String, Object> d) {
      List<Integer> out = new ArrayList<>(MenuDef.parseSlots(d.get("slots"), 54));

      for (int x : MenuDef.parseSlots(d.get("slot"), 54)) {
         if (!out.contains(x)) {
            out.add(x);
         }
      }

      return out;
   }

   void save() {
      if (this.inventory != null) {
         int size = this.inventory.getSize();
         Map<String, List<Integer>> itemSlots = new LinkedHashMap<>();
         Set<Integer> itemTagged = new HashSet<>();
         List<Map<String, Object>> oldDecos = this.decorations();
         Map<Integer, Map<String, Object>> moved = new LinkedHashMap<>();
         Map<String, Map<String, Object>> added = new LinkedHashMap<>();
         List<ItemStack> giveBack = new ArrayList<>();

         for (int slot = 0; slot < size; slot++) {
            ItemStack it = this.inventory.getItem(slot);
            if (it != null && !it.getType().name().endsWith("AIR")) {
               String tag = tagOf(it);
               if (tag == null || !tag.startsWith("i:") && !tag.startsWith("l:")) {
                  if (tag != null && tag.startsWith("d:")) {
                     int idx;
                     try {
                        idx = Integer.parseInt(tag.substring(2));
                     } catch (NumberFormatException var18) {
                        continue;
                     }

                     if (idx >= 0 && idx < oldDecos.size()) {
                        slotsOf(moved.computeIfAbsent(idx, kx -> fresh(oldDecos.get(kx)))).add(slot);
                     }
                  } else {
                     giveBack.add(clean(it));
                     Map<String, Object> d = describe(it);
                     String sig = d.toString();
                     Map<String, Object> target = added.get(sig);
                     if (target == null) {
                        target = d;
                        d.put("slots", new ArrayList());
                        added.put(sig, d);
                     }

                     slotsOf(target).add(slot);
                  }
               } else {
                  itemSlots.computeIfAbsent(tag.substring(2), kx -> new ArrayList<>()).add(slot);
                  itemTagged.add(slot);
               }
            }
         }

         for (String key : this.rendered) {
            ConfigurationSection s = this.section(key);
            if (s != null) {
               List<Integer> now = itemSlots.containsKey(key) ? new ArrayList<>(itemSlots.get(key)) : new ArrayList<>();

               for (int h : this.shadowed.getOrDefault(key, Collections.emptySet())) {
                  if (itemTagged.contains(h) && !now.contains(h)) {
                     now.add(h);
                  }
               }

               for (String k : new String[]{"slots", "slot"}) {
                  for (int old : MenuDef.parseSlots(s.get(k), 54)) {
                     if (old >= size && !now.contains(old)) {
                        now.add(old);
                     }
                  }
               }

               s.set("slot", null);
               s.set("slots", MenuDef.formatSlots(now));
            }
         }

         List<Map<String, Object>> decos = new ArrayList<>();

         for (int i = 0; i < oldDecos.size(); i++) {
            Map<String, Object> oldx = oldDecos.get(i);
            List<Integer> keep = new ArrayList<>();

            for (int x : decoSlots(oldx)) {
               if (x >= size) {
                  keep.add(x);
               }
            }

            for (int hx : this.hiddenDeco.getOrDefault(i, Collections.emptySet())) {
               if (itemTagged.contains(hx)) {
                  keep.add(hx);
               }
            }

            Map<String, Object> m = moved.get(i);
            if (m != null || !keep.isEmpty()) {
               if (m == null) {
                  m = fresh(oldx);
               }

               for (int xx : keep) {
                  if (!slotsOf(m).contains(xx)) {
                     slotsOf(m).add(xx);
                  }
               }

               decos.add(m);
            }
         }

         decos.addAll(added.values());

         for (Map<String, Object> d : decos) {
            d.put("slots", MenuDef.formatSlots(slotsOf(d)));
         }

         this.def.yaml.set("decorations", decos);
         this.def = this.plugin.menus().save(this.def);

         // with the tools the player's own items are kept in a file: nothing in the menu is theirs to get back
         for (ItemStack it : this.tools ? Collections.<ItemStack>emptyList() : giveBack) {
            for (ItemStack left : this.viewer.getInventory().addItem(new ItemStack[]{it}).values()) {
               this.viewer.getWorld().dropItemNaturally(this.viewer.getLocation(), left);
            }
         }
      }
   }

   private static Map<String, Object> fresh(Map<String, Object> old) {
      Map<String, Object> c = new LinkedHashMap<>(old);
      c.remove("slot");
      c.put("slots", new ArrayList());
      return c;
   }

   private static List<Integer> slotsOf(Map<String, Object> m) {
      Object o = m.get("slots");
      if (!(o instanceof List) || !((List)o).isEmpty() && !(((List)o).get(0) instanceof Integer)) {
         List<Integer> l = MenuDef.parseSlots(o, 54);
         m.put("slots", l);
         return l;
      } else {
         return (List<Integer>)o;
      }
   }

   static ItemStack clean(ItemStack it) {
      ItemStack c = it.clone();
      ItemMeta m = c.getItemMeta();
      if (m == null) {
         return c;
      } else {
         if (Compat.getData(FlareTokens.get(), m, "editor") != null) {
            Compat.setData(FlareTokens.get(), m, "editor", null);
            c.setItemMeta(m);
            m = c.getItemMeta();
         }

         if (m != null && m.hasLore() && m.getLore() != null) {
            List<String> lore = new ArrayList<>();

            for (String l : m.getLore()) {
               if (markOf(l) == null) {
                  lore.add(l);
               }
            }

            if (lore.size() == m.getLore().size()) {
               return c;
            } else {
               m.setLore(lore.isEmpty() ? null : lore);
               c.setItemMeta(m);
               return c;
            }
         } else {
            return c;
         }
      }
   }

   static Map<String, Object> describe(ItemStack it) {
      Map<String, Object> d = new LinkedHashMap<>();
      ItemStack c = clean(it);
      ItemMeta m = c.getItemMeta();
      String material = c.getType().name();
      if (m instanceof SkullMeta) {
         String head = Compat.describeHead((SkullMeta)m);
         if (head != null) {
            material = head;
         }
      }

      short data = c.getDurability();
      if (!Ver.flat() && data > 0 && !material.contains(":")) {
         material = material + ":" + data;
      }

      d.put("material", material);
      d.put("name", m != null && m.hasDisplayName() ? Text.toEditable(m.getDisplayName()) : " ");
      List<String> lore = new ArrayList<>();
      if (m != null && m.hasLore() && m.getLore() != null) {
         for (String l : m.getLore()) {
            lore.add(Text.toEditable(l));
         }
      }

      d.put("lore", lore);
      d.put("glow", m != null && Compat.hasGlow(m));
      if (c.getAmount() > 1) {
         d.put("amount", c.getAmount());
      }

      int cmd = m == null ? 0 : Compat.modelData(m);
      if (cmd > 0) {
         d.put("custom-model-data", cmd);
      }

      d.put("admin-only", false);
      d.put("actions", new ArrayList());
      return d;
   }

   void clearSlot(int slot) {
      for (String key : this.def.items.keySet()) {
         ConfigurationSection s = this.section(key);
         if (s != null) {
            List<Integer> now = new ArrayList<>(MenuDef.parseSlots(s.get("slots"), 54));

            for (int x : MenuDef.parseSlots(s.get("slot"), 54)) {
               if (!now.contains(x)) {
                  now.add(x);
               }
            }

            if (now.remove(Integer.valueOf(slot))) {
               s.set("slot", null);
               s.set("slots", MenuDef.formatSlots(now));
            }
         }
      }

      List<Map<String, Object>> decos = this.decorations();
      List<Map<String, Object>> keep = new ArrayList<>();

      for (Map<String, Object> d : decos) {
         List<Integer> s = decoSlots(d);
         s.remove(Integer.valueOf(slot));
         if (!s.isEmpty()) {
            d.remove("slot");
            d.put("slots", MenuDef.formatSlots(s));
            keep.add(d);
         }
      }

      this.def.yaml.set("decorations", keep);
   }

   void addDecoration(int slot, Map<String, Object> d) {
      this.clearSlot(slot);
      d.put("slots", String.valueOf(slot));
      List<Map<String, Object>> decos = this.decorations();
      decos.add(d);
      this.def.yaml.set("decorations", decos);
      this.def = this.plugin.menus().save(this.def);
   }

   void sell(int slot, ItemStack exact, long price) {
      this.clearSlot(slot);
      Map<String, Object> look = describe(exact);
      String key = this.freeKey(
         Text.plain(String.valueOf(look.get("name"))).trim().isEmpty()
            ? exact.getType().name().toLowerCase(Locale.ROOT)
            : Text.plain(String.valueOf(look.get("name")))
      );
      ConfigurationSection s = this.def.yaml.createSection("items." + key);
      s.set("slots", String.valueOf(slot));

      for (String k : new String[]{"material", "name", "lore", "glow", "amount", "custom-model-data"}) {
         if (look.containsKey(k)) {
            s.set(k, look.get(k));
         }
      }

      s.set("price", price);
      List<Object> give = new ArrayList<>();
      give.add(exact);
      s.set("give", give);
      s.set("confirm", false);
      s.set("limit", 0);
      s.set("stock", 0);
      this.def = this.plugin.menus().save(this.def);
      this.plugin.lang().send(this.viewer, "editor.product-created", "{price}", Num.commas(price));
   }

   String freeKey(String wanted) {
      String base = wanted.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
      if (base.isEmpty()) {
         base = "item";
      }

      if (base.length() > 30) {
         base = base.substring(0, 30);
      }

      String key = base;
      int n = 2;

      while (this.def.yaml.isSet("items." + key) || this.def.yaml.isSet("elements." + key)) {
         key = base + "-" + n++;
      }

      return key;
   }

   void reloadDef() {
      MenuDef fresh = this.plugin.menus().def(this.def.id);
      if (fresh != null) {
         this.def = fresh;
      }
   }

   // ---------------------------------------------------------------- tools in the player's inventory

   private static final String[] COLORS = new String[]{
      "WHITE", "LIGHT_GRAY", "GRAY", "BLACK", "BROWN", "RED", "ORANGE", "YELLOW", "LIME", "GREEN", "CYAN", "LIGHT_BLUE", "BLUE", "PURPLE"
   };
   private static final java.util.Set<String> MOVE_OK = new HashSet<>(java.util.Arrays.asList(
      "PICKUP_ALL", "PICKUP_HALF", "PICKUP_ONE", "PICKUP_SOME", "PLACE_ALL", "PLACE_ONE", "PLACE_SOME", "SWAP_WITH_CURSOR", "NOTHING", "CLONE_STACK"
   ));
   private static final List<String> PREVIEWS = java.util.Arrays.asList("tokens", "top", "quests", "history");

   /** The tool id of an item of the editor's toolbar, or null. */
   static String toolOf(ItemStack it) {
      if (it == null || !it.hasItemMeta()) {
         return null;
      }

      ItemMeta m = it.getItemMeta();
      if (m == null) {
         return null;
      }

      String data = Compat.getData(FlareTokens.get(), m, "editor");
      if (data != null) {
         return data.startsWith("t:") ? data.substring(2) : null;
      }

      if (m.hasLore() && m.getLore() != null) {
         for (String line : m.getLore()) {
            String id = markOf(line);
            if (id != null) {
               return id.startsWith("t:") ? id.substring(2) : null;
            }
         }
      }

      return null;
   }

   private String t(String key) {
      return this.plugin.lang().raw("gui.editor.tools." + key);
   }

   private ItemStack toolItem(String id, String material, String key, boolean on, String... pairs) {
      ItemSpec spec = ItemSpec.simple(material, this.t(key + ".name"), this.plugin.lang().lines("gui.editor.tools." + key + ".lore"));
      if (on) {
         spec.glow(true);
      }

      ItemStack it = spec.build(s -> Placeholders.apply(s, this.viewer, pairs));
      if (it == null) {
         it = ItemSpec.simple("PAPER", this.t(key + ".name"), this.plugin.lang().lines("gui.editor.tools." + key + ".lore")).build(s -> Placeholders.apply(s, this.viewer, pairs));
      }

      return tag(it, "t:" + id);
   }

   /** Nothing picked: how it works, and glass panes for the whole menu. */
   private void homePanel(ItemStack[] bar) {
      bar[13] = this.toolItem("help", "BOOK", "start", false);
      for (int i = 0; i < COLORS.length; i++) {
         String c = COLORS[i];
         bar[i < 7 ? at(2, 7, i) : at(3, 7, i - 7)] = this.toolItem("color:" + c, c + "_STAINED_GLASS_PANE", "fill-color", c.equals(this.color));
      }

      String pane = this.color + "_STAINED_GLASS_PANE";
      bar[18] = this.toolItem("fill-empty", pane, "fill-empty", false);
      bar[27] = this.toolItem("fill-border", pane, "fill-border", false);
      bar[26] = this.toolItem("fill-clear", "GLASS_PANE", "fill-clear", false);
   }

   /** An item of the menu picked: everything that can be changed on it. */
   private void itemPanel(ItemStack[] bar, ItemStack here) {
      bar[9] = this.header(here);
      String tag = tagOf(here);
      boolean part = tag == null || tag.startsWith("l:")
         || tag.startsWith("i:") && this.def.builtin && this.def.items.containsKey(tag.substring(2)) && this.def.items.get(tag.substring(2)).element;
      if (part) {
         // a part of a built-in menu (or a slot of its list): it can be moved, copied or taken out, not changed
         bar[13] = this.toolItem("none", "ITEM_FRAME", "part-info", false);
      } else {
         bar[at(2, 5, 0)] = this.toolItem("edit:name", "NAME_TAG", "edit-name", false);
         bar[at(2, 5, 1)] = this.toolItem("edit:lore", "WRITABLE_BOOK", "edit-lore", false);
         bar[at(2, 5, 2)] = this.toolItem("edit:material", "GRASS_BLOCK", "edit-material", false);
         bar[at(2, 5, 3)] = this.toolItem("edit:amount", "GOLD_NUGGET", "edit-amount", false, "{amount}", String.valueOf(here.getAmount()));
         bar[at(2, 5, 4)] = this.toolItem("edit:glow", "GLOWSTONE_DUST", "edit-glow", false);
      }

      List<ItemStack> act = new ArrayList<>();
      if (!part) {
         act.add(this.toolItem("edit:actions", "COMMAND_BLOCK", "edit-actions", false));
         act.add(this.toolItem("edit:admin", "REDSTONE_TORCH", "edit-admin", false));
         if (!this.def.builtin) {
            act.add(this.toolItem("edit:sell", "EMERALD", "edit-sell", false));
         }
      }

      if (tag == null || !tag.startsWith("l:")) {
         act.add(this.toolItem("copy", "MAP", "copy", this.copying));
         act.add(this.toolItem("delete", "LAVA_BUCKET", "delete", false));
      }

      for (int i = 0; i < act.size(); i++) {
         bar[at(3, act.size(), i)] = act.get(i);
      }
   }

   /** An empty slot picked: what can be put there. */
   private void slotPanel(ItemStack[] bar) {
      bar[9] = this.toolItem("unselect", "LIGHT_BLUE_STAINED_GLASS_PANE", "slot-header", true, "{slot}", String.valueOf(this.sel));
      List<MenuItem> parts = new ArrayList<>();
      if (this.def.builtin) {
         for (MenuItem it : this.def.items.values()) {
            if (it.element) {
               parts.add(it);
            }
         }
      }

      if (this.view.equals("items")) {
         this.ownItems(bar);
         bar[17] = this.toolItem("view:add", "DARK_OAK_DOOR", "view-back", false);
         return;
      }

      if (this.view.equals("parts") && !parts.isEmpty()) {
         for (int k = 0; k < parts.size() && k < 14; k++) {
            MenuItem it = parts.get(k);
            String mat = it.spec.materialUnset() ? "PAPER" : it.spec.material();
            if (mat.contains(":") || mat.startsWith("[") || mat.startsWith("{")) {
               mat = "PLAYER_HEAD";
            }

            bar[k < 7 ? at(2, Math.min(7, parts.size()), k) : at(3, parts.size() - 7, k - 7)] = this.toolItem("add:element:" + it.key, mat, "add-element", false, "{element}", it.key);
         }

         bar[17] = this.toolItem("view:add", "DARK_OAK_DOOR", "view-back", false);
         return;
      }

      bar[at(2, 7, 0)] = this.toolItem("add:close", "BARRIER", "add-close", false);
      bar[at(2, 7, 1)] = this.toolItem("add:back", "DARK_OAK_DOOR", "add-back", false);
      bar[at(2, 7, 2)] = this.toolItem("add:previous", "ARROW", "add-previous", false);
      bar[at(2, 7, 3)] = this.toolItem("add:next", "ARROW", "add-next", false);
      bar[at(2, 7, 4)] = this.toolItem("add:link", "COMPASS", "add-link", false);
      bar[at(2, 7, 5)] = this.toolItem("add:command", "COMMAND_BLOCK", "add-command", false);
      bar[at(2, 7, 6)] = this.toolItem("add:message", "PAPER", "add-message", false);
      List<ItemStack> more = new ArrayList<>();
      more.add(this.toolItem("add:head", "PLAYER_HEAD", "add-head", false));
      more.add(this.toolItem("add:text", "OAK_SIGN", "add-text", false));
      more.add(this.toolItem("add:glass", this.color + "_STAINED_GLASS_PANE", "add-glass", false));
      more.add(this.toolItem("view:items", "CHEST", "view-items", false));
      if (!parts.isEmpty()) {
         more.add(this.toolItem("view:parts", "ITEM_FRAME", "view-parts", false, "{count}", String.valueOf(parts.size())));
      }

      for (int i = 0; i < more.size(); i++) {
         bar[at(3, more.size(), i)] = more.get(i);
      }
   }

   /** The admin's own items (kept in the file while the editor is open): a click puts a copy in the picked slot. */
   private void ownItems(ItemStack[] bar) {
      ItemStack[] own = this.plugin.editorStash().stashed(this.viewer);
      List<Integer> have = new ArrayList<>();
      if (own != null) {
         for (int i = 0; i < own.length; i++) {
            if (own[i] != null) {
               have.add(i);
            }
         }
      }

      int pages = Math.max(1, (have.size() + 17) / 18);
      this.itemsPage = Math.max(0, Math.min(this.itemsPage, pages - 1));
      if (have.isEmpty()) {
         bar[22] = this.toolItem("none", "BARRIER", "items-empty", false);
      }

      for (int k = 0; k < 18; k++) {
         int n = this.itemsPage * 18 + k;
         if (n < have.size()) {
            int idx = have.get(n);
            ItemStack c = own[idx].clone();
            ItemMeta m = c.getItemMeta();
            if (m != null) {
               List<String> lore = m.hasLore() && m.getLore() != null ? new ArrayList<>(m.getLore()) : new ArrayList<>();
               for (String l : this.plugin.lang().lines(this.def.builtin ? "gui.editor.tools.item.lore-menu" : "gui.editor.tools.item.lore")) {
                  lore.add(Text.item(Placeholders.apply(l, this.viewer)));
               }

               m.setLore(lore);
               c.setItemMeta(m);
            }

            bar[18 + k] = tag(c, "t:item:" + idx);
         }
      }

      if (pages > 1) {
         bar[15] = this.toolItem("items-previous", "ARROW", "items-previous", false, "{page}", String.valueOf(this.itemsPage + 1), "{pages}", String.valueOf(pages));
         bar[16] = this.toolItem("items-next", "ARROW", "items-next", false, "{page}", String.valueOf(this.itemsPage + 1), "{pages}", String.valueOf(pages));
      }
   }

   /** The picked item of the menu, shown again at the left of the panel. */
   private ItemStack header(ItemStack here) {
      ItemStack c = here.clone();
      ItemMeta m = c.getItemMeta();
      if (m != null) {
         List<String> lore = new ArrayList<>();
         for (String l : this.plugin.lang().lines("gui.editor.tools.item-header.lore")) {
            lore.add(Text.item(Placeholders.apply(l, this.viewer, "{slot}", String.valueOf(this.sel))));
         }

         if (m.hasLore() && m.getLore() != null) {
            lore.addAll(m.getLore());
         }

         m.setLore(lore);
         Compat.glow(c, m);
         c.setItemMeta(m);
      }

      return tag(c, "t:unselect");
   }

   /** Right click on a slot of the menu: picks it (again = nothing picked). The picked item glows. */
   private void selectSlot(int slot) {
      this.commit();
      this.copying = false;
      this.copied = null;
      this.view = "add";
      this.itemsPage = 0;
      this.sel = slot == this.sel ? -1 : slot;
      this.build();
      this.markSelected();
      this.drawTools();
      if (this.sel < 0) {
         this.hint("unselected");
      } else if (isEmpty(this.inventory.getItem(this.sel))) {
         this.hint("picked-slot", "{slot}", String.valueOf(this.sel));
      } else {
         this.hint("picked-item", "{name}", this.plainName(this.inventory.getItem(this.sel)));
      }

      Actions.sound(this.viewer, "sounds.click");
   }

   private void unselect() {
      if (this.sel >= 0) {
         this.selectSlot(this.sel);
      }
   }

   /** The picked item of the menu glows (only on screen: the file is not touched). */
   private void markSelected() {
      if (this.sel < 0 || this.sel >= this.inventory.getSize()) {
         return;
      }

      ItemStack it = this.inventory.getItem(this.sel);
      if (isEmpty(it)) {
         return;
      }

      ItemStack c = it.clone();
      ItemMeta m = c.getItemMeta();
      if (m != null) {
         Compat.glow(c, m);
         c.setItemMeta(m);
         this.inventory.setItem(this.sel, c);
      }
   }

   private boolean on(String id) {
      return id.equals(this.tool);
   }

   private static final int[][] SPREAD = new int[][]{{}, {4}, {3, 5}, {2, 4, 6}, {1, 3, 5, 7}, {2, 3, 4, 5, 6}, {1, 2, 3, 5, 6, 7}, {1, 2, 3, 4, 5, 6, 7}};

   /** Slot of the player's inventory for item i of n on a row (1 = upper row, 2 = middle, 3 = lower). */
   private static int at(int row, int n, int i) {
      return row * 9 + SPREAD[Math.min(7, n)][i];
   }

   /**
    * Puts the tools in the player's inventory. The hotbar never changes (help, undo, preview, rows, page, save and close).
    * The three rows above show what can be done where the admin right clicked: an item of the menu (change it), an
    * empty slot (put something there) or nothing (glass for the whole menu).
    */
   void drawTools() {
      if (!this.tools) {
         return;
      }

      if (this.sel >= this.inventory.getSize()) {
         this.sel = -1;
      }

      ItemStack[] bar = new ItemStack[36];
      boolean chest = this.def.window() == null;
      bar[0] = this.toolItem("help", "BOOK", "help", false);
      bar[2] = this.toolItem("undo", "CLOCK", "undo", false, "{count}", String.valueOf(this.undo.size()));
      bar[3] = this.canPreview() ? this.toolItem("preview", "ENDER_EYE", "preview", false) : null;
      bar[4] = chest ? this.toolItem("rows", "LADDER", "rows", false, "{rows}", String.valueOf(this.inventory.getSize() / 9)) : null;
      bar[5] = this.paged()
         ? this.toolItem("page", "ARROW", "page", false, "{page}", String.valueOf(this.page), "{pages}", String.valueOf(this.def.pages))
         : null;
      bar[8] = this.toolItem("exit", "SLIME_BALL", "exit", false, "{menu}", this.def.id);
      ItemStack here = this.sel < 0 ? null : this.inventory.getItem(this.sel);
      String band;
      if (this.sel < 0) {
         band = "GRAY";
         this.homePanel(bar);
      } else if (!isEmpty(here)) {
         band = "LIME";
         this.itemPanel(bar, here);
      } else {
         band = "LIGHT_BLUE";
         this.slotPanel(bar);
      }

      // the coloured band says at a glance what the rows above are about
      ItemStack filler = tag(ItemSpec.simple(band + "_STAINED_GLASS_PANE", " ", null).build(s -> s), "t:none");
      ItemStack dark = tag(ItemSpec.simple("BLACK_STAINED_GLASS_PANE", " ", null).build(s -> s), "t:none");
      for (int i = 9; i < 18; i++) {
         if (bar[i] == null) {
            bar[i] = filler;
         }
      }

      for (int i = 0; i < 36; i++) {
         if (bar[i] == null) {
            bar[i] = dark;
         }
      }

      Inventory inv = this.viewer.getInventory();

      for (int i = 0; i < 36; i++) {
         ItemStack want = bar[i];
         ItemStack now = inv.getItem(i);
         // only tools may be overwritten: anything else that got in (picked up from the ground) stays and comes back later
         if (now == null || now.getType().name().endsWith("AIR") || toolOf(now) != null) {
            inv.setItem(i, want.clone());
         }
      }

      try {
         this.viewer.updateInventory();
      } catch (Throwable var12) {
      }
   }

   private boolean canPreview() {
      return !this.def.builtin || PREVIEWS.contains(this.def.id);
   }

   private void hint(String key, String... pairs) {
      String raw = this.plugin.lang().raw("gui.editor.tools." + key);
      Compat.actionBar(this.viewer, Text.legacy(Placeholders.apply(raw, this.viewer, pairs)));
   }

   private void say(String key, String... pairs) {
      this.plugin.lang().send(this.viewer, key, pairs);
   }

   private void toolClick(InventoryClickEvent e) {
      int raw = e.getRawSlot();
      int size = this.inventory.getSize();
      if (raw < 0 || raw >= size) {
         e.setCancelled(true);
         if (raw >= size) {
            String id = toolOf(e.getCurrentItem());
            String how = e.getClick() == null ? "LEFT" : e.getClick().name();
            // only plain clicks pick a tool: a double click, Q, number keys or the offhand key do nothing here
            if (id != null && (how.equals("LEFT") || how.equals("RIGHT") || how.equals("SHIFT_LEFT") || how.equals("SHIFT_RIGHT"))) {
               this.returnCursor();

               try {
                  this.pick(id, e);
               } catch (Throwable var6) {
                  this.plugin.getLogger().warning("Menu editor: tool " + id + " failed: " + var6);
               }
            }
         }

         return;
      }

      ItemStack cursor = e.getCursor();
      boolean holding = !isEmpty(cursor);
      if (this.copying && !holding && e.isRightClick()) {
         // a right click while copying: no copy, it picks as always
         this.copying = false;
         this.copied = null;
      }

      if (this.copying && !holding) {
         // the copy goes where the admin clicks
         e.setCancelled(true);
         int from = this.sel;
         this.tool = "copy";
         try {
            this.apply(raw, false, false);
         } catch (Throwable var5) {
            this.plugin.getLogger().warning("Menu editor: copy to slot " + raw + " failed: " + var5);
         } finally {
            this.tool = "move";
         }

         this.copying = false;
         this.copied = null;
         this.sel = from;
         this.build();
         this.markSelected();
         this.drawTools();
         return;
      }

      if (!holding && e.isRightClick() && !e.isShiftClick()) {
         e.setCancelled(true);
         this.selectSlot(raw);
         return;
      }

      if (e.isShiftClick() || !MOVE_OK.contains(e.getAction().name())) {
         e.setCancelled(true);
         return;
      }

      // left click: items are moved as in a chest; what was picked is let go, since it is moving
      ItemStack here = e.getCurrentItem();
      if (here != null && !here.getType().name().endsWith("AIR")) {
         this.pickedFrom = raw;
      }

      if (this.sel >= 0) {
         this.sel = -1;
         this.copying = false;
         Sched.next(this.viewer, this::drawTools);
      }
   }

   /** Drags may only touch the menu, never the toolbar. */
   public void handleDrag(org.bukkit.event.inventory.InventoryDragEvent e) {
      if (this.tools) {
         int size = this.inventory.getSize();
         if (!this.tool.equals("move")) {
            e.setCancelled(true);
            return;
         }

         for (int raw : e.getRawSlots()) {
            if (raw < 0 || raw >= size) {
               e.setCancelled(true);
               return;
            }
         }
      }
   }

   private void select(String id) {
      this.tool = id.equals(this.tool) ? "move" : id;
      this.copied = null;
      this.copiedDeco = null;
      if (this.tool.startsWith("fill:")) {
         this.color = this.tool.substring(5);
      }

      this.drawTools();
      String name = toolOf(this.findTool(this.tool)) == null ? this.tool : this.plainName(this.findTool(this.tool));
      this.hint("selected", "{tool}", name);
      Actions.sound(this.viewer, "sounds.click");
   }

   private ItemStack findTool(String id) {
      Inventory inv = this.viewer.getInventory();

      for (int i = 0; i < 36; i++) {
         if (id.equals(toolOf(inv.getItem(i)))) {
            return inv.getItem(i);
         }
      }

      return null;
   }

   private String plainName(ItemStack it) {
      ItemMeta m = it == null ? null : it.getItemMeta();
      String shown = m != null && m.hasDisplayName() ? ChatColor.stripColor(m.getDisplayName()).trim() : "";
      if (shown.isEmpty() && it != null) {
         // no name (glass, a decoration named " "): the material says what it is
         String mat = it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
         shown = Character.toUpperCase(mat.charAt(0)) + mat.substring(1);
      }

      return shown.isEmpty() ? this.tool : shown;
   }

   private void pick(String id, InventoryClickEvent e) {
      boolean right = e.isRightClick();
      boolean shift = e.isShiftClick();
      switch (id) {
         case "none":
            return;
         case "unselect":
            this.unselect();
            return;
         case "undo":
            this.undo();
            return;
         case "preview":
            this.preview();
            return;
         case "rows":
            this.rows(right ? -1 : 1);
            return;
         case "page":
            this.commit();
            this.sel = -1;
            this.turn(right ? -1 : 1);
            this.open();
            return;
         case "help":
            this.say("editor.tools-help");
            return;
         case "exit":
            Sched.next(this.viewer, this.viewer::closeInventory);
            return;
         case "items-previous":
            this.itemsPage--;
            this.drawTools();
            return;
         case "items-next":
            this.itemsPage++;
            this.drawTools();
            return;
         case "fill-empty":
         case "fill-border":
            this.fill(id.equals("fill-border"));
            return;
         case "fill-clear":
            this.clearGlass();
            return;
         case "copy":
            if (this.sel < 0) {
               return;
            }

            this.copying = !this.copying;
            if (this.copying) {
               // the same code as the old copy tool: remember the item, the next click places it
               this.tool = "copy";
               this.copied = null;
               try {
                  this.apply(this.sel, false, true);
               } finally {
                  this.tool = "move";
               }

               this.copying = this.copied != null;
               if (this.copying) {
                  this.hint("copy-where");
               }
            }

            this.drawTools();
            Actions.sound(this.viewer, "sounds.click");
            return;
         case "delete":
            if (this.sel >= 0 && !isEmpty(this.inventory.getItem(this.sel))) {
               int slot = this.sel;
               this.sel = -1;
               this.change(() -> this.clearSlot(slot));
               this.hint("deleted");
            }

            return;
         default:
            if (id.startsWith("color:")) {
               this.color = id.substring(6);
               this.drawTools();
               Actions.sound(this.viewer, "sounds.click");
            } else if (id.startsWith("view:")) {
               this.view = id.substring(5);
               this.itemsPage = 0;
               this.drawTools();
               Actions.sound(this.viewer, "sounds.click");
            } else if (this.sel >= 0) {
               this.onPicked(id, shift, right);
            }
      }
   }

   /** A choice of the panel for the picked slot: the old tool code, run on that slot at once. */
   private void onPicked(String id, boolean shift, boolean right) {
      int slot = this.sel;
      if (id.equals("add:glass")) {
         if (right) {
            int i = java.util.Arrays.asList(COLORS).indexOf(this.color);
            this.color = COLORS[(i + 1) % COLORS.length];
            this.drawTools();
            return;
         }

         id = "fill:" + this.color;
      }

      this.tool = id;
      try {
         this.apply(slot, shift, right);
      } catch (Throwable var6) {
         this.plugin.getLogger().warning("Menu editor: " + id + " on slot " + slot + " failed: " + var6);
      } finally {
         this.tool = "move";
      }

      // what was put in the slot stays picked, so it can be changed right away
      this.view = "add";
      if (this.sel >= 0 && this.inventory.getHolder() == this) {
         this.markSelected();
         this.drawTools();
      }
   }

   // ---------------------------------------------------------------- changes, undo

   /** Writes the positions of the menu to the file (the move tool changes them by hand). */
   private void commit() {
      this.returnCursor();
      this.save();
   }

   /** One change: positions first, a step for undo, the change, then the menu is drawn again. */
   private void change(Runnable r) {
      String before = this.def.yaml.saveToString();
      this.commit();
      this.remember(before);
      r.run();
      this.def = this.plugin.menus().save(this.def);
      this.build();
      this.drawTools();
      Actions.sound(this.viewer, "sounds.click");
   }

   private void remember(String state) {
      this.undo.push(state);

      while (this.undo.size() > 30) {
         this.undo.removeLast();
      }
   }

   private void undo() {
      if (this.undo.isEmpty()) {
         this.hint("nothing-to-undo");
         return;
      }

      this.returnCursor();
      String state = this.undo.pop();

      try {
         for (String k : new ArrayList<>(this.def.yaml.getKeys(false))) {
            this.def.yaml.set(k, null);
         }

         this.def.yaml.loadFromString(state);
      } catch (Exception var3) {
         this.plugin.getLogger().warning("Menu editor: undo failed: " + var3.getMessage());
         return;
      }

      this.def = this.plugin.menus().save(this.def);
      if ((this.def.size + 8) / 9 * 9 != this.inventory.getSize()) {
         this.open();
      } else {
         this.build();
         this.drawTools();
      }

      this.hint("undone", "{count}", String.valueOf(this.undo.size()));
   }

   private void preview() {
      if (!this.canPreview()) {
         return;
      }

      this.commit();
      this.plugin.editorStash().preview(this.viewer, this);
      this.quiet = true;
      Sched.next(this.viewer, () -> {
         if (!this.plugin.menus().open(this.viewer, this.def.id, false)) {
            this.plugin.editorStash().stopPreview(this.viewer);
            this.openLater();
         }
      });
   }

   private void rows(int by) {
      if (this.def.window() != null) {
         return;
      }

      int now = this.inventory.getSize() / 9;
      int want = Math.max(1, Math.min(6, now + by));
      if (want == now) {
         this.hint(by > 0 ? "rows-max" : "rows-min");
         return;
      }

      String before = this.def.yaml.saveToString();
      this.commit();
      this.remember(before);
      this.def.yaml.set("size", null);
      this.def.yaml.set("rows", want);
      this.def = this.plugin.menus().save(this.def);
      this.open();
      this.hint("rows-now", "{rows}", String.valueOf(want));
   }

   // ---------------------------------------------------------------- what a tool does on a slot

   private void apply(int slot, boolean shift, boolean right) {
      ItemStack here = this.inventory.getItem(slot);
      String tag = tagOf(here);
      boolean empty = isEmpty(here);
      String id = this.tool;
      if (id.equals("copy")) {
         if (this.copied == null || right) {
            if (tag == null || tag.startsWith("l:")) {
               this.hint("click-an-item");
               return;
            }

            this.copied = tag;
            this.copiedDeco = null;
            if (tag.startsWith("d:")) {
               int idx = Integer.parseInt(tag.substring(2));
               List<Map<String, Object>> decos = this.decorations();
               if (idx < 0 || idx >= decos.size()) {
                  this.copied = null;
                  return;
               }

               this.copiedDeco = fresh(decos.get(idx));
            }

            this.hint("copied");
            return;
         }

         if (this.copied.equals(tag)) {
            return;
         }

         String src = this.copied;
         Map<String, Object> deco = this.copiedDeco;
         this.change(() -> {
            if (src.startsWith("i:")) {
               this.clearSlot(slot);
               ConfigurationSection s = this.section(src.substring(2));
               if (s != null) {
                  List<Integer> now = new ArrayList<>(MenuDef.parseSlots(s.get("slots"), 54));

                  for (int x : MenuDef.parseSlots(s.get("slot"), 54)) {
                     if (!now.contains(x)) {
                        now.add(x);
                     }
                  }

                  now.add(slot);
                  s.set("slot", null);
                  s.set("slots", MenuDef.formatSlots(now));
               }
            } else if (deco != null) {
               this.putDeco(slot, new LinkedHashMap<>(deco));
            }
         });
         return;
      }

      if (id.equals("delete")) {
         if (!empty) {
            this.change(() -> this.clearSlot(slot));
         }

         return;
      }

      if (id.startsWith("fill:")) {
         String pane = id.substring(5) + "_STAINED_GLASS_PANE";
         if (shift) {
            this.fill(false);
         } else {
            this.change(() -> this.putDeco(slot, PaletteMenu.deco(pane, " ", new ArrayList<>(), new ArrayList<>())));
         }

         return;
      }

      if (id.startsWith("item:")) {
         ItemStack[] own = this.plugin.editorStash().stashed(this.viewer);
         int idx = Integer.parseInt(id.substring(5));
         if (own == null || idx < 0 || idx >= own.length || own[idx] == null) {
            return;
         }

         ItemStack exact = clean(own[idx]);
         if (shift && !this.def.builtin) {
            this.askThen("editor.ask-price", "", text -> {
               long price = Num.parse(text);
               if (price < 0L) {
                  this.say("general.invalid-amount", "{input}", text);
               } else {
                  this.sell(slot, exact, price);
               }
            });
         } else {
            this.change(() -> this.putDeco(slot, describe(exact)));
         }

         return;
      }

      if (id.startsWith("add:")) {
         this.add(id.substring(4), slot);
         return;
      }

      if (id.startsWith("edit:")) {
         if (tag == null || tag.startsWith("l:") || tag.startsWith("i:") && this.def.builtin && this.def.items.containsKey(tag.substring(2)) && this.def.items.get(tag.substring(2)).element) {
            this.hint(tag == null ? "click-an-item" : "not-here");
            return;
         }

         this.edit(id.substring(5), slot, tag, shift, right);
      }
   }

   private void putDeco(int slot, Map<String, Object> d) {
      this.clearSlot(slot);
      d.put("slots", String.valueOf(slot));
      List<Map<String, Object>> decos = this.decorations();
      decos.add(d);
      this.def.yaml.set("decorations", decos);
   }

   /** Asks a line in chat: the editor closes (the items come back), then opens again with the tools. */
   private void askThen(String prompt, String current, java.util.function.Consumer<String> then) {
      String before = this.def.yaml.saveToString();
      this.commit();
      this.quiet = true;
      this.plugin.chatInput().ask(this.viewer, prompt, current, text -> {
         this.reloadDef();
         this.remember(before);
         then.accept(text);
         this.openLater();
      }, this::openLater);
   }

   private void add(String what, int slot) {
      switch (what) {
         case "close":
            this.change(() -> this.putDeco(slot, PaletteMenu.deco("BARRIER", this.plugin.lang().raw("gui.palette.close-button.item"), new ArrayList<>(), list("[close]"))));
            return;
         case "back":
            this.change(() -> this.putDeco(slot, PaletteMenu.deco("DARK_OAK_DOOR", this.plugin.lang().raw("gui.palette.back-button.item"), new ArrayList<>(), list("[back]"))));
            return;
         case "previous":
            this.change(() -> this.putDeco(slot, PaletteMenu.deco("ARROW", this.t("add-previous.item"), new ArrayList<>(), list("[previous_page]"))));
            return;
         case "next":
            this.change(() -> this.putDeco(slot, PaletteMenu.deco("ARROW", this.t("add-next.item"), new ArrayList<>(), list("[next_page]"))));
            return;
         case "head":
            this.change(() -> this.putDeco(slot, PaletteMenu.deco("head:{player}", this.plugin.lang().raw("gui.palette.balance.item"), this.plugin.lang().lines("gui.palette.balance.item-lore"), new ArrayList<>())));
            return;
         case "link":
            this.commit();
            this.quiet = true;
            new PaletteMenu.MenuPicker(this.plugin, this.viewer, this, slot).openLater();
            return;
         case "command":
            this.askThen("editor.ask-button-command", "", text -> {
               String cmd = text.startsWith("/") ? text.substring(1) : text;
               this.putDeco(slot, PaletteMenu.deco("PAPER", "&#B388FF&l/" + cmd, new ArrayList<>(this.plugin.lang().lines("gui.editor.tools.add-command.item-lore")), list("[player] " + cmd)));
               this.def = this.plugin.menus().save(this.def);
            });
            return;
         case "message":
            this.askThen("editor.ask-button-message", "", text -> {
               this.putDeco(slot, PaletteMenu.deco("BOOK", this.t("add-message.item"), new ArrayList<>(), list("[message] " + text)));
               this.def = this.plugin.menus().save(this.def);
            });
            return;
         case "text":
            this.askThen("editor.ask-name", "", text -> {
               this.putDeco(slot, PaletteMenu.deco("OAK_SIGN", text, new ArrayList<>(), new ArrayList<>()));
               this.def = this.plugin.menus().save(this.def);
            });
            return;
         default:
            if (what.startsWith("element:")) {
               String key = what.substring(8);
               this.change(() -> {
                  this.clearSlot(slot);
                  ConfigurationSection s = this.section(key);
                  if (s != null) {
                     List<Integer> now = new ArrayList<>(MenuDef.parseSlots(s.get("slots"), 54));

                     for (int x : MenuDef.parseSlots(s.get("slot"), 54)) {
                        if (!now.contains(x)) {
                           now.add(x);
                        }
                     }

                     now.add(slot);
                     s.set("slot", null);
                     s.set("slots", MenuDef.formatSlots(now));
                  }
               });
            }
      }
   }

   private static List<String> list(String one) {
      List<String> l = new ArrayList<>();
      l.add(one);
      return l;
   }

   /** Reads and writes one value of the clicked item, wherever it is in the file. */
   private interface Prop {
      Object get(String key);

      void set(String key, Object value);
   }

   private Prop prop(String tag) {
      if (tag.startsWith("i:")) {
         ConfigurationSection s = this.section(tag.substring(2));
         return s == null ? null : new Prop() {
            @Override
            public Object get(String key) {
               return s.get(key);
            }

            @Override
            public void set(String key, Object value) {
               s.set(key, value);
            }
         };
      }

      if (!tag.startsWith("d:")) {
         return null;
      }

      int idx;
      try {
         idx = Integer.parseInt(tag.substring(2));
      } catch (NumberFormatException var4) {
         return null;
      }

      List<Map<String, Object>> decos = this.decorations();
      if (idx < 0 || idx >= decos.size()) {
         return null;
      }

      Map<String, Object> m = decos.get(idx);
      return new Prop() {
         @Override
         public Object get(String key) {
            return m.get(key);
         }

         @Override
         public void set(String key, Object value) {
            if (value == null) {
               m.remove(key);
            } else {
               m.put(key, value);
            }

            EditorSession.this.def.yaml.set("decorations", decos);
         }
      };
   }

   private void edit(String what, int slot, String tag, boolean shift, boolean right) {
      if (what.equals("sell")) {
         if (tag.startsWith("i:")) {
            this.commit();
            this.quiet = true;
            new ProductMenu(this.plugin, this.viewer, this, tag.substring(2)).openLater();
            return;
         }

         ItemStack exact = this.decoItem(tag);
         if (exact == null) {
            return;
         }

         this.askThen("editor.ask-price", "", text -> {
            long price = Num.parse(text);
            if (price < 0L) {
               this.say("general.invalid-amount", "{input}", text);
            } else {
               this.sell(slot, exact, price);
            }
         });
         return;
      }

      if (what.equals("amount") || what.equals("glow") || what.equals("admin")) {
         this.change(() -> {
            Prop p = this.prop(tag);
            if (p != null) {
               if (what.equals("amount")) {
                  int now = p.get("amount") instanceof Number ? ((Number)p.get("amount")).intValue() : 1;
                  int step = shift ? 10 : 1;
                  int want = Math.max(1, Math.min(64, now + (right ? -step : step)));
                  p.set("amount", want == 1 ? null : want);
                  this.hint("amount-now", "{amount}", String.valueOf(want));
               } else {
                  String key = what.equals("glow") ? "glow" : "admin-only";
                  boolean now = !Boolean.TRUE.equals(p.get(key));
                  p.set(key, now);
                  this.hint(now ? key + "-on" : key + "-off");
               }
            }
         });
         return;
      }

      Prop p0 = this.prop(tag);
      if (p0 == null) {
         return;
      }

      switch (what) {
         case "name":
            this.askThen("editor.ask-name", p0.get("name") == null ? "" : String.valueOf(p0.get("name")), text -> this.setValue(tag, "name", text));
            return;
         case "lore": {
            Object lore = p0.get("lore");
            String current = lore instanceof List ? String.join(" | ", this.strings((List<?>)lore)) : "";
            this.askThen("editor.ask-lore", current, text -> {
               List<String> lines = new ArrayList<>();
               if (!text.trim().equals("-")) {
                  for (String l : text.split("\\|")) {
                     lines.add(l.trim());
                  }
               }

               this.setValue(tag, "lore", lines);
            });
            return;
         }
         case "material":
            this.askThen("editor.ask-material", p0.get("material") == null ? "" : String.valueOf(p0.get("material")), text -> {
               String m = text.trim();
               boolean head = m.toLowerCase(Locale.ROOT).startsWith("head:") || m.toLowerCase(Locale.ROOT).startsWith("basehead-");
               if (!head && dev.tmdevelopment.flaretokens.util.Materials.item(m, 0) == null) {
                  this.say("editor.bad-material", "{input}", m);
               } else {
                  this.setValue(tag, "material", head ? m : m.toUpperCase(Locale.ROOT).replace(' ', '_'));
               }
            });
            return;
         case "actions": {
            Object acts = p0.get("actions");
            String current = acts instanceof List ? String.join(" | ", this.strings((List<?>)acts)) : "";
            this.askThen("editor.ask-action", current, text -> {
               Prop p = this.prop(tag);
               if (p != null) {
                  List<String> now = p.get("actions") instanceof List ? this.strings((List<?>)p.get("actions")) : new ArrayList<>();
                  if (text.trim().equals("-")) {
                     now.clear();
                  } else if (!text.trim().startsWith("[")) {
                     this.say("editor.bad-action", "{input}", text);
                     return;
                  } else {
                     now.add(text.trim());
                  }

                  p.set("actions", now);
                  this.def = this.plugin.menus().save(this.def);
               }
            });
            return;
         }
         default:
      }
   }

   private List<String> strings(List<?> l) {
      List<String> out = new ArrayList<>();

      for (Object o : l) {
         out.add(String.valueOf(o));
      }

      return out;
   }

   private void setValue(String tag, String key, Object value) {
      Prop p = this.prop(tag);
      if (p != null) {
         p.set(key, value);
         this.def = this.plugin.menus().save(this.def);
      }
   }

   /** The real item of a decoration, for selling it. */
   private ItemStack decoItem(String tag) {
      try {
         int idx = Integer.parseInt(tag.substring(2));
         for (MenuDef.Deco d : this.def.decorations) {
            if (d.index == idx) {
               return d.item != null ? clean(d.item) : d.spec.build(s -> Placeholders.apply(s, this.viewer));
            }
         }
      } catch (NumberFormatException var5) {
      }

      return null;
   }

   private void fill(boolean border) {
      String pane = this.color + "_STAINED_GLASS_PANE";
      this.change(() -> {
         int size = this.inventory.getSize();
         int rows = size / 9;
         List<Integer> slots = new ArrayList<>();

         for (int i = 0; i < size; i++) {
            int r = i / 9;
            int c = i % 9;
            boolean edge = r == 0 || r == rows - 1 || c == 0 || c == 8;
            if (isEmpty(this.inventory.getItem(i)) && (!border || edge)) {
               slots.add(i);
            }
         }

         if (!slots.isEmpty()) {
            Map<String, Object> d = PaletteMenu.deco(pane, " ", new ArrayList<>(), new ArrayList<>());
            d.put("slots", MenuDef.formatSlots(slots));
            List<Map<String, Object>> decos = this.decorations();
            decos.add(d);
            this.def.yaml.set("decorations", decos);
         }
      });
   }

   private void clearGlass() {
      this.change(() -> {
         List<Map<String, Object>> keep = new ArrayList<>();

         for (Map<String, Object> d : this.decorations()) {
            String mat = String.valueOf(d.get("material")).toUpperCase(Locale.ROOT);
            String name = d.get("name") == null ? "" : Text.plain(String.valueOf(d.get("name"))).trim();
            boolean glass = (mat.endsWith("STAINED_GLASS_PANE") || mat.startsWith("STAINED_GLASS_PANE") || mat.equals("GLASS_PANE")) && name.isEmpty();
            boolean plain = d.get("actions") == null || d.get("actions") instanceof List && ((List<?>)d.get("actions")).isEmpty();
            if (!glass || !plain) {
               keep.add(d);
            }
         }

         this.def.yaml.set("decorations", keep);
      });
   }
}
