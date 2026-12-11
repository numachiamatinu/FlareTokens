package dev.tmdevelopment.flaretokens.util;

import java.awt.Color;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.md_5.bungee.api.ChatColor;
import net.md_5.bungee.api.chat.BaseComponent;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.ClickEvent.Action;

public final class Text {
   private static final Map<String, int[]> NAMED = new HashMap<>();
   private static final int[][] PALETTE = new int[][]{
      {0, 48},
      {170, 49},
      {43520, 50},
      {43690, 51},
      {11141120, 52},
      {11141290, 53},
      {16755200, 54},
      {11184810, 55},
      {5592405, 56},
      {5592575, 57},
      {5635925, 97},
      {5636095, 98},
      {16733525, 99},
      {16733695, 100},
      {16777045, 101},
      {16777215, 102}
   };
   private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ";
   private static volatile boolean smallCapsOn;
   private static Method hexColor;
   private static boolean hexChecked;

   private Text() {
   }

   public static String legacy(String input) {
      return render(spans(input), Ver.hex());
   }

   public static String item(String input) {
      return input != null && !input.isEmpty() ? "§r" + legacy(input) : "";
   }

   public static List<String> items(List<String> lines) {
      List<String> out = new ArrayList<>(lines.size());

      for (String l : lines) {
         out.add(item(l));
      }

      return out;
   }

   public static String console(String input) {
      return render(spans(input), false);
   }

   public static String toEditable(String legacy) {
      if (legacy == null) {
         return "";
      } else {
         StringBuilder out = new StringBuilder();

         for (int i = 0; i < legacy.length(); i++) {
            char c = legacy.charAt(i);
            if (c == 167 && i + 13 < legacy.length() && (legacy.charAt(i + 1) == 'x' || legacy.charAt(i + 1) == 'X') && hexRun(legacy, i + 2)) {
               out.append("&#");

               for (int k = 0; k < 6; k++) {
                  out.append(legacy.charAt(i + 3 + k * 2));
               }

               i += 13;
            } else {
               out.append(c == 167 ? '&' : c);
            }
         }

         return out.toString();
      }
   }

   private static boolean hexRun(String s, int from) {
      for (int k = 0; k < 6; k++) {
         int at = from + k * 2;
         if (at + 1 >= s.length() || s.charAt(at) != 167 || Character.digit(s.charAt(at + 1), 16) < 0) {
            return false;
         }
      }

      return true;
   }

   public static String plain(String input) {
      StringBuilder sb = new StringBuilder();

      for (Text.Span s : spans(input)) {
         sb.append(s.text);
      }

      return sb.toString();
   }

   public static BaseComponent component(String input) {
      TextComponent root = new TextComponent("");

      for (Text.Span s : spans(input)) {
         root.addExtra(bungee(s));
      }

      return root;
   }

   private static int[] legacyColor(char c) {
      c = Character.toLowerCase(c);

      for (int[] p : PALETTE) {
         if (p[1] == c) {
            return p;
         }
      }

      return null;
   }

   static char nearest(int rgb) {
      int r = rgb >> 16 & 0xFF;
      int g = rgb >> 8 & 0xFF;
      int b = rgb & 0xFF;
      long best = Long.MAX_VALUE;
      char code = 'f';

      for (int[] p : PALETTE) {
         int pr = p[0] >> 16 & 0xFF;
         int pg = p[0] >> 8 & 0xFF;
         int pb = p[0] & 0xFF;
         long d = (long)(r - pr) * (r - pr) + (long)(g - pg) * (g - pg) + (long)(b - pb) * (b - pb);
         if (d < best) {
            best = d;
            code = (char)p[1];
         }
      }

      return code;
   }

