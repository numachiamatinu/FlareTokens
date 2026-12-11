package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.ConfigWriter;
import dev.tmdevelopment.flaretokens.util.Num;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

/**
 * How every {@link Opt} is drawn and changed, the same in the sections of /tokens settings and in their submenus:
 * name in the colour of the icon, what it does, the value, what the server is missing (version, pack), the clicks.
 */
final class OptView {
   private OptView() {
   }

   static ConfigurationSection config(FlareTokens plugin, Opt o) {
      if ("visuals.yml".equals(o.file)) {
         return plugin.visuals().config();
      }

      return "config.yml".equals(o.file) || o.file == null ? plugin.getConfig() : file(plugin, o.file);
   }

   private static final java.util.Map<String, Object[]> FILES = new java.util.concurrent.ConcurrentHashMap<>();

   /** Another file of the plugin (quests.yml, drops.yml), read again when it changed on disk. */
   static org.bukkit.configuration.file.YamlConfiguration file(FlareTokens plugin, String name) {
      java.io.File f = new java.io.File(plugin.getDataFolder(), name);
      long stamp = f.lastModified() * 31L + f.length();
      Object[] c = FILES.get(name);
      if (c == null || (Long) c[0] != stamp) {
         c = new Object[]{stamp, org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(f)};
         FILES.put(name, c);
      }

      return (org.bukkit.configuration.file.YamlConfiguration) c[1];
   }

   /** After a change of a file: the part of the plugin that reads it reads it again. */
   static void reload(FlareTokens plugin, String file) {
      if ("visuals.yml".equals(file)) {
         plugin.visuals().load();
      } else if ("quests.yml".equals(file)) {
         plugin.quests().load();
      } else if ("drops.yml".equals(file)) {
         plugin.drops().load();
      } else {
         plugin.applyConfig();
      }
   }

   static boolean on(FlareTokens plugin, Opt o) {
      String path = o.kind == Opt.Kind.OPEN ? o.status : o.path;
      return path != null && config(plugin, o).getBoolean(path, o.def instanceof Boolean ? (Boolean) o.def : false);
   }

   private static String lang(FlareTokens plugin, String path) {
      return plugin.lang().raw(path);
   }

   static String onOff(FlareTokens plugin, boolean v) {
      return lang(plugin, v ? "gui.common.on" : "gui.common.off");
   }

   static String unit(FlareTokens plugin, String unit, String n) {
      if (unit == null || unit.isEmpty()) {
         return n;
      }

      // one token, one line: the word of one where the language has it
      String key = "gui.opt-common.unit." + unit + ("1".equals(n) ? "-one" : "");
      String text = lang(plugin, key);
      if (text.startsWith("&cMissing")) {
         text = lang(plugin, "gui.opt-common.unit." + unit);
      }

      return text.replace("{n}", n);
   }

   static String trimDecimal(double v) {
      return v == Math.floor(v) && Math.abs(v) < 1.0E15 ? String.valueOf((long) v) : String.valueOf(v);
   }

