package dev.tmdevelopment.flaretokens.data;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class Importer {
   private static final Pattern UUID_RE = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
   private static final Pattern NAME_RE = Pattern.compile("[A-Za-z0-9_.]{1,16}");

   private static long add(long a, long b) {
      long r = a + b;
      return ((a ^ r) & (b ^ r)) < 0L ? Long.MAX_VALUE : r;
   }

   public static void resolveNames(Importer.Result r) {
      if (!r.byName.isEmpty()) {
         Map<String, UUID> known = new HashMap<>();

         for (OfflinePlayer op : Bukkit.getOfflinePlayers()) {
            if (op.getName() != null) {
               known.put(op.getName().toLowerCase(Locale.ROOT), op.getUniqueId());
            }
         }

         boolean offline = !Bukkit.getOnlineMode();

         for (Entry<String, Long> e : r.byName.entrySet()) {
            UUID id = known.get(e.getKey().toLowerCase(Locale.ROOT));
            if (id == null && offline) {
               id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + e.getKey()).getBytes(StandardCharsets.UTF_8));
            }

            if (id == null) {
               r.unknownNames.add(e.getKey());
            } else {
               r.values.merge(id, e.getValue(), Importer::add);
               r.names.put(id, e.getKey());
            }
         }

         r.byName.clear();
      }
   }

   private Importer() {
   }

   public static Importer.Result read(FlareTokens plugin, String what, String file) throws Exception {
      File plugins = plugin.getDataFolder().getParentFile();
      switch (what) {
         case "tokenmanager":
            return tokenManager(new File(plugins, "TokenManager"));
         case "playerpoints": {
            // on: its API (also MySQL); off: its files
            Sources.Source s = Sources.find("playerpoints");
            if (Sources.state(s) == Sources.State.RUNNING) {
               Importer.Result r = new Importer.Result();
               if (Sources.ask(s, r)) {
                  return r;
               }
            }

            return playerPoints(new File(plugins, "PlayerPoints"));
         }
         case "file":
         case "from":
            return anyYaml(resolve(plugins, file));
         default: {
            Sources.Source s = Sources.find(what);
            if (s == null) {
               throw new IllegalArgumentException("@import-unknown");
            }

            // the state is read on the main thread by the caller when possible; here again in case
            return Sources.read(plugins, s, Sources.state(s));
         }
      }
   }

   private static File resolve(File plugins, String path) throws Exception {
      if (path != null && !path.trim().isEmpty()) {
         String p = path.trim().replace('\\', '/');
         if (p.startsWith("plugins/")) {
            p = p.substring(8);
         }

         File f = new File(plugins, p).getCanonicalFile();
         if (!f.getPath().startsWith(plugins.getCanonicalPath() + File.separator)) {
            throw new IllegalArgumentException("@import-inside");
         } else if (!f.isFile()) {
            throw new IllegalArgumentException("@import-not-found|plugins/" + p);
         } else if (!f.getName().toLowerCase(Locale.ROOT).endsWith(".yml") && !f.getName().toLowerCase(Locale.ROOT).endsWith(".yaml")) {
            throw new IllegalArgumentException("@import-yml");
         } else {
            return f;
         }
      } else {
         throw new IllegalArgumentException("@import-write-file");
      }
   }

   private static Importer.Result tokenManager(File dir) throws Exception {
      if (!dir.isDirectory()) {
         throw new IllegalArgumentException("@import-missing|TokenManager|TokenManager");
      } else {
         YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new File(dir, "config.yml"));
         Importer.Result r = new Importer.Result();
         if (cfg.getBoolean("data.mysql.enabled", false)) {
            ConfigurationSection m = cfg.getConfigurationSection("data.mysql");
            String url = m.getString("url", "jdbc:mysql://%hostname%:%port%/%database%")
               .replace("%hostname%", m.getString("hostname", "127.0.0.1"))
               .replace("%port%", m.getString("port", "3306"))
               .replace("%database%", m.getString("database", "database"));
            String table = m.getString("table", "tokenmanager");
            if (!table.matches("[A-Za-z0-9_]{1,64}")) {
               throw new IllegalArgumentException("@import-tm-table");
            } else {
               r.source = "TokenManager MySQL (" + table + ")";

               for (String driver : new String[]{"com.mysql.cj.jdbc.Driver", "com.mysql.jdbc.Driver"}) {
                  try {
                     Class.forName(driver);
                     break;
                  } catch (ClassNotFoundException var18) {
                  }
               }

               Connection c = DriverManager.getConnection(url, m.getString("username", "root"), m.getString("password", ""));

               try {
                  c.setReadOnly(true);
                  boolean byName = !hasColumn(c, table, "uuid");
                  Statement st = c.createStatement();

                  try {
                     ResultSet rs = st.executeQuery("SELECT " + (byName ? "name" : "uuid") + ", tokens FROM " + table);

                     try {
                        while (rs.next()) {
                           put(r, rs.getString(1), rs.getLong(2));
                        }
                     } catch (Throwable var15) {
                        if (rs != null) {
                           try {
                              rs.close();
                           } catch (Throwable var14) {
                              var15.addSuppressed(var14);
                           }
                        }

                        throw var15;
                     }

                     if (rs != null) {
                        rs.close();
                     }
                  } catch (Throwable var16) {
                     if (st != null) {
                        try {
                           st.close();
                        } catch (Throwable var13) {
                           var16.addSuppressed(var13);
                        }
                     }

                     throw var16;
                  }

                  if (st != null) {
                     st.close();
                  }
               } catch (Throwable var17) {
                  if (c != null) {
                     try {
                        c.close();
                     } catch (Throwable var12) {
                        var17.addSuppressed(var12);
                     }
                  }

                  throw var17;
               }

               if (c != null) {
                  c.close();
               }

               return r;
            }
         } else {
            File data = new File(dir, "data.yml");
            if (!data.isFile()) {
               throw new IllegalArgumentException("@import-not-found|plugins/TokenManager/data.yml");
            } else {
               r.source = "TokenManager data.yml";
               ConfigurationSection players = YamlConfiguration.loadConfiguration(data).getConfigurationSection("Players");
               if (players != null) {
                  for (String k : players.getKeys(false)) {
                     put(r, k, players.getLong(k));
                  }
               }

               return r;
            }
         }
      }
   }

   private static Importer.Result playerPoints(File dir) throws Exception {
      if (!dir.isDirectory()) {
         throw new IllegalArgumentException("@import-missing|PlayerPoints|PlayerPoints");
      } else {
         Importer.Result r = new Importer.Result();
         File export = new File(dir, "storage.yml");
         if (export.isFile()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(export);
            ConfigurationSection pts = y.getConfigurationSection("Points");
            if (pts == null) {
               pts = y.getConfigurationSection("Players");
            }

            ConfigurationSection names = y.getConfigurationSection("UUIDs");
            if (pts != null) {
               r.source = "PlayerPoints storage.yml";

               for (String k : pts.getKeys(false)) {
                  UUID id = put(r, k, pts.getLong(k));
                  if (id != null && names != null && names.isString(k)) {
                     r.names.put(id, names.getString(k));
                  }
               }

               return r;
            }
         }

         File[] dbs = dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".db"));
         if (dbs != null && dbs.length != 0) {
            Class.forName("org.sqlite.JDBC");
            File[] var29 = dbs;
            int var30 = dbs.length;
            int var6 = 0;

            while (var6 < var30) {
               File db = var29[var6];
               Properties ro = new Properties();
               ro.setProperty("open_mode", "1");
               Connection c = DriverManager.getConnection("jdbc:sqlite:" + db.getAbsolutePath(), ro);

               Importer.Result var38;
               label224: {
                  try {
                     String table = null;
                     ResultSet t = c.getMetaData().getTables(null, null, "%", new String[]{"TABLE"});

                     try {
                        while (t.next()) {
                           String n = t.getString("TABLE_NAME");
                           if (n.toLowerCase(Locale.ROOT).endsWith("points") && hasColumn(c, n, "uuid") && hasColumn(c, n, "points")) {
                              table = n;
                           }
                        }
                     } catch (Throwable var22) {
                        if (t != null) {
                           try {
                              t.close();
                           } catch (Throwable var21) {
                              var22.addSuppressed(var21);
                           }
                        }

                        throw var22;
                     }

                     if (t != null) {
                        t.close();
                     }

                     if (table != null && table.matches("[A-Za-z0-9_]{1,64}")) {
                        r.source = "PlayerPoints " + db.getName();
                        Statement st = c.createStatement();

                        try {
                           ResultSet rs = st.executeQuery("SELECT uuid, points FROM " + table);

                           try {
                              while (rs.next()) {
                                 put(r, rs.getString(1), rs.getLong(2));
                              }
                           } catch (Throwable var23) {
                              if (rs != null) {
                                 try {
                                    rs.close();
                                 } catch (Throwable var20) {
                                    var23.addSuppressed(var20);
                                 }
                              }

                              throw var23;
                           }

                           if (rs != null) {
                              rs.close();
                           }
                        } catch (Throwable var24) {
                           if (st != null) {
                              try {
                                 st.close();
                              } catch (Throwable var19) {
                                 var24.addSuppressed(var19);
                              }
                           }

                           throw var24;
                        }

                        if (st != null) {
                           st.close();
                        }

                        String cacheTable = table.substring(0, table.length() - "points".length()) + "username_cache";
                        if (cacheTable.matches("[A-Za-z0-9_]{1,64}") && hasColumn(c, cacheTable, "username")) {
                           Statement stx = c.createStatement();

                           try {
                              ResultSet rs = stx.executeQuery("SELECT uuid, username FROM " + cacheTable);

                              try {
                                 while (rs.next()) {
                                    UUID id = uuid(rs.getString(1));
                                    if (id != null && r.values.containsKey(id)) {
                                       r.names.put(id, rs.getString(2));
                                    }
                                 }
                              } catch (Throwable var25) {
                                 if (rs != null) {
                                    try {
                                       rs.close();
                                    } catch (Throwable var18) {
                                       var25.addSuppressed(var18);
                                    }
                                 }

                                 throw var25;
                              }

                              if (rs != null) {
                                 rs.close();
                              }
                           } catch (Throwable var26) {
                              if (stx != null) {
                                 try {
                                    stx.close();
                                 } catch (Throwable var17) {
                                    var26.addSuppressed(var17);
                                 }
                              }

                              throw var26;
                           }

                           if (stx != null) {
                              stx.close();
                           }
                        }

                        var38 = r;
                        break label224;
                     }
                  } catch (Throwable var27) {
                     if (c != null) {
                        try {
                           c.close();
                        } catch (Throwable var16) {
                           var27.addSuppressed(var16);
                        }
                     }

                     throw var27;
                  }

                  if (c != null) {
                     c.close();
                  }

                  var6++;
                  continue;
               }

               if (c != null) {
                  c.close();
               }

               return var38;
            }

            throw new IllegalArgumentException("@import-pp-table");
         } else {
            throw new IllegalArgumentException("@import-pp-none");
         }
      }
   }

   static Importer.Result anyYaml(File f) throws Exception {
      YamlConfiguration y = new YamlConfiguration();
      y.loadFromString(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
      Importer.Result r = new Importer.Result();
      r.source = f.getParentFile().getName() + "/" + f.getName();

      for (String path : y.getKeys(true)) {
         String last = path.substring(path.lastIndexOf(46) + 1);
         if (UUID_RE.matcher(last).matches() && (y.isInt(path) || y.isLong(path) || y.isDouble(path))) {
            put(r, last, (long)Math.floor(y.getDouble(path)));
         } else if (UUID_RE.matcher(last).matches() && y.isConfigurationSection(path)) {
            ConfigurationSection s = y.getConfigurationSection(path);

            for (String k : new String[]{"tokens", "Tokens", "balance", "Balance", "amount", "Amount", "points", "Points"}) {
               if (s.isInt(k) || s.isLong(k) || s.isDouble(k)) {
                  UUID id = put(r, last, (long)Math.floor(s.getDouble(k)));

                  for (String n : new String[]{"name", "Name", "username", "player"}) {
                     if (id != null && s.isString(n)) {
                        r.names.put(id, s.getString(n));
                     }
                  }
                  break;
               }
            }
         }
      }

      return r;
   }

   private static boolean hasColumn(Connection c, String table, String column) throws Exception {
      DatabaseMetaData md = c.getMetaData();
      String[] var4 = new String[]{table, table.toUpperCase(Locale.ROOT), table.toLowerCase(Locale.ROOT)};
      int var5 = var4.length;
      int var6 = 0;

      ResultSet rs;
      boolean var9;
      label46:
      while (true) {
         if (var6 >= var5) {
            return false;
         }

         String t = var4[var6];
         rs = md.getColumns(null, null, t, null);

         try {
            while (rs.next()) {
               if (rs.getString("COLUMN_NAME").equalsIgnoreCase(column)) {
                  var9 = true;
                  break label46;
               }
            }
         } catch (Throwable var12) {
            if (rs != null) {
               try {
                  rs.close();
               } catch (Throwable var11) {
                  var12.addSuppressed(var11);
               }
            }

            throw var12;
         }

         if (rs != null) {
            rs.close();
         }

         var6++;
      }

      if (rs != null) {
         rs.close();
      }

      return var9;
   }

   private static UUID uuid(String s) {
      if (s != null && UUID_RE.matcher(s.trim()).matches()) {
         try {
            return UUID.fromString(s.trim());
         } catch (IllegalArgumentException var2) {
            return null;
         }
      } else {
         return null;
      }
   }

   private static UUID put(Importer.Result r, String key, long value) {
      if (value == 0L) {
         // nothing to bring over (and a 0 would wipe what the player already has here)
         return null;
      }

      if (value > 0L && key != null) {
         UUID id = uuid(key);
         if (id == null && NAME_RE.matcher(key).matches()) {
            r.byName.merge(key, value, Importer::add);
            return null;
         } else if (id == null) {
            r.skipped++;
            return null;
         } else {
            r.values.merge(id, value, Importer::add);
            return id;
         }
      } else {
         r.skipped++;
         return null;
      }
   }

   public static long total(Importer.Result r) {
      return r.total();
   }

   public static final class Result {
      public final Map<UUID, Long> values = new LinkedHashMap<>();
      public final Map<UUID, String> names = new LinkedHashMap<>();
      public final Map<String, Long> byName = new LinkedHashMap<>();
      public final List<String> unknownNames = new ArrayList<>();
      public String source = "";
      public int skipped;

      long total() {
         long t = 0L;

         for (long v : this.values.values()) {
            t = Importer.add(t, v);
         }

         return t;
      }
   }
}
