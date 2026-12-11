package dev.tmdevelopment.flaretokens.util;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Player.Spigot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffectType;

public final class Compat {
   private static final Pattern URL_IN_JSON = Pattern.compile("\"url\"\\s*:\\s*\"(https?://[^\"]+)\"");
   private static CommandMap commandMap;
   private static Method mainHandGet;
   private static Method mainHandSet;
   private static boolean handChecked;
   private static Method title5;
   private static boolean titleChecked;
   private static Object actionBarType;
   private static Method actionBarSend;
   private static boolean actionChecked;
   private static final Map<String, String> OLD_SOUNDS = new HashMap<>();
   private static Boolean skinLookups;
   private static Method openInventory;
   private static Method topInventory;
   private static Method setTitleMethod;
   private static boolean setTitleTried;
   private static final Pattern DYNAMIC_TITLE = Pattern.compile(
      "\\s*(?:(?:&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]|<[^<>]*>)\\s*)*\\([^()]*\\{(?:page|pages|period)\\}[^()]*\\)"
   );

   private Compat() {
   }

   public static CommandMap commandMap() {
      if (commandMap != null) {
         return commandMap;
      } else {
         try {
            Method m = Bukkit.getServer().getClass().getMethod("getCommandMap");
            commandMap = (CommandMap)m.invoke(Bukkit.getServer());
         } catch (Throwable var1) {
            throw new IllegalStateException("Can't reach the command map of this server", var1);
         }

         return commandMap;
      }
   }

   public static void syncCommands() {
      try {
         Method m = Bukkit.getServer().getClass().getDeclaredMethod("syncCommands");
         m.setAccessible(true);
         m.invoke(Bukkit.getServer());
      } catch (Throwable var3) {
      }

      try {
         Method update = Player.class.getMethod("updateCommands");

         for (Player p : Bukkit.getOnlinePlayers()) {
            update.invoke(p);
         }
      } catch (Throwable var4) {
      }
   }

   public static void removeKnown(Command command) {
      try {
         CommandMap map = commandMap();
         command.unregister(map);
         Map<String, Command> known = null;

         try {
            Method m = map.getClass().getMethod("getKnownCommands");
            known = (Map<String, Command>)m.invoke(map);
         } catch (NoSuchMethodException var7) {
            Class<?> c = map.getClass();

            while (c != null && known == null) {
               try {
                  Field f = c.getDeclaredField("knownCommands");
                  f.setAccessible(true);
                  known = (Map<String, Command>)f.get(map);
               } catch (NoSuchFieldException var6) {
                  c = c.getSuperclass();
               }
            }
         }

         if (known == null) {
            return;
         }

         Iterator<Entry<String, Command>> it = known.entrySet().iterator();

         while (it.hasNext()) {
            if (it.next().getValue() == command) {
               it.remove();
            }
         }
      } catch (Throwable var8) {
      }
   }

