package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import org.bukkit.entity.Player;

/**
 * Settings -> Admin log: what the admins did, newest first (tokens given, taken, set, codes, imports, editor, settings).
 * Filter: all / tokens / settings and editor / one admin. 28 per page.
 */
public final class AdminLogMenu extends Gui {
   private static final int[] GRID = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
   private static final String[] FILTERS = {"all", "tokens", "settings", "codes"};
   private final List<Storage.AdminEntry> all;
   private int page;
   private int filter;
   private String admin;

   private AdminLogMenu(FlareTokens plugin, Player viewer, List<Storage.AdminEntry> all) {
      super(plugin, viewer);
      this.all = all;
   }

   /** Reads the log off the main thread, then opens. */
   public static void open(FlareTokens plugin, Player viewer) {
      plugin.tokens().adminLog(0, 500).thenAccept(list -> Sched.run(viewer, () -> {
         if (viewer.isOnline()) {
            new AdminLogMenu(plugin, viewer, list).openLater();
         }
      }));
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.adminlog.title");
   }

   @Override
   protected int rows() {
      return 6;
   }

   private static String group(String action) {
      switch (action) {
         case "give":
         case "remove":
         case "set":
         case "give-all":
         case "remove-all":
         case "undo":
         case "import":
         case "migrate":
            return "tokens";
         case "code-create":
         case "code-delete":
            return "codes";
         default:
            return "settings";
      }
   }

   private List<Storage.AdminEntry> shown() {
      List<Storage.AdminEntry> out = new ArrayList<>();
      for (Storage.AdminEntry e : this.all) {
         if ((this.filter == 0 || group(e.action).equals(FILTERS[this.filter])) && (this.admin == null || this.admin.equalsIgnoreCase(e.admin))) {
            out.add(e);
         }
      }
      return out;
   }

   private static String material(String action) {
      switch (action) {
         case "give":
            return "LIME_DYE";
         case "give-all":
            return "EMERALD";
         case "remove":
            return "RED_DYE";
         case "remove-all":
            return "REDSTONE";
         case "set":
            return "YELLOW_DYE";
         case "undo":
            return "CLOCK";
         case "code-create":
         case "code-delete":
            return "NAME_TAG";
         case "import":
         case "migrate":
            return "CHEST";
         case "web-apply":
         case "web-undo":
            return "WRITABLE_BOOK";
         default:
            return "COMPARATOR";
      }
   }

   @Override
   protected void build() {
      List<Storage.AdminEntry> list = this.shown();
      SimpleDateFormat df = new SimpleDateFormat("dd MMM HH:mm", Locale.forLanguageTag(this.plugin.lang().fileName().replace(".yml", "").replace('_', '-')));
      boolean many = this.plugin.tokens().shared();
      if (list.isEmpty()) {
         this.set(22, this.button("BOOK", "gui.adminlog.empty", new String[0]));
      }

      int from = this.page * GRID.length;
      for (int i = 0; i < GRID.length && from + i < list.size(); i++) {
         Storage.AdminEntry e = list.get(from + i);
         String what = this.lang().raw("gui.adminlog.act." + e.action);
         if (what.startsWith("gui.adminlog.act.")) {
            what = e.action;
         }
         String amount = e.amount == 0L ? "-" : Num.commas(e.amount);
         this.set(GRID[i], this.button(material(e.action), "gui.adminlog.entry", new String[]{
            "{admin}", e.admin, "{action}", what, "{target}", e.target.isEmpty() ? "-" : e.target, "{amount}", amount,
            "{detail}", e.detail.isEmpty() ? "-" : e.detail, "{time}", df.format(new Date(e.time)), "{server}", many && !e.server.isEmpty() ? e.server : "-"
         }), ev -> {
            // click: only this admin (again: everyone)
            this.admin = this.admin == null ? e.admin : null;
            this.page = 0;
            this.refresh();
         });
      }

      LinkedHashSet<String> admins = new LinkedHashSet<>();
      for (Storage.AdminEntry e : this.all) {
         admins.add(e.admin);
      }
      this.set(4, this.button("HOPPER", "gui.adminlog.filter", new String[]{
         "{filter}", this.lang().raw("gui.adminlog.filters." + FILTERS[this.filter]),
         "{admin}", this.admin == null ? this.lang().raw("gui.adminlog.everyone") : this.admin,
         "{count}", String.valueOf(list.size()), "{admins}", String.valueOf(admins.size())
      }), ev -> {
         if (ev.isRightClick()) {
            this.admin = null;
         } else {
            this.filter = (this.filter + 1) % FILTERS.length;
         }
         this.page = 0;
         this.refresh();
      });
      if (this.page > 0) {
         this.set(45, this.button("ARROW", "gui.common.previous", new String[0]), ev -> {
            this.page--;
            this.refresh();
         });
      }
      if ((this.page + 1) * GRID.length < list.size()) {
         this.set(53, this.button("ARROW", "gui.common.next", new String[0]), ev -> {
            this.page++;
            this.refresh();
         });
      }
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), ev -> new SettingsMenu(this.plugin, this.viewer).openLater());
      this.fill();
   }
}
