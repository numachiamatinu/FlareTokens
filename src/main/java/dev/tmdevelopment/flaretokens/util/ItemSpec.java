package dev.tmdevelopment.flaretokens.util;

import dev.tmdevelopment.flaretokens.menu.SkinItems;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class ItemSpec {
   /** The short value of an admin menu item (Enabled, 1 tokens...), read by the settings home. */
   @SuppressWarnings("deprecation")
   /** hidden key of the value peeked from the lore (see ItemTags) */
   public static final String PEEK = "value";

   private static final Pattern PREFIX = Pattern.compile("^\\[([^]]*)]\\s*(.*)$");
   private String material = "STONE";
   private boolean materialSet;
   private int amount = 1;
   private String name;
   private List<String> lore = Collections.emptyList();
   private int data = -1;
   private int modelData;
   private String itemModel;
   private boolean hideTooltip;
   private int damage;
   private boolean glow;
   private String tooltipStyle;
   private String where = "config";

   public static ItemSpec of(ConfigurationSection s, String where) {
      ItemSpec spec = new ItemSpec();
      spec.where = where;
      if (s == null) {
         return spec;
      } else {
         spec.materialSet = s.isSet("material");
         spec.material = s.getString("material", "STONE");
         spec.amount = Math.max(1, Math.min(64, s.getInt("amount", 1)));
         if (s.isSet("display_name")) {
            spec.name = s.getString("display_name");
         } else if (s.isSet("display-name")) {
            spec.name = s.getString("display-name");
         } else if (s.isSet("name")) {
            spec.name = s.getString("name");
         }

         if (s.isList("lore")) {
            spec.lore = s.getStringList("lore");
         } else if (s.isString("lore")) {
            spec.lore = Collections.singletonList(s.getString("lore"));
         }

         if (s.isSet("data")) {
            spec.data = s.getInt("data");
         }

         spec.modelData = s.getInt("custom_model_data", s.getInt("custom-model-data", s.getInt("custom_model", s.getInt("model", 0))));
         if (spec.modelData == 0 && spec.data > 0 && Ver.atLeast(14)) {
            spec.modelData = spec.data;
         }

         spec.itemModel = s.getString("item_model", s.getString("item-model", null));
         spec.hideTooltip = s.getBoolean("hide_tooltip", s.getBoolean("hide-tooltip", false));
         spec.damage = s.getInt("damage", 0);
         spec.glow = s.getBoolean("glow", false);
         spec.tooltipStyle = s.getString("tooltip_style", s.getString("tooltip-style", null));
         return spec;
      }
   }

   public static ItemSpec simple(String material, String name, List<String> lore) {
      ItemSpec spec = new ItemSpec();
      spec.material = material;
      spec.materialSet = material != null;
      spec.name = name;
      spec.lore = lore == null ? Collections.emptyList() : lore;
      return spec;
   }

   public String name() {
      return this.name;
   }

   public String material() {
      return this.material;
   }

   public List<String> lore() {
      return this.lore;
   }

   public int amount() {
      return this.amount;
   }

   /** A tooltip style of visuals.yml (cheque) or any id of a resource pack (namespace:name); 1.21.2+. */
   public ItemSpec tooltipStyle(String value) {
      this.tooltipStyle = value;
      return this;
   }

   public ItemSpec glow(boolean value) {
      this.glow = value;
      return this;
   }

   public ItemSpec amount(int value) {
      this.amount = Math.max(1, Math.min(64, value));
      return this;
   }

   public boolean materialUnset() {
      return !this.materialSet;
   }

   public ItemStack build(UnaryOperator<String> resolve) {
      return this.build(resolve, true);
   }

   public ItemStack buildReal(UnaryOperator<String> resolve) {
      return this.build(resolve, false);
   }

   private ItemStack build(UnaryOperator<String> resolve, boolean menu) {
      if (resolve == null) {
         resolve = UnaryOperator.identity();
      }

      ItemStack item = this.base(resolve);
      item.setAmount(this.amount);
      if (this.damage > 0) {
         item.setDurability((short)this.damage);
      }

      if (!menu && this.name == null && this.lore.isEmpty() && this.modelData == 0 && this.itemModel == null && !this.glow && this.tooltipStyle == null) {
         return item;
      } else {
         ItemMeta meta = item.getItemMeta();
         if (meta == null) {
            return item;
         } else {
            if (this.name != null) {
               String shown = resolve.apply(this.name);
               // the short value of the lore (Enabled, 1 tokens, sqlite...) is kept on the item: the settings home
               // lists it next to the name
               Object[] peeked = TitleColors.peekAt(this.lore, resolve, 30);
               if (peeked != null) {
                  ItemTags.set(meta, PEEK, Text.item((String) peeked[0]));
               }

               if (shown.contains("{color")) {
                  // {color} / {color!} (bold): the admin menus' look, a title in the colour of the icon
                  shown = TitleColors.title(shown, this.material, null);
               }

               meta.setDisplayName(Text.item(shown));
            }

                        List<String> lines = this.name != null && this.name.contains("{color")
               ? TitleColors.layout(this.lore)
               : this.lore;
            if (!lines.isEmpty()) {
               List<String> out = new ArrayList<>(lines.size());

               for (String line : lines) {
                  String r = resolve.apply(line);

                  for (String part : r.split("\n", -1)) {
                     out.add(Text.item(part));
                  }
               }

               meta.setLore(out);
            }

            Compat.modelData(meta, this.modelData);
            Compat.itemModel(meta, this.itemModel);
            // always both marks: the model name for 1.21.2+ clients, the number for older clients (old servers, or ViaBackwards on a new one)
            if (this.modelData == 0 && "flare:empty".equals(this.itemModel)) {
               Compat.modelData(meta, 7770001);
            }

            if (this.tooltipStyle != null && !this.tooltipStyle.trim().isEmpty()) {
               dev.tmdevelopment.flaretokens.visual.Tooltips.apply(meta, this.tooltipStyle);
            }

            if (this.hideTooltip && menu) {
               Compat.hideTooltip(meta);
            }

            if (this.glow) {
               Compat.glow(item, meta);
            }

            if (menu) {
               Compat.hideFlags(meta);
            }

            item.setItemMeta(meta);
            return item;
         }
      }
   }

   private ItemStack base(UnaryOperator<String> resolve) {
      String mat = this.material == null ? "STONE" : this.material.trim();
      Matcher m = PREFIX.matcher(mat);
      String type = null;
      String value = mat;
      if (m.find()) {
         type = m.group(1).toLowerCase(Locale.ROOT);
         value = m.group(2).trim();
      } else {
         int c = mat.indexOf(58);
         if (c > 0) {
            String p = mat.substring(0, c).toLowerCase(Locale.ROOT);
            if (p.equals("head") || p.equals("texture") || p.equals("base64") || p.equals("player") || p.equals("ia")) {
               type = p.equals("player") ? "player_head" : p;
               value = mat.substring(c + 1).trim();
            }
         }
      }

      if (type == null) {
         return Materials.itemOrFallback(mat, this.data, this.where);
      } else {
         if (type.equals("head") && !looksLikeTexture(value)) {
            type = "player_head";
         }

         switch (type) {
            case "head":
            case "base64":
            case "texture":
               ItemStack headx = Materials.playerHead();
               if (headx == null) {
                  return Materials.itemOrFallback("STONE", -1, this.where);
               }

               ItemMeta meta = headx.getItemMeta();
               if (meta instanceof SkullMeta) {
                  Compat.setTexture((SkullMeta)meta, value);
                  headx.setItemMeta(meta);
               }

               return headx;
            case "player_head":
            case "player":
               ItemStack head = Materials.playerHead();
               if (head == null) {
                  return Materials.itemOrFallback("STONE", -1, this.where);
               }

               ItemMeta headMeta = head.getItemMeta();
               if (headMeta instanceof SkullMeta) {
                  setOwner((SkullMeta)headMeta, resolve.apply(value));
                  head.setItemMeta(headMeta);
               }

               return head;
            case "ia":
            case "itemsadder": {
               ItemStack it = itemsAdder(value);
               return it != null ? it : Materials.itemOrFallback("STONE", -1, this.where);
            }
            case "ie":
            case "executableitems": {
               ItemStack it = executableItem(value);
               return it != null ? it : Materials.itemOrFallback("STONE", -1, this.where);
            }
            case "potion":
               ItemStack potion = Materials.itemOrFallback("POTION", -1, this.where);
               ItemMeta potionMeta = potion.getItemMeta();
               PotionEffectType t = Compat.effect(value);
               if (potionMeta instanceof PotionMeta && t != null) {
                  ((PotionMeta)potionMeta).addCustomEffect(new PotionEffect(t, 20, 0), true);
                  potion.setItemMeta(potionMeta);
               }

               return potion;
            case "empty":
            case "air":
               return Materials.itemOrFallback("AIR", -1, this.where);
            default:
               return Materials.itemOrFallback(value, this.data, this.where);
         }
      }
   }

   static boolean looksLikeTexture(String v) {
      if (v == null) {
         return false;
      } else {
         String t = v.trim();
         return t.length() > 16 ? true : t.matches("[0-9a-f]{40,}");
      }
   }

   private static void setOwner(SkullMeta meta, String name) {
      if (name != null && !name.isEmpty()) {
         Player online = Bukkit.getPlayerExact(name);
         if (online == null || !Compat.copySkin(meta, online)) {
            if (Compat.skinLookups()) {
               if (online != null) {
                  try {
                     SkullMeta.class.getMethod("setOwningPlayer", OfflinePlayer.class).invoke(meta, online);
                     return;
                  } catch (Throwable var4) {
                  }
               }

               meta.setOwner(name);
            }
         }
      }
   }

   private static ItemStack itemsAdder(String id) {
      if (Bukkit.getPluginManager().getPlugin("ItemsAdder") == null) {
         return null;
      } else {
         try {
            Class<?> cs = Class.forName("dev.lone.itemsadder.api.CustomStack");
            Object stack = cs.getMethod("getInstance", String.class).invoke(null, id);
            return stack == null ? null : (ItemStack)cs.getMethod("getItemStack").invoke(stack);
         } catch (Throwable var3) {
            return null;
         }
      }
   }

   private static ItemStack executableItem(String id) {
      if (Bukkit.getPluginManager().getPlugin("ExecutableItems") == null) {
         return null;
      } else {
         try {
            Class<?> api = Class.forName("com.ssomar.score.api.executableitems.ExecutableItemsAPI");
            Object manager = api.getMethod("getExecutableItemsManager").invoke(null);
            Object opt = manager.getClass().getMethod("getExecutableItem", String.class).invoke(manager, id);
            if (opt instanceof Optional && ((Optional)opt).isPresent()) {
               Object ei = ((Optional)opt).get();
               return (ItemStack)ei.getClass().getMethod("buildItem", int.class, Optional.class).invoke(ei, 1, Optional.empty());
            } else {
               return null;
            }
         } catch (Throwable var5) {
            return null;
         }
      }
   }
}
