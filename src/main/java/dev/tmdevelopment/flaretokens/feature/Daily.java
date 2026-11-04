package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.util.Num;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /tokens daily: tokens once per day, more for every day in a row (config.yml daily.rewards). Missing a day starts
 * the streak again from day 1. Saved with the balances, so with MySQL it is the same on every server.
 */
public final class Daily {

    private static final String KEY = "daily-";

    private final FlareTokens plugin;
    /** epoch day of the last claim and streak, for the placeholders. */
    private final Map<UUID, long[]> cache = new ConcurrentHashMap<>();
    private final Set<UUID> busy = Collections.newSetFromMap(new ConcurrentHashMap<>());

    public Daily(FlareTokens plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("daily.enabled", false);
    }

    private static volatile ZoneId zone = ZoneId.systemDefault();

    /** daily.timezone of config.yml ("" = the one of the server). */
    public void reload() {
        String z = plugin.getConfig().getString("daily.timezone", "");
        try {
            zone = z == null || z.trim().isEmpty() ? ZoneId.systemDefault() : ZoneId.of(z.trim());
        } catch (Exception e) {
            plugin.getLogger().warning("daily.timezone '" + z + "' is not valid (example: Europe/Rome). Using the server time zone.");
            zone = ZoneId.systemDefault();
        }
    }

    static long today() {
        return LocalDate.now(zone).toEpochDay();
    }

    /** Milliseconds to the next day (daily.timezone). */
    static long untilTomorrow() {
        LocalDateTime now = LocalDateTime.now(zone);
        LocalDateTime next = now.toLocalDate().plusDays(1).atStartOfDay();
        return Math.max(1000, java.time.Duration.between(now, next).toMillis());
    }

    /** "day|streak" -> {day, streak}; {-1, 0} when never claimed. */
    static long[] parse(String v) {
        if (v == null || v.isEmpty()) return new long[]{-1, 0};
        String[] f = v.split("\\|");
        try {
            return new long[]{Long.parseLong(f[0]), f.length > 1 ? Long.parseLong(f[1]) : 1};
        } catch (NumberFormatException e) {
            return new long[]{-1, 0};
        }
    }

    /** Streak after a claim today: +1 if the last claim was yesterday, otherwise 1. */
    static long nextStreak(long[] state, long today) {
        return state[0] == today - 1 ? state[1] + 1 : 1;
    }

    /** Index in the rewards list for a streak (1 = first). */
    static int index(long streak, int size, boolean repeatLast) {
        if (size <= 0) return -1;
        long i = streak - 1;
        if (i < size) return (int) i;
        return repeatLast ? size - 1 : (int) (i % size);
    }

    private List<String> rewards() {
        return plugin.getConfig().getStringList("daily.rewards");
    }

    public void load(Player p) {
        load(p, true);
    }

    /** remind = false after /tokens reload: no new "your reward is ready" message. */
    public void load(Player p, boolean remind) {
        if (!enabled()) return;
        UUID id = p.getUniqueId();
        plugin.tokens().meta(KEY + id).thenAccept(v -> {
            Player online = Bukkit.getPlayer(id);
            if (online == null) return;
            long[] state = parse(v);
            cache.put(id, state);
            if (remind && state[0] != today() && plugin.getConfig().getBoolean("daily.remind-on-join", true)
                    && (online.hasPermission("flaretokens.command.daily") || online.hasPermission("flaretokens.admin"))) {
                Bukkit.getScheduler().runTaskLater(plugin, () -> {
                    if (online.isOnline()) plugin.lang().send(online, "daily.reminder", "{label}", "tokens",
                            "{day}", String.valueOf(nextStreak(state, today())));
                }, 60L);
            }
        });
    }

    public void unload(UUID id) {
        cache.remove(id);
    }

    public void claim(Player p, String label) {
        if (!enabled()) {
            plugin.lang().send(p, "daily.disabled");
            return;
        }
        List<String> rewards = rewards();
        if (rewards.isEmpty()) {
            plugin.lang().send(p, "daily.disabled");
            return;
        }
        UUID id = p.getUniqueId();
        if (!busy.add(id)) return;
        // read it again: the player may have claimed it on another server
        plugin.tokens().meta(KEY + id).whenComplete((v, error) -> {
            try {
                if (!p.isOnline()) return;
                if (error != null) {
                    plugin.lang().send(p, "daily.error");
                    return;
                }
                long today = today();
                long[] state = parse(v);
                if (state[0] == today) {
                    cache.put(id, state);
                    plugin.lang().send(p, "daily.already", "{time}", Sales.format(untilTomorrow()), "{streak}", String.valueOf(state[1]));
                    Actions.sound(p, "sounds.error");
                    return;
                }
                long streak = nextStreak(state, today);
                boolean repeatLast = plugin.getConfig().getBoolean("daily.repeat-last", false);
                long base = Math.max(0, Num.roll(rewards.get(index(streak, rewards.size(), repeatLast))));
                long amount = plugin.boosters().apply(p, "daily", base);
                long[] now = {today, streak};
                plugin.tokens().meta(KEY + id, today + "|" + streak);
                cache.put(id, now);
                if (amount > 0) plugin.tokens().give(id, p.getName(), amount, "daily reward (day " + streak + ")");
                int nextIndex = index(streak + 1, rewards.size(), repeatLast);
                plugin.lang().send(p, "daily.claimed", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount),
                        "{streak}", String.valueOf(streak), "{day}", String.valueOf(streak),
                        "{next}", nextIndex < 0 ? "0" : rewards.get(nextIndex), "{label}", label);
                if (amount > base) {
                    plugin.lang().send(p, "daily.boosted", "{multiplier}", Boosters.format(plugin.boosters().multiplier(p, "daily")),
                            "{base}", Num.commas(base));
                }
                Actions.sound(p, "sounds.receive");
            } finally {
                busy.remove(id);
            }
        });
    }

    // ------------------------------------------------------------------ placeholders

    /** Days in a row of a player, 0 if the streak is lost. */
    public long streak(UUID id) {
        long[] s = cache.get(id);
        if (s == null) return 0;
        long today = today();
        return s[0] == today || s[0] == today - 1 ? s[1] : 0;
    }

    /** true when the reward can be claimed now. */
    public boolean ready(UUID id) {
        long[] s = cache.get(id);
        return s != null && s[0] != today();
    }

    /** Time to the next reward, "-" when it can be claimed now. */
    public String timeLeft(UUID id) {
        long[] s = cache.get(id);
        if (s == null || s[0] != today()) return "-";
        return Sales.format(untilTomorrow());
    }
}
