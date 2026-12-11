package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.ConfigWriter;
import dev.tmdevelopment.flaretokens.visual.Boards;
import dev.tmdevelopment.flaretokens.visual.Need;
import dev.tmdevelopment.flaretokens.visual.VisualsCommand;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * Every submenu of /tokens settings and its options. A submenu is found by its id; the ones of boards and styles carry
 * their name in the id ("tip:cheque", "lb:spawn").
 */
final class Options {
   private static final String V = "visuals.yml";
   private static final String Q = "quests.yml";
   private static final String D = "drops.yml";
   /** an amount of tokens: 5, or 2-8 for a random one */
   private static final java.util.function.Predicate<String> AMOUNT = t -> t.trim().matches("\\d+(-\\d+)?");

   private Options() {
   }

   static final class Sub {
      final String key;
      final String icon;
      String name;
      Need need;
      boolean pack;
      Consumer<Player> back;
      Supplier<List<Opt>> opts;
      /** on / off shown on the item that opens it */
      String status;
      String statusFile = "config.yml";

      Sub(String key, String icon) {
         this.key = key;
         this.icon = icon;
      }

      String title(FlareTokens plugin) {
         String n = this.name != null ? this.name : plugin.lang().raw("gui.opt." + this.key + ".name");
         return n.replaceAll("\\{color!?\\}", "").replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "");
      }
   }

   private static Consumer<Player> section(FlareTokens plugin, SettingsMenu.Section s) {
      return p -> new SettingsMenu(plugin, p, s).openLater();
   }

   private static Consumer<Player> sub(FlareTokens plugin, String id) {
      return p -> new OptionsMenu(plugin, p, id).openLater();
   }

   /** The item that opens a submenu, with its on / off as value. */
   static Opt opener(FlareTokens plugin, String id) {
      Sub s = get(plugin, id);
      Opt o = Opt.open(s == null ? id : s.key, s == null ? "BARRIER" : s.icon, id, s == null ? null : s.status);
      if (s != null) {
         o.file = s.statusFile;
         o.need = s.need;
         o.pack = s.pack;
         o.def = false;
         if (s.name != null) {
            o.named(s.name);
         }
      }

      o.action = (g, e) -> new OptionsMenu(plugin, g.viewer, id).openLater();
      return o;
   }

   private static Opt on(String path, boolean def) {
      return Opt.toggle("on", "LIME_DYE", path, def);
   }

   private static String mat(String preferred, String fallback) {
      return Gui.mat(preferred, fallback);
   }

   static Sub get(FlareTokens plugin, String id) {
      int colon = id.indexOf(':');
      if (colon > 0) {
         return dynamic(plugin, id.substring(0, colon), id.substring(colon + 1));
      }

      Sub s;
      switch (id) {
         // ---- economy
         case "interest":
            s = new Sub("interest", "SUNFLOWER");
            s.status = "economy.interest.enabled";
            s.back = section(plugin, SettingsMenu.Section.ECONOMY);
            s.opts = () -> Arrays.asList(
               on("economy.interest.enabled", false),
               Opt.percent("interest-percent", "GOLD_NUGGET", "economy.interest.percent", 1.0),
               Opt.number("interest-max", "GOLD_INGOT", "economy.interest.max", 1000L, "tokens").zeroOff(),
               Opt.number("interest-min", "IRON_NUGGET", "economy.interest.min-balance", 100L, "tokens"));
            return s;
         case "wealth-tax":
            s = new Sub("wealth-tax", "ANVIL");
            s.status = "economy.wealth-tax.enabled";
            s.back = section(plugin, SettingsMenu.Section.ECONOMY);
            s.opts = () -> Arrays.asList(
               on("economy.wealth-tax.enabled", false),
               Opt.number("wealth-above", "GOLD_BLOCK", "economy.wealth-tax.above", 100000L, "tokens").range(1L, Long.MAX_VALUE),
               Opt.percent("wealth-percent", "IRON_INGOT", "economy.wealth-tax.percent", 1.0));
            return s;
         case "format":
            s = new Sub("format", "PAPER");
            s.back = section(plugin, SettingsMenu.Section.LOOK);
            s.opts = () -> Arrays.asList(
               Opt.choice("format-thousands", "IRON_NUGGET", "format.thousands", ",", "auto", ",", ".", " ", "'", "none"),
               Opt.text("format-symbol", "GOLD_NUGGET", "format.symbol", ""),
               Opt.choice("format-position", "COMPASS", "format.symbol-position", "after", "before", "after"),
               Opt.list("format-suffixes", "PAPER", "format.suffixes"),
               Opt.choice("format-small-caps", "NAME_TAG", "format.small-caps", "auto", "auto", "true", "false"));
            return s;
         // ---- payments
         case "pay":
            s = new Sub("pay", "EMERALD");
            s.status = "pay.enabled";
            s.back = section(plugin, SettingsMenu.Section.PAYMENTS);
            s.opts = () -> Arrays.asList(
               on("pay.enabled", true),
               Opt.toggle("pay-offline", "ENDER_PEARL", "pay.allow-offline", true),
               Opt.number("pay-min", "GOLD_INGOT", "pay.min-amount", 1L, "tokens").range(1L, Long.MAX_VALUE),
               Opt.number("pay-cooldown", "CLOCK", "pay.cooldown-seconds", 0L, "seconds").zeroOff(),
               Opt.percent("pay-tax", "IRON_INGOT", "pay.tax-percent", 0.0),
               Opt.toggle("pay-toggle", "LEVER", "pay.allow-toggle", false),
               opener(plugin, "dialog-pay"));
            return s;
         case "cheques":
            s = new Sub("cheques", "PAPER");
            s.status = "cheque.enabled";
            s.back = section(plugin, SettingsMenu.Section.PAYMENTS);
            s.opts = () -> Arrays.asList(
               on("cheque.enabled", true),
               Opt.number("cheque-min", "GOLD_NUGGET", "cheque.min-amount", 1L, "tokens").range(1L, Long.MAX_VALUE),
               Opt.text("cheque-material", "PLAYER_HEAD", "cheque.item.material", "PAPER").valid(t -> {
                  String v = t.trim();
                  return v.toLowerCase(Locale.ROOT).startsWith("[head]") || ICON.test(v);
               }).shown(p -> {
                  String v = plugin.getConfig().getString("cheque.item.material", "PAPER");
                  return v.trim().toLowerCase(Locale.ROOT).startsWith("[head]") || v.trim().toLowerCase(Locale.ROOT).startsWith("texture:")
                     ? plugin.lang().raw("gui.opt.cheque-material.head") : v;
               }),
               Opt.text("cheque-name", "NAME_TAG", "cheque.item.display_name", ""),
               Opt.lines("cheque-lore", "BOOK", "cheque.item.lore"),
               Opt.toggle("cheque-glow", "GLOWSTONE_DUST", "cheque.item.glow", false),
               Opt.text("cheque-style", "PAINTING", "cheque.item.tooltip-style", "cheque").need(Need.TOOLTIP).pack());
            return s;
         case "requests":
            s = new Sub("requests", mat("BELL", "NAME_TAG"));
            s.status = "requests.enabled";
            s.back = section(plugin, SettingsMenu.Section.PAYMENTS);
            s.opts = () -> Arrays.asList(
               on("requests.enabled", false),
               Opt.number("request-expire", "CLOCK", "requests.expire-seconds", 120L, "seconds").range(10L, 86400L));
            return s;
         case "exchange":
            s = new Sub("exchange", "GOLD_INGOT");
            s.status = "exchange.enabled";
            s.back = section(plugin, SettingsMenu.Section.PAYMENTS);
            s.opts = () -> Arrays.asList(
               on("exchange.enabled", false),
               Opt.decimal("exchange-buy", "EMERALD", "exchange.buy-price", 100.0, 1.0E12, "money"),
               Opt.decimal("exchange-sell", "GOLD_NUGGET", "exchange.sell-price", 0.0, 1.0E12, "money"),
               Opt.number("exchange-min", "IRON_NUGGET", "exchange.min-amount", 1L, "tokens").range(1L, Long.MAX_VALUE),
               Opt.number("xp-to-tokens", "EXPERIENCE_BOTTLE", "exchange.xp-to-tokens", 0L, "xp").zeroOff(),
               Opt.number("tokens-to-xp", mat("LAPIS_LAZULI", "BOOK"), "exchange.tokens-to-xp", 0L, "xp").zeroOff());
            return s;
         case "signs":
            s = new Sub("signs", "OAK_SIGN");
            s.status = "signs.enabled";
            s.back = section(plugin, SettingsMenu.Section.PAYMENTS);
            s.opts = () -> Arrays.asList(
               on("signs.enabled", true),
               Opt.text("sign-header", "NAME_TAG", "signs.header", "[Tokens]").valid(t -> !t.trim().isEmpty() && t.length() <= 15));
            return s;
         case "daily-milestones":
            s = new Sub("daily-milestones", "CAKE");
            s.back = sub(plugin, "daily");
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               for (String day : days(plugin)) {
                  l.add(opener(plugin, "dm:" + day).count(day));
               }

               l.add(Opt.action("dm-new", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-day", day -> {
                  if (!day.matches("\\d{1,4}") || Integer.parseInt(day) < 1) {
                     plugin.lang().send(g.viewer, "settings.name-bad", "{input}", day);
                     g.openLater();
                     return;
                  }

                  ConfigWriter.block(plugin, "config.yml", "daily.milestones." + day, Arrays.asList("\"" + day + "\":", "  actions: []", "  broadcast: false", "  toast: false", "  toast-text: \"\""));
                  plugin.applyConfig();
                  new OptionsMenu(plugin, g.viewer, "dm:" + day).openLater();
               })));
               return l;
            };
            return s;
         case "toast-daily":
            s = new Sub("toast-daily", "CAKE");
            s.need = Need.TOAST;
            s.back = sub(plugin, "toasts");
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               // the same switches as in Daily reward → Milestones
               for (String day : days(plugin)) {
                  l.add(dayToast(plugin, day));
               }

               l.add(Opt.text("toast-daily-icon", "ITEM_FRAME", "toasts.daily.icon", "CLOCK").in(V).valid(Opt.MATERIAL));
               l.add(Opt.choice("toast-daily-frame", "PAINTING", "toasts.daily.frame", "goal", "task", "goal", "challenge").in(V));
               l.add(Opt.text("toast-daily-text", "NAME_TAG", "toasts.daily.text", "").in(V));
               l.add(opener(plugin, "daily-milestones"));
               return l;
            };
            return s;
         // ---- shops
         case "shop-more":
            s = new Sub("shop-more", "COMPARATOR");
            s.back = section(plugin, SettingsMenu.Section.SHOPS);
            s.opts = () -> Arrays.asList(
               Opt.list("shop-commands", "COMMAND_BLOCK", "shop.open-command").valid(t -> t.matches("[A-Za-z0-9_-]+")),
               Opt.number("shop-update", "REPEATER", "shop.update-ticks", 20L, "ticks").range(1L, 1200L),
               Opt.number("shop-click", "STONE_BUTTON", "shop.click-cooldown-ms", 200L, "ms").range(0L, 5000L),
               Opt.toggle("editor-toolbar", "BOOK", "editor.toolbar", true),
               Opt.toggle("web-editor", "FILLED_MAP", "web-editor.enabled", true),
               Opt.number("web-minutes", "CLOCK", "web-editor.link-minutes", 120L, "minutes").range(5L, 10080L));
            return s;
         // ---- rewards
         case "daily":
            s = new Sub("daily", "CLOCK");
            s.status = "daily.enabled";
            s.back = section(plugin, SettingsMenu.Section.REWARDS);
            s.opts = () -> Arrays.asList(
               on("daily.enabled", true),
               Opt.list("daily-rewards", "CHEST", "daily.rewards").valid(t -> dev.tmdevelopment.flaretokens.util.Num.parse(t.replaceAll("-.*", "")) >= 0L),
               Opt.toggle("daily-repeat", "REPEATER", "daily.repeat-last", false),
               Opt.toggle("daily-remind", mat("BELL", "NAME_TAG"), "daily.remind-on-join", false),
               opener(plugin, "daily-milestones"),
               Opt.text("daily-timezone", "COMPASS", "daily.timezone", "").valid(t -> t.isEmpty() || java.util.TimeZone.getTimeZone(t).getID().equals(t) || t.matches("(?i)(UTC|GMT)[+-]\\d{1,2}(:\\d{2})?")));
            return s;
         case "playtime":
            s = new Sub("playtime", mat("RECOVERY_COMPASS", "COMPASS"));
            s.status = "playtime.enabled";
            s.back = section(plugin, SettingsMenu.Section.REWARDS);
            s.opts = () -> Arrays.asList(
               on("playtime.enabled", false),
               Opt.number("playtime-every", "CLOCK", "playtime.every-minutes", 30L, "minutes").range(1L, 1440L),
               Opt.text("playtime-amount", "GOLD_NUGGET", "playtime.amount", "10").valid(t -> t.matches("\\d+(-\\d+)?")),
               Opt.number("playtime-afk", "COBWEB", "playtime.afk-minutes", 5L, "minutes").zeroOff(),
               Opt.choice("playtime-afk-check", "OBSERVER", "playtime.afk-check", "strict", "strict", "simple"),
               Opt.choice("playtime-message", "OAK_SIGN", "playtime.message", "actionbar", "actionbar", "chat", "none"),
               mapOpt(plugin, "playtime-ranks", "DIAMOND", "config.yml", "playtime.ranks", "\\d+(-\\d+)?", "", ""));
            return s;
         case "votes":
            s = new Sub("votes", "WRITABLE_BOOK");
            s.status = "votes.enabled";
            s.back = section(plugin, SettingsMenu.Section.REWARDS);
            s.opts = () -> Arrays.asList(
               on("votes.enabled", false),
               Opt.text("votes-tokens", "GOLD_NUGGET", "votes.tokens", "5").valid(t -> t.matches("\\d+(-\\d+)?")),
               Opt.number("votes-bonus-votes", "CHEST", "votes.daily-bonus-votes", 0L, "votes").zeroOff(),
               Opt.text("votes-bonus-tokens", "GOLD_INGOT", "votes.daily-bonus-tokens", "10").valid(t -> t.matches("\\d+(-\\d+)?")),
               Opt.toggle("votes-broadcast", mat("BELL", "NAME_TAG"), "votes.broadcast", true),
               Opt.list("votes-links", "FILLED_MAP", "votes.links").valid(t -> t.matches("(?i)https?://\\S+")));
            return s;
         case "boosters":
            s = new Sub("boosters", "BLAZE_POWDER");
            s.status = "booster.enabled";
            s.back = section(plugin, SettingsMenu.Section.REWARDS);
            s.opts = () -> Arrays.asList(
               on("booster.enabled", true),
               Opt.list("booster-applies", "HOPPER", "booster.applies-to").valid(t -> Arrays.asList("drops", "daily", "playtime").contains(t.toLowerCase(Locale.ROOT))),
               Opt.number("booster-max", "BLAZE_ROD", "booster.max-multiplier", 10L, "times").range(1L, 1000L),
               Opt.toggle("booster-bar", "DRAGON_BREATH", "booster.bossbar.enabled", true),
               Opt.choice("booster-color", "PURPLE_DYE", "booster.bossbar.color", "PURPLE", "PINK", "BLUE", "RED", "GREEN", "YELLOW", "PURPLE", "WHITE"),
               Opt.choice("booster-style", "IRON_BARS", "booster.bossbar.style", "SOLID", "SOLID", "SEGMENTED_6", "SEGMENTED_10", "SEGMENTED_12", "SEGMENTED_20"));
            return s;
         case "titles":
            s = new Sub("titles", "OAK_SIGN");
            s.status = "titles.enabled";
            s.back = section(plugin, SettingsMenu.Section.REWARDS);
            s.opts = () -> Arrays.asList(
               on("titles.enabled", true),
               Opt.toggle("title-quest", "WRITTEN_BOOK", "titles.show.quest", true),
               Opt.toggle("title-daily", "CLOCK", "titles.show.daily", true),
               Opt.toggle("title-vote", "WRITABLE_BOOK", "titles.show.vote", true),
               Opt.toggle("title-season", "NETHER_STAR", "titles.show.season", true),
               Opt.toggle("title-playtime", "COMPASS", "titles.show.playtime", false),
               Opt.number("title-fade-in", "GLASS", "titles.fade-in", 6L, "ticks").range(0L, 200L),
               Opt.number("title-stay", "PAPER", "titles.stay", 40L, "ticks").range(1L, 600L),
               Opt.number("title-fade-out", "TINTED_GLASS".equals(mat("TINTED_GLASS", "X")) ? "TINTED_GLASS" : "ICE", "titles.fade-out", 12L, "ticks").range(0L, 200L));
            return s;
         // ---- events
         case "seasons":
            s = new Sub("seasons", "CLOCK");
            s.status = "seasons.enabled";
            s.back = section(plugin, SettingsMenu.Section.EVENTS);
            s.opts = () -> Arrays.asList(
               on("seasons.enabled", false),
               Opt.text("season-name", "NAME_TAG", "seasons.name", "Season {number}").valid(t -> !t.trim().isEmpty()),
               Opt.choice("season-mode", "REPEATER", "seasons.mode", "length", "length", "weekly", "monthly", "date"),
               Opt.text("season-length", "CLOCK", "seasons.length", "30d").valid(Opt.DURATION),
               Opt.text("season-start", "LIME_BANNER", "seasons.start", "").valid(Opt.DATE),
               Opt.text("season-end", "RED_BANNER", "seasons.end-date", "").valid(Opt.DATE),
               Opt.choice("season-ranking", "DIAMOND", "seasons.ranking", "earned", "earned", "balance"),
               Opt.number("season-top", "GOLD_INGOT", "seasons.top-size", 10L, "places").range(1L, 100L),
               Opt.toggle("season-announce", mat("BELL", "NAME_TAG"), "seasons.announce", true),
               Opt.number("season-history", "BOOKSHELF", "seasons.keep-history", 12L, "seasons").range(1L, 500L),
               Opt.choice("season-reset", "TNT", "seasons.reset", "none", "none", "balances", "percent"),
               Opt.percent("season-keep", "CHEST", "seasons.keep-percent", 10.0),
               opener(plugin, "season-rewards"));
            return s;
         case "season-rewards":
            s = new Sub("season-rewards", "NETHER_STAR");
            s.back = sub(plugin, "seasons");
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               for (String place : places(plugin)) {
                  l.add(placeOpener(plugin, place));
               }

               l.add(Opt.action("sr-new", "ANVIL", (g, e) -> plugin.chatInput().ask(g.viewer, "settings.ask-season-place", "", text -> {
                  String n = text.trim();
                  if (!n.matches("\\d{1,3}") || Integer.parseInt(n) < 1) {
                     plugin.lang().send(g.viewer, "settings.name-bad", "{input}", n);
                     g.openLater();
                     return;
                  }

                  ConfigWriter.block(plugin, "config.yml", "seasons.rewards." + n, Arrays.asList("\"" + n + "\":", "  tokens: 0", "  commands: []", "  message: \"\""));
                  plugin.applyConfig();
                  new OptionsMenu(plugin, g.viewer, "sr:" + n).openLater();
               }, g::openLater)));
               l.add(Opt.number("participation-min", "IRON_NUGGET", "seasons.participation.min-earned", 100L, "tokens"));
               l.add(Opt.number("participation-tokens", "GOLD_NUGGET", "seasons.participation.tokens", 50L, "tokens").zeroOff());
               return l;
            };
            return s;
         // ---- missions (quests.yml)
         case "quests":
            s = new Sub("quests", "WRITTEN_BOOK");
            s.status = "enabled";
            s.statusFile = Q;
            s.back = section(plugin, SettingsMenu.Section.REWARDS);
            s.opts = () -> Arrays.asList(
               on("enabled", false).in(Q),
               rotation(plugin, "daily", "CLOCK"),
               rotation(plugin, "weekly", "COMPASS"),
               rotation(plugin, "monthly", mat("RECOVERY_COMPASS", "MAP")),
               opener(plugin, "quest-list"));
            return s;
         case "quest-list":
            s = new Sub("quest-list", "BOOKSHELF");
            s.back = sub(plugin, "quests");
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               org.bukkit.configuration.file.YamlConfiguration y = OptView.file(plugin, Q);
               for (String qid : keys(y, "quests")) {
                  Opt o = opener(plugin, "q:" + qid);
                  o.icon = iconOf(y.getString("quests." + qid + ".icon", "PAPER"), "PAPER");
                  o.status = "quests." + qid + ".enabled";
                  o.file = Q;
                  o.def = true;
                  o.named(y.getString("quests." + qid + ".name", qid));
                  l.add(o);
               }

               l.add(Opt.action("q-new", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-quest", typed -> {
                  String key = typed.toLowerCase(Locale.ROOT);
                  if (OptView.file(plugin, Q).isConfigurationSection("quests." + key)) {
                     new OptionsMenu(plugin, g.viewer, "q:" + key).openLater();
                     return;
                  }

                  ConfigWriter.block(plugin, Q, "quests." + key, Arrays.asList(key + ":", "  name: \"" + typed + "\"", "  description: []", "  icon: PAPER",
                     "  type: kill", "  targets: []", "  amount: 10", "  cycle: daily", "  rewards:", "    tokens: 10", "    commands: []"));
                  plugin.quests().load();
                  new OptionsMenu(plugin, g.viewer, "q:" + key).openLater();
               })));
               return l;
            };
            return s;
         // ---- tokens from mobs, blocks, crops and fishing (drops.yml)
         case "drops":
            s = new Sub("drops", "ROTTEN_FLESH");
            s.status = "enabled";
            s.statusFile = D;
            s.back = section(plugin, SettingsMenu.Section.REWARDS);
            s.opts = () -> Arrays.asList(
               on("enabled", false).in(D),
               opener(plugin, "drop-mobs"),
               opener(plugin, "drop-blocks"),
               opener(plugin, "drop-farming"),
               opener(plugin, "drop-fishing"),
               mapOpt(plugin, "drop-multipliers", "BLAZE_POWDER", D, "multipliers", "\\d+(\\.\\d+)?", "flaretokens.multiplier.", "x"),
               Opt.list("drop-worlds", "GRASS_BLOCK", "disabled-worlds").in(D),
               Opt.toggle("drop-spawners", "SPAWNER", "ignore-spawner-mobs", true).in(D),
               Opt.list("drop-reasons", "EGG", "ignored-spawn-reasons").in(D).valid(t -> t.matches("[A-Za-z_]+")));
            return s;
         case "drop-mobs":
            s = new Sub("drop-mobs", "ZOMBIE_HEAD");
            s.status = "enabled";
            s.statusFile = D;
            s.back = sub(plugin, "drops");
            s.opts = () -> dropList(plugin, "de", "entity", null);
            return s;
         case "drop-blocks":
            s = new Sub("drop-blocks", "DIAMOND_ORE");
            s.status = "blocks.enabled";
            s.statusFile = D;
            s.back = sub(plugin, "drops");
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               l.add(on("blocks.enabled", false).in(D));
               l.add(Opt.toggle("drop-silk", "ENCHANTED_BOOK", "blocks.ignore-silk-touch", true).in(D));
               l.addAll(dropList(plugin, "db", "blocks.list", null));
               return l;
            };
            return s;
         case "drop-farming":
            s = new Sub("drop-farming", "WHEAT");
            s.status = "farming.enabled";
            s.statusFile = D;
            s.back = sub(plugin, "drops");
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               l.add(on("farming.enabled", false).in(D));
               l.addAll(dropList(plugin, "df", "farming.list", null));
               return l;
            };
            return s;
         case "drop-fishing":
            s = new Sub("drop-fishing", "FISHING_ROD");
            s.status = "fishing.enabled";
            s.statusFile = D;
            s.back = sub(plugin, "drops");
            s.opts = () -> Arrays.asList(
               on("fishing.enabled", false).in(D),
               Opt.percent("drop-chance", "RABBIT_FOOT", "fishing.chance", 30.0).in(D),
               Opt.text("drop-amount", "GOLD_NUGGET", "fishing.amount", "1-3").in(D).valid(AMOUNT),
               Opt.lines("drop-actions", "COMMAND_BLOCK", "fishing.actions").in(D));
            return s;
         case "bounty":
            s = new Sub("bounty", "IRON_SWORD");
            s.status = "bounty.enabled";
            s.back = section(plugin, SettingsMenu.Section.EVENTS);
            s.opts = () -> Arrays.asList(
               on("bounty.enabled", false),
               Opt.number("bounty-min", "GOLD_INGOT", "bounty.min-amount", 100L, "tokens").range(1L, Long.MAX_VALUE),
               Opt.number("bounty-max", "GOLD_BLOCK", "bounty.max-amount", 0L, "tokens").zeroOff(),
               Opt.number("bounty-max-total", "DIAMOND_BLOCK", "bounty.max-total", 0L, "tokens").zeroOff(),
               Opt.number("bounty-max-active", "PLAYER_HEAD", "bounty.max-active", 0L, "players").zeroOff().range(0L, 1000L),
               Opt.number("bounty-cooldown", "CLOCK", "bounty.cooldown-seconds", 0L, "seconds").zeroOff(),
               Opt.number("bounty-expire", "COMPASS", "bounty.expire-days", 0L, "days").zeroOff().range(0L, 3650L),
               Opt.percent("bounty-tax", "IRON_INGOT", "bounty.tax-percent", 0.0),
               Opt.toggle("bounty-online", "ENDER_EYE", "bounty.only-online", false),
               Opt.toggle("bounty-announce", "BELL", "bounty.announce", true),
               Opt.toggle("bounty-ip", "TRIPWIRE_HOOK", "bounty.block-same-ip", true),
               Opt.text("bounty-tag", "NAME_TAG", "bounty.tag", " &c☠ {amount}").raw());
            return s;
         case "lottery":
            s = new Sub("lottery", "FIREWORK_STAR");
            s.status = "lottery.enabled";
            s.back = section(plugin, SettingsMenu.Section.EVENTS);
            s.opts = () -> Arrays.asList(
               on("lottery.enabled", false),
               Opt.number("lottery-price", "PAPER", "lottery.ticket-price", 100L, "tokens").range(1L, Long.MAX_VALUE),
               Opt.number("lottery-max", "BOOK", "lottery.max-tickets", 10L, "tickets").range(1L, 100000L),
               Opt.list("lottery-times", "CLOCK", "lottery.draw-times").valid(t -> t.matches("\\d{1,2}:\\d{2}")),
               Opt.number("lottery-players", "PLAYER_HEAD", "lottery.min-players", 2L, "players").range(1L, 1000L),
               Opt.number("lottery-pot", "GOLD_BLOCK", "lottery.start-pot", 0L, "tokens"),
               Opt.percent("lottery-cut", "SHEARS", "lottery.house-cut-percent", 0.0),
               Opt.action("lottery-draw", "FIREWORK_ROCKET", (g, e) -> dev.tmdevelopment.flaretokens.util.Sched.next(g.viewer, () -> {
                  g.viewer.closeInventory();
                  org.bukkit.Bukkit.dispatchCommand(g.viewer, "flaretokens lottery draw");
               })));
            return s;
         // ---- players
         case "top":
            s = new Sub("top", "DIAMOND");
            s.back = section(plugin, SettingsMenu.Section.PLAYERS);
            s.opts = () -> Arrays.asList(
               Opt.action("top-open", "ENDER_EYE", (g, e) -> plugin.menus().openLater(g.viewer, "top", null)),
               Opt.number("top-size", "GOLD_INGOT", "top.size", 10L, "places").range(1L, 100L),
               Opt.number("top-refresh", "CLOCK", "top.refresh-seconds", 60L, "seconds").range(10L, 86400L),
               Opt.toggle("top-hide-zero", "BARRIER", "top.hide-zero", true).after(() -> plugin.tokens().refreshTop()),
               Opt.toggle("top-count-commands", "COMMAND_BLOCK", "top.count-commands", true));
            return s;
         case "history":
            s = new Sub("history", "WRITABLE_BOOK");
            s.status = "history.enabled";
            s.back = section(plugin, SettingsMenu.Section.PLAYERS);
            s.opts = () -> Arrays.asList(
               on("history.enabled", true),
               Opt.number("history-days", "CLOCK", "history.keep-days", 90L, "days").range(1L, 3650L),
               Opt.toggle("history-logs", "BOOK", "logs.transactions", true));
            return s;
         // ---- visuals
         case "toasts":
            s = new Sub("toasts", "GOLD_INGOT");
            s.status = "toasts.enabled";
            s.statusFile = V;
            s.need = Need.TOAST;
            s.back = section(plugin, SettingsMenu.Section.VISUALS);
            s.opts = () -> Arrays.asList(
               on("toasts.enabled", false).in(V),
               Opt.toggle("toast-milestones", "GOLD_BLOCK", "toasts.milestones.enabled", true).in(V)
                  .warn(() -> plugin.visuals().toasts().on() ? null : plugin.lang().raw("gui.opt-common.toasts-off")),
               Opt.action("toast-amounts", "CHEST", (g, e) -> askMilestones(plugin, g)).shown(p -> milestones(plugin)),
               Opt.text("toast-icon", "ITEM_FRAME", "toasts.milestones.icon", "GOLD_INGOT").in(V).valid(Opt.MATERIAL),
               Opt.choice("toast-frame", "PAINTING", "toasts.milestones.frame", "goal", "task", "goal", "challenge").in(V),
               Opt.text("toast-text", "NAME_TAG", "toasts.milestones.text", "").in(V),
               Opt.text("toast-header", "OAK_SIGN", "toasts.header.text", "").in(V).packLang(),
               Opt.choice("toast-header-frame", mat("GLOW_ITEM_FRAME", "ARMOR_STAND"), "toasts.header.frame", "goal", "task", "goal", "challenge").in(V),
               opener(plugin, "toast-daily"),
               Opt.action("toast-test", "ENDER_EYE", (g, e) -> {
                  if (!plugin.visuals().toasts().on()) {
                     plugin.lang().send(g.viewer, "visuals.toast-off");
                     return;
                  }

                  plugin.visuals().toasts().show(g.viewer, plugin.visuals().config().getString("toasts.milestones.icon", "GOLD_INGOT"),
                     plugin.visuals().config().getString("toasts.milestones.text", "&#FFC83DYou have {milestone} tokens"),
                     plugin.visuals().config().getString("toasts.milestones.frame", "goal"), "{milestone}", "1,000", "{balance}", "1,000");
               }).need(Need.TOAST));
            return s;
         case "tooltips":
            s = new Sub("tooltips", "PAINTING");
            s.status = "tooltips.enabled";
            s.statusFile = V;
            s.need = Need.TOOLTIP;
            s.pack = true;
            s.back = section(plugin, SettingsMenu.Section.VISUALS);
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               l.add(on("tooltips.enabled", false).in(V));
               l.add(Opt.choice("tip-players", "PLAYER_HEAD", "tooltips.players-have-pack", "auto", "auto", "always").in(V));
               ConfigurationSection styles = plugin.visuals().config().getConfigurationSection("tooltips.styles");
               if (styles != null) {
                  for (String name : styles.getKeys(false)) {
                     if (l.size() < 19) {
                        l.add(opener(plugin, "tip:" + name));
                     }
                  }
               }

               l.add(Opt.action("tip-new", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-style-name", name -> {
                  copyStyle(plugin, "tooltips.styles", "cheque", name);
                  new OptionsMenu(plugin, g.viewer, "tip:" + name).openLater();
               })));
               l.add(packFiles(plugin));
               return l;
            };
            return s;
         case "dialogs":
            s = new Sub("dialogs", "WRITABLE_BOOK");
            s.status = "dialogs.enabled";
            s.statusFile = V;
            s.need = Need.DIALOG;
            s.back = section(plugin, SettingsMenu.Section.VISUALS);
            s.opts = () -> Arrays.asList(
               on("dialogs.enabled", false).in(V),
               opener(plugin, "dialog-pay"),
               opener(plugin, "dialog-buy"),
               Opt.action("dialog-try", "ENDER_EYE", (g, e) -> {
                  if (!plugin.visuals().flows().pay(g.viewer, null)) {
                     plugin.lang().send(g.viewer, "settings.dialog-off");
                  }
               }).need(Need.DIALOG));
            return s;
         case "dialog-pay":
         case "dialog-buy":
            return dialog(plugin, id.substring(7));
         case "leaderboards":
            s = new Sub("leaderboards", "ITEM_FRAME");
            s.status = "leaderboards.enabled";
            s.statusFile = V;
            s.need = Need.DISPLAY;
            s.back = section(plugin, SettingsMenu.Section.VISUALS);
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               l.add(on("leaderboards.enabled", false).in(V));
               l.add(Opt.number("lb-refresh", "CLOCK", "leaderboards.refresh-seconds", 30L, "seconds").range(5L, 3600L).in(V));
               for (String st : styles(plugin, "leaderboards")) {
                  if (l.size() < 9) {
                     l.add(opener(plugin, "lbs:" + st));
                  }
               }

               l.add(Opt.action("lbs-new", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-style-name", name -> {
                  copyStyle(plugin, "leaderboards.styles", "default", name);
                  new OptionsMenu(plugin, g.viewer, "lbs:" + name).openLater();
               })));
               for (String b : plugin.visuals().boards().ids("leaderboards")) {
                  if (l.size() < 20) {
                     l.add(byRanking(opener(plugin, "lb:" + b), plugin.visuals().config().getString("leaderboards.boards." + b + ".ranking", "balance")));
                  }
               }

               l.add(Opt.action("lb-new", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-board-name", name -> {
                  g.viewer.performCommand("flaretokens leaderboard create " + name);
                  new OptionsMenu(plugin, g.viewer, "leaderboards").openLater();
               })));
               return l;
            };
            return s;
         case "podiums":
            s = new Sub("podiums", "ARMOR_STAND");
            s.status = "podiums.enabled";
            s.statusFile = V;
            s.need = Need.MANNEQUIN;
            s.back = section(plugin, SettingsMenu.Section.VISUALS);
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               l.add(on("podiums.enabled", false).in(V));
               for (String st : styles(plugin, "podiums")) {
                  if (l.size() < 8) {
                     l.add(opener(plugin, "pds:" + st));
                  }
               }

               l.add(Opt.action("pds-new", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-style-name", name -> {
                  copyStyle(plugin, "podiums.styles", "default", name);
                  new OptionsMenu(plugin, g.viewer, "pds:" + name).openLater();
               })));
               for (String b : plugin.visuals().boards().ids("podiums")) {
                  if (l.size() < 20) {
                     l.add(byRanking(opener(plugin, "pd:" + b), plugin.visuals().config().getString("podiums.boards." + b + ".ranking", "balance")));
                  }
               }

               l.add(Opt.action("pd-new", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-podium-name", name -> {
                  g.viewer.performCommand("flaretokens podium create " + name);
                  new OptionsMenu(plugin, g.viewer, "podiums").openLater();
               })));
               return l;
            };
            return s;
         // ---- system
         case "auto-install":
            s = new Sub("auto-install", "DISPENSER");
            s.status = "auto-install.enabled";
            s.back = section(plugin, SettingsMenu.Section.SYSTEM);
            s.opts = () -> Arrays.asList(
               on("auto-install.enabled", false),
               Opt.toggle("install-papi", "PAPER", "auto-install.plugins.PlaceholderAPI.enabled", true),
               Opt.toggle("install-vault", "GOLD_INGOT", "auto-install.plugins.Vault.enabled", false));
            return s;
         case "storage":
            s = new Sub("storage", mat("BARREL", "CHEST"));
            s.back = section(plugin, SettingsMenu.Section.SYSTEM);
            s.opts = () -> Arrays.asList(
               Opt.text("storage-table", "NAME_TAG", "storage.table", "flaretokens").raw().valid(t -> t.matches("[A-Za-z0-9_]{1,48}")).restart(),
               Opt.number("storage-refresh", "CLOCK", "storage.refresh-seconds", 60L, "seconds").range(0L, 3600L),
               Opt.text("mysql-host", "COMPASS", "storage.mysql.host", "localhost").valid(t -> !t.trim().isEmpty()).restart(),
               Opt.number("mysql-port", "IRON_DOOR", "storage.mysql.port", 3306L, "").range(1L, 65535L).plain().restart(),
               Opt.text("mysql-database", "BOOKSHELF", "storage.mysql.database", "minecraft").valid(t -> !t.trim().isEmpty()).restart(),
               Opt.text("mysql-user", "PLAYER_HEAD", "storage.mysql.username", "root").valid(t -> !t.trim().isEmpty()).restart(),
               Opt.secret("mysql-password", "TRIPWIRE_HOOK", "storage.mysql.password").restart(),
               Opt.text("mysql-flags", "COMPARATOR", "storage.mysql.flags", "useSSL=false&characterEncoding=utf8").raw().restart());
            return s;
         case "network":
            s = new Sub("network", "ENDER_EYE");
            s.back = section(plugin, SettingsMenu.Section.SYSTEM);
            s.opts = () -> Arrays.asList(
               Opt.text("server-name", "NAME_TAG", "network.server-name", "").valid(t -> t.matches("[A-Za-z0-9_-]{0,32}")),
               Opt.number("network-sync", "CLOCK", "network.sync-seconds", 1L, "seconds").range(1L, 300L),
               Opt.toggle("network-notify", mat("BELL", "NAME_TAG"), "network.notify-changes", true));
            return s;
         case "discord":
            s = new Sub("discord", "LIGHT_BLUE_DYE");
            s.status = "discord.enabled";
            s.back = section(plugin, SettingsMenu.Section.SYSTEM);
            s.opts = () -> Arrays.asList(
               on("discord.enabled", false),
               Opt.secret("discord-webhook", "TRIPWIRE_HOOK", "discord.webhook-url").valid(t -> t.isEmpty() || t.matches("(?i)https://(\\w+\\.)?discord(app)?\\.com/api/webhooks/\\S+")),
               Opt.text("discord-name", "NAME_TAG", "discord.username", "FlareTokens"),
               Opt.text("discord-color", "PURPLE_DYE", "discord.color", "#B57BFF").valid(Opt.COLOR_REQUIRED),
               Opt.toggle("discord-sale", "EMERALD", "discord.sale", true),
               Opt.toggle("discord-booster", "BLAZE_POWDER", "discord.booster", true),
               Opt.number("discord-min", "GOLD_INGOT", "discord.purchase-min", 1000L, "tokens").zeroOff());
            return s;
         default:
            return null;
      }
   }

   private static Opt packFiles(FlareTokens plugin) {
      return Opt.action("pack-files", "CHEST", (g, e) -> new VisualsCommand(plugin).pack(g.viewer));
   }

   static Opt packFilesItem(FlareTokens plugin) {
      return packFiles(plugin);
   }

   private static Sub dialog(FlareTokens plugin, String which) {
      String b = "dialogs." + which + ".";
      Sub s = new Sub("dialog-" + which, which.equals("pay") ? "EMERALD" : "CHEST");
      s.status = b + "enabled";
      s.statusFile = V;
      s.need = Need.DIALOG;
      s.back = sub(plugin, "dialogs");
      s.opts = () -> {
         List<Opt> l = new ArrayList<>();
         l.add(on(b + "enabled", true).in(V));
         l.add(Opt.text("d-title", "NAME_TAG", b + "title", "").in(V));
         if (!which.equals("pay")) {
            l.add(Opt.toggle("d-show-item", "ITEM_FRAME", b + "show-item", true).in(V));
            l.add(Opt.lines("d-item-text", "PAPER", b + "item-text").in(V));
         }

         l.add(Opt.lines("d-body", "BOOK", b + "body").in(V));
         l.add(Opt.number("d-width", "IRON_BARS", b + "width", 240L, "pixels").range(100L, 1024L).in(V));
         if (which.equals("pay")) {
            l.add(Opt.text("d-player-label", "PLAYER_HEAD", b + "player-label", "").in(V));
            l.add(Opt.text("d-amount-label", "GOLD_NUGGET", b + "amount-label", "").in(V));
            l.add(Opt.choice("d-amount-input", "LEVER", b + "amount-input", "auto", "auto", "slider", "box").in(V));
            l.add(Opt.text("d-slider-max", "GOLD_BLOCK", b + "slider-max", "balance").in(V).valid(t -> t.equalsIgnoreCase("balance") || dev.tmdevelopment.flaretokens.util.Num.parse(t) > 0L));
            l.add(Opt.number("d-slider-step", "REPEATER", b + "slider-step", 1L, "tokens").range(1L, 1000000L).in(V));
            l.add(Opt.text("d-start", "CLOCK", b + "start-amount", "10%").in(V).valid(t -> t.matches("\\d+%?")));
            l.add(Opt.text("d-yes", "LIME_DYE", b + "send", "").in(V));
            l.add(Opt.text("d-yes-tooltip", "PAPER", b + "send-tooltip", "").in(V));
            l.add(Opt.text("d-no", "RED_DYE", b + "cancel", "").in(V));
         } else {
            l.add(Opt.text("d-yes", "LIME_DYE", b + "confirm", "").in(V));
            l.add(Opt.text("d-yes-tooltip", "PAPER", b + "confirm-tooltip", "").in(V));
            l.add(Opt.text("d-no", "RED_DYE", b + "cancel", "").in(V));
            l.add(Opt.text("d-no-tooltip", "PAPER", b + "cancel-tooltip", "").in(V));
         }

         l.add(Opt.number("d-button-width", "STONE_BUTTON", b + "button-width", 150L, "pixels").range(40L, 1024L).in(V));
         l.add(Opt.toggle("d-escape", "BARRIER", b + "close-with-escape", true).in(V));
         return l;
      };
      return s;
   }

   /** Submenus of a board, a podium or a style: the name is in the id. */
   private static Sub dynamic(FlareTokens plugin, String kind, String name) {
      Sub s;
      switch (kind) {
         case "tip": {
            String b = "tooltips.styles." + name + ".";
            s = new Sub("tip-style", "PAINTING");
            s.name = name;
            s.need = Need.TOOLTIP;
            s.pack = true;
            s.back = sub(plugin, "tooltips");
            s.opts = () -> Arrays.asList(
               Opt.text("tip-bg-top", "PURPLE_STAINED_GLASS", b + "background-top", "#2A0C45").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.text("tip-bg-bottom", "BLACK_STAINED_GLASS", b + "background-bottom", "#160528").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.number("tip-opacity", "GLASS", b + "opacity", 96L, "percent").range(0L, 100L).in(V),
               Opt.text("tip-border-top", "GOLD_INGOT", b + "border-top", "#FFD75A").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.text("tip-border-bottom", "GOLD_NUGGET", b + "border-bottom", "#E3B039").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.number("tip-border-width", "IRON_BARS", b + "border-width", 1L, "pixels").range(1L, 3L).in(V),
               Opt.text("tip-inner", "RED_DYE", b + "inner-line", "").in(V).valid(Opt.COLOR),
               Opt.number("tip-inner-opacity", "WHITE_STAINED_GLASS", b + "inner-opacity", 67L, "percent").range(0L, 100L).in(V),
               Opt.text("tip-corners", "GLOWSTONE_DUST", b + "corners", "").in(V).valid(Opt.COLOR),
               Opt.action("tip-try", "PAPER", (g, e) -> {
                  if (!plugin.visuals().config().getBoolean("tooltips.enabled", false)) {
                     plugin.lang().send(g.viewer, "visuals.tooltips-off");
                     return;
                  }

                  org.bukkit.entity.Player before = dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(g.viewer);
                  org.bukkit.inventory.ItemStack sample;
                  try {
                     sample = dev.tmdevelopment.flaretokens.util.ItemSpec.simple("PAPER",
                        plugin.lang().raw("gui.opt.tip-try.sample").replace("{style}", name), plugin.lang().lines("gui.opt.tip-try.sample-lore"))
                        .tooltipStyle(name).buildReal(x -> x);
                  } finally {
                     dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(before);
                  }
                  g.viewer.getInventory().addItem(sample);
               }).need(Need.TOOLTIP),
               packFiles(plugin),
               Opt.action("tip-delete", "TNT", (g, e) -> confirmDelete(plugin, g, name, () -> {
                  ConfigWriter.block(plugin, V, "tooltips.styles." + name, null);
                  plugin.visuals().load();
                  new OptionsMenu(plugin, g.viewer, "tooltips").openLater();
               }, () -> new OptionsMenu(plugin, g.viewer, "tip:" + name).openLater())));
            return s;
         }
         case "q": {
            String b = "quests." + name + ".";
            org.bukkit.configuration.file.YamlConfiguration y = OptView.file(plugin, Q);
            s = new Sub("q-one", iconOf(y.getString(b + "icon", "PAPER"), "PAPER"));
            s.name = y.getString(b + "name", name);
            s.status = b + "enabled";
            s.statusFile = Q;
            s.back = sub(plugin, "quest-list");
            s.opts = () -> Arrays.asList(
               Opt.toggle("on", "LIME_DYE", b + "enabled", true).in(Q),
               Opt.text("q-name", "NAME_TAG", b + "name", name).in(Q).valid(t -> !t.trim().isEmpty()),
               Opt.lines("q-description", "BOOK", b + "description").in(Q),
               Opt.text("q-icon", "ITEM_FRAME", b + "icon", "PAPER").in(Q).valid(ICON),
               Opt.choice("q-type", "DIAMOND_SWORD", b + "type", "kill", dev.tmdevelopment.flaretokens.feature.Quests.TYPES.toArray(new String[0])).in(Q).labels("gui.opt.q-type.choice"),
               Opt.list("q-targets", "TARGET", b + "targets").in(Q).valid(t -> t.matches("[A-Za-z0-9_:]+")).after(() -> {
                  if (OptView.file(plugin, Q).contains(b + "target")) {
                     ConfigWriter.block(plugin, Q, b + "target", null);
                     plugin.quests().load();
                  }
               }),
               Opt.number("q-amount", "REPEATER", b + "amount", 1L, "times").range(1L, 1000000000L).in(Q),
               Opt.choice("q-cycle", "CLOCK", b + "cycle", "daily", dev.tmdevelopment.flaretokens.feature.Quests.CYCLES.toArray(new String[0])).in(Q).labels("gui.opt.q-cycle.choice"),
               Opt.number("q-tokens", "GOLD_INGOT", b + "rewards.tokens", 0L, "tokens").in(Q),
               Opt.lines("q-commands", "COMMAND_BLOCK", b + "rewards.commands").in(Q),
               Opt.text("q-message", "OAK_SIGN", b + "rewards.message", "").in(Q),
               Opt.choice("q-claim", "HOPPER", b + "claim", "auto", "auto", "click").in(Q).labels("gui.opt.q-claim.choice"),
               Opt.list("q-worlds", "GRASS_BLOCK", b + "worlds").in(Q),
               Opt.text("q-permission", "IRON_DOOR", b + "permission", "").in(Q).valid(t -> t.trim().isEmpty() || t.trim().matches("[A-Za-z0-9_.*-]+")),
               Opt.action("q-delete", "TNT", (g, e) -> confirmDelete(plugin, g, Text_plain(s.name), () -> {
                  ConfigWriter.block(plugin, Q, "quests." + name, null);
                  plugin.quests().load();
                  new OptionsMenu(plugin, g.viewer, "quest-list").openLater();
               }, () -> new OptionsMenu(plugin, g.viewer, "q:" + name).openLater())));
            return s;
         }
         case "de":
         case "db":
         case "df": {
            String parent = kind.equals("de") ? "entity" : (kind.equals("db") ? "blocks.list" : "farming.list");
            String list = kind.equals("de") ? "drop-mobs" : (kind.equals("db") ? "drop-blocks" : "drop-farming");
            String b = parent + "." + name + ".";
            s = new Sub("drop-one", dropIcon(kind, name));
            s.name = pretty(name);
            s.back = sub(plugin, list);
            s.opts = () -> Arrays.asList(
               Opt.percent("drop-chance", "RABBIT_FOOT", b + "chance", 100.0).in(D),
               Opt.text("drop-amount", "GOLD_NUGGET", b + "amount", "1").in(D).valid(AMOUNT),
               Opt.lines("drop-actions", "COMMAND_BLOCK", b + "actions").in(D),
               Opt.action("drop-delete", "TNT", (g, e) -> confirmDelete(plugin, g, s.name, () -> {
                  ConfigWriter.block(plugin, D, parent + "." + name, null);
                  plugin.drops().load();
                  new OptionsMenu(plugin, g.viewer, list).openLater();
               }, () -> new OptionsMenu(plugin, g.viewer, kind + ":" + name).openLater())));
            return s;
         }
         case "sr": {
            String b = "seasons.rewards." + name + ".";
            s = new Sub("sr-place", placeIcon(name));
            s.name = placeName(plugin, name);
            s.back = sub(plugin, "season-rewards");
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               l.add(Opt.number("sr-tokens", "GOLD_INGOT", b + "tokens", 0L, "tokens"));
               l.add(Opt.lines("sr-commands", "COMMAND_BLOCK", b + "commands"));
               l.add(Opt.text("sr-message", "OAK_SIGN", b + "message", ""));
               if (!name.equals("default")) {
                  l.add(Opt.action("sr-delete", "TNT", (g, e) -> confirmDelete(plugin, g, s.name, () -> {
                     ConfigWriter.block(plugin, "config.yml", "seasons.rewards." + name, null);
                     plugin.applyConfig();
                     new OptionsMenu(plugin, g.viewer, "season-rewards").openLater();
                  }, () -> new OptionsMenu(plugin, g.viewer, "sr:" + name).openLater())));
               }

               return l;
            };
            return s;
         }
         case "dm": {
            String b = "daily.milestones." + name + ".";
            s = new Sub("dm-day", "CAKE");
            s.name = plugin.lang().raw("gui.opt-common.day").replace("{n}", name);
            s.back = sub(plugin, "daily-milestones");
            s.opts = () -> Arrays.asList(
               Opt.lines("dm-actions", "COMMAND_BLOCK", b + "actions"),
               Opt.toggle("dm-broadcast", mat("BELL", "NAME_TAG"), b + "broadcast", false),
               dayToast(plugin, name).named(null),
               Opt.text("dm-toast-text", "NAME_TAG", b + "toast-text", "").need(Need.TOAST),
               Opt.action("dm-delete", "TNT", (g, e) -> confirmDelete(plugin, g, s.name, () -> {
                  ConfigWriter.block(plugin, "config.yml", "daily.milestones." + name, null);
                  plugin.applyConfig();
                  new OptionsMenu(plugin, g.viewer, "daily-milestones").openLater();
               }, () -> new OptionsMenu(plugin, g.viewer, "dm:" + name).openLater())));
            return s;
         }
         case "lbs":
         case "pds": {
            boolean lb = kind.equals("lbs");
            String parent = lb ? "leaderboards" : "podiums";
            s = new Sub(lb ? "lb-style" : "pd-style", "PAINTING");
            s.name = name;
            s.need = lb ? Need.DISPLAY : Need.MANNEQUIN;
            s.back = sub(plugin, parent);
            s.opts = () -> {
               List<Opt> l = new ArrayList<>();
               if (lb) {
                  l.add(opener(plugin, "lbs-look:" + name));
                  l.add(opener(plugin, "lbs-text:" + name));
                  l.add(opener(plugin, "lbs-color:" + name));
               } else {
                  l.add(opener(plugin, "pds-look:" + name));
                  l.add(opener(plugin, "pds-text:" + name));
               }

               l.add(Opt.action("style-copy", "ANVIL", (g, e) -> askName(plugin, g, "settings.ask-style-name", to -> {
                  copyStyle(plugin, parent + ".styles", name, to);
                  new OptionsMenu(plugin, g.viewer, kind + ":" + to).openLater();
               })));
               if (!name.equals("default")) {
                  l.add(Opt.action("style-delete", "TNT", (g, e) -> confirmDelete(plugin, g, name, () -> {
                     ConfigWriter.block(plugin, V, parent + ".styles." + name, null);
                     plugin.visuals().load();
                     new OptionsMenu(plugin, g.viewer, parent).openLater();
                  }, () -> new OptionsMenu(plugin, g.viewer, kind + ":" + name).openLater())));
               }

               return l;
            };
            return s;
         }
         case "lbs-look": {
            String b = "leaderboards.styles." + name + ".";
            s = new Sub("lbs-look", "PAINTING");
            s.need = Need.DISPLAY;
            s.back = sub(plugin, "lbs:" + name);
            s.opts = () -> Arrays.asList(
               Opt.choice("lb-layout", "ITEM_FRAME", b + "layout", "columns", "columns", "lines").in(V),
               Opt.decimal("lb-scale", "SLIME_BALL", b + "scale", 1.4, 6.0, "times").in(V),
               Opt.choice("lb-billboard", "COMPASS", b + "billboard", "fixed", "fixed", "vertical", "center").in(V),
               Opt.text("lb-background", "PURPLE_STAINED_GLASS", b + "background", "#220B3D").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.number("lb-opacity", "GLASS", b + "background-opacity", 100L, "percent").range(0L, 100L).in(V),
               Opt.text("lb-border", "GOLD_INGOT", b + "border", "#D9A02A").in(V).valid(Opt.COLOR),
               Opt.number("lb-border-size", "IRON_BARS", b + "border-size", 3L, "pixels").range(1L, 8L).in(V),
               Opt.text("lb-separator", "STRING", b + "separator", "#B46CFF").in(V).valid(Opt.COLOR),
               Opt.toggle("lb-shadow", "BLACK_DYE", b + "shadow", true).in(V),
               Opt.toggle("lb-through", "ENDER_EYE", b + "see-through", false).in(V),
               Opt.decimal("lb-range", "SPYGLASS".equals(mat("SPYGLASS", "COMPASS")) ? "SPYGLASS" : "COMPASS", b + "view-range", 1.0, 10.0, "times").in(V),
               Opt.number("lb-padding", "WHITE_CARPET", b + "padding", 8L, "pixels").range(0L, 40L).in(V));
            return s;
         }
         case "lbs-text": {
            String b = "leaderboards.styles." + name + ".";
            s = new Sub("lbs-text", "OAK_SIGN");
            s.need = Need.DISPLAY;
            s.back = sub(plugin, "lbs:" + name);
            s.opts = () -> Arrays.asList(
               Opt.lines("lb-header", "NAME_TAG", b + "header").in(V),
               Opt.lines("lb-footer", "PAPER", b + "footer").in(V),
               Opt.text("lb-rank", "GOLD_NUGGET", b + "rank", "#{rank}").in(V),
               Opt.text("lb-name", "PLAYER_HEAD", b + "name", "{name}").in(V),
               Opt.text("lb-amount", "GOLD_INGOT", b + "amount", "").in(V),
               Opt.choice("lb-amount-format", "COMPARATOR", b + "amount-format", "full", "full", "short").in(V),
               Opt.text("lb-empty", "GRAY_DYE", b + "empty", "&8—").in(V),
               Opt.text("lb-line", "BOOK", b + "line-format", "").in(V),
               Opt.number("lb-bold", "ANVIL", b + "bold-top", 3L, "places").range(0L, 30L).in(V));
            return s;
         }
         case "lbs-color": {
            String b = "leaderboards.styles." + name + ".";
            s = new Sub("lbs-color", "MAGENTA_DYE");
            s.need = Need.DISPLAY;
            s.back = sub(plugin, "lbs:" + name);
            s.opts = () -> Arrays.asList(
               Opt.list("lb-rank-colors", "GOLD_INGOT", b + "rank-colors").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.text("lb-other-rank", "IRON_NUGGET", b + "other-rank-color", "#A898C0").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.list("lb-name-colors", "PLAYER_HEAD", b + "name-colors").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.text("lb-other-name", "WHITE_DYE", b + "other-name-color", "#FFFFFF").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.number("lb-gap-name", "WHITE_CARPET", b + "gap-name", 7L, "pixels").range(0L, 60L).in(V),
               Opt.number("lb-gap-amount", "LIGHT_GRAY_CARPET", b + "gap-amount", 14L, "pixels").range(0L, 60L).in(V),
               Opt.number("lb-gap-groups", "GRAY_CARPET", b + "gap-groups", 24L, "pixels").range(0L, 120L).in(V));
            return s;
         }
         case "pds-look": {
            String b = "podiums.styles." + name + ".";
            s = new Sub("pds-look", "ARMOR_STAND");
            s.need = Need.MANNEQUIN;
            s.back = sub(plugin, "pds:" + name);
            s.opts = () -> Arrays.asList(
               Opt.choice("pd-statue", "ARMOR_STAND", b + "statue", "auto", "auto", "armor-stand").in(V),
               Opt.text("pd-title", "NAME_TAG", b + "title.text", "").in(V),
               Opt.decimal("pd-title-height", "LADDER", b + "title.height", 3.6, 30.0, "blocks").in(V),
               Opt.decimal("pd-title-scale", "SLIME_BALL", b + "title.scale", 1.8, 6.0, "times").in(V),
               Opt.decimal("pd-label-height", "SCAFFOLDING".equals(mat("SCAFFOLDING", "X")) ? "SCAFFOLDING" : "OAK_FENCE", b + "label.height", 2.1, 10.0, "blocks").in(V),
               Opt.decimal("pd-label-scale", "MAGMA_CREAM", b + "label.scale", 1.15, 6.0, "times").in(V),
               Opt.text("pd-label-background", "PURPLE_STAINED_GLASS", b + "label.background", "#220B3D").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.number("pd-label-opacity", "GLASS", b + "label.background-opacity", 70L, "percent").range(0L, 100L).in(V),
               Opt.toggle("pd-label-shadow", "BLACK_DYE", b + "label.shadow", true).in(V),
               Opt.choice("pd-empty", "GRAY_DYE", b + "empty-place", "hide", "hide", "steve").in(V),
               Opt.list("pd-armor", "LEATHER_CHESTPLATE", b + "armor-stand.armor-colors").in(V).valid(Opt.COLOR),
               Opt.list("pd-hands", "GOLDEN_SWORD", b + "hand-items").in(V).valid(t -> t.isEmpty() || t.equals("-") || Opt.MATERIAL.test(t)));
            return s;
         }
         case "pds-text": {
            String b = "podiums.styles." + name + ".";
            s = new Sub("pds-text", "OAK_SIGN");
            s.need = Need.MANNEQUIN;
            s.back = sub(plugin, "pds:" + name);
            s.opts = () -> Arrays.asList(
               Opt.lines("pd-label-lines", "NAME_TAG", b + "label.lines").in(V),
               Opt.lines("pd-empty-label", "GRAY_DYE", b + "empty-label").in(V),
               Opt.list("pd-rank-colors", "GOLD_INGOT", b + "rank-colors").in(V).valid(Opt.COLOR_REQUIRED),
               Opt.text("pd-other-rank", "IRON_NUGGET", b + "other-rank-color", "#A898C0").in(V).valid(Opt.COLOR_REQUIRED));
            return s;
         }
         case "lb": {
            String b = "leaderboards.boards." + name + ".";
            s = new Sub("lb-board", "ITEM_FRAME");
            s.name = name;
            s.status = b + "enabled";
            s.statusFile = V;
            s.need = Need.DISPLAY;
            s.back = sub(plugin, "leaderboards");
            s.opts = () -> Arrays.asList(
               on(b + "enabled", true).in(V),
               Opt.choice("board-ranking", "DIAMOND", b + "ranking", "balance", "balance", "daily", "yesterday", "weekly", "last-week", "monthly", "last-month", "yearly", "last-year", "alltime", "season").in(V).after(() -> plugin.visuals().boards().redraw(name)),
               Opt.number("board-size", "GOLD_INGOT", b + "size", 10L, "places").range(1L, 100L).in(V).after(() -> plugin.visuals().boards().redraw(name)),
               Opt.choice("board-style", "PAINTING", b + "style", "default", styles(plugin, "leaderboards")).in(V).after(() -> plugin.visuals().boards().redraw(name)),
               Opt.choice("board-columns", "BOOKSHELF", b + "columns", "auto", "auto", "1", "2", "3", "4").in(V).after(() -> plugin.visuals().boards().redraw(name)),
               Opt.action("board-move", "ENDER_PEARL", (g, e) -> {
                  g.viewer.performCommand("flaretokens leaderboard move " + name);
                  g.openLater();
               }),
               Opt.action("board-tp", "COMPASS", (g, e) -> teleport(g.viewer, plugin.visuals().config().getString(b + "location", ""))),
               Opt.action("board-delete", "TNT", (g, e) -> confirmDelete(plugin, g, name, () -> {
                  g.viewer.performCommand("flaretokens leaderboard delete " + name);
                  new OptionsMenu(plugin, g.viewer, "leaderboards").openLater();
               }, () -> new OptionsMenu(plugin, g.viewer, "lb:" + name).openLater())));
            return s;
         }
         case "pd": {
            String b = "podiums.boards." + name + ".";
            s = new Sub("pd-board", "ARMOR_STAND");
            s.name = name;
            s.status = b + "enabled";
            s.statusFile = V;
            s.need = Need.MANNEQUIN;
            s.back = sub(plugin, "podiums");
            s.opts = () -> Arrays.asList(
               on(b + "enabled", true).in(V),
               Opt.choice("board-ranking", "DIAMOND", b + "ranking", "balance", "balance", "daily", "yesterday", "weekly", "last-week", "monthly", "last-month", "yearly", "last-year", "alltime", "season").in(V).after(() -> plugin.visuals().boards().redraw(name)),
               Opt.choice("board-style", "PAINTING", b + "style", "default", styles(plugin, "podiums")).in(V).after(() -> plugin.visuals().boards().redraw(name)),
               Opt.action("pd-place", "ARMOR_STAND", (g, e) -> askName(plugin, g, "settings.ask-place", place -> {
                  g.viewer.performCommand("flaretokens podium place " + name + " " + place);
                  new OptionsMenu(plugin, g.viewer, "pd:" + name).openLater();
               })).shown(p -> places(plugin, name)),
               Opt.action("pd-tool", "BLAZE_ROD", (g, e) -> {
                  dev.tmdevelopment.flaretokens.util.Sched.next(g.viewer, () -> g.viewer.closeInventory());
                  new VisualsCommand(plugin).tool(g.viewer, name);
               }),
               Opt.action("pd-unplace", "SHEARS", (g, e) -> askName(plugin, g, "settings.ask-place", place -> {
                  g.viewer.performCommand("flaretokens podium unplace " + name + " " + place);
                  new OptionsMenu(plugin, g.viewer, "pd:" + name).openLater();
               })),
               Opt.action("pd-title-here", "NAME_TAG", (g, e) -> {
                  g.viewer.performCommand("flaretokens podium title " + name);
                  g.openLater();
               }),
               Opt.action("pd-title-auto", "LADDER", (g, e) -> {
                  g.viewer.performCommand("flaretokens podium title " + name + " auto");
                  g.openLater();
               }),
               Opt.action("board-tp", "COMPASS", (g, e) -> teleport(g.viewer, plugin.visuals().config().getString(b + "places.1", ""))),
               Opt.action("board-delete", "TNT", (g, e) -> confirmDelete(plugin, g, name, () -> {
                  g.viewer.performCommand("flaretokens podium delete " + name);
                  new OptionsMenu(plugin, g.viewer, "podiums").openLater();
               }, () -> new OptionsMenu(plugin, g.viewer, "pd:" + name).openLater())));
            return s;
         }
         default:
            return null;
      }
   }

   /** Boards of the list told apart by what they count. */
   private static Opt byRanking(Opt o, String ranking) {
      switch (ranking == null ? "" : ranking) {
         case "daily":
            o.icon = "SUNFLOWER";
            break;
         case "weekly":
            o.icon = "CLOCK";
            break;
         case "monthly":
            o.icon = "FILLED_MAP";
            break;
         case "season":
            o.icon = "NETHER_STAR";
            break;
         default:
            o.icon = "GOLD_BLOCK";
      }

      return o;
   }

   /** The days with a milestone of the daily reward, in order. */
   private static List<String> days(FlareTokens plugin) {
      ConfigurationSection m = plugin.getConfig().getConfigurationSection("daily.milestones");
      List<String> out = new ArrayList<>();
      if (m != null) {
         out.addAll(m.getKeys(false));
      }

      out.sort((x, y) -> {
         try {
            return Integer.compare(Integer.parseInt(x.trim()), Integer.parseInt(y.trim()));
         } catch (NumberFormatException e) {
            return x.compareTo(y);
         }
      });
      return out;
   }

   /** The toast of one milestone day: one switch, shown in the daily reward and in the toasts. */
   private static Opt dayToast(FlareTokens plugin, String day) {
      return Opt.toggle("dm-toast", "CLOCK", "daily.milestones." + day + ".toast", false).count(day)
         .named(plugin.lang().raw("gui.opt-common.day").replace("{n}", day))
         .need(Need.TOAST)
         .warn(() -> plugin.visuals().toasts().on() ? null : plugin.lang().raw("gui.opt-common.toasts-off"))
         .after(() -> plugin.visuals().toasts().prepare());
   }

   private static String[] styles(FlareTokens plugin, String kind) {
      ConfigurationSection st = plugin.visuals().config().getConfigurationSection(kind + ".styles");
      List<String> names = st == null ? new ArrayList<String>() : new ArrayList<>(st.getKeys(false));
      if (names.isEmpty()) {
         names.add("default");
      }

      return names.toArray(new String[0]);
   }

   private static String places(FlareTokens plugin, String id) {
      ConfigurationSection p = plugin.visuals().config().getConfigurationSection("podiums.boards." + id + ".places");
      return p == null || p.getKeys(false).isEmpty() ? "-" : String.join(", ", p.getKeys(false));
   }

   private static void teleport(Player p, String place) {
      Location l = Boards.place(place);
      if (l != null) {
         dev.tmdevelopment.flaretokens.util.Sched.next(p, () -> {
            p.closeInventory();
            try {
               p.getClass().getMethod("teleportAsync", Location.class).invoke(p, l);
            } catch (Throwable e) {
               p.teleport(l);
            }
         });
      }
   }

   private static String Text_plain(String s) {
      return s == null ? "" : s.replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "");
   }

   /** a material, head:Name or texture:value */
   private static final java.util.function.Predicate<String> ICON = t -> {
      String v = t.trim();
      return v.toLowerCase(Locale.ROOT).startsWith("head:") || v.toLowerCase(Locale.ROOT).startsWith("texture:") || org.bukkit.Material.matchMaterial(v) != null;
   };

   /** The item a menu can show for a value of icon: (heads become a player head). */
   static String iconOf(String icon, String fallback) {
      if (icon == null) {
         return fallback;
      }

      String v = icon.trim();
      if (v.toLowerCase(Locale.ROOT).startsWith("head:") || v.toLowerCase(Locale.ROOT).startsWith("texture:")) {
         return "PLAYER_HEAD";
      }

      org.bukkit.Material m = org.bukkit.Material.matchMaterial(v);
      return dev.tmdevelopment.flaretokens.util.Compat.isItem(m) ? m.name() : fallback;
   }

   private static List<String> keys(ConfigurationSection c, String path) {
      ConfigurationSection s = c.getConfigurationSection(path);
      return s == null ? new ArrayList<String>() : new ArrayList<>(s.getKeys(false));
   }

   /** How many missions of a cycle are on at the same time (0 = all of them). */
   private static Opt rotation(FlareTokens plugin, String cycle, String icon) {
      return Opt.number("q-rotation-" + cycle, icon, "rotation." + cycle, 0L, "quests").range(0L, 1000L).in(Q)
         .shown(p -> {
            long v = OptView.file(plugin, Q).getLong("rotation." + cycle, 0L);
            return v <= 0L ? plugin.lang().raw("gui.opt-common.all") : String.valueOf(v);
         });
   }

   /** The things of one list of drops.yml (mobs, blocks, crops), each opening its own page, and one to add a new one. */
   private static List<Opt> dropList(FlareTokens plugin, String kind, String parent, String unused) {
      List<Opt> l = new ArrayList<>();
      org.bukkit.configuration.file.YamlConfiguration y = OptView.file(plugin, D);
      for (String k : keys(y, parent)) {
         Opt o = opener(plugin, kind + ":" + k);
         o.icon = dropIcon(kind, k);
         o.named(pretty(k));
         o.shown(p -> {
            ConfigurationSection c = OptView.file(plugin, D).getConfigurationSection(parent + "." + k);
            if (c == null) {
               return "-";
            }

            return OptView.trimDecimal(c.getDouble("chance", 100.0)) + "% \u00b7 " + c.getString("amount", c.getString("drop_value", "1"));
         });
         l.add(o);
      }

      String prompt = kind.equals("de") ? "settings.ask-mob" : (kind.equals("db") ? "settings.ask-block" : "settings.ask-crop");
      l.add(Opt.action(kind + "-new", "ANVIL", (g, e) -> plugin.chatInput().ask(g.viewer, prompt, "", text -> {
         String n = text.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace("MINECRAFT:", "");
         boolean ok = kind.equals("de") ? entity(n) : org.bukkit.Material.matchMaterial(n) != null;
         if (!ok) {
            plugin.lang().send(g.viewer, "settings.option-invalid", "{input}", text.trim(), "{hint}", plugin.lang().raw(kind.equals("de") ? "gui.opt.de-new.hint" : "gui.opt-common.hint-item"));
            g.openLater();
            return;
         }

         if (!kind.equals("de")) {
            n = org.bukkit.Material.matchMaterial(n).name();
         }

         if (!OptView.file(plugin, D).isConfigurationSection(parent + "." + n)) {
            ConfigWriter.block(plugin, D, parent + "." + n, Arrays.asList(n + ":", "  chance: 100", "  amount: \"1\""));
            plugin.drops().load();
         }

         new OptionsMenu(plugin, g.viewer, kind + ":" + n).openLater();
      }, g::openLater)));
      return l;
   }

   private static boolean entity(String n) {
      try {
         return org.bukkit.entity.EntityType.valueOf(n).isAlive();
      } catch (IllegalArgumentException e) {
         return false;
      }
   }

   private static String dropIcon(String kind, String name) {
      if (kind.equals("de")) {
         org.bukkit.Material egg = org.bukkit.Material.matchMaterial(name + "_SPAWN_EGG");
         if (egg != null) {
            return egg.name();
         }

         return name.contains("WITHER") ? mat("WITHER_SKELETON_SKULL", "SKULL_ITEM") : mat("ZOMBIE_HEAD", "SKULL_ITEM");
      }

      return iconOf(name, kind.equals("df") ? "WHEAT" : "STONE");
   }

   /** ZOMBIE_VILLAGER → Zombie villager */
   private static String pretty(String key) {
      String s = key.toLowerCase(Locale.ROOT).replace('_', ' ');
      return s.isEmpty() ? key : Character.toUpperCase(s.charAt(0)) + s.substring(1);
   }

   /**
    * A map of names and values (permission → multiplier, rank → tokens) as one item: the click asks every pair in one
    * line ("vip 1.5, mvp 2"), - empties it. Short names get the prefix (vip → flaretokens.multiplier.vip).
    */
   static Opt mapOpt(FlareTokens plugin, String key, String icon, String file, String path, String valuePattern, String prefix, String suffix) {
      Opt o = Opt.action(key, icon, null);
      o.file = file;
      o.shown(p -> {
         List<String> pairs = pairs(plugin, file, path, prefix);
         return pairs.isEmpty() ? "-" : String.join(", ", pairs).replace("=", " ") + (suffix.isEmpty() ? "" : "");
      });
      o.action = (g, e) -> {
         String now = String.join(", ", pairs(plugin, file, path, prefix)).replace("=", " ");
         plugin.chatInput().ask(g.viewer, "settings.ask-map", now, text -> {
            String t = text.trim();
            List<String> block = new ArrayList<>();
            block.add(path.substring(path.lastIndexOf('.') + 1) + ":" + (t.equals("-") || t.isEmpty() ? " {}" : ""));
            if (!t.equals("-") && !t.isEmpty()) {
               for (String part : t.split(",")) {
                  String[] kv = part.trim().split("\\s+");
                  if (kv.length != 2 || !kv[0].matches("[A-Za-z0-9_.*-]+") || !kv[1].matches(valuePattern)) {
                     plugin.lang().send(g.viewer, "settings.option-invalid", "{input}", part.trim(), "{hint}", plugin.lang().raw("gui.opt." + key + ".hint"));
                     g.openLater();
                     return;
                  }

                  String name = !prefix.isEmpty() && !kv[0].contains(".") ? prefix + kv[0] : kv[0];
                  block.add("  \"" + name + "\": " + (kv[1].contains("-") ? "\"" + kv[1] + "\"" : kv[1]));
               }
            }

            if (ConfigWriter.block(plugin, file, path, block)) {
               OptView.reload(plugin, file);
               plugin.lang().send(g.viewer, "settings.changed", "{option}", plugin.lang().raw("gui.opt." + key + ".name"), "{value}", "&f" + (block.size() <= 1 ? "-" : t));
            }

            g.openLater();
         }, g::openLater, "{option}", plugin.lang().raw("gui.opt." + key + ".name"), "{hint}", plugin.lang().raw("gui.opt." + key + ".hint"));
      };
      return o;
   }

   /** name=value of a map, the prefix taken away from the names that have it */
   private static List<String> pairs(FlareTokens plugin, String file, String path, String prefix) {
      ConfigurationSection c = "config.yml".equals(file) ? plugin.getConfig() : OptView.file(plugin, file);
      ConfigurationSection m = c.getConfigurationSection(path);
      List<String> out = new ArrayList<>();
      if (m == null) {
         return out;
      }

      for (String k : m.getKeys(true)) {
         if (!m.isConfigurationSection(k)) {
            String n = !prefix.isEmpty() && k.startsWith(prefix) ? k.substring(prefix.length()) : k;
            out.add(n + "=" + m.getString(k));
         }
      }

      return out;
   }

   /** places with a reward: 1, 2, 3 ... then default */
   private static List<String> places(FlareTokens plugin) {
      List<String> out = keys(plugin.getConfig(), "seasons.rewards");
      out.sort((x, y) -> {
         boolean dx = !x.matches("\\d+");
         boolean dy = !y.matches("\\d+");
         if (dx || dy) {
            return dx == dy ? x.compareTo(y) : (dx ? 1 : -1);
         }

         return Integer.compare(Integer.parseInt(x), Integer.parseInt(y));
      });
      return out;
   }

   private static Opt placeOpener(FlareTokens plugin, String place) {
      Opt o = opener(plugin, "sr:" + place);
      o.icon = placeIcon(place);
      o.named(placeName(plugin, place));
      if (place.matches("\\d+")) {
         o.count(place);
      }

      o.shown(p -> plugin.lang().raw("gui.opt-common.unit.tokens").replace("{n}", dev.tmdevelopment.flaretokens.util.Num.commas(plugin.getConfig().getLong("seasons.rewards." + place + ".tokens", 0L))));
      return o;
   }

   private static String placeIcon(String place) {
      switch (place) {
         case "1":
            return "GOLD_BLOCK";
         case "2":
            return "IRON_BLOCK";
         case "3":
            return mat("COPPER_BLOCK", "BRICKS");
         case "default":
            return "CHEST";
         default:
            return "IRON_INGOT";
      }
   }

   private static String placeName(FlareTokens plugin, String place) {
      return place.matches("\\d+") ? plugin.lang().raw("gui.opt.sr-place.place").replace("{n}", place) : plugin.lang().raw("gui.opt.sr-place.default");
   }

   private static void askName(FlareTokens plugin, Gui g, String prompt, Consumer<String> then) {
      plugin.chatInput().ask(g.viewer, prompt, "", text -> {
         String n = text.trim();
         if (!VisualsCommand.validId(n)) {
            plugin.lang().send(g.viewer, "settings.name-bad", "{input}", n);
            g.openLater();
            return;
         }

         then.accept(n);
      }, g::openLater);
   }

   private static void confirmDelete(FlareTokens plugin, Gui g, String name, Runnable yes, Runnable no) {
      org.bukkit.inventory.ItemStack thing = dev.tmdevelopment.flaretokens.util.ItemSpec.simple("TNT", "&c" + name, new ArrayList<String>()).build(x -> x);
      new ConfirmMenu(plugin, g.viewer, "gui.delete-confirm", thing, new String[]{"{name}", name}, yes, no).openLater();
   }

   /** A new style is a copy of an existing one, under a new name (sections inside included). */
   private static void copyStyle(FlareTokens plugin, String parent, String from, String to) {
      ConfigurationSection src = plugin.visuals().config().getConfigurationSection(parent + "." + from);
      List<String> b = new ArrayList<>();
      b.add(to + ":");
      if (src != null) {
         yaml(src, "  ", b);
      }

      ConfigWriter.block(plugin, V, parent + "." + to, b);
      plugin.visuals().load();
   }

   private static void yaml(ConfigurationSection sec, String indent, List<String> out) {
      for (String k : sec.getKeys(false)) {
         Object v = sec.get(k);
         if (v instanceof ConfigurationSection) {
            out.add(indent + k + ":");
            yaml((ConfigurationSection) v, indent + "  ", out);
         } else if (v instanceof List) {
            out.add(indent + k + ":" + (((List<?>) v).isEmpty() ? " []" : ""));
            for (Object i : (List<?>) v) {
               out.add(indent + "  - " + quote(String.valueOf(i)));
            }
         } else {
            out.add(indent + k + ": " + (v instanceof String ? quote((String) v) : String.valueOf(v)));
         }
      }
   }

   private static String quote(String v) {
      return "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
   }

   private static String milestones(FlareTokens plugin) {
      ConfigurationSection a = plugin.visuals().config().getConfigurationSection("toasts.milestones.amounts");
      if (a == null || a.getKeys(false).isEmpty()) {
         return "-";
      }

      List<String> out = new ArrayList<>();
      for (String k : a.getKeys(false)) {
         out.add(dev.tmdevelopment.flaretokens.util.Num.commas(dev.tmdevelopment.flaretokens.util.Num.parse(k)));
      }

      return String.join(", ", out);
   }

   /** The amounts of the milestones: the ones kept keep their own text, icon and frame. */
   private static void askMilestones(FlareTokens plugin, Gui g) {
      ConfigurationSection a = plugin.visuals().config().getConfigurationSection("toasts.milestones.amounts");
      List<String> now = a == null ? new ArrayList<String>() : new ArrayList<>(a.getKeys(false));
      plugin.chatInput().ask(g.viewer, "settings.ask-option", String.join(" ", now), text -> {
         List<Long> amounts = new ArrayList<>();
         for (String part : text.trim().split("[\\s,]+")) {
            long v = dev.tmdevelopment.flaretokens.util.Num.parse(part);
            if (v > 0L && !amounts.contains(v)) {
               amounts.add(v);
            }
         }

         java.util.Collections.sort(amounts);
         List<String> b = new ArrayList<>();
         b.add("amounts:" + (amounts.isEmpty() ? " {}" : ""));
         for (long v : amounts) {
            String key = String.valueOf(v);
            ConfigurationSection own = a == null ? null : a.getConfigurationSection(key);
            if (own != null) {
               b.add("  \"" + key + "\":");
               for (String k : own.getKeys(false)) {
                  b.add("    " + k + ": \"" + String.valueOf(own.get(k)).replace("\"", "\\\"") + "\"");
               }
            } else {
               String t = a == null ? "" : a.getString(key, "");
               b.add("  \"" + key + "\": \"" + (t == null ? "" : t.replace("\"", "\\\"")) + "\"");
            }
         }

         if (ConfigWriter.block(plugin, V, "toasts.milestones.amounts", b)) {
            plugin.visuals().load();
            plugin.lang().send(g.viewer, "settings.changed", "{option}", plugin.lang().raw("gui.opt.toast-amounts.name"), "{value}", "&f" + milestones(plugin));
         }

         g.openLater();
      }, g::openLater, "{option}", plugin.lang().raw("gui.opt.toast-amounts.name"), "{hint}", plugin.lang().raw("gui.opt-common.hint-list"));
   }
}