   /** The value as players read it: Enabled, 1,000 tokens, 2.5%, -, ... */
   static String value(FlareTokens plugin, Opt o, org.bukkit.entity.Player viewer) {
      if (o.shown != null) {
         return o.shown.apply(viewer);
      }

      ConfigurationSection c = config(plugin, o);
      switch (o.kind) {
         case TOGGLE:
            return onOff(plugin, on(plugin, o));
         case OPEN:
            return o.status == null ? null : onOff(plugin, on(plugin, o));
         case NUMBER: {
            long v = c.getLong(o.path, o.def instanceof Number ? ((Number) o.def).longValue() : 0L);
            return o.zeroOff && v <= 0L ? onOff(plugin, false) : unit(plugin, o.unit, o.plain ? String.valueOf(v) : Num.commas(v));
         }
         case PERCENT:
            return trimDecimal(c.getDouble(o.path, o.def instanceof Number ? ((Number) o.def).doubleValue() : 0.0)) + "%";
         case DECIMAL:
            return unit(plugin, o.unit, trimDecimal(c.getDouble(o.path, o.def instanceof Number ? ((Number) o.def).doubleValue() : 0.0)));
         case SECRET: {
            String v = c.getString(o.path, "");
            return v == null || v.isEmpty() ? "-" : lang(plugin, "gui.opt-common.hidden");
         }
         case LIST:
         case LINES: {
            List<String> l = c.getStringList(o.path);
            if (l.isEmpty()) {
               return "-";
            }

            if (o.kind == Opt.Kind.LINES) {
               return lang(plugin, l.size() == 1 ? "gui.opt-common.line" : "gui.opt-common.lines").replace("{n}", String.valueOf(l.size()));
            }

            // empty places of a list by position (items in hand) show as -
            List<String> shown = new ArrayList<>();
            for (String i : l) {
               shown.add(i == null || i.trim().isEmpty() ? "-" : i);
            }

            return String.join(", ", shown);
         }
         case CHOICE: {
            String v = String.valueOf(c.get(o.path, o.def));
            if (v.trim().isEmpty()) {
               return lang(plugin, "gui.opt-common.choice.space");
            }

            String named = lang(plugin, (o.choiceLang != null ? o.choiceLang : "gui.opt-common.choice") + "." + v.toLowerCase(Locale.ROOT).replace(' ', '-'));
            return named.startsWith("&cMissing") ? v : named;
         }
         case TEXT: {
            String v = c.getString(o.path, o.def == null ? "" : String.valueOf(o.def));
            if (v == null || v.trim().isEmpty()) {
               return "-";
            }

            // a plain value (MySQL options): its & are letters, not colours
            return o.raw ? v.replace("&", "\uFF06") : v + "&r";
         }
         default:
            return null;
      }
   }

   static ItemStack render(Gui g, FlareTokens plugin, Opt o) {
      String base = "gui.opt." + o.key;
      boolean grey = (o.kind == Opt.Kind.TOGGLE && !on(plugin, o)) || (o.kind == Opt.Kind.NUMBER && o.zeroOff && config(plugin, o).getLong(o.path, 0L) <= 0L);
      boolean missing = o.need != null && !o.need.ok();
      String material = grey || missing ? "GRAY_DYE" : o.icon;
      List<String> lore = new ArrayList<>();
      for (String l : plugin.lang().lines(base + ".info")) {
         lore.add("&#CFCADF" + l);
      }

      if (o.kind == Opt.Kind.LINES) {
         // the lines themselves, as they will look
         List<String> l = config(plugin, o).getStringList(o.path);
         for (int i = 0; i < Math.min(6, l.size()); i++) {
            lore.add("&#5F5A70| &r" + l.get(i));
         }
      }

      String v = value(plugin, o, g.viewer);
      if (v != null) {
         lore.add("");
         String label = lang(plugin, o.kind == Opt.Kind.TOGGLE || o.kind == Opt.Kind.OPEN && o.status != null ? "gui.opt-common.status" : "gui.opt-common.current");
         lore.add("&#9A95B0<sc>" + label + "</sc> &#F4F1FF" + v);
      }

      if (o.warn != null) {
         String w = o.warn.get();
         if (w != null) {
            lore.add(w);
         }
      }

      if (o.restart) {
         lore.add(lang(plugin, "gui.opt-common.restart"));
      }

      if (o.need != null) {
         lore.addAll(o.need.missing(plugin));
      }

      if (o.pack && (o.need == null || o.need.ok())) {
         lore.add(lang(plugin, "gui.need.pack"));
      }

      if (o.packLang) {
         lore.add(lang(plugin, "gui.need.pack-lang"));
      }

      if (o.kind == Opt.Kind.OPEN && o.target != null) {
         // what is inside the submenu, with the values, as on the sections of the home
         Options.Sub sub = Options.get(plugin, o.target);
         if (sub != null) {
            List<Opt> children = new ArrayList<>(sub.opts.get());
            // its on / off is already the value above
            children.removeIf(c -> "on".equals(c.key) && o.status != null);
            List<String> inside = contents(plugin, children, g.viewer);
            if (!inside.isEmpty()) {
               lore.add("");
               lore.addAll(inside);
            }
         }
      }

      for (String h : hints(plugin, o)) {
         lore.add("&#7D7893[<sc>" + h + "</sc>]");
      }

      String name = "{color}" + (o.name != null ? o.name : lang(plugin, base + ".name"));
      ItemStack item = g.item(material, name, lore, false);
      if (o.count > 1) {
         item.setAmount(o.count);
      }
      return Gui.symbol(item, material, "gui.settings.opt." + o.key);
   }

