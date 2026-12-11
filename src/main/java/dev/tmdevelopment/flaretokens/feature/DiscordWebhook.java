package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Text;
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
import java.util.concurrent.ThreadPoolExecutor.DiscardPolicy;
import java.util.regex.Pattern;
import org.bukkit.ChatColor;

public final class DiscordWebhook {
   private static final Pattern URL_OK = Pattern.compile(
      "https://(?:(?:canary|ptb)\\.)?discord(?:app)?\\.com/api/(?:v\\d+/)?webhooks/\\d+/[A-Za-z0-9_\\-]+(?:\\?thread_id=\\d+)?"
   );
   private final FlareTokens plugin;
   private final ExecutorService sender = new ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(20), r -> {
      Thread t = new Thread(r, "FlareTokens-Discord");
      t.setDaemon(true);
      return t;
   }, new DiscardPolicy());
   private volatile boolean warnedUrl;
   private volatile long quietUntil;

   public DiscordWebhook(FlareTokens plugin) {
      this.plugin = plugin;
   }

   private String url() {
      if (!this.plugin.getConfig().getBoolean("discord.enabled", false)) {
         return null;
      } else {
         String u = this.plugin.getConfig().getString("discord.webhook-url", "");
         u = u == null ? "" : u.trim();
         if (u.isEmpty()) {
            return null;
         } else if (!URL_OK.matcher(u).matches()) {
            if (!this.warnedUrl) {
               this.plugin.getLogger().warning("discord.webhook-url is not a Discord webhook address (https://discord.com/api/webhooks/...).");
            }

            this.warnedUrl = true;
            return null;
         } else {
            return u;
         }
      }
   }

   public void sale(int percent, String time, String shop) {
      if (this.plugin.getConfig().getBoolean("discord.sale", true)) {
         String key = shop != null && !shop.equals("*") ? "discord.sale-shop" : "discord.sale";
         this.send(key, "{percent}", String.valueOf(percent), "{time}", time, "{shop}", shop == null ? "" : shop);
      }
   }

   public void booster(String multiplier, String time) {
      if (this.plugin.getConfig().getBoolean("discord.booster", true)) {
         this.send("discord.booster", "{multiplier}", multiplier, "{time}", time);
      }
   }

   public void purchase(String player, String product, long price) {
      long min = this.plugin.getConfig().getLong("discord.purchase-min", 0L);
      if (min > 0L && price >= min) {
         this.send("discord.purchase", "{player}", player, "{product}", product, "{price}", Num.commas(price));
      }
   }

   private void send(String langKey, String... pairs) {
      String url = this.url();
      if (url != null) {
         String text = this.plugin.lang().raw(langKey);
         if (text != null && !text.trim().isEmpty()) {
            text = plain(text.replace("{prefix}", ""));

            for (int i = 0; i + 1 < pairs.length; i += 2) {
               text = text.replace(pairs[i], escape(plain(pairs[i + 1])));
            }

            String json = "{\"username\":"
               + quote(this.plugin.getConfig().getString("discord.username", "FlareTokens"))
               + ",\"allowed_mentions\":{\"parse\":[]},\"embeds\":[{\"description\":"
               + quote(text)
               + ",\"color\":"
               + this.color()
               + "}]}";

            try {
               this.sender.execute(() -> this.post(url, json));
            } catch (RejectedExecutionException var7) {
            }
         }
      }
   }

   private void post(String url, String json) {
      if (System.currentTimeMillis() >= this.quietUntil) {
         HttpURLConnection c = null;

         try {
            c = (HttpURLConnection)new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("User-Agent", "FlareTokens/" + this.plugin.getDescription().getVersion());
            OutputStream out = c.getOutputStream();

            try {
               out.write(json.getBytes(StandardCharsets.UTF_8));
            } catch (Throwable var18) {
               if (out != null) {
                  try {
                     out.close();
                  } catch (Throwable var16) {
                     var18.addSuppressed(var16);
                  }
               }

               throw var18;
            }

            if (out != null) {
               out.close();
            }

            int code = c.getResponseCode();
            if (code == 429) {
               this.quietUntil = System.currentTimeMillis() + 10000L;
            } else if (code == 401 || code == 404) {
               this.plugin.getLogger().warning("Discord refused the webhook (" + code + "): it was deleted or the address is wrong.");
            }

            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();

            try {
               if (in != null) {
                  while (in.read() >= 0) {
                  }
               }
            } catch (Throwable var17) {
               if (in != null) {
                  try {
                     in.close();
                  } catch (Throwable var15) {
                     var17.addSuppressed(var15);
                  }
               }

               throw var17;
            }

            if (in != null) {
               in.close();
            }
         } catch (Exception var19) {
            this.plugin.getLogger().fine("Discord webhook: " + var19.getClass().getSimpleName());
         } finally {
            if (c != null) {
               c.disconnect();
            }
         }
      }
   }

   public void shutdown() {
      this.sender.shutdown();
   }

   private int color() {
      String c = this.plugin.getConfig().getString("discord.color", "#B57BFF");

      try {
         return Integer.parseInt(c.trim().replace("#", ""), 16) & 16777215;
      } catch (Exception var3) {
         return 11893759;
      }
   }

   static String plain(String s) {
      if (s == null) {
         return "";
      } else {
         String t = ChatColor.stripColor(Text.legacy(s));
         return t == null ? "" : t.replace("@", "@\u200b");
      }
   }

   static String escape(String s) {
      StringBuilder sb = new StringBuilder(s.length() + 8);

      for (char ch : s.toCharArray()) {
         if ("\\*_~`|>".indexOf(ch) >= 0) {
            sb.append('\\');
         }

         sb.append(ch);
      }

      return sb.toString();
   }

   static String quote(String s) {
      StringBuilder sb = new StringBuilder("\"");

      for (char ch : (s == null ? "" : s).toCharArray()) {
         switch (ch) {
            case '\t':
               sb.append("\\t");
               break;
            case '\n':
               sb.append("\\n");
            case '\r':
               break;
            case '"':
               sb.append("\\\"");
               break;
            case '\\':
               sb.append("\\\\");
               break;
            default:
               if (ch < ' ') {
                  sb.append(String.format("\\u%04x", Integer.valueOf(ch)));
               } else {
                  sb.append(ch);
               }
         }
      }

      return sb.append('"').toString();
   }
}
