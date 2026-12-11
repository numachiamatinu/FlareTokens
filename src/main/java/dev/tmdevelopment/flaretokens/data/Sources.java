package dev.tmdevelopment.flaretokens.data;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

/**
 * Balances of the other currency plugins people move from. A running plugin is asked through its own API, for every
 * player who ever joined; a plugin that is off or removed is read from the files it left in plugins/ (SQLite
 * databases and YAML). Nothing here needs the other plugin at compile time, and nothing is ever written to its files.
 */
public final class Sources {
   private static final Pattern UUID_RE = Pattern.compile("[0-9a-fA-F]{8}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{4}-?[0-9a-fA-F]{12}");
   /** Column and key names that usually hold the amount, most likely first. */
   private static final List<String> AMOUNT = Arrays.asList("tokens", "token", "coins", "coin", "gems", "gem", "points", "point", "balance", "money", "amount", "value", "credits");

   /** One plugin of the import menu. */
   public static final class Source {
      public final String id;
      public final String plugin;
      public final String folder;
      public final String icon;

      Source(String id, String plugin, String folder, String icon) {
         this.id = id;
         this.plugin = plugin;
         this.folder = folder;
         this.icon = icon;
      }
   }

   public static final List<Source> ALL = Arrays.asList(
      new Source("tokenmanager", "TokenManager", "TokenManager", "SUNFLOWER"),
      new Source("playerpoints", "PlayerPoints", "PlayerPoints", "EXPERIENCE_BOTTLE"),
      new Source("coinsengine", "CoinsEngine", "CoinsEngine", "GOLD_NUGGET"),
      new Source("beasttokens", "BeastTokens", "BeastTokens", "MAGMA_CREAM"),
      new Source("tokenenchant", "TokenEnchant", "TokenEnchant", "ENCHANTED_BOOK"),
      new Source("gemseconomy", "GemsEconomy", "GemsEconomy", "EMERALD")
   );

   public enum State {
      /** the plugin is on: its API is asked */
      RUNNING,
      /** the plugin is off or removed but its folder is still there */
      FILES,
      /** nothing of it on this server */
      MISSING
   }

   private Sources() {
   }

   public static Source find(String id) {
      for (Source s : ALL) {
         if (s.id.equalsIgnoreCase(id)) {
            return s;
         }
      }

      return null;
   }

   /** CoinsEngine is now called ExcellentEconomy: both names are looked for. */
   private static String[] names(Source s) {
      return s.id.equals("coinsengine") ? new String[]{"CoinsEngine", "ExcellentEconomy"} : new String[]{s.plugin};
   }

   public static State state(Source s) {
      for (String n : names(s)) {
         Plugin p = Bukkit.getPluginManager().getPlugin(n);
         if (p != null && p.isEnabled()) {
            return State.RUNNING;
         }
      }

      return folder(dev.tmdevelopment.flaretokens.FlareTokens.get().getDataFolder().getParentFile(), s) != null ? State.FILES : State.MISSING;
   }

   private static File folder(File plugins, Source s) {
      for (String n : names(s)) {
         File dir = new File(plugins, n);
         if (dir.isDirectory()) {
            return dir;
         }
      }

      return null;
   }

   /** Reads one source. Runs off the main thread. */
   static boolean ask(Source s, Importer.Result r) {
      return api(s, r);
   }

   static Importer.Result read(File plugins, Source s, State st) throws Exception {
      Importer.Result r = new Importer.Result();
      if (st == State.MISSING) {
         throw new IllegalArgumentException("@import-missing|" + s.plugin + "|" + s.folder);
      }

      if (st == State.RUNNING) {
         // the plugin is on: what its API says is the truth (it also covers MySQL)
         if (api(s, r)) {
            return r;
         }
      }

      // off, or an API we could not use: the files it left
      File dir = folder(plugins, s);
      if (dir == null) {
         throw new IllegalArgumentException("@import-no-data|" + s.plugin + "|" + s.folder);
      }

      if (s.id.equals("gemseconomy") && gems(dir, r)) {
         return r;
      }

      if (sqlite(dir, r, s.plugin) || yaml(dir, r, s.plugin)) {
         return r;
      }

      throw new IllegalArgumentException("@import-no-balances|" + s.folder);
   }

