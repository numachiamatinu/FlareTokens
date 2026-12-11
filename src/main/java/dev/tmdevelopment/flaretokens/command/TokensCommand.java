package dev.tmdevelopment.flaretokens.command;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.data.Importer;
import dev.tmdevelopment.flaretokens.data.Periods;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.feature.Boosters;
import dev.tmdevelopment.flaretokens.feature.Quests;
import dev.tmdevelopment.flaretokens.feature.Sales;
import dev.tmdevelopment.flaretokens.feature.UpdateChecker;
import dev.tmdevelopment.flaretokens.hook.LuckPermsHook;
import dev.tmdevelopment.flaretokens.hook.VaultHook;
import dev.tmdevelopment.flaretokens.menu.EditorSession;
import dev.tmdevelopment.flaretokens.menu.LayoutListMenu;
import dev.tmdevelopment.flaretokens.menu.MenuDef;
import dev.tmdevelopment.flaretokens.menu.MenuManager;
import dev.tmdevelopment.flaretokens.menu.SettingsMenu;
import dev.tmdevelopment.flaretokens.menu.SkinGate;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Ver;
import dev.tmdevelopment.flaretokens.web.WebEditor;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;

public final class TokensCommand implements CommandExecutor, TabCompleter, Listener {
   private static final List<String> SUBS = Arrays.asList(
      "help",
      "balance",
      "daily",
      "vote",
      "pay",
      "paytoggle",
      "withdraw",
      "redeem",
      "request",
      "bounty",
      "lottery",
      "code",
      "leaderboard",
      "podium",
      "toast",
      "pack",
      "exchange",
      "booster",
      "menu",
      "shop",
      "top",
      "season",
      "quests",
      "history",
      "give",
      "remove",
      "set",
      "sale",
      "settings",
      "editor",
      "layout",
      "menus",
      "web",
      "reload",
      "migrate",
      "import",
      "about",
      "version"
   );
   private final FlareTokens plugin;
   private final Map<UUID, Long> payCooldown = new HashMap<>();
   private final Map<UUID, Long> lastLookup = new HashMap<>();
   private boolean warnedPrices;
   private boolean warnedXp;
   private static final String PAY_OFF = "payoff-";

   public TokensCommand(FlareTokens plugin) {
      this.plugin = plugin;
   }

   private Lang lang() {
      return this.plugin.lang();
   }

   private boolean throttled(CommandSender s) {
      if (s instanceof Player && !s.hasPermission("flaretokens.admin")) {
         UUID id = ((Player)s).getUniqueId();
         long now = System.currentTimeMillis();
         Long last = this.lastLookup.get(id);
         if (last != null && now - last < 1000L) {
            this.lang().send(s, "general.wait");
            return true;
         } else {
            this.lastLookup.put(id, now);
            return false;
         }
      } else {
         return false;
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.forget(e.getPlayer().getUniqueId());
   }

   public void forget(UUID id) {
      this.lastLookup.remove(id);
      this.payCooldown.remove(id);
   }

   private static boolean isPlayerFeature(String sub) {
      return sub.equals("menu") || sub.equals("shop") || sub.equals("top") || sub.equals("history") || sub.equals("pay") || sub.equals("withdraw");
   }

   private boolean hidden(String sub) {
      switch (sub) {
         case "paytoggle":
            return !this.plugin.getConfig().getBoolean("pay.allow-toggle", false);
         case "request":
            return !this.plugin.getConfig().getBoolean("requests.enabled", false);
         case "bounty":
            return !this.plugin.social().bountiesOn();
         case "lottery":
            return !this.plugin.social().lotteryOn();
         case "daily":
            return !this.plugin.daily().enabled();
         case "vote":
            return this.plugin.getConfig().getStringList("votes.links").isEmpty();
         case "exchange":
            return !this.plugin.getConfig().getBoolean("exchange.enabled", false);
         case "booster":
            return !this.plugin.getConfig().getBoolean("booster.enabled", true);
         case "season":
            return !this.plugin.seasons().enabled();
         case "quests":
            return !this.plugin.quests().enabled();
         default:
            return false;
      }
   }

   private static boolean everyone(String who) {
      return who.equals("*") || who.equalsIgnoreCase("@a") || who.equalsIgnoreCase("all");
   }

   private static boolean perm(CommandSender s, String sub) {
      return s.hasPermission("flaretokens.command." + sub) || s.hasPermission("flaretokens.admin");
   }

   public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
      if (args.length > 0 && args[0].equalsIgnoreCase("showcase")) {
         String sl = label.toLowerCase(Locale.ROOT);
         this.plugin.showcase().command(sender, sl.contains(":") ? sl.substring(sl.indexOf(58) + 1) : sl, args);
         return true;
      }
      if (sender instanceof Player && dev.tmdevelopment.flaretokens.feature.Showcase.in((Player)sender)) {
         Player visitor = (Player)sender;
         if (args.length > 0 && blockedForVisitor(args)) {
            dev.tmdevelopment.flaretokens.feature.Showcase.deny(visitor);
            return true;
         }
         boolean[] done = new boolean[1];
         dev.tmdevelopment.flaretokens.feature.Showcase.as(visitor, () -> done[0] = this.run(sender, command, label, args));
         return done[0];
      }
      return this.run(sender, command, label, args);
   }

   /** Showcase: what a visitor may not run, even with the admin permission of the session. */
   private static boolean blockedForVisitor(String[] args) {
      String sub = args[0].toLowerCase(Locale.ROOT);
      if (!dev.tmdevelopment.flaretokens.feature.Showcase.allowed(sub)) {
         // "/tokens <player>" shows a balance; with more words it is not that
         return args.length != 1 || Bukkit.getPlayerExact(args[0]) == null;
      }
      switch (sub) {
         case "booster":
         case "boosters":
         case "boost":
            return args.length >= 2;
         case "season":
         case "seasons":
            return args.length >= 2 && !args[1].equalsIgnoreCase("history") && !args[1].equalsIgnoreCase("top") && !args[1].equalsIgnoreCase("winners");
         case "history":
         case "log":
         case "transactions":
            // another player's history is his data
            return args.length >= 2 && !args[1].matches("\\d+");
         case "shop":
         case "shops":
         case "open":
         case "menu":
         case "gui":
            return args.length >= 3;
         default:
            return false;
      }
   }

   private boolean run(CommandSender sender, Command command, String label, String[] args) {
      String l = label.toLowerCase(Locale.ROOT);
      if (l.contains(":")) {
         l = l.substring(l.indexOf(58) + 1);
      }

      if (args.length != 0) {
         String sub = args[0].toLowerCase(Locale.ROOT);
         switch (sub) {
            case "help":
            case "?":
               this.help(sender, l);
               return true;
            case "balance":
            case "bal":
            case "money":
               this.balance(sender, l, args);
               return true;
            case "pay":
            case "send":
               this.pay(sender, l, args);
               return true;
            case "redeem":
               if (!perm(sender, "redeem")) {
                  this.lang().send(sender, "general.no-permission");
               } else if (!(sender instanceof Player)) {
                  this.lang().send(sender, "general.players-only");
               } else if (args.length < 2) {
                  this.lang().send(sender, "codes.redeem-usage", "{label}", l);
               } else {
                  this.plugin.social().redeem((Player)sender, args[1]);
               }

               return true;
            case "leaderboard":
            case "leaderboards":
            case "lb":
            case "podium":
            case "podiums":
            case "toast":
            case "pack":
               if (!perm(sender, "visuals")) {
                  this.lang().send(sender, "general.no-permission");
               } else {
                  dev.tmdevelopment.flaretokens.visual.VisualsCommand vc = new dev.tmdevelopment.flaretokens.visual.VisualsCommand(this.plugin);
                  String what = args[0].toLowerCase(Locale.ROOT);
                  if (what.startsWith("l")) {
                     vc.leaderboard(sender, l, args);
                  } else if (what.startsWith("po")) {
                     vc.podium(sender, l, args);
                  } else if (what.equals("toast")) {
                     vc.toast(sender, l, args);
                  } else {
                     vc.pack(sender);
                  }
               }

               return true;
            case "code":
            case "codes":
               if (!perm(sender, "code")) {
                  this.lang().send(sender, "general.no-permission");
               } else {
                  this.plugin.social().codeCommand(sender, l, args);
               }

               return true;
            case "request":
               if (!perm(sender, "request")) {
                  this.lang().send(sender, "general.no-permission");
               } else if (!(sender instanceof Player)) {
                  this.lang().send(sender, "general.players-only");
               } else {
                  this.plugin.social().request((Player)sender, l, args);
               }

               return true;
            case "bounty":
            case "bounties":
               if (!perm(sender, "bounty")) {
                  this.lang().send(sender, "general.no-permission");
               } else {
                  this.plugin.social().bounty(sender, l, args);
               }

               return true;
            case "lottery":
               if (!perm(sender, "lottery")) {
                  this.lang().send(sender, "general.no-permission");
               } else if (args.length >= 2 && args[1].equalsIgnoreCase("draw") && perm(sender, "lottery.draw")) {
                  this.plugin.social().draw();
               } else {
                  this.plugin.social().lottery(sender, l, args);
               }

               return true;
            case "withdraw":
            case "cheque":
               this.withdraw(sender, l, args);
               return true;
            case "paytoggle":
            case "togglepay":
               this.payToggle(sender, l);
               return true;
            case "daily":
            case "reward":
               this.daily(sender, l);
               return true;
            case "vote":
            case "votes":
               this.vote(sender);
               return true;
            case "exchange":
            case "convert":
               this.exchange(sender, l, args);
               return true;
            case "booster":
            case "boosters":
            case "boost":
               this.booster(sender, l, args);
               return true;
            case "shop":
            case "shops":
            case "open":
               this.shop(sender, l, args);
               return true;
            case "season":
            case "seasons":
               this.season(sender, l, args);
               return true;
            case "quests":
            case "quest":
            case "missions":
               this.quests(sender, l, args);
               return true;
            case "top":
            case "baltop":
               this.top(sender, l, args);
               return true;
            case "give":
            case "add":
               this.change(sender, l, args, "give");
               return true;
            case "remove":
            case "take":
               this.change(sender, l, args, "remove");
               return true;
            case "set":
               this.change(sender, l, args, "set");
               return true;
            case "reload":
               if (!perm(sender, "reload")) {
                  this.lang().send(sender, "general.no-permission");
                  return true;
               } else {
                  if (!this.plugin.reloadAll()) {
                     this.lang().send(sender, "general.config-broken");
                     return true;
                  }

                  this.lang().send(sender, "general.reloaded", "{shops}", String.valueOf(this.plugin.menus().size()));
                  return true;
               }
            case "migrate":
               this.migrate(sender, l, args, false);
               return true;
            case "importer":
            case "import":
               this.migrate(sender, l, args, true);
               return true;
            case "version":
            case "ver":
            case "about":
               this.version(sender, l, args);
               return true;
            case "menu":
            case "gui":
               if (!(sender instanceof Player)) {
                  this.lang().send(sender, "general.players-only");
                  return true;
               }

               this.plugin.menus().open((Player)sender, "tokens", true);
               return true;
            case "history":
            case "log":
            case "transactions":
               this.history(sender, l, args);
               return true;
            case "sale":
            case "sales":
               this.sale(sender, l, args);
               return true;
            case "settings":
            case "admin":
               if (!perm(sender, "settings")) {
                  this.lang().send(sender, "general.no-permission");
                  return true;
               } else {
                  if (!(sender instanceof Player)) {
                     this.lang().send(sender, "general.players-only");
                     return true;
                  }

                  new SettingsMenu(this.plugin, (Player)sender).open();
                  return true;
               }
            case "menus":
               if (!perm(sender, "settings")) {
                  this.lang().send(sender, "general.no-permission");
                  return true;
               } else {
                  if (args.length >= 3 && args[1].equalsIgnoreCase("reset") && args[2].equalsIgnoreCase("confirm")) {
                     try {
                        this.lang().send(sender, "general.menus-reset-done", "{folder}", this.plugin.menus().resetDefaults());
                     } catch (Throwable var10) {
                        this.lang().send(sender, "general.menus-reset-failed", "{error}", String.valueOf(var10.getMessage()));
                     }

                     return true;
                  }

                  this.lang().send(sender, "general.menus-reset-warn");
                  return true;
               }
            case "web":
               this.plugin.web().handle(sender, l, args);
               return true;
            case "skin":
            case "skins":
               if (!SkinGate.active()) {
                  this.plugin.lang().send(sender, "skin.no-core");
               } else if (sender instanceof Player) {
                  ((Player)sender).performCommand("flare skin " + (args.length > 1 ? args[1] : "status"));
               } else {
                  this.lang().send(sender, "general.players-only");
               }

               return true;
            case "editor":
            case "layout":
            case "layouts":
            case "edit":
               this.editor(sender, l, args);
               return true;
            default:
               if (args.length == 1 && perm(sender, "balance.others") && Bukkit.getPlayerExact(args[0]) != null) {
                  this.balance(sender, l, new String[]{"balance", args[0]});
                  return true;
               } else {
                  this.lang().send(sender, "general.unknown-command", "{label}", l);
                  return true;
               }
         }
      } else {
         if (sender instanceof Player && perm(sender, "balance")) {
            this.lang().send(sender, "balance.self", "{label}", l);
            this.lang().send(sender, "balance.hint", "{label}", l);
         } else {
            this.help(sender, l);
         }

         return true;
      }
   }

