package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Text;
import org.bukkit.ChatColor;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Messages in a Discord channel through a webhook (config.yml discord): a timed sale or a booster for everyone starts,
 * a big shop purchase. Sent from one background thread, at most 20 waiting; the webhook address is never logged.
 */
public final class DiscordWebhook {

    /** Only real Discord webhook addresses. */
    private static final Pattern URL_OK = Pattern.compile(
            "https://(?:(?:canary|ptb)\\.)?discord(?:app)?\\.com/api/webhooks/\\d+/[A-Za-z0-9_\\-]+");

    private final FlareTokens plugin;
    private final ExecutorService sender = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(20), r -> {
        Thread t = new Thread(r, "FlareTokens-Discord");
        t.setDaemon(true);
        return t;
    }, new ThreadPoolExecutor.DiscardPolicy());
    private volatile boolean warnedUrl;
    private volatile long quietUntil;

    public DiscordWebhook(FlareTokens plugin) {
        this.plugin = plugin;
    }

    private String url() {
        if (!plugin.getConfig().getBoolean("discord.enabled", false)) return null;
        String u = plugin.getConfig().getString("discord.webhook-url", "");
        u = u == null ? "" : u.trim();
        if (u.isEmpty()) return null;
        if (!URL_OK.matcher(u).matches()) {
            if (!warnedUrl) plugin.getLogger().warning("discord.webhook-url is not a Discord webhook address (https://discord.com/api/webhooks/...).");
            warnedUrl = true;
            return null;
        }
        return u;
    }

    public void sale(int percent, String time, String shop) {
        if (!plugin.getConfig().getBoolean("discord.sale", true)) return;
        String key = shop == null || shop.equals("*") ? "discord.sale" : "discord.sale-shop";
        send(key, "{percent}", String.valueOf(percent), "{time}", time, "{shop}", shop == null ? "" : shop);
    }

    public void booster(String multiplier, String time) {
        if (!plugin.getConfig().getBoolean("discord.booster", true)) return;
        send("discord.booster", "{multiplier}", multiplier, "{time}", time);
    }

    public void purchase(String player, String product, long price) {
        long min = plugin.getConfig().getLong("discord.purchase-min", 0);
        if (min <= 0 || price < min) return;
        send("discord.purchase", "{player}", player, "{product}", product, "{price}", dev.tmdevelopment.flaretokens.util.Num.commas(price));
    }

    private void send(String langKey, String... pairs) {
        String url = url();
        if (url == null) return;
        String text = plugin.lang().raw(langKey);
        if (text == null || text.trim().isEmpty()) return;
        for (int i = 0; i + 1 < pairs.length; i += 2) text = text.replace(pairs[i], plain(pairs[i + 1]));
        text = plain(text.replace("{prefix}", ""));
        String json = "{\"username\":" + quote(plugin.getConfig().getString("discord.username", "FlareTokens"))
                + ",\"allowed_mentions\":{\"parse\":[]}"
                + ",\"embeds\":[{\"description\":" + quote(text) + ",\"color\":" + color() + "}]}";
        try {
            sender.execute(() -> post(url, json));
        } catch (RejectedExecutionException ignored) {
            // shutting down
        }
    }

    private void post(String url, String json) {
        if (System.currentTimeMillis() < quietUntil) return;
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("User-Agent", "FlareTokens/" + plugin.getDescription().getVersion());
            try (OutputStream out = c.getOutputStream()) {
                out.write(json.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code == 429) {
                quietUntil = System.currentTimeMillis() + 10_000;
            } else if (code == 401 || code == 404) {
                plugin.getLogger().warning("Discord refused the webhook (" + code + "): it was deleted or the address is wrong.");
            }
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in != null) while (in.read() >= 0) ;
            }
        } catch (Exception e) {
            plugin.getLogger().fine("Discord webhook: " + e.getClass().getSimpleName());
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public void shutdown() {
        sender.shutdown();
    }

    private int color() {
        String c = plugin.getConfig().getString("discord.color", "#B57BFF");
        try {
            return Integer.parseInt(c.trim().replace("#", ""), 16) & 0xFFFFFF;
        } catch (Exception e) {
            return 0xB57BFF;
        }
    }

    /** No colors and no Discord mentions (@everyone in a product name). */
    static String plain(String s) {
        if (s == null) return "";
        String t = ChatColor.stripColor(Text.legacy(s));
        return t == null ? "" : t.replace("@", "@​");
    }

    static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char ch : (s == null ? "" : s).toCharArray()) {
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
                    else sb.append(ch);
            }
        }
        return sb.append('"').toString();
    }
}
