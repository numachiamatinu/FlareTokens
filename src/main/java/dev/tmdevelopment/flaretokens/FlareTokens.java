package dev.tmdevelopment.flaretokens;

import dev.tmdevelopment.flaretokens.command.TokensCommand;
import dev.tmdevelopment.flaretokens.config.ConfigUpdater;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.config.Migration;
import dev.tmdevelopment.flaretokens.config.SafeYaml;
import dev.tmdevelopment.flaretokens.data.SqlStorage;
import dev.tmdevelopment.flaretokens.data.Storage;
import dev.tmdevelopment.flaretokens.data.TokenManager;
import dev.tmdevelopment.flaretokens.data.YamlStorage;
import dev.tmdevelopment.flaretokens.feature.Boosters;
import dev.tmdevelopment.flaretokens.feature.Cheques;
import dev.tmdevelopment.flaretokens.feature.Daily;
import dev.tmdevelopment.flaretokens.feature.DiscordWebhook;
import dev.tmdevelopment.flaretokens.feature.Drops;
import dev.tmdevelopment.flaretokens.feature.DynamicPrices;
import dev.tmdevelopment.flaretokens.feature.PlayerListener;
import dev.tmdevelopment.flaretokens.feature.Playtime;
import dev.tmdevelopment.flaretokens.feature.Quests;
import dev.tmdevelopment.flaretokens.feature.Sales;
import dev.tmdevelopment.flaretokens.feature.Seasons;
import dev.tmdevelopment.flaretokens.feature.ShopSigns;
import dev.tmdevelopment.flaretokens.feature.UpdateChecker;
import dev.tmdevelopment.flaretokens.feature.Votes;
import dev.tmdevelopment.flaretokens.hook.LuckPermsHook;
import dev.tmdevelopment.flaretokens.hook.PapiExpansion;
import dev.tmdevelopment.flaretokens.hook.VaultHook;
import dev.tmdevelopment.flaretokens.install.DependencyInstaller;
import dev.tmdevelopment.flaretokens.menu.ChatInput;
import dev.tmdevelopment.flaretokens.menu.EditorStash;
import dev.tmdevelopment.flaretokens.menu.MenuListener;
import dev.tmdevelopment.flaretokens.menu.MenuManager;
import dev.tmdevelopment.flaretokens.menu.SkinGate;
import dev.tmdevelopment.flaretokens.stats.TMDStats;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Currency;
import dev.tmdevelopment.flaretokens.util.Headers;
import dev.tmdevelopment.flaretokens.util.Materials;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import dev.tmdevelopment.flaretokens.util.Ver;
import dev.tmdevelopment.flaretokens.web.WebEditor;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class FlareTokens extends JavaPlugin {
   private static FlareTokens instance;
   private Lang lang;
   private TokenManager tokens;
   private MenuManager menus;
   private EditorStash editorStash;
   private Cheques cheques;
   private Drops drops;
   private TMDStats stats;
   private UpdateChecker updates;
   private Sales sales;
   private Boosters boosters;
   private dev.tmdevelopment.flaretokens.feature.Economy economy;
   private dev.tmdevelopment.flaretokens.feature.Social social;
   private dev.tmdevelopment.flaretokens.visual.Visuals visuals;
   private Daily daily;
   private Seasons seasons;
   private Quests quests;
   private DynamicPrices prices;
   private Playtime playtime;
   private DiscordWebhook discord;
   private Votes votes;
   private Sched.Task playtimeTask;
   private dev.tmdevelopment.flaretokens.feature.Showcase showcase;
   private ChatInput chatInput;
   private final List<Sched.Task> tasks = new ArrayList<>();
   private TokensCommand mainExecutor;
   private final List<Command> aliasCommands = new ArrayList<>();
   private WebEditor webEditor;

   public static FlareTokens get() {
      return instance;
   }

   public void onEnable() {
      instance = this;
      Sched.init(this);
      long start = System.currentTimeMillis();
      Materials.init(this.getLogger());
      Migration.run(this);
      this.saveDefaultConfig();
      File configFile = new File(this.getDataFolder(), "config.yml");
      String mistake = SafeYaml.problem(configFile);
      if (mistake != null) {
         File copy = SafeYaml.backup(configFile, this.getLogger());
         this.getLogger().severe("config.yml has a mistake (" + mistake + ").");
         this.getLogger()
            .severe("The file was left as it is" + (copy != null ? " and a copy was saved as " + copy.getName() : "") + ". Fix it and restart the server.");
         this.getLogger().severe("FlareTokens is disabled so that no balance is read from the wrong place.");
         Bukkit.getPluginManager().disablePlugin(this);
      } else {
         Headers.sync(this, configFile, "config.yml");
         this.reloadConfig();
         this.updateConfig();
         Num.setSuffixes(this.getConfig().getStringList("format.suffixes"));
         Text.setSmallCaps(this.getConfig().getString("format.small-caps", "auto"));
         this.setAppearance();
         boolean papi = Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
         Placeholders.setPapi(papi);
         this.lang = new Lang(this);
         this.lang.load();
         Storage storage = this.createStorage(this.getConfig().getString("storage.type", "sqlite"));
         this.tokens = new TokenManager(this, storage);
         dev.tmdevelopment.flaretokens.data.AdminLog.init(this);

         try {
            this.tokens.open();
         } catch (Throwable var9) {
            this.getLogger().severe("Could not open the storage (" + storage.type() + "): " + var9.getMessage());
            this.getLogger().severe("Check storage: in config.yml. FlareTokens is disabled to keep your balances safe.");
            this.tokens = null;
            Bukkit.getPluginManager().disablePlugin(this);
            return;
         }

         VaultHook.setup();
         LuckPermsHook.reset();
         this.sales = new Sales(this);
         this.boosters = new Boosters(this);
         this.economy = new dev.tmdevelopment.flaretokens.feature.Economy(this);
         this.social = new dev.tmdevelopment.flaretokens.feature.Social(this);
         this.visuals = new dev.tmdevelopment.flaretokens.visual.Visuals(this);
         this.daily = new Daily(this);
         this.seasons = new Seasons(this);
         this.quests = new Quests(this);
         this.prices = new DynamicPrices(this);
         this.playtime = new Playtime(this);
         this.discord = new DiscordWebhook(this);
         this.chatInput = new ChatInput(this);
         this.showcase = new dev.tmdevelopment.flaretokens.feature.Showcase(this);
         this.showcase.load();
         this.menus = new MenuManager(this);
         this.menus.load();
         this.cheques = new Cheques(this);
         this.cheques.secret(this.tokens.chequeSecret());
         this.drops = new Drops(this);
         this.drops.load();
         this.drops.loadPlaced();
         this.updates = new UpdateChecker(this);
         Bukkit.getPluginManager().registerEvents(new PlayerListener(this), this);
         SkinGate.init(this);
         SkinGate.configure();
         Bukkit.getPluginManager().registerEvents(this.updates, this);
         Bukkit.getPluginManager().registerEvents(this.chatInput, this);
         Bukkit.getPluginManager().registerEvents(this.showcase, this);
         MenuListener menuListener = new MenuListener(this);
         Bukkit.getPluginManager().registerEvents(menuListener, this);
         try {
            Class.forName("org.bukkit.event.inventory.PrepareAnvilEvent");
            Bukkit.getPluginManager().registerEvents(new dev.tmdevelopment.flaretokens.menu.AnvilListener(menuListener), this);
         } catch (ClassNotFoundException ignored) {
            // 1.8: no anvil menus
         }
         this.editorStash = new EditorStash(this);
         Bukkit.getPluginManager().registerEvents(this.editorStash, this);
         this.editorStash.start();
         Bukkit.getPluginManager().registerEvents(this.cheques, this);
         Bukkit.getPluginManager().registerEvents(this.drops, this);
         Bukkit.getPluginManager().registerEvents(this.social, this);
         Bukkit.getPluginManager().registerEvents(this.visuals, this);
         Bukkit.getPluginManager().registerEvents(new ShopSigns(this), this);
         Bukkit.getPluginManager().registerEvents(this.playtime, this);
         Bukkit.getPluginManager().registerEvents(this.quests, this);
         this.votes = new Votes(this);
         this.votes.hook();
         PluginCommand cmd = this.getCommand("flaretokens");
         if (cmd != null) {
            TokensCommand executor = new TokensCommand(this);
            this.mainExecutor = executor;
            cmd.setExecutor(executor);
            cmd.setTabCompleter(executor);
            Bukkit.getPluginManager().registerEvents(executor, this);
         }

         this.registerAliases();
         if (papi) {
            this.registerPapi();
         }

         new DependencyInstaller(this).run(name -> {
            if (name.equalsIgnoreCase("PlaceholderAPI") && Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
               Placeholders.setPapi(true);
               this.registerPapi();
            }

            if (name.equalsIgnoreCase("Vault")) {
               VaultHook.setup();
            }
         });
         Sched.globalLater(40L, VaultHook::setup);
         Sched.globalLater(60L, this::checkTokensCommand);
         this.startTasks();
         this.sales.start();
         this.boosters.start();
         this.daily.reload();
         this.seasons.start0();
         this.quests.load();
         this.loadOnline();
         this.visuals.load();
         this.startMetrics();
         this.banner(papi, System.currentTimeMillis() - start);
         this.updates.checkAtStartup();
      }
   }

   public void onDisable() {
      if (this.showcase != null) {
         this.showcase.endAll();
      }

      if (this.visuals != null) {
         this.visuals.stop();
      }

      if (this.webEditor != null) {
         this.webEditor.shutdown();
      }

      if (this.drops != null) {
         this.drops.savePlaced();
      }

      for (Sched.Task t : this.tasks) {
         t.cancel();
      }

      this.tasks.clear();
      if (this.playtimeTask != null) {
         this.playtimeTask.cancel();
      }

      this.playtimeTask = null;
      if (this.stats != null) {
         this.stats.shutdown();
      }

      if (this.seasons != null) {
         this.seasons.stop();
      }

      if (this.quests != null) {
         this.quests.stop();
      }

      if (this.sales != null) {
         this.sales.stop();
      }

      if (this.boosters != null) {
         this.boosters.stop();
      }

      if (this.discord != null) {
         this.discord.shutdown();
      }

      if (this.menus != null) {
         this.menus.shutdown();
      }

      if (this.editorStash != null) {
         this.editorStash.shutdown();
      }

      if (this.tokens != null) {
         this.tokens.shutdown();
      }

      instance = null;
   }

   private void startTasks() {
      for (Sched.Task t : this.tasks) {
         t.cancel();
      }

      this.tasks.clear();
      String type = this.tokens.storage().type();
      long refresh = this.getConfig().getLong("storage.refresh-seconds", 10L);
      if ((type.equals("mysql") || type.equals("mariadb")) && refresh > 0L) {
         this.tasks.add(Sched.timer(refresh * 20L, refresh * 20L, () -> this.tokens.refreshOnline()));
      }

      if (this.tokens.storage().shared()) {
         long sync = Math.max(1L, this.getConfig().getLong("network.sync-seconds", 1L));
         this.tasks.add(Sched.timer(40L, sync * 20L, () -> this.tokens.pollChanges()));
         this.tasks.add(Sched.timer(60L, 600L, () -> this.network.beat()));
      }

      this.tasks.add(Sched.timer(100L, 100L, () -> {
         this.tokens.retryFailed();
         this.tokens.flushEarned();
      }));
      long top = Math.max(10L, this.getConfig().getLong("top.refresh-seconds", 60L));
      this.tasks.add(Sched.timer(top * 20L, top * 20L, () -> this.tokens.refreshTop()));
      if (type.equals("yaml")) {
         this.tasks.add(Sched.timer(200L, 200L, () -> this.tokens.flushAsync()));
      }

      // interest and wealth tax of the day, and the daily counters written every minute
      this.tasks.add(Sched.timer(600L, 1200L, () -> {
         for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
            this.economy.daily(p);
         }

         this.economy.save(null);
         this.social.tick();
      }));
      if (this.playtimeTask == null) {
         this.playtimeTask = Sched.timer(1200L, 1200L, () -> this.playtime.tick());
      }
   }

   public void onInbox(Player p, String inbox) {
      try {
         String[] f = inbox.split("\\|");
         long total = Long.parseLong(f[0]);
         long count = f.length > 1 ? Long.parseLong(f[1]) : 1L;
         if (total <= 0L) {
            return;
         }

         Sched.later(p, 40L, () -> {
            if (p.isOnline()) {
               this.lang.send(p, "received.offline", "{amount}", String.valueOf(total), "{amount_commas}", Num.commas(total), "{count}", String.valueOf(count));
            }
         });
      } catch (NumberFormatException var8) {
      }
   }

   private void loadOnline() {
      for (Player p : Bukkit.getOnlinePlayers()) {
         this.daily.load(p, false);
         this.boosters.load(p);
      }
   }

   private void registerPapi() {
      try {
         new PapiExpansion(this).register();
      } catch (Throwable var2) {
         this.getLogger().warning("Could not register the PlaceholderAPI placeholders: " + var2.getMessage());
      }
   }

   public Storage createStorage(String type) {
      FileConfiguration c = this.getConfig();
      String t = type == null ? "sqlite" : type.toLowerCase(Locale.ROOT).trim();
      String table = c.getString("storage.table", "flaretokens");
      switch (t) {
         case "yaml":
         case "yml":
         case "file":
            return new YamlStorage(new File(this.getDataFolder(), "data/data.yml"));
         case "mysql":
         case "mariadb":
            return SqlStorage.mysql(
               t.equals("mariadb"),
               c.getString("storage.mysql.host", "localhost"),
               c.getInt("storage.mysql.port", 3306),
               c.getString("storage.mysql.database", "minecraft"),
               c.getString("storage.mysql.username", "root"),
               c.getString("storage.mysql.password", ""),
               c.getString("storage.mysql.flags", ""),
               table,
               this.getLogger()
            );
         case "sqlite":
         default:
            if (!t.equals("sqlite")) {
               this.getLogger().warning("Unknown storage.type '" + type + "', using sqlite.");
            }

            return SqlStorage.sqlite(new File(this.getDataFolder(), "data/data.db"), table, this.getLogger());
      }
   }

   private void updateConfig() {
      FileConfiguration cfg = this.getConfig();
      Configuration defaults = cfg.getDefaults();
      if (defaults != null) {
         List<String> missing = new ArrayList<>();

         for (String key : defaults.getKeys(true)) {
            if (!defaults.isConfigurationSection(key)
               && (!key.startsWith("auto-install.plugins.") || !cfg.isSet("auto-install.plugins"))
               && (!key.startsWith("cheque.item.") || !cfg.isSet("cheque.item") || key.equals("cheque.item.tooltip-style"))
               && (!key.startsWith("playtime.ranks.") || !cfg.isSet("playtime.ranks"))
               && !key.startsWith("daily.milestones.")
               && !cfg.isSet(key)) {
               missing.add(key);
            }
         }

         if (!missing.isEmpty()) {
            File file = new File(this.getDataFolder(), "config.yml");
            String text = ConfigUpdater.resource(this, "config.yml");
            if (text != null && ConfigUpdater.addMissing(file, text, missing, this.getLogger())) {
               this.reloadConfig();
            } else {
               for (String keyx : missing) {
                  cfg.set(keyx, defaults.get(keyx));
               }

               this.saveConfig();
            }

            this.getLogger().info("config.yml updated with the new options of this version.");
         }
      }

      // comments of the old version the admin never touched become the comments of this version
      try {
         File file = new File(this.getDataFolder(), "config.yml");
         File orig = new File(new File(this.getDataFolder(), ".originals"), "config.yml");
         String now = ConfigUpdater.resource(this, "config.yml");
         String before = orig.isFile()
            ? new String(java.nio.file.Files.readAllBytes(orig.toPath()), java.nio.charset.StandardCharsets.UTF_8).replace("\r\n", "\n")
            : ConfigUpdater.resource(this, "upgrade/4.1.1/config.yml");
         if (file.isFile() && now != null) {
            int n = ConfigUpdater.refreshComments(file, before, now, this.getLogger());
            if (n > 0) {
               this.reloadConfig();
               this.getLogger().info("config.yml: " + n + " comment block(s) updated to this version (comments you changed were kept).");
            }
            if (orig.getParentFile().isDirectory() || orig.getParentFile().mkdirs()) {
               java.nio.file.Files.write(orig.toPath(), now.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
         }
      } catch (Exception e) {
         this.getLogger().fine("Could not update the comments of config.yml: " + e.getMessage());
      }
   }

   private void setAppearance() {
      Currency.set(
         this.getConfig().getString("currency.name", ""),
         this.getConfig().getString("currency.name-singular", ""),
         this.getConfig().getString("branding.title", "")
      );
      // texts show the first alias that is really ours (/coins), not one that belongs to another plugin
      String shown = "";
      for (String raw : this.getConfig().getStringList("command.aliases")) {
         String name = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("^/+", "");
         if (!name.matches("[a-z0-9_\\-]+")) {
            continue;
         }

         try {
            Command existing = Compat.commandMap().getCommand(name);
            if (existing == null || existing instanceof FlareTokens.AliasCommand || existing instanceof PluginCommand && ((PluginCommand)existing).getPlugin() == this) {
               shown = name;
               break;
            }
         } catch (Throwable ignored) {
            break;
         }
      }

      Currency.command(shown);
      String sep = this.getConfig().getString("format.thousands", ",");
      Num.setThousands(sep == null || sep.equalsIgnoreCase("auto") ? Num.thousandsFor(this.getConfig().getString("language", "en")) : (sep.equalsIgnoreCase("none") ? "" : sep));
      Currency.symbol(this.getConfig().getString("format.symbol", ""), "before".equalsIgnoreCase(this.getConfig().getString("format.symbol-position", "after")));
   }

   public void registerAliases() {
      boolean had = !this.aliasCommands.isEmpty();

      for (Command c : this.aliasCommands) {
         Compat.removeKnown(c);
      }

      this.aliasCommands.clear();
      if (this.mainExecutor != null) {
         TokensCommand ex = this.mainExecutor;

         try {
            for (String raw : this.getConfig().getStringList("command.aliases")) {
               String name = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("^/+", "");
               if (!name.isEmpty() && name.matches("[a-z0-9_\\-]+")) {
                  Command existing = Compat.commandMap().getCommand(name);
                  if (existing != null && !(existing instanceof FlareTokens.AliasCommand)) {
                     if (!(existing instanceof PluginCommand) || ((PluginCommand)existing).getPlugin() != this) {
                        this.getLogger().warning("command.aliases: /" + name + " belongs to another plugin, skipped.");
                     }
                  } else {
                     FlareTokens.AliasCommand c = new FlareTokens.AliasCommand(name, ex);
                     Compat.commandMap().register("flaretokens", c);
                     this.aliasCommands.add(c);
                  }
               }
            }
         } catch (Throwable var8) {
            this.getLogger().warning("command.aliases: " + var8.getMessage());
         }

         if (had || !this.aliasCommands.isEmpty()) {
            Compat.syncCommands();
         }
      }
   }

   public void applyConfig() {
      boolean dailyWasOn = this.daily.enabled();
      this.reloadConfig();
      Num.setSuffixes(this.getConfig().getStringList("format.suffixes"));
      Text.setSmallCaps(this.getConfig().getString("format.small-caps", "auto"));
      this.setAppearance();
      this.tokens.reloadSettings();
      this.lang.load();
      this.registerAliases();
      VaultHook.setup();
      LuckPermsHook.reset();
      this.daily.reload();
      this.seasons.start0();
      this.quests.load();
      this.startTasks();
      if (!dailyWasOn && this.daily.enabled()) {
         this.loadOnline();
      }
   }

   public boolean reloadAll() {
      File configFile = new File(this.getDataFolder(), "config.yml");
      String mistake = SafeYaml.problem(configFile);
      if (mistake != null) {
         SafeYaml.backup(configFile, this.getLogger());
         this.getLogger()
            .warning("config.yml has a mistake (" + mistake + "): nothing was reloaded, the running settings stay. Fix the file and /tokens reload.");
         return false;
      } else {
         Headers.sync(this, new File(this.getDataFolder(), "config.yml"), "config.yml");
         this.reloadConfig();
         Num.setSuffixes(this.getConfig().getStringList("format.suffixes"));
         Text.setSmallCaps(this.getConfig().getString("format.small-caps", "auto"));
         this.setAppearance();
         this.lang.load();
         this.registerAliases();
         this.tokens.reloadSettings();
         this.menus.closeAll();
         this.menus.load();
         SkinGate.configure();
         this.drops.load();
         this.social.load();
         this.visuals.load();
         VaultHook.setup();
         LuckPermsHook.reset();
         this.startTasks();
         this.sales.start();
         this.boosters.start();
         this.daily.reload();
         this.seasons.start0();
         this.quests.load();
         this.loadOnline();
         this.tokens.refreshTop();
         return true;
      }
   }

   public void onFirstJoin(Player p, long amount) {
      this.lang.send(p, "first-join", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount));
   }

   private void startMetrics() {
      try {
         this.stats = new TMDStats(this, "flaretokens", this.getConfig().getBoolean("stats", true));
         this.stats.addValue("storage", () -> this.tokens.storage().type());
         this.stats.addValue("shops", () -> this.menus.size());
         this.stats.addValue("drops", () -> this.drops.anyEnabled() ? "On" : "Off");
         this.stats.addValue("daily", () -> this.daily.enabled() ? "On" : "Off");
         this.stats.addValue("playtime", () -> this.playtime.enabled() ? "On" : "Off");
         this.stats.addValue("exchange", () -> this.getConfig().getBoolean("exchange.enabled", false) ? "On" : "Off");
      } catch (Throwable var2) {
         this.getLogger().fine("TMDStats not started: " + var2.getMessage());
      }
   }

   private static String row(String name, String value) {
      StringBuilder b = new StringBuilder("<gray>  ").append(name);
      for (int i = name.length(); i < 10; i++) {
         b.append(' ');
      }
      return b.append("<white>").append(value).toString();
   }

   private static String hook(String name, boolean on) {
      return (on ? "<green>✔ <white>" : "<dark_gray>✘ <gray>") + name;
   }

   /** The parts that are on, for the start banner. */
   private String features() {
      List<String> on = new ArrayList<>();
      try {
         if (this.daily.enabled()) on.add("daily");
         if (this.playtime.enabled()) on.add("playtime");
         if (this.quests.enabled()) on.add("quests");
         if (this.seasons.key() != null) on.add("seasons");
         if (this.getConfig().getBoolean("exchange.enabled", false)) on.add("exchange");
         if (this.social.bountiesOn()) on.add("bounties");
         if (this.social.lotteryOn()) on.add("lottery");
         int lb = this.visuals.boards().ids("leaderboards").size(), pd = this.visuals.boards().ids("podiums").size();
         if (lb > 0) on.add(lb + (lb == 1 ? " leaderboard" : " leaderboards"));
         if (pd > 0) on.add(pd + (pd == 1 ? " podium" : " podiums"));
      } catch (Throwable ignored) {
      }
      return on.isEmpty() ? "<gray>none yet <dark_gray>(/tokens settings)" : String.join("<dark_gray>, <white>", on);
   }

   private void banner(boolean papi, long ms) {
      boolean vault = Bukkit.getPluginManager().isPluginEnabled("Vault");
      String g = "<gradient:#8e2de2:#c471f5>";
      String[] lines = new String[]{
         "",
         g + "  ███████╗██╗      █████╗ ██████╗ ███████╗</gradient>",
         g + "  ██╔════╝██║     ██╔══██╗██╔══██╗██╔════╝</gradient>",
         g + "  █████╗  ██║     ███████║██████╔╝█████╗  </gradient>",
         g + "  ██╔══╝  ██║     ██╔══██║██╔══██╗██╔══╝  </gradient>",
         g + "  ██║     ███████╗██║  ██║██║  ██║███████╗</gradient>",
         g + "  ╚═╝     ╚══════╝╚═╝  ╚═╝╚═╝  ╚═╝╚══════╝</gradient>",
         "<gray>            T O K E N S  <dark_gray>|  <white>v" + this.getDescription().getVersion(),
         "",
         "<gray>  Developed by " + g + "<bold>TMDevelopment</bold></gradient>",
         "",
         row("Server", Bukkit.getName() + " " + Ver.text() + " <dark_gray>· <gray>Java <white>" + System.getProperty("java.version", "?")),
         row("Storage", this.tokens.storage().type() + (this.tokens.shared() ? " <dark_gray>(<gray>network: <white>" + this.tokens.serverName() + "<dark_gray>)" : "")
            + " <dark_gray>· <white>" + Num.commas(this.tokens.accounts()) + " <gray>accounts"),
         row("Setup", "language <white>" + this.getConfig().getString("language", "en") + " <dark_gray>· <white>" + this.menus.size() + " <gray>shops"
            + " <dark_gray>· <gray>drops " + (this.drops.enabled() ? "<green>on" : "<white>off")),
         row("Features", this.features()),
         row("Plugins", hook("PlaceholderAPI", papi) + "  " + hook("Vault", vault) + "  " + hook("LuckPerms", Bukkit.getPluginManager().isPluginEnabled("LuckPerms"))
            + "  " + hook("FlareCore", Bukkit.getPluginManager().isPluginEnabled("FlareCore"))),
         row("Commands", "/tokens <dark_gray>· <white>/flaretokens <dark_gray>· <gray>admin menu <white>/tokens settings"),
         row("Guide", "<#b57bff>tmstudio.dev/wiki/flaretokens"),
         "<gray>  Enabled in <white>" + ms + "ms",
         ""
      };

      for (String line : lines) {
         Bukkit.getConsoleSender().sendMessage(Text.console(line));
      }
   }

   public synchronized WebEditor web() {
      if (this.webEditor == null) {
         this.webEditor = new WebEditor(this);
      }

      return this.webEditor;
   }

   public Lang lang() {
      return this.lang;
   }

   public TokenManager tokens() {
      return this.tokens;
   }

   public EditorStash editorStash() {
      return this.editorStash;
   }

   public MenuManager menus() {
      return this.menus;
   }

   public Cheques cheques() {
      return this.cheques;
   }

   public Drops drops() {
      return this.drops;
   }

   public Sales sales() {
      return this.sales;
   }

   public Boosters boosters() {
      return this.boosters;
   }

   public dev.tmdevelopment.flaretokens.visual.Visuals visuals() {
      return this.visuals;
   }

   public dev.tmdevelopment.flaretokens.feature.Social social() {
      return this.social;
   }

   public dev.tmdevelopment.flaretokens.feature.Economy economy() {
      return this.economy;
   }

   public DynamicPrices prices() {
      return this.prices;
   }

   public Quests quests() {
      return this.quests;
   }

   private final dev.tmdevelopment.flaretokens.feature.Network network = new dev.tmdevelopment.flaretokens.feature.Network(this);

   /** who is online on the other servers of a MySQL network */
   public dev.tmdevelopment.flaretokens.feature.Network network() {
      return this.network;
   }

   public Seasons seasons() {
      return this.seasons;
   }

   public Daily daily() {
      return this.daily;
   }

   public DiscordWebhook discord() {
      return this.discord;
   }

   public Playtime playtime() {
      return this.playtime;
   }

   public dev.tmdevelopment.flaretokens.feature.Showcase showcase() {
      return this.showcase;
   }

   public ChatInput chatInput() {
      return this.chatInput;
   }

   public UpdateChecker updates() {
      return this.updates;
   }

   private static final class AliasCommand extends Command {
      private final TokensCommand ex;

      AliasCommand(String name, TokensCommand ex) {
         super(name);
         this.ex = ex;
         this.setDescription("FlareTokens");
         this.setPermission(null);
      }

      public boolean execute(CommandSender sender, String label, String[] args) {
         return this.ex.onCommand(sender, this, label, args);
      }

      public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
         List<String> r = this.ex.onTabComplete(sender, this, alias, args);
         return r == null ? Collections.emptyList() : r;
      }
   }

   /** Another plugin (often TokenManager, before its balances are imported) can own /tokens: the admin is told. */
   private void checkTokensCommand() {
      try {
         org.bukkit.command.PluginCommand owner = org.bukkit.Bukkit.getPluginCommand("tokens");
         if (owner != null && owner.getPlugin() != this) {
            String other = owner.getPlugin().getName();
            this.getLogger().warning("/tokens belongs to " + other + ": players get that command. FlareTokens still works with /flaretokens. "
               + "After importing (/flaretokens import " + other.toLowerCase(java.util.Locale.ROOT) + "), remove " + other + " to give /tokens back to FlareTokens.");
         }
      } catch (Throwable ignored) {
      }
   }

}