   /** The groups of the help: section, then {line key, permission}. */
   private static final String[][][] HELP_GROUPS = {
      {{"mine"}, {"balance", "balance"}, {"top", "top"}, {"history", "history"}, {"menu", "menu"}, {"season", "season"}},
      {{"earn"}, {"daily", "daily"}, {"vote", "vote"}, {"redeem", "redeem"}, {"quests", "quests"}},
      {{"use"}, {"pay", "pay"}, {"paytoggle", "paytoggle"}, {"request", "request"}, {"withdraw", "withdraw"}, {"shop", "shop"}, {"exchange", "exchange"},
         {"bounty", "bounty"}, {"lottery", "lottery"}, {"booster-status", "booster-status"}},
      {{"balances"}, {"give", "give"}, {"remove", "remove"}, {"set", "set"}},
      {{"events"}, {"booster", "booster"}, {"sale", "sale"}, {"code", "code"}},
      {{"visuals"}, {"leaderboard", "visuals"}, {"podium", "visuals"}, {"toast", "visuals"}, {"pack", "visuals"}},
      {{"server"}, {"settings", "settings"}, {"editor", "editor"}, {"web", "web"}, {"import", "import"}, {"migrate", "migrate"}, {"reload", "reload"},
         {"version", "version"}}
   };
   /** Each group of the help has its own colour: the bar, the title and its commands. [bar, title] */
   private static final java.util.Map<String, String[]> HELP_COLORS = new java.util.HashMap<>();

   static {
      HELP_COLORS.put("mine", new String[]{"&#B57BFF", "&#E3D2FF"});
      HELP_COLORS.put("earn", new String[]{"&#5EE08E", "&#C9F5DA"});
      HELP_COLORS.put("use", new String[]{"&#4FC3F7", "&#CDEFFC"});
      HELP_COLORS.put("balances", new String[]{"&#FFC83D", "&#FFEBB5"});
      HELP_COLORS.put("events", new String[]{"&#FF8A65", "&#FFD6C8"});
      HELP_COLORS.put("visuals", new String[]{"&#4DD0E1", "&#C8F2F7"});
      HELP_COLORS.put("server", new String[]{"&#F48FB1", "&#FBD6E3"});
   }

   /** Text of the lang file without its colours, bold and bar (the help puts its own). */
   private static String plainHelp(String s) {
      return s == null ? "" : s.replaceAll("(?i)&#[0-9a-f]{6}|&[0-9a-fk-or]|</?bold>", "").replace("\u258d", "").replace("|", "").trim();
   }

   private static final java.util.List<String> STAFF_GROUPS = java.util.Arrays.asList("balances", "events", "visuals", "server");
   /** Short arguments shown in the line; the whole usage is in the text under the mouse. */
   private static final java.util.Map<String, String> HELP_ARGS = new java.util.HashMap<>();

   static {
      String[][] a = {
         {"balance", "[player]"}, {"top", "[ranking]"}, {"history", "[player]"}, {"pay", "<player> <amount>"}, {"withdraw", "<amount>"},
         {"redeem", "<code>"}, {"request", "<player> <amount>"}, {"bounty", "[player]"}, {"shop", "[shop]"}, {"give", "<player> <amount>"},
         {"remove", "<player> <amount>"}, {"set", "<player> <amount>"}, {"booster", "<x> <time>"}, {"sale", "<%> <time>"}, {"toast", "<player>"},
         {"import", "<plugin>"}, {"migrate", "<type>"}, {"code", "<create|delete|list>"}, {"leaderboard", "<name>"}, {"podium", "<name>"}
      };
      for (String[] x : a) {
         HELP_ARGS.put(x[0], x[1]);
      }
   }

   private static final java.util.regex.Pattern HELP_LINE = java.util.regex.Pattern.compile(
      "^\\s*<click:(\\w+):'([^']*)'><hover:show_text:'([^']*)'>(.*?)</hover></click>\\s*(?:&7)?\\s*-?\\s*(.*)$");

   /** A line of lang/<language>.yml help.lines made tidy: › command short-args · description, the full usage under the mouse. */
   private String helpColor;

   private String helpLine(String key, String raw) {
      java.util.regex.Matcher m = HELP_LINE.matcher(raw);
      if (!m.matches()) {
         return raw;
      }

      String usage = m.group(4).trim();
      java.util.regex.Matcher c = java.util.regex.Pattern.compile("/\\{label}\\s+([a-z-]+)").matcher(usage);
      String sub = c.find() ? c.group(1) : null;
      String shown = sub == null ? usage : "&#b57bff/{label} " + sub;
      String args = sub == null ? "" : HELP_ARGS.getOrDefault(sub, "");
      if (sub != null && sub.equals("booster") && key.equals("booster-status")) {
         args = "";
      }

      String desc = m.group(5).replaceFirst("^(?:&[0-9a-fk-or])*\\s*-\\s*", "").trim();
      String hover = m.group(3) + "<newline>" + usage.replace("'", "\u2019");
      String col = this.helpColor == null ? "&#b57bff" : this.helpColor;
      shown = shown.replace("&#b57bff", col);
      return "  &#5F5A70› <click:" + m.group(1) + ":'" + m.group(2) + "'><hover:show_text:'" + hover + "'>" + shown + (args.isEmpty() ? "" : " &#8C8799" + args)
         + "</hover></click> &#5F5A70· &#CFCADF" + desc;
   }

   private boolean helpShows(CommandSender sender, String key, String perm, boolean console) {
      java.util.List<String> playerOnly = java.util.Arrays.asList("daily", "vote", "pay", "paytoggle", "withdraw", "exchange", "redeem", "request", "bounty",
         "lottery", "shop", "quests", "menu", "settings", "editor", "web", "booster-status");
      if (console && playerOnly.contains(perm)) {
         return false;
      }

      switch (perm) {
         case "vote":
            return perm(sender, "balance") && !this.hidden("vote");
         case "booster-status":
            return perm(sender, "balance") && !perm(sender, "booster") && !this.hidden("booster");
         default:
            return !this.hidden(perm) && perm(sender, perm) && (!isPlayerFeature(perm) || this.plugin.menus().canOpen(sender, perm));
      }
   }

