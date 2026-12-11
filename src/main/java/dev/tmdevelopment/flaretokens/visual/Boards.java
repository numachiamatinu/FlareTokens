package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.inventory.ItemStack;

/**
 * Leaderboards floating in the world and podiums with the statues of the first players.
 *
 * <p>Everything is drawn with entities that are never saved: on a restart, a crash or when the chunk unloads they go
 * away by themselves, and the next refresh draws them again when the place is loaded. A refresh only changes the texts
 * that changed; the whole board is drawn again only when its size changes (a longer name, a bigger amount).
 */
public final class Boards {
   static final String TAG = "flaretokens_visual";
   private static final String WIDTHS =
      "42466662444626266666666666225656766666666466666666666666666464663666665662653666666646666664247";
   private final FlareTokens plugin;
   private final Visuals visuals;
   private final Map<String, Drawn> boards = new HashMap<>();
   private final Map<String, Drawn> podiums = new HashMap<>();

   /** What is in the world for one board or podium. */
   private static final class Drawn {
      final List<Entity> parts = new ArrayList<>();
      final Map<Integer, Entity> labels = new HashMap<>();
      final Map<Integer, Entity> statues = new HashMap<>();
      final Map<Integer, String> who = new HashMap<>();
      /** before 1.19.4: the label lines of each place, one armor stand per line */
      final Map<Integer, List<Entity>> lines = new HashMap<>();
      String shape = "";
      List<String> texts = new ArrayList<>();

      boolean alive() {
         for (Entity e : this.parts) {
            if (e == null || !e.isValid()) {
               return false;
            }
         }

         return !this.parts.isEmpty() || !this.statues.isEmpty() || !this.labels.isEmpty();
      }

      void remove() {
         for (Entity e : this.parts) {
            if (e != null) {
               e.remove();
            }
         }

         for (Entity e : this.labels.values()) {
            e.remove();
         }

         for (Entity e : this.statues.values()) {
            e.remove();
         }

         for (List<Entity> l : this.lines.values()) {
            for (Entity e : l) {
               e.remove();
            }
         }

         this.lines.clear();

         this.parts.clear();
         this.labels.clear();
         this.statues.clear();
         this.who.clear();
         this.texts.clear();
         this.shape = "";
      }
   }

   Boards(FlareTokens plugin, Visuals visuals) {
      this.plugin = plugin;
      this.visuals = visuals;
   }

   // ---- places written as "world, x, y, z, yaw"

   public static String place(Location l) {
      return l.getWorld().getName() + ", " + round(l.getX()) + ", " + round(l.getY()) + ", " + round(l.getZ()) + ", " + Math.round(l.getYaw());
   }

   private static String round(double v) {
      return String.valueOf(Math.round(v * 100.0) / 100.0);
   }

