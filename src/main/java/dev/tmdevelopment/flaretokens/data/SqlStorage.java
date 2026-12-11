package dev.tmdevelopment.flaretokens.data;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

public final class SqlStorage implements Storage {
   private final String type;
   private final String url;
   private final Properties props = new Properties();
   private final String table;
   private final Logger log;
   private Connection connection;
   private String server = "";
   private final String instance = UUID.randomUUID().toString().substring(0, 12);
   private long lastChange = -1L;
   private long lastPrune;
   private int polls;
   private boolean historyOk;
   private boolean adminOk;
   private boolean purchasesOk;
   private boolean metaOk;
   private boolean changesOk;
   private boolean opsOk;
   private boolean earnedOk;

   private SqlStorage(String type, String url, String table, Logger log) {
      this.type = type;
      this.url = url;
      this.table = table.replaceAll("[^A-Za-z0-9_]", "");
      this.log = log;
   }

   public static SqlStorage sqlite(File file, String table, Logger log) {
      return new SqlStorage("sqlite", "jdbc:sqlite:" + file.getAbsolutePath(), table, log);
   }

   public static SqlStorage mysql(boolean mariadb, String host, int port, String database, String user, String password, String flags, String table, Logger log) {
      String scheme = mariadb && driverExists("org.mariadb.jdbc.Driver") ? "mariadb" : "mysql";
      String f = flags == null ? "" : flags.trim();
      if (f.startsWith("?")) {
         f = f.substring(1);
      }

      SqlStorage s = new SqlStorage(scheme, "jdbc:" + scheme + "://" + host + ":" + port + "/" + database + (f.isEmpty() ? "" : "?" + f), table, log);
      s.props.setProperty("user", user == null ? "" : user);
      s.props.setProperty("password", password == null ? "" : password);
      return s;
   }

   private static boolean driverExists(String cls) {
      try {
         Class.forName(cls);
         return true;
      } catch (Throwable var2) {
         return false;
      }
   }

   @Override
   public String type() {
      return this.type;
   }

   @Override
   public void open() throws Exception {
      if (this.type.equals("sqlite")) {
         Class.forName("org.sqlite.JDBC");
         File f = new File(this.url.substring("jdbc:sqlite:".length()));
         if (!f.getParentFile().exists() && !f.getParentFile().mkdirs()) {
            throw new IllegalStateException("can't create " + f.getParent());
         }
      } else if (this.type.equals("mariadb")) {
         Class.forName("org.mariadb.jdbc.Driver");
      } else if (!driverExists("com.mysql.cj.jdbc.Driver") && !driverExists("com.mysql.jdbc.Driver")) {
         throw new IllegalStateException("no MySQL driver in this server");
      }

      Connection c = this.connection();
      Statement st = c.createStatement();

      try {
         st.executeUpdate("CREATE TABLE IF NOT EXISTS " + this.table + " (player VARCHAR(100), uuid VARCHAR(100), tokens BIGINT)");
      } catch (Throwable var10) {
         if (st != null) {
            try {
               st.close();
            } catch (Throwable var5) {
               var10.addSuppressed(var5);
            }
         }

         throw var10;
      }

      if (st != null) {
         st.close();
      }

      try {
         st = c.createStatement();

         try {
            if (this.type.equals("sqlite")) {
               st.executeUpdate("CREATE INDEX IF NOT EXISTS " + this.table + "_uuid ON " + this.table + " (uuid)");
            } else {
               st.executeUpdate("CREATE INDEX " + this.table + "_uuid ON " + this.table + " (uuid)");
            }
         } catch (Throwable var18) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var9) {
                  var18.addSuppressed(var9);
               }
            }

