package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.util.Ed25519;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.Deque;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.permissions.PermissionAttachment;

/**
 * Showcase mode (the demo of the TMDevelopment showcase server).
 * <p>
 * Only the owner can switch it on: /tokens showcase unlock asks tmstudio.dev, which signs
 * "flare-showcase:v1:flaretokens:&lt;server id&gt;" when the password is right. The signature is kept in data/showcase.key
 * and checked offline at every start with the public key below. No password, token or hash is ever printed or logged.
 * <p>
 * While unlocked, the console starts and ends visitor sessions (/tokens showcase start|end &lt;player&gt;). In a session
 * the visitor sees the plugin as an admin with a demo balance kept in memory; anything that would change real data
 * is blocked with "Disabled in the showcase".
 */
public final class Showcase implements Listener {
   private static final String PLUGIN_ID = "flaretokens";
   private static final String API = "https://tmstudio.dev/sc/v1/unlock";
   /** TMDevelopment's showcase public key (Ed25519, raw 32 bytes): https://tmstudio.dev/sc/v1/public-key */
   private static final String PUBLIC_KEY = "yERPiKsfSncc28L0eu1t7BEAxrfYVtussQQ2R45fUJk=";
   private static final long DEMO_BALANCE = 25000L;
   private static final long FAIL_WINDOW = 10 * 60_000L;
   private static final long FAIL_WAIT = 10 * 60_000L;
   private static final Set<String> ALLOWED = new HashSet<>(Arrays.asList(
      "help", "?", "balance", "bal", "money", "daily", "reward", "shop", "shops", "open", "menu", "gui", "top", "baltop",
      "settings", "admin", "history", "log", "transactions", "booster", "boosters", "boost", "season", "seasons",
      "quests", "quest", "missions", "version", "ver", "about", "skin", "skins"));
   private static final Set<String> CLOSED_MENUS = new HashSet<>(Arrays.asList(
      "LayoutListMenu", "DrawnMenusMenu", "ImportMenu", "PaletteMenu", "ProductMenu"));
   private static final ThreadLocal<Player> ACTOR = new ThreadLocal<>();
   private static volatile Showcase instance;

   private final FlareTokens plugin;
   private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
   private final Map<UUID, Long> lastNotice = new ConcurrentHashMap<>();
   private final Deque<Long> fails = new ArrayDeque<>();
   private volatile boolean unlocked;
   private volatile long unlockedAt;
   private volatile long waitUntil;
   private volatile boolean asking;
   private String serverId;

   /** A visitor's demo: everything here lives in memory only. */
   private static final class Session {
      long balance = DEMO_BALANCE;
      long streak;
      PermissionAttachment perms;
   }

   public Showcase(FlareTokens plugin) {
      this.plugin = plugin;
      instance = this;
   }

   // ---------------------------------------------------------------- key

   private File dataDir() {
      File d = new File(this.plugin.getDataFolder(), "data");
      d.mkdirs();
      return d;
   }

   /** Reads the server id and the saved key; prints one line when the mode is on. */
   public void load() {
      this.removeOldConfigKey();
      this.serverId = this.readServerId();
      File key = new File(this.dataDir(), "showcase.key");
      this.unlocked = false;
      if (key.isFile()) {
         try {
            String text = new String(Files.readAllBytes(key.toPath()), StandardCharsets.UTF_8);
            String server = field(text, "server");
            String token = field(text, "token");
            if (this.serverId.equals(server) && token != null && valid(this.serverId, token)) {
               this.unlocked = true;
               String at = field(text, "unlocked");
               this.unlockedAt = at == null ? 0L : Num.parse(at);
            }
         } catch (Exception ignored) {
            this.unlocked = false;
         }
      }
      if (this.unlocked) {
         this.plugin.getLogger().info("Showcase mode is ON (unlocked for this server).");
      }
   }

   private String readServerId() {
      File f = new File(this.dataDir(), "server-id");
      try {
         if (f.isFile()) {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
            UUID.fromString(s);
            return s;
         }
      } catch (Exception ignored) {
         // broken file: a new id below
      }
      String id = UUID.randomUUID().toString();
      try {
         Files.write(f.toPath(), (id + "\n").getBytes(StandardCharsets.UTF_8));
      } catch (Exception e) {
         this.plugin.getLogger().warning("Could not save data/server-id: " + e.getMessage());
      }
      return id;
   }