   private void help(CommandSender sender, String label) {
      if (!perm(sender, "help") && !perm(sender, "balance")) {
         this.lang().send(sender, "general.no-permission");
         return;
      }

      boolean console = !(sender instanceof Player);
      java.util.List<String> out = new ArrayList<>();
      boolean staff = false;
      boolean silentNote = false;
      for (String[][] group : HELP_GROUPS) {
         java.util.List<String> lines = new ArrayList<>();
         String[] colors = HELP_COLORS.getOrDefault(group[0][0], new String[]{"&#B57BFF", "&#E3D2FF"});
         this.helpColor = colors[0];
         for (int i = 1; i < group.length; i++) {
            if (this.helpShows(sender, group[i][0], group[i][1], console)) {
               lines.add(this.helpLine(group[i][0], this.lang().raw("help.lines." + group[i][0])));
            }
         }

         if (lines.isEmpty()) {
            continue;
         }

         boolean staffGroup = STAFF_GROUPS.contains(group[0][0]);
         if (staffGroup && !staff) {
            staff = true;
            out.add("");
            for (String st : this.lang().lines("help.staff")) {
               out.add(" &#5F5A70━━━━━━━━ &#FFC83D" + plainHelp(st).replace("━", "").trim() + " &#5F5A70━━━━━━━━");
            }
         }

         if (group[0][0].equals("balances")) {
            silentNote = true;
         }

         for (String sec : this.lang().lines("help.sections." + group[0][0])) {
            out.add(" " + colors[0] + "\u258d " + colors[1] + plainHelp(sec));
         }
         out.addAll(lines);
      }

      this.lang().send(sender, "help.header", "{label}", label);
      if (staff) {
         this.lang().send(sender, "help.admin", "{label}", label);
      }

      for (String l : out) {
         dev.tmdevelopment.flaretokens.config.Lang.chat(sender, l, "{label}", label);
      }

      if (silentNote) {
         this.lang().send(sender, "help.footer", "{label}", label);
      }
   }