   /** One line per option: coloured symbol, grey name, value (Enabled green, Disabled red, the rest in the symbol's colour). */
   static List<String> contents(FlareTokens plugin, List<Opt> opts, org.bukkit.entity.Player viewer) {
      List<String> out = new ArrayList<>();
      String on = dev.tmdevelopment.flaretokens.util.Text.plain(onOff(plugin, true)).trim();
      String off = dev.tmdevelopment.flaretokens.util.Text.plain(onOff(plugin, false)).trim();
      for (Opt c : opts) {
         if (out.size() >= 16) {
            break;
         }

         String path = "gui.settings.opt." + c.key;
         String glyph = dev.tmdevelopment.flaretokens.util.TitleColors.symbol(path);
         String color = dev.tmdevelopment.flaretokens.util.TitleColors.symbolColor(c.icon, path + (c.name == null ? "" : c.name));
         String name = label(plugin, c);
         StringBuilder line = new StringBuilder(color).append(glyph == null ? "\u25aa" : glyph).append(" &#A9A4BC").append(name);
         String v;
         try {
            v = c.kind == Opt.Kind.ACTION && c.shown == null ? null : value(plugin, c, viewer);
         } catch (RuntimeException e) {
            v = null;
         }

         if (v != null) {
            String plain = dev.tmdevelopment.flaretokens.util.Text.plain(v).trim();
            if (plain.length() > 28) {
               plain = plain.substring(0, 27) + "\u2026";
            }

            String vc = plain.equalsIgnoreCase(on) ? "&#5EE08E" : (plain.equalsIgnoreCase(off) ? "&#FF6B6B" : color);
            boolean ownColors = !v.trim().equals(plain) && plain.length() <= 28 && !plain.equalsIgnoreCase(on) && !plain.equalsIgnoreCase(off);
            if (ownColors) {
               // a text with its own colours (chat prefix, titles): shown as it really looks
               line.append(" &#5F5A70\u00b7 &r").append(v.trim());
            } else {
               line.append(" &#5F5A70\u00b7 ").append(vc).append(plain.replace("&", "\uFF06"));
            }
         }

         out.add(line.toString());
      }

      return out;
   }

   private static List<String> hints(FlareTokens plugin, Opt o) {
      switch (o.kind) {
         case TOGGLE:
            return Arrays.asList(lang(plugin, "gui.opt-common.click-toggle"));
         case CHOICE:
            return Arrays.asList(lang(plugin, "gui.opt-common.click-next"), lang(plugin, "gui.opt-common.right-previous"));
         case OPEN:
            return Arrays.asList(lang(plugin, "gui.opt-common.click-open"));
         case ACTION:
            String h = plugin.lang().raw("gui.opt." + o.key + ".click");
            return Arrays.asList(h.startsWith("&cMissing") ? lang(plugin, "gui.opt-common.click-do") : h);
         default:
            return Arrays.asList(lang(plugin, "gui.opt-common.click-change"), lang(plugin, "gui.opt-common.right-reset"));
      }
   }

