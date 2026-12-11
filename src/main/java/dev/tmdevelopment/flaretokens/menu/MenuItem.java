package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.feature.DynamicPrices;
import dev.tmdevelopment.flaretokens.util.ItemSpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemStack;

public final class MenuItem {
   String key;
   boolean element;
   ItemSpec spec;
   ItemStack exact;
   List<Integer> slots = new ArrayList<>();
   int priority;
   Set<Integer> pages = Collections.emptySet();
   int order;
   boolean update;
   boolean adminOnly;
   List<String> showIf = Collections.emptyList();
   List<String> hideIf = Collections.emptyList();
   List<String> clickAny = new ArrayList<>();
   Map<String, List<String>> clickBy = new HashMap<>();
   List<String> onUpdate = Collections.emptyList();
   MenuItem.Product product;
   static final String[] CLICKS = new String[]{
      "LEFT", "SHIFT_LEFT", "RIGHT", "SHIFT_RIGHT", "MIDDLE", "NUMBER_KEY", "DOUBLE_CLICK", "DROP", "CONTROL_DROP", "SWAP_OFFHAND"
   };

   boolean onPage(int page) {
      return this.pages.isEmpty() || this.pages.contains(page);
   }

   public String key() {
      return this.key;
   }

   public MenuItem.Product product() {
      return this.product;
   }

   public List<Integer> slots() {
      return this.slots;
   }

   public boolean adminOnly() {
      return this.adminOnly;
   }

   public String name() {
      return this.spec == null ? null : this.spec.name();
   }

   static MenuItem read(String key, ConfigurationSection s, boolean element, String where, Logger log) {
      MenuItem it = new MenuItem();
      it.key = key;
      it.element = element;
      it.spec = ItemSpec.of(s, where);
      Object exact = s.get("item");
      if (exact instanceof ItemStack) {
         it.exact = (ItemStack)exact;
      }

      it.priority = s.getInt("priority", 0);
      Set<Integer> on = new TreeSet<>();

      for (String pk : new String[]{"page", "pages"}) {
         if (s.isSet(pk)) {
            Object v = s.get(pk);

            for (Object o : v instanceof List ? (List)v : Collections.singletonList(v)) {
               for (String part : String.valueOf(o).split("[,\\s]+")) {
                  if (!part.isEmpty()) {
                     int dash = part.indexOf(45, 1);

                     try {
                        if (dash > 0) {
                           int a = Integer.parseInt(part.substring(0, dash));
                           int b = Integer.parseInt(part.substring(dash + 1));

                           for (int n = Math.max(1, a); n <= Math.min(b, 50); n++) {
                              on.add(n);
                           }
                        } else {
                           on.add(Math.max(1, Math.min(50, Integer.parseInt(part))));
                        }
                     } catch (NumberFormatException var24) {
                     }
                  }
               }
            }
         }
      }

      if (!on.isEmpty()) {
         it.pages = on;
      }

      it.update = s.getBoolean("update", false);
      it.adminOnly = s.getBoolean("admin-only", false);
      List<String> show = new ArrayList<>(MenuDef.list(s, "show-if"));
      show.addAll(MenuDef.list(s, "view_requirements", "view_requirement_list", "view_requirement"));
      it.showIf = show;
      it.hideIf = MenuDef.list(s, "hide-if");
      it.onUpdate = MenuDef.list(s, "on_update", "on-update");

      for (String line : MenuDef.list(s, "actions", "click_commands", "click_actions")) {
         String l = line.trim();
         String click = clickPrefix(l);
         if (click != null) {
            it.clickBy.computeIfAbsent(click, k -> new ArrayList<>()).add(l.substring(l.indexOf(93) + 1).trim());
         } else {
            it.clickAny.add(l);
         }
      }

      for (String k : s.getKeys(false)) {
         String lk = k.toLowerCase(Locale.ROOT);
         if (lk.endsWith("_click_commands") || lk.endsWith("_click_actions")) {
            String click = lk.substring(0, lk.indexOf("_click")).toUpperCase(Locale.ROOT);
            it.clickBy.computeIfAbsent(click, x -> new ArrayList<>()).addAll(s.getStringList(k));
         }
      }

      if (s.isSet("price")) {
         MenuItem.Product p = new MenuItem.Product();
         p.price = Math.max(0L, s.getLong("price", 0L));
         List<?> give = s.getList("give");
         if (give != null) {
            int n = 0;

            for (Object o : give) {
               if (o instanceof ItemStack) {
                  p.give.add(o);
               } else if (o instanceof Map) {
                  Map<String, Object> map = (Map<String, Object>)o;
                  p.give.add(ItemSpec.of(new MenuDef.MemoryMap(map).section(), where + " > give " + ++n));
               } else if (o instanceof String) {
                  String[] parts = ((String)o).trim().split("\\s+");
                  ItemSpec spec = ItemSpec.simple(parts[0], null, null);
                  if (parts.length > 1) {
                     spec.amount(parseInt(parts[1], 1));
                  }

                  p.give.add(spec);
               }
            }
         }

         p.commands = MenuDef.list(s, "commands");
         if (s.isSet("confirm")) {
            p.confirm = s.getBoolean("confirm");
         }

         p.limit = Math.max(0, s.getInt("limit", 0));
         p.limitReset = s.getString("limit-reset", "never").toLowerCase(Locale.ROOT);
         p.stock = Math.max(0, s.getInt("stock", 0));
         p.stockReset = s.getString("stock-reset", "never").toLowerCase(Locale.ROOT);
         p.permission = MenuDef.blank(s.getString("permission"));
         p.sale = s.getBoolean("sale", true);
         p.bulk = Math.max(0, Math.min(64, s.getInt("bulk", 0)));
         if (p.bulk < 2 || p.limit > 0 || p.stock > 0) {
            p.bulk = 0;
         }

         p.dynamic = DynamicPrices.parse(s.getConfigurationSection("dynamic"));
         it.product = p;
      }

      return it;
   }

   private static int parseInt(String s, int def) {
      try {
         return Integer.parseInt(s.trim());
      } catch (Exception var3) {
         return def;
      }
   }

   static String clickPrefix(String line) {
      if (!line.startsWith("[")) {
         return null;
      } else {
         int end = line.indexOf(93);
         if (end < 0) {
            return null;
         } else {
            String t = line.substring(1, end).trim().toUpperCase(Locale.ROOT);

            for (String c : CLICKS) {
               if (c.equals(t)) {
                  return c;
               }
            }

            return null;
         }
      }
   }

   public static final class Product {
      long price;
      List<Object> give = new ArrayList<>();
      List<String> commands = Collections.emptyList();
      Boolean confirm;
      int limit;
      String limitReset = "never";
      int stock;
      String stockReset = "never";
      String permission;
      boolean sale = true;
      int bulk;
      String ref;
      DynamicPrices.Rule dynamic;

      public String ref() {
         return this.ref;
      }

      public DynamicPrices.Rule dynamic() {
         return this.dynamic;
      }

      public long price() {
         return this.price;
      }

      public int limit() {
         return this.limit;
      }

      public int stock() {
         return this.stock;
      }

      public int bulk() {
         return this.bulk;
      }

      public boolean sale() {
         return this.sale;
      }
   }
}
