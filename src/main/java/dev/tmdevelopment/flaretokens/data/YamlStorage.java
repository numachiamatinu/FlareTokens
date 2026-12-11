package dev.tmdevelopment.flaretokens.data;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

public final class YamlStorage implements Storage {
   private final File file;
   private final Map<UUID, long[]> balances = new ConcurrentHashMap<>();
   private final Map<UUID, String> names = new ConcurrentHashMap<>();
   private YamlConfiguration yaml;
   private volatile boolean dirty;
   private final File stateFile;
   private final Map<UUID, List<Storage.Tx>> history = new ConcurrentHashMap<>();
   private final Map<String, Integer> purchases = new ConcurrentHashMap<>();
   private final Map<String, String> meta = new ConcurrentHashMap<>();
   private volatile boolean stateDirty;
   private static final int HISTORY_PER_PLAYER = 200;

   public YamlStorage(File file) {
      this.file = file;
      this.stateFile = new File(file.getParentFile(), "state.yml");
   }

   @Override
   public String type() {
      return "yaml";
   }

   @Override
   public void open() throws Exception {
      if (!this.file.getParentFile().exists() && !this.file.getParentFile().mkdirs()) {
         throw new IllegalStateException("can't create " + this.file.getParent());
      } else {
         this.yaml = YamlConfiguration.loadConfiguration(this.file);
         this.loadState();
         ConfigurationSection acc = this.yaml.getConfigurationSection("account");
         if (acc != null) {
            for (String key : acc.getKeys(false)) {
               UUID id;
               try {
                  id = UUID.fromString(key);
               } catch (IllegalArgumentException var6) {
                  continue;
               }

               this.balances.put(id, new long[]{acc.getLong(key + ".tokens")});
               String n = acc.getString(key + ".name");
               if (n != null) {
                  this.names.put(id, n);
               }
            }
         }
      }
   }

   @Override
   public void close() {
      try {
         this.flush();
      } catch (Exception var2) {
      }
   }

   private void loadState() {
      if (this.stateFile.exists()) {
         YamlConfiguration st = YamlConfiguration.loadConfiguration(this.stateFile);
         ConfigurationSection p = st.getConfigurationSection("purchases");
         if (p != null) {
            for (String k : p.getKeys(false)) {
               this.purchases.put(unescape(k), p.getInt(k));
            }
         }

         ConfigurationSection m = st.getConfigurationSection("meta");
         if (m != null) {
            for (String k : m.getKeys(false)) {
               this.meta.put(k, m.getString(k));
            }
         }

         ConfigurationSection h = st.getConfigurationSection("history");
         if (h != null) {
            for (String key : h.getKeys(false)) {
               UUID id;
               try {
                  id = UUID.fromString(key);
               } catch (IllegalArgumentException var14) {
                  continue;
               }

               List<Storage.Tx> list = new ArrayList<>();

               for (String line : h.getStringList(key)) {
                  String[] f = line.split("\\|", 7);
                  if (f.length >= 7) {
                     try {
                        list.add(new Storage.Tx(Long.parseLong(f[0]), id, f[5], f[1], Long.parseLong(f[2]), Long.parseLong(f[3]), f[6], f[4]));
                     } catch (NumberFormatException var13) {
                     }
                  }
               }

               this.history.put(id, list);
            }
         }
      }
   }

   private static String escape(String k) {
      return k.replace('.', '~');
   }

   private static String unescape(String k) {
      return k.replace('~', '.');
   }

