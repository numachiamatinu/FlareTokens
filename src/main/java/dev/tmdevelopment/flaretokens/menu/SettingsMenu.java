package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.install.CoreInstaller;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.config.ConfigWriter;
import dev.tmdevelopment.flaretokens.feature.Sales;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

public final class SettingsMenu extends Gui {
   /**
    * The settings are a home with eight sections instead of pages to scroll: every section says on its icon what is
    * inside, and every section has the same bottom row (reload, back, close). Items sit side by side, rows one under the other.
    */
   public enum Section {
      HOME(null, null),
      ECONOMY("economy", "GOLD_INGOT"),
      PAYMENTS("payments", "EMERALD"),
      SHOPS("shops", "CHEST"),
      REWARDS("rewards", "EXPERIENCE_BOTTLE"),
      EVENTS("events", "FIREWORK_ROCKET"),
      PLAYERS("players", "PLAYER_HEAD"),
      VISUALS("visuals", "ITEM_FRAME"),
      LOOK("look", "NAME_TAG"),
      SOUNDS("sounds", "NOTE_BLOCK"),
      PACK("pack", "PAINTING"),
      SYSTEM("system", "COMPARATOR");

      final String key;
      final String icon;

      Section(String key, String icon) {
         this.key = key;
         this.icon = icon;
      }
   }

   /** Where n items go on a row (columns): side by side and centred; an even row leaves the middle column free so it stays straight. */
   private static final int[][] SPREAD = new int[][]{{}, {4}, {3, 5}, {3, 4, 5}, {2, 3, 5, 6}, {2, 3, 4, 5, 6}, {1, 2, 3, 5, 6, 7}, {1, 2, 3, 4, 5, 6, 7}};
   private final Section section;
   private static final java.util.Map<java.util.UUID, Long> CONFIRM = new java.util.concurrent.ConcurrentHashMap<>();

   public SettingsMenu(FlareTokens plugin, Player viewer) {
      this(plugin, viewer, Section.HOME);
   }

   public SettingsMenu(FlareTokens plugin, Player viewer, Section section) {
      super(plugin, viewer);
      this.section = section == null ? Section.HOME : section;
   }

   private static int at(int row, int count, int index) {
      // an empty row under the info star, then the two rows of the section one under the other
      return (row <= 1 ? 2 : 3) * 9 + SPREAD[Math.min(count, 7)][index];
   }

   @Override
   protected String title() {
      String raw = this.lang().raw("gui.settings.title");
      if (this.section == Section.HOME) {
         // the home has no page number: only the word
         return raw.replaceAll("\\s*(&#[0-9A-Fa-f]{6})?\\(\\{page\\}/\\{pages\\}\\)", "");
      }

      // "Settings (Economy)", the section in the grey brackets
      return raw.replace("{page}/{pages}", this.label("gui.settings.sections." + this.section.key));
   }