   // ---- through the API of the running plugin, for every player who ever joined

   private interface Ask {
      double balance(OfflinePlayer p) throws Exception;
   }

   private static boolean api(Source s, Importer.Result r) {
      Ask ask = null;

      try {
         switch (s.id) {
            case "playerpoints": {
               Object pp = Class.forName("org.black_ixx.playerpoints.PlayerPoints").getMethod("getInstance").invoke(null);
               Object apiObj = pp.getClass().getMethod("getAPI").invoke(pp);
               Method look = apiObj.getClass().getMethod("look", UUID.class);
               ask = p -> ((Number) look.invoke(apiObj, p.getUniqueId())).doubleValue();
               r.source = "PlayerPoints";
               break;
            }
            case "tokenenchant": {
               Class<?> te = Class.forName("com.vk2gpz.tokenenchant.api.TokenEnchantAPI");
               Object inst = te.getMethod("getInstance").invoke(null);
               Method get = inst.getClass().getMethod("getTokens", OfflinePlayer.class);
               ask = p -> ((Number) get.invoke(inst, p)).doubleValue();
               r.source = "TokenEnchant";
               break;
            }
            case "gemseconomy": {
               Class<?> g = Class.forName("me.xanium.gemseconomy.api.GemsEconomyAPI");
               Object inst = g.getConstructor().newInstance();
               Method get = g.getMethod("getBalance", UUID.class);
               ask = p -> ((Number) get.invoke(inst, p.getUniqueId())).doubleValue();
               r.source = "GemsEconomy";
               break;
            }
            case "coinsengine":
               ask = Bukkit.getPluginManager().isPluginEnabled("ExcellentEconomy") ? excellentEconomy(r) : coinsEngine(r);
               break;
            default:
               // TokenManager is always read from its files; BeastTokens has no public API: files
               return false;
         }
      } catch (Throwable e) {
         return false;
      }

      if (ask == null) {
         return false;
      }

      int failed = 0;
      for (OfflinePlayer p : Bukkit.getOfflinePlayers()) {
         try {
            double v = ask.balance(p);
            if (v > 0.0) {
               long l = v >= Long.MAX_VALUE ? Long.MAX_VALUE : (long) Math.floor(v);
               r.values.merge(p.getUniqueId(), l, Long::sum);
               if (p.getName() != null) {
                  r.names.put(p.getUniqueId(), p.getName());
               }
            }
         } catch (Throwable e) {
            if (++failed > 20) {
               // the API does not answer as expected: the files are tried instead
               r.values.clear();
               r.names.clear();
               return false;
            }
         }
      }

      return true;
   }

   /** ExcellentEconomy (CoinsEngine 3): the plugin is its API; the currency named like tokens / coins / gems, or the first. */
   private static Ask excellentEconomy(Importer.Result r) throws Exception {
      Plugin plugin = Bukkit.getPluginManager().getPlugin("ExcellentEconomy");
      Class<?> type = Class.forName("su.nightexpress.excellenteconomy.api.ExcellentEconomyAPI", true, plugin.getClass().getClassLoader());
      Object api = Bukkit.getServicesManager().load(type);
      if (api == null) {
         return null;
      }

      Object all = type.getMethod("getCurrencies").invoke(api);
      if (!(all instanceof java.util.Collection) || ((java.util.Collection<?>) all).isEmpty()) {
         return null;
      }

      Object currency = null;
      for (String want : AMOUNT) {
         for (Object c : (java.util.Collection<?>) all) {
            if (want.equalsIgnoreCase(String.valueOf(call(c, "getId")))) {
               currency = c;
               break;
            }
         }
         if (currency != null) {
            break;
         }
      }

      if (currency == null) {
         currency = ((java.util.Collection<?>) all).iterator().next();
      }

      String id = String.valueOf(call(currency, "getId"));
      Method get = type.getMethod("getBalanceAsync", UUID.class, String.class);
      r.source = "ExcellentEconomy (" + id + ")";
      return p -> {
         Object f = get.invoke(api, p.getUniqueId(), id);
         Object v = ((java.util.concurrent.CompletableFuture<?>) f).get(10, java.util.concurrent.TimeUnit.SECONDS);
         return v == null ? 0.0 : ((Number) v).doubleValue();
      };
   }

