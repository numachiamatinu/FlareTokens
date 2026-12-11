package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.util.Ver;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class SkinItems {
   public static final String EMPTY_MODEL = "flare:empty";
   public static final int EMPTY_DATA = 7770001;
   private static boolean looked;
   private static Method hasModel;
   private static Method getModel;
   private static Method setModel;
   private static boolean fontLooked;
   private static Method setNameParts;
   private static Method setLoreParts;

   private SkinItems() {
   }

   private static void lookup() {
      if (!looked) {
         looked = true;

         try {
            hasModel = ItemMeta.class.getMethod("hasItemModel");
            getModel = ItemMeta.class.getMethod("getItemModel");
            setModel = ItemMeta.class.getMethod("setItemModel", NamespacedKey.class);
         } catch (Throwable var1) {
            setModel = null;
            getModel = null;
            hasModel = null;
         }
      }
   }

   public static boolean hasItemModel() {
      lookup();
      return setModel != null;
   }

   static ItemStack plain(ItemStack stack) {
      if (stack != null && stack.hasItemMeta()) {
         lookup();

         try {
            ItemMeta meta = stack.getItemMeta();
            boolean changed = false;
            if (setModel != null && (Boolean)hasModel.invoke(meta)) {
               Object k = getModel.invoke(meta);
               if (k != null && "flare:empty".equals(k.toString())) {
                  setModel.invoke(meta, null);
                  changed = true;
               }
            }

            try {
               if (meta.hasCustomModelData() && meta.getCustomModelData() == 7770001) {
                  meta.setCustomModelData(null);
                  changed = true;
               }
            } catch (Throwable var4) {
            }

            if (changed) {
               stack.setItemMeta(meta);
            }
         } catch (Throwable var5) {
         }

         return stack;
      } else {
         return stack;
      }
   }

   private static void lookupFont() {
      if (!fontLooked) {
         fontLooked = true;

         try {
            setNameParts = ItemMeta.class.getMethod("setDisplayNameComponent", BaseComponent[].class);
            setLoreParts = ItemMeta.class.getMethod("setLoreComponents", List.class);
         } catch (Throwable var1) {
            setNameParts = null;
            setLoreParts = null;
         }
      }
   }

   // a pack font needs a server that writes item texts as components and a client that reads the font file of the pack
   // (it ends with a "reference" to the game font, known from 1.20): older clients through ViaBackwards keep the normal letters
   static boolean canFont(Player player) {
      if (!Ver.atLeast(20)) {
         return false;
      } else {
         lookupFont();
         if (setNameParts == null) {
            return false;
         } else {
            try {
               if (Bukkit.getPluginManager().isPluginEnabled("ViaVersion")) {
                  Object api = Class.forName("com.viaversion.viaversion.api.Via").getMethod("getAPI").invoke(null);
                  Object v = api.getClass().getMethod("getPlayerVersion", UUID.class).invoke(api, player.getUniqueId());
                  if (v instanceof Integer && (Integer)v > 0 && (Integer)v < 763) {
                     return false;
                  }
               }
            } catch (Throwable var3) {
            }

            return true;
         }
      }
   }

   static ItemStack font(ItemStack stack, String font) {
      if (font != null && stack != null && stack.hasItemMeta()) {
         lookupFont();
         if (setNameParts == null) {
            return stack;
         } else {
            try {
               ItemMeta meta = stack.getItemMeta();
               boolean changed = false;
               if (meta.hasDisplayName()) {
                  setNameParts.invoke(meta, (Object)withFont(font, meta.getDisplayName()));
                  changed = true;
               }

               if (meta.hasLore() && setLoreParts != null) {
                  List<BaseComponent[]> lines = new ArrayList<>();

                  for (String line : meta.getLore()) {
                     lines.add(withFont(font, line));
                  }

                  setLoreParts.invoke(meta, lines);
                  changed = true;
               }

               if (changed) {
                  stack.setItemMeta(meta);
               }
            } catch (Throwable var6) {
            }

            return stack;
         }
      } else {
         return stack;
      }
   }

   // the same look the server gives to a legacy text: a coloured piece is not italic unless it asks for it
   private static BaseComponent[] withFont(String font, String legacy) {
      BaseComponent[] parts = TextComponent.fromLegacyText(legacy == null ? "" : legacy, null);

      for (BaseComponent c : parts) {
         c.setFont(font);
         if (c.getColorRaw() != null && c.isItalicRaw() == null) {
            c.setItalic(false);
         }
      }

      return parts;
   }

   static ItemStack carry(ItemStack stack) {
      // a firework star also where the server knows item models: a client older than 1.21.2 (through ViaBackwards) only reads the number
      if (stack != null && stack.hasItemMeta()) {
         try {
            ItemMeta meta = stack.getItemMeta();
            if (meta.hasCustomModelData() && meta.getCustomModelData() == 7770001) {
               Material m = Material.matchMaterial("FIREWORK_STAR");
               if (m != null) {
                  stack.setType(m);
                  stack.setItemMeta(meta);
               }
            }
         } catch (Throwable var3) {
         }

         return stack;
      } else {
         return stack;
      }
   }
}