   private void balance(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "balance")) {
         this.lang().send(sender, "general.no-permission");
      } else if (args.length < 2) {
         if (!(sender instanceof Player)) {
            this.lang().send(sender, "usage.balance", "{label}", label);
         } else {
            this.lang().send(sender, "balance.self", "{label}", label);
         }
      } else if (!perm(sender, "balance.others")) {
         this.lang().send(sender, "general.no-permission");
      } else {
         String name = args[1];
         if (!this.throttled(sender)) {
            this.plugin
               .tokens()
               .find(name)
               .thenAccept(
                  acc -> {
                     if (acc == null) {
                        this.lang().send(sender, "general.player-not-found", "{target}", name);
                     } else {
                        this.plugin
                           .tokens()
                           .fetch(acc.uuid)
                           .thenAccept(
                              v -> this.lang()
                                 .send(
                                    sender,
                                    "balance.other",
                                    "{target}",
                                    nameOf(acc, name),
                                    "{amount}",
                                    String.valueOf(v),
                                    "{amount_commas}",
                                    Num.commas(v),
                                    "{amount_formatted}",
                                    Num.shortFormat(v)
                                 )
                           );
                     }
                  }
               );
         }
      }
   }

   private void pay(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "pay") || !this.plugin.menus().canOpen(sender, "pay")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!(sender instanceof Player)) {
         this.lang().send(sender, "general.players-only");
      } else {
         Player p = (Player)sender;
         if (!this.plugin.getConfig().getBoolean("pay.enabled", true)) {
            this.lang().send(p, "pay.disabled");
         } else if (args.length < 3) {
            // no amount: the pay window where the server has it (/tokens pay, or /tokens pay Steve)
            if (!this.plugin.visuals().flows().pay(p, args.length == 2 ? args[1] : null)) {
               this.lang().send(p, "usage.pay", "{label}", label);
            }
         } else {
            String targetName = args[1];
            String amountText = args[2];
            if (Num.parse(targetName) >= 0L && Num.parse(amountText) < 0L) {
               targetName = args[2];
               amountText = args[1];
            }

            long amount = Num.parse(amountText);
            if (amount <= 0L) {
               this.lang().send(p, "general.invalid-amount", "{input}", amountText);
            } else {
               long min = Math.max(1L, this.plugin.getConfig().getLong("pay.min-amount", 1L));
               if (amount < min) {
                  this.lang().send(p, "pay.min", "{min}", Num.commas(min));
               } else if (targetName.equalsIgnoreCase(p.getName())) {
                  this.lang().send(p, "pay.self");
               } else {
                  long cd = this.plugin.getConfig().getLong("pay.cooldown-seconds", 0L) * 1000L;
                  Long last = this.payCooldown.get(p.getUniqueId());
                  if (cd > 0L && last != null && System.currentTimeMillis() - last < cd && !p.hasPermission("flaretokens.bypass.cooldown")) {
                     long left = (cd - (System.currentTimeMillis() - last) + 999L) / 1000L;
                     this.lang().send(p, "pay.cooldown", "{seconds}", String.valueOf(left));
                  } else if (!this.throttled(p)) {
                     String finalTarget = targetName;
                     this.plugin.tokens().find(targetName).thenAccept(acc -> {
                        if (p.isOnline()) {
                           if (acc == null) {
                              this.lang().send(p, "general.player-not-found", "{target}", finalTarget);
                           } else if (acc.uuid.equals(p.getUniqueId())) {
                              this.lang().send(p, "pay.self");
                           } else {
                              Player online = Bukkit.getPlayer(acc.uuid);
                              String targetDisplay = nameOf(acc, finalTarget);
                              Runnable pay = () -> {
                                 if (!this.plugin.getConfig().getBoolean("pay.allow-toggle", false)) {
                                    this.send(p, acc.uuid, targetDisplay, amount);
                                 } else {
                                    this.plugin.tokens().meta("payoff-" + acc.uuid).whenComplete((off, error) -> {
                                       if (p.isOnline()) {
                                          if ("1".equals(off)) {
                                             this.lang().send(p, "pay.blocked", "{target}", targetDisplay);
                                             Actions.sound(p, "sounds.error");
                                          } else {
                                             this.send(p, acc.uuid, targetDisplay, amount);
                                          }
                                       }
                                    });
                                 }
                              };
                              if (online == null && !this.plugin.getConfig().getBoolean("pay.allow-offline", true)) {
                                 // online on another server of the network counts as online
                                 Sched.on(p, this.plugin.network().where(acc.uuid)).thenAccept(server -> {
                                    if (!p.isOnline()) {
                                       return;
                                    }

                                    if (server == null) {
                                       this.lang().send(p, "pay.offline", "{target}", targetDisplay);
                                    } else {
                                       pay.run();
                                    }
                                 });
                              } else {
                                 pay.run();
                              }
                           }
                        }
                     });
                  }
               }
            }
         }
      }
   }

   private double taxPercent(Player p) {
      double t = this.plugin.getConfig().getDouble("pay.tax-percent", 0.0);
      return !(t <= 0.0) && !p.hasPermission("flaretokens.bypass.tax") ? Math.min(t, 99.0) : 0.0;
   }

   private void send(Player p, UUID target, String targetDisplay, long amount) {
      double percent = this.taxPercent(p);
      long tax = percent <= 0.0 ? 0L : (long)Math.floor(amount * percent / 100.0);
      long net = amount - tax;
      // daily pay limit of the sender
      long left = this.plugin.economy().payLeft(p.getUniqueId());
      if (amount > left) {
         this.lang().send(p, "economy.pay-limit", "{limit}", Num.commas(this.plugin.economy().payLimit()), "{left}", Num.commas(left));
         Actions.sound(p, "sounds.error");
         return;
      }

      // maximum balance of the receiver: checked before anything is taken
      if (this.plugin.economy().maxBalance() > 0L) {
         java.util.concurrent.CompletableFuture<Long> bal = this.plugin.tokens().isLoaded(target)
            ? java.util.concurrent.CompletableFuture.completedFuture(this.plugin.tokens().balance(target))
            : this.plugin.tokens().fetch(target);
         Sched.on(p, bal).whenComplete((b, error) -> {
            if (!p.isOnline()) {
               return;
            }

            if (error == null && b != null && this.plugin.economy().room(target, b) < net) {
               this.lang().send(p, "economy.receiver-full", "{target}", targetDisplay, "{max}", Num.commas(this.plugin.economy().maxBalance()));
               Actions.sound(p, "sounds.error");
            } else {
               this.spendAndSend(p, target, targetDisplay, amount, tax, net, percent);
            }
         });
         return;
      }

      this.spendAndSend(p, target, targetDisplay, amount, tax, net, percent);
   }

   private void spendAndSend(Player p, UUID target, String targetDisplay, long amount, long tax, long net, double percent) {
      this.plugin
         .tokens()
         .spend(
            p,
            amount,
            tax > 0L ? "pay to " + targetDisplay + " (tax " + tax + ")" : "pay to " + targetDisplay,
            paid -> this.sent(p, target, targetDisplay, amount, tax, net, percent, paid)
         );
   }

   private void sent(Player p, UUID target, String targetDisplay, long amount, long tax, long net, double percent, boolean paid) {
      if (!paid) {
         this.lang().send(p, "pay.not-enough", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount));
         Actions.sound(p, "sounds.error");
      } else {
         Player online = Bukkit.getPlayer(target);
         this.payCooldown.put(p.getUniqueId(), System.currentTimeMillis());
         long given = this.plugin.tokens().give(target, targetDisplay, net, "pay from " + p.getName()).getNow(0L);
         if (given == -2L || given == -3L) {
            this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, "refund: pay");
            this.lang().send(p, "general.cancelled");
         } else {
            this.plugin.economy().paid(p.getUniqueId(), amount);
            this.lang().send(p, "pay.sent", "{target}", targetDisplay, "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount));
            if (tax > 0L) {
               this.lang()
                  .send(
                     p,
                     "pay.tax",
                     "{target}",
                     targetDisplay,
                     "{tax}",
                     String.valueOf(tax),
                     "{tax_commas}",
                     Num.commas(tax),
                     "{percent}",
                     percent == Math.floor(percent) ? String.valueOf((long)percent) : String.valueOf(percent),
                     "{received}",
                     String.valueOf(net),
                     "{received_commas}",
                     Num.commas(net)
                  );
            }

            Actions.sound(p, "sounds.pay");
            if (online != null) {
               this.lang().send(online, "pay.received", "{player}", p.getName(), "{amount}", String.valueOf(net), "{amount_commas}", Num.commas(net));
               Actions.sound(online, "sounds.receive");
            }
         }
      }
   }

   private void daily(CommandSender sender, String label) {
      if (!perm(sender, "daily")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!(sender instanceof Player)) {
         this.lang().send(sender, "general.players-only");
      } else {
         this.plugin.daily().claim((Player)sender, label);
      }
   }

   private void vote(CommandSender sender) {
      if (!perm(sender, "balance")) {
         this.lang().send(sender, "general.no-permission");
      } else {
         List<String> links = this.plugin.getConfig().getStringList("votes.links");
         if (links.isEmpty()) {
            this.lang().send(sender, "votes.no-links");
         } else {
            this.lang().send(sender, "votes.links-header");

            for (String line : links) {
               Lang.chat(sender, line);
            }
         }
      }
   }

   private void exchange(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "exchange")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!(sender instanceof Player)) {
         this.lang().send(sender, "general.players-only");
      } else {
         Player p = (Player)sender;
         if (!this.plugin.getConfig().getBoolean("exchange.enabled", false)) {
            this.lang().send(p, "exchange.disabled");
         } else {
            long xpToTokens = Math.max(0L, this.plugin.getConfig().getLong("exchange.xp-to-tokens", 0L));
            long tokensToXp = Math.max(0L, this.plugin.getConfig().getLong("exchange.tokens-to-xp", 0L));
            if (xpToTokens > 0L && tokensToXp > 0L && xpToTokens >= tokensToXp) {
               if (!this.warnedXp) {
                  this.plugin.getLogger().warning("exchange.xp-to-tokens must be lower than exchange.tokens-to-xp: buying levels is off until you fix it.");
               }

               this.warnedXp = true;
               tokensToXp = 0L;
            }

            if (args.length < 2 || !args[1].equalsIgnoreCase("xp") && !args[1].equalsIgnoreCase("levels")) {
               boolean vault = VaultHook.available();
               if (!vault && args.length >= 2) {
                  this.lang().send(p, "exchange.no-economy");
               } else {
                  double buy = Math.max(0.0, this.plugin.getConfig().getDouble("exchange.buy-price", 0.0));
                  double sell = Math.max(0.0, this.plugin.getConfig().getDouble("exchange.sell-price", 0.0));
                  if (buy > 0.0 && sell >= buy) {
                     if (!this.warnedPrices) {
                        this.plugin.getLogger().warning("exchange.sell-price must be lower than exchange.buy-price: selling tokens is off until you fix it.");
                     }

                     this.warnedPrices = true;
                     sell = 0.0;
                  }

                  if (args.length < 3) {
                     boolean any = false;
                     if (vault && buy > 0.0) {
                        this.lang().send(p, "exchange.info-buy", "{label}", label, "{price}", VaultHook.format(buy));
                        any = true;
                     }

                     if (vault && sell > 0.0) {
                        this.lang().send(p, "exchange.info-sell", "{label}", label, "{price}", VaultHook.format(sell));
                        any = true;
                     }

                     if (xpToTokens > 0L) {
                        this.lang().send(p, "exchange.info-xp", "{label}", label, "{tokens}", Num.commas(xpToTokens));
                        any = true;
                     }

                     if (tokensToXp > 0L) {
                        this.lang().send(p, "exchange.info-levels", "{label}", label, "{tokens}", Num.commas(tokensToXp));
                        any = true;
                     }

                     if (!any) {
                        this.lang().send(p, vault ? "exchange.disabled" : "exchange.no-economy");
                     }
                  } else {
                     String way = args[1].toLowerCase(Locale.ROOT);
                     long amount = args[2].equalsIgnoreCase("all") && way.equals("sell") ? this.plugin.tokens().balance(p.getUniqueId()) : Num.parse(args[2]);
                     if (amount <= 0L) {
                        this.lang().send(p, "general.invalid-amount", "{input}", args[2]);
                     } else {
                        long min = Math.max(1L, this.plugin.getConfig().getLong("exchange.min-amount", 1L));
                        if (amount < min) {
                           this.lang().send(p, "exchange.min", "{min}", Num.commas(min));
                        } else {
                           String ac = Num.commas(amount);
                           if (way.equals("buy")) {
                              if (buy <= 0.0) {
                                 this.lang().send(p, "exchange.buy-off");
                                 return;
                              }

                              double cost = amount * buy;
                              if (this.plugin.economy().room(p.getUniqueId(), this.plugin.tokens().balance(p.getUniqueId())) < amount) {
                                 this.lang().send(p, "economy.max-reached", "{max}", Num.commas(this.plugin.economy().maxBalance()));
                                 Actions.sound(p, "sounds.error");
                                 return;
                              }

                              if (!VaultHook.take(p, cost)) {
                                 this.lang().send(p, "exchange.not-enough-money", "{money}", VaultHook.format(cost), "{amount_commas}", ac);
                                 Actions.sound(p, "sounds.error");
                                 return;
                              }

                              long given = this.plugin
                                 .tokens()
                                 .give(p.getUniqueId(), p.getName(), amount, "exchange: bought for " + VaultHook.format(cost))
                                 .getNow(0L);
                              if (given == -2L) {
                                 VaultHook.deposit(p, cost);
                                 this.lang().send(p, "general.cancelled");
                                 return;
                              }

                              this.lang()
                                 .send(p, "exchange.bought", "{amount}", String.valueOf(amount), "{amount_commas}", ac, "{money}", VaultHook.format(cost));
                              Actions.sound(p, "sounds.buy");
                           } else if (way.equals("sell")) {
                              if (sell <= 0.0) {
                                 this.lang().send(p, "exchange.sell-off");
                                 return;
                              }

                              double money = amount * sell;
                              this.plugin
                                 .tokens()
                                 .spend(
                                    p,
                                    amount,
                                    "exchange: sold for " + VaultHook.format(money),
                                    paid -> {
                                       if (!paid) {
                                          this.lang().send(p, "pay.not-enough", "{amount}", String.valueOf(amount), "{amount_commas}", ac);
                                          Actions.sound(p, "sounds.error");
                                       } else if (!VaultHook.deposit(p, money)) {
                                          this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, "refund: exchange");
                                          this.lang().send(p, "exchange.failed");
                                       } else {
                                          this.lang()
                                             .send(
                                                p,
                                                "exchange.sold",
                                                "{amount}",
                                                String.valueOf(amount),
                                                "{amount_commas}",
                                                ac,
                                                "{money}",
                                                VaultHook.format(money)
                                             );
                                          Actions.sound(p, "sounds.buy");
                                       }
                                    }
                                 );
                           } else {
                              this.lang().send(p, "exchange.usage", "{label}", label);
                           }
                        }
                     }
                  }
               }
            } else {
               this.exchangeXp(p, label, args, xpToTokens, tokensToXp);
            }
         }
      }
   }

   private void exchangeXp(Player p, String label, String[] args, long xpToTokens, long tokensToXp) {
      boolean sellLevels = args[1].equalsIgnoreCase("xp");
      long rate = sellLevels ? xpToTokens : tokensToXp;
      if (rate <= 0L) {
         this.lang().send(p, sellLevels ? "exchange.xp-off" : "exchange.levels-off");
      } else if (args.length < 3) {
         this.lang().send(p, "exchange.usage", "{label}", label);
      } else {
         long levels = args[2].equalsIgnoreCase("all") && sellLevels ? p.getLevel() : Num.parse(args[2]);
         if (levels > 0L && levels <= 100000L) {
            long tokens;
            try {
               tokens = Math.multiplyExact(levels, rate);
            } catch (ArithmeticException var19) {
               this.lang().send(p, "general.invalid-amount", "{input}", args[2]);
               return;
            }

            if (!sellLevels && p.getLevel() + levels > 2147483647L) {
               this.lang().send(p, "general.invalid-amount", "{input}", args[2]);
            } else {
               String l = Num.commas(levels);
               String t = Num.commas(tokens);
               if (sellLevels && this.plugin.economy().room(p.getUniqueId(), this.plugin.tokens().balance(p.getUniqueId())) < tokens) {
                  this.lang().send(p, "economy.max-reached", "{max}", Num.commas(this.plugin.economy().maxBalance()));
                  return;
               }

               if (sellLevels) {
                  if (p.getLevel() < levels) {
                     this.lang().send(p, "exchange.not-enough-xp", "{levels}", l);
                     Actions.sound(p, "sounds.error");
                  } else {
                     p.setLevel((int)(p.getLevel() - levels));
                     long given = this.plugin.tokens().give(p.getUniqueId(), p.getName(), tokens, "exchange: " + levels + " levels").getNow(0L);
                     if (given == -2L) {
                        p.setLevel((int)(p.getLevel() + levels));
                        this.lang().send(p, "general.cancelled");
                     } else {
                        this.lang().send(p, "exchange.sold-xp", "{levels}", l, "{amount_commas}", t, "{amount}", String.valueOf(tokens));
                        Actions.sound(p, "sounds.buy");
                     }
                  }
               } else {
                  this.plugin.tokens().spend(p, tokens, "exchange: bought " + levels + " levels", paid -> {
                     if (!paid) {
                        this.lang().send(p, "pay.not-enough", "{amount}", String.valueOf(tokens), "{amount_commas}", t);
                        Actions.sound(p, "sounds.error");
                     } else {
                        p.setLevel((int)Math.min(2147483647L, p.getLevel() + levels));
                        this.lang().send(p, "exchange.bought-xp", "{levels}", l, "{amount_commas}", t, "{amount}", String.valueOf(tokens));
                        Actions.sound(p, "sounds.buy");
                     }
                  });
               }
            }
         } else {
            this.lang().send(p, "general.invalid-amount", "{input}", args[2]);
         }
      }
   }

   private void booster(CommandSender sender, String label, String[] args) {
      Boosters b = this.plugin.boosters();
      boolean admin = perm(sender, "booster");
      if (!this.plugin.getConfig().getBoolean("booster.enabled", true)) {
         this.lang().send(sender, "booster.disabled");
      } else if (args.length >= 2 && admin) {
         if (!args[1].equalsIgnoreCase("stop") && !args[1].equalsIgnoreCase("end")) {
            double max = Math.max(1.01, this.plugin.getConfig().getDouble("booster.max-multiplier", 10.0));
            double mult = Boosters.parseMultiplier(args[1], max);
            long ms = args.length >= 3 ? Sales.duration(args[2]) : -1L;
            if (!(mult <= 0.0) && ms > 0L) {
               String who = args.length >= 4 ? args[3] : "*";
               if (everyone(who)) {
                  if (!b.beginGlobal(mult, ms)) {
                     Boosters.Entry g = b.global();
                     this.lang()
                        .send(
                           sender,
                           "booster.stronger-active",
                           "{label}",
                           label,
                           "{multiplier}",
                           Boosters.format(g == null ? 1.0 : g.multiplier),
                           "{time}",
                           g == null ? "-" : Sales.format(g.until - System.currentTimeMillis())
                        );
                  }
               } else {
                  this.plugin
                     .tokens()
                     .find(who)
                     .thenAccept(
                        acc -> {
                           if (acc == null) {
                              this.lang().send(sender, "general.player-not-found", "{target}", who);
                           } else {
                              b.givePersonal(acc.uuid, mult, ms);
                              this.lang()
                                 .send(sender, "booster.given", "{target}", nameOf(acc, who), "{multiplier}", Boosters.format(mult), "{time}", Sales.format(ms));
                           }
                        }
                     );
               }
            } else {
               this.lang().send(sender, "booster.usage", "{label}", label, "{max}", Boosters.format(max));
            }
         } else {
            String who = args.length >= 3 ? args[2] : "*";
            if (everyone(who)) {
               if (!b.endGlobal()) {
                  this.lang().send(sender, "booster.none");
               }
            } else {
               this.plugin.tokens().find(who).thenAccept(acc -> {
                  if (acc == null) {
                     this.lang().send(sender, "general.player-not-found", "{target}", who);
                  } else {
                     b.clearPersonal(acc.uuid);
                     this.lang().send(sender, "booster.cleared", "{target}", nameOf(acc, who));
                     Player online = Bukkit.getPlayer(acc.uuid);
                     if (online != null) {
                        this.lang().send(online, "booster.personal-ended");
                     }
                  }
               });
            }
         }
      } else {
         Boosters.Entry g = b.global();
         long now = System.currentTimeMillis();
         if (g != null) {
            this.lang().send(sender, "booster.status-global", "{multiplier}", Boosters.format(g.multiplier), "{time}", Sales.format(g.until - now));
         }

         Boosters.Entry own = sender instanceof Player ? b.personal(((Player)sender).getUniqueId()) : null;
         if (own != null) {
            this.lang().send(sender, "booster.status-personal", "{multiplier}", Boosters.format(own.multiplier), "{time}", Sales.format(own.until - now));
         }

         if (g == null && own == null) {
            this.lang().send(sender, "booster.none");
         }

         if (admin) {
            this.lang()
               .send(
                  sender,
                  "booster.usage",
                  "{label}",
                  label,
                  "{max}",
                  Boosters.format(Math.max(1.01, this.plugin.getConfig().getDouble("booster.max-multiplier", 10.0)))
               );
         }
      }
   }

   private void payToggle(CommandSender sender, String label) {
      if (!perm(sender, "paytoggle")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!(sender instanceof Player)) {
         this.lang().send(sender, "general.players-only");
      } else {
         Player p = (Player)sender;
         if (!this.plugin.getConfig().getBoolean("pay.allow-toggle", false)) {
            this.lang().send(p, "paytoggle.disabled");
         } else if (!this.throttled(p)) {
            String key = "payoff-" + p.getUniqueId();
            this.plugin.tokens().meta(key).whenComplete((off, error) -> {
               if (p.isOnline()) {
                  if (error != null) {
                     this.lang().send(p, "paytoggle.error");
                  } else {
                     boolean nowOff = !"1".equals(off);
                     this.plugin.tokens().meta(key, nowOff ? "1" : null);
                     this.lang().send(p, nowOff ? "paytoggle.refused" : "paytoggle.accepted", "{label}", label);
                  }
               }
            });
         }
      }
   }

   private void withdraw(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "withdraw") || !this.plugin.menus().canOpen(sender, "withdraw")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!(sender instanceof Player)) {
         this.lang().send(sender, "general.players-only");
      } else {
         Player p = (Player)sender;
         if (!this.plugin.getConfig().getBoolean("cheque.enabled", true)) {
            this.lang().send(p, "withdraw.disabled");
         } else if (args.length < 2) {
            this.lang().send(p, "usage.withdraw", "{label}", label);
         } else {
            long amount = args[1].equalsIgnoreCase("all") ? this.plugin.tokens().balance(p.getUniqueId()) : Num.parse(args[1]);
            if (amount <= 0L) {
               this.lang().send(p, "general.invalid-amount", "{input}", args[1]);
            } else {
               long min = Math.max(1L, this.plugin.getConfig().getLong("cheque.min-amount", 1L));
               if (amount < min) {
                  this.lang().send(p, "withdraw.min", "{min}", Num.commas(min));
               } else if (p.getInventory().firstEmpty() < 0) {
                  this.lang().send(p, "withdraw.inventory-full");
               } else if (p.getGameMode() == GameMode.CREATIVE && !p.hasPermission("flaretokens.redeem.creative")) {
                  this.lang().send(p, "withdraw.creative");
               } else {
                  this.plugin.tokens().spend(p, amount, "withdraw", paid -> {
                     if (!paid) {
                        this.lang().send(p, "withdraw.not-enough", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount));
                        Actions.sound(p, "sounds.error");
                     } else {
                        ItemStack cheque = this.plugin.cheques().create(p, amount);
                        Map<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack[]{cheque});

                        for (ItemStack it : left.values()) {
                           p.getWorld().dropItemNaturally(p.getLocation(), it);
                        }

                        this.lang().send(p, "withdraw.done", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount));
                     }
                  });
               }
            }
         }
      }
   }

   private void shop(CommandSender sender, String label, String[] args) {
      if ((perm(sender, "shop") || perm(sender, "openshop")) && this.plugin.menus().canOpen(sender, "shop")) {
         String shop = this.plugin.menus().mainShop();
         Player target = sender instanceof Player ? (Player)sender : null;
         if (args.length >= 2) {
            Player asPlayer = Bukkit.getPlayerExact(args[1]);
            if (this.plugin.menus().get(args[1]) == null && asPlayer != null) {
               target = asPlayer;
               if (args.length >= 3) {
                  shop = args[2];
               }
            } else {
               shop = args[1];
               if (args.length >= 3) {
                  target = Bukkit.getPlayerExact(args[2]);
               }
            }

            if (args.length >= 3 && target == null) {
               this.lang().send(sender, "general.player-not-found", "{target}", args[2]);
               return;
            }
         }

         if (target == null) {
            this.lang().send(sender, "general.players-only");
         } else {
            boolean forOther = !(sender instanceof Player) || !((Player)sender).getUniqueId().equals(target.getUniqueId());
            if (forOther && !perm(sender, "shop.others") && !perm(sender, "openshop.others") && sender instanceof Player) {
               this.lang().send(sender, "general.no-permission");
            } else if (forOther && this.plugin.menus().def(shop) == null) {
               this.lang().send(sender, "shop.not-found", "{shop}", shop);
            } else {
               String shopName = shop;
               Player who = target;
               Sched.run(who, () -> {
                  boolean opened = this.plugin.menus().open(who, shopName, !forOther);
                  if (opened && forOther) {
                     this.lang().send(sender, "shop.opened-for", "{shop}", shopName, "{target}", who.getName());
                  }
               });
            }
         }
      } else {
         this.lang().send(sender, "general.no-permission");
      }
   }

   private void top(CommandSender sender, String label, String[] args) {
      if (perm(sender, "top") && this.plugin.menus().canOpen(sender, "top")) {
         String kind = null;
         boolean chat = false;

         for (int i = 1; i < args.length; i++) {
            if (args[i].equalsIgnoreCase("chat")) {
               chat = true;
            } else if (args[i].equalsIgnoreCase("season") && this.plugin.seasons().key() != null) {
               kind = "season";
            } else if (Periods.kind(args[i]) != null) {
               kind = Periods.kind(args[i]);
            } else if (!args[i].equalsIgnoreCase("balance") && !args[i].equalsIgnoreCase("all")) {
               java.util.List<String> names = new ArrayList<>();
               names.add("balance");
               names.addAll(Arrays.asList(Periods.KINDS));
               if (this.plugin.seasons().key() != null) {
                  names.add("season");
               }
               this.lang().send(sender, "visuals.bad-ranking", "{input}", args[i], "{list}", String.join(", ", names));
               return;
            }
         }

         if (sender instanceof Player && !chat) {
            MenuDef menu = this.plugin.menus().builtin("top");
            if (menu != null && menu.enabled()) {
               this.plugin.menus().openTop((Player)sender, kind == null ? "all" : kind);
               return;
            }
         }

         String period = kind;
         this.plugin.tokens().refreshTop(false, () -> this.showTop(sender, label, period));
      } else {
         this.lang().send(sender, "general.no-permission");
      }
   }

   private void showTop(CommandSender sender, String label, String kind) {
      List<Storage.Account> top = this.plugin.tokens().top(kind);
      if (kind != null) {
         this.lang().send(sender, "top.period-" + kind);
      }

      int size = Math.min(top.size(), Math.max(1, this.plugin.getConfig().getInt("top.size", 10)));
      List<UUID> offline = new ArrayList<>();

      for (int i = 0; i < size; i++) {
         Storage.Account a = top.get(i);
         if (a.uuid != null && Bukkit.getPlayer(a.uuid) == null) {
            offline.add(a.uuid);
         }
      }

      Runnable send = () -> {
         if (!(sender instanceof Player) || ((Player)sender).isOnline()) {
            this.lang().send(sender, "top.header", "{label}", label);
            if (top.isEmpty()) {
               this.lang().send(sender, "top.empty");
            } else {
               for (int ix = 0; ix < size; ix++) {
                  Storage.Account a = top.get(ix);
                  String[] pairs = new String[]{
                     "{position}",
                     String.valueOf(ix + 1),
                     "{name}",
                     a.name != null && !a.name.isEmpty() ? a.name : "?",
                     "{amount}",
                     String.valueOf(a.tokens),
                     "{amount_commas}",
                     Num.commas(a.tokens),
                     "{amount_formatted}",
                     Num.shortFormat(a.tokens)
                  };
                  if (a.uuid != null) {
                     this.lang().sendAbout(sender, Bukkit.getOfflinePlayer(a.uuid), "top.line", pairs);
                  } else {
                     this.lang().send(sender, "top.line", pairs);
                  }
               }
            }

            this.lang().send(sender, "top.footer", "{label}", label);
         }
      };
      boolean placeholders = String.join("\n", this.lang().lines("top.line")).contains("%");
      if (!placeholders || !LuckPermsHook.load(offline, send)) {
         send.run();
      }
   }

   private void quests(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "quests")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!this.plugin.quests().enabled()) {
         this.lang().send(sender, "quests.not-enabled", "{label}", label);
      } else if (!(sender instanceof Player)) {
         this.lang().send(sender, "general.players-only");
      } else {
         Player p = (Player)sender;
         if (args.length > 2 && args[1].equalsIgnoreCase("claim")) {
            Quests.Quest q = this.plugin.quests().get(args[2]);
            if (q == null || !this.plugin.quests().claim(p, q)) {
               this.lang().send(p, "quests.cannot-claim");
            }
         } else if ((args.length < 2 || !args[1].equalsIgnoreCase("list"))
            && this.plugin.menus().canOpen(p, "quests")
            && this.plugin.menus().builtin("quests") != null) {
            this.plugin.menus().open(p, "quests", true);
         } else {
            List<Quests.View> list = this.plugin.quests().views(p);
            if (list.isEmpty()) {
               this.lang().send(p, "quests.none");
            } else {
               this.lang().send(p, "quests.header");

               for (Quests.View v : list) {
                  String key = v.claimed ? "quests.line-claimed" : (v.done ? "quests.line-ready" : "quests.line");
                  this.lang()
                     .send(
                        p,
                        key,
                        "{quest}",
                        v.quest.name,
                        "{progress}",
                        Num.commas(v.progress),
                        "{amount}",
                        Num.commas(v.quest.amount),
                        "{tokens}",
                        Num.commas(v.quest.tokens),
                        "{cycle}",
                        v.quest.cycle,
                        "{time}",
                        this.plugin.quests().timeLeft(v.quest.cycle),
                        "{id}",
                        v.quest.id,
                        "{label}",
                        label
                     );
               }
            }
         }
      }
   }

   private void season(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "season")) {
         this.lang().send(sender, "general.no-permission");
      } else if (this.plugin.seasons().enabled() && this.plugin.seasons().key() != null) {
         String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "info";
         switch (sub) {
            case "top":
               if (sender instanceof Player) {
                  this.plugin.menus().openTop((Player)sender, "season");
               } else {
                  this.plugin.tokens().refreshTop(false, () -> this.showTop(sender, label, "season"));
               }

               return;
            case "history":
            case "winners":
               int n = args.length > 2 ? (int)Num.parse(args[2]) : this.plugin.seasons().number() - 1;
               if (n < 1) {
                  this.lang().send(sender, "seasons.history-none");
                  return;
               }

               this.plugin
                  .seasons()
                  .archived(n)
                  .thenAccept(
                     f -> {
                        if (f != null && f.length >= 4) {
                           this.lang().send(sender, "seasons.history-header", "{season}", f[0]);
                           String[] rows = f[3].isEmpty() ? new String[0] : f[3].split(";");

                           for (int ix = 0; ix < rows.length && ix < 10; ix++) {
                              String[] r = rows[ix].split(":", 3);
                              if (r.length >= 3) {
                                 this.lang()
                                    .send(
                                       sender,
                                       "seasons.history-line",
                                       "{place}",
                                       String.valueOf(ix + 1),
                                       "{player}",
                                       r[1],
                                       "{amount}",
                                       Num.commas(Num.parse(r[2]))
                                    );
                              }
                           }
                        } else {
                           this.lang().send(sender, "seasons.history-none");
                        }
                     }
                  );
               return;
            case "end":
               if (!perm(sender, "seasonadmin")) {
                  this.lang().send(sender, "general.no-permission");
                  return;
               }

               this.plugin.seasons().finish(true);
               this.lang().send(sender, "seasons.ending");
               return;
            default:
               String place = "-";
               long mine = 0L;
               if (sender instanceof Player) {
                  Player p = (Player)sender;
                  List<Storage.Account> top = this.plugin.tokens().top("season");

                  for (int i = 0; i < top.size(); i++) {
                     if (p.getUniqueId().equals(top.get(i).uuid)) {
                        place = "#" + (i + 1);
                        mine = top.get(i).tokens;
                     }
                  }
               }

               this.lang()
                  .send(
                     sender,
                     "seasons.info",
                     "{season}",
                     this.plugin.seasons().name(),
                     "{time}",
                     this.plugin.seasons().timeLeft(),
                     "{place}",
                     place,
                     "{amount}",
                     Num.commas(mine),
                     "{label}",
                     label
                  );
         }
      } else {
         this.lang().send(sender, "seasons.not-enabled", "{label}", label);
      }
   }

   private void change(CommandSender sender, String label, String[] args, String what) {
      if (!perm(sender, what)) {
         this.lang().send(sender, "general.no-permission");
      } else {
         List<String> a = new ArrayList<>(Arrays.asList(args));
         boolean silent = a.removeIf(s -> s.equalsIgnoreCase("-s"));
         if (a.size() < 3) {
            this.lang().send(sender, "usage." + what, "{label}", label);
         } else {
            String targetName = a.get(1);
            long amount = Num.parse(a.get(2));
            if (amount >= 0L && (amount != 0L || what.equals("set"))) {
               String cause = "command by " + sender.getName();
               String ac = Num.commas(amount);
               if (everyone(targetName)) {
                  if (what.equals("set")) {
                     this.lang().send(sender, "usage.set", "{label}", label);
                  } else {
                     int count = 0;
                     long total = 0L;

                     for (Player p : Bukkit.getOnlinePlayers()) {
                        count++;
                        long one = amount;
                        if (what.equals("give")) {
                           this.plugin.tokens().give(p.getUniqueId(), p.getName(), amount, cause);
                        } else {
                           // nobody goes below 0: what is really taken is at most the balance
                           one = Math.min(amount, Math.max(0L, this.plugin.tokens().balance(p.getUniqueId())));
                           this.plugin.tokens().take(p.getUniqueId(), p.getName(), amount, false, cause);
                        }

                        total += one;
                        if (!silent && one > 0L) {
                           this.notify(p, what, one);
                        }
                     }

                     if (what.equals("remove")) {
                        ac = Num.commas(total);
                     }

                     dev.tmdevelopment.flaretokens.data.AdminLog.log(sender, what + "-all", "*", what.equals("remove") ? total : amount, count + " online");

                     this.lang()
                        .send(
                           sender,
                           what.equals("give") ? "admin.give-all" : "admin.remove-all",
                           "{amount}",
                           String.valueOf(amount),
                           "{amount_commas}",
                           ac,
                           "{count}",
                           String.valueOf(count)
                        );
                  }
               } else {
                  this.plugin
                     .tokens()
                     .find(targetName)
                     .thenAccept(
                        acc -> {
                           if (acc == null) {
                              this.lang().send(sender, "general.player-not-found", "{target}", targetName);
                           } else {
                              String name = nameOf(acc, targetName);
                              CompletableFuture<Long> balanceBefore = !what.equals("remove")
                                 ? CompletableFuture.completedFuture(0L)
                                 : (
                                    this.plugin.tokens().isLoaded(acc.uuid)
                                       ? CompletableFuture.completedFuture(this.plugin.tokens().balance(acc.uuid))
                                       : this.plugin.tokens().fetch(acc.uuid)
                                 );
                              balanceBefore.whenComplete(
                                 (known, error) -> {
                                    long before = known == null ? -1L : known;
                                    CompletableFuture<Long> f;
                                    if (what.equals("give")) {
                                       f = this.plugin.tokens().give(acc.uuid, name, amount, cause);
                                    } else if (what.equals("remove")) {
                                       f = this.plugin.tokens().take(acc.uuid, name, amount, false, cause);
                                    } else {
                                       f = this.plugin.tokens().set(acc.uuid, name, amount, cause);
                                    }

                                    f.thenAccept(
                                       after -> {
                                          if (after == -2L) {
                                             this.lang().send(sender, "general.cancelled");
                                          } else {
                                             long shown = what.equals("remove") && before >= 0L
                                                ? Math.max(0L, Math.min(amount, before - Math.max(0L, after)))
                                                : amount;
                                             dev.tmdevelopment.flaretokens.data.AdminLog.log(sender, what, name, shown, "-> " + Math.max(0L, after) + (silent ? " (-s)" : ""));
                                             this.lang()
                                                .send(
                                                   sender,
                                                   "admin." + what,
                                                   "{target}",
                                                   name,
                                                   "{amount}",
                                                   String.valueOf(shown),
                                                   "{amount_commas}",
                                                   Num.commas(shown),
                                                   "{tokens_after}",
                                                   Num.commas(Math.max(0L, after))
                                                );
                                             Player online = Bukkit.getPlayer(acc.uuid);
                                             if (online != null
                                                && !silent
                                                && (!(sender instanceof Player) || !((Player)sender).getUniqueId().equals(acc.uuid) || !what.equals("set"))) {
                                                this.notify(online, what, what.equals("set") ? Math.max(0L, after) : shown);
                                             }
                                          }
                                       }
                                    );
                                 }
                              );
                           }
                        }
                     );
               }
            } else {
               this.lang().send(sender, "general.invalid-amount", "{input}", a.get(2));
            }
         }
      }
   }

   private void notify(Player p, String what, long amount) {
      this.lang()
         .send(p, "received." + what, "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount), "{amount_formatted}", Num.shortFormat(amount));
      if (what.equals("give")) {
         Actions.sound(p, "sounds.receive");
      }
   }

   private void migrate(CommandSender sender, String label, String[] args, boolean importCommand) {
      // /tokens import only imports (from another plugin or a file); /tokens migrate only moves the storage
      boolean importing = importCommand;
      if (importing ? perm(sender, "import") || perm(sender, "migrate") : perm(sender, "migrate")) {
         if (args.length < 2) {
            if (importing && sender instanceof org.bukkit.entity.Player) {
               new dev.tmdevelopment.flaretokens.menu.ImportMenu(this.plugin, (org.bukkit.entity.Player) sender).openLater();
            } else {
               this.lang().send(sender, importing ? "usage.import" : "usage.migrate", "{label}", label);
            }
         } else {
            String target = args[1].toLowerCase(Locale.ROOT);
            if (!importing) {
               if (target.equals("file")) {
                  target = "yaml";
               }

               if (target.equals("mariadb")) {
                  target = "mysql";
               }

               if (!target.equals("yaml") && !target.equals("sqlite") && !target.equals("mysql")) {
                  this.lang().send(sender, "usage.migrate", "{label}", label);
               } else {
                  String current = this.plugin.tokens().storage().type();
                  if (!current.equals(target) && (!target.equals("mysql") || !current.equals("mariadb"))) {
                     Storage to = this.plugin.createStorage(target);
                     String t = target;
                     this.lang().send(sender, "admin.migrate-start", "{target}", t);
                     this.plugin.tokens().migrate(to, result -> {
                        if (result.startsWith("error: ")) {
                           this.lang().send(sender, "admin.migrate-error", "{error}", result.substring(7));
                        } else {
                           dev.tmdevelopment.flaretokens.data.AdminLog.log(sender, "migrate", t, 0L, result + " accounts");
                           this.lang().send(sender, "admin.migrate-done", "{target}", t, "{count}", result);
                        }
                     });
                  } else {
                     this.lang().send(sender, "admin.migrate-same", "{target}", target);
                  }
               }
            } else {
               this.importFrom(sender, label, args, target);
            }
         }
      } else {
         this.lang().send(sender, "general.no-permission");
      }
   }

   private void importFrom(CommandSender sender, String label, String[] args, String what) {
      String file = (what.equals("from") || what.equals("file")) && args.length >= 3 ? args[2] : null;
      if ((what.equals("from") || what.equals("file")) && file == null) {
         this.lang().send(sender, "import.usage", "{label}", label);
      } else {
         boolean confirm = args[args.length - 1].equalsIgnoreCase("confirm");
         String again = "/" + label + " import " + what + (file != null ? " " + file : "") + " confirm";
         this.lang().send(sender, "import.reading");
         Sched.async(
            () -> {
               Importer.Result r;
               try {
                  r = Importer.read(this.plugin, what, file);
               } catch (Throwable var9) {
                  String msg = var9 instanceof IllegalArgumentException ? var9.getMessage() : var9.getClass().getSimpleName() + ": " + var9.getMessage();
                  Sched.globalNext(() -> this.lang().send(sender, "import.error", "{error}", this.lang().reason(String.valueOf(msg))));
                  return;
               }

               Sched.globalNext(
                  () -> {
                     Importer.resolveNames(r);
                     if (!r.unknownNames.isEmpty()) {
                        this.lang()
                           .send(
                              sender,
                              "import.unknown-names",
                              "{count}",
                              String.valueOf(r.unknownNames.size()),
                              "{names}",
                              String.join(", ", r.unknownNames.subList(0, Math.min(10, r.unknownNames.size())))
                           );
                     }

                     String count = Num.commas(r.values.size());
                     String total = Num.commas(Importer.total(r));
                     if (r.values.isEmpty()) {
                        this.lang().send(sender, "import.empty", "{source}", r.source);
                     } else if (!confirm) {
                        this.lang()
                           .send(
                              sender,
                              "import.found",
                              "{source}",
                              r.source,
                              "{count}",
                              count,
                              "{total}",
                              total,
                              "{skipped}",
                              String.valueOf(r.skipped),
                              "{command}",
                              again
                           );
                     } else {
                        this.lang().send(sender, "import.start", "{count}", count);
                        this.plugin.tokens().importAll(r.names, r.values, result -> {
                           if (result.startsWith("error: ")) {
                              this.lang().send(sender, "import.error", "{error}", this.lang().reason(result.substring(7)));
                           } else {
                              dev.tmdevelopment.flaretokens.data.AdminLog.log(sender, "import", r.source, Long.parseLong(result), total);
                              this.lang().send(sender, "import.done", "{count}", Num.commas(Long.parseLong(result)), "{source}", r.source, "{total}", total);
                           }

                           this.plugin.getLogger().info("Imported " + result + " balances from " + r.source + ".");
                        });
                     }
                  }
               );
            }
         );
      }
   }

   private void history(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "history")) {
         this.lang().send(sender, "general.no-permission");
      } else {
         boolean other = args.length >= 2 && (!(sender instanceof Player) || !args[1].equalsIgnoreCase(sender.getName()));
         if (!other) {
            if (!(sender instanceof Player)) {
               this.lang().send(sender, "usage.history", "{label}", label);
            } else {
               Player p = (Player)sender;
               this.plugin.menus().openHistory(p, p.getUniqueId(), p.getName(), null);
            }
         } else if (!perm(sender, "history.others")) {
            this.lang().send(sender, "general.no-permission");
         } else {
            String name = args[1];
            int page = args.length >= 3 ? Math.max(1, (int)Num.parse(args[2])) : 1;
            if (!this.throttled(sender)) {
               this.plugin
                  .tokens()
                  .find(name)
                  .thenAccept(
                     acc -> {
                        if (acc == null) {
                           this.lang().send(sender, "general.player-not-found", "{target}", name);
                        } else {
                           String shown = nameOf(acc, name);
                           if (sender instanceof Player) {
                              this.plugin.menus().openHistory((Player)sender, acc.uuid, shown, null);
                           } else {
                              int size = 10;
                              this.plugin
                                 .tokens()
                                 .history(acc.uuid, (page - 1) * size, size)
                                 .thenAccept(
                                    list -> {
                                       this.lang().send(sender, "history.header", "{target}", shown, "{page}", String.valueOf(page));
                                       if (list.isEmpty()) {
                                          this.lang().send(sender, "history.empty");
                                       }

                                       SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT);

                                       for (Storage.Tx t : list) {
                                          String kind = t.action == null ? "" : t.action.toLowerCase(Locale.ROOT);
                                          this.lang()
                                             .send(
                                                sender,
                                                "history.line",
                                                "{date}",
                                                f.format(new Date(t.time)),
                                                "{sign}",
                                                kind.equals("take") ? "-" : (kind.equals("set") ? "=" : "+"),
                                                "{amount}",
                                                Num.commas(t.amount),
                                                "{balance}",
                                                Num.commas(t.balance),
                                                "{cause}",
                                                t.cause != null && !t.cause.isEmpty() ? t.cause : "-",
                                                "{server}",
                                                t.server == null ? "-" : t.server
                                             );
                                       }
                                    }
                                 );
                           }
                        }
                     }
                  );
            }
         }
      }
   }

   private void sale(CommandSender sender, String label, String[] args) {
      Sales sales = this.plugin.sales();
      if (args.length < 2) {
         if (sales.active()) {
            this.lang()
               .send(
                  sender,
                  "sale.status",
                  "{percent}",
                  String.valueOf(sales.percentNow()),
                  "{time}",
                  sales.timeLeft(),
                  "{shop}",
                  sales.scope().equals("*") ? this.lang().raw("sale.every-shop") : sales.scope()
               );
         } else {
            this.lang().send(sender, "sale.none");
         }

         if (perm(sender, "sale")) {
            this.lang().send(sender, "sale.usage", "{label}", label);
         }
      } else if (!perm(sender, "sale")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!args[1].equalsIgnoreCase("stop") && !args[1].equalsIgnoreCase("end")) {
         long pct = Num.parse(args[1].replace("%", ""));
         long ms = args.length >= 3 ? Sales.duration(args[2]) : -1L;
         if (pct > 0L && pct <= 100L && ms > 0L) {
            String shop = args.length >= 4 ? args[3] : null;
            if (shop != null && this.plugin.menus().get(shop) == null) {
               this.lang().send(sender, "shop.not-found", "{shop}", shop);
            } else {
               sales.begin((int)pct, ms, shop);
            }
         } else {
            this.lang().send(sender, "sale.usage", "{label}", label);
         }
      } else {
         if (!sales.active()) {
            this.lang().send(sender, "sale.none");
         } else {
            sales.end(true);
         }
      }
   }

   private void editor(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "editor")) {
         this.lang().send(sender, "general.no-permission");
      } else if (!(sender instanceof Player)) {
         this.lang().send(sender, "general.players-only");
      } else {
         Player p = (Player)sender;
         if (args.length < 2) {
            new LayoutListMenu(this.plugin, p).open();
         } else {
            MenuDef def = this.plugin.menus().def(args[1]);
            if (def == null) {
               this.lang().send(p, "shop.not-found", "{shop}", args[1]);
            } else {
               new EditorSession(this.plugin, p, def).open();
            }
         }
      }
   }

   private void version(CommandSender sender, String label, String[] args) {
      if (!perm(sender, "version")) {
         this.lang().send(sender, "general.no-permission");
      } else if (args.length > 1 && args[1].toLowerCase(Locale.ROOT).startsWith("perm")) {
         this.permissions(sender);
      } else {
         UpdateChecker u = this.plugin.updates();
         boolean[] answered = new boolean[]{false};
         u.check(sender.hasPermission("flaretokens.admin"), state -> {
            answered[0] = true;
            if (!(sender instanceof Player) || ((Player)sender).isOnline()) {
               this.about(sender, label, state);
            }
         });
         if (!answered[0]) {
            this.lang().send(sender, "about.checking");
         }
      }
   }

   private void about(CommandSender sender, String label, UpdateChecker.State state) {
      UpdateChecker u = this.plugin.updates();
      String[] base = new String[]{
         "{label}",
         label,
         "{version}",
         u.current(),
         "{latest}",
         u.latest() == null ? "?" : u.latest(),
         "{url}",
         "https://github.com/numachiamatinu/FlareTokens/releases/latest"
      };
      this.lang().send(sender, "about.header", base);
      switch (state) {
         case AVAILABLE:
            this.lang().send(sender, "about.outdated", base);
            break;
         case LATEST:
            this.lang().send(sender, "about.latest", base);
            break;
         case OFF:
            this.lang().send(sender, "about.check-off", base);
            break;
         default:
            this.lang().send(sender, "about.failed", base);
      }

      String sep = this.lang().raw("about.separator");
      StringBuilder hooks = new StringBuilder();
      String[][] list = new String[][]{
         {"PlaceholderAPI", String.valueOf(Placeholders.papi())},
         {"LuckPerms", String.valueOf(LuckPermsHook.installed())},
         {"Vault", String.valueOf(VaultHook.available())},
         {"ItemsAdder", String.valueOf(enabled("ItemsAdder"))},
         {"ExecutableItems", String.valueOf(enabled("ExecutableItems"))}
      };

      for (String[] h : list) {
         if (hooks.length() > 0) {
            hooks.append(sep);
         }

         hooks.append(this.lang().raw(Boolean.parseBoolean(h[1]) ? "about.hooked" : "about.missing").replace("{hook}", h[0]));
      }

      this.lang()
         .send(
            sender,
            "about.info",
            "{label}",
            label,
            "{version}",
            u.current(),
            "{server}",
            Bukkit.getName(),
            "{minecraft}",
            Ver.text(),
            "{java}",
            System.getProperty("java.version", "?"),
            "{storage}",
            this.plugin.tokens().storage().type(),
            "{notifier}",
            this.lang().raw(u.enabled() ? "about.notifier-on" : "about.notifier-off"),
            "{hooks}",
            hooks.toString()
         );
   }

   private static boolean enabled(String plugin) {
      Plugin p = Bukkit.getPluginManager().getPlugin(plugin);
      return p != null && p.isEnabled();
   }

   private void permissions(CommandSender sender) {
      this.lang().send(sender, "about.permissions.header");

      for (Permission perm : this.plugin.getDescription().getPermissions()) {
         String def;
         switch (perm.getDefault()) {
            case TRUE:
               def = this.lang().raw("about.permissions.everyone");
               break;
            case OP:
               def = this.lang().raw("about.permissions.op");
               break;
            case NOT_OP:
               def = this.lang().raw("about.permissions.not-op");
               break;
            default:
               def = this.lang().raw("about.permissions.nobody");
         }

         String desc = perm.getDescription() != null && !perm.getDescription().isEmpty() ? perm.getDescription() : "-";
         this.lang().send(sender, "about.permissions.line", "{permission}", perm.getName(), "{description}", desc, "{default}", def);
      }
   }

   private static String nameOf(Storage.Account acc, String fallback) {
      if (acc.name != null && !acc.name.isEmpty()) {
         return acc.name;
      } else {
         OfflinePlayer op = Bukkit.getOfflinePlayer(acc.uuid);
         return op.getName() != null ? op.getName() : fallback;
      }
   }

   public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
      if (args.length == 1) {
         List<String> out = new ArrayList<>();

         for (String s : SUBS) {
            String need = s.equals("leaderboard") || s.equals("podium") || s.equals("toast") || s.equals("pack") ? "visuals" : s.equals("layout") ? "editor" : (s.equals("about") ? "version" : (!s.equals("booster") && !s.equals("vote") ? s : "balance"));
            if (!this.hidden(s) && (s.equals("help") || perm(sender, need)) && s.startsWith(args[0].toLowerCase(Locale.ROOT))) {
               out.add(s);
            }
         }

         return out;
      } else {
         String sub = args[0].toLowerCase(Locale.ROOT);
         if (args.length != 2 || !sub.equals("web") || !sender.hasPermission("flaretokens.admin.web") && !sender.hasPermission("flaretokens.admin")) {
            if ((sub.equals("leaderboard") || sub.equals("lb") || sub.equals("podium")) && perm(sender, "visuals")) {
               if (args.length == 2) {
                  return filter(sub.equals("podium") ? Arrays.asList("create", "place", "unplace", "tool", "title", "ranking", "delete", "list")
                     : Arrays.asList("create", "move", "ranking", "size", "columns", "style", "delete", "list"), args[1]);
               }

               if (args.length == 3) {
                  return filter(this.plugin.visuals().boards().ids(sub.equals("podium") ? "podiums" : "leaderboards"), args[2]);
               }

               if (args.length == 4 && (args[1].equalsIgnoreCase("create") || args[1].equalsIgnoreCase("ranking"))) {
                  return filter(dev.tmdevelopment.flaretokens.visual.VisualsCommand.RANKINGS, args[3]);
               }

               if (args.length == 4 && args[1].equalsIgnoreCase("columns") && !sub.equals("podium")) {
                  return filter(Arrays.asList("auto", "1", "2", "3", "4"), args[3]);
               }

               if (args.length == 4 && args[1].equalsIgnoreCase("style")) {
                  org.bukkit.configuration.ConfigurationSection st = this.plugin.visuals().config().getConfigurationSection(sub.equals("podium") ? "podiums.styles" : "leaderboards.styles");
                  return filter(st == null ? new ArrayList<>() : new ArrayList<>(st.getKeys(false)), args[3]);
               }

               if (args.length == 4 && (args[1].equalsIgnoreCase("place") || args[1].equalsIgnoreCase("unplace"))) {
                  return filter(Arrays.asList("1", "2", "3", "4", "5"), args[3]);
               }

               return new ArrayList<>();
            }

            if (args.length == 2) {
               switch (sub) {
                  case "shop":
                  case "open":
                     return filter(new ArrayList<>(this.plugin.menus().names()), args[1]);
                  case "editor":
                  case "layout":
                     List<String> all = new ArrayList<>(this.plugin.menus().names());
                     all.addAll(MenuManager.BUILTIN);
                     return filter(all, args[1]);
                  case "menus":
                     return perm(sender, "settings") ? filter(Collections.singletonList("reset"), args[1]) : Collections.emptyList();
                  case "sale":
                     return filter(Arrays.asList("10", "20", "50", "stop"), args[1]);
                  case "about":
                  case "version":
                  case "ver":
                     return perm(sender, "version") ? filter(Collections.singletonList("permissions"), args[1]) : Collections.emptyList();
                  case "migrate":
                     return filter(Arrays.asList("yaml", "sqlite", "mysql"), args[1]);
                  case "import":
                  case "importer":
                     return filter(Arrays.asList("tokenmanager", "playerpoints", "coinsengine", "beasttokens", "tokenenchant", "gemseconomy", "file"), args[1]);
                  case "withdraw":
                     return Arrays.asList("100", "1000", "all");
                  case "exchange":
                  case "convert":
                     return filter(Arrays.asList("buy", "sell", "xp", "levels"), args[1]);
                  case "booster":
                  case "boosters":
                  case "boost":
                     return perm(sender, "booster") ? filter(Arrays.asList("2", "1.5", "3", "stop"), args[1]) : Collections.emptyList();
                  case "daily":
                  case "reward":
                  case "top":
                     return filter(Arrays.asList("daily", "weekly", "monthly", "season", "chat"), args[1]);
                  case "vote":
                  case "paytoggle":
                  case "reload":
                  case "help":
                  case "menu":
                  case "settings":
                     return Collections.emptyList();
                  default:
                     List<String> names = players(args[1]);
                     if ((sub.equals("give") || sub.equals("add") || sub.equals("remove") || sub.equals("take"))
                        && perm(sender, sub.equals("add") ? "give" : (sub.equals("take") ? "remove" : sub))) {
                        names.add(0, "*");
                        names.add(1, "all");
                     }

                     return names;
               }
            } else if (args.length == 3) {
               switch (sub) {
                  case "pay":
                  case "give":
                  case "add":
                  case "remove":
                  case "take":
                  case "set":
                     return Arrays.asList("10", "100", "1000");
                  case "shop":
                  case "open":
                     return players(args[2]);
                  case "sale":
                     return filter(Arrays.asList("30m", "1h", "2h", "1d", "7d"), args[2]);
                  case "exchange":
                  case "convert":
                     return !args[1].equalsIgnoreCase("sell") && !args[1].equalsIgnoreCase("xp")
                        ? Arrays.asList("10", "100", "1000")
                        : Arrays.asList("10", "100", "1000", "all");
                  case "booster":
                  case "boosters":
                  case "boost":
                     if (!perm(sender, "booster")) {
                        return Collections.emptyList();
                     } else {
                        if (args[1].equalsIgnoreCase("stop")) {
                           List<String> names = players(args[2]);
                           names.add(0, "*");
                           names.add(1, "all");
                           return names;
                        }

                        return filter(Arrays.asList("30m", "1h", "2h", "1d"), args[2]);
                     }
                  default:
                     return Collections.emptyList();
               }
            } else if (args.length == 4
               && (sub.equals("booster") || sub.equals("boosters") || sub.equals("boost"))
               && perm(sender, "booster")
               && !args[1].equalsIgnoreCase("stop")) {
               List<String> names = players(args[3]);
               names.add(0, "*");
               names.add(1, "all");
               return names;
            } else if (args.length == 4 && sub.equals("sale")) {
               return filter(new ArrayList<>(this.plugin.menus().names()), args[3]);
            } else {
               return args.length != 4 || !sub.equals("give") && !sub.equals("remove") && !sub.equals("set") && !sub.equals("add") && !sub.equals("take")
                  ? Collections.emptyList()
                  : Collections.singletonList("-s");
            }
         } else {
            List<String> w = new ArrayList<>();

            for (String x : WebEditor.words()) {
               if (x.startsWith(args[1].toLowerCase(Locale.ROOT))) {
                  w.add(x);
               }
            }

            return w;
         }
      }
   }

   private static List<String> players(String start) {
      List<String> out = new ArrayList<>();
      String s = start.toLowerCase(Locale.ROOT);

      for (Player p : Bukkit.getOnlinePlayers()) {
         if (p.getName().toLowerCase(Locale.ROOT).startsWith(s)) {
            out.add(p.getName());
         }
      }

      return out;
   }

   private static List<String> filter(List<String> list, String start) {
      List<String> out = new ArrayList<>();
      String s = start.toLowerCase(Locale.ROOT);

      for (String x : list) {
         if (x.toLowerCase(Locale.ROOT).startsWith(s)) {
            out.add(x);
         }
      }

      return out;
   }
}