   /** An old "showcase-mode" key in config.yml is ignored and replaced by a comment. */
   private void removeOldConfigKey() {
      File f = new File(this.plugin.getDataFolder(), "config.yml");
      try {
         if (!f.isFile()) {
            return;
         }
         String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
         String changed = text.replaceAll("(?m)^showcase-mode\\s*:.*$", "# showcase-mode was removed: the showcase mode can only be unlocked by TMDevelopment.");
         if (!changed.equals(text)) {
            Files.write(f.toPath(), changed.getBytes(StandardCharsets.UTF_8));
            this.plugin.getLogger().info("config.yml: the old showcase-mode option was removed (it has no effect).");
         }
      } catch (Exception ignored) {
         // nothing to clean
      }
   }

   private static String field(String text, String name) {
      Matcher m = Pattern.compile("(?m)^" + name + "=(.*)$").matcher(text);
      return m.find() ? m.group(1).trim() : null;
   }

   private static boolean valid(String server, String token) {
      if (PUBLIC_KEY.startsWith("@")) {
         return false;
      }
      try {
         return Ed25519.verify(Base64.getDecoder().decode(PUBLIC_KEY), "flare-showcase:v1:" + PLUGIN_ID + ":" + server, Base64.getDecoder().decode(token));
      } catch (IllegalArgumentException e) {
         return false;
      }
   }

   public boolean unlocked() {
      return this.unlocked;
   }

   // ---------------------------------------------------------------- command