   private String label(String guiPath) {
      return this.lang().raw(guiPath + ".name").replaceAll("\\{color!?\\}", "").replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "");
   }

   @Override
   protected int rows() {
      return 6;
   }

   private String onOff(boolean v) {
      return this.lang().raw(v ? "gui.common.on" : "gui.common.off");
   }

   @Override
   protected void build() {
      String hookOn = this.lang().raw("gui.settings.info-hook-on"), hookOff = this.lang().raw("gui.settings.info-hook-off");
      StringBuilder hooks = new StringBuilder();
      String[][] hookList = {
         {"PlaceholderAPI", String.valueOf(dev.tmdevelopment.flaretokens.util.Placeholders.papi())},
         {"Vault", String.valueOf(dev.tmdevelopment.flaretokens.hook.VaultHook.available())},
         {"LuckPerms", String.valueOf(dev.tmdevelopment.flaretokens.hook.LuckPermsHook.installed())},
         {"FlareCore", String.valueOf(Bukkit.getPluginManager().isPluginEnabled("FlareCore"))}
      };
      for (String[] h : hookList) {
         hooks.append(hooks.length() > 0 ? " " : "").append((Boolean.parseBoolean(h[1]) ? hookOn : hookOff).replace("{hook}", h[0]));
      }

      dev.tmdevelopment.flaretokens.feature.UpdateChecker u = this.plugin.updates();
      String update;
      if (u == null || !u.enabled()) {
         update = this.lang().raw("gui.settings.info-update-off");
      } else if (u.latest() == null) {
         update = this.lang().raw("gui.settings.info-update-unknown");
      } else if (u.latest().equals(u.current())) {
         update = this.lang().raw("gui.settings.info-update-latest");
      } else {
         update = this.lang().raw("gui.settings.info-update-new").replace("{latest}", u.latest());
      }

      String storage = this.plugin.tokens().storage().type() + (this.plugin.tokens().shared() ? " " + this.lang().raw("gui.settings.info-network") : "");
      this.set(
         4,
         this.button(
            "NETHER_STAR",
            "gui.settings.info",
            new String[]{
               "{version}",
               this.plugin.getDescription().getVersion(),
               "{storage}",
               storage,
               "{accounts}",
               Num.commas(this.plugin.tokens().accounts()),
               "{server}",
               this.plugin.tokens().serverName(),
               "{shops}",
               String.valueOf(this.plugin.menus().size()),
               "{minecraft}",
               dev.tmdevelopment.flaretokens.util.Ver.text(),
               "{software}",
               Bukkit.getName(),
               "{java}",
               System.getProperty("java.version", "?"),
               "{language}",
               String.valueOf(this.plugin.getConfig().getString("language", "en")),
               "{hooks}",
               hooks.toString(),
               "{update}",
               update
            }
         ),
         e -> {
            // the wiki: the link goes in the chat, where it can be clicked
            this.viewer.closeInventory();
            this.plugin.lang().send(this.viewer, "help.admin", "{label}", "tokens");
         }
      );
      switch (this.section) {
         case ECONOMY:
            this.economy();
            break;
         case PAYMENTS:
            this.payments();
            break;
         case EVENTS:
            this.events();
            break;
         case VISUALS:
            this.visuals();
            break;
         case SHOPS:
            this.shops();
            break;
         case PACK:
            this.pack();
            break;
         case REWARDS:
            this.rewards();
            break;
         case PLAYERS:
            this.players();
            break;
         case LOOK:
            this.look();
            break;
         case SOUNDS:
            this.sounds();
            break;
         case SYSTEM:
            this.system();
            break;
         default:
            this.home();
      }

      this.set(48, this.button("LIME_DYE", "gui.settings.reload", new String[0]), e -> Sched.next(this.viewer, () -> {
         if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(this.viewer)) {
            return;
         }
         if (!this.plugin.reloadAll()) {
            this.viewer.closeInventory();
            this.lang().send(this.viewer, "general.config-broken");
         } else {
            this.lang().send(this.viewer, "general.reloaded", "{shops}", String.valueOf(this.plugin.menus().size()));
            new SettingsMenu(this.plugin, this.viewer, this.section).open();
         }
      }));
      if (this.section == Section.HOME) {
         this.set(
            49,
            this.button(LanguageMenu.currentHead(this.plugin), "gui.settings.language", new String[]{"{value}", LanguageMenu.currentName(this.plugin)}),
            e -> new LanguageMenu(this.plugin, this.viewer).openLater()
         );
      } else {
         this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer).openLater());
      }

      this.set(50, this.button("BARRIER", "gui.common.close", new String[0]), e -> Sched.next(this.viewer, () -> this.viewer.closeInventory()));
      this.fill();
   }

   private void home() {
      Section[] all = new Section[]{Section.ECONOMY, Section.PAYMENTS, Section.SHOPS, Section.REWARDS, Section.EVENTS, Section.PLAYERS,
         Section.VISUALS, Section.LOOK, Section.SOUNDS, Section.PACK, Section.SYSTEM};

      for (int i = 0; i < all.length; i++) {
         Section s = all[i];
         String icon = s == Section.PACK && !this.packReady() ? (SkinGate.enabled() ? "ORANGE_DYE" : "PAINTING") : s.icon;
         this.set(i < 6 ? at(1, 6, i) : at(3, 6, i - 6), this.withContents(this.button(icon, "gui.settings.sections." + s.key, new String[0]), s), e -> new SettingsMenu(this.plugin, this.viewer, s).openLater());
      }

      // what the admins did: tokens given and taken, codes, editor, settings
      this.set(at(3, 6, 5), this.button("WRITABLE_BOOK", "gui.settings.sections.adminlog", new String[0]), e -> AdminLogMenu.open(this.plugin, this.viewer));
   }

   /** The lore of a section button lists what is inside, with the current values ("▪ Payments · Enabled"). */
   private org.bukkit.inventory.ItemStack withContents(org.bukkit.inventory.ItemStack item, Section s) {
      org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
      if (meta == null) {
         return item;
      }

      List<String> inside = new ArrayList<>();
      try {
         org.bukkit.inventory.Inventory inv = new SettingsMenu(this.plugin, this.viewer, s).preview();
         for (int slot = 18; slot < 36; slot++) {
            org.bukkit.inventory.ItemStack it = inv.getItem(slot);
            if (it != null && it.hasItemMeta() && it.getItemMeta().hasDisplayName()
               && !org.bukkit.ChatColor.stripColor(it.getItemMeta().getDisplayName()).trim().isEmpty()) {
               String value = dev.tmdevelopment.flaretokens.util.ItemTags.get(it.getItemMeta(), dev.tmdevelopment.flaretokens.util.ItemSpec.PEEK);
               String sym = dev.tmdevelopment.flaretokens.util.ItemTags.get(it.getItemMeta(), SYMBOL);
               // the symbol and the value in colour, the name in grey: the eye goes to what matters
               String name = org.bukkit.ChatColor.stripColor(it.getItemMeta().getDisplayName()).trim();
               String line = (sym == null ? "\u00a78\u25aa" : sym) + " " + dev.tmdevelopment.flaretokens.util.Text.item("&#A9A4BC" + name);
               if (value != null) {
                  String plain = org.bukkit.ChatColor.stripColor(value).trim();
                  String on = org.bukkit.ChatColor.stripColor(dev.tmdevelopment.flaretokens.util.Text.item(this.onOff(true))).trim();
                  String off = org.bukkit.ChatColor.stripColor(dev.tmdevelopment.flaretokens.util.Text.item(this.onOff(false))).trim();
                  // a value in the colour of its symbol (Enabled green, Disabled red)
                  String color = plain.equalsIgnoreCase(on) ? "&#5EE08E" : (plain.equalsIgnoreCase(off) ? "&#FF6B6B" : null);
                  String symColor = sym != null && sym.length() > 1 ? sym.substring(0, sym.length() - 1) : "";
                  boolean ownColors = color == null && value.indexOf('\u00a7') >= 0 && plain.length() <= 28;
                  line = line + dev.tmdevelopment.flaretokens.util.Text.item(" &#5F5A70\u00b7 ") + (ownColors ? value.trim() + "\u00a7r" : (color != null
                     ? dev.tmdevelopment.flaretokens.util.Text.item(color + plain)
                     : (symColor.isEmpty() ? dev.tmdevelopment.flaretokens.util.Text.item(dev.tmdevelopment.flaretokens.util.TitleColors.of(it.getType().name()) + plain) : symColor + plain)));
               }

               inside.add(line);
            }
         }
      } catch (RuntimeException ex) {
         return item;
      }

      if (inside.isEmpty()) {
         return item;
      }

      List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
      // before the click hint: an empty line, then one line per item of the section
      int at = lore.size();
      for (int i = lore.size() - 1; i >= 0; i--) {
         if (org.bukkit.ChatColor.stripColor(lore.get(i)).trim().isEmpty()) {
            at = i;
            break;
         }
      }

      List<String> block = new ArrayList<>();
      block.add("");
      block.addAll(inside);
      lore.addAll(at, block);
      meta.setLore(lore);
      item.setItemMeta(meta);
      return item;
   }

   /** An option drawn and changed the same way as in the submenus. */
   private void opt(int slot, Opt o) {
      this.set(slot, OptView.render(this, this.plugin, o), e -> OptView.click(this, this.plugin, o, e));
   }

   /** The item that opens a submenu. */
   private void sub(int slot, String id) {
      this.opt(slot, Options.opener(this.plugin, id));
   }

   /** Lines added to the lore of an item, before its click hint. */
   private org.bukkit.inventory.ItemStack withLines(org.bukkit.inventory.ItemStack item, List<String> lines) {
      org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
      if (meta == null || lines.isEmpty()) {
         return item;
      }

      List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
      int at = lore.size();
      for (int i = lore.size() - 1; i >= 0; i--) {
         if (org.bukkit.ChatColor.stripColor(lore.get(i)).trim().isEmpty()) {
            at = i;
            break;
         }
      }

      List<String> block = new ArrayList<>();
      block.add("");
      for (String l : lines) {
         block.add(dev.tmdevelopment.flaretokens.util.Text.item(l));
      }

      lore.addAll(at, block);
      meta.setLore(lore);
      item.setItemMeta(meta);
      return item;
   }

   private boolean packReady() {
      return SkinGate.enabled() && SkinGate.core() == SkinGate.Core.READY && SkinGate.packProblem() == null;
   }

   private void toggleItem(int slot, String icon, String path, String gui) {
      boolean v = this.plugin.getConfig().getBoolean(path, true);
      this.set(slot, this.button(v ? icon : "GRAY_DYE", gui, new String[]{"{value}", this.onOff(v)}), e -> this.toggle(path, gui));
   }

   private void toggle(String path, String guiPath) {
      boolean now = this.plugin.getConfig().getBoolean(path, true);
      if (ConfigWriter.set(this.plugin, "config.yml", path, !now)) {
         this.plugin.applyConfig();
         this.lang().send(this.viewer, "settings.changed", "{option}", this.label(guiPath), "{value}", this.onOff(!now));
      }

      this.refresh();
   }

   private void number(String path, String guiPath, String prompt) {
      long now = this.plugin.getConfig().getLong(path, 0L);
      this.plugin.chatInput().ask(this.viewer, prompt, String.valueOf(now), text -> {
         long v = Num.parse(text);
         if (v < 0L) {
            this.lang().send(this.viewer, "general.invalid-amount", "{input}", text);
         } else if (ConfigWriter.set(this.plugin, "config.yml", path, v)) {
            this.plugin.applyConfig();
            this.lang().send(this.viewer, "settings.changed", "{option}", this.label(guiPath), "{value}", "&f" + Num.commas(v));
         }

         this.openLater();
      }, this::openLater);
   }

   // ---- Economy: payments, cheques, first join tokens

   private void economy() {
      this.limitItem(at(1, 5, 0), "IRON_BLOCK", "economy.max-balance", "gui.settings.max-balance", "settings.ask-max-balance");
      this.limitItem(at(1, 5, 1), "EXPERIENCE_BOTTLE", "economy.daily-earn-limit", "gui.settings.earn-limit", "settings.ask-earn-limit");
      this.limitItem(at(1, 5, 2), "IRON_BARS", "economy.daily-pay-limit", "gui.settings.pay-limit", "settings.ask-pay-limit");
      this.opt(at(1, 5, 3), Opt.number("alert-earned", mat("BELL", "NAME_TAG"), "economy.alert-earned-per-day", 0L, "tokens").zeroOff());
      this.set(
         at(1, 5, 4),
         this.button("GOLD_NUGGET", "gui.settings.first-join", new String[]{"{value}", Num.commas(this.plugin.getConfig().getLong("first-join-tokens", 0L))}),
         e -> this.number("first-join-tokens", "gui.settings.first-join", "settings.ask-first-join")
      );
      this.sub(at(3, 3, 0), "interest");
      this.sub(at(3, 3, 1), "wealth-tax");
      this.set(at(3, 3, 2), this.button(mat("SPYGLASS", "COMPASS"), "gui.settings.economy-today", new String[0]), e -> new EconomyMenu(this.plugin, this.viewer).openLater());
   }

   // ---- Payments: between players, cheques, requests, the exchange, shop signs

   private void payments() {
      this.sub(at(1, 4, 0), "pay");
      this.sub(at(1, 4, 1), "cheques");
      this.sub(at(1, 4, 2), "requests");
      this.sub(at(1, 4, 3), "exchange");
      this.sub(at(3, 1, 0), "signs");
   }

   // ---- Events: seasons, bounties, the lottery, redeem codes

   private void events() {
      this.sub(at(1, 4, 0), "seasons");
      this.sub(at(1, 4, 1), "bounty");
      this.sub(at(1, 4, 2), "lottery");
      this.opt(at(1, 4, 3), Opt.action("codes", "NAME_TAG", (g, e) -> new CodesMenu(this.plugin, this.viewer).openLater())
         .shown(p -> String.valueOf(this.plugin.social().codeCount())));
   }

   // ---- Visuals: toasts, tooltip styles, dialog windows, leaderboards, podiums

   private void visuals() {
      this.sub(at(1, 3, 0), "toasts");
      this.sub(at(1, 3, 1), "tooltips");
      this.sub(at(1, 3, 2), "dialogs");
      this.sub(at(3, 3, 0), "leaderboards");
      this.sub(at(3, 3, 1), "podiums");
      this.opt(at(3, 3, 2), Options.packFilesItem(this.plugin));
   }

   /** A number where 0 = off: shows Disabled or the amount. */
   private void limitItem(int slot, String icon, String path, String gui, String prompt) {
      long v = this.plugin.getConfig().getLong(path, 0L);
      this.set(slot, this.button(v > 0L ? icon : "GRAY_DYE", gui, new String[]{"{value}", v > 0L ? Num.commas(v) + " tokens" : this.onOff(false)}), e -> this.number(path, gui, prompt));
   }

   private void decimal(String path, String guiPath, String prompt) {
      double now = this.plugin.getConfig().getDouble(path, 0.0);
      this.plugin.chatInput().ask(this.viewer, prompt, String.valueOf(now), text -> {
         double v;
         try {
            v = Double.parseDouble(text.trim().replace(",", ".").replace("%", ""));
         } catch (NumberFormatException ex) {
            v = -1.0;
         }

         if (v < 0.0 || v > 100.0) {
            this.lang().send(this.viewer, "general.invalid-amount", "{input}", text);
         } else if (ConfigWriter.set(this.plugin, "config.yml", path, v)) {
            this.plugin.applyConfig();
            this.lang().send(this.viewer, "settings.changed", "{option}", this.label(guiPath), "{value}", "&f" + percent(v));
         }

         this.openLater();
      }, this::openLater);
   }

   private static String percent(double v) {
      return (v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v)) + "%";
   }

   // ---- Shops and menus

   private void shops() {
      this.toggleItem(at(1, 4, 0), "CHEST", "shop.enabled", "gui.settings.shop");
      this.set(
         at(1, 4, 1),
         this.button("ENDER_CHEST", "gui.settings.main-shop", new String[]{"{value}", this.plugin.menus().mainShop()}),
         e -> this.plugin.chatInput().ask(this.viewer, "settings.ask-main-shop", this.plugin.menus().mainShop(), text -> {
            if (this.plugin.menus().get(text.trim()) == null) {
               this.lang().send(this.viewer, "shop.not-found", "{shop}", text.trim());
            } else if (ConfigWriter.set(this.plugin, "config.yml", "shop.main-shop", text.trim())) {
               this.plugin.applyConfig();
               this.lang().send(this.viewer, "settings.changed", "{option}", this.label("gui.settings.main-shop"), "{value}", "&f" + text.trim());
            }

            this.openLater();
         }, this::openLater)
      );
      this.set(
         at(1, 4, 2),
         this.button(
            "TRIPWIRE_HOOK", "gui.settings.confirm-above", new String[]{"{value}", Num.commas(this.plugin.getConfig().getLong("shop.confirm-above", 0L))}
         ),
         e -> this.number("shop.confirm-above", "gui.settings.confirm-above", "settings.ask-confirm-above")
      );
      Sales sales = this.plugin.sales();
      this.set(
         at(1, 4, 3),
         this.button(
            "NAME_TAG",
            "gui.settings.sale",
            new String[]{"{value}", sales.active() ? "-" + sales.percentNow() + "% (" + sales.timeLeft() + ")" : this.lang().raw("gui.common.off")}
         ),
         e -> {
            if (e.isRightClick()) {
               sales.end(true);
               this.refresh();
            } else {
               this.plugin.chatInput().ask(this.viewer, "sale.ask", "20 2h", text -> {
                  String[] p = text.trim().split("\\s+");
                  long ms = p.length > 1 ? Sales.duration(p[1]) : -1L;
                  long pct = p.length > 0 ? Num.parse(p[0].replace("%", "")) : -1L;
                  if (pct > 0L && pct <= 100L && ms > 0L) {
                     sales.begin((int)pct, ms, p.length > 2 ? p[2] : null);
                  } else {
                     this.lang().send(this.viewer, "sale.usage", "{label}", "tokens");
                  }

                  this.openLater();
               }, this::openLater);
            }
         }
      );
      this.set(
         at(3, 3, 0),
         this.button("ITEM_FRAME", "gui.settings.menus", new String[]{"{shops}", String.valueOf(this.plugin.menus().size())}),
         e -> new LayoutListMenu(this.plugin, this.viewer).openLater()
      );
      this.set(at(3, 3, 1), this.button("FILLED_MAP", "gui.settings.web", new String[0]), e -> Sched.next(this.viewer, () -> {
         this.viewer.closeInventory();
         Bukkit.dispatchCommand(this.viewer, "flaretokens web");
      }));
      this.sub(at(3, 3, 2), "shop-more");
   }

   // ---- Resource pack: menu skins and FlareCore, one item for each thing to check

   private void pack() {
      boolean on = SkinGate.enabled();
      SkinGate.Core core = SkinGate.core();
      String problem = on ? SkinGate.packProblem() : null;
      boolean ready = on && core == SkinGate.Core.READY && problem == null;
      this.set(
         at(1, 3, 0),
         this.button(ready ? "PAINTING" : (on ? "ORANGE_DYE" : "GRAY_DYE"), "gui.settings.pack.toggle", new String[]{"{value}", this.onOff(on)}),
         e -> {
            if (ConfigWriter.set(this.plugin, "config.yml", "menu-skins.enabled", !on)) {
               this.plugin.applyConfig();
               SkinGate.configure();
               this.lang().send(this.viewer, "settings.changed", "{option}", this.label("gui.settings.pack.toggle"), "{value}", this.onOff(!on));
               if (!on && SkinGate.core() != SkinGate.Core.READY) {
                  this.skinsHelp(true, SkinGate.core(), null);
               }
            }

            this.refresh();
         }
      );
      // FlareCore can be installed or updated from here: the newest version is asked to the site in the background
      CoreInstaller.refresh(this.plugin);
      String waiting = CoreInstaller.waiting();
      boolean update = waiting == null && core != SkinGate.Core.MISSING && CoreInstaller.updateAvailable();
      boolean install = waiting == null && (core == SkinGate.Core.MISSING || update);
      String coreText = this.lang()
         .raw("gui.settings.menu-skins.core-" + core.name().toLowerCase(Locale.ROOT).replace('_', '-'))
         .replace("{version}", SkinGate.coreVersion());
      if (waiting != null) {
         coreText = this.lang().raw("gui.settings.menu-skins.core-restart").replace("{version}", waiting);
      } else if (update) {
         coreText = this.lang().raw("gui.settings.menu-skins.core-update").replace("{version}", CoreInstaller.latest().version);
      }

      List<String> coreLore = new ArrayList<>(this.lang().lines("gui.settings.pack.core.lore"));
      if (install) {
         coreLore.addAll(this.lang().lines("gui.settings.menu-skins." + (update ? "update-hint" : "install-hint")));
      }

      coreLore.addAll(this.lang().lines("gui.settings.pack.help-hint"));
      this.set(
         at(1, 3, 1),
         symbol(this.item(core == SkinGate.Core.READY ? "BEACON" : "RED_DYE", this.lang().raw("gui.settings.pack.core.name"), coreLore, false, new String[]{"{core}", coreText}), core == SkinGate.Core.READY ? "BEACON" : "RED_DYE", "gui.settings.pack.core"),
         e -> {
            if (e.isShiftClick() && install) {
               this.installCore(update);
            } else {
               this.skinsHelp(on, core, problem);
            }
         }
      );
      String delivery = on ? SkinGate.delivery() : null;
      String mode = SkinGate.packMode();
      if (mode != null) {
         // FlareCore 1.2+: the pack is built and given by itself; one click tries every way again
         String text = this.lang().raw("gui.settings.pack.mode-" + mode);
         if (text.startsWith("&cMissing")) {
            text = mode;
         }

         boolean bad = mode.equals("none");
         this.set(
            at(1, 3, 2),
            this.button(bad ? "ORANGE_DYE" : (mode.equals("empty") ? "MAP" : "FILLED_MAP"), "gui.settings.pack.auto", new String[]{"{pack}", text}),
            e -> {
               if (e.isRightClick()) {
                  this.skinsHelp(on, core, problem);
                  return;
               }

               this.viewer.closeInventory();
               this.lang().send(this.viewer, "settings.pack-setup-start");
               Player who = this.viewer;
               if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(who)) {
                  return;
               }
               SkinGate.setupPack(step -> Sched.run(who, () -> this.lang().send(who, "settings.pack-setup-step", "{step}", step)));
            }
         );
      } else {
         String pack = !on || core != SkinGate.Core.READY
            ? this.lang().raw("gui.settings.menu-skins.pack-none")
            : (problem != null ? this.lang().raw("gui.settings.menu-skins.pack-problem") : this.lang().raw("gui.settings.menu-skins.pack-" + delivery));
         this.set(
            at(1, 3, 2),
            this.button(problem != null ? "ORANGE_DYE" : "MAP", "gui.settings.pack.state", new String[]{"{pack}", pack}),
            e -> this.skinsHelp(on, core, problem)
         );
      }
      String state = SkinGate.packState(this.viewer);
      boolean sees = SkinGate.sees(this.viewer);
      String you = sees
         ? this.lang().raw("gui.settings.menu-skins.you-drawn")
         : this.lang().raw("gui.settings.menu-skins.you-plain").replace("{state}", state == null ? "-" : this.packStateText(state));
      this.set(at(3, 3, 0), this.button(sees ? "ENDER_EYE" : "ENDER_PEARL", "gui.settings.pack.you", new String[]{"{you}", you}), e -> {
         if (core != SkinGate.Core.READY || !on) {
            this.skinsHelp(on, core, problem);
            return;
         }

         // the player's own choice in FlareCore: drawn menus off, or back to automatic
         Bukkit.dispatchCommand(this.viewer, "flare skin " + (sees ? "off" : "auto"));
         Sched.next(this.viewer, this::refresh);
      });
      this.set(
         at(3, 3, 1),
         this.button("ITEM_FRAME", "gui.settings.pack.menus", new String[]{"{count}", String.valueOf(SkinGate.skinnedMenus())}),
         e -> new DrawnMenusMenu(this.plugin, this.viewer).openLater()
      );
      this.set(at(3, 3, 2), this.button("KNOWLEDGE_BOOK", "gui.settings.pack.guide", new String[0]), e -> this.lang().send(this.viewer, "settings.pack-guide"));
   }

   /** The state of the pack on the player's client, in the language of the server. */
   private String packStateText(String state) {
      String key = "gui.settings.menu-skins.pack-state." + state.toLowerCase(Locale.ROOT);
      String t = this.lang().raw(key);
      return t == null || t.equals(key) ? state.toLowerCase(Locale.ROOT).replace('_', ' ') : t;
   }

   // ---- Rewards: missions, seasons, titles, mob drops and the extras menu

   private void rewards() {
      this.sub(at(1, 4, 0), "quests");
      this.sub(at(1, 4, 1), "daily");
      this.sub(at(1, 4, 2), "playtime");
      this.sub(at(1, 4, 3), "votes");
      this.sub(at(3, 3, 0), "drops");
      this.sub(at(3, 3, 1), "boosters");
      this.sub(at(3, 3, 2), "titles");
   }

   // ---- Players: what players may use, the ranking, the history

   private void players() {
      // Player access lists its six switches, like the submenus
      List<Opt> access = new ArrayList<>();
      for (String[] k : AccessMenu.KEYS) {
         access.add(Opt.toggle("access-" + k[0], k[1], "player-access." + k[0], true).named(this.lang().raw("gui.access." + k[0] + ".name").replaceAll("\\{color!?\\}", "")));
      }

      this.set(at(1, 3, 0), this.withLines(this.button("IRON_DOOR", "gui.settings.access", new String[0]), OptView.contents(this.plugin, access, this.viewer)),
         e -> new SettingsMenu.AccessMenu(this.plugin, this.viewer).openLater());
      this.sub(at(1, 3, 1), "top");
      this.sub(at(1, 3, 2), "history");
      // one player: balance, history, booster, bounty, daily streak, purchase limits, missions
      this.set(at(3, 1, 0), this.button("PLAYER_HEAD", "gui.settings.players-manage", new String[]{"{online}", String.valueOf(org.bukkit.Bukkit.getOnlinePlayers().size())}),
         e -> new PlayerPickMenu(this.plugin, this.viewer).openLater());
   }

   // ---- System: update check and the tools used only now and then

   private void system() {
      this.toggleItem(at(1, 4, 0), "COMPASS", "update-check", "gui.settings.update-check");
      this.opt(at(1, 4, 1), Opt.toggle("stats", "PAPER", "stats", true));
      this.opt(at(1, 4, 2), Opt.toggle("admin-log", "WRITABLE_BOOK", "admin-log.enabled", true));
      this.sub(at(1, 4, 3), "auto-install");
      this.set(
         at(3, 6, 0),
         this.button("HOPPER", "gui.settings.look-import", new String[0]),
         e -> new ImportMenu(this.plugin, this.viewer).openLater()
      );
      this.set(
         at(3, 6, 1),
         this.button("ENDER_CHEST", "gui.settings.look-migrate", new String[]{"{value}", this.plugin.tokens().storage().type()}),
         e -> this.plugin.chatInput().ask(this.viewer, "settings.ask-migrate", "", text -> {
            String what = text.trim();
            if (!what.isEmpty()) {
               Bukkit.dispatchCommand(this.viewer, "flaretokens migrate " + what);
            }

            this.openLater();
         }, this::openLater)
      );
      this.set(
         at(3, 6, 2), this.button("TNT", "gui.settings.look-reset", new String[0]), e -> this.plugin.chatInput().ask(this.viewer, "settings.ask-reset", "", text -> {
            if (text.trim().equalsIgnoreCase("confirm")) {
               Bukkit.dispatchCommand(this.viewer, "flaretokens menus reset confirm");
            }

            this.openLater();
         }, this::openLater)
      );
      this.sub(at(3, 6, 3), "storage");
      this.sub(at(3, 6, 4), "network");
      this.sub(at(3, 6, 5), "discord");
   }

   /** Shift click on Menu skins: the first click says what will happen, the second within 15 seconds does it. */
   private void installCore(boolean update) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(this.viewer)) {
         return;
      }
      long now = System.currentTimeMillis();
      Long asked = CONFIRM.get(this.viewer.getUniqueId());
      if (asked == null || now - asked > 15000L) {
         CONFIRM.put(this.viewer.getUniqueId(), now);
         this.lang().send(this.viewer, update ? "settings.core-install.confirm-update" : "settings.core-install.confirm");
      } else {
         CONFIRM.remove(this.viewer.getUniqueId());
         if (!this.viewer.hasPermission("flaretokens.admin")) {
            return;
         }

         this.lang().send(this.viewer, "settings.core-install.starting");
         Player who = this.viewer;
         CoreInstaller.install(this.plugin, (result, version) -> {
            String key = "settings.core-install." + result.name().toLowerCase(Locale.ROOT).replace('_', '-');
            this.plugin.getLogger().info("FlareCore install asked by " + who.getName() + ": " + result + (version.isEmpty() ? "" : " (" + version + ")"));
            if (who.isOnline()) {
               this.lang().send(who, key, "{version}", version);
               if (who.getOpenInventory().getTopInventory().getHolder() == this) {
                  this.refresh();
               }
            }
         });
      }
   }

   private void skinsHelp(boolean on, SkinGate.Core core, String problem) {
      this.lang().send(this.viewer, "settings.skins-help.head");
      if (core == SkinGate.Core.MISSING) {
         this.lang().send(this.viewer, "settings.skins-help.core-missing");
      } else if (core == SkinGate.Core.DISABLED) {
         this.lang().send(this.viewer, "settings.skins-help.core-disabled");
      } else if (core == SkinGate.Core.TOO_OLD) {
         this.lang().send(this.viewer, "settings.skins-help.core-old");
      } else if (core == SkinGate.Core.ERROR) {
         this.lang().send(this.viewer, "settings.skins-help.core-error");
      }

      if (!on) {
         this.lang().send(this.viewer, "settings.skins-help.switch-off");
      }

      if (problem != null) {
         this.lang().send(this.viewer, "settings.skins-help.pack-problem", "{problem}", problem);
      }

      if (on && core == SkinGate.Core.READY && problem == null) {
         this.lang().send(this.viewer, "settings.skins-help.all-set");
      }

      this.lang().send(this.viewer, "settings.skins-help.player");
   }

   private void sounds() {
      boolean on = this.plugin.getConfig().getBoolean("sounds.enabled", true);
      this.set(
         at(3, 1, 0),
         this.button(on ? "NOTE_BLOCK" : "GRAY_DYE", "gui.settings.sounds", new String[]{"{value}", this.onOff(on)}),
         e -> this.toggle("sounds.enabled", "gui.settings.sounds")
      );
      String[] keys = new String[]{"receive", "pay", "redeem", "open-shop", "buy", "click", "error"};
      int[] slots = new int[]{at(1, 7, 0), at(1, 7, 1), at(1, 7, 2), at(1, 7, 3), at(1, 7, 4), at(1, 7, 5), at(1, 7, 6)};
      String[] icons = new String[]{"EXPERIENCE_BOTTLE", "GOLD_INGOT", "PAPER", "CHEST", "EMERALD", "STONE_BUTTON", "BARRIER"};

      for (int i = 0; i < keys.length; i++) {
         String key = keys[i];
         String current = this.plugin.getConfig().getString("sounds." + key, "");
         this.set(
            slots[i],
            this.button(icons[i], "gui.settings.sound", new String[]{"{sound}", this.lang().raw("gui.settings.sound-names." + key), "{info}", this.lang().raw("gui.settings.sound-info." + key), "{value}", shown(current)}),
            e -> {
               if (e.isRightClick()) {
                  Actions.sound(this.viewer, "sounds." + key);
               } else {
                  new SoundMenu(this.plugin, this.viewer, key).openLater();
               }
            }
         );
      }
   }

   private void text(String file, String path, String guiPath, String prompt, String current, boolean spaceAtEnd) {
      this.plugin.chatInput().ask(this.viewer, prompt, current, text -> {
         String v = text.trim();
         if (spaceAtEnd && !v.isEmpty()) {
            v = v + " ";
         }

         if (ConfigWriter.set(this.plugin, file, path, v)) {
            this.plugin.applyConfig();
            this.lang().send(this.viewer, "settings.changed", "{option}", this.label(guiPath), "{value}", "&f" + (v.isEmpty() ? "-" : v.trim()));
         }

         this.openLater();
      }, this::openLater);
   }

   private void clear(String path, String guiPath) {
      if (ConfigWriter.set(this.plugin, "config.yml", path, "")) {
         this.plugin.applyConfig();
         this.lang().send(this.viewer, "settings.changed", "{option}", this.label(guiPath), "{value}", "&f-");
      }

      this.refresh();
   }

   private static String shown(String v) {
      return v != null && !v.trim().isEmpty() ? v : "-";
   }

   private void look() {
      List<String> names = this.plugin.getConfig().getStringList("command.aliases");
      this.set(
         at(1, 5, 0),
         this.button("COMPASS", "gui.settings.look-aliases", new String[]{"{value}", names.isEmpty() ? "-" : String.join(" ", names)}),
         e -> {
            if (e.isRightClick()) {
               if (ConfigWriter.setList(this.plugin, "config.yml", "command.aliases", new ArrayList<>())) {
                  this.plugin.applyConfig();
               }

               this.refresh();
            } else {
               this.plugin
                  .chatInput()
                  .ask(
                     this.viewer,
                     "settings.ask-aliases",
                     String.join(" ", names),
                     text -> {
                        List<String> out = new ArrayList<>();
                        boolean bad = false;

                        for (String w : text.trim().split("[\\s,]+")) {
                           String n = w.toLowerCase(Locale.ROOT).replaceAll("^/+", "");
                           if (!n.isEmpty()) {
                              if (n.matches("[a-z0-9_\\-]+")) {
                                 out.add(n);
                              } else {
                                 bad = true;
                              }
                           }
                        }

                        if (bad) {
                           this.lang().send(this.viewer, "settings.aliases-bad");
                        } else if (ConfigWriter.setList(this.plugin, "config.yml", "command.aliases", out)) {
                           this.plugin.applyConfig();
                           this.lang()
                              .send(
                                 this.viewer,
                                 "settings.changed",
                                 "{option}",
                                 this.label("gui.settings.look-aliases"),
                                 "{value}",
                                 "&f" + (out.isEmpty() ? "-" : "/" + String.join(" /", out))
                              );
                        }

                        this.openLater();
                     },
                     this::openLater
                  );
            }
         }
      );
      String cur = this.plugin.getConfig().getString("currency.name", "");
      this.set(at(1, 5, 1), this.button("GOLD_INGOT", "gui.settings.look-currency", new String[]{"{value}", shown(cur)}), e -> {
         if (e.isRightClick()) {
            this.clear("currency.name", "gui.settings.look-currency");
         } else {
            this.text("config.yml", "currency.name", "gui.settings.look-currency", "settings.ask-currency", cur, false);
         }
      });
      String one = this.plugin.getConfig().getString("currency.name-singular", "");
      this.set(at(1, 5, 2), this.button("GOLD_NUGGET", "gui.settings.look-currency-one", new String[]{"{value}", shown(one)}), e -> {
         if (e.isRightClick()) {
            this.clear("currency.name-singular", "gui.settings.look-currency-one");
         } else {
            this.text("config.yml", "currency.name-singular", "gui.settings.look-currency-one", "settings.ask-currency-one", one, false);
         }
      });
      String prefix = this.plugin.getConfig().getString("branding.title", "");
      this.set(at(1, 5, 4), this.button("NAME_TAG", "gui.settings.look-title", new String[]{"{value}", shown(prefix)}), e -> {
         if (e.isRightClick()) {
            this.clear("branding.title", "gui.settings.look-title");
         } else {
            this.text("config.yml", "branding.title", "gui.settings.look-title", "settings.ask-title", prefix, false);
         }
      });
      String rawPrefix = this.plugin.lang().prefixRaw();
      this.set(
         at(1, 5, 3),
         this.button("WRITABLE_BOOK", "gui.settings.look-prefix", new String[]{"{value}", rawPrefix + "&r"}),
         e -> {
            if (e.isRightClick()) {
               // back to the prefix the language file comes with
               String def = rawPrefix;
               try (java.io.Reader r = new java.io.InputStreamReader(this.plugin.getResource("lang/" + this.plugin.lang().fileName()), java.nio.charset.StandardCharsets.UTF_8)) {
                  def = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(r).getString("prefix", rawPrefix);
               } catch (Exception ignored) {
               }

               if (ConfigWriter.set(this.plugin, "lang/" + this.plugin.lang().fileName(), "prefix", def)) {
                  this.plugin.applyConfig();
                  this.lang().send(this.viewer, "settings.changed", "{option}", this.label("gui.settings.look-prefix"), "{value}", def + "&r");
               }

               this.refresh();
            } else {
               this.text("lang/" + this.plugin.lang().fileName(), "prefix", "gui.settings.look-prefix", "settings.ask-prefix", rawPrefix, true);
            }
         }
      );
      this.sub(at(3, 2, 0), "format");
      this.set(
         at(3, 2, 1),
         this.button(LanguageMenu.currentHead(this.plugin), "gui.settings.language", new String[]{"{value}", LanguageMenu.currentName(this.plugin)}),
         e -> new LanguageMenu(this.plugin, this.viewer).openLater()
      );
   }

   static final class AccessMenu extends Gui {
      static final String[][] KEYS = new String[][]{
         {"menu", "CHEST"}, {"shop", "EMERALD"}, {"top", "KNOWLEDGE_BOOK"}, {"history", "WRITABLE_BOOK"}, {"pay", "GOLD_INGOT"}, {"withdraw", "PAPER"}
      };

      AccessMenu(FlareTokens plugin, Player viewer) {
         super(plugin, viewer);
      }

      @Override
      protected String title() {
         return this.lang().raw("gui.access.title");
      }

      @Override
      protected int rows() {
         return 3;
      }

      @Override
      protected void build() {
         int slot = 10;

         for (String[] k : KEYS) {
            String path = "player-access." + k[0];
            boolean v = this.plugin.getConfig().getBoolean(path, true);
            this.set(
               slot++,
               this.button(v ? k[1] : "GRAY_DYE", "gui.access." + k[0], new String[]{"{value}", this.lang().raw(v ? "gui.common.on" : "gui.common.off")}),
               e -> {
                  if (ConfigWriter.set(this.plugin, "config.yml", path, !v)) {
                     this.plugin.applyConfig();
                  }

                  this.refresh();
               }
            );
            if (slot == 13) {
               slot = 14;
            }
         }

         this.set(22, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.PLAYERS).openLater());
         this.fill();
      }
   }
}
