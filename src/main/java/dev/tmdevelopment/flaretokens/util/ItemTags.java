package dev.tmdevelopment.flaretokens.util;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Small hidden texts on menu items (the value shown on the home of the settings, the coloured symbol). From 1.14 they
 * are kept in the item itself; before, where items have no place for them, in memory next to the item's name. The
 * NamespacedKey and PersistentData classes are only touched through reflection, so 1.8 - 1.13 never load them.
 */
public final class ItemTags {
   private static final Map<String, String> OLD = new ConcurrentHashMap<>();
   private static volatile boolean tried;
   private static Object stringType;
   private static Method getContainer;
   private static Method set;
   private static Method get;
   private static java.lang.reflect.Constructor<?> keyOf;

   private ItemTags() {
   }

   private static boolean modern() {
      if (!tried) {
         synchronized (ItemTags.class) {
            if (!tried) {
               try {
                  Class<?> nk = Class.forName("org.bukkit.NamespacedKey");
                  Class<?> holder = Class.forName("org.bukkit.persistence.PersistentDataHolder");
                  Class<?> container = Class.forName("org.bukkit.persistence.PersistentDataContainer");
                  Class<?> type = Class.forName("org.bukkit.persistence.PersistentDataType");
                  stringType = type.getField("STRING").get(null);
                  getContainer = holder.getMethod("getPersistentDataContainer");
                  set = container.getMethod("set", nk, type, Object.class);
                  get = container.getMethod("get", nk, type);
                  keyOf = nk.getConstructor(String.class, String.class);
               } catch (Throwable e) {
                  getContainer = null;
               }

               tried = true;
            }
         }
      }

      return getContainer != null;
   }

   public static void set(ItemMeta meta, String key, String value) {
      if (meta == null || value == null) {
         return;
      }

      if (modern()) {
         try {
            set.invoke(getContainer.invoke(meta), keyOf.newInstance("flaretokens", key), stringType, value);
            return;
         } catch (Throwable ignored) {
         }
      }

      if (meta.hasDisplayName()) {
         if (OLD.size() > 4000) {
            OLD.clear();
         }

         OLD.put(key + "|" + meta.getDisplayName(), value);
      }
   }

   public static String get(ItemMeta meta, String key) {
      if (meta == null) {
         return null;
      }

      if (modern()) {
         try {
            Object v = get.invoke(getContainer.invoke(meta), keyOf.newInstance("flaretokens", key), stringType);
            return v == null ? null : String.valueOf(v);
         } catch (Throwable ignored) {
         }
      }

      return meta.hasDisplayName() ? OLD.get(key + "|" + meta.getDisplayName()) : null;
   }
}