   /** CoinsEngine has several currencies: the one named like tokens / coins / gems, or the first. */
   private static Ask coinsEngine(Importer.Result r) throws Exception {
      Class<?> api = Class.forName("su.nightexpress.coinsengine.api.CoinsEngineAPI");
      Object currency = null;
      for (String id : AMOUNT) {
         currency = staticCall(api, "getCurrency", id);
         if (currency != null) {
            break;
         }
      }

      if (currency == null) {
         Object all = staticCall(api, "getCurrencies");
         if (all instanceof java.util.Collection && !((java.util.Collection<?>) all).isEmpty()) {
            currency = ((java.util.Collection<?>) all).iterator().next();
         }
      }

      if (currency == null) {
         return null;
      }

      Object cur = currency;
      Method byUuid = null;
      for (Method m : api.getMethods()) {
         if (Modifier.isStatic(m.getModifiers()) && m.getName().equals("getBalance") && m.getParameterCount() == 2
            && m.getParameterTypes()[0] == UUID.class && m.getParameterTypes()[1].isInstance(cur)) {
            byUuid = m;
         }
      }

      if (byUuid == null) {
         return null;
      }

      Method get = byUuid;
      String name = String.valueOf(call(cur, "getId"));
      r.source = "CoinsEngine (" + name + ")";
      return p -> ((Number) get.invoke(null, p.getUniqueId(), cur)).doubleValue();
   }

   private static Object staticCall(Class<?> c, String name, Object... args) {
      for (Method m : c.getMethods()) {
         if (Modifier.isStatic(m.getModifiers()) && m.getName().equals(name) && m.getParameterCount() == args.length) {
            try {
               return m.invoke(null, args);
            } catch (Throwable ignored) {
            }
         }
      }

      return null;
   }

   private static Object call(Object o, String name) {
      try {
         return o.getClass().getMethod(name).invoke(o);
      } catch (Throwable e) {
         // a hidden class behind a public interface: the method of the interface
         for (Class<?> i : o.getClass().getInterfaces()) {
            try {
               return i.getMethod(name).invoke(o);
            } catch (Throwable ignored) {
            }
         }
         return null;
      }
   }

   // ---- from files: any SQLite database of the folder with a player column and an amount column

