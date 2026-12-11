package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * Tooltip styles (1.21.2+): the box drawn around the name and lore of an item. Each style of visuals.yml becomes two
 * pictures (background and frame) that the plugin draws from the colours written there, into
 * plugins/FlareTokens/resourcepack/ and a ready zip next to it. The pictures must reach the players inside a resource
 * pack (yours, or the menu skins pack): without them the client draws the normal tooltip, nothing breaks.
 */
public final class Tooltips {
   static final String NAMESPACE = "flaretokens";
   private static volatile java.util.Set<String> known = java.util.Collections.emptySet();
   private final FlareTokens plugin;
   private final Visuals visuals;

   Tooltips(FlareTokens plugin, Visuals visuals) {
      this.plugin = plugin;
      this.visuals = visuals;
   }

   void load() {
      always = "always".equalsIgnoreCase(this.visuals.config().getString("tooltips.players-have-pack", "auto"));
      ConfigurationSection s = this.visuals.config().getConfigurationSection("tooltips.styles");
      java.util.Set<String> names = new java.util.HashSet<>();
      if (s != null && this.visuals.config().getBoolean("tooltips.enabled", false)) {
         for (String k : s.getKeys(false)) {
            names.add(k.toLowerCase(Locale.ROOT));
         }
      }

      known = names;
   }

   /** The player an item is being made for (menus, cheques): the style goes on only when he has the pack. */
   private static final ThreadLocal<org.bukkit.entity.Player> VIEWER = new ThreadLocal<>();
   /** Players whose client loaded the resource pack of the server. */
   private static final java.util.Set<java.util.UUID> PACK = java.util.concurrent.ConcurrentHashMap.newKeySet();
   static volatile boolean always;

   /** Sets the player items are made for; returns the one before (put it back when done). */
   public static org.bukkit.entity.Player viewer(org.bukkit.entity.Player p) {
      org.bukkit.entity.Player before = VIEWER.get();
      if (p == null) {
         VIEWER.remove();
      } else {
         VIEWER.set(p);
      }

      return before;
   }

   /** The style is shown to this player: tooltip styles on, and his client has the pictures (the pack of the server). */
   public static boolean shownTo(org.bukkit.entity.Player p) {
      return p != null && !known.isEmpty() && (always || PACK.contains(p.getUniqueId()));
   }

   static void packLoaded(org.bukkit.entity.Player p, boolean loaded) {
      if (loaded) {
         PACK.add(p.getUniqueId());
      } else {
         PACK.remove(p.getUniqueId());
      }
   }

   /**
    * Marks the item with its style. The style itself goes on only for a player with the pictures: without them the
    * client draws a "missing texture" box, so everyone else sees the normal tooltip. {@link #adapt} changes the items
    * of a player when his pack loads or the item reaches him.
    */
   public static void apply(ItemMeta meta, String style) {
      if (meta == null || style == null || !Need.TOOLTIP.ok()) {
         return;
      }

      String s = style.trim().toLowerCase(Locale.ROOT);
      if (s.isEmpty() || s.equals("none") || s.equals("false")) {
         return;
      }

      dev.tmdevelopment.flaretokens.util.ItemTags.set(meta, "tip", s);
      set(meta, shownTo(VIEWER.get()) ? s : null);
   }

   private static NamespacedKey key(String s) {
      if (s == null) {
         return null;
      }

      if (s.indexOf(':') > 0) {
         // a style of another pack: the admin made sure the pack has it
         return NamespacedKey.fromString(s);
      }

      return known.contains(s) ? new NamespacedKey(NAMESPACE, s) : null;
   }

   private static boolean set(ItemMeta meta, String style) {
      try {
         NamespacedKey want = key(style);
         Object now = ItemMeta.class.getMethod("getTooltipStyle").invoke(meta);
         if (now == null ? want == null : now.equals(want)) {
            return false;
         }

         ItemMeta.class.getMethod("setTooltipStyle", NamespacedKey.class).invoke(meta, want);
         return true;
      } catch (Throwable ignored) {
         return false;
      }
   }

