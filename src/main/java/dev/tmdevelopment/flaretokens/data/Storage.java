package dev.tmdevelopment.flaretokens.data;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface Storage {
   String type();

   void open() throws Exception;

   void close();

   Long get(UUID var1) throws Exception;

   boolean create(UUID var1, String var2, long var3) throws Exception;

   long add(UUID var1, String var2, long var3, long var5) throws Exception;

   long take(UUID var1, long var2) throws Exception;

   void set(UUID var1, String var2, long var3) throws Exception;

   void updateName(UUID var1, String var2) throws Exception;

   default Storage.Account account(UUID uuid) throws Exception {
      Long v = this.get(uuid);
      return v == null ? null : new Storage.Account(uuid, null, v);
   }

   Storage.Account byName(String var1) throws Exception;

   List<Storage.Account> top(int var1) throws Exception;

   List<Storage.Account> all() throws Exception;

   int count() throws Exception;

   default void flush() throws Exception {
   }

   default boolean claim(String id) throws Exception {
      return true;
   }

   default List<String> claims(String prefix) throws Exception {
      return Collections.emptyList();
   }

   /** Every meta value whose key starts with the prefix (shared databases only; empty elsewhere). */
   default java.util.Map<String, String> metaPrefix(String prefix) throws Exception {
      return new java.util.HashMap<>();
   }

   default void metaIfAbsent(String key, String value) throws Exception {
      if (this.meta(key) == null) {
         this.meta(key, value);
      }
   }

   default boolean applied(String id) throws Exception {
      return false;
   }

   default long add(UUID uuid, String name, long delta, long start, String op) throws Exception {
      return this.add(uuid, name, delta, start);
   }

   default long take(UUID uuid, long amount, String op) throws Exception {
      return this.take(uuid, amount);
   }

   default void set(UUID uuid, String name, long value, String op) throws Exception {
      this.set(uuid, name, value);
   }

   default void earned(UUID uuid, long amount, String... periods) throws Exception {
   }

   default List<Storage.Account> topEarned(String period, int limit) throws Exception {
      return Collections.emptyList();
   }

   default void pruneEarned(Set<String> keep) throws Exception {
   }

   default void history(Storage.Tx tx) throws Exception {
   }

   default List<Storage.Tx> history(UUID uuid, int offset, int limit) throws Exception {
      return Collections.emptyList();
   }

   default long historyCount(UUID uuid) throws Exception {
      return this.history(uuid, 0, 1000000).size();
   }

   /** Admin log: who gave, took, set, made codes, changed settings... (shared on a network with MySQL). */
   default void adminLog(Storage.AdminEntry e) throws Exception {
   }

   default List<Storage.AdminEntry> adminLog(int offset, int limit) throws Exception {
      return new java.util.ArrayList<>();
   }

   default void pruneHistory(long before) throws Exception {
   }

   default int bought(String who, String key, String period) throws Exception {
      return 0;
   }

   default boolean reserve(String who, String key, String period, int max) throws Exception {
      return true;
   }

   /** Forgets every purchase counted for one buyer (limits per player start again). Returns how many rows went. */
   default int resetBought(String who) throws Exception {
      return 0;
   }

   default void release(String who, String key, String period) throws Exception {
   }

   default String meta(String key) throws Exception {
      return null;
   }

   default void meta(String key, String value) throws Exception {
   }

   default List<UUID> changes(String server) throws Exception {
      return Collections.emptyList();
   }

   /** The other data of a migration, as rows: meta (k, v), ops (id, at), earned (uuid, period, amount),
    *  purchases (who, item, period, amount), history (at, uuid, player, kind, amount, balance, cause, server). */
   default List<String[]> rows(String part) throws Exception {
      return new java.util.ArrayList<>();
   }

   /** Writes rows read with rows() (rows already there are kept). Returns how many were written. */
   default int insertRows(String part, List<String[]> rows) throws Exception {
      return 0;
   }

   default boolean shared() {
      return false;
   }

   public static final class Account {
      public final UUID uuid;
      public final String name;
      public final long tokens;

      public Account(UUID uuid, String name, long tokens) {
         this.uuid = uuid;
         this.name = name;
         this.tokens = tokens;
      }
   }

   public static final class AdminEntry {
      public final long time;
      public final String admin;
      public final String action;
      public final String target;
      public final long amount;
      public final String detail;
      public final String server;

      public AdminEntry(long time, String admin, String action, String target, long amount, String detail, String server) {
         this.time = time;
         this.admin = admin == null ? "" : admin;
         this.action = action == null ? "" : action;
         this.target = target == null ? "" : target;
         this.amount = amount;
         this.detail = detail == null ? "" : detail;
         this.server = server == null ? "" : server;
      }
   }

   public static final class Tx {
      public final long time;
      public final UUID uuid;
      public final String name;
      public final String action;
      public final long amount;
      public final long balance;
      public final String cause;
      public final String server;

      public Tx(long time, UUID uuid, String name, String action, long amount, long balance, String cause, String server) {
         this.time = time;
         this.uuid = uuid;
         this.name = name;
         this.action = action;
         this.amount = amount;
         this.balance = balance;
         this.cause = cause;
         this.server = server;
      }
   }
}
