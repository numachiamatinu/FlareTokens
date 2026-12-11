package dev.tmdevelopment.flaretokens.config;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

public final class SafeYaml {
   private SafeYaml() {
   }

   public static String problem(File file) {
      if (file != null && file.isFile()) {
         try {
            new YamlConfiguration().load(file);
            return null;
         } catch (InvalidConfigurationException var2) {
            return where(var2.getMessage());
         } catch (Exception var3) {
            return String.valueOf(var3.getMessage());
         }
      } else {
         return null;
      }
   }

   public static File backup(File file, Logger log) {
      try {
         String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date());
         File copy = new File(file.getParentFile(), file.getName() + ".broken-" + stamp);
         File[] others = file.getParentFile().listFiles((d, n) -> n.startsWith(file.getName() + ".broken-"));
         if (others != null) {
            for (File o : others) {
               if (o.length() == file.length() && Arrays.equals(Files.readAllBytes(o.toPath()), Files.readAllBytes(file.toPath()))) {
                  return o;
               }
            }
         }

         Files.copy(file.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING);
         return copy;
      } catch (Exception var9) {
         log.warning("Could not save a copy of " + file.getName() + ": " + var9.getMessage());
         return null;
      }
   }

   private static String where(String s) {
      if (s == null) {
         return "?";
      } else {
         String t = s.replace("\r", "");
         int nl = t.indexOf(10);
         String first = nl < 0 ? t : t.substring(0, nl);
         Matcher m = Pattern.compile("line (\\d+)").matcher(t);
         return m.find() ? "line " + m.group(1) + ": " + first : first;
      }
   }
}