   /** Puts on or takes off the styles of the items of an inventory, for the player who sees it. */
   public static void adapt(org.bukkit.entity.Player p, org.bukkit.inventory.Inventory inv) {
      if (inv == null || !Need.TOOLTIP.ok()) {
         return;
      }

      boolean show = shownTo(p);
      org.bukkit.inventory.ItemStack[] items = inv.getContents();
      for (int i = 0; i < items.length; i++) {
         org.bukkit.inventory.ItemStack it = items[i];
         if (it == null || !it.hasItemMeta()) {
            continue;
         }

         ItemMeta meta = it.getItemMeta();
         String style = dev.tmdevelopment.flaretokens.util.ItemTags.get(meta, "tip");
         if (style != null && set(meta, show ? style : null)) {
            it.setItemMeta(meta);
            inv.setItem(i, it);
         }
      }
   }

   /** The pictures of every style, as files of the pack (path → bytes). */
   Map<String, byte[]> files() {
      Map<String, byte[]> out = new LinkedHashMap<>();
      ConfigurationSection s = this.visuals.config().getConfigurationSection("tooltips.styles");
      if (s == null) {
         return out;
      }

      for (String name : s.getKeys(false)) {
         ConfigurationSection c = s.getConfigurationSection(name);
         if (c == null) {
            continue;
         }

         String n = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
         String base = "assets/" + NAMESPACE + "/textures/gui/sprites/tooltip/" + n;
         try {
            out.put(base + "_background.png", png(background(c)));
            // stretched, not repeated: a long lore keeps one smooth gradient
            out.put(base + "_background.png.mcmeta", scaling(9, true));
            out.put(base + "_frame.png", png(frame(c)));
            out.put(base + "_frame.png.mcmeta", scaling(10, true));
         } catch (IOException e) {
            this.plugin.getLogger().warning("Could not draw the tooltip style " + name + ": " + e.getMessage());
         }
      }

      return out;
   }

   private static byte[] scaling(int border, boolean stretchInner) {
      return ("{\n  \"gui\": {\n    \"scaling\": {\n      \"type\": \"nine_slice\",\n      \"width\": 100,\n      \"height\": 100,\n      \"border\": "
         + border + (stretchInner ? ",\n      \"stretch_inner\": true" : "") + "\n    }\n  }\n}\n").getBytes(StandardCharsets.UTF_8);
   }

   /** Background: inside the 8 pixel margin the vanilla tooltip leaves, a top → bottom gradient. */
   private static BufferedImage background(ConfigurationSection c) {
      int top = rgb(c.getString("background-top", "#2A0C45"), 0x2A0C45);
      int bottom = rgb(c.getString("background-bottom", "#160528"), 0x160528);
      int alpha = alpha(c.getInt("opacity", 96));
      BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
      for (int y = 8; y < 92; y++) {
         int col = mix(top, bottom, (y - 8) / 83.0);
         for (int x = 8; x < 92; x++) {
            img.setRGB(x, y, alpha << 24 | col);
         }
      }

      return img;
   }

   /** Frame: a line (gradient top → bottom), an inner thin line, and the four corner dots. */
   private static BufferedImage frame(ConfigurationSection c) {
      int top = rgb(c.getString("border-top", "#FFD75A"), 0xFFD75A);
      int bottom = rgb(c.getString("border-bottom", "#E3B039"), 0xE3B039);
      String innerRaw = c.getString("inner-line", "#9F475C");
      String cornersRaw = c.getString("corners", "#FFEC96");
      int innerAlpha = alpha(c.getInt("inner-opacity", 67));
      int width = Math.max(1, Math.min(3, c.getInt("border-width", 1)));
      BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
      for (int w = 0; w < width; w++) {
         int a = 9 - (width - 1) + w;
         int b = 99 - a;
         for (int y = a; y <= b; y++) {
            int col = 0xFF000000 | mix(top, bottom, (y - a) / (double) (b - a));
            img.setRGB(a, y, col);
            img.setRGB(b, y, col);
            if (y == a || y == b) {
               for (int x = a; x <= b; x++) {
                  img.setRGB(x, y, col);
               }
            }
         }
      }

      if (innerRaw != null && !innerRaw.trim().isEmpty()) {
         int inner = innerAlpha << 24 | rgb(innerRaw, 0x9F475C);
         for (int i = 10; i <= 89; i++) {
            img.setRGB(10, i, inner);
            img.setRGB(89, i, inner);
            img.setRGB(i, 10, inner);
            img.setRGB(i, 89, inner);
         }
      }

      if (cornersRaw != null && !cornersRaw.trim().isEmpty()) {
         int corner = 0xFF000000 | rgb(cornersRaw, 0xFFEC96);
         int a = 9 - (width - 1) - 1;
         int b = 99 - a - 1;
         for (int dx = 0; dx < 2; dx++) {
            for (int dy = 0; dy < 2; dy++) {
               img.setRGB(a + dx, a + dy, corner);
               img.setRGB(b + dx, a + dy, corner);
               img.setRGB(a + dx, b + dy, corner);
               img.setRGB(b + dx, b + dy, corner);
            }
         }
      }

      return img;
   }

