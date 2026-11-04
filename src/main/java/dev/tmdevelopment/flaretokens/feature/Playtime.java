package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Text;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tokens for time played: every playtime.every-minutes minutes online a player gets playtime.amount tokens (more with
 * flaretokens.playtime.&lt;rank&gt;). Players who do not move or look around for playtime.afk-minutes minutes are AFK:
 * their timer stops until they move again.
 */
public final class Playtime {

    private static final class State {
        int minutes;
        long lastActive = System.currentTimeMillis();
        String where;
    }

    private final FlareTokens plugin;
    private final Map<UUID, State> players = new ConcurrentHashMap<>();

    public Playtime(FlareTokens plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.getConfig().getBoolean("playtime.enabled", false);
    }

    public void join(Player p) {
        players.put(p.getUniqueId(), new State());
    }

    public void quit(UUID id) {
        players.remove(id);
    }

    private static String where(Player p) {
        Location l = p.getLocation();
        return l.getWorld().getName() + ' ' + l.getBlockX() + ' ' + l.getBlockY() + ' ' + l.getBlockZ() + ' '
                + Math.round(l.getYaw()) + ' ' + Math.round(l.getPitch());
    }

    /** Called once a minute. */
    public void tick() {
        if (!enabled()) return;
        int every = Math.max(1, plugin.getConfig().getInt("playtime.every-minutes", 30));
        long afk = Math.max(0, plugin.getConfig().getLong("playtime.afk-minutes", 5)) * 60_000L;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            State s = players.computeIfAbsent(p.getUniqueId(), k -> new State());
            String w = where(p);
            if (!w.equals(s.where)) {
                s.where = w;
                s.lastActive = now;
            }
            if (afk > 0 && now - s.lastActive >= afk) continue;
            if (++s.minutes < every) continue;
            s.minutes = 0;
            reward(p, every);
        }
    }

    /** Tokens of one reward for this player: the highest flaretokens.playtime.&lt;rank&gt; amount, or playtime.amount. */
    long amountFor(Player p) {
        long best = Num.roll(plugin.getConfig().getString("playtime.amount", "10"));
        ConfigurationSection ranks = plugin.getConfig().getConfigurationSection("playtime.ranks");
        if (ranks != null) {
            for (String rank : ranks.getKeys(false)) {
                String node = "flaretokens.playtime." + rank;
                // only when the permission is really given: Bukkit gives every undeclared permission to OPs
                if (!p.isPermissionSet(node) || !p.hasPermission(node)) continue;
                long v = Num.roll(ranks.getString(rank));
                if (v > best) best = v;
            }
        }
        return Math.max(0, best);
    }

    private void reward(Player p, int minutes) {
        long base = amountFor(p);
        if (base <= 0) return;
        long amount = plugin.boosters().apply(p, "playtime", base);
        plugin.tokens().give(p.getUniqueId(), p.getName(), amount, "playtime (" + minutes + " minutes)");
        String a = String.valueOf(amount);
        String text = plugin.lang().raw("playtime.reward");
        if (text == null || text.isEmpty()) return;
        String[] pairs = {"{amount}", a, "{amount_commas}", Num.commas(amount), "{minutes}", String.valueOf(minutes)};
        if ("chat".equalsIgnoreCase(plugin.getConfig().getString("playtime.message", "actionbar"))) {
            plugin.lang().send(p, "playtime.reward", pairs);
        } else if (!"none".equalsIgnoreCase(plugin.getConfig().getString("playtime.message", "actionbar"))) {
            Compat.actionBar(p, Text.legacy(Placeholders.apply(text.replace("{prefix}", ""), p, pairs)));
        }
        dev.tmdevelopment.flaretokens.action.Actions.sound(p, "sounds.receive");
    }

    /** Minutes left to the next reward (for %flaretokens_playtime_next%). */
    public int minutesLeft(UUID id) {
        State s = players.get(id);
        int every = Math.max(1, plugin.getConfig().getInt("playtime.every-minutes", 30));
        return s == null ? every : Math.max(1, every - s.minutes);
    }
}