   public void command(CommandSender sender, String label, String[] args) {
      boolean console = !(sender instanceof Player);
      String what = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
      switch (what) {
         case "unlock":
            if (!console && !sender.isOp()) {
               this.send(sender, "showcase.op-only");
               return;
            }
            if (!console && args.length > 2) {
               // the server writes player commands to its log: the password must not travel this way
               this.send(sender, "showcase.no-password-in-command", "{label}", label);
               return;
            }
            if (console && args.length < 3) {
               this.send(sender, "showcase.usage", "{label}", label);
               return;
            }
            if (console) {
               this.unlock(sender, joinFrom(args, 2));
            } else {
               Player p = (Player)sender;
               this.plugin.chatInput().ask(p, "showcase.ask-password", "", text -> this.unlock(p, text), null);
            }
            return;
         case "lock":
            if (!console && !sender.isOp()) {
               this.send(sender, "showcase.op-only");
               return;
            }
            this.lock(sender);
            return;
         case "status":
            if (!console && !sender.isOp()) {
               this.send(sender, "showcase.op-only");
               return;
            }
            this.send(sender, "showcase.status",
               "{state}", this.plugin.lang().raw(this.unlocked ? "showcase.state-on" : "showcase.state-off"),
               "{server}", this.serverId,
               "{when}", this.unlockedAt > 0L ? new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(this.unlockedAt)) : "-",
               "{sessions}", String.valueOf(this.sessions.size()));
            return;
         case "start":
         case "end":
            if (!console) {
               this.send(sender, "showcase.console-only");
               return;
            }
            if (!this.unlocked) {
               this.send(sender, "showcase.inactive");
               return;
            }
            if (args.length < 3) {
               this.send(sender, "showcase.usage", "{label}", label);
               return;
            }
            Player target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
               this.send(sender, "showcase.not-online", "{player}", args[2]);
               return;
            }
            if (what.equals("start")) {
               if (this.sessions.containsKey(target.getUniqueId())) {
                  this.send(sender, "showcase.already", "{player}", target.getName());
               } else {
                  Sched.run(target, () -> {
                     if (this.start(target)) {
                        this.send(sender, "showcase.started", "{player}", target.getName());
                     }
                  });
               }
            } else if (!this.sessions.containsKey(target.getUniqueId())) {
               this.send(sender, "showcase.not-in", "{player}", target.getName());
            } else {
               Sched.run(target, () -> this.end(target, true));
               this.send(sender, "showcase.ended", "{player}", target.getName());
            }
            return;
         default:
            if (console || sender.isOp()) {
               this.send(sender, "showcase.usage", "{label}", label);
            } else {
               this.plugin.lang().send(sender, "general.unknown-command", "{label}", label);
            }
      }
   }

   private static String joinFrom(String[] args, int from) {
      StringBuilder b = new StringBuilder();
      for (int i = from; i < args.length; i++) {
         if (i > from) {
            b.append(' ');
         }
         b.append(args[i]);
      }
      return b.toString();
   }

   private void send(CommandSender to, String key, String... pairs) {
      if (to instanceof Player && !((Player)to).isOnline()) {
         return;
      }
      this.plugin.lang().send(to, key, pairs);
   }

   private synchronized boolean waiting() {
      long now = System.currentTimeMillis();
      if (now < this.waitUntil) {
         return true;
      }
      while (!this.fails.isEmpty() && now - this.fails.peekFirst() > FAIL_WINDOW) {
         this.fails.pollFirst();
      }
      return false;
   }

   private synchronized void failed() {
      long now = System.currentTimeMillis();
      this.fails.addLast(now);
      if (this.fails.size() >= 5) {
         this.waitUntil = now + FAIL_WAIT;
         this.fails.clear();
      }
   }

   private void unlock(CommandSender sender, String password) {
      if (this.waiting()) {
         long min = Math.max(1L, (this.waitUntil - System.currentTimeMillis() + 59_999L) / 60_000L);
         this.send(sender, "showcase.wait", "{minutes}", String.valueOf(min));
         return;
      }
      if (this.asking) {
         return;
      }
      this.asking = true;
      this.send(sender, "showcase.checking");
      String server = this.serverId;
      Sched.async(() -> {
         String token = null;
         boolean reached = true;
         try {
            token = ask(server, password);
         } catch (Exception e) {
            reached = false;
         }
         boolean ok = token != null && valid(server, token);
         boolean wasReached = reached;
         String got = token;
         Sched.global(() -> {
            this.asking = false;
            if (!wasReached) {
               this.send(sender, "showcase.no-connection");
               return;
            }
            if (!ok) {
               this.failed();
               this.send(sender, "showcase.not-unlocked");
               return;
            }
            long now = System.currentTimeMillis();
            try {
               Files.write(new File(this.dataDir(), "showcase.key").toPath(),
                  ("# FlareTokens showcase key for this server only (it does not work anywhere else).\nserver=" + server + "\ntoken=" + got + "\nunlocked=" + now + "\n")
                     .getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
               this.plugin.getLogger().warning("Could not save data/showcase.key: " + e.getMessage());
            }
            this.unlocked = true;
            this.unlockedAt = now;
            this.plugin.getLogger().info("Showcase mode is ON (unlocked for this server).");
            this.send(sender, "showcase.unlocked");
         });
      });
   }

   /** One HTTPS request to tmstudio.dev. Returns the token, or null if the password was not accepted. */
   private static String ask(String server, String password) throws Exception {
      HttpURLConnection c = (HttpURLConnection)new URL(API).openConnection();
      c.setRequestMethod("POST");
      c.setConnectTimeout(8000);
      c.setReadTimeout(10000);
      c.setDoOutput(true);
      c.setInstanceFollowRedirects(false);
      c.setRequestProperty("Content-Type", "application/json");
      c.setRequestProperty("User-Agent", "FlareTokens-Showcase");
      byte[] body = ("{\"plugin\":\"" + PLUGIN_ID + "\",\"server\":\"" + server + "\",\"password\":\"" + json(password) + "\"}").getBytes(StandardCharsets.UTF_8);
      try (OutputStream out = c.getOutputStream()) {
         out.write(body);
      }
      int code = c.getResponseCode();
      if (code == 429 || code == 400) {
         return null;
      }
      if (code != 200) {
         throw new IllegalStateException("HTTP " + code);
      }
      String text;
      try (InputStream in = c.getInputStream()) {
         ByteArrayOutputStream buf = new ByteArrayOutputStream();
         byte[] b = new byte[2048];
         int n;
         while ((n = in.read(b)) > 0 && buf.size() < 8192) {
            buf.write(b, 0, n);
         }
         text = new String(buf.toByteArray(), StandardCharsets.UTF_8);
      }
      if (!text.replace(" ", "").contains("\"ok\":true")) {
         return null;
      }
      Matcher m = Pattern.compile("\"token\"\\s*:\\s*\"([A-Za-z0-9+/=]{40,200})\"").matcher(text);
      return m.find() ? m.group(1) : null;
   }

   private static String json(String s) {
      StringBuilder b = new StringBuilder();
      for (char ch : s.toCharArray()) {
         if (ch == '"' || ch == '\\') {
            b.append('\\').append(ch);
         } else if (ch < 0x20) {
            b.append(String.format("\\u%04x", (int)ch));
         } else {
            b.append(ch);
         }
      }
      return b.toString();
   }

   private void lock(CommandSender sender) {
      this.unlocked = false;
      try {
         this.endAll();
      } finally {
         File key = new File(this.dataDir(), "showcase.key");
         if (key.exists() && !key.delete()) {
            // could not delete: empty it, so the mode stays off at the next start
            try {
               Files.write(key.toPath(), new byte[0]);
            } catch (Exception e) {
               this.plugin.getLogger().warning("Could not delete data/showcase.key: delete it by hand.");
            }
         }
      }
      this.unlockedAt = 0L;
      this.send(sender, "showcase.locked");
   }

   // ---------------------------------------------------------------- sessions

   private boolean start(Player p) {
      if (!this.unlocked || !p.isOnline() || this.sessions.containsKey(p.getUniqueId())) {
         return false;
      }
      Session s = new Session();
      try {
         s.perms = p.addAttachment(this.plugin);
         s.perms.setPermission("flaretokens.admin", true);
         p.recalculatePermissions();
      } catch (Throwable ignored) {
         s.perms = null;
      }
      this.sessions.put(p.getUniqueId(), s);
      this.plugin.lang().send(p, "showcase.welcome", "{balance}", Num.commas(s.balance), "{label}", "tokens");
      return true;
   }

   private void end(Player p, boolean tell) {
      Session s = this.sessions.remove(p.getUniqueId());
      this.lastNotice.remove(p.getUniqueId());
      if (s == null) {
         return;
      }
      // a question asked in chat during the session must not be answered after it
      try {
         this.plugin.chatInput().forget(p.getUniqueId());
      } catch (Throwable ignored) {
         // chat input not ready
      }
      if (s.perms != null) {
         try {
            p.removeAttachment(s.perms);
            p.recalculatePermissions();
         } catch (Throwable ignored) {
            // already gone
         }
      }
      if (p.isOnline()) {
         Runnable close = () -> {
            InventoryHolder h = Compat.topHolder(p);
            if (h != null && h.getClass().getName().startsWith("dev.tmdevelopment.flaretokens.")) {
               p.closeInventory();
            }
         };
         try {
            close.run();
         } catch (Throwable notHere) {
            // Folia: the player's own thread closes it
            Sched.run(p, close);
         }
         if (tell) {
            this.plugin.lang().send(p, "showcase.bye");
         }
      }
   }

   public void endAll() {
      for (UUID id : this.sessions.keySet()) {
         Player p = Bukkit.getPlayer(id);
         if (p != null) {
            try {
               this.end(p, false);
            } catch (Throwable t) {
               this.sessions.remove(id);
               this.plugin.getLogger().warning("Showcase session of " + p.getName() + " ended with an error: " + t);
            }
         } else {
            this.sessions.remove(id);
         }
      }
   }

   @EventHandler(priority = EventPriority.MONITOR)
   public void onQuit(PlayerQuitEvent e) {
      this.end(e.getPlayer(), false);
   }

   // ---------------------------------------------------------------- checks used by the rest of the plugin

   public static boolean in(UUID id) {
      Showcase s = instance;
      return s != null && id != null && !s.sessions.isEmpty() && s.sessions.containsKey(id);
   }

   public static boolean in(Player p) {
      return p != null && in(p.getUniqueId());
   }

   /** Runs r with p as the one who is acting (menu click, chat answer, command). */
   public static void as(Player p, Runnable r) {
      if (!in(p)) {
         r.run();
         return;
      }
      Player before = ACTOR.get();
      ACTOR.set(p);
      try {
         r.run();
      } finally {
         if (before == null) {
            ACTOR.remove();
         } else {
            ACTOR.set(before);
         }
      }
   }

   /** The same task, run later with p as the one acting (when p is a visitor). */
   public static Runnable wrap(Player p, Runnable r) {
      return in(p) ? () -> as(p, r) : r;
   }

   /** The visitor acting now is this account (his own demo tokens). */
   public static boolean actorIs(UUID id) {
      Player a = ACTOR.get();
      return a != null && id != null && a.getUniqueId().equals(id) && in(a);
   }

   /** A visitor is behind what runs now. */
   public static boolean actorIn() {
      Player a = ACTOR.get();
      return a != null && in(a);
   }

   /** Blocks a change made by a visitor (settings, files, other players) and tells him. */
   public static boolean denyActor() {
      Player a = ACTOR.get();
      return a != null && deny(a);
   }

   /** Blocks a dangerous action of a visitor with "Disabled in the showcase". */
   public static boolean deny(Player p) {
      if (!in(p)) {
         return false;
      }
      Showcase s = instance;
      long now = System.currentTimeMillis();
      Long last = s.lastNotice.get(p.getUniqueId());
      if (last == null || now - last > 800L) {
         s.lastNotice.put(p.getUniqueId(), now);
         s.plugin.lang().send(p, "showcase.disabled");
         Actions.sound(p, "sounds.error");
      }
      return true;
   }

   /** A visitor (acting now) changing another player's data. */
   public static boolean blockOther(UUID target) {
      return actorIn() && !in(target) && denyActor();
   }

   /** A sub command a visitor may use. */
   public static boolean allowed(String sub) {
      return ALLOWED.contains(sub);
   }

   /** Editor menus stay closed for visitors. */
   public static boolean closedMenu(Object menu, Player viewer) {
      return menu != null && CLOSED_MENUS.contains(menu.getClass().getSimpleName()) && deny(viewer);
   }

   /** Action types that a visitor's rewards and menus never run (commands, broadcasts, money, boosters, servers). */
   public static boolean skipped(String type) {
      return type.startsWith("money_") || type.startsWith("console") || type.startsWith("player") || type.equals("command")
         || type.equals("sudo") || type.equals("chat") || type.equals("broadcast") || type.equals("booster")
         || type.equals("switch_server") || type.equals("server") || type.equals("connect")
         || type.startsWith("message(") && type.contains("broadcast");
   }

   /** Tells the visitor, at most once in a few seconds, that server commands don't run in the showcase. */
   public static void skippedNotice(Player p) {
      Showcase s = instance;
      if (s == null || !in(p)) {
         return;
      }
      long now = System.currentTimeMillis();
      Long last = s.lastNotice.get(p.getUniqueId());
      if (last == null || now - last > 3000L) {
         s.lastNotice.put(p.getUniqueId(), now);
         s.plugin.lang().send(p, "showcase.actions-skipped");
      }
   }

   // ---------------------------------------------------------------- demo balance

   public static Long demo(UUID id) {
      Showcase s = instance;
      if (s == null || s.sessions.isEmpty()) {
         return null;
      }
      Session x = s.sessions.get(id);
      return x == null ? null : x.balance;
   }

   public static long demoGive(UUID id, long amount) {
      Session x = instance.sessions.get(id);
      if (x == null) {
         return -2L;
      }
      long before;
      long after;
      synchronized (x) {
         before = x.balance;
         x.balance = amount > 0L && Long.MAX_VALUE - x.balance < amount ? Long.MAX_VALUE : x.balance + Math.max(0L, amount);
         after = x.balance;
      }
      Player online = Bukkit.getPlayer(id);
      FlareTokens plugin = instance.plugin;
      if (online != null && plugin.visuals() != null && after > before) {
         plugin.visuals().toasts().balance(online, before, after);
      }
      return after;
   }

   public static long demoTake(UUID id, long amount, boolean onlyIfEnough) {
      Session x = instance.sessions.get(id);
      if (x == null) {
         return -2L;
      }
      synchronized (x) {
         if (onlyIfEnough && x.balance < amount) {
            return -1L;
         }
         x.balance = Math.max(0L, x.balance - Math.max(0L, amount));
         return x.balance;
      }
   }

   public static long demoSet(UUID id, long value) {
      Session x = instance.sessions.get(id);
      if (x == null) {
         return -2L;
      }
      synchronized (x) {
         x.balance = Math.max(0L, value);
         return x.balance;
      }
   }

   // ---------------------------------------------------------------- demo daily reward

   /** The visitor's streak; each claim in the showcase counts as a new day. */
   public static long demoStreak(UUID id) {
      Session x = instance == null ? null : instance.sessions.get(id);
      return x == null ? 0L : x.streak;
   }

   public static long demoNextDay(UUID id) {
      Session x = instance.sessions.get(id);
      if (x == null) {
         return 0L;
      }
      synchronized (x) {
         return ++x.streak;
      }
   }
}