   static int rgb(String hex, int def) {
      if (hex == null) {
         return def;
      }

      String h = hex.trim().replace("&", "").replace("#", "");
      if (h.length() == 8) {
         h = h.substring(2);
      }

      try {
         return h.length() == 6 ? Integer.parseInt(h, 16) : def;
      } catch (NumberFormatException e) {
         return def;
      }
   }

   private static int alpha(int percent) {
      return Math.max(0, Math.min(255, Math.round(Math.max(0, Math.min(100, percent)) * 2.55F)));
   }

   private static int mix(int a, int b, double t) {
      t = Math.max(0.0, Math.min(1.0, t));
      int r = (int) Math.round((a >> 16 & 255) * (1 - t) + (b >> 16 & 255) * t);
      int g = (int) Math.round((a >> 8 & 255) * (1 - t) + (b >> 8 & 255) * t);
      int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
      return r << 16 | g << 8 | bl;
   }

   private static byte[] png(BufferedImage img) throws IOException {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      ImageIO.write(img, "png", out);
      return out.toByteArray();
   }

   /** Writes plugins/FlareTokens/resourcepack/ (the files, to copy into a pack) and FlareTokens-pack.zip (ready). */
   static File write(FlareTokens plugin, Map<String, byte[]> files) {
      File dir = new File(plugin.getDataFolder(), "resourcepack");
      File zip = new File(plugin.getDataFolder(), "FlareTokens-pack.zip");
      try {
         deleteTree(dir);
         Map<String, byte[]> all = new LinkedHashMap<>();
         // 1.21.2 is format 42; 1.21.9 reads min_format / max_format
         all.put("pack.mcmeta", ("{\n  \"pack\": {\n    \"description\": \"FlareTokens: tooltip styles and toast header\",\n    \"pack_format\": 42,\n"
            + "    \"supported_formats\": [42, 999],\n    \"min_format\": 42,\n    \"max_format\": 999\n  }\n}\n").getBytes(StandardCharsets.UTF_8));
         all.put("README.txt", ("These files are made by FlareTokens from visuals.yml (tooltip styles, toast header).\n\n"
            + "Easiest: send FlareTokens-pack.zip as the pack of the server (server.properties resource-pack=<link to the zip>,\n"
            + "resource-pack-sha1=<the SHA-1 that /tokens pack shows>).\n\n"
            + "Into a pack you already send:\n"
            + "- copy assets/flaretokens/ as it is (the pictures of the tooltip styles);\n"
            + "- if you set a toast header: do NOT copy assets/minecraft/lang/*.json over the files of your pack; open them and\n"
            + "  add the line \"advancements.toast....\" to the files your pack already has (same file names).\n\n"
            + "These files are written again at every /tokens reload: change visuals.yml, not these files.\n").getBytes(StandardCharsets.UTF_8));
         all.putAll(files);
         for (Map.Entry<String, byte[]> e : all.entrySet()) {
            File f = new File(dir, e.getKey());
            f.getParentFile().mkdirs();
            try (OutputStream o = new FileOutputStream(f)) {
               o.write(e.getValue());
            }
         }

         try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(zip))) {
            for (Map.Entry<String, byte[]> e : all.entrySet()) {
               ZipEntry en = new ZipEntry(e.getKey());
               en.setTime(0L);
               z.putNextEntry(en);
               z.write(e.getValue());
               z.closeEntry();
            }
         }
      } catch (IOException e) {
         plugin.getLogger().warning("Could not write the resource pack files: " + e.getMessage());
      }

      return zip;
   }

   private static void deleteTree(File f) {
      File[] in = f.listFiles();
      if (in != null) {
         for (File c : in) {
            deleteTree(c);
         }
      }

      if (f.exists()) {
         f.delete();
      }
   }
}