   private synchronized void flushState() throws Exception {
      if (this.stateDirty) {
         this.stateDirty = false;
         YamlConfiguration out = new YamlConfiguration();

         for (Entry<String, Integer> e : this.purchases.entrySet()) {
            out.set("purchases." + escape(e.getKey()), e.getValue());
         }

         for (Entry<String, String> e : this.meta.entrySet()) {
            out.set("meta." + e.getKey(), e.getValue());
         }

         for (Entry<UUID, List<Storage.Tx>> e : this.history.entrySet()) {
            List<String> lines = new ArrayList<>();

            for (Storage.Tx t : e.getValue()) {
               lines.add(
                  t.time
                     + "|"
                     + t.action
                     + "|"
                     + t.amount
                     + "|"
                     + t.balance
                     + "|"
                     + clean(t.server)
                     + "|"
                     + clean(t.name)
                     + "|"
                     + (t.cause == null ? "" : t.cause)
               );
            }

            out.set("history." + e.getKey(), lines);
         }

         File tmp = new File(this.stateFile.getParentFile(), this.stateFile.getName() + ".tmp");
         out.save(tmp);
         Files.move(tmp.toPath(), this.stateFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private final List<Storage.AdminEntry> admin = new ArrayList<>();
   private boolean adminLoaded;

   private File adminFile() {
      return new File(this.file.getParentFile(), "admin-log.txt");
   }

   private static String tsv(String s) {
      return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ');
   }

   private void loadAdmin() {
      if (this.adminLoaded) {
         return;
      }
      this.adminLoaded = true;
      File f = this.adminFile();
      if (!f.isFile()) {
         return;
      }
      try {
         List<String> lines = java.nio.file.Files.readAllLines(f.toPath(), java.nio.charset.StandardCharsets.UTF_8);
         for (int i = Math.max(0, lines.size() - 2000); i < lines.size(); i++) {
            String[] r = lines.get(i).split("\t", -1);
            if (r.length >= 7) {
               try {
                  this.admin.add(0, new Storage.AdminEntry(Long.parseLong(r[0]), r[1], r[2], r[3], Long.parseLong(r[4]), r[5], r[6]));
               } catch (NumberFormatException ignored) {
               }
            }
         }
      } catch (java.io.IOException ignored) {
      }
   }

   @Override
   public synchronized void adminLog(Storage.AdminEntry e) {
      this.loadAdmin();
      this.admin.add(0, e);
      while (this.admin.size() > 2000) {
         this.admin.remove(this.admin.size() - 1);
      }
      String line = e.time + "\t" + tsv(e.admin) + "\t" + tsv(e.action) + "\t" + tsv(e.target) + "\t" + e.amount + "\t" + tsv(e.detail) + "\t" + tsv(e.server) + "\n";
      try {
         java.nio.file.Files.write(this.adminFile().toPath(), line.getBytes(java.nio.charset.StandardCharsets.UTF_8),
            java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
      } catch (java.io.IOException ignored) {
      }
   }

   @Override
   public synchronized List<Storage.AdminEntry> adminLog(int offset, int limit) {
      this.loadAdmin();
      int from = Math.min(this.admin.size(), Math.max(0, offset));
      return new ArrayList<>(this.admin.subList(from, Math.min(this.admin.size(), from + limit)));
   }

   private static String clean(String s) {
      return s == null ? "" : s.replace("|", "/");
   }

   @Override
   public void history(Storage.Tx tx) {
      List<Storage.Tx> list = this.history.computeIfAbsent(tx.uuid, k -> new ArrayList<>());
      synchronized (list) {
         list.add(0, tx);

         while (list.size() > 200) {
            list.remove(list.size() - 1);
         }
      }

      this.stateDirty = true;
   }

   @Override
   public List<Storage.Tx> history(UUID uuid, int offset, int limit) {
      List<Storage.Tx> list = this.history.get(uuid);
      if (list == null) {
         return new ArrayList<>();
      } else {
         synchronized (list) {
            int from = Math.min(list.size(), Math.max(0, offset));
            int to = Math.min(list.size(), from + limit);
            return new ArrayList<>(list.subList(from, to));
         }
      }
   }

   @Override
   public long historyCount(UUID uuid) {
      List<Storage.Tx> list = this.history.get(uuid);
      if (list == null) {
         return 0L;
      } else {
         synchronized (list) {
            return list.size();
         }
      }
   }

   @Override
   public void pruneHistory(long before) {
      for (List<Storage.Tx> list : this.history.values()) {
         synchronized (list) {
            if (list.removeIf(t -> t.time < before)) {
               this.stateDirty = true;
            }
         }
      }
   }

   @Override
   public synchronized List<String[]> rows(String part) {
      List<String[]> out = new ArrayList<>();
      switch (part) {
         case "meta":
            for (Entry<String, String> e : this.meta.entrySet()) {
               if (e.getKey().startsWith("op-")) {
                  continue;
               }
               out.add(new String[]{e.getKey(), e.getValue()});
            }
            break;
         case "ops":
            for (Entry<String, String> e : this.meta.entrySet()) {
               if (e.getKey().startsWith("op-")) {
                  out.add(new String[]{e.getKey().substring(3), e.getValue()});
               }
            }
            break;
         case "purchases":
            for (Entry<String, Integer> e : this.purchases.entrySet()) {
               String[] k = e.getKey().split("\\|", 3);
               if (k.length == 3) {
                  out.add(new String[]{k[0], k[1], k[2], String.valueOf(e.getValue())});
               }
            }
            break;
         case "history":
            for (List<Storage.Tx> list : this.history.values()) {
               for (Storage.Tx t : list) {
                  out.add(new String[]{String.valueOf(t.time), String.valueOf(t.uuid), t.name, t.action, String.valueOf(t.amount), String.valueOf(t.balance), t.cause, t.server});
               }
            }
            break;
         default:
            break;
      }
      return out;
   }

   @Override
   public synchronized int insertRows(String part, List<String[]> rows) {
      int n = 0;
      for (String[] r : rows) {
         try {
            switch (part) {
               case "meta":
                  if (!this.meta.containsKey(r[0])) {
                     this.meta.put(r[0], r[1]);
                     n++;
                  }
                  break;
               case "ops":
                  if (!this.meta.containsKey("op-" + r[0])) {
                     this.meta.put("op-" + r[0], r[1] == null ? "0" : r[1]);
                     n++;
                  }
                  break;
               case "purchases":
                  this.purchases.putIfAbsent(pkey(r[0], r[1], r[2]), Integer.parseInt(r[3]));
                  n++;
                  break;
               case "history":
                  this.history.computeIfAbsent(UUID.fromString(r[1]), k -> new ArrayList<>())
                     .add(new Storage.Tx(Long.parseLong(r[0]), UUID.fromString(r[1]), r[2], r[3], Long.parseLong(r[4]), Long.parseLong(r[5]), r[6], r[7]));
                  n++;
                  break;
               default:
                  break;
            }
         } catch (RuntimeException ignored) {
            // a damaged row is left out
         }
      }
      this.stateDirty = true;
      return n;
   }

   private static String pkey(String who, String key, String period) {
      return who + "|" + key + "|" + period;
   }

   @Override
   public int bought(String who, String key, String period) {
      Integer n = this.purchases.get(pkey(who, key, period));
      return n == null ? 0 : n;
   }

   @Override
   public synchronized boolean reserve(String who, String key, String period, int max) {
      String k = pkey(who, key, period);
      int n = this.purchases.getOrDefault(k, 0);
      if (n >= max) {
         return false;
      } else {
         this.purchases.put(k, n + 1);
         this.stateDirty = true;
         return true;
      }
   }

   @Override
   public synchronized int resetBought(String who) {
      int n = 0;
      java.util.Iterator<String> it = this.purchases.keySet().iterator();
      while (it.hasNext()) {
         if (it.next().startsWith(who + "|")) {
            it.remove();
            n++;
         }
      }

      if (n > 0) {
         this.stateDirty = true;
      }

      return n;
   }

   @Override
   public synchronized void release(String who, String key, String period) {
      String k = pkey(who, key, period);
      int n = this.purchases.getOrDefault(k, 0);
      if (n > 0) {
         this.purchases.put(k, n - 1);
      }

      this.stateDirty = true;
   }

   @Override
   public synchronized boolean claim(String id) {
      String k = "op-" + id;
      if (this.meta.containsKey(k)) {
         return false;
      } else {
         this.meta(k, String.valueOf(System.currentTimeMillis()));
         return true;
      }
   }

   @Override
   public List<String> claims(String prefix) {
      List<String> out = new ArrayList<>();

      for (String k : new ArrayList<>(this.meta.keySet())) {
         if (k.startsWith("op-" + prefix)) {
            out.add(k.substring(3));
         }
      }

      return out;
   }

   @Override
   public boolean applied(String id) {
      return this.meta.containsKey("op-" + id);
   }

   private static String ekey(UUID uuid, String period) {
      return "earned-" + period + "-" + uuid;
   }

   @Override
   public synchronized void earned(UUID uuid, long amount, String... periods) {
      if (amount > 0L) {
         for (String period : periods) {
            String k = ekey(uuid, period);
            long old = 0L;

            try {
               old = Long.parseLong(this.meta.getOrDefault(k, "0"));
            } catch (NumberFormatException var13) {
            }

            this.meta(k, String.valueOf(safeAdd(old, amount)));
         }
      }
   }

   @Override
   public List<Storage.Account> topEarned(String period, int limit) {
      String prefix = "earned-" + period + "-";
      List<Storage.Account> out = new ArrayList<>();

      for (Entry<String, String> e : this.meta.entrySet()) {
         if (e.getKey().startsWith(prefix)) {
            try {
               UUID id = UUID.fromString(e.getKey().substring(prefix.length()));
               out.add(new Storage.Account(id, this.names.get(id), Long.parseLong(e.getValue())));
            } catch (Exception var8) {
            }
         }
      }

      out.sort((a, b) -> Long.compare(b.tokens, a.tokens));
      return (List<Storage.Account>)(out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out);
   }

   @Override
   public synchronized void pruneEarned(Set<String> keep) {
      long old = System.currentTimeMillis() - 259200000L;

      for (String k : new ArrayList<>(this.meta.keySet())) {
         if (k.startsWith("earned-")) {
            String period = k.length() > 44 ? k.substring(7, k.length() - 37) : "";
            if (!keep.contains(period) && !period.startsWith("s")) {
               this.meta(k, null);
            }
         } else if (k.startsWith("op-") && !k.startsWith("op-chq-")) {
            try {
               if (Long.parseLong(this.meta.get(k)) < old) {
                  this.meta(k, null);
               }
            } catch (NumberFormatException var7) {
               this.meta(k, null);
            }
         }
      }
   }

   @Override
   public String meta(String key) {
      return this.meta.get(key);
   }

   @Override
   public void meta(String key, String value) {
      if (value == null) {
         this.meta.remove(key);
      } else {
         this.meta.put(key, value);
      }

      this.stateDirty = true;
   }

   @Override
   public synchronized void flush() throws Exception {
      this.flushState();
      if (this.dirty && this.yaml != null) {
         this.dirty = false;
         YamlConfiguration out = new YamlConfiguration();

         for (String k : this.yaml.getKeys(false)) {
            if (!k.equals("account") && !k.equals("players") && !k.equals("mobcoins")) {
               out.set(k, this.yaml.get(k));
            }
         }

         for (Entry<UUID, long[]> e : this.balances.entrySet()) {
            String base = "account." + e.getKey();
            out.set(base + ".tokens", e.getValue()[0]);
            String n = this.names.get(e.getKey());
            if (n != null) {
               out.set(base + ".name", n);
            }
         }

         File tmp = new File(this.file.getParentFile(), this.file.getName() + ".tmp");
         out.save(tmp);
         Files.move(tmp.toPath(), this.file.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
   }

   @Override
   public Long get(UUID uuid) {
      long[] v = this.balances.get(uuid);
      return v == null ? null : v[0];
   }

   @Override
   public synchronized boolean create(UUID uuid, String name, long start) {
      if (name != null) {
         this.names.put(uuid, name);
      }

      if (this.balances.containsKey(uuid)) {
         return false;
      } else {
         this.balances.put(uuid, new long[]{start});
         this.dirty = true;
         return true;
      }
   }

   @Override
   public synchronized long add(UUID uuid, String name, long delta, long start) {
      this.create(uuid, name, start);
      long[] v = this.balances.get(uuid);
      v[0] = Math.max(0L, safeAdd(v[0], delta));
      this.dirty = true;
      return v[0];
   }

   @Override
   public synchronized long take(UUID uuid, long amount) {
      long[] v = this.balances.get(uuid);
      if (v != null && v[0] >= amount) {
         v[0] -= amount;
         this.dirty = true;
         return v[0];
      } else {
         return -1L;
      }
   }

   @Override
   public synchronized void set(UUID uuid, String name, long value) {
      if (name != null) {
         this.names.put(uuid, name);
      }

      this.balances.put(uuid, new long[]{Math.max(0L, value)});
      this.dirty = true;
   }

   @Override
   public void updateName(UUID uuid, String name) {
      if (name != null) {
         String old = this.names.put(uuid, name);
         if (!name.equals(old)) {
            this.dirty = true;
         }
      }
   }

   @Override
   public Storage.Account account(UUID uuid) {
      long[] v = this.balances.get(uuid);
      return v == null ? null : new Storage.Account(uuid, this.names.get(uuid), v[0]);
   }

   @Override
   public Storage.Account byName(String name) {
      for (Entry<UUID, String> e : this.names.entrySet()) {
         if (e.getValue().equalsIgnoreCase(name)) {
            long[] v = this.balances.get(e.getKey());
            return new Storage.Account(e.getKey(), e.getValue(), v == null ? 0L : v[0]);
         }
      }

      return null;
   }

   @Override
   public List<Storage.Account> top(int limit) {
      List<Storage.Account> all = this.all();
      all.sort(Comparator.<Storage.Account>comparingLong(a -> a.tokens).reversed());
      return (List<Storage.Account>)(all.size() > limit ? new ArrayList<>(all.subList(0, limit)) : all);
   }

   @Override
   public List<Storage.Account> all() {
      List<Storage.Account> out = new ArrayList<>(this.balances.size());

      for (Entry<UUID, long[]> e : this.balances.entrySet()) {
         out.add(new Storage.Account(e.getKey(), this.names.get(e.getKey()), e.getValue()[0]));
      }

      return out;
   }

   @Override
   public int count() {
      return this.balances.size();
   }

   static long safeAdd(long a, long b) {
      long r = a + b;
      if (((a ^ r) & (b ^ r)) < 0L) {
         return b > 0L ? Long.MAX_VALUE : Long.MIN_VALUE;
      } else {
         return r;
      }
   }
}
