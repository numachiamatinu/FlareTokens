package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.util.ItemSpec;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.Map.Entry;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;

public final class MenuDef {
   final String id;
   final File file;
   final boolean builtin;
   final YamlConfiguration yaml;
   boolean enabled = true;
   String title = "&8Menu";
   String skinGlyph;
   int skinFormat = 1;
   // the font of the item names and descriptions for players who have the pack (flare:text_<name>), or null
   String skinFont;
   int size = 27;
   InventoryType type;
   // another window than a chest: hopper, dropper, furnace, crafting, brewing or anvil (null = chest)
   String window;
   // anvil: what runs when the player clicks the result, with {input} = the words typed above
   List<String> inputActions = new ArrayList<>();
   String permission;
   List<String> openRequirements = Collections.emptyList();
   List<String> openActions = Collections.emptyList();
   List<String> denyActions = Collections.emptyList();
   List<String> openCommands = Collections.emptyList();
   final Map<String, MenuItem> items = new LinkedHashMap<>();
   final List<MenuDef.Deco> decorations = new ArrayList<>();
   final Map<Integer, List<MenuItem>> slots = new HashMap<>();
   final Map<String, Object> texts = new HashMap<>();
   boolean hasUpdating;
   int pages = 1;
   boolean hasProducts;
   boolean broken;
   /** Offers that change by themselves: the items with rotating: true take turns in rotation.slots */
   final List<MenuItem> rotating = new ArrayList<>();
   List<Integer> rotationSlots = new ArrayList<>();
   String rotationReset = "daily";
   private String chosenPeriod;
   private List<MenuItem> chosen = Collections.emptyList();

   public boolean broken() {
      return this.broken;
   }

   private MenuDef(String id, File file, boolean builtin, YamlConfiguration yaml) {
      this.id = id;
      this.file = file;
      this.builtin = builtin;
      this.yaml = yaml;
   }

   public String id() {
      return this.id;
   }

   public boolean builtin() {
      return this.builtin;
   }

   public boolean enabled() {
      return this.enabled;
   }

   public File file() {
      return this.file;
   }

   public String title() {
      return this.title;
   }

   public int size() {
      return this.size;
   }

   public List<String> openCommands() {
      return this.openCommands;
   }

   public YamlConfiguration yaml() {
      return this.yaml;
   }

   public Map<String, MenuItem> items() {
      return this.items;
   }

   public MenuItem item(String key) {
      return this.items.get(key);
   }

   public String text(String key, String fallback) {
      Object o = this.texts.get(key);
      if (o == null) {
         return fallback;
      } else if (o instanceof List) {
         StringBuilder sb = new StringBuilder();

         for (Object x : (List)o) {
            if (sb.length() > 0) {
               sb.append('\n');
            }

            sb.append(x);
         }

         return sb.toString();
      } else {
         return String.valueOf(o);
      }
   }

   public List<String> lines(String key) {
      Object o = this.texts.get(key);
      if (o == null) {
         return Collections.emptyList();
      } else if (!(o instanceof List)) {
         String s = String.valueOf(o);
         return s.isEmpty() ? Collections.emptyList() : Collections.singletonList(s);
      } else {
         List<String> out = new ArrayList<>();

         for (Object x : (List)o) {
            out.add(String.valueOf(x));
         }

         return out;
      }
   }