   public static OfflinePlayer knownPlayer(String name) {
      if (name == null) {
         return null;
      } else {
         Player online = Bukkit.getPlayerExact(name);
         if (online != null) {
            return online;
         } else {
            try {
               for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
                  if (op.getName() != null && op.getName().equalsIgnoreCase(name)) {
                     return op;
                  }
               }
            } catch (Throwable var6) {
            }

            return null;
         }
      }
   }

   private static void handMethods() {
      if (!handChecked) {
         handChecked = true;

         try {
            Class<?> inv = PlayerInventory.class;
            mainHandGet = inv.getMethod("getItemInMainHand");
            mainHandSet = inv.getMethod("setItemInMainHand", ItemStack.class);
         } catch (Throwable var1) {
         }
      }
   }

   public static ItemStack hand(Player p) {
      handMethods();

      try {
         if (mainHandGet != null) {
            return (ItemStack)mainHandGet.invoke(p.getInventory());
         }
      } catch (Throwable var2) {
      }

      return p.getItemInHand();
   }

   public static void setHand(Player p, ItemStack item) {
      handMethods();

      try {
         if (mainHandSet != null) {
            mainHandSet.invoke(p.getInventory(), item);
            return;
         }
      } catch (Throwable var3) {
      }

      p.setItemInHand(item);
   }

   public static boolean isMainHand(Object event) {
      try {
         Object hand = event.getClass().getMethod("getHand").invoke(event);
         return hand == null || "HAND".equals(hand.toString());
      } catch (Throwable var2) {
         return true;
      }
   }

   public static void title(Player p, String title, String subtitle, int in, int stay, int out) {
      if (!titleChecked) {
         titleChecked = true;

         try {
            title5 = Player.class.getMethod("sendTitle", String.class, String.class, int.class, int.class, int.class);
         } catch (Throwable var11) {
         }
      }

      String t = title != null && !title.isEmpty() ? title : " ";
      String s = subtitle == null ? "" : subtitle;

      try {
         if (title5 != null) {
            title5.invoke(p, t, s, in, stay, out);
            return;
         }
      } catch (Throwable var10) {
      }

      try {
         p.sendTitle(t, s);
      } catch (Throwable var9) {
      }
   }

   public static void actionBar(Player p, String legacyText) {
      if (!actionChecked) {
         actionChecked = true;

         try {
            Class<?> type = Class.forName("net.md_5.bungee.api.ChatMessageType");
            actionBarType = type.getField("ACTION_BAR").get(null);
            actionBarSend = Spigot.class.getMethod("sendMessage", type, BaseComponent[].class);
         } catch (Throwable var4) {
         }
      }

      try {
         if (actionBarSend != null) {
            BaseComponent[] parts = TextComponent.fromLegacyText(legacyText);
            actionBarSend.invoke(p.spigot(), actionBarType, parts);
            return;
         }
      } catch (Throwable var3) {
      }

      legacyActionBar(p, legacyText);
   }

   private static void legacyActionBar(Player p, String text) {
      try {
         String pkg = Bukkit.getServer().getClass().getPackage().getName();
         String v = pkg.substring(pkg.lastIndexOf(46) + 1);
         String nms = "net.minecraft.server." + v + ".";
         Class<?> chatBase = Class.forName(nms + "IChatBaseComponent");
         Class<?> serializer = Class.forName(nms + "IChatBaseComponent$ChatSerializer");
         Object parts = TextComponent.fromLegacyText(text);
         String json = (String)Class.forName("net.md_5.bungee.chat.ComponentSerializer").getMethod("toString", BaseComponent[].class).invoke(null, parts);
         Object component = serializer.getMethod("a", String.class).invoke(null, json);
         Class<?> packetClass = Class.forName(nms + "PacketPlayOutChat");
         Object packet = packetClass.getConstructor(chatBase, byte.class).newInstance(component, (byte)2);
         Object handle = p.getClass().getMethod("getHandle").invoke(p);
         Object connection = handle.getClass().getField("playerConnection").get(handle);
         connection.getClass().getMethod("sendPacket", Class.forName(nms + "Packet")).invoke(connection, packet);
      } catch (Throwable var14) {
      }
   }

   public static void sound(Player p, String name, float volume, float pitch) {
      if (name != null && !name.trim().isEmpty() && !name.equalsIgnoreCase("none")) {
         String n = name.trim();
         Location loc = p.getLocation();
         if (n.indexOf(46) < 0 && n.indexOf(58) < 0) {
            String key = n.toUpperCase(Locale.ROOT);
            Object sound = soundField(key);
            if (sound == null && !Ver.atLeast(9)) {
               sound = soundField(OLD_SOUNDS.getOrDefault(key, key));
            }

            if (sound != null) {
               try {
                  Player.class.getMethod("playSound", Location.class, Sound.class, float.class, float.class).invoke(p, loc, sound, volume, pitch);
                  return;
               } catch (Throwable var10) {
               }
            }

            n = key.toLowerCase(Locale.ROOT).replace('_', '.');
         }

         try {
            p.playSound(loc, n, volume, pitch);
         } catch (Throwable var9) {
         }
      }
   }

   private static Object soundField(String name) {
      try {
         return Sound.class.getField(name).get(null);
      } catch (Throwable var2) {
         return null;
      }
   }

   public static PotionEffectType effect(String name) {
      if (name == null) {
         return null;
      } else {
         String n = name.trim();
         PotionEffectType t = PotionEffectType.getByName(n.toUpperCase(Locale.ROOT));
         if (t != null) {
            return t;
         } else {
            try {
               Class<?> nk = Class.forName("org.bukkit.NamespacedKey");
               Object key = nk.getMethod("minecraft", String.class).invoke(null, n.toLowerCase(Locale.ROOT));
               return (PotionEffectType)PotionEffectType.class.getMethod("getByKey", nk).invoke(null, key);
            } catch (Throwable var5) {
               return null;
            }
         }
      }
   }

   public static void glow(ItemStack item, ItemMeta meta) {
      try {
         Method m = ItemMeta.class.getMethod("setEnchantmentGlintOverride", Boolean.class);
         m.invoke(meta, Boolean.TRUE);
      } catch (Throwable var3) {
         Enchantment e = enchant("unbreaking", "DURABILITY");
         if (e == null) {
            e = enchant("luck_of_the_sea", "LUCK");
         }

         if (e != null) {
            meta.addEnchant(e, 1, true);
            meta.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_ENCHANTS});
         }
      }
   }

   private static Enchantment enchant(String key, String oldName) {
      try {
         Class<?> nk = Class.forName("org.bukkit.NamespacedKey");
         Object k = nk.getMethod("minecraft", String.class).invoke(null, key);
         Object e = Enchantment.class.getMethod("getByKey", nk).invoke(null, k);
         if (e != null) {
            return (Enchantment)e;
         }
      } catch (Throwable var6) {
      }

      try {
         return Enchantment.getByName(oldName);
      } catch (Throwable var5) {
         return null;
      }
   }

   public static void modelData(ItemMeta meta, int value) {
      if (value > 0) {
         try {
            ItemMeta.class.getMethod("setCustomModelData", Integer.class).invoke(meta, value);
         } catch (Throwable var3) {
         }
      }
   }

   private static java.lang.reflect.Method legacyGetItem;
   private static boolean legacyLooked;

   /** Material.isItem() exists only from 1.13; before that CraftMagicNumbers.getItem(material) is null for blocks that are not items. */
   public static boolean isItem(org.bukkit.Material m) {
      if (m == null || m.name().equals("AIR")) {
         return false;
      }
      try {
         return m.isItem();
      } catch (Throwable ignored) {
      }
      try {
         if (!legacyLooked) {
            legacyLooked = true;
            String pkg = org.bukkit.Bukkit.getServer().getClass().getPackage().getName();
            legacyGetItem = Class.forName(pkg + ".util.CraftMagicNumbers").getMethod("getItem", org.bukkit.Material.class);
         }
         return legacyGetItem == null || legacyGetItem.invoke(null, m) != null;
      } catch (Throwable ignored) {
         return true;
      }
   }

   public static void itemModel(ItemMeta meta, String id) {
      if (id != null && !id.isEmpty()) {
         try {
            NamespacedKey key = NamespacedKey.fromString(id.toLowerCase(Locale.ROOT));
            if (key != null) {
               ItemMeta.class.getMethod("setItemModel", NamespacedKey.class).invoke(meta, key);
            }
         } catch (Throwable var3) {
         }
      }
   }

   public static void hideTooltip(ItemMeta meta) {
      try {
         ItemMeta.class.getMethod("setHideTooltip", boolean.class).invoke(meta, true);
      } catch (Throwable var2) {
      }
   }

   public static void hideFlags(ItemMeta meta) {
      for (ItemFlag f : ItemFlag.values()) {
         String n = f.name();
         if (n.equals("HIDE_ATTRIBUTES") || n.equals("HIDE_POTION_EFFECTS") || n.equals("HIDE_ADDITIONAL_TOOLTIP") || n.equals("HIDE_UNBREAKABLE")) {
            try {
               meta.addItemFlags(new ItemFlag[]{f});
            } catch (Throwable var7) {
            }
         }
      }
   }

   public static boolean skinLookups() {
      if (skinLookups != null) {
         return skinLookups;
      } else {
         boolean ok = Bukkit.getOnlineMode();
         if (!ok) {
            try {
               ok = Bukkit.spigot().getConfig().getBoolean("settings.bungeecord", false);
            } catch (Throwable var3) {
            }
         }

         if (!ok) {
            File paper = new File("config", "paper-global.yml");
            File old = new File("paper.yml");
            if (paper.isFile()) {
               ok = YamlConfiguration.loadConfiguration(paper).getBoolean("proxies.velocity.enabled", false);
            }

            if (!ok && old.isFile()) {
               ok = YamlConfiguration.loadConfiguration(old).getBoolean("settings.velocity-support.enabled", false);
            }
         }

         skinLookups = ok;
         return ok;
      }
   }

   public static boolean copySkin(SkullMeta meta, Player p) {
      try {
         Class<?> type = Class.forName("org.bukkit.profile.PlayerProfile");
         Object profile = Player.class.getMethod("getPlayerProfile").invoke(p);
         if (!type.isInstance(profile)) {
            return false;
         } else {
            Object textures = type.getMethod("getTextures").invoke(profile);
            if (Boolean.TRUE.equals(Class.forName("org.bukkit.profile.PlayerTextures").getMethod("isEmpty").invoke(textures))) {
               return false;
            } else {
               SkullMeta.class.getMethod("setOwnerProfile", type).invoke(meta, profile);
               return true;
            }
         }
      } catch (Throwable var5) {
         return false;
      }
   }

   public static void setTexture(SkullMeta meta, String base64) {
      UUID id = UUID.nameUUIDFromBytes(base64.getBytes(StandardCharsets.UTF_8));

      try {
         String url = textureUrl(base64);
         if (url != null) {
            Method create = Bukkit.class.getMethod("createPlayerProfile", UUID.class, String.class);
            Object profile = create.invoke(null, id, "FlareHead");
            Object textures = Class.forName("org.bukkit.profile.PlayerProfile").getMethod("getTextures").invoke(profile);
            Class.forName("org.bukkit.profile.PlayerTextures").getMethod("setSkin", URL.class).invoke(textures, new URL(url));
            Class.forName("org.bukkit.profile.PlayerProfile")
               .getMethod("setTextures", Class.forName("org.bukkit.profile.PlayerTextures"))
               .invoke(profile, textures);
            Method set = SkullMeta.class.getMethod("setOwnerProfile", Class.forName("org.bukkit.profile.PlayerProfile"));
            set.invoke(meta, profile);
            return;
         }
      } catch (Throwable var12) {
      }

      try {
         Class<?> gp = Class.forName("com.mojang.authlib.GameProfile");
         Class<?> prop = Class.forName("com.mojang.authlib.properties.Property");
         Object profile = gp.getConstructor(UUID.class, String.class).newInstance(id, "FlareHead");
         Object props = gp.getMethod("getProperties").invoke(profile);
         Object property = prop.getConstructor(String.class, String.class).newInstance("textures", base64);
         props.getClass().getMethod("put", Object.class, Object.class).invoke(props, "textures", property);

         try {
            Method set = meta.getClass().getDeclaredMethod("setProfile", gp);
            set.setAccessible(true);
            set.invoke(meta, profile);
         } catch (NoSuchMethodException var10) {
            Field f = meta.getClass().getDeclaredField("profile");
            f.setAccessible(true);
            f.set(meta, profile);
         }
      } catch (Throwable var11) {
      }
   }

   public static String describeHead(SkullMeta meta) {
      try {
         Field f = meta.getClass().getDeclaredField("profile");
         f.setAccessible(true);
         Object profile = f.get(meta);
         if (profile != null && profile.getClass().getName().equals("com.mojang.authlib.GameProfile")) {
            Object props = profile.getClass().getMethod("getProperties").invoke(profile);
            Object list = props.getClass().getMethod("get", Object.class).invoke(props, "textures");

            for (Object prop : (Iterable)list) {
               String v;
               try {
                  v = (String)prop.getClass().getMethod("value").invoke(prop);
               } catch (NoSuchMethodException var11) {
                  v = (String)prop.getClass().getMethod("getValue").invoke(prop);
               }

               if (v != null && !v.isEmpty()) {
                  return "texture:" + v;
               }
            }
         }
      } catch (Throwable var12) {
      }

      try {
         Object profile = SkullMeta.class.getMethod("getOwnerProfile").invoke(meta);
         if (profile != null) {
            Object textures = Class.forName("org.bukkit.profile.PlayerProfile").getMethod("getTextures").invoke(profile);
            Object skin = Class.forName("org.bukkit.profile.PlayerTextures").getMethod("getSkin").invoke(textures);
            if (skin != null) {
               String json = "{\"textures\":{\"SKIN\":{\"url\":\"" + skin + "\"}}}";
               return "texture:" + Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
            }

            Object name = Class.forName("org.bukkit.profile.PlayerProfile").getMethod("getName").invoke(profile);
            if (name != null && !"FlareHead".equals(name)) {
               return "head:" + name;
            }
         }
      } catch (Throwable var10) {
      }

      try {
         String owner = meta.getOwner();
         if (owner != null && !owner.isEmpty() && !"FlareHead".equals(owner)) {
            return "head:" + owner;
         }
      } catch (Throwable var9) {
      }

      return null;
   }

   public static boolean setData(Plugin plugin, ItemMeta meta, String key, String value) {
      try {
         Object k = Class.forName("org.bukkit.NamespacedKey").getConstructor(Plugin.class, String.class).newInstance(plugin, key);
         Class<?> holder = Class.forName("org.bukkit.persistence.PersistentDataHolder");
         Class<?> container = Class.forName("org.bukkit.persistence.PersistentDataContainer");
         Object pdc = holder.getMethod("getPersistentDataContainer").invoke(meta);
         Class<?> type = Class.forName("org.bukkit.persistence.PersistentDataType");
         Object string = type.getField("STRING").get(null);
         if (value == null) {
            container.getMethod("remove", k.getClass()).invoke(pdc, k);
         } else {
            container.getMethod("set", k.getClass(), type, Object.class).invoke(pdc, k, string, value);
         }

         return true;
      } catch (Throwable var10) {
         return false;
      }
   }

   public static String getData(Plugin plugin, ItemMeta meta, String key) {
      try {
         Object k = Class.forName("org.bukkit.NamespacedKey").getConstructor(Plugin.class, String.class).newInstance(plugin, key);
         Class<?> holder = Class.forName("org.bukkit.persistence.PersistentDataHolder");
         Class<?> container = Class.forName("org.bukkit.persistence.PersistentDataContainer");
         Object pdc = holder.getMethod("getPersistentDataContainer").invoke(meta);
         Class<?> type = Class.forName("org.bukkit.persistence.PersistentDataType");
         Object string = type.getField("STRING").get(null);
         Object v = container.getMethod("get", k.getClass(), type).invoke(pdc, k, string);
         return v == null ? null : String.valueOf(v);
      } catch (Throwable var10) {
         return null;
      }
   }

   public static boolean hasGlow(ItemMeta meta) {
      try {
         Object o = ItemMeta.class.getMethod("getEnchantmentGlintOverride").invoke(meta);
         if (Boolean.TRUE.equals(o)) {
            return true;
         }
      } catch (Throwable var2) {
      }

      return meta.hasEnchants();
   }

   public static int modelData(ItemMeta meta) {
      try {
         if ((Boolean)ItemMeta.class.getMethod("hasCustomModelData").invoke(meta)) {
            return (Integer)ItemMeta.class.getMethod("getCustomModelData").invoke(meta);
         }
      } catch (Throwable var2) {
      }

      return 0;
   }

   private static String textureUrl(String base64) {
      try {
         String json = new String(Base64.getDecoder().decode(base64.trim()), StandardCharsets.UTF_8);
         Matcher m = URL_IN_JSON.matcher(json);
         return m.find() ? m.group(1) : null;
      } catch (Throwable var3) {
         return null;
      }
   }

   public static InventoryHolder topHolder(Player p) {
      try {
         if (topInventory == null) {
            openInventory = HumanEntity.class.getMethod("getOpenInventory");
            topInventory = Class.forName("org.bukkit.inventory.InventoryView").getMethod("getTopInventory");
         }

         Object view = openInventory.invoke(p);
         Object top = view == null ? null : topInventory.invoke(view);
         return top instanceof Inventory ? ((Inventory)top).getHolder() : null;
      } catch (Throwable var3) {
         return null;
      }
   }

   public static boolean canRetitle() {
      if (!setTitleTried) {
         setTitleTried = true;

         try {
            setTitleMethod = InventoryView.class.getMethod("setTitle", String.class);
         } catch (Throwable var1) {
            setTitleMethod = null;
         }
      }

      return setTitleMethod != null;
   }

   public static void retitle(Player player, String legacy) {
      if (canRetitle()) {
         try {
            Object view = player.getOpenInventory();
            if (view != null) {
               setTitleMethod.invoke(view, legacy);
            }
         } catch (Throwable var3) {
         }
      }
   }

   // ---------------------------------------------------------------- the game's own anvil (it reads the words a player types)
   // Everything by reflection: InventoryView is a class before 1.21 and an interface after, MenuType exists from 1.21.4.

   /** Opens a real anvil with that title and gives back its top inventory, or null when the server cannot. */
   public static Inventory openAnvil(Player player, String legacyTitle) {
      Object view = null;

      try {
         // 1.21.4+: MenuType.ANVIL.create(player, title), then openInventory(view)
         Class<?> menuType = Class.forName("org.bukkit.inventory.MenuType");
         Object anvil = menuType.getField("ANVIL").get(null);
         Method create = null;

         for (Method m : anvil.getClass().getMethods()) {
            if (m.getName().equals("create") && m.getParameterCount() == 2 && m.getParameterTypes()[1] == String.class) {
               create = m;
            }
         }

         if (create != null) {
            view = create.invoke(anvil, player, legacyTitle);
            Method open = null;

            for (Method m : HumanEntity.class.getMethods()) {
               if (m.getName().equals("openInventory") && m.getParameterCount() == 1 && m.getParameterTypes()[0].getSimpleName().equals("InventoryView")) {
                  open = m;
               }
            }

            if (open == null) {
               view = null;
            } else {
               open.invoke(player, view);
            }
         }
      } catch (Throwable var8) {
         view = null;
      }

      if (view == null) {
         try {
            // Paper before 1.21.4: openAnvil(location, force), then the title
            Method m = HumanEntity.class.getMethod("openAnvil", Location.class, boolean.class);
            view = m.invoke(player, null, true);
            if (view != null) {
               retitle(player, legacyTitle);
            }
         } catch (Throwable var7) {
            view = null;
         }
      }

      if (view == null) {
         return null;
      } else {
         try {
            Object top = view.getClass().getMethod("getTopInventory").invoke(view);
            return top instanceof Inventory ? (Inventory)top : null;
         } catch (Throwable var6) {
            return null;
         }
      }
   }

   /** The words typed in an anvil (AnvilView on 1.21+, AnvilInventory before), or "". */
   public static String anvilText(Object event) {
      for (String holder : new String[]{"getView", "getInventory"}) {
         try {
            Object o = event.getClass().getMethod(holder).invoke(event);
            Object t = o.getClass().getMethod("getRenameText").invoke(o);
            if (t instanceof String) {
               return (String)t;
            }
         } catch (Throwable var5) {
         }
      }

      return "";
   }

   /** No level cost on the anvil of a menu (no "Too expensive!"). */
   public static void anvilFree(Object event) {
      for (String holder : new String[]{"getView", "getInventory"}) {
         try {
            Object o = event.getClass().getMethod(holder).invoke(event);
            o.getClass().getMethod("setRepairCost", int.class).invoke(o, 0);
         } catch (Throwable var4) {
         }
      }
   }

   public static String withoutCounters(String title) {
      return DYNAMIC_TITLE.matcher(title).replaceAll("");
   }

   public static String menuTitle(String legacy) {
      if (!Ver.atLeast(9) && legacy.length() > 32) {
         String compact = compactLegacy(legacy);
         if (compact.length() <= 32) {
            return compact;
         } else {
            String first = leadingCodes(compact);
            String single = first + compact.replaceAll("§.", "");
            return cut(single.length() <= 32 ? single : compact, 32);
         }
      } else {
         return legacy;
      }
   }

   static String compactLegacy(String s) {
      StringBuilder out = new StringBuilder(s.length());
      char color = 0;
      char shownColor = 0;
      StringBuilder fmt = new StringBuilder();
      String shownFmt = "";
      boolean started = false;

      for (int i = 0; i < s.length(); i++) {
         char c = s.charAt(i);
         if (c == 167 && i + 1 < s.length()) {
            char k = Character.toLowerCase(s.charAt(++i));
            if ((k < '0' || k > '9') && (k < 'a' || k > 'f')) {
               if (k == 'r') {
                  color = 0;
                  fmt.setLength(0);
               } else if ("klmno".indexOf(k) >= 0 && fmt.indexOf(String.valueOf(k)) < 0) {
                  fmt.append(k);
               }
            } else {
               color = k;
               fmt.setLength(0);
            }
         } else {
            String f = fmt.toString();
            boolean same = color == shownColor && f.equals(shownFmt);
            if (c == ' ' && started && f.equals(shownFmt) && f.indexOf(109) < 0 && f.indexOf(110) < 0) {
               same = true;
            }

            if (!same || !started && (color != 0 || !f.isEmpty())) {
               if (started && color == shownColor && f.startsWith(shownFmt)) {
                  for (char x : f.substring(shownFmt.length()).toCharArray()) {
                     out.append('§').append(x);
                  }
               } else {
                  if (color != 0 || started) {
                     out.append('§').append(color == 0 ? 'r' : color);
                  }

                  for (char x : f.toCharArray()) {
                     out.append('§').append(x);
                  }
               }

               shownColor = color;
               shownFmt = f;
            }

            started = true;
            out.append(c);
         }
      }

      return out.toString();
   }

   private static String leadingCodes(String s) {
      int i = 0;

      while (i + 1 < s.length() && s.charAt(i) == 167) {
         i += 2;
      }

      return s.substring(0, i);
   }

   private static String cut(String s, int max) {
      if (s.length() <= max) {
         return s;
      } else {
         String t = s.substring(0, max);
         if (t.endsWith("§")) {
            t = t.substring(0, max - 1);
         }

         return t;
      }
   }

   static {
      OLD_SOUNDS.put("ENTITY_EXPERIENCE_ORB_PICKUP", "ORB_PICKUP");
      OLD_SOUNDS.put("ENTITY_PLAYER_LEVELUP", "LEVEL_UP");
      OLD_SOUNDS.put("UI_BUTTON_CLICK", "CLICK");
      OLD_SOUNDS.put("BLOCK_NOTE_BLOCK_PLING", "NOTE_PLING");
      OLD_SOUNDS.put("BLOCK_NOTE_PLING", "NOTE_PLING");
      OLD_SOUNDS.put("ENTITY_VILLAGER_NO", "VILLAGER_NO");
      OLD_SOUNDS.put("ENTITY_VILLAGER_YES", "VILLAGER_YES");
      OLD_SOUNDS.put("ENTITY_ITEM_PICKUP", "ITEM_PICKUP");
      OLD_SOUNDS.put("BLOCK_CHEST_OPEN", "CHEST_OPEN");
      OLD_SOUNDS.put("ENTITY_ENDERMAN_TELEPORT", "ENDERMAN_TELEPORT");
   }
}
