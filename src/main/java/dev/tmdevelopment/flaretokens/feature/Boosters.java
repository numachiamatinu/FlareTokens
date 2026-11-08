package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Token boosters: "2x tokens for 1 hour". A global booster (/tokens booster 2 1h) works for everyone and, with MySQL,
 * on every server. Personal boosters (/tokens booster 2 1h Steve, or [booster] 2 1h in a shop) work for one player.
 * When more are active the highest multiplier counts. They multiply what config.yml booster.applies-to says:
 * drops, daily and playtime.
 */
public final class Boosters {

    private static final String GLOBAL = "booster";
    private static final String PERSONAL = "booster-";

    /** One booster: multiplier and end time (ms). */
    public static final class Entry {
        public final double multiplier;
        public final long until;
        /** When it started (for the boss bar), 0 = not known. */
        public final long start;

        Entry(double multiplier, long until) {
            this(multiplier, until, 0);
        }

        Entry(double multiplier, long until, long start) {
            this.multiplier = multiplier;
            this.until = until;
            this.start = start;
        }

        /** Part of the time left, 1 = just started. */
        public double progress(long now) {
            if (start <= 0 || until <= start) return 1;
            return Math.max(0, Math.min(1, (until - now) / (double) (until - start)));
        }

        boolean active(long now) {
            return until > now;
        }
    }

    private final FlareTokens plugin;
    private volatile Entry global;
    private volatile String globalId;
    private final Map<UUID, List<Entry>> personal = new ConcurrentHashMap<>();
    private BukkitTask task;
    private int polls;

    public Boosters(FlareTokens plugin) {
        this.plugin = plugin;
    }

