package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Settings → Resource pack → Drawn menus: every menu with its drawing or none.
 * Click: the web editor opens on that menu. Right click: the previous versions. Shift + click: the drawing of another menu.
 */
public final class DrawnMenusMenu extends Gui {
   private static final int[] GRID = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34};
   private final Mode mode;
   private final MenuDef target;
   private int page;

   enum Mode {
      LIST,
      VERSIONS,
      COPY_FROM
   }

   public DrawnMenusMenu(FlareTokens plugin, Player viewer) {
      this(plugin, viewer, Mode.LIST, null);
   }

   private DrawnMenusMenu(FlareTokens plugin, Player viewer, Mode mode, MenuDef target) {
      super(plugin, viewer);
      this.mode = mode;
      this.target = target;
   }

   @Override
   protected String title() {
      switch (this.mode) {
         case VERSIONS:
            return this.lang().raw("gui.drawn.versions-title").replace("{menu}", this.target.id);
         case COPY_FROM:
            return this.lang().raw("gui.drawn.copy-title").replace("{menu}", this.target.id);
         default:
            return this.lang().raw("gui.drawn.title");
      }
   }

   @Override
   protected int rows() {
      return 6;
   }

   private List<MenuDef> all() {
      List<MenuDef> out = new ArrayList<>();
      for (String id : MenuManager.BUILTIN) {
         MenuDef d = this.plugin.menus().builtin(id);
         if (d != null && !d.id.equals("confirm")) {
            out.add(d);
         }
      }

      out.addAll(this.plugin.menus().shops());
      return out;
   }

   @Override
   protected void build() {
      if (this.mode == Mode.VERSIONS) {
         this.versions();
      } else {
         this.menus();
      }

      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> {
         if (this.mode == Mode.LIST) {
            new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.PACK).openLater();
         } else {
            new DrawnMenusMenu(this.plugin, this.viewer).openLater();
         }
      });
      if (this.mode == Mode.LIST) {
         this.set(4, this.button("KNOWLEDGE_BOOK", "gui.drawn.help", new String[0]));
      }

      this.fill();
   }

   private void menus() {
      List<MenuDef> list = this.all();
      if (this.mode == Mode.COPY_FROM) {
         list.removeIf(d -> d.skinGlyph == null || d == this.target);
         if (list.isEmpty()) {
            this.set(22, this.button("BARRIER", "gui.drawn.copy-none", new String[0]));
            return;
         }
      }

      int from = this.page * GRID.length;
      for (int i = 0; i < GRID.length && from + i < list.size(); i++) {
         MenuDef d = list.get(from + i);
         boolean drawn = d.skinGlyph != null;
         boolean newer = drawn && d.skinFormat > SkinGate.format() && SkinGate.active();
         String state = this.lang().raw(newer ? "gui.drawn.state-newer" : (drawn ? "gui.drawn.state-drawn" : "gui.drawn.state-plain"));
         String key = this.mode == Mode.COPY_FROM ? "gui.drawn.source" : "gui.drawn.menu";
         this.set(GRID[i], this.button(drawn ? "PAINTING" : "ITEM_FRAME", key, new String[]{
            "{menu}", d.id, "{title}", d.title, "{state}", state, "{rows}", String.valueOf(Math.max(1, d.size / 9))
         }), e -> {
            if (this.mode == Mode.COPY_FROM) {
               this.copyFrom(d);
            } else if (e.isShiftClick()) {
               new DrawnMenusMenu(this.plugin, this.viewer, Mode.COPY_FROM, d).openLater();
            } else if (e.isRightClick()) {
               new DrawnMenusMenu(this.plugin, this.viewer, Mode.VERSIONS, d).openLater();
            } else {
               this.editOnline(d);
            }
         });
      }

      this.pages(list.size());
   }

   private void pages(int size) {
      if (this.page > 0) {
         this.set(45, this.button("ARROW", "gui.common.previous", new String[0]), e -> {
            this.page--;
            this.refresh();
         });
      }

      if ((this.page + 1) * GRID.length < size) {
         this.set(53, this.button("ARROW", "gui.common.next", new String[0]), e -> {
            this.page++;
            this.refresh();
         });
      }
   }

   /** The web editor, opened on this menu (the link comes in the chat). */
   private void editOnline(MenuDef d) {
      this.viewer.closeInventory();
      Bukkit.dispatchCommand(this.viewer, "tokens web " + d.id);
   }

   // ---- previous versions: the copies kept before every change from the web editor (backups/menus-web-<date>/)

   private String rel(MenuDef d) {
      return (d.builtin ? "menus/" : "shops/") + d.file.getName();
   }

   private List<File> versionsOf(MenuDef d) {
      List<File> out = new ArrayList<>();
      File[] dirs = new File(this.plugin.getDataFolder(), "backups").listFiles(f -> f.isDirectory() && f.getName().startsWith("menus-"));
      if (dirs != null) {
         Arrays.sort(dirs, (a, b) -> b.getName().compareTo(a.getName()));
         String rel = this.rel(d);
         for (File dir : dirs) {
            File f = new File(dir, rel);
            if (f.isFile()) {
               out.add(f);
            }
         }
      }

      return out;
   }

   private void versions() {
      List<File> list = this.versionsOf(this.target);
      if (list.isEmpty()) {
         this.set(22, this.button("BARRIER", "gui.drawn.versions-none", new String[0]));
         return;
      }

      int from = this.page * GRID.length;
      for (int i = 0; i < GRID.length && from + i < list.size(); i++) {
         File f = list.get(from + i);
         String when = new SimpleDateFormat("dd/MM/yyyy HH:mm").format(new Date(f.lastModified()));
         String folder = f.getParentFile().getParentFile().getName().replace("menus-web-", "");
         boolean drawn = false;
         try {
            drawn = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).matches("(?s).*\\n\\s*glyph:\\s*\\S.*");
         } catch (IOException ignored) {
         }

         this.set(GRID[i], this.button(drawn ? "PAINTING" : "PAPER", "gui.drawn.version", new String[]{
            "{when}", when, "{name}", folder, "{state}", this.lang().raw(drawn ? "gui.drawn.state-drawn" : "gui.drawn.state-plain")
         }), e -> this.restore(f));
      }

      this.pages(list.size());
   }

   /** Puts an old version back; the one now goes in a new copy first, so this can be undone too. */
   private void restore(File version) {
      try {
         File now = this.target.file;
         File keep = new File(this.plugin.getDataFolder(), "backups/menus-restore-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + "/" + this.rel(this.target));
         keep.getParentFile().mkdirs();
         if (now.isFile()) {
            Files.copy(now.toPath(), keep.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         }

         Files.copy(version.toPath(), now.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         this.plugin.menus().closeAll();
         this.plugin.menus().load();
         this.lang().send(this.viewer, "drawn.restored", "{menu}", this.target.id);
      } catch (IOException ex) {
         this.lang().send(this.viewer, "drawn.failed", "{error}", String.valueOf(ex.getMessage()));
      }

      new DrawnMenusMenu(this.plugin, this.viewer).openLater();
   }

   // ---- the drawing of another menu

   /** Copies the skin block of a menu into the target (a copy of the target first), then opens the editor to fit it. */
   private void copyFrom(MenuDef source) {
      try {
         String src = new String(Files.readAllBytes(source.file.toPath()), StandardCharsets.UTF_8);
         String block = topBlock(src, "skin");
         if (block == null) {
            this.lang().send(this.viewer, "drawn.failed", "{error}", this.lang().reason("@no-skin|" + source.id));
            return;
         }

         // the copy gets no picture character of its own yet: the editor gives it one when it is saved
         block = block.replaceAll("(?m)^(\\s+glyph:).*$", "$1 \"\"");
         File now = this.target.file;
         String dst = new String(Files.readAllBytes(now.toPath()), StandardCharsets.UTF_8);
         File keep = new File(this.plugin.getDataFolder(), "backups/menus-copy-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + "/" + this.rel(this.target));
         keep.getParentFile().mkdirs();
         Files.copy(now.toPath(), keep.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
         String old = topBlock(dst, "skin");
         String out = old == null ? dst.replaceAll("\\s*$", "") + "\n" + block : dst.replace(old, block);
         Files.write(now.toPath(), out.getBytes(StandardCharsets.UTF_8));
         this.plugin.menus().closeAll();
         this.plugin.menus().load();
         this.lang().send(this.viewer, "drawn.copied", "{from}", source.id, "{menu}", this.target.id);
         this.viewer.closeInventory();
         Bukkit.dispatchCommand(this.viewer, "tokens web " + this.target.id);
      } catch (IOException ex) {
         this.lang().send(this.viewer, "drawn.failed", "{error}", String.valueOf(ex.getMessage()));
      }
   }

   /** The text of a top-level key with everything indented under it (with the trailing new line), or null. */
   static String topBlock(String text, String key) {
      String[] lines = text.split("\n", -1);
      StringBuilder b = null;
      for (String line : lines) {
         if (b == null) {
            if (line.startsWith(key + ":")) {
               b = new StringBuilder(line).append('\n');
            }
         } else if (line.isEmpty() || line.startsWith(" ") || line.startsWith("\t") || line.startsWith("#") && false) {
            b.append(line).append('\n');
         } else {
            break;
         }
      }

      if (b == null) {
         return null;
      }

      String s = b.toString();
      while (s.endsWith("\n\n")) {
         s = s.substring(0, s.length() - 1);
      }

      return s;
   }
}
