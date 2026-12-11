package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.visual.Need;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import org.bukkit.entity.Player;

/**
 * One setting of a settings menu: what it changes (file and path), how it is shown and how it is changed. Built with
 * the small factories below; the menus draw and edit every kind the same way.
 */
final class Opt {
   enum Kind {
      /** on / off */
      TOGGLE,
      /** a whole number (amount, seconds...) */
      NUMBER,
      /** a percent 0-100, decimals allowed */
      PERCENT,
      /** a number with decimals */
      DECIMAL,
      /** a text */
      TEXT,
      /** a hidden text (passwords, webhooks): the value is never shown */
      SECRET,
      /** a list of words (space or comma between them) */
      LIST,
      /** a list of lines (| between them) */
      LINES,
      /** one value of a fixed list: left click the next one, right click the one before */
      CHOICE,
      /** opens another menu */
      OPEN,
      /** does something */
      ACTION
   }

   final Kind kind;
   final String key;
   String icon;
   String file = "config.yml";
   String path;
   Object def;
   long min = 0L;
   long max = Long.MAX_VALUE;
   double dmax = 100.0;
   String unit = "";
   boolean zeroOff;
   /** a number written as it is (a port, a year): no thousands separator */
   boolean plain;
   String[] choices = new String[0];
   Predicate<String> valid;
   Need need;
   boolean pack;
   boolean restart;
   /** OPEN: the menu to open */
   String target;
   /** OPEN: the path of the on / off shown as its value */
   String status;
   BiConsumer<Gui, org.bukkit.event.inventory.InventoryClickEvent> action;
   /** a value shown instead of the stored one (ACTION, OPEN) */
   Function<Player, String> shown;
   /** after a change (reload of a part) */
   Runnable after;
   String[] info = new String[0];
   /** a warning line when something else must be on first (a toast switch while toasts are off) */
   java.util.function.Supplier<String> warn;

   /** how many items the icon shows (a day: 7 clocks for day 7), so items of a list never look the same */
   int count = 1;

   Opt count(String n) {
      try {
         this.count = Math.max(1, Math.min(64, Integer.parseInt(n.trim())));
      } catch (NumberFormatException ignored) {
      }

      return this;
   }

   Opt warn(java.util.function.Supplier<String> w) {
      this.warn = w;
      return this;
   }

   /** the submenu it is in, for the messages ("Pay window · Status is now Disabled") */
   String owner;
   /** a name of its own instead of the one of the language file (a board, a style) */
   String name;

   private Opt(Kind kind, String key, String icon) {
      this.kind = kind;
      this.key = key;
      this.icon = icon;
   }

   static Opt toggle(String key, String icon, String path, boolean def) {
      Opt o = new Opt(Kind.TOGGLE, key, icon);
      o.path = path;
      o.def = def;
      return o;
   }

   static Opt number(String key, String icon, String path, long def, String unit) {
      Opt o = new Opt(Kind.NUMBER, key, icon);
      o.path = path;
      o.def = def;
      o.unit = unit;
      return o;
   }

   static Opt percent(String key, String icon, String path, double def) {
      Opt o = new Opt(Kind.PERCENT, key, icon);
      o.path = path;
      o.def = def;
      return o;
   }

   static Opt decimal(String key, String icon, String path, double def, double max, String unit) {
      Opt o = new Opt(Kind.DECIMAL, key, icon);
      o.path = path;
      o.def = def;
      o.dmax = max;
      o.unit = unit;
      return o;
   }

   static Opt text(String key, String icon, String path, String def) {
      Opt o = new Opt(Kind.TEXT, key, icon);
      o.path = path;
      o.def = def;
      return o;
   }

   static Opt secret(String key, String icon, String path) {
      Opt o = new Opt(Kind.SECRET, key, icon);
      o.path = path;
      o.def = "";
      return o;
   }

   static Opt list(String key, String icon, String path) {
      Opt o = new Opt(Kind.LIST, key, icon);
      o.path = path;
      return o;
   }

   static Opt lines(String key, String icon, String path) {
      Opt o = new Opt(Kind.LINES, key, icon);
      o.path = path;
      return o;
   }

   static Opt choice(String key, String icon, String path, String def, String... choices) {
      Opt o = new Opt(Kind.CHOICE, key, icon);
      o.path = path;
      o.def = def;
      o.choices = choices;
      return o;
   }

   static Opt open(String key, String icon, String target, String status) {
      Opt o = new Opt(Kind.OPEN, key, icon);
      o.target = target;
      o.status = status;
      return o;
   }

   static Opt action(String key, String icon, BiConsumer<Gui, org.bukkit.event.inventory.InventoryClickEvent> action) {
      Opt o = new Opt(Kind.ACTION, key, icon);
      o.action = action;
      return o;
   }

   Opt in(String file) {
      this.file = file;
      return this;
   }

   Opt range(long min, long max) {
      this.min = min;
      this.max = max;
      return this;
   }

   Opt plain() {
      this.plain = true;
      return this;
   }

   Opt zeroOff() {
      this.zeroOff = true;
      return this;
   }

   Opt valid(Predicate<String> p) {
      this.valid = p;
      return this;
   }

   Opt need(Need n) {
      this.need = n;
      return this;
   }

   Opt pack() {
      this.pack = true;
      return this;
   }

   /** needs the language file of the pack (the toast header), not pictures */
   boolean packLang;

   Opt packLang() {
      this.packLang = true;
      return this;
   }

   Opt restart() {
      this.restart = true;
      return this;
   }

   Opt after(Runnable r) {
      this.after = r;
      return this;
   }

   /** a text shown as written, & included (not a coloured text) */
   boolean raw;

   Opt raw() {
      this.raw = true;
      return this;
   }

   /** CHOICE: where the names of the values are (gui.opt-common.choice by default) */
   String choiceLang;

   Opt labels(String langPath) {
      this.choiceLang = langPath;
      return this;
   }

   Opt named(String n) {
      this.name = n;
      return this;
   }

   Opt shown(Function<Player, String> f) {
      this.shown = f;
      return this;
   }

   /** the on / off of the file other than config.yml, for OPEN items of visuals.yml */
   Opt statusIn(String file) {
      this.file = file;
      return this;
   }

   static final Predicate<String> COLOR = s -> s.trim().isEmpty() || s.trim().replace("&", "").matches("#?[0-9A-Fa-f]{6}");
   static final Predicate<String> COLOR_REQUIRED = s -> s.trim().replace("&", "").matches("#?[0-9A-Fa-f]{6}");
   static final Predicate<String> DATE = s -> s.trim().isEmpty() || s.trim().matches("\\d{4}-\\d{2}-\\d{2}");
   static final Predicate<String> MATERIAL = s -> org.bukkit.Material.matchMaterial(s.trim()) != null;
   static final Predicate<String> TIMES = s -> s.trim().matches("(\\d{1,2}:\\d{2})([\\s,]+\\d{1,2}:\\d{2})*");
   static final Predicate<String> DURATION = s -> s.trim().matches("(\\d+\\s*[smhdw]\\s*)+");
}