            throw var18;
         }

         if (st != null) {
            st.close();
         }
      } catch (SQLException var19) {
      }

      try {
         st = c.createStatement();

         try {
            if (this.type.equals("sqlite")) {
               st.executeUpdate("CREATE INDEX IF NOT EXISTS " + this.table + "_player ON " + this.table + " (player COLLATE NOCASE)");
            } else {
               st.executeUpdate("CREATE INDEX " + this.table + "_player ON " + this.table + " (player)");
            }
         } catch (Throwable var16) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var8) {
                  var16.addSuppressed(var8);
               }
            }

            throw var16;
         }

         if (st != null) {
            st.close();
         }
      } catch (SQLException var17) {
      }

      this.dedupe(c);

      try {
         st = c.createStatement();

         try {
            if (this.type.equals("sqlite")) {
               st.executeUpdate("CREATE UNIQUE INDEX IF NOT EXISTS " + this.table + "_uuid_one ON " + this.table + " (uuid)");
            } else {
               st.executeUpdate("CREATE UNIQUE INDEX " + this.table + "_uuid_one ON " + this.table + " (uuid)");
            }
         } catch (Throwable var14) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var7) {
                  var14.addSuppressed(var7);
               }
            }

            throw var14;
         }

         if (st != null) {
            st.close();
         }
      } catch (SQLException var15) {
      }

      try {
         this.createExtraTables(c);
      } catch (SQLException var13) {
         if (this.log != null) {
            this.log.warning("Could not create the history / purchase tables (balances work anyway): " + var13.getMessage());
         }
      }

      if (!this.type.equals("sqlite")) {
         try {
            st = c.createStatement();

            try {
               st.executeUpdate("ALTER TABLE " + this.table + " MODIFY tokens BIGINT");
            } catch (Throwable var11) {
               if (st != null) {
                  try {
                     st.close();
                  } catch (Throwable var6) {
                     var11.addSuppressed(var6);
                  }
               }

               throw var11;
            }

            if (st != null) {
               st.close();
            }
         } catch (SQLException var12) {
         }
      }
   }

   private boolean sqlite() {
      return this.type.equals("sqlite");
   }

   private void createExtraTables(Connection c) throws SQLException {
      String id = this.sqlite() ? "id INTEGER PRIMARY KEY AUTOINCREMENT" : "id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY";
      this.historyOk = this.create(
         c,
         "CREATE TABLE IF NOT EXISTS "
            + this.table
            + "_history ("
            + id
            + ", at BIGINT, uuid VARCHAR(36), player VARCHAR(100), kind VARCHAR(16), amount BIGINT, balance BIGINT, cause VARCHAR(255), server VARCHAR(64))"
      );
      this.purchasesOk = this.create(
         c,
         "CREATE TABLE IF NOT EXISTS "
            + this.table
            + "_purchases (who VARCHAR(36) NOT NULL, item VARCHAR(100) NOT NULL, period VARCHAR(16) NOT NULL, amount INT NOT NULL, PRIMARY KEY (who, item, period))"
      );
      this.metaOk = this.create(c, "CREATE TABLE IF NOT EXISTS " + this.table + "_meta (k VARCHAR(64) NOT NULL PRIMARY KEY, v TEXT)");
      this.adminOk = this.create(
         c,
         "CREATE TABLE IF NOT EXISTS "
            + this.table
            + "_adminlog ("
            + id
            + ", at BIGINT, admin VARCHAR(100), action VARCHAR(32), target VARCHAR(100), amount BIGINT, detail VARCHAR(255), server VARCHAR(64))"
      );
      this.opsOk = this.create(c, "CREATE TABLE IF NOT EXISTS " + this.table + "_ops (id VARCHAR(80) NOT NULL PRIMARY KEY, at BIGINT)");
      this.earnedOk = this.create(
         c,
         "CREATE TABLE IF NOT EXISTS "
            + this.table
            + "_earned (uuid VARCHAR(36) NOT NULL, period VARCHAR(16) NOT NULL, amount BIGINT NOT NULL, PRIMARY KEY (uuid, period))"
      );
      if (this.opsOk) {
         try {
            PreparedStatement ps = c.prepareStatement("DELETE FROM " + this.table + "_ops WHERE at < ? AND id NOT LIKE 'chq-%'");

            try {
               ps.setLong(1, System.currentTimeMillis() - 259200000L);
               ps.executeUpdate();
            } catch (Throwable var10) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var7) {
                     var10.addSuppressed(var7);
                  }
               }

               throw var10;
            }

            if (ps != null) {
               ps.close();
            }
         } catch (SQLException var11) {
         }
      }

      this.changesOk = !this.sqlite()
         && this.create(c, "CREATE TABLE IF NOT EXISTS " + this.table + "_changes (" + id + ", uuid VARCHAR(36), server VARCHAR(64), at BIGINT)");

      try {
         Statement st = c.createStatement();

         try {
            if (this.sqlite()) {
               st.executeUpdate("CREATE INDEX IF NOT EXISTS " + this.table + "_history_uuid ON " + this.table + "_history (uuid, at)");
            } else {
               st.executeUpdate("CREATE INDEX " + this.table + "_history_uuid ON " + this.table + "_history (uuid, at)");
            }
         } catch (Throwable var8) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var6) {
                  var8.addSuppressed(var6);
               }
            }

            throw var8;
         }

         if (st != null) {
            st.close();
         }
      } catch (SQLException var9) {
      }
   }

   private String insertIgnore() {
      return this.sqlite() ? "INSERT OR IGNORE" : "INSERT IGNORE";
   }

   private boolean mark(Connection c, String id) throws SQLException {
      PreparedStatement ps = c.prepareStatement(this.insertIgnore() + " INTO " + this.table + "_ops (id, at) VALUES (?, ?)");

      boolean var4;
      try {
         ps.setString(1, id);
         ps.setLong(2, System.currentTimeMillis());
         var4 = ps.executeUpdate() > 0;
      } catch (Throwable var7) {
         if (ps != null) {
            try {
               ps.close();
            } catch (Throwable var6) {
               var7.addSuppressed(var6);
            }
         }

         throw var7;
      }

      if (ps != null) {
         ps.close();
      }

      return var4;
   }

   @Override
   public boolean claim(String id) throws Exception {
      return !this.opsOk ? true : this.write(c -> this.mark(c, id));
   }

   @Override
   public List<String> claims(String prefix) throws Exception {
      return (List<String>)(!this.opsOk ? new ArrayList<>() : this.retry(c -> {
         List<String> out = new ArrayList<>();
         PreparedStatement ps = c.prepareStatement("SELECT id FROM " + this.table + "_ops WHERE id LIKE ?");

         try {
            ps.setString(1, prefix.replace("%", "") + "%");
            ResultSet rs = ps.executeQuery();

            try {
               while (rs.next()) {
                  out.add(rs.getString(1));
               }
            } catch (Throwable var10) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }
               }

               throw var10;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var11) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var8) {
                  var11.addSuppressed(var8);
               }
            }

            throw var11;
         }

         if (ps != null) {
            ps.close();
         }

         return out;
      }));
   }

   @Override
   public void metaIfAbsent(String key, String value) throws Exception {
      if (this.metaOk) {
         this.write(c -> {
            PreparedStatement ps = c.prepareStatement(this.insertIgnore() + " INTO " + this.table + "_meta (k, v) VALUES (?, ?)");

            try {
               ps.setString(1, key);
               ps.setString(2, value);
               ps.executeUpdate();
            } catch (Throwable var8) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var7) {
                     var8.addSuppressed(var7);
                  }
               }

               throw var8;
            }

            if (ps != null) {
               ps.close();
            }

            return null;
         });
      }
   }

   @Override
   public boolean applied(String id) throws Exception {
      return !this.opsOk ? false : this.retry(c -> {
         PreparedStatement ps = c.prepareStatement("SELECT 1 FROM " + this.table + "_ops WHERE id = ?");

         Boolean var5;
         try {
            ps.setString(1, id);
            ResultSet rs = ps.executeQuery();

            try {
               var5 = rs.next();
            } catch (Throwable var9) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var10) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var7) {
                  var10.addSuppressed(var7);
               }
            }

            throw var10;
         }

         if (ps != null) {
            ps.close();
         }

         return var5;
      });
   }

   private boolean once(String op, SqlStorage.Sql<Boolean> change) throws Exception {
      return this.retry(c -> {
         c.setAutoCommit(false);

         Boolean e;
         try {
            if (!this.mark(c, op)) {
               c.rollback();
               return false;
            }

            if (change.run(c)) {
               c.commit();
               return true;
            }

            c.rollback();
            e = true;
         } catch (Throwable var17) {
            try {
               c.rollback();
            } catch (SQLException var16) {
            }

            if (var17 instanceof SQLException) {
               throw (SQLException)var17;
            }

            throw new SQLException(var17);
         } finally {
            try {
               c.setAutoCommit(true);
            } catch (SQLException var15) {
            }
         }

         return e;
      });
   }

   @Override
   public long add(UUID uuid, String name, long delta, long start, String op) throws Exception {
      if (this.opsOk && op != null) {
         this.create(uuid, name, start);
         this.once(
            op,
            c -> {
               String sql = delta >= 0L
                  ? "UPDATE " + this.table + " SET tokens = CASE WHEN tokens > ? THEN " + Long.MAX_VALUE + " ELSE tokens + ? END WHERE uuid = ?"
                  : "UPDATE " + this.table + " SET tokens = CASE WHEN tokens + ? < 0 THEN 0 ELSE tokens + ? END WHERE uuid = ?";
               PreparedStatement ps = c.prepareStatement(sql);

               try {
                  ps.setLong(1, delta >= 0L ? Long.MAX_VALUE - delta : delta);
                  ps.setLong(2, delta);
                  ps.setString(3, uuid.toString());
                  ps.executeUpdate();
               } catch (Throwable var10) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var9) {
                        var10.addSuppressed(var9);
                     }
                  }

                  throw var10;
               }

               if (ps != null) {
                  ps.close();
               }

               return true;
            }
         );
         this.changed(uuid);
         Long now = this.get(uuid);
         return now == null ? 0L : now;
      } else {
         return this.add(uuid, name, delta, start);
      }
   }

   @Override
   public long take(UUID uuid, long amount, String op) throws Exception {
      if (this.opsOk && op != null) {
         boolean[] enough = new boolean[]{true};
         boolean first = this.once(op, c -> {
            PreparedStatement ps = c.prepareStatement("UPDATE " + this.table + " SET tokens = tokens - ? WHERE uuid = ? AND tokens >= ?");

            Boolean var7x;
            try {
               ps.setLong(1, amount);
               ps.setString(2, uuid.toString());
               ps.setLong(3, amount);
               enough[0] = ps.executeUpdate() > 0;
               var7x = enough[0];
            } catch (Throwable var10) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }
               }

               throw var10;
            }

            if (ps != null) {
               ps.close();
            }

            return var7x;
         });
         if (first && !enough[0]) {
            return -1L;
         } else {
            this.changed(uuid);
            Long now = this.get(uuid);
            return now == null ? 0L : now;
         }
      } else {
         return this.take(uuid, amount);
      }
   }

   @Override
   public void set(UUID uuid, String name, long value, String op) throws Exception {
      if (this.opsOk && op != null) {
         this.create(uuid, name, value);
         this.once(op, c -> {
            PreparedStatement ps = c.prepareStatement("UPDATE " + this.table + " SET tokens = ? WHERE uuid = ?");

            try {
               ps.setLong(1, Math.max(0L, value));
               ps.setString(2, uuid.toString());
               ps.executeUpdate();
            } catch (Throwable var9) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (ps != null) {
               ps.close();
            }

            return true;
         });
         this.changed(uuid);
      } else {
         this.set(uuid, name, value);
      }
   }

   @Override
   public void earned(UUID uuid, long amount, String... periods) throws Exception {
      if (this.earnedOk && amount > 0L) {
         for (String period : periods) {
            this.write(c -> {
               PreparedStatement ps = c.prepareStatement(this.insertIgnore() + " INTO " + this.table + "_earned (uuid, period, amount) VALUES (?, ?, 0)");

               try {
                  ps.setString(1, uuid.toString());
                  ps.setString(2, period);
                  ps.executeUpdate();
               } catch (Throwable var12) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var10) {
                        var12.addSuppressed(var10);
                     }
                  }

                  throw var12;
               }

               if (ps != null) {
                  ps.close();
               }

               ps = c.prepareStatement("UPDATE " + this.table + "_earned SET amount = amount + ? WHERE uuid = ? AND period = ?");

               try {
                  ps.setLong(1, amount);
                  ps.setString(2, uuid.toString());
                  ps.setString(3, period);
                  ps.executeUpdate();
               } catch (Throwable var11) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var9) {
                        var11.addSuppressed(var9);
                     }
                  }

                  throw var11;
               }

               if (ps != null) {
                  ps.close();
               }

               return null;
            });
         }
      }
   }

   @Override
   public List<Storage.Account> topEarned(String period, int limit) throws Exception {
      return (List<Storage.Account>)(!this.earnedOk
         ? new ArrayList<>()
         : this.retry(
            c -> {
               List<Storage.Account> out = new ArrayList<>();
               PreparedStatement ps = c.prepareStatement(
                  "SELECT e.uuid, (SELECT t.player FROM "
                     + this.table
                     + " t WHERE t.uuid = e.uuid LIMIT 1), e.amount FROM "
                     + this.table
                     + "_earned e WHERE e.period = ? ORDER BY e.amount DESC LIMIT ?"
               );

               try {
                  ps.setString(1, period);
                  ps.setInt(2, limit);
                  ResultSet rs = ps.executeQuery();

                  try {
                     while (rs.next()) {
                        Storage.Account a = this.account(rs);
                        if (a != null) {
                           out.add(a);
                        }
                     }
                  } catch (Throwable var11) {
                     if (rs != null) {
                        try {
                           rs.close();
                        } catch (Throwable var10) {
                           var11.addSuppressed(var10);
                        }
                     }

                     throw var11;
                  }

                  if (rs != null) {
                     rs.close();
                  }
               } catch (Throwable var12) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var9) {
                        var12.addSuppressed(var9);
                     }
                  }

                  throw var12;
               }

               if (ps != null) {
                  ps.close();
               }

               return out;
            }
         ));
   }

   @Override
   public void pruneEarned(Set<String> keep) throws Exception {
      if (this.earnedOk && !keep.isEmpty()) {
         StringBuilder in = new StringBuilder();

         for (int i = 0; i < keep.size(); i++) {
            in.append(i == 0 ? "?" : ", ?");
         }

         this.write(c -> {
            PreparedStatement ps = c.prepareStatement("DELETE FROM " + this.table + "_earned WHERE period NOT IN (" + in + ") AND period NOT LIKE 's%'");

            try {
               int ix = 1;

               for (String k : keep) {
                  ps.setString(ix++, k);
               }

               ps.executeUpdate();
            } catch (Throwable var9) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (ps != null) {
               ps.close();
            }

            return null;
         });
      }
   }

   private boolean create(Connection c, String sql) {
      try {
         Statement st = c.createStatement();

         boolean var4;
         try {
            st.executeUpdate(sql);
            var4 = true;
         } catch (Throwable var7) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var6) {
                  var7.addSuppressed(var6);
               }
            }

            throw var7;
         }

         if (st != null) {
            st.close();
         }

         return var4;
      } catch (SQLException var8) {
         if (this.log != null) {
            this.log.warning("Could not create a table (" + var8.getMessage() + "): that feature is off, balances work anyway.");
         }

         return false;
      }
   }

   public void server(String name) {
      this.server = name == null ? "" : name;
   }

   @Override
   public boolean shared() {
      return !this.sqlite();
   }

   private void changed(UUID uuid) {
      if (this.changesOk) {
         try {
            this.write(c -> {
               PreparedStatement ps = c.prepareStatement("INSERT INTO " + this.table + "_changes (uuid, server, at) VALUES (?, ?, ?)");

               try {
                  ps.setString(1, uuid.toString());
                  ps.setString(2, this.instance);
                  ps.setLong(3, System.currentTimeMillis());
                  ps.executeUpdate();
               } catch (Throwable var7) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var6) {
                        var7.addSuppressed(var6);
                     }
                  }

                  throw var7;
               }

               if (ps != null) {
                  ps.close();
               }

               return null;
            });
         } catch (Exception var3) {
            if (this.log != null) {
               this.log.fine("Could not write the change feed: " + var3.getMessage());
            }
         }
      }
   }

   @Override
   public List<UUID> changes(String me) throws Exception {
      if (!this.changesOk) {
         return Collections.emptyList();
      } else {
         long now = System.currentTimeMillis();
         if (now - this.lastPrune > 300000L) {
            this.lastPrune = now;
            this.write(c -> {
               PreparedStatement ps = c.prepareStatement("DELETE FROM " + this.table + "_changes WHERE at < ?");

               try {
                  ps.setLong(1, now - 600000L);
                  ps.executeUpdate();
               } catch (Throwable var8) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var7) {
                        var8.addSuppressed(var7);
                     }
                  }

                  throw var8;
               }

               if (ps != null) {
                  ps.close();
               }

               return null;
            });
         }

         if (this.lastChange < 0L || ++this.polls % 60 == 0) {
            long max = this.retry(c -> {
               Statement st = c.createStatement();

               Long var4x;
               try {
                  ResultSet rs = st.executeQuery("SELECT MAX(id) FROM " + this.table + "_changes");

                  try {
                     var4x = rs.next() ? rs.getLong(1) : 0L;
                  } catch (Throwable var8) {
                     if (rs != null) {
                        try {
                           rs.close();
                        } catch (Throwable var7) {
                           var8.addSuppressed(var7);
                        }
                     }

                     throw var8;
                  }

                  if (rs != null) {
                     rs.close();
                  }
               } catch (Throwable var9) {
                  if (st != null) {
                     try {
                        st.close();
                     } catch (Throwable var6x) {
                        var9.addSuppressed(var6x);
                     }
                  }

                  throw var9;
               }

               if (st != null) {
                  st.close();
               }

               return var4x;
            });
            if (this.lastChange < 0L || max < this.lastChange) {
               this.lastChange = max;
               return Collections.emptyList();
            }
         }

         List<UUID> out = new ArrayList<>();
         long[] max = new long[]{this.lastChange};
         this.retry(c -> {
            PreparedStatement ps = c.prepareStatement("SELECT id, uuid, server FROM " + this.table + "_changes WHERE id > ? ORDER BY id LIMIT 500");

            try {
               ps.setLong(1, this.lastChange);
               ResultSet rs = ps.executeQuery();

               try {
                  while (rs.next()) {
                     max[0] = Math.max(max[0], rs.getLong(1));
                     if (!this.instance.equals(rs.getString(3))) {
                        try {
                           UUID u = UUID.fromString(rs.getString(2));
                           if (!out.contains(u)) {
                              out.add(u);
                           }
                        } catch (Exception var10) {
                        }
                     }
                  }
               } catch (Throwable var11) {
                  if (rs != null) {
                     try {
                        rs.close();
                     } catch (Throwable var9) {
                        var11.addSuppressed(var9);
                     }
                  }

                  throw var11;
               }

               if (rs != null) {
                  rs.close();
               }
            } catch (Throwable var12) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var8) {
                     var12.addSuppressed(var8);
                  }
               }

               throw var12;
            }

            if (ps != null) {
               ps.close();
            }

            return null;
         });
         this.lastChange = max[0];
         return out;
      }
   }

   private static String cut(String s, int n) {
      return s == null ? "" : (s.length() > n ? s.substring(0, n) : s);
   }

   @Override
   public void adminLog(Storage.AdminEntry e) throws Exception {
      if (this.adminOk) {
         this.write(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                  "INSERT INTO " + this.table + "_adminlog (at, admin, action, target, amount, detail, server) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
               ps.setLong(1, e.time);
               ps.setString(2, cut(e.admin, 100));
               ps.setString(3, cut(e.action, 32));
               ps.setString(4, cut(e.target, 100));
               ps.setLong(5, e.amount);
               ps.setString(6, cut(e.detail, 255));
               ps.setString(7, cut(e.server, 64));
               ps.executeUpdate();
            }
            return null;
         });
      }
   }

   @Override
   public List<Storage.AdminEntry> adminLog(int offset, int limit) throws Exception {
      if (!this.adminOk) {
         return new ArrayList<>();
      }
      return this.retry(c -> {
         List<Storage.AdminEntry> out = new ArrayList<>();
         try (PreparedStatement ps = c.prepareStatement(
               "SELECT at, admin, action, target, amount, detail, server FROM " + this.table + "_adminlog ORDER BY at DESC, id DESC LIMIT ? OFFSET ?")) {
            ps.setInt(1, limit);
            ps.setInt(2, Math.max(0, offset));
            try (java.sql.ResultSet rs = ps.executeQuery()) {
               while (rs.next()) {
                  out.add(new Storage.AdminEntry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getLong(5), rs.getString(6), rs.getString(7)));
               }
            }
         }
         return out;
      });
   }

   @Override
   public void history(Storage.Tx tx) throws Exception {
      if (this.historyOk) {
         this.write(
            c -> {
               PreparedStatement ps = c.prepareStatement(
                  "INSERT INTO " + this.table + "_history (at, uuid, player, kind, amount, balance, cause, server) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
               );

               try {
                  ps.setLong(1, tx.time);
                  ps.setString(2, tx.uuid.toString());
                  ps.setString(3, tx.name == null ? "" : tx.name);
                  ps.setString(4, tx.action);
                  ps.setLong(5, tx.amount);
                  ps.setLong(6, tx.balance);
                  ps.setString(7, tx.cause == null ? "" : (tx.cause.length() > 255 ? tx.cause.substring(0, 255) : tx.cause));
                  ps.setString(8, tx.server == null ? "" : tx.server);
                  ps.executeUpdate();
               } catch (Throwable var7) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var6) {
                        var7.addSuppressed(var6);
                     }
                  }

                  throw var7;
               }

               if (ps != null) {
                  ps.close();
               }

               return null;
            }
         );
      }
   }

   @Override
   public long historyCount(UUID uuid) throws Exception {
      return !this.historyOk ? 0L : this.retry(c -> {
         PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM " + this.table + "_history WHERE uuid = ?");

         Long var5;
         try {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();

            try {
               var5 = rs.next() ? rs.getLong(1) : 0L;
            } catch (Throwable var9) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var10) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var7) {
                  var10.addSuppressed(var7);
               }
            }

            throw var10;
         }

         if (ps != null) {
            ps.close();
         }

         return var5;
      });
   }

   @Override
   public List<Storage.Tx> history(UUID uuid, int offset, int limit) throws Exception {
      return (List<Storage.Tx>)(!this.historyOk
         ? new ArrayList<>()
         : this.retry(
            c -> {
               List<Storage.Tx> out = new ArrayList<>();
               PreparedStatement ps = c.prepareStatement(
                  "SELECT at, player, kind, amount, balance, cause, server FROM "
                     + this.table
                     + "_history WHERE uuid = ? ORDER BY at DESC, id DESC LIMIT ? OFFSET ?"
               );

               try {
                  ps.setString(1, uuid.toString());
                  ps.setInt(2, limit);
                  ps.setInt(3, Math.max(0, offset));
                  ResultSet rs = ps.executeQuery();

                  try {
                     while (rs.next()) {
                        out.add(
                           new Storage.Tx(rs.getLong(1), uuid, rs.getString(2), rs.getString(3), rs.getLong(4), rs.getLong(5), rs.getString(6), rs.getString(7))
                        );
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
               } catch (Throwable var13) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var10) {
                        var13.addSuppressed(var10);
                     }
                  }

                  throw var13;
               }

               if (ps != null) {
                  ps.close();
               }

               return out;
            }
         ));
   }

   @Override
   public void pruneHistory(long before) throws Exception {
      if (this.historyOk) {
         this.write(c -> {
            PreparedStatement ps = c.prepareStatement("DELETE FROM " + this.table + "_history WHERE at < ?");

            try {
               ps.setLong(1, before);
               ps.executeUpdate();
            } catch (Throwable var8) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var7) {
                     var8.addSuppressed(var7);
                  }
               }

               throw var8;
            }

            if (ps != null) {
               ps.close();
            }

            return null;
         });
      }
   }

   @Override
   public int resetBought(String who) throws Exception {
      return !this.purchasesOk ? 0 : this.write(c -> {
         try (PreparedStatement ps = c.prepareStatement("DELETE FROM " + this.table + "_purchases WHERE who = ?")) {
            ps.setString(1, who);
            return ps.executeUpdate();
         }
      });
   }

   @Override
   public int bought(String who, String key, String period) throws Exception {
      return !this.purchasesOk ? 0 : this.retry(c -> {
         PreparedStatement ps = c.prepareStatement("SELECT amount FROM " + this.table + "_purchases WHERE who = ? AND item = ? AND period = ?");

         Integer var7;
         try {
            ps.setString(1, who);
            ps.setString(2, key);
            ps.setString(3, period);
            ResultSet rs = ps.executeQuery();

            try {
               var7 = rs.next() ? rs.getInt(1) : 0;
            } catch (Throwable var11) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var10) {
                     var11.addSuppressed(var10);
                  }
               }

               throw var11;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var12) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var9) {
                  var12.addSuppressed(var9);
               }
            }

            throw var12;
         }

         if (ps != null) {
            ps.close();
         }

         return var7;
      });
   }

   @Override
   public boolean reserve(String who, String key, String period, int max) throws Exception {
      if (max <= 0) {
         return false;
      } else if (!this.purchasesOk) {
         throw new IllegalStateException("the purchases table is missing");
      } else {
         this.write(
            c -> {
               PreparedStatement ps = c.prepareStatement(
                  (this.sqlite() ? "INSERT OR IGNORE" : "INSERT IGNORE") + " INTO " + this.table + "_purchases (who, item, period, amount) VALUES (?, ?, ?, 0)"
               );

               try {
                  ps.setString(1, who);
                  ps.setString(2, key);
                  ps.setString(3, period);
                  ps.executeUpdate();
               } catch (Throwable var9) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var8) {
                        var9.addSuppressed(var8);
                     }
                  }

                  throw var9;
               }

               if (ps != null) {
                  ps.close();
               }

               return null;
            }
         );
         int rows = this.write(
            c -> {
               PreparedStatement ps = c.prepareStatement(
                  "UPDATE " + this.table + "_purchases SET amount = amount + 1 WHERE who = ? AND item = ? AND period = ? AND amount < ?"
               );

               Integer var7;
               try {
                  ps.setString(1, who);
                  ps.setString(2, key);
                  ps.setString(3, period);
                  ps.setInt(4, max);
                  var7 = ps.executeUpdate();
               } catch (Throwable var10) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var9) {
                        var10.addSuppressed(var9);
                     }
                  }

                  throw var10;
               }

               if (ps != null) {
                  ps.close();
               }

               return var7;
            }
         );
         return rows > 0;
      }
   }

   @Override
   public void release(String who, String key, String period) throws Exception {
      if (this.purchasesOk) {
         this.write(
            c -> {
               PreparedStatement ps = c.prepareStatement(
                  "UPDATE " + this.table + "_purchases SET amount = amount - 1 WHERE who = ? AND item = ? AND period = ? AND amount > 0"
               );

               try {
                  ps.setString(1, who);
                  ps.setString(2, key);
                  ps.setString(3, period);
                  ps.executeUpdate();
               } catch (Throwable var9) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var8) {
                        var9.addSuppressed(var8);
                     }
                  }

                  throw var9;
               }

               if (ps != null) {
                  ps.close();
               }

               return null;
            }
         );
      }
   }

   @Override
   public java.util.Map<String, String> metaPrefix(String prefix) throws Exception {
      java.util.Map<String, String> out = new java.util.HashMap<>();
      if (!this.metaOk) {
         return out;
      }
      return this.retry(c -> {
         java.util.Map<String, String> found = new java.util.HashMap<>();
         try (PreparedStatement ps = c.prepareStatement("SELECT k, v FROM " + this.table + "_meta WHERE k LIKE ?")) {
            ps.setString(1, prefix.replace("%", "").replace("_", "") + "%");
            try (ResultSet rs = ps.executeQuery()) {
               while (rs.next()) {
                  found.put(rs.getString(1), rs.getString(2));
               }
            }
         }
         return found;
      });
   }

   @Override
   public String meta(String key) throws Exception {
      return !this.metaOk ? null : this.retry(c -> {
         PreparedStatement ps = c.prepareStatement("SELECT v FROM " + this.table + "_meta WHERE k = ?");

         String var5;
         try {
            ps.setString(1, key);
            ResultSet rs = ps.executeQuery();

            try {
               var5 = rs.next() ? rs.getString(1) : null;
            } catch (Throwable var9) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var10) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var7) {
                  var10.addSuppressed(var7);
               }
            }

            throw var10;
         }

         if (ps != null) {
            ps.close();
         }

         return var5;
      });
   }

   @Override
   public void meta(String key, String value) throws Exception {
      if (this.metaOk) {
         this.write(c -> {
            if (value == null) {
               PreparedStatement ps = c.prepareStatement("DELETE FROM " + this.table + "_meta WHERE k = ?");

               try {
                  ps.setString(1, key);
                  ps.executeUpdate();
               } catch (Throwable var10) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var8) {
                        var10.addSuppressed(var8);
                     }
                  }

                  throw var10;
               }

               if (ps != null) {
                  ps.close();
               }
            } else {
               PreparedStatement ps = c.prepareStatement("REPLACE INTO " + this.table + "_meta (k, v) VALUES (?, ?)");

               try {
                  ps.setString(1, key);
                  ps.setString(2, value);
                  ps.executeUpdate();
               } catch (Throwable var9) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var7) {
                        var9.addSuppressed(var7);
                     }
                  }

                  throw var9;
               }

               if (ps != null) {
                  ps.close();
               }
            }

            return null;
         });
      }
   }

   private void dedupe(Connection c) {
      try {
         List<String> dupes = new ArrayList<>();
         Statement st = c.createStatement();

         try {
            ResultSet rs = st.executeQuery("SELECT uuid FROM " + this.table + " GROUP BY uuid HAVING COUNT(*) > 1");

            try {
               while (rs.next()) {
                  dupes.add(rs.getString(1));
               }
            } catch (Throwable var40) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var33) {
                     var40.addSuppressed(var33);
                  }
               }

               throw var40;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var41) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var32) {
                  var41.addSuppressed(var32);
               }
            }

            throw var41;
         }

         if (st != null) {
            st.close();
         }

         if (dupes.isEmpty()) {
            return;
         }

         c.setAutoCommit(false);

         try {
            for (String id : dupes) {
               String name = null;
               long tokens = 0L;
               PreparedStatement ps = c.prepareStatement("SELECT player, tokens FROM " + this.table + " WHERE uuid = ? LIMIT 1");

               try {
                  ps.setString(1, id);
                  ResultSet rs = ps.executeQuery();

                  try {
                     if (rs.next()) {
                        name = rs.getString(1);
                        tokens = rs.getLong(2);
                     }
                  } catch (Throwable var36) {
                     if (rs != null) {
                        try {
                           rs.close();
                        } catch (Throwable var31) {
                           var36.addSuppressed(var31);
                        }
                     }

                     throw var36;
                  }

                  if (rs != null) {
                     rs.close();
                  }
               } catch (Throwable var37) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var30) {
                        var37.addSuppressed(var30);
                     }
                  }

                  throw var37;
               }

               if (ps != null) {
                  ps.close();
               }

               ps = c.prepareStatement("DELETE FROM " + this.table + " WHERE uuid = ?");

               try {
                  ps.setString(1, id);
                  ps.executeUpdate();
               } catch (Throwable var35) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var29) {
                        var35.addSuppressed(var29);
                     }
                  }

                  throw var35;
               }

               if (ps != null) {
                  ps.close();
               }

               ps = c.prepareStatement("INSERT INTO " + this.table + " (player, uuid, tokens) VALUES (?, ?, ?)");

               try {
                  ps.setString(1, name == null ? "" : name);
                  ps.setString(2, id);
                  ps.setLong(3, tokens);
                  ps.executeUpdate();
               } catch (Throwable var34) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var28) {
                        var34.addSuppressed(var28);
                     }
                  }

                  throw var34;
               }

               if (ps != null) {
                  ps.close();
               }
            }

            c.commit();
            if (this.log != null) {
               this.log.info("Merged the duplicated rows of " + dupes.size() + " player(s) in the " + this.table + " table.");
            }
         } catch (SQLException var38) {
            c.rollback();
            throw var38;
         } finally {
            c.setAutoCommit(true);
         }
      } catch (SQLException var42) {
         if (this.log != null) {
            this.log.warning("Could not merge duplicated rows: " + var42.getMessage());
         }
      }
   }

   private Connection connection() throws SQLException {
      if (this.connection != null) {
         boolean ok;
         try {
            ok = !this.connection.isClosed() && (this.type.equals("sqlite") || this.connection.isValid(3));
         } catch (Throwable var4) {
            ok = false;
         }

         if (ok) {
            return this.connection;
         }

         try {
            this.connection.close();
         } catch (Throwable var3) {
         }
      }

      this.connection = this.type.equals("sqlite") ? DriverManager.getConnection(this.url) : DriverManager.getConnection(this.url, this.props);
      return this.connection;
   }

   @Override
   public void close() {
      if (this.connection != null) {
         try {
            this.connection.close();
         } catch (Throwable var2) {
         }

         this.connection = null;
      }
   }

   private <T> T retry(SqlStorage.Sql<T> work) throws Exception {
      return this.run(work, true);
   }

   private static final String[][] PARTS = {
      {"meta", "k, v"}, {"ops", "id, at"}, {"earned", "uuid, period, amount"}, {"purchases", "who, item, period, amount"},
      {"history", "at, uuid, player, kind, amount, balance, cause, server"}
   };

   private static String columns(String part) {
      for (String[] p : PARTS) {
         if (p[0].equals(part)) {
            return p[1];
         }
      }
      return null;
   }

   private boolean partOk(String part) {
      switch (part) {
         case "meta": return this.metaOk;
         case "ops": return this.opsOk;
         case "earned": return this.earnedOk;
         case "purchases": return this.purchasesOk;
         case "history": return this.historyOk;
         default: return false;
      }
   }

   @Override
   public List<String[]> rows(String part) throws Exception {
      String cols = columns(part);
      if (cols == null || !this.partOk(part)) {
         return new ArrayList<>();
      }

      return this.retry(c -> {
         List<String[]> out = new ArrayList<>();
         try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT " + cols + " FROM " + this.table + "_" + part)) {
            int n = rs.getMetaData().getColumnCount();
            while (rs.next()) {
               String[] r = new String[n];
               for (int i = 0; i < n; i++) {
                  r[i] = rs.getString(i + 1);
               }
               out.add(r);
            }
         }
         return out;
      });
   }

   @Override
   public int insertRows(String part, List<String[]> rows) throws Exception {
      String cols = columns(part);
      if (cols == null || !this.partOk(part) || rows.isEmpty()) {
         return 0;
      }

      int n = cols.split(",").length;
      StringBuilder q = new StringBuilder(this.sqlite() ? "INSERT OR IGNORE INTO " : "INSERT IGNORE INTO ");
      q.append(this.table).append("_").append(part).append(" (").append(cols).append(") VALUES (");
      for (int i = 0; i < n; i++) {
         q.append(i == 0 ? "?" : ", ?");
      }
      q.append(")");
      String sql = q.toString();
      return this.write(c -> {
         boolean auto = c.getAutoCommit();
         c.setAutoCommit(false);
         int done = 0;
         try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (String[] r : rows) {
               for (int i = 0; i < n; i++) {
                  ps.setString(i + 1, i < r.length ? r[i] : null);
               }
               ps.addBatch();
               if (++done % 500 == 0) {
                  ps.executeBatch();
               }
            }
            ps.executeBatch();
            c.commit();
         } catch (SQLException e) {
            c.rollback();
            throw e;
         } finally {
            c.setAutoCommit(auto);
         }
         return done;
      });
   }

   private <T> T write(SqlStorage.Sql<T> work) throws Exception {
      return this.run(work, false);
   }

   private <T> T run(SqlStorage.Sql<T> work, boolean again) throws Exception {
      try {
         return work.run(this.connection());
      } catch (SQLException var4) {
         if (again && !this.type.equals("sqlite")) {
            this.close();
            return work.run(this.connection());
         } else {
            throw var4;
         }
      }
   }

   @Override
   public Long get(UUID uuid) throws Exception {
      return this.retry(c -> {
         PreparedStatement ps = c.prepareStatement("SELECT tokens FROM " + this.table + " WHERE uuid = ? LIMIT 1");

         Long var5;
         try {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();

            try {
               var5 = rs.next() ? rs.getLong(1) : null;
            } catch (Throwable var9) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var10) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var7) {
                  var10.addSuppressed(var7);
               }
            }

            throw var10;
         }

         if (ps != null) {
            ps.close();
         }

         return var5;
      });
   }

   @Override
   public boolean create(UUID uuid, String name, long start) throws Exception {
      if (this.get(uuid) != null) {
         if (name != null) {
            this.updateName(uuid, name);
         }

         return false;
      } else {
         this.write(c -> {
            PreparedStatement ps = c.prepareStatement(this.insertIgnore() + " INTO " + this.table + " (player, uuid, tokens) VALUES (?, ?, ?)");

            Integer var7;
            try {
               ps.setString(1, name == null ? "" : name);
               ps.setString(2, uuid.toString());
               ps.setLong(3, Math.max(0L, start));
               var7 = ps.executeUpdate();
            } catch (Throwable var10) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }
               }

               throw var10;
            }

            if (ps != null) {
               ps.close();
            }

            return var7;
         });
         if (start > 0L) {
            this.changed(uuid);
         }

         return true;
      }
   }

   @Override
   public long add(UUID uuid, String name, long delta, long start) throws Exception {
      this.create(uuid, name, start);
      this.write(
         c -> {
            String sql = delta >= 0L
               ? "UPDATE " + this.table + " SET tokens = tokens + ? WHERE uuid = ?"
               : "UPDATE " + this.table + " SET tokens = CASE WHEN tokens + ? < 0 THEN 0 ELSE tokens + ? END WHERE uuid = ?";
            PreparedStatement ps = c.prepareStatement(sql);

            try {
               ps.setLong(1, delta);
               if (delta >= 0L) {
                  ps.setString(2, uuid.toString());
               } else {
                  ps.setLong(2, delta);
                  ps.setString(3, uuid.toString());
               }

               ps.executeUpdate();
            } catch (Throwable var10) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }
               }

               throw var10;
            }

            if (ps != null) {
               ps.close();
            }

            return null;
         }
      );
      this.changed(uuid);
      Long now = this.get(uuid);
      return now == null ? 0L : now;
   }

   @Override
   public long take(UUID uuid, long amount) throws Exception {
      int rows = this.write(c -> {
         PreparedStatement ps = c.prepareStatement("UPDATE " + this.table + " SET tokens = tokens - ? WHERE uuid = ? AND tokens >= ?");

         Integer var6;
         try {
            ps.setLong(1, amount);
            ps.setString(2, uuid.toString());
            ps.setLong(3, amount);
            var6 = ps.executeUpdate();
         } catch (Throwable var9) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var8) {
                  var9.addSuppressed(var8);
               }
            }

            throw var9;
         }

         if (ps != null) {
            ps.close();
         }

         return var6;
      });
      if (rows <= 0) {
         return -1L;
      } else {
         this.changed(uuid);
         Long now = this.get(uuid);
         return now == null ? 0L : now;
      }
   }

   @Override
   public void set(UUID uuid, String name, long value) throws Exception {
      this.create(uuid, name, value);
      this.write(c -> {
         PreparedStatement ps = c.prepareStatement("UPDATE " + this.table + " SET tokens = ? WHERE uuid = ?");

         try {
            ps.setLong(1, Math.max(0L, value));
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
         } catch (Throwable var9) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var8) {
                  var9.addSuppressed(var8);
               }
            }

            throw var9;
         }

         if (ps != null) {
            ps.close();
         }

         return null;
      });
      this.changed(uuid);
   }

   @Override
   public void updateName(UUID uuid, String name) throws Exception {
      if (name != null) {
         this.write(c -> {
            PreparedStatement ps = c.prepareStatement("UPDATE " + this.table + " SET player = ? WHERE uuid = ? AND (player IS NULL OR player <> ?)");

            try {
               ps.setString(1, name);
               ps.setString(2, uuid.toString());
               ps.setString(3, name);
               ps.executeUpdate();
            } catch (Throwable var8) {
               if (ps != null) {
                  try {
                     ps.close();
                  } catch (Throwable var7) {
                     var8.addSuppressed(var7);
                  }
               }

               throw var8;
            }

            if (ps != null) {
               ps.close();
            }

            return null;
         });
      }
   }

   @Override
   public Storage.Account account(UUID uuid) throws Exception {
      return this.retry(c -> {
         PreparedStatement ps = c.prepareStatement("SELECT uuid, player, tokens FROM " + this.table + " WHERE uuid = ? LIMIT 1");

         Storage.Account var5;
         try {
            ps.setString(1, uuid.toString());
            ResultSet rs = ps.executeQuery();

            try {
               var5 = rs.next() ? this.account(rs) : null;
            } catch (Throwable var9) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var10) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var7) {
                  var10.addSuppressed(var7);
               }
            }

            throw var10;
         }

         if (ps != null) {
            ps.close();
         }

         return var5;
      });
   }

   @Override
   public Storage.Account byName(String name) throws Exception {
      return this.retry(
         c -> {
            PreparedStatement ps = c.prepareStatement(
               "SELECT uuid, player, tokens FROM " + this.table + " WHERE player = ?" + (this.type.equals("sqlite") ? " COLLATE NOCASE" : "") + " LIMIT 1"
            );

            Storage.Account var5;
            label78: {
               try {
                  ps.setString(1, name);
                  ResultSet rs = ps.executeQuery();

                  label80: {
                     try {
                        if (rs.next()) {
                           var5 = this.account(rs);
                           break label80;
                        }

                        var5 = null;
                     } catch (Throwable var9) {
                        if (rs != null) {
                           try {
                              rs.close();
                           } catch (Throwable var8) {
                              var9.addSuppressed(var8);
                           }
                        }

                        throw var9;
                     }

                     if (rs != null) {
                        rs.close();
                     }
                     break label78;
                  }

                  if (rs != null) {
                     rs.close();
                  }
               } catch (Throwable var10) {
                  if (ps != null) {
                     try {
                        ps.close();
                     } catch (Throwable var7) {
                        var10.addSuppressed(var7);
                     }
                  }

                  throw var10;
               }

               if (ps != null) {
                  ps.close();
               }

               return var5;
            }

            if (ps != null) {
               ps.close();
            }

            return var5;
         }
      );
   }

   private Storage.Account account(ResultSet rs) throws SQLException {
      UUID id;
      try {
         id = UUID.fromString(rs.getString(1));
      } catch (Exception var4) {
         return null;
      }

      return new Storage.Account(id, rs.getString(2), rs.getLong(3));
   }

   @Override
   public List<Storage.Account> top(int limit) throws Exception {
      return this.retry(c -> {
         List<Storage.Account> out = new ArrayList<>();
         PreparedStatement ps = c.prepareStatement("SELECT uuid, player, tokens FROM " + this.table + " ORDER BY tokens DESC LIMIT ?");

         try {
            ps.setInt(1, limit);
            ResultSet rs = ps.executeQuery();

            try {
               while (rs.next()) {
                  Storage.Account a = this.account(rs);
                  if (a != null && out.stream().noneMatch(o -> o.uuid.equals(a.uuid))) {
                     out.add(a);
                  }
               }
            } catch (Throwable var10) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var9) {
                     var10.addSuppressed(var9);
                  }
               }

               throw var10;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var11) {
            if (ps != null) {
               try {
                  ps.close();
               } catch (Throwable var8) {
                  var11.addSuppressed(var8);
               }
            }

            throw var11;
         }

         if (ps != null) {
            ps.close();
         }

         return out;
      });
   }

   @Override
   public List<Storage.Account> all() throws Exception {
      return this.retry(c -> {
         List<Storage.Account> out = new ArrayList<>();
         Statement st = c.createStatement();

         try {
            ResultSet rs = st.executeQuery("SELECT uuid, player, tokens FROM " + this.table);

            try {
               while (rs.next()) {
                  Storage.Account a = this.account(rs);
                  if (a != null) {
                     out.add(a);
                  }
               }
            } catch (Throwable var9) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var8) {
                     var9.addSuppressed(var8);
                  }
               }

               throw var9;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var10) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var7) {
                  var10.addSuppressed(var7);
               }
            }

            throw var10;
         }

         if (st != null) {
            st.close();
         }

         return out;
      });
   }

   @Override
   public int count() throws Exception {
      return this.retry(c -> {
         Statement st = c.createStatement();

         Integer var4;
         try {
            ResultSet rs = st.executeQuery("SELECT COUNT(DISTINCT uuid) FROM " + this.table);

            try {
               var4 = rs.next() ? rs.getInt(1) : 0;
            } catch (Throwable var8) {
               if (rs != null) {
                  try {
                     rs.close();
                  } catch (Throwable var7) {
                     var8.addSuppressed(var7);
                  }
               }

               throw var8;
            }

            if (rs != null) {
               rs.close();
            }
         } catch (Throwable var9) {
            if (st != null) {
               try {
                  st.close();
               } catch (Throwable var6) {
                  var9.addSuppressed(var6);
               }
            }

            throw var9;
         }

         if (st != null) {
            st.close();
         }

         return var4;
      });
   }

   @Override
   public String toString() {
      return this.type + " (" + this.table + ")";
   }

   Logger log() {
      return this.log;
   }

   private interface Sql<T> {
      T run(Connection var1) throws SQLException;
   }
}