   private static boolean sqlite(File dir, Importer.Result r, String plugin) {
      List<File> dbs = new ArrayList<>();
      collect(dir, 2, dbs, ".db", ".sqlite", ".sqlite3");
      if (dbs.isEmpty()) {
         return false;
      }

      try {
         Class.forName("org.sqlite.JDBC");
      } catch (ClassNotFoundException e) {
         return false;
      }

      for (File db : dbs) {
         Properties ro = new Properties();
         ro.setProperty("open_mode", "1");
         try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db.getAbsolutePath(), ro)) {
            List<String> tables = new ArrayList<>();
            try (ResultSet t = c.getMetaData().getTables(null, null, "%", new String[]{"TABLE"})) {
               while (t.next()) {
                  tables.add(t.getString("TABLE_NAME"));
               }
            }

            for (String table : tables) {
               if (!table.matches("[A-Za-z0-9_]{1,64}")) {
                  continue;
               }

               String who = null;
               String name = null;
               String amount = null;
               int best = Integer.MAX_VALUE;
               try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM " + table + " LIMIT 1")) {
                  ResultSetMetaData md = rs.getMetaData();
                  boolean row = rs.next();
                  for (int i = 1; i <= md.getColumnCount(); i++) {
                     String col = md.getColumnName(i);
                     String low = col.toLowerCase(Locale.ROOT);
                     if (who == null && (low.equals("uuid") || low.equals("player_uuid") || low.equals("unique_id") || low.equals("uniqueid")
                        || row && UUID_RE.matcher(String.valueOf(rs.getString(i))).matches())) {
                        who = col;
                        continue;
                     }

                     if (name == null && (low.equals("name") || low.equals("username") || low.equals("player_name") || low.equals("player"))) {
                        name = col;
                        continue;
                     }

                     int rank = AMOUNT.indexOf(low);
                     if (rank >= 0 && rank < best) {
                        best = rank;
                        amount = col;
                     }
                  }
               }

               if (who == null || amount == null) {
                  continue;
               }

               int before = r.values.size();
               try (Statement st = c.createStatement();
                  ResultSet rs = st.executeQuery("SELECT " + who + ", " + amount + (name != null ? ", " + name : "") + " FROM " + table)) {
                  while (rs.next()) {
                     UUID id = uuid(rs.getString(1));
                     double v = rs.getDouble(2);
                     if (id == null || v <= 0.0) {
                        continue;
                     }

                     r.values.merge(id, (long) Math.floor(v), Long::sum);
                     if (name != null && rs.getString(3) != null) {
                        r.names.put(id, rs.getString(3));
                     }
                  }
               }

               if (r.values.size() > before) {
                  r.source = plugin + " " + db.getName() + " (" + table + "." + amount + ")";
                  return true;
               }
            }
         } catch (Throwable ignored) {
            // a locked or strange database: the next one, then YAML
         }
      }

      return false;
   }

   // ---- from YAML: data.yml with players as keys, or one file per player

   /** GemsEconomy data.yml: accounts.<uuid>.balances.<currency uuid>, the default currency (or one named like tokens). */
   private static boolean gems(File dir, Importer.Result r) {
      File f = new File(dir, "data.yml");
      if (!f.isFile()) {
         return false;
      }

      YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
      ConfigurationSection cur = y.getConfigurationSection("currencies");
      ConfigurationSection acc = y.getConfigurationSection("accounts");
      if (cur == null || acc == null) {
         return false;
      }

      String pick = null;
      String pickName = null;
      for (String want : AMOUNT) {
         for (String id : cur.getKeys(false)) {
            String sing = cur.getString(id + ".singular", ""), plu = cur.getString(id + ".plural", "");
            if (want.equalsIgnoreCase(sing) || want.equalsIgnoreCase(plu)) {
               pick = id;
               pickName = sing;
               break;
            }
         }
         if (pick != null) {
            break;
         }
      }

      if (pick == null) {
         for (String id : cur.getKeys(false)) {
            if (cur.getBoolean(id + ".defaultcurrency") || pick == null) {
               pick = id;
               pickName = cur.getString(id + ".singular", id);
            }
         }
      }

      if (pick == null) {
         return false;
      }

      for (String k : acc.getKeys(false)) {
         UUID id = uuid(k);
         double v = acc.getDouble(k + ".balances." + pick, 0.0);
         if (id != null && v >= 1.0) {
            r.values.merge(id, (long) Math.floor(v), Long::sum);
            String n = acc.getString(k + ".nickname");
            if (n != null) {
               r.names.put(id, n);
            }
         }
      }

      r.source = "GemsEconomy data.yml (" + pickName + ")";
      return true;
   }

   private static boolean yaml(File dir, Importer.Result r, String plugin) {
      List<File> files = new ArrayList<>();
      collect(dir, 2, files, ".yml", ".yaml");
      // one file per player (players/<uuid>.yml): the amount key inside
      int perPlayer = 0;
      for (File f : files) {
         String base = f.getName().replaceAll("\\.ya?ml$", "");
         UUID id = uuid(base);
         if (id == null) {
            continue;
         }

         YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
         Long v = amountIn(y);
         if (v != null && v > 0L) {
            r.values.merge(id, v, Long::sum);
            String n = y.getString("name", y.getString("username", y.getString("last-name")));
            if (n != null) {
               r.names.put(id, n);
            }

            perPlayer++;
         }
      }

      if (perPlayer > 0) {
         r.source = plugin + " player files";
         return true;
      }

      // one big file: a section whose keys are players
      for (File f : files) {
         String low = f.getName().toLowerCase(Locale.ROOT);
         if (low.equals("config.yml") || low.startsWith("lang") || low.startsWith("messages")) {
            continue;
         }

         YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
         if (players(y, r, 0)) {
            r.source = plugin + " " + f.getName();
            return true;
         }
      }

      return false;
   }

   private static boolean players(ConfigurationSection sec, Importer.Result r, int depth) {
      int found = 0;
      for (String k : sec.getKeys(false)) {
         UUID id = uuid(k);
         if (id != null) {
            Long v = sec.isConfigurationSection(k) ? amountIn(sec.getConfigurationSection(k)) : (sec.isInt(k) || sec.isLong(k) || sec.isDouble(k) ? (long) Math.floor(sec.getDouble(k)) : null);
            if (v != null && v > 0L) {
               r.values.merge(id, v, Long::sum);
               if (sec.isConfigurationSection(k)) {
                  String n = sec.getConfigurationSection(k).getString("name", sec.getConfigurationSection(k).getString("username"));
                  if (n != null) {
                     r.names.put(id, n);
                  }
               }

               found++;
            }
         }
      }

      if (found > 0) {
         return true;
      }

      if (depth < 2) {
         for (String k : sec.getKeys(false)) {
            if (sec.isConfigurationSection(k) && players(sec.getConfigurationSection(k), r, depth + 1)) {
               return true;
            }
         }
      }

      return false;
   }

   private static Long amountIn(ConfigurationSection sec) {
      for (String key : AMOUNT) {
         for (String k : sec.getKeys(false)) {
            if (k.equalsIgnoreCase(key)) {
               if (sec.isInt(k) || sec.isLong(k) || sec.isDouble(k)) {
                  return (long) Math.floor(sec.getDouble(k));
               }

               if (sec.isConfigurationSection(k)) {
                  // balances: {tokens: 100} or balances: {default: 100}
                  ConfigurationSection inner = sec.getConfigurationSection(k);
                  Long v = amountIn(inner);
                  if (v != null) {
                     return v;
                  }

                  for (String ik : inner.getKeys(false)) {
                     if (inner.isInt(ik) || inner.isLong(ik) || inner.isDouble(ik)) {
                        return (long) Math.floor(inner.getDouble(ik));
                     }
                  }
               }
            }
         }
      }

      for (String k : sec.getKeys(false)) {
         if (k.equalsIgnoreCase("balances") && sec.isConfigurationSection(k)) {
            return amountIn(sec.getConfigurationSection(k));
         }
      }

      return null;
   }

   private static void collect(File dir, int depth, List<File> out, String... ends) {
      File[] list = dir.listFiles();
      if (list == null) {
         return;
      }

      Arrays.sort(list);
      for (File f : list) {
         if (f.isDirectory()) {
            if (depth > 0 && out.size() < 20000) {
               collect(f, depth - 1, out, ends);
            }
         } else {
            String low = f.getName().toLowerCase(Locale.ROOT);
            for (String e : ends) {
               if (low.endsWith(e)) {
                  out.add(f);
                  break;
               }
            }
         }
      }
   }

   private static UUID uuid(String s) {
      if (s == null) {
         return null;
      }

      String t = s.trim();
      if (!UUID_RE.matcher(t).matches()) {
         return null;
      }

      if (t.length() == 32) {
         t = t.substring(0, 8) + "-" + t.substring(8, 12) + "-" + t.substring(12, 16) + "-" + t.substring(16, 20) + "-" + t.substring(20);
      }

      try {
         return UUID.fromString(t);
      } catch (IllegalArgumentException e) {
         return null;
      }
   }
}
