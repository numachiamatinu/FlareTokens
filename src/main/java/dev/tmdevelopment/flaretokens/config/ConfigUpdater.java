package dev.tmdevelopment.flaretokens.config;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

public final class ConfigUpdater {
   private ConfigUpdater() {
   }

   public static String resource(JavaPlugin plugin, String path) {
      try {
         InputStream in = plugin.getResource(path);

         Object var10;
         label55: {
            String var6;
            try {
               if (in == null) {
                  var10 = null;
                  break label55;
               }

               ByteArrayOutputStream out = new ByteArrayOutputStream();
               byte[] buf = new byte[8192];

               int n;
               while ((n = in.read(buf)) > 0) {
                  out.write(buf, 0, n);
               }

               var6 = new String(out.toByteArray(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            } catch (Throwable var8) {
               if (in != null) {
                  try {
                     in.close();
                  } catch (Throwable var7) {
                     var8.addSuppressed(var7);
                  }
               }

               throw var8;
            }

            if (in != null) {
               in.close();
            }

            return var6;
         }

         if (in != null) {
            in.close();
         }

         return (String)var10;
      } catch (Exception var9) {
         return null;
      }
   }

   public static boolean addMissing(File file, String defaults, List<String> keys, Logger log) {
      try {
         String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
         String patched = text;

         for (String key : keys) {
            patched = YamlPatch.addMissing(patched, defaults, key);
         }

         YamlConfiguration check = new YamlConfiguration();
         check.loadFromString(patched);
         YamlConfiguration before = new YamlConfiguration();
         before.loadFromString(text);

         for (String key : keys) {
            if (!check.isSet(key)) {
               return false;
            }
         }

         for (String keyx : before.getKeys(true)) {
            if (!before.isConfigurationSection(keyx)) {
               Object a = before.get(keyx);
               Object b = check.get(keyx);
               if (a == null ? b != null : !a.equals(b)) {
                  return false;
               }
            }
         }

         File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
         Files.write(tmp.toPath(), patched.getBytes(StandardCharsets.UTF_8));
         Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         return true;
      } catch (Exception var12) {
         if (log != null) {
            log.fine("Could not add the new options to " + file.getName() + ": " + var12.getMessage());
         }

         return false;
      }
   }

   private static final Pattern KEY = Pattern.compile("^( *)([A-Za-z0-9_\\-]+|\"[^\"]*\"|'[^']*'):(?:\\s|$)");

   /** The comment lines right above each key (path -> [first comment line, key line]); nothing inside block texts or lists. */
   static Map<String, int[]> commentBlocks(List<String> lines) {
      Map<String, int[]> out = new HashMap<>();
      List<Object[]> stack = new ArrayList<>();
      int blockIndent = -1;
      for (int i = 0; i < lines.size(); i++) {
         String l = lines.get(i);
         String t = l.trim();
         int indent = l.length() - l.replaceAll("^ +", "").length();
         if (blockIndent >= 0) {
            if (t.isEmpty() || indent > blockIndent) {
               continue;
            }
            blockIndent = -1;
         }
         if (t.isEmpty() || t.startsWith("#") || t.startsWith("-")) {
            continue;
         }
         Matcher m = KEY.matcher(l);
         if (!m.find()) {
            continue;
         }
         while (!stack.isEmpty() && (Integer) stack.get(stack.size() - 1)[0] >= indent) {
            stack.remove(stack.size() - 1);
         }
         String name = m.group(2).replaceAll("^[\"']|[\"']$", "");
         StringBuilder path = new StringBuilder();
         for (Object[] o : stack) {
            path.append(o[1]).append('.');
         }
         path.append(name);
         stack.add(new Object[]{indent, name});
         int start = i;
         while (start > 0 && lines.get(start - 1).trim().startsWith("#")) {
            start--;
         }
         out.put(path.toString(), new int[]{start, i});
         String rest = l.substring(m.end()).trim();
         if (rest.startsWith("|") || rest.startsWith(">")) {
            blockIndent = indent;
         }
      }
      return out;
   }

   private static List<String> slice(List<String> lines, int[] b) {
      List<String> out = new ArrayList<>();
      for (int i = b[0]; i < b[1]; i++) {
         out.add(lines.get(i).replaceAll("\\s+$", ""));
      }
      return out;
   }

   private static int indentOf(String l) {
      return l.length() - l.replaceAll("^ +", "").length();
   }

   /**
    * Comments of the old version still in the file as they were (the admin did not touch them) become the comments of
    * this version. Comments the admin wrote or changed stay his. The values never change: the result is checked.
    * Returns how many comment blocks were updated (0 = file not written).
    */
   public static int refreshComments(File file, String oldDefaults, String newDefaults, Logger log) {
      if (oldDefaults == null || newDefaults == null) {
         return 0;
      }
      try {
         String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).replace("\r\n", "\n");
         List<String> cur = new ArrayList<>(java.util.Arrays.asList(text.split("\n", -1)));
         List<String> old = java.util.Arrays.asList(oldDefaults.split("\n", -1));
         List<String> neu = java.util.Arrays.asList(newDefaults.split("\n", -1));
         Map<String, int[]> cb = commentBlocks(cur);
         Map<String, int[]> ob = commentBlocks(old);
         Map<String, int[]> nb = commentBlocks(neu);
         List<Object[]> todo = new ArrayList<>();
         for (Map.Entry<String, int[]> e : cb.entrySet()) {
            int[] c = e.getValue();
            int[] o = ob.get(e.getKey());
            int[] n = nb.get(e.getKey());
            if (o == null || n == null || c[0] == 0 || o[0] == 0 || n[0] == 0) {
               continue;
            }
            if (indentOf(cur.get(c[1])) != indentOf(neu.get(n[1])) || indentOf(old.get(o[1])) != indentOf(neu.get(n[1]))) {
               continue;
            }
            List<String> cs = slice(cur, c);
            List<String> os = slice(old, o);
            List<String> ns = slice(neu, n);
            if (cs.equals(os) && !os.equals(ns)) {
               todo.add(new Object[]{c, ns});
            }
         }
         if (todo.isEmpty()) {
            return 0;
         }
         todo.sort((a, b) -> Integer.compare(((int[]) b[0])[0], ((int[]) a[0])[0]));
         for (Object[] t : todo) {
            int[] c = (int[]) t[0];
            @SuppressWarnings("unchecked")
            List<String> ns = (List<String>) t[1];
            for (int i = c[1] - 1; i >= c[0]; i--) {
               cur.remove(i);
            }
            cur.addAll(c[0], ns);
         }
         String patched = String.join("\n", cur);
         YamlConfiguration before = new YamlConfiguration();
         before.loadFromString(text);
         YamlConfiguration after = new YamlConfiguration();
         after.loadFromString(patched);
         for (String k : before.getKeys(true)) {
            if (!before.isConfigurationSection(k)) {
               Object a = before.get(k);
               Object b = after.get(k);
               if (a == null ? b != null : !a.equals(b)) {
                  return 0;
               }
            }
         }
         if (after.getKeys(true).size() != before.getKeys(true).size()) {
            return 0;
         }
         File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
         Files.write(tmp.toPath(), patched.getBytes(StandardCharsets.UTF_8));
         Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         return todo.size();
      } catch (Exception e) {
         if (log != null) {
            log.fine("Could not update the comments of " + file.getName() + ": " + e.getMessage());
         }
         return 0;
      }
   }
}
