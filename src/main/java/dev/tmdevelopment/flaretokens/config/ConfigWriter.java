package dev.tmdevelopment.flaretokens.config;

import dev.tmdevelopment.flaretokens.util.J8;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import org.bukkit.plugin.Plugin;

public final class ConfigWriter {
   private ConfigWriter() {
   }

   public static boolean set(Plugin plugin, String file, String path, Object value) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return false;
      }

      File f = new File(plugin.getDataFolder(), file);

      try {
         String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
         String written = value instanceof String ? YamlPatch.quote((String)value) : number(value);
         String changed = YamlPatch.setKeepComment(text, path, written);
         if (changed == null) {
            changed = YamlPatch.set(text, path, written);
         }

         if (changed.equals(text)) {
            return text.contains(path.substring(path.lastIndexOf(46) + 1) + ": " + written);
         } else {
            J8.write(f.toPath(), changed, StandardCharsets.UTF_8);
            dev.tmdevelopment.flaretokens.data.AdminLog.setting(file, path, String.valueOf(value));
            return true;
         }
      } catch (Exception var8) {
         plugin.getLogger().warning("Could not change " + path + " in " + file + ": " + var8.getMessage());
         return false;
      }
   }

   static String number(Object value) {
      if (value instanceof Double || value instanceof Float) {
         double d = ((Number)value).doubleValue();
         if (d == Math.rint(d) && Math.abs(d) < 1.0E15) {
            return String.valueOf((long)d);
         }
      }

      return String.valueOf(value);
   }

   /**
    * Writes a whole block ("id:" and the lines under it, without indent) at path, adding it under its parent when it is
    * missing; null takes the block away. Comments around it stay.
    */
   public static boolean block(Plugin plugin, String file, String path, List<String> fragment) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return false;
      }

      File f = new File(plugin.getDataFolder(), file);

      try {
         String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
         String changed = YamlPatch.replaceBlock(text, path, fragment);
         if (changed == null) {
            plugin.getLogger().warning("Could not write " + path + " in " + file + ": its parent is missing or not a section.");
            return false;
         }

         if (!changed.equals(text)) {
            J8.write(f.toPath(), changed, StandardCharsets.UTF_8);
            dev.tmdevelopment.flaretokens.data.AdminLog.setting(file, path, fragment == null ? "(removed)" : String.join(" ", fragment.subList(Math.min(1, fragment.size()), fragment.size())).replace("  - ", "").trim());
         }

         return true;
      } catch (Exception e) {
         plugin.getLogger().warning("Could not change " + path + " in " + file + ": " + e.getMessage());
         return false;
      }
   }

   /** set(), and when the key is missing (an older file) it is added under its parent. */
   public static boolean put(Plugin plugin, String file, String path, Object value) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return false;
      }

      if (set(plugin, file, path, value)) {
         return true;
      }

      String written = value instanceof String ? YamlPatch.quote((String) value) : number(value);
      return block(plugin, file, path, java.util.Collections.singletonList(path.substring(path.lastIndexOf('.') + 1) + ": " + written));
   }

   /** setList(), and when the key is missing it is added under its parent. */
   public static boolean putList(Plugin plugin, String file, String path, List<String> values) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return false;
      }

      List<String> b = new java.util.ArrayList<>();
      b.add(path.substring(path.lastIndexOf('.') + 1) + ":" + (values.isEmpty() ? " []" : ""));
      for (String v : values) {
         b.add("  - " + YamlPatch.quote(v));
      }

      return block(plugin, file, path, b);
   }

   public static boolean setList(Plugin plugin, String file, String path, List<String> values) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return false;
      }

      File f = new File(plugin.getDataFolder(), file);

      try {
         String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
         String changed = YamlPatch.setList(text, path, values);
         if (changed.equals(text)) {
            return false;
         } else {
            J8.write(f.toPath(), changed, StandardCharsets.UTF_8);
            return true;
         }
      } catch (Exception var7) {
         plugin.getLogger().warning("Could not change " + path + " in " + file + ": " + var7.getMessage());
         return false;
      }
   }
}