   public static Location place(String s) {
      if (s == null) {
         return null;
      }

      String[] p = s.split("\\s*[,;]\\s*|\\s+");
      if (p.length < 4) {
         return null;
      }

      World w = Bukkit.getWorld(p[0].trim());
      if (w == null) {
         return null;
      }

      try {
         float yaw = p.length > 4 ? Float.parseFloat(p[4]) : 0.0F;
         return new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), yaw, 0.0F);
      } catch (NumberFormatException e) {
         return null;
      }
   }

   // ---- the ranking

   /** balance, daily, weekly, monthly or season */
   List<Storage.Account> ranking(String kind) {
      String k = kind == null ? "balance" : kind.toLowerCase(Locale.ROOT);
      List<Storage.Account> list = k.equals("balance") ? this.plugin.tokens().top() : this.plugin.tokens().top(k);
      return list == null ? Collections.<Storage.Account>emptyList() : list;
   }

   String rankingName(String kind) {
      return this.plugin.lang().raw("visuals.ranking." + (kind == null ? "balance" : kind.toLowerCase(Locale.ROOT)));
   }

   // ---- refresh

   void refresh() {
      ConfigurationSection lb = this.visuals.config().getConfigurationSection("leaderboards.boards");
      boolean lbOn = this.visuals.config().getBoolean("leaderboards.enabled", false);
      java.util.Set<String> seen = new java.util.HashSet<>();
      if (lb != null && lbOn) {
         for (String id : lb.getKeys(false)) {
            ConfigurationSection c = lb.getConfigurationSection(id);
            if (c != null && c.getBoolean("enabled", true)) {
               seen.add(id);
               this.board(id, c);
            }
         }
      }

      for (String id : new ArrayList<>(this.boards.keySet())) {
         if (!seen.contains(id)) {
            Drawn d = this.boards.remove(id);
            this.onPlace(d, d::remove);
         }
      }

      ConfigurationSection pd = this.visuals.config().getConfigurationSection("podiums.boards");
      boolean pdOn = this.visuals.config().getBoolean("podiums.enabled", false);
      seen.clear();
      if (pd != null && pdOn) {
         for (String id : pd.getKeys(false)) {
            ConfigurationSection c = pd.getConfigurationSection(id);
            if (c != null && c.getBoolean("enabled", true)) {
               seen.add(id);
               this.podium(id, c);
            }
         }
      }

      for (String id : new ArrayList<>(this.podiums.keySet())) {
         if (!seen.contains(id)) {
            Drawn d = this.podiums.remove(id);
            this.onPlace(d, d::remove);
         }
      }
   }

   private void onPlace(Drawn d, Runnable r) {
      Entity any = null;
      for (Entity e : d.parts) {
         any = e;
         break;
      }

      if (any == null && !d.statues.isEmpty()) {
         any = d.statues.values().iterator().next();
      }

      if (any == null && !d.labels.isEmpty()) {
         any = d.labels.values().iterator().next();
      }

      if (any == null || !Sched.FOLIA && Bukkit.isPrimaryThread()) {
         // also while the plugin turns off, when no task can be scheduled any more
         r.run();
      } else {
         Sched.at(any.getLocation(), r);
      }
   }

   /** A place of a board or podium lies in this chunk. */
   boolean hasPlaceIn(org.bukkit.Chunk chunk) {
      String world = chunk.getWorld().getName();
      for (String kind : new String[]{"leaderboards", "podiums"}) {
         ConfigurationSection all = this.visuals.config().getConfigurationSection(kind + ".boards");
         if (all == null) {
            continue;
         }

         for (String id : all.getKeys(false)) {
            List<String> places = new ArrayList<>();
            places.add(all.getString(id + ".location", ""));
            places.add(all.getString(id + ".title.location", ""));
            ConfigurationSection p = all.getConfigurationSection(id + ".places");
            if (p != null) {
               for (String k : p.getKeys(false)) {
                  places.add(p.getString(k, ""));
               }
            }

            for (String raw : places) {
               if (raw == null || !raw.startsWith(world)) {
                  continue;
               }

               Location l = place(raw);
               if (l != null && l.getBlockX() >> 4 == chunk.getX() && l.getBlockZ() >> 4 == chunk.getZ()) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   void removeAll() {
      for (Drawn d : this.boards.values()) {
         this.onPlace(d, d::remove);
      }

      for (Drawn d : this.podiums.values()) {
         this.onPlace(d, d::remove);
      }

      this.boards.clear();
      this.podiums.clear();
   }

   /** Redraws one board at once (after a move or a change of style). */
   public void redraw(String id) {
      Drawn d = this.boards.remove(id);
      if (d != null) {
         this.onPlace(d, d::remove);
      }

      Drawn p = this.podiums.remove(id);
      if (p != null) {
         this.onPlace(p, p::remove);
      }

      Sched.globalLater(2L, this::refresh);
   }

   private static boolean loaded(Location l) {
      return l != null && l.getWorld() != null && l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4);
   }

   // ---- leaderboard

   private ConfigurationSection style(String kind, String name) {
      ConfigurationSection styles = this.visuals.config().getConfigurationSection(kind + ".styles");
      if (styles == null) {
         return this.visuals.config().createSection(kind + ".styles.default");
      }

      ConfigurationSection s = styles.getConfigurationSection(name == null ? "default" : name);
      if (s == null) {
         s = styles.getConfigurationSection("default");
      }

      return s == null ? styles.createSection("default") : s;
   }

   private void board(String id, ConfigurationSection c) {
      Location at = place(c.getString("location", ""));
      if (at == null) {
         return;
      }

      Sched.at(at, () -> {
         Drawn d = this.boards.computeIfAbsent(id, k -> new Drawn());
         if (!loaded(at)) {
            return;
         }

         ConfigurationSection st = this.style("leaderboards", c.getString("style", "default"));
         String kind = c.getString("ranking", "balance");
         int size = Math.max(1, Math.min(100, c.getInt("size", 10)));
         List<Storage.Account> top = this.ranking(kind);
         String[] pairs = new String[]{"{ranking}", this.rankingName(kind), "{size}", String.valueOf(size), "{refresh}", this.refreshText(), "{board}", id};
         List<String> header = this.lines(st.getStringList("header"), pairs);
         List<String> footer = this.lines(st.getStringList("footer"), pairs);
         List<String[]> rows = new ArrayList<>();
         for (int i = 0; i < size; i++) {
            rows.add(this.row(st, i, i < top.size() ? top.get(i) : null, pairs));
         }

         boolean columns = !"lines".equalsIgnoreCase(st.getString("layout", "columns"));
         if (Need.DISPLAY.ok()) {
            String g = c.getString("columns", "auto");
            int groups = g.equalsIgnoreCase("auto") ? (size <= 15 ? 1 : (size <= 40 ? 2 : 3)) : (int) Math.max(1L, Num.parse(g));
            this.drawDisplays(d, at, st, header, footer, rows, columns, groups);
         } else {
            this.drawStands(d, at, st, header, footer, rows);
         }
      });
   }

   String refreshText() {
      long s = Math.max(5L, this.visuals.config().getLong("leaderboards.refresh-seconds", 30L));
      long top = Math.max(10L, this.plugin.getConfig().getLong("top.refresh-seconds", 60L));
      long every = Math.max(s, top);
      return every % 60L == 0L
         ? this.plugin.lang().raw("visuals.minutes").replace("{n}", String.valueOf(every / 60L))
         : this.plugin.lang().raw("visuals.seconds").replace("{n}", String.valueOf(every));
   }

   private List<String> lines(List<String> raw, String[] pairs) {
      List<String> out = new ArrayList<>();
      for (String l : raw) {
         out.add(this.visuals.text(l, null, pairs));
      }

      return out;
   }

   private static String color(List<String> list, String other, int i) {
      if (i < list.size()) {
         return list.get(i);
      }

      return other;
   }

   /** rank, name and amount of one place, coloured. */
   private String[] row(ConfigurationSection st, int i, Storage.Account a, String[] base) {
      int place = i + 1;
      String rc = hex(color(st.getStringList("rank-colors"), st.getString("other-rank-color", "#A898C0"), i));
      String nc = hex(color(st.getStringList("name-colors"), st.getString("other-name-color", "#FFFFFF"), i));
      boolean bold = place <= st.getInt("bold-top", 3);
      String amount = a == null ? "" : ("short".equalsIgnoreCase(st.getString("amount-format", "full")) ? Num.shortFormat(a.tokens) : Num.commas(a.tokens));
      String name = a == null ? "" : (a.name == null ? "?" : a.name);
      String[] pairs = concat(base, "{rank}", String.valueOf(place), "{name}", name, "{amount}", amount, "{rank_color}", rc, "{name_color}", nc,
         "{currency}", currency(a));
      String rank = this.visuals.text(rc + (bold ? "&l" : "") + st.getString("rank", "#{rank}"), null, pairs);
      if (a == null) {
         String empty = this.visuals.text(st.getString("empty", "&8—"), null, pairs);
         String line = this.visuals.text(rc + (bold ? "&l" : "") + "#{rank} &r" + st.getString("empty", "&8—"), null, pairs);
         return new String[]{rank, empty, "", line};
      }

      String nameText = this.visuals.text(nc + st.getString("name", "{name}"), null, pairs);
      String amountText = this.visuals.text(st.getString("amount", "&#FFC83D{amount} &#D9B8FF{currency}"), null, pairs);
      String line = this.visuals.text(st.getString("line-format", "{rank_color}&l#{rank} &r{name_color}{name}  &#FFC83D{amount} &#D9B8FF{currency}"), null, pairs);
      return new String[]{rank, nameText, amountText, line};
   }

   /** The word of the currency; the default one ("tokens", that the texts translate) when none is set. */
   private static String currency(Storage.Account a) {
      boolean one = a != null && a.tokens == 1L;
      String w = one ? dev.tmdevelopment.flaretokens.util.Currency.singular() : dev.tmdevelopment.flaretokens.util.Currency.plural();
      return w == null || w.trim().isEmpty() ? (one ? "token" : "tokens") : w;
   }

   private static String hex(String c) {
      if (c == null) {
         return "&f";
      }

      String t = c.trim();
      if (t.matches("#[0-9A-Fa-f]{6}")) {
         return "&" + t;
      }

      return t;
   }

   private static String[] concat(String[] a, String... b) {
      String[] out = new String[a.length + b.length];
      System.arraycopy(a, 0, out, 0, a.length);
      System.arraycopy(b, 0, out, a.length, b.length);
      return out;
   }

   /** Width in pixels of a legacy text in the font of the game (bold letters are one pixel wider). */
   static int width(String legacy) {
      int w = 0;
      boolean bold = false;
      for (int i = 0; i < legacy.length(); i++) {
         char ch = legacy.charAt(i);
         if (ch == '§' && i + 1 < legacy.length()) {
            char code = Character.toLowerCase(legacy.charAt(++i));
            if (code == 'l') {
               bold = true;
            } else if (code == 'r' || "0123456789abcdefx".indexOf(code) >= 0) {
               bold = false;
            }

            continue;
         }

         int cw = ch >= 32 && ch < 32 + WIDTHS.length() ? WIDTHS.charAt(ch - 32) - '0' : 7;
         w += cw + (bold && ch != ' ' ? 1 : 0);
      }

      return w;
   }

   private void drawDisplays(Drawn d, Location at, ConfigurationSection st, List<String> header, List<String> footer, List<String[]> rows, boolean columns, int groupsWanted) {
      float scale = (float) st.getDouble("scale", 1.4);
      float px = 0.025F * scale;
      String sepColor = st.getString("separator", "#B46CFF");
      boolean sep = sepColor != null && !sepColor.trim().isEmpty();
      int bg = argb(st.getString("background", "#220B3D"), st.getInt("background-opacity", 100));
      String borderColor = st.getString("border", "#D9A02A");
      int border = borderColor == null || borderColor.trim().isEmpty() ? 0 : Math.max(1, Math.min(8, st.getInt("border-size", 3)));
      boolean shadow = st.getBoolean("shadow", true);
      boolean through = st.getBoolean("see-through", false);
      String billboard = st.getString("billboard", "fixed");
      float range = (float) st.getDouble("view-range", 1.0);
      int pad = Math.max(0, st.getInt("padding", 8));
      int gap1 = Math.max(0, st.getInt("gap-name", 7));
      int gap2 = Math.max(0, st.getInt("gap-amount", 14));

      int rw = 0;
      int nw = 0;
      int aw = 0;
      int lw = 0;
      for (String[] r : rows) {
         rw = Math.max(rw, width(r[0]));
         nw = Math.max(nw, width(r[1]));
         aw = Math.max(aw, width(r[2]));
         lw = Math.max(lw, width(r[3]));
      }

      // long boards: the places in more groups side by side (1-4), each with its place, name and amount columns
      int groups = columns ? Math.max(1, Math.min(4, Math.min(groupsWanted, rows.size()))) : 1;
      int perGroup = (rows.size() + groups - 1) / groups;
      int groupW = rw + gap1 + nw + gap2 + aw;
      int groupGap = Math.max(0, st.getInt("gap-groups", 24));
      int wpx = columns ? pad + groups * groupW + (groups - 1) * groupGap + pad : lw + 2 * pad;
      for (String h : header) {
         wpx = Math.max(wpx, width(h) + 2 * pad);
      }

      for (String f : footer) {
         wpx = Math.max(wpx, width(f) + 2 * pad);
      }

      // the separator: its colour, strikethrough spaces, and a reset so the next line does not inherit it
      String sepLine = sep ? "\u00a7r" + hexCode(argb(sepColor, 100)) + "\u00a7m" + repeat(' ', Math.max(1, wpx / 4)) + "\u00a7r" : null;
      List<String> body = new ArrayList<>();
      for (String h : header) {
         body.add("\u00a7r" + h);
      }

      if (sep) {
         body.add(sepLine);
      }

      if (columns) {
         for (int i = 0; i < perGroup; i++) {
            body.add("\u00a7r ");
         }
      } else {
         for (String[] r : rows) {
            body.add("\u00a7r" + r[3]);
         }
      }

      if (sep) {
         body.add(sepLine);
      }

      for (String f : footer) {
         body.add("\u00a7r" + f);
      }

      // the box is as wide as its widest line: when the columns are wider (no separator, short header), the first line
      // gets spaces on both sides so the box covers them
      int widest = 0;
      for (String line : body) {
         widest = Math.max(widest, width(line));
      }

      if (widest < wpx && !body.isEmpty()) {
         int k = (wpx - width(body.get(0)) + 7) / 8;
         String spaces = repeat(' ', Math.max(0, k));
         body.set(0, spaces + body.get(0) + "\u00a7r" + spaces);
      }

      int lines = body.size();
      String main = String.join("\n", body);
      String shape = wpx + "|" + lines + "|" + columns + "|" + groups + "|" + rw + "|" + nw + "|" + aw + "|" + st.getValues(true).hashCode() + "|" + place(at);
      List<String> texts = new ArrayList<>();
      texts.add(main);
      List<List<String[]>> parts = new ArrayList<>();
      if (columns) {
         for (int g = 0; g < groups; g++) {
            List<String[]> part = rows.subList(Math.min(rows.size(), g * perGroup), Math.min(rows.size(), (g + 1) * perGroup));
            parts.add(part);
            texts.add(join(part, 0));
            texts.add(join(part, 1));
            texts.add(join(part, 2));
         }
      }

      if (d.alive() && shape.equals(d.shape) && d.parts.size() == texts.size() + (border > 0 ? 1 : 0)) {
         // same size: only the texts that changed
         for (int i = 0; i < texts.size(); i++) {
            if (!texts.get(i).equals(d.texts.get(i))) {
               dev.tmdevelopment.flaretokens.modern.Holo.text(d.parts.get(i), texts.get(i));
            }
         }

         d.texts = texts;
         return;
      }

      d.remove();
      d.shape = shape;
      d.texts = texts;
      d.parts.add(dev.tmdevelopment.flaretokens.modern.Holo.spawn(at, main, bg, shadow, through, "center", billboard, scale, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, range, TAG));
      if (columns) {
         float rowsY = (footer.size() + (sep ? 1 : 0)) * 10 * px;
         float z = 0.02F;
         for (int g = 0; g < groups; g++) {
            float left = -wpx / 2.0F + pad + g * (groupW + groupGap);
            // a shorter last group starts at the top like the others
            float y = rowsY + (perGroup - parts.get(g).size()) * 10 * px;
            d.parts.add(dev.tmdevelopment.flaretokens.modern.Holo.spawn(at, texts.get(1 + g * 3), 0, shadow, through, "left", billboard, scale, 1.0F, 1.0F,
               (left + rw / 2.0F) * px, y, z, range, TAG));
            d.parts.add(dev.tmdevelopment.flaretokens.modern.Holo.spawn(at, texts.get(2 + g * 3), 0, shadow, through, "left", billboard, scale, 1.0F, 1.0F,
               (left + rw + gap1 + nw / 2.0F) * px, y, z, range, TAG));
            d.parts.add(dev.tmdevelopment.flaretokens.modern.Holo.spawn(at, texts.get(3 + g * 3), 0, shadow, through, "right", billboard, scale, 1.0F, 1.0F,
               (left + groupW - aw / 2.0F) * px, y, z, range, TAG));
         }
      }

      if (border > 0) {
         // the frame: the same box in the border colour, a little bigger, just behind
         int bc = argb(borderColor, 100);
         // the same text in the frame colour (same widths: bold kept, colours dropped), so the frame fits the box
         String hx = hexCode(bc);
         String invisible = main.replaceAll("\u00a7x(\u00a7[0-9a-fA-F]){6}|\u00a7[0-9a-fA-F]", "").replace("\u00a7r", "\u00a7r" + hx).replace("\u00a7R", "\u00a7r" + hx);
         int boxW = 0;
         for (String line : body) {
            boxW = Math.max(boxW, width(line));
         }

         float hpx = lines * 10;
         float fx = (boxW + 2 + 2.0F * border) / (boxW + 2);
         float fy = (hpx + 1 + 2.0F * border) / (hpx + 1);
         d.parts.add(dev.tmdevelopment.flaretokens.modern.Holo.spawn(at, "\u00a7r" + hx + invisible, bc, false, through, "center",
            billboard, scale, fx, fy, 0.0F, -border * px, -0.02F, range, TAG));
      }
   }

   private static String join(List<String[]> rows, int col) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < rows.size(); i++) {
         if (i > 0) {
            b.append('\n');
         }

         String v = rows.get(i)[col];
         b.append(v.isEmpty() ? " " : v);
      }

      return b.toString();
   }

   private static String hexCode(int argb) {
      String h = String.format("%06x", argb & 0xFFFFFF);
      StringBuilder b = new StringBuilder("§x");
      for (char c : h.toCharArray()) {
         b.append('§').append(c);
      }

      return b.toString();
   }

   private static String repeat(char c, int n) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < n; i++) {
         b.append(c);
      }

      return b.toString();
   }

   static int argb(String hex, int opacity) {
      int a = Math.round(Math.max(0, Math.min(100, opacity)) * 2.55F);
      String h = hex == null ? "" : hex.trim().replace("&", "").replace("#", "");
      if (h.length() == 8) {
         try {
            return (int) Long.parseLong(h, 16);
         } catch (NumberFormatException ignored) {
         }
      }

      return a << 24 | Tooltips.rgb(hex, 0x220B3D);
   }

   /** Before 1.19.4: one invisible armor stand per line, no box. */
   private void drawStands(Drawn d, Location at, ConfigurationSection st, List<String> header, List<String> footer, List<String[]> rows) {
      List<String> body = new ArrayList<>(header);
      for (String[] r : rows) {
         body.add(r[3]);
      }

      body.addAll(footer);
      String shape = body.size() + "|" + place(at);
      if (d.alive() && shape.equals(d.shape)) {
         for (int i = 0; i < body.size(); i++) {
            if (!body.get(i).equals(d.texts.get(i))) {
               name(d.parts.get(i), body.get(i));
            }
         }

         d.texts = body;
         return;
      }

      d.remove();
      d.shape = shape;
      d.texts = body;
      double step = 0.27;
      for (int i = 0; i < body.size(); i++) {
         Location l = at.clone().add(0.0, (body.size() - 1 - i) * step, 0.0);
         d.parts.add(stand(l, body.get(i)));
      }
   }

   /** Invisible end of the names of our armor stands: how they are found again before 1.10 (no tags yet). */
   static final String MARK = "\u00a73\u00a73\u00a77\u00a7r";

   static void name(Entity e, String name) {
      String n = (name == null || name.isEmpty() ? " " : name) + MARK;
      if (!n.equals(e.getCustomName())) {
         e.setCustomName(n);
      }
   }

   static ArmorStand stand(Location l, String name) {
      ArmorStand a = l.getWorld().spawn(l, ArmorStand.class);
      a.setVisible(false);
      a.setGravity(false);
      a.setMarker(true);
      a.setSmall(true);
      a.setBasePlate(false);
      a.setCustomName((name == null || name.isEmpty() ? " " : name) + MARK);
      a.setCustomNameVisible(name != null && !ChatColor.stripColor(name).trim().isEmpty());
      tag(a);
      return a;
   }

   static void tag(Entity e) {
      try {
         e.setPersistent(false);
      } catch (Throwable ignored) {
      }

      try {
         e.addScoreboardTag(TAG);
      } catch (Throwable ignored) {
      }
   }

   // ---- podium

   private void podium(String id, ConfigurationSection c) {
      ConfigurationSection places = c.getConfigurationSection("places");
      if (places == null) {
         return;
      }

      Map<Integer, Location> where = new HashMap<>();
      for (String k : places.getKeys(false)) {
         try {
            int n = Integer.parseInt(k.trim());
            Location l = place(places.getString(k));
            if (n >= 1 && n <= 100 && l != null) {
               where.put(n, l);
            }
         } catch (NumberFormatException ignored) {
         }
      }

      if (where.isEmpty()) {
         return;
      }

      Location first = where.values().iterator().next();
      Sched.at(first, () -> {
         Drawn d = this.podiums.computeIfAbsent(id, k -> new Drawn());
         if (!loaded(first)) {
            return;
         }

         ConfigurationSection st = this.style("podiums", c.getString("style", "default"));
         String kind = c.getString("ranking", "balance");
         List<Storage.Account> top = this.ranking(kind);
         String[] base = new String[]{"{ranking}", this.rankingName(kind), "{board}", id};
         String statue = st.getString("statue", "auto").toLowerCase(Locale.ROOT);
         boolean mannequin = !statue.equals("armor-stand") && Need.MANNEQUIN.ok();
         boolean displays = Need.DISPLAY.ok();
         // the look changed (statue, heights, sizes, colours...): drawn again from the start, like the boards
         String shape = st.getValues(true).hashCode() + "|" + c.getValues(true).hashCode();
         if (!shape.equals(d.shape)) {
            d.remove();
            d.shape = shape;
         }

         // the title over the podium
         String title = c.getString("title.text", st.getString("title.text", ""));
         Location titleAt = place(c.getString("title.location", ""));
         if (titleAt == null && where.containsKey(1)) {
            titleAt = where.get(1).clone().add(0.0, c.getDouble("title.height", st.getDouble("title.height", 3.6)), 0.0);
         }

         String titleText = title == null || title.trim().isEmpty() ? null : this.visuals.text(title, null, base);
         Entity oldTitle = d.parts.isEmpty() ? null : d.parts.get(0);
         if (titleText == null) {
            if (oldTitle != null) {
               oldTitle.remove();
               d.parts.clear();
            }
         } else if (oldTitle == null || !oldTitle.isValid()) {
            d.parts.clear();
            float scale = (float) c.getDouble("title.scale", st.getDouble("title.scale", 1.8));
            d.parts.add(displays
               ? dev.tmdevelopment.flaretokens.modern.Holo.spawn(titleAt, titleText, 0, true, false, "center", "vertical", scale, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 1.0F, TAG)
               : stand(titleAt, titleText));
            d.texts = new ArrayList<>(Collections.singletonList(titleText));
         } else if (d.texts.isEmpty() || !titleText.equals(d.texts.get(0))) {
            if (displays) {
               dev.tmdevelopment.flaretokens.modern.Holo.text(oldTitle, titleText);
            } else {
               name(oldTitle, titleText);
            }

            d.texts = new ArrayList<>(Collections.singletonList(titleText));
         }

         for (Map.Entry<Integer, Location> e : where.entrySet()) {
            int place = e.getKey();
            Location at = e.getValue();
            if (!loaded(at)) {
               continue;
            }

            Storage.Account a = place - 1 < top.size() ? top.get(place - 1) : null;
            this.statue(d, st, place, at, a, mannequin, displays, base);
         }
      });
   }

   private void statue(Drawn d, ConfigurationSection st, int place, Location at, Storage.Account a, boolean mannequin, boolean displays, String[] base) {
      boolean hideEmpty = !"steve".equalsIgnoreCase(st.getString("empty-place", "hide"));
      String rc = hex(color(st.getStringList("rank-colors"), st.getString("other-rank-color", "#A898C0"), place - 1));
      String[] pairs = concat(base, "{rank}", String.valueOf(place), "{rank_color}", rc, "{name}", a == null ? "" : String.valueOf(a.name),
         "{amount}", a == null ? "" : Num.commas(a.tokens),
         "{currency}", currency(a));
      List<String> lines = a == null ? st.getStringList("empty-label") : st.getStringList("label.lines");
      List<String> shown = new ArrayList<>();
      for (String l : lines) {
         shown.add(this.visuals.text(l, null, pairs));
      }

      String label = String.join("\n", shown);
      String who = a == null ? "" : a.uuid + "|" + a.name;

      // the statue
      Entity s = d.statues.get(place);
      boolean wantStatue = a != null || !hideEmpty;
      if (!wantStatue) {
         if (s != null) {
            s.remove();
            d.statues.remove(place);
         }
      } else if (s == null || !s.isValid()) {
         ItemStack hand = item(color(st.getStringList("hand-items"), "", place - 1));
         Entity made = mannequin
            ? dev.tmdevelopment.flaretokens.modern.Statue.spawn(at, a == null ? null : a.uuid, a == null ? null : a.name, hand, TAG, Need.paperMannequin())
            : this.armorStatue(st, place, at, a, hand);
         d.statues.put(place, made);
      } else if (!who.equals(d.who.get(place))) {
         if (mannequin) {
            dev.tmdevelopment.flaretokens.modern.Statue.profile(s, a == null ? null : a.uuid, a == null ? null : a.name, Need.paperMannequin());
         } else if (s instanceof ArmorStand) {
            ((ArmorStand) s).setHelmet(head(a));
         }
      }

      d.who.put(place, who);

      // the label above
      Entity l = d.labels.get(place);
      if (label.trim().isEmpty()) {
         if (l != null) {
            l.remove();
            d.labels.remove(place);
         }

         return;
      }

      Location la = at.clone().add(0.0, st.getDouble("label.height", 2.1), 0.0);
      if (l == null || !l.isValid()) {
         if (displays) {
            int bg = argb(st.getString("label.background", "#220B3D"), st.getInt("label.background-opacity", 70));
            l = dev.tmdevelopment.flaretokens.modern.Holo.spawn(la, label, bg, st.getBoolean("label.shadow", true), false, "center", "vertical",
               (float) st.getDouble("label.scale", 1.15), 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 1.0F, TAG);
         } else {
            l = this.oldLabel(d, place, la, shown);
         }

         d.labels.put(place, l);
      } else if (displays) {
         dev.tmdevelopment.flaretokens.modern.Holo.text(l, label);
      } else {
         this.oldLabel(d, place, la, shown);
      }
   }

   /** Before 1.19.4: one armor stand per line of the label, the first line on top. Returns the top one. */
   private Entity oldLabel(Drawn d, int place, Location la, List<String> shown) {
      List<Entity> now = d.lines.get(place);
      boolean ok = now != null && now.size() == shown.size();
      if (ok) {
         for (Entity e : now) {
            ok &= e.isValid();
         }
      }

      if (!ok) {
         if (now != null) {
            for (Entity e : now) {
               e.remove();
            }
         }

         now = new ArrayList<>();
         for (int i = 0; i < shown.size(); i++) {
            now.add(stand(la.clone().add(0.0, (shown.size() - 1 - i) * 0.27, 0.0), shown.get(i)));
         }

         d.lines.put(place, now);
      } else {
         for (int i = 0; i < shown.size(); i++) {
            name(now.get(i), shown.get(i));
         }
      }

      return now.isEmpty() ? stand(la, " ") : now.get(0);
   }

   private static ItemStack item(String material) {
      if (material == null || material.trim().isEmpty()) {
         return null;
      }

      Material m = Material.matchMaterial(material.trim());
      return m == null ? null : new ItemStack(m);
   }

   /** Before 1.21.9: an armor stand with the head of the player and leather armour in the colour of the place. */
   private Entity armorStatue(ConfigurationSection st, int place, Location at, Storage.Account a, ItemStack hand) {
      ArmorStand s = at.getWorld().spawn(at, ArmorStand.class);
      s.setGravity(false);
      s.setBasePlate(false);
      s.setArms(true);
      try {
         s.setInvulnerable(true);
         s.setRotation(at.getYaw(), 0.0F);
      } catch (Throwable ignored) {
      }

      tag(s);
      s.setHelmet(head(a));
      s.setCustomName(MARK);
      s.setCustomNameVisible(false);
      String c = color(st.getStringList("armor-stand.armor-colors"), "", place - 1);
      if (c != null && !c.trim().isEmpty()) {
         int rgb = Tooltips.rgb(c, 0xFFC83D);
         s.setChestplate(leather("LEATHER_CHESTPLATE", rgb));
         s.setLeggings(leather("LEATHER_LEGGINGS", rgb));
         s.setBoots(leather("LEATHER_BOOTS", rgb));
      }

      if (hand != null) {
         s.setItemInHand(hand);
      }

      return s;
   }

   private static ItemStack leather(String material, int rgb) {
      ItemStack i = new ItemStack(Material.valueOf(material));
      org.bukkit.inventory.meta.ItemMeta m = i.getItemMeta();
      if (m instanceof org.bukkit.inventory.meta.LeatherArmorMeta) {
         ((org.bukkit.inventory.meta.LeatherArmorMeta) m).setColor(org.bukkit.Color.fromRGB(rgb));
         i.setItemMeta(m);
      }

      return i;
   }

   @SuppressWarnings("deprecation")
   private static ItemStack head(Storage.Account a) {
      Material m = Material.matchMaterial("PLAYER_HEAD");
      ItemStack i = m != null ? new ItemStack(m) : new ItemStack(Material.valueOf("SKULL_ITEM"), 1, (short) 3);
      if (a != null && i.getItemMeta() instanceof org.bukkit.inventory.meta.SkullMeta) {
         org.bukkit.inventory.meta.SkullMeta sm = (org.bukkit.inventory.meta.SkullMeta) i.getItemMeta();
         try {
            sm.setOwningPlayer(Bukkit.getOfflinePlayer(a.uuid));
         } catch (Throwable e) {
            sm.setOwner(a.name);
         }

         i.setItemMeta(sm);
      }

      return i;
   }

   /** Entities of ours left in a chunk by a server that cannot make them unsaved (before 1.13): removed when it loads. */
   void clean(org.bukkit.Chunk chunk) {
      for (Entity e : chunk.getEntities()) {
         boolean mine = e instanceof ArmorStand && e.getCustomName() != null && e.getCustomName().endsWith(MARK);
         try {
            mine |= e.getScoreboardTags().contains(TAG);
         } catch (Throwable ignored) {
            // before 1.10: the mark in the name is enough
         }

         if (mine && !this.ours(e)) {
            e.remove();
         }
      }
   }

   private boolean ours(Entity e) {
      for (Drawn d : this.boards.values()) {
         if (d.parts.contains(e)) {
            return true;
         }
      }

      for (Drawn d : this.podiums.values()) {
         if (d.parts.contains(e) || d.statues.containsValue(e) || d.labels.containsValue(e)) {
            return true;
         }

         for (List<Entity> l : d.lines.values()) {
            if (l.contains(e)) {
               return true;
            }
         }
      }

      return false;
   }

   /** For the settings: ids of the boards and podiums. */
   public List<String> ids(String kind) {
      ConfigurationSection s = this.visuals.config().getConfigurationSection(kind + ".boards");
      return s == null ? new ArrayList<String>() : new ArrayList<>(s.getKeys(false));
   }

   static UUID none() {
      return null;
   }
}