   static MenuDef load(String id, File file, boolean builtin, YamlConfiguration yaml, ConfigurationSection defaultTexts, Logger log) {
      MenuDef m = new MenuDef(id, file, builtin, yaml);
      String where = (builtin ? "menus/" : "shops/") + file.getName();
      m.enabled = yaml.getBoolean("enabled", true);
      m.title = yaml.getString("title", yaml.getString("menu_title", m.title));
      String glyph = yaml.getString("skin.glyph", "");
      if (glyph.length() == 1 && glyph.charAt(0) >= '\ue000' && glyph.charAt(0) <= '\uf6ff') {
         m.skinGlyph = glyph;
      }

      m.skinFormat = Math.max(1, yaml.getInt("skin.format", 1));
      String font = yaml.getString("skin.font", "");
      if (m.skinGlyph != null && font.matches("[a-z0-9_.-]{1,32}:[a-z0-9_./-]{1,64}")) {
         m.skinFont = font;
      }
      String window = null;
      if (yaml.isSet("type") && !"CHEST".equalsIgnoreCase(yaml.getString("type"))) {
         window = windowOf(yaml.getString("type"));
         if (window == null) {
            log.warning(where + ": type " + yaml.getString("type") + " is not supported, using a chest (rows / size). Types: CHEST, HOPPER, DROPPER, FURNACE, WORKBENCH, BREWING, ANVIL.");
         }
      }

      int size = yaml.isSet("rows") ? yaml.getInt("rows") * 9 : yaml.getInt("size", 27);
      if (size < 9) {
         size = 9;
      }

      if (size > 54) {
         size = 54;
      }

      if (size % 9 != 0) {
         size = (size / 9 + 1) * 9;
      }

      m.size = size;
      if (window != null) {
         m.window = window;
         m.size = windowSize(window);
         // the anvil is the game's own (it reads what the player types): it is opened apart, without an InventoryType here
         if (!"anvil".equals(window)) {
            try {
               m.type = InventoryType.valueOf(windowType(window));
            } catch (IllegalArgumentException var30) {
               m.window = null;
               m.size = size;
            }
         }

         m.inputActions = list(yaml, "input-actions", "input_actions");
      }
      m.permission = blank(first(yaml, "open-permission", "menu_permission", "permission"));
      m.openRequirements = list(yaml, "open-requirements", "open_requirements", "open_requirement");
      m.openActions = list(yaml, "open-actions", "open_commands", "open_actions");
      m.denyActions = list(yaml, "deny-actions", "deny_commands", "deny_actions");
      m.openCommands = list(yaml, "open-commands", "open_command", "commands");
      if (defaultTexts != null) {
         for (String k : defaultTexts.getKeys(true)) {
            if (!defaultTexts.isConfigurationSection(k)) {
               m.texts.put(k, defaultTexts.get(k));
            }
         }
      }

      ConfigurationSection ts = yaml.getConfigurationSection("texts");
      if (ts != null) {
         for (String kx : ts.getKeys(true)) {
            if (!ts.isConfigurationSection(kx)) {
               m.texts.put(kx, ts.get(kx));
            }
         }
      }

      int order = 0;

      for (String section : new String[]{"elements", "items"}) {
         ConfigurationSection items = yaml.getConfigurationSection(section);
         if (items != null) {
            for (String key : items.getKeys(false)) {
               ConfigurationSection s = items.getConfigurationSection(key);
               if (s != null && !m.items.containsKey(key)) {
                  MenuItem it = MenuItem.read(key, s, section.equals("elements"), where + " > " + key, log);
                  it.order = order++;
                  it.slots = slots(s, m.size, log, where + " > " + key);
                  m.items.put(key, it);
                  if (it.update) {
                     m.hasUpdating = true;
                  }

                  if (it.product != null) {
                     m.hasProducts = true;
                     it.product.ref = id + "." + key;
                  }

                  for (int n : it.pages) {
                     if (n > m.pages) {
                        m.pages = n;
                     }
                  }

                  if (s.getBoolean("rotating", false)) {
                     m.rotating.add(it);
                  } else {
                     for (int slot : it.slots) {
                        m.slots.computeIfAbsent(slot, x -> new ArrayList<>()).add(it);
                     }
                  }
               }
            }
         }
      }

      ConfigurationSection rot = yaml.getConfigurationSection("rotation");
      if (rot != null) {
         m.rotationSlots = slots(rot, m.size, log, where + " > rotation");
         m.rotationReset = rot.getString("reset", "daily").toLowerCase(java.util.Locale.ROOT);
      }

      Comparator<MenuItem> cmp = Comparator.<MenuItem>comparingInt(i -> i.priority).thenComparingInt(i -> i.order);

      for (List<MenuItem> l : m.slots.values()) {
         l.sort(cmp);
      }

      List<?> decos = yaml.getList("decorations");
      if (decos != null) {
         int idx = 0;

         for (Object o : decos) {
            if (o instanceof Map) {
               MenuDef.Deco d = readDeco((Map<?, ?>)o, m.size, where + " > decorations");
               d.index = idx++;
               m.decorations.add(d);
            }
         }
      }

      return m;
   }

   /** The skin window of a menu type (HOPPER, DROPPER, DISPENSER, FURNACE, WORKBENCH, CRAFTING, BREWING, ANVIL), null when unknown. */
   static String windowOf(String type) {
      switch (type == null ? "" : type.trim().toUpperCase(java.util.Locale.ROOT)) {
         case "HOPPER":
            return "hopper";
         case "DROPPER":
         case "DISPENSER":
            return "dropper";
         case "FURNACE":
            return "furnace";
         case "WORKBENCH":
         case "CRAFTING":
         case "CRAFTING_TABLE":
            return "crafting";
         case "BREWING":
         case "BREWING_STAND":
            return "brewing";
         case "ANVIL":
            return "anvil";
         default:
            return null;
      }
   }

   static String windowType(String window) {
      switch (window) {
         case "hopper":
            return "HOPPER";
         case "dropper":
            return "DROPPER";
         case "furnace":
            return "FURNACE";
         case "crafting":
            return "WORKBENCH";
         case "brewing":
            return "BREWING";
         default:
            return "ANVIL";
      }
   }

   /** Slots of each window: hopper 5, dropper 9, furnace 3 (in, fuel, out), crafting 10 (0 = result, 1-9 the grid), brewing 5, anvil 3. */
   static int windowSize(String window) {
      switch (window) {
         case "hopper":
         case "brewing":
            return 5;
         case "dropper":
            return 9;
         case "crafting":
            return 10;
         default:
            return 3;
      }
   }

   public String window() {
      return this.window;
   }

