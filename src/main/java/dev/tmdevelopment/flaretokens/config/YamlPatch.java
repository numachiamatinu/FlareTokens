package dev.tmdevelopment.flaretokens.config;

import java.util.ArrayList;
import java.util.List;

final class YamlPatch {
   private YamlPatch() {
   }

   static String quote(String s) {
      return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
   }

   static String set(String text, String path, String yamlValue) {
      String[] lines = text.split("\n", -1);
      int idx = find(lines, path);
      if (idx < 0) {
         return text;
      } else {
         String line = lines[idx];
         int colon = keyColon(line);
         lines[idx] = line.substring(0, colon + 1) + " " + yamlValue;
         return String.join("\n", lines);
      }
   }

   /** set(), also taking away the lines a long value was folded onto (they are indented more than the key). */
   static String setScalar(String text, String path, String yamlValue) {
      String[] lines = text.split("\n", -1);
      int idx = find(lines, path);
      if (idx < 0) {
         return text;
      }
      String line = lines[idx];
      int indent = line.length() - line.replaceAll("^\\s+", "").length();
      int colon = keyColon(line);
      List<String> out = new ArrayList<>();
      for (int i = 0; i < idx; i++) {
         out.add(lines[i]);
      }
      out.add(line.substring(0, colon + 1) + " " + yamlValue);
      int j = idx + 1;
      while (j < lines.length) {
         String l = lines[j];
         int ind = l.length() - l.replaceAll("^\\s+", "").length();
         if (l.trim().isEmpty() || ind <= indent || l.trim().startsWith("#")) {
            break;
         }
         j++;
      }
      for (; j < lines.length; j++) {
         out.add(lines[j]);
      }
      return String.join("\n", out);
   }

   static String setKeepComment(String text, String path, String yamlValue) {
      String[] lines = text.split("\n", -1);
      int idx = find(lines, path);
      if (idx < 0) {
         return null;
      } else {
         String line = lines[idx];
         int colon = keyColon(line);
         String rest = line.substring(colon + 1);
         int hash = commentStart(rest);
         String value = (hash < 0 ? rest : rest.substring(0, hash)).trim();
         if (!value.isEmpty() && !value.startsWith("|") && !value.startsWith(">")) {
            String comment = "";
            if (hash >= 0) {
               int sp = hash;

               while (sp > 0 && rest.charAt(sp - 1) == ' ') {
                  sp--;
               }

               comment = (hash > sp ? rest.substring(sp, hash) : " ") + rest.substring(hash).trim();
            }

            lines[idx] = line.substring(0, colon + 1) + " " + yamlValue + comment;
            return String.join("\n", lines);
         } else {
            return null;
         }
      }
   }

   private static int commentStart(String s) {
      char quote = 0;

      for (int i = 0; i < s.length(); i++) {
         char c = s.charAt(i);
         if (quote != 0) {
            if (c == quote) {
               quote = 0;
            }
         } else if (c == '"' || c == '\'') {
            quote = c;
         } else if (c == '#' && (i == 0 || s.charAt(i - 1) == ' ')) {
            return i;
         }
      }

      return -1;
   }