    public void start() {
        if (task != null) task.cancel();
        read(false);
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            Entry g = global;
            if (g != null && !g.active(now)) expired();
            for (Map.Entry<UUID, List<Entry>> e : personal.entrySet()) {
                List<Entry> list = e.getValue();
                boolean had = !list.isEmpty();
                prune(list, now);
                if (had && list.isEmpty()) {
                    Player p = Bukkit.getPlayer(e.getKey());
                    if (p != null) plugin.lang().send(p, "booster.personal-ended");
                }
            }
            if (plugin.tokens().storage().shared() && ++polls % 2 == 0) read(true);
            if (BAR_SUPPORT) BoosterBars.update(plugin, this);
        }, 40L, 40L);
    }

    public void stop() {
        if (task != null) task.cancel();
        task = null;
        if (BAR_SUPPORT) BoosterBars.clear();
    }

    /** Boss bars exist from 1.9 on. */
    private static final boolean BAR_SUPPORT = classExists("org.bukkit.boss.BossBar");

    private static boolean classExists(String name) {
        try {
            Class.forName(name);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    public void unloadBar(UUID id) {
        if (BAR_SUPPORT) BoosterBars.remove(id);
    }

    // ------------------------------------------------------------------ global

    private void read(boolean announce) {
        plugin.tokens().meta(GLOBAL).thenAccept(v -> {
            String oldId = globalId;
            parseGlobal(v);
            if (!announce) return;
            if (globalId != null && !globalId.equals(oldId)) announce(global, length(globalId));
            else if (globalId == null && oldId != null) broadcast("booster.ended");
        });
    }

    private void parseGlobal(String v) {
        global = null;
        globalId = null;
        if (v == null || v.isEmpty()) return;
        // id|multiplier|until
        String[] f = v.split("\\|");
        if (f.length < 3) return;
        try {
            long until = Long.parseLong(f[2]);
            long length = Sales.lengthOf(f[0]);
            Entry e = new Entry(Double.parseDouble(f[1]), until, length > 0 ? until - length : 0);
            if (!e.active(System.currentTimeMillis()) || e.multiplier <= 0) return;
            global = e;
            globalId = f[0];
        } catch (NumberFormatException ignored) {
        }
    }

    /** Starts a booster for everyone (and on every server of the network). false when a stronger one is active. */
    public boolean beginGlobal(double multiplier, long millis) {
        Entry now = global();
        if (now != null && now.multiplier > multiplier) return false;
        long until = System.currentTimeMillis() + millis;
        global = new Entry(multiplier, until, until - millis);
        globalId = UUID.randomUUID().toString().substring(0, 8) + "." + millis;
        plugin.tokens().meta(GLOBAL, globalId + "|" + multiplier + "|" + until);
        announce(global, millis);
        plugin.discord().booster(format(multiplier), Sales.format(millis));
        return true;
    }

    public boolean endGlobal() {
        if (globalId == null) return false;
        global = null;
        globalId = null;
        plugin.tokens().meta(GLOBAL, null);
        broadcast("booster.ended");
        return true;
    }

    private void expired() {
        String old = globalId;
        global = null;
        globalId = null;
        broadcast("booster.ended");
        plugin.tokens().meta(GLOBAL).thenAccept(v -> {
            if (v != null && v.startsWith(old + "|")) plugin.tokens().meta(GLOBAL, null);
        });
    }

    private static long length(String id) {
        return Sales.lengthOf(id);
    }

    private void announce(Entry e, long millis) {
        String text = plugin.lang().raw("booster.started");
        if (text == null || text.isEmpty() || e == null) return;
        Lang.broadcast(Placeholders.apply(text, null, "{multiplier}", format(e.multiplier),
                "{time}", millis > 0 ? Sales.format(millis) : Sales.format(e.until - System.currentTimeMillis())));
    }

    private void broadcast(String key) {
        String text = plugin.lang().raw(key);
        if (text != null && !text.isEmpty()) Lang.broadcast(Placeholders.apply(text, null));
    }

    // ------------------------------------------------------------------ personal

    public void load(Player p) {
        UUID id = p.getUniqueId();
        plugin.tokens().meta(PERSONAL + id).thenAccept(v -> {
            if (Bukkit.getPlayer(id) == null) return;
            List<Entry> list = parse(v);
            prune(list, System.currentTimeMillis());
            // a booster given while it was loading is newer: keep that one
            personal.putIfAbsent(id, Collections.synchronizedList(list));
        });
    }

    public void unload(UUID id) {
        personal.remove(id);
        unloadBar(id);
    }

    static List<Entry> parse(String v) {
        List<Entry> out = new ArrayList<>();
        if (v == null || v.isEmpty()) return out;
        for (String part : v.split(";")) {
            String[] f = part.split("\\|");
            if (f.length < 2) continue;
            try {
                double m = Double.parseDouble(f[0]);
                if (m > 0) out.add(new Entry(m, Long.parseLong(f[1]), f.length > 2 ? Long.parseLong(f[2]) : 0));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static String write(List<Entry> list) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : list) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.multiplier).append('|').append(e.until);
            if (e.start > 0) sb.append('|').append(e.start);
        }
        return sb.toString();
    }

    private static void prune(List<Entry> list, long now) {
        synchronized (list) {
            list.removeIf(e -> !e.active(now));
        }
    }

    /**
     * Adds a booster to one list: the same multiplier gets the time added, a different one runs next to it
     * (the highest active one counts).
     */
    static List<Entry> add(List<Entry> list, double multiplier, long millis, long now) {
        List<Entry> out = new ArrayList<>();
        boolean merged = false;
        for (Entry e : list) {
            if (!e.active(now)) continue;
            if (!merged && e.multiplier == multiplier) {
                out.add(new Entry(multiplier, e.until + millis, e.start));
                merged = true;
            } else {
                out.add(e);
            }
        }
        if (!merged) out.add(new Entry(multiplier, now + millis, now));
        return out;
    }

    /** Gives a booster to a player (online or not). */
    public void givePersonal(UUID id, double multiplier, long millis) {
        edit(id, list -> add(list, multiplier, millis, System.currentTimeMillis()), list -> {
            Player p = Bukkit.getPlayer(id);
            if (p == null) return;
            long now = System.currentTimeMillis();
            Entry best = best(list, now);
            plugin.lang().send(p, "booster.personal", "{multiplier}", format(multiplier), "{time}", Sales.format(millis),
                    "{time_left}", Sales.format((best == null ? now + millis : best.until) - now));
        });
    }

    /** Removes the boosters of a player. */
    public void clearPersonal(UUID id) {
        edit(id, list -> new ArrayList<>(), list -> {
        });
    }

    private static final CompletableFuture<Void> DONE = CompletableFuture.completedFuture(null);
    /** Changes of the boosters of offline players, one after the other (two quick purchases both count). */
    private final Map<UUID, CompletableFuture<Void>> pending = new ConcurrentHashMap<>();

    private void edit(UUID id, Function<List<Entry>, List<Entry>> change, Consumer<List<Entry>> then) {
        List<Entry> loaded = personal.get(id);
        if (loaded != null && Bukkit.getPlayer(id) != null) {
            // online: the list in memory is the right one
            List<Entry> list;
            synchronized (loaded) {
                list = change.apply(new ArrayList<>(loaded));
            }
            personal.put(id, Collections.synchronizedList(list));
            plugin.tokens().meta(PERSONAL + id, list.isEmpty() ? null : write(list));
            then.accept(list);
            return;
        }
        CompletableFuture<Void> next = new CompletableFuture<>();
        CompletableFuture<Void> previous = pending.put(id, next);
        (previous == null ? DONE : previous).whenComplete((x, y) -> plugin.tokens().meta(PERSONAL + id).whenComplete((v, error) -> {
            try {
                if (error != null) {
                    plugin.getLogger().warning("Could not change the token boosters of " + id + ": " + error.getMessage());
                    return;
                }
                List<Entry> list = change.apply(parse(v));
                plugin.tokens().meta(PERSONAL + id, list.isEmpty() ? null : write(list));
                if (Bukkit.getPlayer(id) != null) personal.put(id, Collections.synchronizedList(list));
                then.accept(list);
            } finally {
                pending.remove(id, next);
                next.complete(null);
            }
        }));
    }

    private static Entry best(List<Entry> list, long now) {
        Entry best = null;
        if (list == null) return null;
        synchronized (list) {
            for (Entry e : list) if (e.active(now) && (best == null || e.multiplier > best.multiplier)) best = e;
        }
        return best;
    }

    // ------------------------------------------------------------------ use

    private Set<String> appliesTo() {
        List<String> l = plugin.getConfig().getStringList("booster.applies-to");
        Set<String> out = new HashSet<>();
        for (String s : l) out.add(s.toLowerCase(Locale.ROOT).trim());
        return out;
    }

    /** The booster that counts now for this player (global or personal), null when there is none. */
    public Entry active(UUID id) {
        long now = System.currentTimeMillis();
        Entry g = global;
        if (g != null && !g.active(now)) g = null;
        Entry p = id == null ? null : best(personal.get(id), now);
        if (g == null) return p;
        if (p == null) return g;
        return p.multiplier > g.multiplier ? p : g;
    }

    public Entry global() {
        Entry g = global;
        return g != null && g.active(System.currentTimeMillis()) ? g : null;
    }

    public Entry personal(UUID id) {
        return best(personal.get(id), System.currentTimeMillis());
    }

    /** Multiplier for tokens of a source (drops, daily, playtime); 1 when no booster counts. */
    public double multiplier(Player p, String source) {
        if (!plugin.getConfig().getBoolean("booster.enabled", true)) return 1;
        if (!appliesTo().contains(source)) return 1;
        Entry e = active(p == null ? null : p.getUniqueId());
        return e == null ? 1 : Math.max(1, e.multiplier);
    }

    /** Amount with the booster of the player, at least the amount itself. */
    public long apply(Player p, String source, long amount) {
        double m = multiplier(p, source);
        return m <= 1 ? amount : Math.round(amount * m);
    }

    /** "2", "1.5". */
    public static String format(double m) {
        if (m == Math.floor(m) && !Double.isInfinite(m)) return String.valueOf((long) m);
        String s = String.format(Locale.ROOT, "%.2f", m);
        while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    /** "2", "2x", "1.5" -> multiplier, -1 if not valid. */
    public static double parseMultiplier(String text, double max) {
        if (text == null) return -1;
        String t = text.toLowerCase(Locale.ROOT).trim();
        if (t.endsWith("x")) t = t.substring(0, t.length() - 1);
        try {
            double m = Double.parseDouble(t);
            if (Double.isNaN(m) || m <= 1 || m > max) return -1;
            return Math.round(m * 100) / 100.0;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
