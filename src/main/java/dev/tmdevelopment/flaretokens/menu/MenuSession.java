package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.feature.DynamicPrices;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.ItemSpec;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class MenuSession implements InventoryHolder {
   final MenuDef def;
   final Player player;
   private Inventory inventory;
   MenuSession parent;
   private final Map<Integer, MenuSession.Click> clicks = new HashMap<>();
   private final Map<Integer, MenuItem> shown = new HashMap<>();
   private long lastClick;
   private long renderedBalance = Long.MIN_VALUE;
   private int ticks;
   final Map<String, Integer> bought = new HashMap<>();
   final Map<String, Integer> sold = new HashMap<>();
   MenuItem pendingItem;
   MenuSession pendingFrom;
   long pendingPrice;
   int pendingQty = 1;
   UUID target;
   String targetName;
   int page;
   String period = "all";
   List<Storage.Tx> entries = Collections.emptyList();
   boolean loading;
   long total = -1L;
   boolean skinned;
   boolean ownFont;
   // the pack font for the texts of the items, only when this player sees the drawing
   String textFont;
   // a menu in the game's own anvil: its inventory comes when it opens; typed = what the player wrote above
   boolean anvil;
   String typed = "";

   /** Opens the game's anvil for this menu (MenuManager, before render). False: the server cannot, a plain anvil is used. */
   boolean openAnvil() {
      Inventory top = Compat.openAnvil(this.player, this.titleNow());
      if (top == null) {
         this.skinned = false;
         top = Bukkit.createInventory(this, org.bukkit.event.inventory.InventoryType.ANVIL, this.titleText());
         this.player.openInventory(top);
         this.inventory = top;
         return false;
      } else {
         this.inventory = top;
         return true;
      }
   }

   Inventory top() {
      return this.inventory;
   }

   /** The result of the anvil: what the menu puts in slot 2 (the game would make its own). */
   ItemStack anvilResult() {
      return this.anvilResult;
   }

   ItemStack anvilResult;

   /** Click on the anvil's result: the menu's input actions with {input}. */
   void runInput() {
      List<String> lines = this.def.inputActions;
      if (lines != null && !lines.isEmpty()) {
         // the words go into commands: no colour codes, no slash, no line breaks, at most 50 characters
         String in = this.typed == null ? "" : this.typed.replaceAll("[§&/\\n\\r]", "").trim();
         if (in.length() > 50) {
            in = in.substring(0, 50);
         }

         Actions.run(this.player, lines, new Actions.Context("shop " + this.def.id, this, "{menu}", this.def.id, "{input}", in));
      }
   }

   MenuSession(MenuDef def, Player player, MenuSession parent) {
      this.def = def;
      this.player = player;
      this.parent = parent;
      if (MenuManager.nextPeriod != null && def.builtin && "top".equals(def.id)) {
         // /tokens top <ranking>: the period is known before the title and the items are made
         this.period = MenuManager.nextPeriod;
      }
      this.skinned = def.skinGlyph != null && (def.type == null || def.window != null) && def.skinFormat <= SkinGate.format() && SkinGate.sees(player);
      this.anvil = "anvil".equals(def.window);
      // the anvil's title is always plain text (the picture in the default font): it is set on the game's own anvil
      this.ownFont = this.skinned && !this.anvil && SkinGate.ownFont();
      Inventory inv = null;
      if (this.anvil) {
         this.inventory = null;
         this.textFont = this.skinned && def.skinFont != null && SkinItems.canFont(player) ? def.skinFont : null;
         return;
      }

      if (this.skinned) {
         inv = def.window != null ? SkinGate.createWindow(this, def.window, def.skinGlyph, this.titleText()) : SkinGate.create(this, def.size, def.skinGlyph, this.titleText());
      }

      if (inv == null) {
         this.skinned = false;
         this.ownFont = false;
         String title = this.titleNow();
         this.lastTitle = title;
         inv = def.type != null ? Bukkit.createInventory(this, def.type, title) : Bukkit.createInventory(this, def.size, title);
      }

      this.textFont = this.skinned && def.skinFont != null && SkinItems.canFont(player) ? def.skinFont : null;

      this.inventory = inv;
   }

   String titleNow() {
      String out = this.titleText();
      if (this.skinned && !this.ownFont) {
         return this.def.window != null ? SkinGate.windowTitle(this.def.window, this.def.skinGlyph, out) : SkinGate.legacyTitle(this.def.skinGlyph, out);
      } else {
         return out;
      }
   }

   long pagesNow() {
      int size = Math.max(1, Builtins.pageSize(this));
      return !this.def.builtin ? this.def.pages : (this.total < 0L ? this.page + 1 : Math.max(1L, (this.total + size - 1L) / size));
   }

   private String titleText() {
      long pages = this.pagesNow();
      String raw = Compat.canRetitle() && !this.ownFont ? this.def.title : Compat.withoutCounters(this.def.title);
      String t = Placeholders.apply(
         raw,
         this.player,
         "{menu}",
         this.def.id,
         "{page}",
         String.valueOf(this.page + 1),
         "{pages}",
         String.valueOf(pages),
         "{period}",
         this.def.text("periods." + this.period, this.period.replace('-', ' ').toUpperCase(java.util.Locale.ROOT))
      );
      return Compat.menuTitle(Text.legacy(t));
   }

   private String lastTitle;

   void retitle() {
      if (!this.ownFont) {
         String t = this.titleNow();
         // the same title again would reopen the screen for nothing (a flicker)
         if (Compat.canRetitle() && this.isOpen() && !t.equals(this.lastTitle)) {
            this.lastTitle = t;
            Compat.retitle(this.player, t);
         }
      }
   }

   public Inventory getInventory() {
      return this.inventory;
   }

   public MenuDef def() {
      return this.def;
   }

   public Player player() {
      return this.player;
   }

   FlareTokens plugin() {
      return FlareTokens.get();
   }

   boolean admin() {
      return this.player.hasPermission("flaretokens.admin");
   }

   Actions.Context context() {
      return new Actions.Context(
         "shop " + this.def.id, this, "{menu}", this.def.id, "{page}", String.valueOf(this.page + 1), "{pages}", String.valueOf(this.def.pages)
      );
   }

   boolean isOpen() {
      return this.player.isOnline() && this.plugin().menus().isOpen(this.player, this);
   }

   public void render() {
      org.bukkit.entity.Player tipBefore = dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(this.player);
      try {
         this.renderNow();
      } finally {
         dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(tipBefore);
      }
   }

   private void renderNow() {
      this.renderedBalance = this.plugin().tokens().balance(this.player.getUniqueId());
      this.clicks.clear();
      this.shown.clear();
      this.inventory.clear();

      for (MenuDef.Deco d : this.def.decorations) {
         if (!d.adminOnly || this.admin()) {
            ItemStack stack = d.item != null
               ? d.item.clone()
               : d.spec
                  .build(
                     s -> Placeholders.apply(
                        s, this.player, "{menu}", this.def.id, "{page}", String.valueOf(this.page + 1), "{pages}", String.valueOf(this.pagesNow())
                     )
                  );
            if (stack != null) {
               List<String> actions = d.actions;

               for (int slot : d.slots) {
                  if (slot < this.inventory.getSize()) {
                     this.inventory
                        .setItem(
                           slot,
                           this.def.skinGlyph == null
                              ? stack.clone()
                              : (this.skinned ? SkinItems.font(SkinItems.carry(stack.clone()), this.textFont) : SkinItems.plain(stack.clone()))
                        );
                     if (!actions.isEmpty()) {
                        this.clicks.put(slot, (s, c) -> Actions.run(this.player, actions, this.context()));
                     }
                  }
               }
            }
         }
      }

      Set<MenuItem> lists = new HashSet<>();

      for (Entry<Integer, List<MenuItem>> e : this.def.slots.entrySet()) {
         int slotx = e.getKey();
         if (slotx < this.inventory.getSize()) {
            MenuItem item = this.pick(e.getValue());
            if (item != null) {
               if (Builtins.isList(this, item)) {
                  if (lists.add(item)) {
                     Builtins.drawList(this, item);
                  }
               } else {
                  this.draw(slotx, item);
               }
            }
         }
      }

      // the offers of the day
      List<MenuItem> offers = this.def.rotationNow();
      for (int i = 0; i < offers.size() && i < this.def.rotationSlots.size(); i++) {
         int slot = this.def.rotationSlots.get(i);
         MenuItem item = offers.get(i);
         if (slot < this.inventory.getSize() && this.pick(java.util.Collections.singletonList(item)) != null) {
            this.draw(slot, item);
         }
      }
   }

   void tick() {
      this.ticks++;
      if (this.plugin().tokens().balance(this.player.getUniqueId()) == this.renderedBalance && (this.ticks % 5 != 0 || !this.pickChanged())) {
         if (this.def.hasUpdating) {
            for (Entry<Integer, List<MenuItem>> e : this.def.slots.entrySet()) {
               int slot = e.getKey();
               if (slot < this.inventory.getSize()) {
                  List<MenuItem> list = e.getValue();
                  boolean any = false;

                  for (MenuItem i : list) {
                     if (i.update || list.size() > 1) {
                        any = true;
                     }
                  }

                  if (any) {
                     MenuItem item = this.pick(list);
                     MenuItem before = this.shown.get(slot);
                     if (item != before || item != null && item.update) {
                        if (item == null) {
                           this.render();
                           return;
                        }

                        if (!Builtins.isList(this, item)) {
                           this.draw(slot, item);
                           if (!item.onUpdate.isEmpty()) {
                              Actions.run(this.player, item.onUpdate, this.context());
                           }
                        }
                     }
                  }
               }
            }
         }
      } else {
         this.render();
      }
   }

   public void turnPage(int to, boolean relative) {
      int target = relative ? this.page + 1 + to : to;
      target = Math.max(1, Math.min(this.def.pages, target));
      if (target - 1 != this.page) {
         this.page = target - 1;
         this.render();
         this.retitle();
      }
   }

   public void refresh() {
      Sched.next(this.player, () -> {
         if (this.player.isOnline() && this.plugin().menus().isOpen(this.player, this)) {
            this.render();
         }
      });
   }

   private boolean pickChanged() {
      for (Entry<Integer, List<MenuItem>> e : this.def.slots.entrySet()) {
         int slot = e.getKey();
         if (slot < this.inventory.getSize()) {
            MenuItem item = this.pick(e.getValue());
            if ((item == null || !Builtins.isList(this, item)) && item != this.shown.get(slot)) {
               return true;
            }
         }
      }

      return false;
   }

   private MenuItem pick(List<MenuItem> list) {
      Actions.Context ctx = this.context();

      for (MenuItem i : list) {
         if ((!i.adminOnly || this.admin())
            && (this.def.builtin || i.onPage(this.page + 1))
            && Actions.check(this.player, i.showIf, ctx)
            && (i.hideIf.isEmpty() || !Actions.check(this.player, i.hideIf, ctx))) {
            return i;
         }
      }

      return null;
   }

   void set(int slot, ItemStack stack, MenuSession.Click click) {
      if (slot >= 0 && slot < this.inventory.getSize()) {
         this.inventory
            .setItem(
               slot, this.def.skinGlyph == null ? stack : (this.skinned ? SkinItems.font(SkinItems.carry(stack), this.textFont) : SkinItems.plain(stack))
            );
         if (click != null) {
            this.clicks.put(slot, click);
         } else {
            this.clicks.remove(slot);
         }
      }
   }

   private void draw(int slot, MenuItem item) {
      org.bukkit.entity.Player tipBefore = dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(this.player);
      try {
         this.drawNow(slot, item);
      } finally {
         dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(tipBefore);
      }
   }

   private void drawNow(int slot, MenuItem item) {
      this.shown.put(slot, item);
      if (!Builtins.drawSpecial(this, item, slot)) {
         this.set(slot, this.build(item, slot, null), (s, c) -> s.clickItem(item, c));
      }
   }

   ItemStack build(MenuItem item, int slot, String[] extra) {
      return this.build(item, slot, extra, this.player);
   }

   ItemStack build(MenuItem item, int slot, String[] extra, OfflinePlayer who) {
      String[] pairs = this.pairs(item, slot, extra);
      ItemStack stack;
      if (item.exact != null && item.spec.materialUnset()) {
         stack = item.exact.clone();
      } else {
         stack = item.spec.build(s -> Placeholders.apply(s, who, pairs));
      }

      if (item.product != null && stack != null) {
         List<String> add = this.productLines(item);
         if (!add.isEmpty()) {
            ItemMeta meta = stack.getItemMeta();
            if (meta != null) {
               List<String> lore = meta.hasLore() && meta.getLore() != null ? new ArrayList<>(meta.getLore()) : new ArrayList<>();

               for (String line : add) {
                  String r = Placeholders.apply(line, this.player, pairs);

                  for (String part : r.split("\n", -1)) {
                     lore.add(Text.item(part));
                  }
               }

               meta.setLore(lore);
               stack.setItemMeta(meta);
            }
         }
      }

      return stack;
   }

   String[] pairs(MenuItem item, int slot, String[] extra) {
      List<String> p = new ArrayList<>();
      p.add("{menu}");
      p.add(this.def.id);
      if (!this.def.builtin) {
         p.add("{page}");
         p.add(String.valueOf(this.page + 1));
         p.add("{pages}");
         p.add(String.valueOf(this.def.pages));
      }

      p.add("{slot}");
      p.add(String.valueOf(slot));
      if (this.def.builtin && this.def.id.equals("top")) {
         p.add("{period}");
         p.add(this.def.text("periods." + this.period, this.period.replace('-', ' ').toUpperCase(java.util.Locale.ROOT)));
      }

      if (item.product != null) {
         MenuItem.Product pr = item.product;
         long price = this.plugin().sales().price(this.def.id, pr);
         long has = this.plugin().tokens().balance(this.player.getUniqueId());
         int got = this.bought.getOrDefault(item.key, 0);
         int out = this.sold.getOrDefault(item.key, 0);
         int sale = pr.sale ? this.plugin().sales().percent(this.def.id) : 0;
         String[] kv = new String[]{
            "{price}",
            Num.commas(price),
            "{price_raw}",
            String.valueOf(price),
            "{original_price}",
            Num.commas(pr.price),
            "{sale}",
            String.valueOf(sale),
            "{limit}",
            String.valueOf(pr.limit),
            "{bought}",
            String.valueOf(got),
            "{left}",
            String.valueOf(Math.max(0, pr.limit - got)),
            "{stock}",
            String.valueOf(pr.stock),
            "{stock_left}",
            String.valueOf(Math.max(0, pr.stock - out)),
            "{missing}",
            Num.commas(Math.max(0L, price - has)),
            "{bulk}",
            String.valueOf(pr.bulk),
            "{bulk_price}",
            Num.commas(price * Math.max(1, pr.bulk)),
            "{sale_ends}",
            this.plugin().sales().timeLeft()
         };

         for (String s : kv) {
            p.add(s);
         }

         double change = pr.dynamic() == null ? 0.0 : this.plugin().prices().change(pr.ref(), pr.dynamic());
         String[] dyn = new String[]{
            "{trend}",
            pr.dynamic() == null ? "" : DynamicPrices.trend(change),
            "{price_change}",
            (change > 0.0 ? "+" : "") + Math.round(change),
            "{next_change}",
            this.plugin().prices().nextChange(pr.dynamic()),
            "{base_price}",
            Num.commas(pr.price)
         };

         for (String s : dyn) {
            p.add(s);
         }
      }

      if (this.pendingItem != null && this.pendingFrom != null && item != this.pendingItem) {
         for (String s : this.pendingFrom.pairs(this.pendingItem, slot, null)) {
            p.add(s);
         }

         p.add("{product}");
         p.add(Purchase.name(this.pendingFrom, this.pendingItem));
         p.add("{quantity}");
         p.add(String.valueOf(this.pendingQty));
         p.add("{total}");
         p.add(Num.commas(this.pendingPrice));
      }

      if (this.target != null) {
         p.add("{target}");
         p.add(this.targetName == null ? "?" : this.targetName);
         p.add("{target_tokens}");
         p.add(Num.commas(this.plugin().tokens().balanceForDisplay(this.target)));
         p.add("{page}");
         p.add(String.valueOf(this.page + 1));
      }

      if (extra != null) {
         for (String s : extra) {
            p.add(s);
         }
      }

      return p.toArray(new String[0]);
   }

   List<String> productLines(MenuItem item) {
      MenuItem.Product pr = item.product;
      List<String> out = new ArrayList<>(this.def.lines("product.info"));
      if (pr.dynamic() != null) {
         out.addAll(this.def.lines(this.plugin().prices().nextChange(pr.dynamic()).isEmpty() ? "product.dynamic" : "product.dynamic-timed"));
      }

      if (pr.sale && this.plugin().sales().percent(this.def.id) > 0) {
         out.addAll(this.def.lines("product.sale"));
      }

      if (pr.bulk > 1) {
         out.addAll(this.def.lines("product.bulk"));
      }

      if (pr.limit > 0) {
         out.addAll(this.def.lines("product.limit"));
      }

      if (pr.stock > 0) {
         out.addAll(this.def.lines("product.stock"));
      }

      long price = this.plugin().sales().price(this.def.id, pr);
      String state;
      if (pr.permission != null && !this.player.hasPermission(pr.permission)) {
         state = "product.no-permission";
      } else if (pr.stock > 0 && this.sold.getOrDefault(item.key, 0) >= pr.stock) {
         state = "product.sold-out";
      } else if (pr.limit > 0 && this.bought.getOrDefault(item.key, 0) >= pr.limit) {
         state = "product.limit-reached";
      } else if (this.plugin().tokens().balance(this.player.getUniqueId()) < price) {
         state = "product.not-enough";
      } else {
         state = "product.can-buy";
      }

      out.addAll(this.def.lines(state));
      return out;
   }

   void click(int slot, String clickType) {
      MenuSession.Click c = this.clicks.get(slot);
      if (c != null) {
         if (!isBuyClick(clickType)) {
            MenuItem it = this.shown.get(slot);
            if (it == null || it.product != null || !it.clickBy.containsKey(clickType)) {
               return;
            }
         }

         long now = System.currentTimeMillis();
         long cooldown = this.plugin().getConfig().getLong("shop.click-cooldown-ms", 200L);
         if (now - this.lastClick >= cooldown) {
            this.lastClick = now;
            c.run(this, clickType);
         }
      }
   }

   void clickItem(MenuItem item, String clickType) {
      if (item.product == null) {
         if (!Builtins.click(this, item, clickType)) {
            List<String> lines = actionsFor(item, clickType);
            if (!lines.isEmpty()) {
               Actions.run(this.player, lines, this.context());
               if (this.player.isOnline() && this.plugin().menus().isOpen(this.player, this)) {
                  this.render();
               }
            }
         }
      } else {
         if (isBuyClick(clickType)) {
            Purchase.start(this, item, clickType.startsWith("SHIFT") && item.product.bulk > 1 ? item.product.bulk : 1);
         }
      }
   }

   static List<String> actionsFor(MenuItem item, String clickType) {
      List<String> lines = new ArrayList<>();
      List<String> specific = item.clickBy.get(clickType);
      if (specific != null) {
         lines.addAll(specific);
      }

      lines.addAll(item.clickAny);
      return lines;
   }

   static boolean isBuyClick(String c) {
      return c.equals("LEFT") || c.equals("RIGHT") || c.equals("SHIFT_LEFT") || c.equals("SHIFT_RIGHT");
   }

   public void back() {
      MenuSession p = this.parent;
      Sched.next(this.player, () -> {
         if (this.player.isOnline()) {
            if (p == null) {
               this.player.closeInventory();
            } else {
               this.plugin().menus().reopen(this.player, p);
            }
         }
      });
   }

   void loadCounters() {
      if (this.def.hasProducts) {
         for (MenuItem it : this.def.items.values()) {
            MenuItem.Product pr = it.product;
            if (pr != null) {
               String key = Purchase.key(this.def, it);
               if (pr.dynamic() != null) {
                  this.plugin().prices().load(pr.ref(), pr.dynamic(), this::refresh);
               }

               if (pr.limit > 0) {
                  Sched.on(this.player, this.plugin().tokens().bought(this.player.getUniqueId().toString(), key, Purchase.period(pr.limitReset)))
                     .thenAccept(n -> {
                        this.bought.put(it.key, n);
                        this.refresh();
                     });
               }

               if (pr.stock > 0) {
                  Sched.on(this.player, this.plugin().tokens().bought("*", key, Purchase.period(pr.stockReset))).thenAccept(n -> {
                     this.sold.put(it.key, n);
                     this.refresh();
                  });
               }
            }
         }
      }
   }

   static boolean unset(ItemSpec spec) {
      return spec == null || spec.materialUnset();
   }

   interface Click {
      void run(MenuSession var1, String var2);
   }
}