   static String replaceBlock(String text, String path, List<String> fragment) {
      String[] lines = text.split("\n", -1);
      int idx = find(lines, path);
      List<String> out = new ArrayList<>();
      if (idx >= 0) {
         int ind = indent(lines[idx]);
         int end = blockEnd(lines, idx, ind);
         int extra = 0;

         for (int i = idx + 1; i < end; i++) {
            String t = lines[i].trim();
            if (!t.isEmpty() && !t.startsWith("#")) {
               if (t.startsWith("-")) {
                  extra = Math.max(0, indent(lines[i]) - ind);
               }
               break;
            }
         }

         boolean list = fragment != null && fragment.size() > 1 && fragment.get(1).startsWith("-");

         for (int ix = 0; ix < idx; ix++) {
            out.add(lines[ix]);
         }

         if (fragment != null) {
            for (int k = 0; k < fragment.size(); k++) {
               String f = fragment.get(k);
               int pad = ind + (list && k > 0 ? extra : 0);
               out.add(f.isEmpty() ? f : repeat(' ', pad) + f);
            }
         }

         for (int ix = end; ix < lines.length; ix++) {
            out.add(lines[ix]);
         }

         return String.join("\n", out);
      } else if (fragment == null) {
         return text;
      } else {
         int dot = path.lastIndexOf(46);
         if (dot < 0) {
            int insert = lines.length;

            while (insert > 0 && lines[insert - 1].trim().isEmpty()) {
               insert--;
            }

            for (int ix = 0; ix < insert; ix++) {
               out.add(lines[ix]);
            }

            out.addAll(fragment);
            out.add("");
            return String.join("\n", out);
         } else {
            int p = find(lines, path.substring(0, dot));
            if (p < 0) {
               return null;
            } else {
               int pInd = indent(lines[p]);
               String after = lines[p].substring(keyColon(lines[p]) + 1).trim();
               if (!after.isEmpty() && !after.startsWith("#")) {
                  return null;
               } else {
                  int end = blockEnd(lines, p, pInd);
                  int childInd = pInd + 2;

                  for (int ix = p + 1; ix < end; ix++) {
                     String t = lines[ix].trim();
                     if (!t.isEmpty() && !t.startsWith("#")) {
                        childInd = indent(lines[ix]);
                        break;
                     }
                  }

                  int insert = end;

                  while (insert > p + 1 && lines[insert - 1].trim().isEmpty()) {
                     insert--;
                  }

                  for (int ixx = 0; ixx < insert; ixx++) {
                     out.add(lines[ixx]);
                  }

                  for (String f : fragment) {
                     out.add(f.isEmpty() ? f : repeat(' ', childInd) + f);
                  }

                  for (int ixx = insert; ixx < lines.length; ixx++) {
                     out.add(lines[ixx]);
                  }

                  return String.join("\n", out);
               }
            }
         }
      }
   }

   private static int blockEnd(String[] lines, int idx, int keyIndent) {
      int to = idx + 1;

      while (to < lines.length) {
         String l = lines[to];
         String t = l.trim();
         if (!t.isEmpty()) {
            if (indent(l) <= keyIndent && (!t.startsWith("- ") && !t.equals("-") || indent(l) != keyIndent)) {
               break;
            }

            to++;
         } else {
            int n = to + 1;

            while (n < lines.length && lines[n].trim().isEmpty()) {
               n++;
            }

            if (n >= lines.length
               || (indent(lines[n]) <= keyIndent || lines[n].trim().startsWith("#")) && (!lines[n].trim().startsWith("- ") || indent(lines[n]) != keyIndent)) {
               break;
            }

            to = n;
         }
      }

      return to;
   }

   static String setList(String text, String path, List<String> values) {
      String[] lines = text.split("\n", -1);
      int idx = find(lines, path);
      if (idx < 0) {
         return text;
      } else {
         String line = lines[idx];
         int indent = indent(line);
         int colon = keyColon(line);
         List<String> out = new ArrayList<>();

         for (int i = 0; i < idx; i++) {
            out.add(lines[i]);
         }

         if (values.isEmpty()) {
            out.add(line.substring(0, colon + 1) + " []");
         } else {
            out.add(line.substring(0, colon + 1));
            String pad = repeat(' ', indent + 2);

            for (String v : values) {
               out.add(pad + "- " + quote(v));
            }
         }

         int i;
         for (i = idx + 1; i < lines.length; i++) {
            String l = lines[i];
            String t = l.trim();
            if (t.isEmpty() || !t.startsWith("- ") || indent(l) < indent) {
               break;
            }
         }

         while (i < lines.length) {
            out.add(lines[i]);
            i++;
         }

         return String.join("\n", out);
      }
   }