   static String hint(FlareTokens plugin, Opt o) {
      // what kind of value, with an example: a colour, an item, a day...
      String kind = o.valid == Opt.COLOR || o.valid == Opt.COLOR_REQUIRED ? "color" : o.valid == Opt.MATERIAL ? "item" : o.valid == Opt.DATE ? "date"
         : o.valid == Opt.DURATION ? "duration" : null;
      if (kind != null) {
         String h = lang(plugin, "gui.opt-common.hint-" + kind + (o.kind == Opt.Kind.LIST ? "-list" : ""));
         if (!h.startsWith("&cMissing")) {
            return h + (o.valid == Opt.COLOR || o.valid == Opt.DATE ? lang(plugin, "gui.opt-common.hint-or-none") : "");
         }
      }

      switch (o.kind) {
         case NUMBER:
            return lang(plugin, "gui.opt-common.hint-number").replace("{min}", Num.commas(o.min)).replace("{max}", o.max == Long.MAX_VALUE ? "∞" : Num.commas(o.max));
         case PERCENT:
            return lang(plugin, "gui.opt-common.hint-percent");
         case DECIMAL:
            return lang(plugin, "gui.opt-common.hint-decimal");
         case LIST:
            return lang(plugin, "gui.opt-common.hint-list");
         case LINES:
            return lang(plugin, "gui.opt-common.hint-lines");
         default:
            String own = plugin.lang().raw("gui.opt." + o.key + ".hint");
            return own.startsWith("&cMissing") ? lang(plugin, "gui.opt-common.hint-text") : own;
      }
   }

   /** A click on the item of an option. */
   static void click(Gui g, FlareTokens plugin, Opt o, InventoryClickEvent e) {
      ConfigurationSection c = config(plugin, o);
      switch (o.kind) {
         case TOGGLE: {
            boolean now = on(plugin, o);
            write(g, plugin, o, !now, onOff(plugin, !now));
            g.refresh();
            return;
         }
         case CHOICE: {
            String now = String.valueOf(c.get(o.path, o.def));
            int i = Arrays.asList(o.choices).indexOf(now);
            int next = e.isRightClick() ? (i <= 0 ? o.choices.length - 1 : i - 1) : (i + 1) % o.choices.length;
            String v = o.choices[next];
            Object stored = v.equals("true") || v.equals("false") ? (Object) Boolean.valueOf(v) : v;
            write(g, plugin, o, stored, v);
            g.refresh();
            return;
         }
         case OPEN:
         case ACTION:
            if (o.action != null) {
               o.action.accept(g, e);
            }

            return;
         default:
            if (e.isRightClick()) {
               reset(g, plugin, o);
               g.refresh();
               return;
            }

            ask(g, plugin, o);
      }
   }

   private static void reset(Gui g, FlareTokens plugin, Opt o) {
      if (o.kind == Opt.Kind.LIST || o.kind == Opt.Kind.LINES) {
         List<String> def = new ArrayList<>();
         ConfigurationSection d = config(plugin, o).getDefaultSection();
         if (d != null && d.isList(o.path)) {
            def = d.getStringList(o.path);
         }

         if (ConfigWriter.putList(plugin, o.file, o.path, def)) {
            after(plugin, o);
            plugin.lang().send(g.viewer, "settings.changed", "{option}", label(plugin, o), "{value}", "&f" + (def.isEmpty() ? "-" : String.join(", ", def)));
         }

         return;
      }

      Object def = o.def;
      ConfigurationSection d = config(plugin, o).getDefaultSection();
      if (d != null && d.isSet(o.path)) {
         def = d.get(o.path);
      }

      write(g, plugin, o, def == null ? "" : def, def == null ? "-" : String.valueOf(def));
   }

