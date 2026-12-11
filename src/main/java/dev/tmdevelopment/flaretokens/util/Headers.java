package dev.tmdevelopment.flaretokens.util;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.bukkit.plugin.Plugin;

public final class Headers {
   private Headers() {
   }

   public static String of(Plugin plugin, String resource) {
      try {
         InputStream in = plugin.getResource(resource);

         String var8;
         label48: {
            try {
               if (in == null) {
                  var8 = "";
                  break label48;
               }

               var8 = split(new String(J8.readAll(in), StandardCharsets.UTF_8))[0];
            } catch (Throwable var6) {
               if (in != null) {
                  try {
                     in.close();
                  } catch (Throwable var5) {
                     var6.addSuppressed(var5);
                  }
               }

               throw var6;
            }

            if (in != null) {
               in.close();
            }

            return var8;
         }

         if (in != null) {
            in.close();
         }

         return var8;
      } catch (Exception var7) {
         return "";
      }
   }

   public static void sync(Plugin plugin, File file, String resource) {
      if (file.exists()) {
         String header = of(plugin, resource);
         if (!header.isEmpty()) {
            try {
               String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
               String[] parts = split(text);
               if (parts[0].equals(header)) {
                  return;
               }

               J8.write(file.toPath(), header + parts[1], StandardCharsets.UTF_8);
            } catch (Exception var6) {
               plugin.getLogger().warning("Could not update the explanations of " + file.getName() + ": " + var6.getMessage());
            }
         }
      }
   }

   public static String[] split(String text) {
      String t = text.replace("\r\n", "\n");
      String[] lines = t.split("\n", -1);
      int i = 0;

      while (i < lines.length && (lines[i].startsWith("#") || J8.blank(lines[i]))) {
         i++;
      }

      int last = i - 1;

      while (last >= 0 && J8.blank(lines[last])) {
         last--;
      }

      StringBuilder head = new StringBuilder();

      for (int k = 0; k <= last; k++) {
         head.append(lines[k]).append('\n');
      }

      if (head.length() > 0) {
         head.append('\n');
      }

      StringBuilder rest = new StringBuilder();

      for (int k = i; k < lines.length; k++) {
         rest.append(lines[k]);
         if (k < lines.length - 1) {
            rest.append('\n');
         }
      }

      return new String[]{head.toString(), rest.toString()};
   }
}