   private static int mix(int a, int b, double f) {
      int r = (int)Math.round((a >> 16 & 0xFF) + ((b >> 16 & 0xFF) - (a >> 16 & 0xFF)) * f);
      int g = (int)Math.round((a >> 8 & 0xFF) + ((b >> 8 & 0xFF) - (a >> 8 & 0xFF)) * f);
      int bl = (int)Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * f);
      return r << 16 | g << 8 | bl;
   }

   private static Integer parseColor(String s) {
      if (s == null) {
         return null;
      } else {
         String v = s.trim().toLowerCase(Locale.ROOT);
         int[] named = NAMED.get(v);
         if (named != null) {
            return named[0];
         } else {
            if (v.startsWith("&") || v.startsWith("§")) {
               v = v.substring(1);
            }

            if (v.startsWith("#")) {
               v = v.substring(1);
            }

            if (v.length() == 6) {
               try {
                  return Integer.parseInt(v, 16);
               } catch (NumberFormatException var7) {
               }
            }

            if (v.length() == 3) {
               try {
                  int r = Integer.parseInt(v.substring(0, 1), 16);
                  int g = Integer.parseInt(v.substring(1, 2), 16);
                  int b = Integer.parseInt(v.substring(2, 3), 16);
                  return r * 17 << 16 | g * 17 << 8 | b * 17;
               } catch (NumberFormatException var6) {
               }
            }

            return null;
         }
      }
   }

   private static boolean hexAt(String s, int start) {
      if (start + 6 > s.length()) {
         return false;
      } else {
         for (int k = start; k < start + 6; k++) {
            if (Character.digit(s.charAt(k), 16) < 0) {
               return false;
            }
         }

         return true;
      }
   }

   static List<Text.Span> spans(String input) {
      List<Text.Span> out = new ArrayList<>();
      if (input != null && !input.isEmpty()) {
         Text.Node root = parse(input);
         walk(root, new Text.Style(), out);
         List<Text.Span> merged = new ArrayList<>(out.size());

         for (Text.Span s : out) {
            if (!s.text.isEmpty()) {
               if (!merged.isEmpty() && merged.get(merged.size() - 1).style.same(s.style)) {
                  Text.Span last = merged.remove(merged.size() - 1);
                  merged.add(new Text.Span(last.text + s.text, last.style));
               } else {
                  merged.add(s);
               }
            }
         }

         return merged;
      } else {
         return out;
      }
   }

   private static Text.Node parse(String s) {
      Text.Node root = new Text.Node();
      List<Text.Node> stack = new ArrayList<>();
      stack.add(root);
      StringBuilder text = new StringBuilder();
      int n = s.length();

      for (int i = 0; i < n; i++) {
         char c = s.charAt(i);
         if (c == '\\' && i + 1 < n && s.charAt(i + 1) == '<') {
            text.append('<');
            i++;
         } else if (c == '{' && i + 8 < n && s.charAt(i + 1) == '#' && s.charAt(i + 8) == '}' && hexAt(s, i + 2)) {
            flush(text, stack);
            legacyHex(Integer.parseInt(s.substring(i + 2, i + 8), 16), stack);
            i += 8;
         } else {
            if ((c == '&' || c == 167) && i + 1 < n) {
               char d = s.charAt(i + 1);
               if (d == '#' && hexAt(s, i + 2)) {
                  flush(text, stack);
                  legacyHex(Integer.parseInt(s.substring(i + 2, i + 8), 16), stack);
                  i += 7;
                  continue;
               }

               if ((d == 'x' || d == 'X') && i + 13 < n) {
                  StringBuilder hex = new StringBuilder();
                  boolean ok = true;

                  for (int k = 0; k < 6; k++) {
                     int pos = i + 2 + k * 2;
                     char marker = s.charAt(pos);
                     char digit = s.charAt(pos + 1);
                     if (marker != '&' && marker != 167 || Character.digit(digit, 16) < 0) {
                        ok = false;
                        break;
                     }

                     hex.append(digit);
                  }

                  if (ok) {
                     flush(text, stack);
                     legacyHex(Integer.parseInt(hex.toString(), 16), stack);
                     i += 13;
                     continue;
                  }
               }

               char lc = Character.toLowerCase(d);
               if ("0123456789abcdefklmnor".indexOf(lc) >= 0) {
                  flush(text, stack);
                  legacyCode(lc, stack);
                  i++;
                  continue;
               }
            }

            if (c == '<') {
               int end = tagEnd(s, i);
               if (end > i) {
                  String inner = s.substring(i + 1, end);
                  if (tag(inner, text, stack)) {
                     i = end;
                     continue;
                  }
               }
            }

            text.append(c);
         }
      }

      flush(text, stack);
      return root;
   }

   private static void flush(StringBuilder text, List<Text.Node> stack) {
      if (text.length() != 0) {
         Text.Node t = new Text.Node();
         t.text = text.toString();
         stack.get(stack.size() - 1).children.add(t);
         text.setLength(0);
      }
   }

   private static void push(List<Text.Node> stack, String name, boolean legacy, Text.Modifier mod) {
      Text.Node node = new Text.Node();
      node.name = name;
      node.legacy = legacy;
      node.mod = mod;
      stack.get(stack.size() - 1).children.add(node);
      stack.add(node);
   }

   private static void closeLegacy(List<Text.Node> stack) {
      while (stack.size() > 1 && stack.get(stack.size() - 1).legacy) {
         stack.remove(stack.size() - 1);
      }
   }

   private static void legacyHex(int rgb, List<Text.Node> stack) {
      closeLegacy(stack);
      push(stack, "#", true, (st, node) -> {
         st.rgb = rgb;
         st.code = 0;
         st.gradient = null;
      });
   }

   private static void legacyCode(char c, List<Text.Node> stack) {
      if (c != 'r') {
         int[] color = legacyColor(c);
         if (color != null) {
            closeLegacy(stack);
            push(stack, "&" + c, true, (st, node) -> {
               st.rgb = color[0];
               st.code = (char)color[1];
               st.gradient = null;
            });
         } else {
            String deco = c == 'l' ? "bold" : (c == 'o' ? "italic" : (c == 'n' ? "underlined" : (c == 'm' ? "strikethrough" : "obfuscated")));
            push(stack, "&" + c, true, decoration(deco, true));
         }
      } else {
         while (stack.size() > 1) {
            stack.remove(stack.size() - 1);
         }
      }
   }

   private static int tagEnd(String s, int i) {
      char quote = 0;

      for (int k = i + 1; k < s.length(); k++) {
         char c = s.charAt(k);
         if (quote != 0) {
            if (c == quote) {
               quote = 0;
            }
         } else if (c != '\'' && c != '"') {
            if (c == '<') {
               return -1;
            }

            if (c == '>') {
               return k;
            }
         } else {
            quote = c;
         }
      }

      return -1;
   }

   private static List<String> args(String inner) {
      List<String> out = new ArrayList<>();
      StringBuilder cur = new StringBuilder();
      char quote = 0;

      for (int k = 0; k < inner.length(); k++) {
         char c = inner.charAt(k);
         if (quote != 0) {
            if (c == quote) {
               quote = 0;
            } else {
               cur.append(c);
            }
         } else if (c == '\'' || c == '"') {
            quote = c;
         } else if (c == ':') {
            out.add(cur.toString());
            cur.setLength(0);
         } else {
            cur.append(c);
         }
      }

      out.add(cur.toString());
      return out;
   }

   private static String rest(List<String> a, int from) {
      StringBuilder sb = new StringBuilder();

      for (int k = from; k < a.size(); k++) {
         if (k > from) {
            sb.append(':');
         }

         sb.append(a.get(k));
      }

      return sb.toString();
   }

   private static boolean tag(String inner, StringBuilder text, List<Text.Node> stack) {
      if (inner.isEmpty()) {
         return false;
      } else if (inner.charAt(0) == '/') {
         String closing = inner.substring(1);
         int colon = closing.indexOf(58);
         if (colon >= 0) {
            closing = closing.substring(0, colon);
         }

         String name = normalize(closing.trim().toLowerCase(Locale.ROOT));
         if (name.isEmpty()) {
            if (stack.size() <= 1) {
               return true;
            } else {
               flush(text, stack);
               stack.remove(stack.size() - 1);
               return true;
            }
         } else if (!known(name)) {
            return false;
         } else {
            flush(text, stack);

            for (int k = stack.size() - 1; k >= 1; k--) {
               if (name.equals(stack.get(k).name)) {
                  while (stack.size() > k) {
                     stack.remove(stack.size() - 1);
                  }
                  break;
               }
            }

            return true;
         }
      } else {
         List<String> a = args(inner);
         String raw = a.get(0).trim().toLowerCase(Locale.ROOT);
         boolean negate = raw.startsWith("!");
         if (negate) {
            raw = raw.substring(1);
         }

         String name = normalize(raw);
         if (name.equals("gradient") && a.size() == 2 && a.get(1).contains("-")) {
            List<String> fixed = new ArrayList<>();
            fixed.add("gradient");

            for (String part : a.get(1).split("-")) {
               fixed.add(part);
            }

            a = fixed;
         }

         switch (name) {
            case "reset":
               flush(text, stack);

               while (stack.size() > 1) {
                  stack.remove(stack.size() - 1);
               }

               return true;
            case "newline":
               text.append('\n');
               return true;
            case "bold":
            case "italic":
            case "underlined":
            case "strikethrough":
            case "obfuscated":
               boolean value = !negate && (a.size() <= 1 || !a.get(1).equalsIgnoreCase("false"));
               flush(text, stack);
               push(stack, name, false, decoration(name, value));
               return true;
            case "color":
               Integer rgb = a.size() > 1 ? parseColor(a.get(1)) : null;
               if (rgb == null) {
                  return false;
               }

               flush(text, stack);
               pushColor(stack, "color", rgb, a.size() > 1 ? a.get(1) : "");
               return true;
            case "gradient":
               List<Integer> cols = new ArrayList<>();

               for (int kx = 1; kx < a.size(); kx++) {
                  Integer c = parseColor(a.get(kx));
                  if (c != null) {
                     cols.add(c);
                  }
               }

               if (cols.isEmpty()) {
                  cols.add(16777215);
                  cols.add(0);
               }

               int[] arr = new int[cols.size()];

               for (int kxx = 0; kxx < arr.length; kxx++) {
                  arr[kxx] = cols.get(kxx);
               }

               flush(text, stack);
               push(stack, "gradient", false, (st, node) -> {
                  st.rgb = null;
                  st.code = 0;
                  st.gradient = new Text.Gradient(arr, length(node));
               });
               return true;
            case "rainbow":
               flush(text, stack);
               push(stack, "rainbow", false, (st, node) -> {
                  int len = Math.max(1, length(node));
                  int[] rb = new int[len];

                  for (int kx = 0; kx < len; kx++) {
                     rb[kx] = Color.HSBtoRGB((float)kx / len, 1.0F, 1.0F) & 16777215;
                  }

                  st.rgb = null;
                  st.code = 0;
                  st.gradient = new Text.Gradient(rb, len) {
                     @Override
                     int next() {
                        return this.colors[Math.min(this.index++, this.colors.length - 1)];
                     }
                  };
               });
               return true;
            case "click":
               if (a.size() < 3) {
                  return false;
               }

               String action = a.get(1).toLowerCase(Locale.ROOT);
               String cv = rest(a, 2);
               flush(text, stack);
               push(stack, "click", false, (st, node) -> {
                  st.clickAction = action;
                  st.clickValue = cv;
               });
               return true;
            case "hover":
               if (a.size() < 3) {
                  return false;
               }

               String hv = rest(a, 2);
               flush(text, stack);
               push(stack, "hover", false, (st, node) -> st.hover = hv);
               return true;
            case "sc":
            case "smallcaps":
               flush(text, stack);
               push(stack, "sc", false, (st, node) -> st.smallcaps = true);
               return true;
            case "font":
            case "insertion":
               flush(text, stack);
               push(stack, name, false, (st, node) -> {});
               return true;
            default:
               Integer named = parseColor(raw);
               if (named == null || !raw.startsWith("#") && !NAMED.containsKey(raw)) {
                  return false;
               } else {
                  flush(text, stack);
                  pushColor(stack, raw, named, raw);
                  return true;
               }
         }
      }
   }

   private static void pushColor(List<Text.Node> stack, String name, int rgb, String rawName) {
      int[] named = NAMED.get(rawName.trim().toLowerCase(Locale.ROOT));
      char code = named != null ? (char)named[1] : 0;
      push(stack, name, false, (st, node) -> {
         st.rgb = rgb;
         st.code = code;
         st.gradient = null;
      });
   }

   private static String normalize(String name) {
      switch (name) {
         case "b":
            return "bold";
         case "i":
         case "em":
            return "italic";
         case "u":
         case "underline":
            return "underlined";
         case "st":
         case "strike":
            return "strikethrough";
         case "obf":
            return "obfuscated";
         case "br":
            return "newline";
         case "c":
         case "colour":
            return "color";
         default:
            return name;
      }
   }

   private static boolean known(String name) {
      switch (name) {
         case "bold":
         case "italic":
         case "underlined":
         case "strikethrough":
         case "obfuscated":
         case "color":
         case "gradient":
         case "rainbow":
         case "click":
         case "hover":
         case "font":
         case "insertion":
         case "sc":
         case "smallcaps":
            return true;
         default:
            return NAMED.containsKey(name) || name.startsWith("#") && parseColor(name) != null;
      }
   }

   private static Text.Modifier decoration(String name, boolean value) {
      Boolean v = value;
      switch (name) {
         case "bold":
            return (st, node) -> st.bold = v;
         case "italic":
            return (st, node) -> st.italic = v;
         case "underlined":
            return (st, node) -> st.underlined = v;
         case "strikethrough":
            return (st, node) -> st.strike = v;
         default:
            return (st, node) -> st.obf = v;
      }
   }

   private static int length(Text.Node node) {
      if (node.text != null) {
         return node.text.codePointCount(0, node.text.length());
      } else {
         int sum = 0;

         for (Text.Node c : node.children) {
            sum += length(c);
         }

         return sum;
      }
   }

   private static void walk(Text.Node node, Text.Style inherited, List<Text.Span> out) {
      if (node.text != null) {
         String content = inherited.smallcaps ? smallCaps(node.text) : node.text;
         if (inherited.gradient != null && !Ver.hex() && inherited.gradient.getClass() == Text.Gradient.class) {
            // servers before 1.16 have only the 16 colours: letter by letter a gradient would jump between two of
            // them in the middle of a word, so the whole text takes its first colour (rainbows stay letter by letter)
            Text.Style s = inherited.copy();
            s.gradient = null;
            s.rgb = inherited.gradient.colors[0];
            s.code = 0;
            out.add(new Text.Span(content, s));
         } else if (inherited.gradient != null) {
            Text.Gradient g = inherited.gradient;
            String t = content;
            int k = 0;

            while (k < t.length()) {
               int cp = t.codePointAt(k);
               int len = Character.charCount(cp);
               Text.Style s = inherited.copy();
               s.gradient = null;
               s.rgb = g.next();
               s.code = 0;
               out.add(new Text.Span(t.substring(k, k + len), s));
               k += len;
            }
         } else {
            Text.Style s = inherited.copy();
            s.gradient = null;
            out.add(new Text.Span(content, s));
         }
      } else {
         Text.Style style = inherited;
         if (node.mod != null) {
            style = inherited.copy();
            node.mod.apply(style, node);
         }

         for (Text.Node c : node.children) {
            walk(c, style, out);
         }
      }
   }

   public static void setSmallCaps(String mode) {
      String m = mode == null ? "auto" : mode.trim().toLowerCase(Locale.ROOT);
      smallCapsOn = m.equals("true") || m.equals("on") || m.equals("yes") || m.equals("auto") && Ver.atLeast(13);
   }

   static String smallCaps(String text) {
      StringBuilder sb = new StringBuilder(text.length());

      for (int i = 0; i < text.length(); i++) {
         char c = text.charAt(i);
         if (c >= 'a' && c <= 'z') {
            sb.append(smallCapsOn ? "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ".charAt(c - 'a') : Character.toUpperCase(c));
         } else if (c >= 'A' && c <= 'Z') {
            sb.append(smallCapsOn ? "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ".charAt(c - 'A') : c);
         } else {
            sb.append(!smallCapsOn && c >= 128 ? Character.toUpperCase(c) : c);
         }
      }

      return sb.toString();
   }

   private static String render(List<Text.Span> spans, boolean hex) {
      StringBuilder sb = new StringBuilder();
      Text.Style prev = null;

      for (Text.Span sp : spans) {
         Text.Style s = sp.style;
         if (prev == null || !sameLook(prev, s)) {
            if (s.rgb != null) {
               if (s.code != 0) {
                  sb.append('§').append(s.code);
               } else if (hex) {
                  String h = String.format("%06x", s.rgb);
                  sb.append("§x");

                  for (int k = 0; k < 6; k++) {
                     sb.append('§').append(h.charAt(k));
                  }
               } else {
                  sb.append('§').append(nearest(s.rgb));
               }
            } else if (prev != null) {
               sb.append("§r");
            }

            if (Boolean.TRUE.equals(s.obf)) {
               sb.append("§k");
            }

            if (Boolean.TRUE.equals(s.bold)) {
               sb.append("§l");
            }

            if (Boolean.TRUE.equals(s.strike)) {
               sb.append("§m");
            }

            if (Boolean.TRUE.equals(s.underlined)) {
               sb.append("§n");
            }

            if (Boolean.TRUE.equals(s.italic)) {
               sb.append("§o");
            }
         }

         sb.append(sp.text);
         prev = s;
      }

      return sb.toString();
   }

   private static boolean sameLook(Text.Style a, Text.Style b) {
      return (a.rgb == null ? b.rgb == null : a.rgb.equals(b.rgb))
         && a.code == b.code
         && Boolean.TRUE.equals(a.bold) == Boolean.TRUE.equals(b.bold)
         && Boolean.TRUE.equals(a.italic) == Boolean.TRUE.equals(b.italic)
         && Boolean.TRUE.equals(a.underlined) == Boolean.TRUE.equals(b.underlined)
         && Boolean.TRUE.equals(a.strike) == Boolean.TRUE.equals(b.strike)
         && Boolean.TRUE.equals(a.obf) == Boolean.TRUE.equals(b.obf);
   }

   private static ChatColor chatColor(Text.Style s) {
      if (s.code != 0) {
         return ChatColor.getByChar(s.code);
      } else {
         if (Ver.hex()) {
            if (!hexChecked) {
               hexChecked = true;

               try {
                  hexColor = ChatColor.class.getMethod("of", String.class);
               } catch (Throwable var2) {
               }
            }

            if (hexColor != null) {
               try {
                  return (ChatColor)hexColor.invoke(null, String.format("#%06x", s.rgb));
               } catch (Throwable var3) {
               }
            }
         }

         return ChatColor.getByChar(nearest(s.rgb));
      }
   }

   private static BaseComponent bungee(Text.Span sp) {
      Text.Style s = sp.style;
      TextComponent c = new TextComponent(sp.text);
      if (s.rgb != null) {
         c.setColor(chatColor(s));
      } else {
         c.setColor(ChatColor.WHITE);
      }

      c.setBold(Boolean.TRUE.equals(s.bold));
      c.setItalic(Boolean.TRUE.equals(s.italic));
      c.setUnderlined(Boolean.TRUE.equals(s.underlined));
      c.setStrikethrough(Boolean.TRUE.equals(s.strike));
      c.setObfuscated(Boolean.TRUE.equals(s.obf));
      if (s.clickAction != null) {
         Action action = clickAction(s.clickAction);
         if (action != null) {
            c.setClickEvent(new ClickEvent(action, s.clickValue));
         }
      }

      if (s.hover != null) {
         c.setHoverEvent(new HoverEvent(net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT, new BaseComponent[]{component(s.hover)}));
      }

      return c;
   }

   private static Action clickAction(String a) {
      String name;
      switch (a) {
         case "run_command":
            name = "RUN_COMMAND";
            break;
         case "suggest_command":
            name = "SUGGEST_COMMAND";
            break;
         case "open_url":
            name = "OPEN_URL";
            break;
         case "copy_to_clipboard":
            name = "COPY_TO_CLIPBOARD";
            break;
         case "change_page":
            name = "CHANGE_PAGE";
            break;
         default:
            return null;
      }

      try {
         return Action.valueOf(name);
      } catch (IllegalArgumentException var4) {
         return Action.SUGGEST_COMMAND;
      }
   }

   static {
      String[] names = new String[]{
         "black",
         "dark_blue",
         "dark_green",
         "dark_aqua",
         "dark_red",
         "dark_purple",
         "gold",
         "gray",
         "dark_gray",
         "blue",
         "green",
         "aqua",
         "red",
         "light_purple",
         "yellow",
         "white"
      };

      for (int i = 0; i < names.length; i++) {
         NAMED.put(names[i], PALETTE[i]);
      }

      NAMED.put("grey", PALETTE[7]);
      NAMED.put("dark_grey", PALETTE[8]);
      smallCapsOn = true;
   }

   private static class Gradient {
      final int[] colors;
      final int length;
      int index;

      Gradient(int[] colors, int length) {
         this.colors = colors;
         this.length = Math.max(1, length);
      }

      int next() {
         int i = this.index++;
         if (this.colors.length == 1) {
            return this.colors[0];
         } else {
            double t = this.length <= 1 ? 0.0 : (double)i / (this.length - 1);
            if (t > 1.0) {
               t = 1.0;
            }

            double pos = t * (this.colors.length - 1);
            int a = (int)Math.floor(pos);
            if (a >= this.colors.length - 1) {
               return this.colors[this.colors.length - 1];
            } else {
               double f = pos - a;
               return Text.mix(this.colors[a], this.colors[a + 1], f);
            }
         }
      }
   }

   private interface Modifier {
      void apply(Text.Style var1, Text.Node var2);
   }

   private static final class Node {
      String text;
      String name;
      boolean legacy;
      Text.Modifier mod;
      final List<Text.Node> children = new ArrayList<>();

      private Node() {
      }
   }

   static final class Span {
      final String text;
      final Text.Style style;

      Span(String text, Text.Style style) {
         this.text = text;
         this.style = style;
      }
   }

   static final class Style {
      Integer rgb;
      char code;
      Boolean bold;
      Boolean italic;
      Boolean underlined;
      Boolean strike;
      Boolean obf;
      boolean smallcaps;
      String clickAction;
      String clickValue;
      String hover;
      Text.Gradient gradient;

      Text.Style copy() {
         Text.Style s = new Text.Style();
         s.rgb = this.rgb;
         s.code = this.code;
         s.bold = this.bold;
         s.italic = this.italic;
         s.underlined = this.underlined;
         s.strike = this.strike;
         s.obf = this.obf;
         s.smallcaps = this.smallcaps;
         s.clickAction = this.clickAction;
         s.clickValue = this.clickValue;
         s.hover = this.hover;
         s.gradient = this.gradient;
         return s;
      }

      boolean same(Text.Style o) {
         return o != null
            && eq(this.rgb, o.rgb)
            && this.code == o.code
            && eq(this.bold, o.bold)
            && eq(this.italic, o.italic)
            && eq(this.underlined, o.underlined)
            && eq(this.strike, o.strike)
            && eq(this.obf, o.obf)
            && eq(this.clickAction, o.clickAction)
            && eq(this.clickValue, o.clickValue)
            && eq(this.hover, o.hover);
      }

      private static boolean eq(Object a, Object b) {
         return a == null ? b == null : a.equals(b);
      }
   }
}