   static String label(FlareTokens plugin, Opt o) {
      String own = o.owner != null && "on".equals(o.key) ? o.owner + " · " : "";
      return own + (o.name != null ? o.name : lang(plugin, "gui.opt." + o.key + ".name")).replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "");
   }

   private static void ask(Gui g, FlareTokens plugin, Opt o) {
      ConfigurationSection c = config(plugin, o);
      String current;
      if (o.kind == Opt.Kind.SECRET) {
         current = "";
      } else if (o.kind == Opt.Kind.LIST) {
         current = String.join(" ", c.getStringList(o.path));
      } else if (o.kind == Opt.Kind.LINES) {
         current = String.join(" | ", c.getStringList(o.path));
      } else {
         Object v = c.get(o.path, o.def);
         current = v == null ? "" : (v instanceof Double ? trimDecimal((Double) v) : String.valueOf(v));
      }

      plugin.chatInput().ask(g.viewer, "settings.ask-option", current, text -> {
         String t = text.trim();
         Object value = null;
         String shown = t;
         switch (o.kind) {
            case NUMBER: {
               long v = Num.parse(t);
               if (v >= o.min && v <= o.max) {
                  value = v;
                  shown = o.zeroOff && v == 0L ? onOff(plugin, false) : unit(plugin, o.unit, Num.commas(v));
               }

               break;
            }
            case PERCENT:
            case DECIMAL: {
               double v = Num.parseDouble(t.replace("%", "").replace(",", "."), -1.0);
               double max = o.kind == Opt.Kind.PERCENT ? 100.0 : o.dmax;
               if (v >= 0.0 && v <= max && !Double.isNaN(v)) {
                  value = v;
                  shown = trimDecimal(v) + (o.kind == Opt.Kind.PERCENT ? "%" : "");
               }

               break;
            }
            case LIST:
            case LINES: {
               List<String> items = new ArrayList<>();
               if (!t.equals("-")) {
                  for (String part : t.split(o.kind == Opt.Kind.LINES ? "\\s*\\|\\s*" : "[\\s,]+")) {
                     if (!part.isEmpty()) {
                        // in a list by position, - keeps a place empty
                        items.add(part.equals("-") ? "" : part);
                     }
                  }
               }

               boolean ok = true;
               if (o.valid != null) {
                  for (String i : items) {
                     ok &= o.valid.test(i);
                  }
               }

               if (ok) {
                  if (ConfigWriter.putList(plugin, o.file, o.path, items)) {
                     after(plugin, o);
                     plugin.lang().send(g.viewer, "settings.changed", "{option}", label(plugin, o), "{value}", "&f" + (items.isEmpty() ? "-" : String.join(o.kind == Opt.Kind.LINES ? " | " : ", ", items)));
                  }
               } else {
                  plugin.lang().send(g.viewer, "settings.option-invalid", "{input}", t, "{hint}", hint(plugin, o));
               }

               g.openLater();
               return;
            }
            default: {
               String v = t.equals("-") ? "" : t;
               if (o.valid == null || o.valid.test(v)) {
                  if (o.valid == Opt.COLOR || o.valid == Opt.COLOR_REQUIRED) {
                     v = v.isEmpty() ? "" : "#" + v.replace("&", "").replace("#", "").toUpperCase(Locale.ROOT);
                  } else if (o.valid == Opt.MATERIAL) {
                     v = v.toUpperCase(Locale.ROOT);
                  }

                  value = v;
                  shown = o.kind == Opt.Kind.SECRET ? lang(plugin, "gui.opt-common.hidden") : (v.isEmpty() ? "-" : v);
               }
            }
         }

         if (value == null) {
            plugin.lang().send(g.viewer, "settings.option-invalid", "{input}", t, "{hint}", hint(plugin, o));
         } else {
            write(g, plugin, o, value, shown);
         }

         g.openLater();
      }, g::openLater, "{option}", label(plugin, o), "{hint}", hint(plugin, o));
   }

   private static void write(Gui g, FlareTokens plugin, Opt o, Object value, String shown) {
      if (ConfigWriter.put(plugin, o.file, o.path, value)) {
         after(plugin, o);
         plugin.lang().send(g.viewer, "settings.changed", "{option}", label(plugin, o), "{value}", "&f" + shown);
      }
   }

   private static void after(FlareTokens plugin, Opt o) {
      reload(plugin, o.file);

      if (o.after != null) {
         o.after.run();
      }
   }
}