   static String addMissing(String text, String defaults, String path) {
      String[] lines = text.split("\n", -1);
      String[] def = defaults.split("\n", -1);
      if (find(lines, path) >= 0) {
         return text;
      } else {
         String[] parts = path.split("\\.");
         String missing = null;
         String parent = null;
         StringBuilder sb = new StringBuilder();

         for (String part : parts) {
            String before = sb.length() == 0 ? null : sb.toString();
            if (sb.length() > 0) {
               sb.append('.');
            }

            sb.append(part);
            if (find(lines, sb.toString()) < 0) {
               missing = sb.toString();
               parent = before;
               break;
            }
         }

         if (missing == null) {
            return text;
         } else {
            int at = find(def, missing);
            if (at < 0) {
               return text;
            } else {
               int keyIndent = indent(def[at]);
               int from = at;

               while (from > 0 && def[from - 1].trim().startsWith("#")) {
                  from--;
               }

               int to = at + 1;

               while (to < def.length) {
                  String l = def[to];
                  String t = l.trim();
                  if (!t.isEmpty()) {
                     if (indent(l) <= keyIndent && (!t.startsWith("- ") || indent(l) != keyIndent)) {
                        break;
                     }

                     to++;
                  } else {
                     int n = to + 1;

                     while (n < def.length && def[n].trim().isEmpty()) {
                        n++;
                     }

                     if (n >= def.length || indent(def[n]) <= keyIndent || def[n].trim().startsWith("#")) {
                        break;
                     }

                     to = n;
                  }
               }

               List<String> block = new ArrayList<>();
               int shift = 0;
               int insert;
               if (parent == null) {
                  insert = lines.length;

                  while (insert > 0 && lines[insert - 1].trim().isEmpty()) {
                     insert--;
                  }

                  block.add("");
               } else {
                  int p = find(lines, parent);
                  int pd = find(def, parent);
                  if (p < 0 || pd < 0) {
                     return text;
                  }

                  int pIndent = indent(lines[p]);
                  shift = pIndent - indent(def[pd]);
                  insert = p + 1;

                  for (int i = p + 1; i < lines.length; i++) {
                     String t = lines[i].trim();
                     if (!t.isEmpty()) {
                        if (indent(lines[i]) <= pIndent && (!t.startsWith("- ") || indent(lines[i]) != pIndent)) {
                           break;
                        }

                        insert = i + 1;
                     }
                  }
               }

               for (int ix = from; ix < to; ix++) {
                  block.add(reindent(def[ix], shift));
               }

               List<String> out = new ArrayList<>();

               for (int ix = 0; ix < insert; ix++) {
                  out.add(lines[ix]);
               }

               out.addAll(block);

               for (int ix = insert; ix < lines.length; ix++) {
                  out.add(lines[ix]);
               }

               if (parent == null && (insert == lines.length || !lines[insert].trim().isEmpty()) && !out.get(out.size() - 1).isEmpty()) {
                  out.add("");
               }

               while (out.size() > 1 && out.get(out.size() - 1).isEmpty() && out.get(out.size() - 2).trim().isEmpty()) {
                  out.remove(out.size() - 1);
               }

               return String.join("\n", out);
            }
         }
      }
   }

   private static String reindent(String line, int shift) {
      if (shift == 0 || line.trim().isEmpty()) {
         return line;
      } else if (shift > 0) {
         return repeat(' ', shift) + line;
      } else {
         int remove = Math.min(-shift, indent(line));
         return line.substring(remove);
      }
   }

   private static int find(String[] lines, String path) {
      String[] want = path.split("\\.");
      List<String> stack = new ArrayList<>();
      List<Integer> indents = new ArrayList<>();

      for (int i = 0; i < lines.length; i++) {
         String line = lines[i];
         String t = line.trim();
         if (!t.isEmpty() && !t.startsWith("#") && !t.startsWith("- ")) {
            int colon = keyColon(line);
            if (colon >= 0) {
               int ind = indent(line);

               while (!indents.isEmpty() && indents.get(indents.size() - 1) >= ind) {
                  indents.remove(indents.size() - 1);
                  stack.remove(stack.size() - 1);
               }

               String key = line.substring(ind, colon).trim();
               if (key.startsWith("\"") && key.endsWith("\"") && key.length() > 1) {
                  key = key.substring(1, key.length() - 1);
               }

               stack.add(key);
               indents.add(ind);
               if (stack.size() == want.length) {
                  boolean same = true;

                  for (int k = 0; k < want.length; k++) {
                     if (!want[k].equals(stack.get(k))) {
                        same = false;
                        break;
                     }
                  }

                  if (same) {
                     return i;
                  }
               }
            }
         }
      }

      return -1;
   }

   private static int keyColon(String line) {
      boolean quote = false;

      for (int i = 0; i < line.length(); i++) {
         char c = line.charAt(i);
         if (c == '"') {
            quote = !quote;
         }

         if (!quote && c == ':' && (i + 1 == line.length() || line.charAt(i + 1) == ' ')) {
            return i;
         }

         if (!quote && c == '#') {
            return -1;
         }
      }

      return -1;
   }

   static int indent(String line) {
      int i = 0;

      while (i < line.length() && line.charAt(i) == ' ') {
         i++;
      }

      return i;
   }

   static String repeat(char c, int n) {
      StringBuilder sb = new StringBuilder(n);

      for (int i = 0; i < n; i++) {
         sb.append(c);
      }

      return sb.toString();
   }
}