   static MenuDef.Deco readDeco(Map<?, ?> map, int size, String where) {
      MenuDef.Deco d = new MenuDef.Deco();
      d.slots = parseSlots(map.get("slots"), size);
      if (map.containsKey("slot")) {
         d.slots.addAll(parseSlots(map.get("slot"), size));
      }

      Object item = map.get("item");
      if (item instanceof ItemStack) {
         d.item = (ItemStack)item;
      }

      MenuDef.MemoryMap mm = new MenuDef.MemoryMap((Map<String, Object>)map);
      d.spec = ItemSpec.of(mm.section(), where);
      Object ao = map.get("admin-only");
      d.adminOnly = ao instanceof Boolean && (Boolean)ao;
      Object a = map.get("actions");
      if (a instanceof List) {
         for (Object x : (List)a) {
            d.actions.add(String.valueOf(x));
         }
      }

      return d;
   }

   /**
    * The offers of now: the same on every server and for every player, without storing anything (the period is
    * the seed), and new ones when the period changes (daily, weekly, 12h...).
    */
   synchronized List<MenuItem> rotationNow() {
      if (this.rotating.isEmpty() || this.rotationSlots.isEmpty()) {
         return Collections.emptyList();
      }

      String period = Purchase.period(this.rotationReset);
      if (!period.equals(this.chosenPeriod)) {
         List<MenuItem> all = new ArrayList<>(this.rotating);
         all.sort(Comparator.comparingInt(i -> i.order));
         Collections.shuffle(all, new java.util.Random((this.id + "|" + period).hashCode()));
         this.chosen = all.subList(0, Math.min(this.rotationSlots.size(), all.size()));
         this.chosenPeriod = period;
      }

      return this.chosen;
   }

   static List<Integer> slots(ConfigurationSection s, int size, Logger log, String where) {
      TreeSet<Integer> out = new TreeSet<>();

      for (String key : new String[]{"slots", "slot"}) {
         if (s.isSet(key)) {
            for (int i : parseSlots(s.get(key), 54)) {
               out.add(i);
            }
         }
      }

      List<Integer> list = new ArrayList<>(out);
      list.removeIf(ix -> ix < 0 || ix >= size);
      return list;
   }

   public static List<Integer> parseSlots(Object o, int size) {
      TreeSet<Integer> out = new TreeSet<>();
      if (o == null) {
         return new ArrayList<>();
      } else {
         if (o instanceof Number) {
            out.add(((Number)o).intValue());
         } else if (o instanceof List) {
            for (Object x : (List)o) {
               out.addAll(parseSlots(x, size));
            }
         } else {
            for (String part : String.valueOf(o).split(",")) {
               String p = part.trim();
               if (!p.isEmpty()) {
                  try {
                     int dash = p.indexOf(45, 1);
                     if (dash > 0) {
                        int a = Integer.parseInt(p.substring(0, dash).trim());
                        int b = Integer.parseInt(p.substring(dash + 1).trim());

                        for (int i = Math.min(a, b); i <= Math.max(a, b); i++) {
                           out.add(i);
                        }
                     } else {
                        out.add(Integer.parseInt(p));
                     }
                  } catch (NumberFormatException var12) {
                  }
               }
            }
         }

         out.removeIf(ix -> ix < 0 || ix >= size);
         return new ArrayList<>(out);
      }
   }

   public static String formatSlots(List<Integer> slots) {
      List<Integer> sorted = new ArrayList<>(new TreeSet<>(slots));
      StringBuilder sb = new StringBuilder();

      for (int i = 0; i < sorted.size(); i++) {
         int start = sorted.get(i);
         int end = start;

         while (i + 1 < sorted.size() && sorted.get(i + 1) == end + 1) {
            end = sorted.get(++i);
         }

         if (sb.length() > 0) {
            sb.append(',');
         }

         sb.append(start == end ? String.valueOf(start) : start + "-" + end);
      }

      return sb.toString();
   }

   static String first(ConfigurationSection s, String... keys) {
      for (String k : keys) {
         if (s.isSet(k)) {
            return s.getString(k);
         }
      }

      return null;
   }

   static List<String> list(ConfigurationSection s, String... keys) {
      for (String k : keys) {
         if (s.isList(k)) {
            return s.getStringList(k);
         }

         if (s.isString(k)) {
            String v = s.getString(k);
            return v != null && !v.isEmpty() ? Collections.singletonList(v) : Collections.emptyList();
         }
      }

      return Collections.emptyList();
   }

   static String blank(String s) {
      return s != null && !s.trim().isEmpty() ? s.trim() : null;
   }

   public static final class Deco {
      List<Integer> slots = new ArrayList<>();
      ItemSpec spec;
      ItemStack item;
      boolean adminOnly;
      List<String> actions = new ArrayList<>();
      int index;
   }

   static final class MemoryMap {
      private final Map<String, Object> map;

      MemoryMap(Map<String, Object> map) {
         this.map = map;
      }

      ConfigurationSection section() {
         YamlConfiguration y = new YamlConfiguration();

         for (Entry<String, Object> e : this.map.entrySet()) {
            if (e.getKey() != null && !e.getKey().equals("item")) {
               y.set(String.valueOf(e.getKey()), e.getValue());
            }
         }

         return y;
      }
   }
}
