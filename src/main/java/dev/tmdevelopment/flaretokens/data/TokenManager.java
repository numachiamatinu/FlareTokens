package dev.tmdevelopment.flaretokens.data;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.api.TokensChangeEvent;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class TokenManager {
   public static final long CANCELLED = -2L;
   private final FlareTokens plugin;
   private final Storage storage;
   private final ExecutorService db;
   private final Object lock = new Object();
   private final Map<UUID, Long> cache = new ConcurrentHashMap<>();
   private final Map<UUID, Integer> versions = new ConcurrentHashMap<>();
   private final Map<UUID, long[]> offline = new ConcurrentHashMap<>();
   private final Map<UUID, Long> offlineAsked = new ConcurrentHashMap<>();
   private static final long OFFLINE_MS = 60000L;
   private static final int OFFLINE_MAX = 5000;
   private volatile List<Storage.Account> top = Collections.emptyList();
   private final AtomicBoolean topPending = new AtomicBoolean();
   private volatile long topTime;
   private volatile int accounts;
   private volatile long startBalance;
   private volatile boolean logTransactions;
   private volatile boolean keepHistory;
   private volatile String server = "";
   private final File logFile;
   private static final AtomicLong SEQ = new AtomicLong();
   private final Map<String, TokenManager.Op> outstanding = new ConcurrentHashMap<>();
   private final Map<String, TokenManager.Op> failed = Collections.synchronizedMap(new LinkedHashMap<>());
   private final File journal;
   private volatile long lastWarn;
   private volatile String chequeSecret;
   private final Map<String, List<Storage.Account>> topEarned = new ConcurrentHashMap<>();
   private final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
   private static final String INBOX = "inbox-";
   private final Map<UUID, Long> earnedBuffer = new ConcurrentHashMap<>();
   private final List<Runnable> topWaiters = new ArrayList<>();
   private long lastError;
   private int errors;

   public String chequeSecret() {
      return this.chequeSecret;
   }

   private static String newId() {
      return UUID.randomUUID().toString();
   }

   public TokenManager(FlareTokens plugin, Storage storage) {
      this.plugin = plugin;
      this.storage = storage;
      this.db = Executors.newSingleThreadExecutor(r -> {
         Thread t = new Thread(r, "FlareTokens-Storage");
         t.setDaemon(true);
         return t;
      });
      this.reloadSettings();
      this.logFile = new File(plugin.getDataFolder(), "logs/transactions.log");
      this.journal = new File(plugin.getDataFolder(), "data/pending-writes.txt");
   }

   private long run(TokenManager.Op op) throws Exception {
      switch (op.kind) {
         case 'A':
            return this.storage.add(op.uuid, op.name, op.amount, this.startBalance, op.id);
         case 'R':
            return this.storage.applied(op.ref) ? this.storage.add(op.uuid, op.name, op.amount, this.startBalance, op.id) : 0L;
         case 'S':
            this.storage.set(op.uuid, op.name, op.amount, op.id);
            return op.amount;
         case 'T':
            return this.storage.take(op.uuid, op.amount, op.id);
         default:
            return 0L;
      }
   }

   private boolean hasFailed(UUID id) {
      if (this.failed.isEmpty()) {
         return false;
      } else {
         synchronized (this.failed) {
            for (TokenManager.Op op : this.failed.values()) {
               if (op.uuid.equals(id)) {
                  return true;
               }
            }

            return false;
         }
      }
   }

   private void write(TokenManager.Op op, LongConsumer done) {
      this.outstanding.put(op.id, op);

      try {
         this.db.execute(() -> {
            if (this.hasFailed(op.uuid)) {
               this.fail(op, null);
            } else {
               long result;
               try {
                  result = this.run(op);
               } catch (Throwable var6) {
                  this.fail(op, var6);
                  return;
               }

               this.outstanding.remove(op.id);
               if (done != null) {
                  done.accept(result);
               }
            }
         });
      } catch (RejectedExecutionException var4) {
      }
   }

   private void fail(TokenManager.Op op, Throwable t) {
      this.failed.put(op.id, op);
      this.outstanding.put(op.id, op);
      this.saveJournal(this.failed);
      long now = System.currentTimeMillis();
      if (t != null && now - this.lastWarn > 60000L) {
         this.lastWarn = now;
         this.plugin
            .getLogger()
            .warning(
               "Could not save a balance change ("
                  + this.storage.type()
                  + ": "
                  + t.getMessage()
                  + "). Nothing is lost: it is kept in data/pending-writes.txt and tried again every few seconds."
            );
      }
   }

   public void retryFailed() {
      if (!this.failed.isEmpty()) {
         this.async(
            () -> {
               List<TokenManager.Op> list;
               synchronized (this.failed) {
                  list = new ArrayList<>(this.failed.values());
               }

               list.sort((a, b) -> Long.compare(a.seq, b.seq));
               int saved = 0;

               for (TokenManager.Op op : list) {
                  long result;
                  try {
                     result = this.run(op);
                  } catch (Throwable var9) {
                     break;
                  }

                  this.failed.remove(op.id);
                  this.outstanding.remove(op.id);
                  saved++;
                  if (op.kind == 'T' && result < 0L) {
                     this.plugin
                        .getLogger()
                        .warning("A purchase of " + op.name + " (" + op.amount + " tokens) could not be charged: the balance in the database was lower.");
                  }

                  if (this.cache.containsKey(op.uuid) && !this.hasFailed(op.uuid)) {
                     UUID id = op.uuid;
                     this.sync(id, () -> this.reload(id, 3));
                  }
               }

               if (saved > 0) {
                  this.saveJournal(this.failed);
                  if (this.failed.isEmpty()) {
                     this.plugin.getLogger().info("The database is back: " + saved + " waiting balance change(s) saved.");
                  }
               }
            }
         );
      }
   }

   private long adjust(UUID id, long value) {
      if (this.failed.isEmpty()) {
         return value;
      } else {
         synchronized (this.failed) {
            for (TokenManager.Op op : this.failed.values()) {
               if (op.uuid.equals(id)) {
                  if (op.kind == 'A') {
                     value = Math.max(0L, add(value, op.amount));
                  } else if (op.kind == 'T' && value >= op.amount) {
                     value -= op.amount;
                  } else if (op.kind == 'S') {
                     value = op.amount;
                  }
               }
            }

            return value;
         }
      }
   }

   private void saveJournal(Map<String, TokenManager.Op> ops) {
      try {
         List<String> lines = new ArrayList<>();
         List<TokenManager.Op> sorted;
         synchronized (ops) {
            sorted = new ArrayList<>(ops.values());
         }

         sorted.sort((a, b) -> Long.compare(a.seq, b.seq));

         for (TokenManager.Op op : sorted) {
            lines.add(op.id + "|" + op.kind + "|" + op.uuid + "|" + op.amount + "|" + (op.ref == null ? "" : op.ref) + "|" + (op.name == null ? "" : op.name));
         }

         if (lines.isEmpty()) {
            Files.deleteIfExists(this.journal.toPath());
            return;
         }

         if (!this.journal.getParentFile().exists()) {
            this.journal.getParentFile().mkdirs();
         }

         File tmp = new File(this.journal.getParentFile(), this.journal.getName() + ".tmp");
         Files.write(tmp.toPath(), lines, StandardCharsets.UTF_8);
         Files.move(tmp.toPath(), this.journal.toPath(), StandardCopyOption.REPLACE_EXISTING);
      } catch (Exception var7) {
         this.plugin.getLogger().warning("Could not write data/pending-writes.txt: " + var7.getMessage());
      }
   }

   private void loadJournal() {
      if (this.journal.isFile()) {
         try {
            for (String line : Files.readAllLines(this.journal.toPath(), StandardCharsets.UTF_8)) {
               String[] f = line.split("\\|", 6);
               if (f.length >= 6 && !f[1].isEmpty()) {
                  try {
                     TokenManager.Op op = new TokenManager.Op(
                        f[0], f[1].charAt(0), UUID.fromString(f[2]), f[5].isEmpty() ? null : f[5], Long.parseLong(f[3]), f[4].isEmpty() ? null : f[4]
                     );
                     this.failed.put(op.id, op);
                     this.outstanding.put(op.id, op);
                  } catch (IllegalArgumentException var5) {
                  }
               }
            }

            if (!this.failed.isEmpty()) {
               this.plugin.getLogger().info(this.failed.size() + " balance change(s) of the last run were not saved yet: saving them now.");
            }
         } catch (Exception var6) {
            this.plugin.getLogger().warning("Could not read data/pending-writes.txt: " + var6.getMessage());
         }
      }
   }

   public void reloadSettings() {
      this.startBalance = Math.max(0L, this.plugin.getConfig().getLong("first-join-tokens", 0L));
      this.logTransactions = this.plugin.getConfig().getBoolean("logs.transactions", true);
      this.keepHistory = this.plugin.getConfig().getBoolean("history.enabled", true);
      String name = this.plugin.getConfig().getString("network.server-name", "");
      if (name == null || name.trim().isEmpty()) {
         name = "server-" + Bukkit.getPort();
      }

      this.server = name.trim();
      if (this.storage instanceof SqlStorage) {
         ((SqlStorage)this.storage).server(this.server);
      }
   }

   public String serverName() {
      return this.server;
   }

   /** Admin log: written off the main thread, like the history. */
   public void adminLog(Storage.AdminEntry e) {
      try {
         this.db.execute(() -> {
            try {
               this.storage.adminLog(e);
            } catch (Throwable t) {
               this.plugin.getLogger().warning("Could not save the admin log: " + t);
            }
         });
      } catch (java.util.concurrent.RejectedExecutionException ignored) {
      }
   }

   public java.util.concurrent.CompletableFuture<java.util.List<Storage.AdminEntry>> adminLog(int offset, int limit) {
      java.util.concurrent.CompletableFuture<java.util.List<Storage.AdminEntry>> f = new java.util.concurrent.CompletableFuture<>();
      try {
         this.db.execute(() -> {
            try {
               f.complete(this.storage.adminLog(offset, limit));
            } catch (Throwable t) {
               f.complete(new java.util.ArrayList<>());
            }
         });
      } catch (java.util.concurrent.RejectedExecutionException ex) {
         f.complete(new java.util.ArrayList<>());
      }
      return f;
   }

   public Storage storage() {
      return this.storage;
   }

   public void open() throws Exception {
      Future<?> f = this.db.submit(() -> {
         this.storage.open();
         this.accounts = this.storage.count();

         try {
            String secret = this.storage.meta("cheque-secret");
            if (secret == null || secret.length() < 32) {
               byte[] raw = new byte[24];
               new SecureRandom().nextBytes(raw);
               StringBuilder sb = new StringBuilder();

               for (byte b : raw) {
                  sb.append(String.format("%02x", b));
               }

               this.storage.metaIfAbsent("cheque-secret", sb.toString());
               secret = this.storage.meta("cheque-secret");
            }

            this.chequeSecret = secret;
         } catch (Throwable var10) {
            this.plugin.getLogger().warning("Could not read the cheque secret: new cheques are made without signature (" + var10.getMessage() + ").");
         }

         try {
            this.storage.pruneEarned(Periods.keep());
         } catch (Throwable var9) {
            this.plugin.getLogger().fine("Could not clean the period tops: " + var9.getMessage());
         }

         int days = this.plugin.getConfig().getInt("history.keep-days", 90);
         if (days > 0) {
            try {
               this.storage.pruneHistory(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days));
            } catch (Throwable var8) {
               this.plugin.getLogger().fine("Could not clean the history: " + var8.getMessage());
            }
         }

         return null;
      });

      try {
         f.get(30L, TimeUnit.SECONDS);
      } catch (ExecutionException var4) {
         Throwable c = var4.getCause();
         if (c instanceof Exception) {
            throw (Exception)c;
         }

         throw var4;
      }

      this.loadJournal();
      this.retryFailed();

      for (Player p : Bukkit.getOnlinePlayers()) {
         this.load(p);
      }

      this.refreshTop(true);
   }

   public void shutdown() {
      this.flushEarned();
      this.db.execute(() -> {
         try {
            this.storage.flush();
         } catch (Throwable var2x) {
            this.plugin.getLogger().log(Level.WARNING, "Could not save the balances", var2x);
         }

         this.storage.close();
      });
      this.db.shutdown();

      try {
         if (!this.db.awaitTermination(15L, TimeUnit.SECONDS)) {
            this.plugin.getLogger().warning("The storage took too long to close.");
         }
      } catch (InterruptedException var2) {
         Thread.currentThread().interrupt();
      }

      if (!this.outstanding.isEmpty()) {
         this.saveJournal(this.outstanding);
         this.plugin
            .getLogger()
            .warning(
               this.outstanding.size()
                  + " balance change(s) could not be saved before stopping: they are in data/pending-writes.txt and are saved at the next start."
            );
      }
   }

   public void load(Player p) {
      UUID id = p.getUniqueId();
      String name = p.getName();
      if (this.plugin.economy() != null) {
         this.plugin.economy().load(id);
      }

      int version;
      synchronized (this.lock) {
         this.bump(id);
         version = this.versions.get(id);
      }

      this.async(() -> {
         boolean created = this.storage.create(id, name, this.startBalance);
         Long value = this.storage.get(id);
         if (created) {
            this.accounts++;
         }

         long v = value == null ? 0L : value;
         if (created) {
            this.log("CREATE", id, name, this.startBalance, v, "first join");
         }

         String inbox = null;

         try {
            inbox = this.storage.meta("inbox-" + id);
            if (inbox != null) {
               this.storage.meta("inbox-" + id, null);
            }
         } catch (Throwable var10) {
         }

         String got = inbox;
         this.sync(id, () -> {
            Player online = Bukkit.getPlayer(id);
            if (online != null) {
               if (!this.apply(id, version, v)) {
                  this.reload(id, 3);
               }

               if (created && this.startBalance > 0L) {
                  this.plugin.onFirstJoin(online, this.startBalance);
               }

               if (got != null) {
                  this.plugin.onInbox(online, got);
               }
            }
         });
      });
   }

   private boolean apply(UUID id, int version, long value) {
      synchronized (this.lock) {
         Integer now = this.versions.get(id);
         if (now == null) {
            return true;
         } else if (now != version) {
            return false;
         } else {
            this.cache.put(id, this.adjust(id, value));
            return true;
         }
      }
   }

   private void reload(UUID id, int tries) {
      Integer v0 = this.versions.get(id);
      if (v0 != null) {
         int version = v0;
         this.async(() -> {
            Long value = this.storage.get(id);
            this.sync(id, () -> {
               if (!this.apply(id, version, value == null ? 0L : value) && tries > 0) {
                  this.reload(id, tries - 1);
               }
            });
         });
      }
   }

   private void reloadRemote(UUID id, int tries) {
      Integer v0 = this.versions.get(id);
      if (v0 != null) {
         int version = v0;
         this.async(
            () -> {
               Long value = this.storage.get(id);
               this.sync(
                  id,
                  () -> {
                     long now = this.adjust(id, value == null ? 0L : value);
                     Long before = this.cache.get(id);
                     if (!this.apply(id, version, value == null ? 0L : value)) {
                        if (tries > 0) {
                           this.reloadRemote(id, tries - 1);
                        }
                     } else if (before != null && before != now && this.plugin.getConfig().getBoolean("network.notify-changes", true)) {
                        Player p = Bukkit.getPlayer(id);
                        if (p != null) {
                           long diff = Math.abs(now - before);
                           String what = now > before ? "give" : "remove";
                           this.plugin
                              .lang()
                              .send(
                                 p,
                                 "received." + what,
                                 "{amount}",
                                 String.valueOf(diff),
                                 "{amount_commas}",
                                 Num.commas(diff),
                                 "{amount_formatted}",
                                 Num.shortFormat(diff)
                              );
                           if (now > before) {
                              Actions.sound(p, "sounds.receive");
                           }
                        }
                     }
                  }
               );
            }
         );
      }
   }

   public void unload(UUID id) {
      if (this.plugin.economy() != null) {
         this.plugin.economy().forget(id);
      }

      synchronized (this.lock) {
         Long last = this.cache.remove(id);
         this.versions.remove(id);
         if (last != null) {
            this.rememberOffline(id, last);
         }
      }
   }

   public boolean isLoaded(UUID id) {
      return this.cache.containsKey(id);
   }

   public long balance(UUID id) {
      Long demo = dev.tmdevelopment.flaretokens.feature.Showcase.demo(id);
      if (demo != null) {
         return demo;
      }
      Long v = this.cache.get(id);
      if (v != null) {
         return v;
      } else if (this.storage instanceof YamlStorage) {
         Long s = ((YamlStorage)this.storage).get(id);
         return s == null ? 0L : s;
      } else {
         return 0L;
      }
   }

   public long balanceForDisplay(UUID id) {
      Long demo = dev.tmdevelopment.flaretokens.feature.Showcase.demo(id);
      if (demo != null) {
         return demo;
      }
      Long v = this.cache.get(id);
      if (v != null) {
         return v;
      } else if (this.storage instanceof YamlStorage) {
         return this.balance(id);
      } else {
         long now = System.currentTimeMillis();
         long[] known = this.offline.get(id);
         if (known != null && now - known[1] < 60000L) {
            return known[0];
         } else {
            Long asked = this.offlineAsked.get(id);
            if (asked == null || now - asked >= 60000L) {
               if (this.offlineAsked.size() >= 5000) {
                  this.offlineAsked.clear();
               }

               this.offlineAsked.put(id, now);
               this.async(() -> {
                  Long value = this.storage.get(id);
                  if (!this.cache.containsKey(id)) {
                     this.rememberOffline(id, value == null ? 0L : value);
                  }
               });
            }

            if (known != null) {
               return known[0];
            } else {
               for (Storage.Account a : this.top) {
                  if (a.uuid.equals(id)) {
                     return a.tokens;
                  }
               }

               return 0L;
            }
         }
      }
   }

   private void rememberOffline(UUID id, long value) {
      if (this.offline.size() >= 5000) {
         this.offline.clear();
      }

      this.offline.put(id, new long[]{value, System.currentTimeMillis()});
   }

   private void offlineChanged(UUID id, long value) {
      if (value >= 0L) {
         this.offline.computeIfPresent(id, (k, old) -> new long[]{value, System.currentTimeMillis()});
      }
   }

   public long balanceNow(UUID id) {
      Long demo = dev.tmdevelopment.flaretokens.feature.Showcase.demo(id);
      if (demo != null) {
         return demo;
      }
      Long v = this.cache.get(id);
      if (v != null) {
         return v;
      } else if (this.storage instanceof YamlStorage) {
         return this.balance(id);
      } else {
         try {
            Long s = this.db.<Long>submit(() -> this.storage.get(id)).get(3L, TimeUnit.SECONDS);
            return s == null ? 0L : s;
         } catch (Exception var4) {
            return 0L;
         }
      }
   }

   public CompletableFuture<Long> fetch(UUID id) {
      Long demo = dev.tmdevelopment.flaretokens.feature.Showcase.demo(id);
      if (demo != null) {
         return CompletableFuture.completedFuture(demo);
      }
      Long v = this.cache.get(id);
      if (v != null) {
         return CompletableFuture.completedFuture(v);
      } else {
         CompletableFuture<Long> f = new CompletableFuture<>();
         this.async(() -> {
            Long value = this.storage.get(id);
            this.sync(() -> f.complete(value == null ? 0L : value));
         }, f);
         return f;
      }
   }

   static boolean earns(String cause) {
      if (cause == null) {
         return true;
      } else {
         String c = cause.toLowerCase(Locale.ROOT);
         return !c.startsWith("pay ")
            && !c.startsWith("cheque")
            && !c.startsWith("exchange")
            && !c.startsWith("refund")
            && !c.startsWith("undo")
            && !c.startsWith("import")
            && !c.startsWith("withdraw")
            && !c.startsWith("season reward");
      }
   }

   private void earned(UUID id, long amount, String cause) {
      if (amount > 0L && cause != null && cause.startsWith("command by ") && !this.plugin.getConfig().getBoolean("top.count-commands", true)) {
         return;
      }

      if (amount > 0L && earns(cause)) {
         this.earnedBuffer.merge(id, amount, TokenManager::add);
         if (cause == null || !cause.startsWith("quest ")) {
            FlareTokens.get().quests().event(id, "earn", null, amount);
         }
      }
   }

   public void flushEarned() {
      if (!this.earnedBuffer.isEmpty()) {
         Map<UUID, Long> batch = new HashMap<>();

         for (UUID id : new ArrayList<>(this.earnedBuffer.keySet())) {
            Long v = this.earnedBuffer.remove(id);
            if (v != null) {
               batch.put(id, v);
            }
         }

         String[] periods = Periods.now();
         String seasonKey = this.plugin.seasons() == null ? null : this.plugin.seasons().key();
         if (seasonKey != null) {
            periods = Arrays.copyOf(periods, periods.length + 1);
            periods[periods.length - 1] = seasonKey;
         }

         String[] keys = periods;

         try {
            this.db.execute(() -> {
               for (Entry<UUID, Long> e : batch.entrySet()) {
                  try {
                     this.storage.earned(e.getKey(), e.getValue(), keys);
                  } catch (Throwable var6x) {
                     this.earnedBuffer.merge(e.getKey(), e.getValue(), TokenManager::add);
                  }
               }
            });
         } catch (RejectedExecutionException var6) {
         }
      }
   }

   private void inbox(UUID id, long amount, String cause) {
      if (cause != null && (cause.startsWith("pay from") || cause.startsWith("vote"))) {
         try {
            long total = amount;
            long count = 1L;
            String old = this.storage.meta("inbox-" + id);
            if (old != null) {
               String[] f = old.split("\\|");
               total = add(amount, Long.parseLong(f[0]));
               if (f.length > 1) {
                  count += Long.parseLong(f[1]);
               }
            }

            this.storage.meta("inbox-" + id, total + "|" + count);
         } catch (Throwable var11) {
         }
      }
   }

   public List<Storage.Account> top(String kind) {
      if ("season".equalsIgnoreCase(kind)) {
         List<Storage.Account> s = this.topEarned.get("season");
         return s == null ? Collections.emptyList() : s;
      } else {
         String k = Periods.kind(kind);
         if (k == null) {
            return this.top;
         } else {
            List<Storage.Account> list = this.topEarned.get(k);
            return list == null ? Collections.emptyList() : list;
         }
      }
   }

   public CompletableFuture<Long> give(UUID id, String name, long amount, String cause) {
      // showcase: a visitor's tokens live in memory only; a visitor can't change anyone else's balance
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return CompletableFuture.completedFuture(dev.tmdevelopment.flaretokens.feature.Showcase.actorIs(id) ? dev.tmdevelopment.flaretokens.feature.Showcase.demoGive(id, amount) : -2L);
      }
      if (dev.tmdevelopment.flaretokens.feature.Showcase.blockOther(id)) {
         return CompletableFuture.completedFuture(-2L);
      }
      CompletableFuture<Long> f = new CompletableFuture<>();
      if (amount <= 0L) {
         f.complete(this.balance(id));
         return f;
      } else {
         synchronized (this.lock) {
            Long cached = this.cache.get(id);
            if (cached != null) {
               boolean earning = earns(cause);
               long amt = this.plugin.economy() == null ? amount : this.plugin.economy().allowed(id, amount, cached, cause, earning);
               if (amt <= 0L) {
                  // daily earn limit or maximum balance reached: nothing changes
                  f.complete(-3L);
                  return f;
               }

               long now = add(cached, amt);
               if (!this.event(id, cached, now, TokensChangeEvent.Type.GIVE, cause)) {
                  f.complete(-2L);
                  return f;
               }

               this.cache.put(id, now);
               this.bump(id);
               f.complete(now);
               this.write(new TokenManager.Op(newId(), 'A', id, name, amt, null), null);
               this.earned(id, amt, cause);
               if (this.plugin.economy() != null) {
                  this.plugin.economy().given(id, amt, cause, earning);
               }

               if (this.plugin.visuals() != null) {
                  // a milestone of visuals.yml passed: the toast
                  org.bukkit.entity.Player online = Bukkit.getPlayer(id);
                  if (online != null) {
                     this.plugin.visuals().toasts().balance(online, cached, now);
                  }
               }

               this.log("GIVE", id, name, amt, now, cause);
               return f;
            }

            this.bump(id);
         }

         this.async(() -> {
            boolean created = this.storage.create(id, name, this.startBalance);
            if (created) {
               this.accounts++;
            }

            long nowx = this.storage.add(id, name, amount, this.startBalance, newId());
            this.offlineChanged(id, nowx);
            if (!this.cache.containsKey(id) && Bukkit.getPlayer(id) == null) {
               this.inbox(id, amount, cause);
            }

            this.earned(id, amount, cause);
            this.log("GIVE", id, name, amount, nowx, cause);
            this.sync(() -> f.complete(nowx));
         }, f);
         return f;
      }
   }

   public CompletableFuture<Long> take(UUID id, String name, long amount, boolean onlyIfEnough, String cause) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return CompletableFuture.completedFuture(dev.tmdevelopment.flaretokens.feature.Showcase.actorIs(id) ? dev.tmdevelopment.flaretokens.feature.Showcase.demoTake(id, amount, onlyIfEnough) : -1L);
      }
      if (dev.tmdevelopment.flaretokens.feature.Showcase.blockOther(id)) {
         return CompletableFuture.completedFuture(onlyIfEnough ? -1L : -2L);
      }
      CompletableFuture<Long> f = new CompletableFuture<>();
      if (amount <= 0L) {
         f.complete(this.balance(id));
         return f;
      } else {
         synchronized (this.lock) {
            Long cached = this.cache.get(id);
            if (cached != null) {
               if (onlyIfEnough && cached < amount) {
                  f.complete(-1L);
                  return f;
               }

               long now = Math.max(0L, cached - amount);
               if (!this.event(id, cached, now, TokensChangeEvent.Type.TAKE, cause)) {
                  f.complete(onlyIfEnough ? -1L : -2L);
                  return f;
               }

               this.cache.put(id, now);
               this.bump(id);
               f.complete(now);
               long removed = cached - now;
               TokenManager.Op op = onlyIfEnough
                  ? new TokenManager.Op(newId(), 'T', id, name, removed, null)
                  : new TokenManager.Op(newId(), 'A', id, name, -removed, null);
               this.write(op, result -> {
                  if (result < 0L) {
                     this.plugin.getLogger().warning("The balance of " + name + " was lower in the database (changed by another server?), reloaded.");
                     this.sync(id, () -> this.reload(id, 3));
                  }
               });
               this.log("TAKE", id, name, amount, now, cause);
               return f;
            }

            this.bump(id);
         }

         this.async(() -> {
            long nowx;
            if (onlyIfEnough) {
               nowx = this.storage.take(id, amount, newId());
            } else {
               this.storage.create(id, name, this.startBalance);
               nowx = this.storage.add(id, name, -amount, this.startBalance, newId());
            }

            this.offlineChanged(id, nowx);
            if (nowx >= 0L) {
               this.log("TAKE", id, name, amount, nowx, cause);
            }

            long result = nowx;
            this.sync(() -> f.complete(result));
         }, f);
         return f;
      }
   }

   public CompletableFuture<Long> set(UUID id, String name, long value, String cause) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return CompletableFuture.completedFuture(dev.tmdevelopment.flaretokens.feature.Showcase.actorIs(id) ? dev.tmdevelopment.flaretokens.feature.Showcase.demoSet(id, value) : -2L);
      }
      if (dev.tmdevelopment.flaretokens.feature.Showcase.blockOther(id)) {
         return CompletableFuture.completedFuture(-2L);
      }
      CompletableFuture<Long> f = new CompletableFuture<>();
      long v = Math.max(0L, value);
      synchronized (this.lock) {
         Long cached = this.cache.get(id);
         if (cached != null) {
            if (!this.event(id, cached, v, TokensChangeEvent.Type.SET, cause)) {
               f.complete(-2L);
               return f;
            }

            this.cache.put(id, v);
            this.bump(id);
            f.complete(v);
            if (v > cached && this.plugin.visuals() != null) {
               org.bukkit.entity.Player online = Bukkit.getPlayer(id);
               if (online != null) {
                  this.plugin.visuals().toasts().balance(online, cached, v);
               }
            }

            this.write(new TokenManager.Op(newId(), 'S', id, name, v, null), null);
            this.log("SET", id, name, v, v, cause);
            return f;
         }

         this.bump(id);
      }

      this.async(() -> {
         if (this.storage.get(id) == null) {
            this.accounts++;
         }

         this.storage.set(id, name, v, newId());
         this.offlineChanged(id, v);
         this.log("SET", id, name, v, v, cause);
         this.sync(() -> f.complete(v));
      }, f);
      return f;
   }

   public boolean spend(Player p, long amount, String cause) {
      // showcase: visitors can't spend tokens on anything real (bounties, lottery, cheques, exchange...)
      if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(p)) {
         return false;
      }
      if (amount <= 0L) {
         return true;
      } else {
         synchronized (this.lock) {
            Long cached = this.cache.get(p.getUniqueId());
            if (cached != null && cached >= amount) {
               CompletableFuture<Long> r = this.take(p.getUniqueId(), p.getName(), amount, true, cause);
               Long after = r.getNow(-1L);
               return after != null && after >= 0L;
            } else {
               return false;
            }
         }
      }
   }

   public void spend(Player p, long amount, String cause, Consumer<Boolean> then) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(p)) {
         then.accept(false);
         return;
      }
      if (amount > 0L && this.storage.shared()) {
         UUID id = p.getUniqueId();
         String name = p.getName();
         long after;
         synchronized (this.lock) {
            Long cached = this.cache.get(id);
            if (cached == null || cached < amount) {
               then.accept(false);
               return;
            }

            after = cached - amount;
            if (!this.event(id, cached, after, TokensChangeEvent.Type.TAKE, cause)) {
               then.accept(false);
               return;
            }

            this.cache.put(id, after);
            this.bump(id);
         }

         String opId = newId();

         try {
            this.db.execute(() -> {
               long result;
               try {
                  if (this.hasFailed(id)) {
                     throw new IllegalStateException("older changes of this player are still waiting");
                  }

                  result = this.storage.take(id, amount, opId);
               } catch (Throwable var15x) {
                  this.fail(new TokenManager.Op(newId(), 'R', id, name, amount, opId), var15x);
                  this.sync(id, () -> {
                     this.giveBack(id, amount);
                     then.accept(false);
                  });
                  return;
               }

               if (result < 0L) {
                  this.sync(id, () -> {
                     this.reload(id, 3);
                     then.accept(false);
                  });
               } else {
                  this.log("TAKE", id, name, amount, after, cause);
                  if (!this.plugin.isEnabled()) {
                     try {
                        this.storage.add(id, name, amount, this.startBalance, newId());
                     } catch (Throwable var14) {
                        this.fail(new TokenManager.Op(newId(), 'A', id, name, amount, null), var14);
                     }
                  } else {
                     this.sync(id, () -> {
                        if (Bukkit.getPlayer(id) != p) {
                           this.give(id, name, amount, "refund: " + cause);
                           then.accept(false);
                        } else {
                           then.accept(true);
                        }
                     });
                  }
               }
            });
         } catch (RejectedExecutionException var13) {
            this.giveBack(id, amount);
            then.accept(false);
         }
      } else {
         then.accept(this.spend(p, amount, cause));
      }
   }

   private void giveBack(UUID id, long amount) {
      synchronized (this.lock) {
         Long cached = this.cache.get(id);
         if (cached != null) {
            this.cache.put(id, add(cached, amount));
            this.bump(id);
         }
      }
   }

   public CompletableFuture<Boolean> claim(UUID player, String id) {
      CompletableFuture<Boolean> f = new CompletableFuture<>();
      this.async(() -> {
         boolean first = this.storage.claim(id);
         this.sync(player, () -> f.complete(first));
      }, t -> this.sync(player, () -> f.completeExceptionally(t)));
      return f;
   }

   private boolean event(UUID id, long before, long after, TokensChangeEvent.Type type, String cause) {
      if (!Bukkit.isPrimaryThread()) {
         return true;
      } else {
         TokensChangeEvent e = new TokensChangeEvent(id, before, after, type, cause);

         try {
            Bukkit.getPluginManager().callEvent(e);
         } catch (Throwable var10) {
            this.plugin.getLogger().log(Level.WARNING, "A TokensChangeEvent listener failed", var10);
         }

         return !e.isCancelled();
      }
   }

   private static long add(long a, long b) {
      return YamlStorage.safeAdd(a, b);
   }

   private void bump(UUID id) {
      if (this.versions.containsKey(id) || Bukkit.getPlayer(id) != null) {
         this.versions.merge(id, 1, Integer::sum);
      }
   }

   public CompletableFuture<Storage.Account> find(String name) {
      CompletableFuture<Storage.Account> f = new CompletableFuture<>();
      UUID asId = uuidOf(name);
      if (asId != null) {
         Player p = Bukkit.getPlayer(asId);
         if (p != null) {
            f.complete(new Storage.Account(asId, p.getName(), this.balance(asId)));
            return f;
         } else {
            OfflinePlayer op = Bukkit.getOfflinePlayer(asId);
            String fallback = op.getName() != null ? op.getName() : asId.toString().substring(0, 8);
            this.async(() -> {
               Storage.Account knownx = this.storage.account(asId);
               String n = knownx != null && knownx.name != null && !knownx.name.isEmpty() ? knownx.name : fallback;
               Storage.Account a = new Storage.Account(asId, n, knownx == null ? 0L : knownx.tokens);
               this.sync(() -> f.complete(a));
            }, f);
            return f;
         }
      } else {
         Player online = Bukkit.getPlayerExact(name);
         if (online != null) {
            f.complete(new Storage.Account(online.getUniqueId(), online.getName(), this.balance(online.getUniqueId())));
            return f;
         } else {
            OfflinePlayer known = Compat.knownPlayer(name);
            if (known != null) {
               f.complete(new Storage.Account(known.getUniqueId(), known.getName() == null ? name : known.getName(), this.balance(known.getUniqueId())));
               return f;
            } else {
               this.async(() -> {
                  Storage.Account a = this.storage.byName(name);
                  this.sync(() -> f.complete(a));
               }, f);
               return f;
            }
         }
      }
   }

   public List<Storage.Account> top() {
      return this.top;
   }

   public static UUID uuidOf(String s) {
      if (s == null) {
         return null;
      } else {
         String t = s.trim();
         if (t.length() == 32 && t.matches("[0-9a-fA-F]{32}")) {
            t = t.substring(0, 8) + "-" + t.substring(8, 12) + "-" + t.substring(12, 16) + "-" + t.substring(16, 20) + "-" + t.substring(20);
         }

         if (t.length() != 36) {
            return null;
         } else {
            try {
               return UUID.fromString(t);
            } catch (IllegalArgumentException var3) {
               return null;
            }
         }
      }
   }

   public CompletableFuture<List<Storage.Tx>> history(UUID id, int offset, int limit) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return CompletableFuture.completedFuture(new java.util.ArrayList<>());
      }
      CompletableFuture<List<Storage.Tx>> f = new CompletableFuture<>();
      this.async(() -> {
         List<Storage.Tx> list = this.storage.history(id, offset, limit);
         this.sync(() -> f.complete(list));
      }, f);
      return f;
   }

   public CompletableFuture<Long> historyCount(UUID id) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.in(id)) {
         return CompletableFuture.completedFuture(0L);
      }
      CompletableFuture<Long> f = new CompletableFuture<>();
      this.async(() -> {
         long n = this.storage.historyCount(id);
         this.sync(() -> f.complete(n));
      }, f);
      return f;
   }

   public CompletableFuture<Integer> bought(String who, String key, String period) {
      CompletableFuture<Integer> f = new CompletableFuture<>();
      this.async(() -> {
         int n = this.storage.bought(who, key, period);
         this.sync(() -> f.complete(n));
      }, f);
      return f;
   }

   public CompletableFuture<Boolean> reserve(String who, String key, String period, int max) {
      CompletableFuture<Boolean> f = new CompletableFuture<>();
      this.async(() -> {
         boolean ok = this.storage.reserve(who, key, period, max);
         this.sync(() -> f.complete(ok));
      }, f);
      return f;
   }

   public CompletableFuture<Integer> resetBought(String who) {
      CompletableFuture<Integer> f = new CompletableFuture<>();
      this.async(() -> {
         int n = this.storage.resetBought(who);
         this.sync(() -> f.complete(n));
      }, f);
      return f;
   }

   public void release(String who, String key, String period) {
      this.async(() -> this.storage.release(who, key, period));
   }

   public CompletableFuture<String> meta(String key) {
      CompletableFuture<String> f = new CompletableFuture<>();
      this.async(() -> {
         String v = this.storage.meta(key);
         this.sync(() -> f.complete(v));
      }, f);
      return f;
   }

   public void meta(String key, String value) {
      this.async(() -> this.storage.meta(key, value));
   }

   /** Every meta value whose key starts with the prefix (MySQL network); the result comes on the main thread. */
   public CompletableFuture<Map<String, String>> metaPrefix(String prefix) {
      CompletableFuture<Map<String, String>> f = new CompletableFuture<>();
      this.async(() -> {
         Map<String, String> v = this.storage.metaPrefix(prefix);
         this.sync(() -> f.complete(v));
      }, f);
      return f;
   }

   /** One database for several servers (MySQL network). */
   public boolean shared() {
      return this.storage.shared();
   }

   public void pollChanges() {
      if (this.storage.shared()) {
         this.async(() -> {
            List<UUID> ids = this.storage.changes(this.server);
            if (!ids.isEmpty()) {
               Map<UUID, Long> offlineValues = new HashMap<>();

               for (UUID id : ids) {
                  if (this.offline.containsKey(id) && !this.cache.containsKey(id)) {
                     Long v = this.storage.get(id);
                     offlineValues.put(id, v == null ? 0L : v);
                  }
               }

               for (Entry<UUID, Long> e : offlineValues.entrySet()) {
                  this.rememberOffline(e.getKey(), e.getValue());
               }

               this.sync(() -> {
                  for (UUID idx : ids) {
                     if (this.cache.containsKey(idx)) {
                        this.reloadRemote(idx, 3);
                     }
                  }
               });
            }
         });
      }
   }

   public int accounts() {
      return Math.max(this.accounts, this.cache.size());
   }

   public void refreshTop() {
      this.refreshTop(false);
   }

   public void refreshTop(boolean force) {
      this.refreshTop(force, null);
   }

   public void refreshTop(boolean force, Runnable then) {
      boolean fresh = !force && System.currentTimeMillis() - this.topTime < 5000L;
      if (then != null) {
         if (fresh && !this.topPending.get()) {
            then.run();
            return;
         }

         synchronized (this.topWaiters) {
            this.topWaiters.add(then);
         }
      }

      if (!fresh) {
         if (this.topPending.compareAndSet(false, true)) {
            this.topTime = System.currentTimeMillis();
            // floating leaderboards and podiums can show more places than the ranking menu
            int size = Math.max(Math.max(10, this.plugin.getConfig().getInt("top.size", 10)),
               this.plugin.visuals() == null ? 0 : this.plugin.visuals().placesNeeded());
            this.async(
               () -> {
                  try {
                     try {
                        this.storage.flush();
                     } catch (Throwable var20) {
                     }

                     List<Storage.Account> list = new ArrayList<>(this.storage.top(size));
                     if (this.plugin.getConfig().getBoolean("top.hide-zero", true)) {
                        // nobody with 0 tokens in the rankings
                        list.removeIf(a -> a.tokens <= 0L);
                     }

                     this.accounts = this.storage.count();
                     this.top = Collections.unmodifiableList(new ArrayList<>(list));

                     // the rankings of earnings: the ones of the menus and every one a board or podium shows
                     java.util.Set<String> kinds = new java.util.LinkedHashSet<>(Arrays.asList(Periods.KINDS));
                     if (this.plugin.visuals() != null) {
                        kinds.addAll(this.plugin.visuals().rankingsNeeded());
                     }

                     for (String kind : kinds) {
                        if (Periods.key(kind) == null) {
                           continue;
                        }

                        this.topEarned.put(kind, Collections.unmodifiableList(new ArrayList<>(this.storage.topEarned(Periods.key(kind), size))));
                     }

                     String season = this.plugin.seasons() == null ? null : this.plugin.seasons().key();
                     this.topEarned
                        .put(
                           "season",
                           season == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(this.storage.topEarned(season, size)))
                        );
                  } catch (Throwable var21) {
                     this.storageError(var21);
                  } finally {
                     this.topPending.set(false);
                     List<Runnable> run;
                     synchronized (this.topWaiters) {
                        run = new ArrayList<>(this.topWaiters);
                        this.topWaiters.clear();
                     }

                     for (Runnable r : run) {
                        this.sync(r);
                     }
                  }
               }
            );
         }
      }
   }

   public void refreshOnline() {
      if (!this.cache.isEmpty()) {
         Map<UUID, Integer> snapshot = new HashMap<>(this.versions);
         List<UUID> ids = new ArrayList<>(this.cache.keySet());
         this.async(() -> {
            Map<UUID, Long> fresh = new HashMap<>();

            for (UUID id : ids) {
               Long v = this.storage.get(id);
               if (v != null) {
                  fresh.put(id, v);
               }
            }

            this.sync(() -> {
               for (Entry<UUID, Long> e : fresh.entrySet()) {
                  Integer ver = snapshot.get(e.getKey());
                  if (ver != null && this.cache.containsKey(e.getKey())) {
                     this.apply(e.getKey(), ver, e.getValue());
                  }
               }
            });
         });
      }
   }

   public void flushAsync() {
      this.async(this.storage::flush);
   }

   public void importAll(Map<UUID, String> names, Map<UUID, Long> values, Consumer<String> done) {
      Set<UUID> later = Collections.newSetFromMap(new ConcurrentHashMap<>());
      this.async(() -> {
         int n = 0;

         for (Entry<UUID, Long> e : values.entrySet()) {
            UUID id = e.getKey();
            if (this.cache.containsKey(id)) {
               later.add(id);
            } else {
               long v = Math.max(0L, e.getValue());
               if (this.storage.get(id) == null) {
                  this.accounts++;
               }

               this.storage.set(id, names.get(id), v);
               this.offlineChanged(id, v);
               n++;
            }
         }

         this.storage.flush();
         int written = n;
         this.sync(() -> {
            int online = 0;

            for (Entry<UUID, Long> ex : values.entrySet()) {
               UUID idx = ex.getKey();
               if (this.cache.containsKey(idx) || later.contains(idx)) {
                  this.set(idx, names.get(idx), ex.getValue(), "import");
                  online++;
               }
            }

            this.refreshTop();
            done.accept(String.valueOf(written + online));
         });
      }, error -> this.sync(() -> done.accept("error: " + error.getMessage())));
   }

   public void migrate(Storage target, Consumer<String> done) {
      this.async(() -> {
         this.storage.flush();
         List<Storage.Account> all = this.storage.all();
         target.open();
         int n = 0;

         for (Storage.Account a : all) {
            target.set(a.uuid, a.name, a.tokens);
            n++;
         }

         if (this.chequeSecret != null) {
            target.meta("cheque-secret", this.chequeSecret);
         }

         for (String id : this.storage.claims("chq-")) {
            target.claim(id);
         }

         // everything else: daily streaks and claims, history, earnings of the rankings, shop limits and stock
         for (String part : new String[]{"meta", "ops", "earned", "purchases", "history"}) {
            try {
               target.insertRows(part, this.storage.rows(part));
            } catch (Exception e) {
               this.plugin.getLogger().warning("Migration: could not copy the " + part + " (" + e.getMessage() + "), the balances are copied anyway.");
            }
         }

         target.flush();
         target.close();
         int total = n;
         this.sync(() -> done.accept(String.valueOf(total)));
      }, error -> this.sync(() -> done.accept("error: " + error.getMessage())));
   }

   private void async(TokenManager.Work work) {
      this.async(work, (Consumer<Throwable>)null);
   }

   private void async(TokenManager.Work work, CompletableFuture<?> future) {
      this.async(work, t -> this.sync(() -> future.completeExceptionally(t)));
   }

   private void async(TokenManager.Work work, Consumer<Throwable> onError) {
      try {
         this.db.execute(() -> {
            try {
               work.run();
            } catch (Throwable var4x) {
               this.storageError(var4x);
               if (onError != null) {
                  onError.accept(var4x);
               }
            }
         });
      } catch (RejectedExecutionException var4) {
      }
   }

   private void storageError(Throwable t) {
      long now = System.currentTimeMillis();
      this.errors++;
      if (now - this.lastError >= 60000L) {
         this.lastError = now;
         String more = this.errors > 1 ? " (" + this.errors + " errors since the last message)" : "";
         this.errors = 0;
         if (t instanceof SQLException) {
            String msg = String.valueOf(t.getMessage());
            int cut = msg.indexOf(10);
            this.plugin
               .getLogger()
               .warning(
                  "Storage error ("
                     + this.storage.type()
                     + "): "
                     + (cut > 0 ? msg.substring(0, cut) : msg)
                     + more
                     + ". Online players keep playing from memory; their changes are saved when the database answers again."
               );
         } else {
            this.plugin.getLogger().log(Level.WARNING, "Storage error (" + this.storage.type() + "): " + t.getMessage() + more, t);
         }
      }
   }

   private void sync(Runnable r) {
      if (this.plugin.isEnabled()) {
         Sched.global(r);
      }
   }

   private void sync(UUID id, Runnable r) {
      if (this.plugin.isEnabled()) {
         Player p = id == null ? null : Bukkit.getPlayer(id);
         if (p == null) {
            Sched.global(r);
         } else {
            Sched.run(p, r);
         }
      }
   }

   private void log(String action, UUID id, String name, long amount, long after, String cause) {
      long time = System.currentTimeMillis();
      boolean file = this.logTransactions;
      boolean keep = this.keepHistory;
      if (file || keep) {
         try {
            this.db
               .execute(
                  () -> {
                     if (keep) {
                        try {
                           this.storage.history(new Storage.Tx(time, id, name, action, amount, after, cause, this.server));
                        } catch (Throwable var20) {
                           this.plugin.getLogger().fine("Could not save the history: " + var20.getMessage());
                        }
                     }

                     if (file) {
                        try {
                           String line = "["
                              + this.dateFormat.format(new Date(time))
                              + "] "
                              + action
                              + " "
                              + (name == null ? "?" : name)
                              + " "
                              + amount
                              + " -> "
                              + after
                              + (cause == null ? "" : " (" + cause + ")")
                              + "\n";
                           if (!this.logFile.getParentFile().exists()) {
                              this.logFile.getParentFile().mkdirs();
                           }

                           Writer w = new OutputStreamWriter(new FileOutputStream(this.logFile, true), StandardCharsets.UTF_8);

                           try {
                              w.write(line);
                           } catch (Throwable var18) {
                              try {
                                 w.close();
                              } catch (Throwable var17) {
                                 var18.addSuppressed(var17);
                              }

                              throw var18;
                           }

                           w.close();
                        } catch (Throwable var19) {
                        }
                     }
                  }
               );
         } catch (RejectedExecutionException var14) {
         }
      }
   }

   private static final class Op {
      final String id;
      final char kind;
      final UUID uuid;
      final String name;
      final long amount;
      final String ref;
      final long seq = TokenManager.SEQ.incrementAndGet();

      Op(String id, char kind, UUID uuid, String name, long amount, String ref) {
         this.id = id;
         this.kind = kind;
         this.uuid = uuid;
         this.name = name;
         this.amount = amount;
         this.ref = ref;
      }
   }

   private interface Work {
      void run() throws Exception;
   }
}
