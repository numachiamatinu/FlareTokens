package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class UpdateChecker implements Listener {
   public static final String REPO = "numachiamatinu/FlareTokens";
   public static final String PAGE = "https://github.com/numachiamatinu/FlareTokens/releases/latest";
   private static final String API = "https://api.github.com/repos/numachiamatinu/FlareTokens/releases/latest";
   private static final long CACHE_MS = TimeUnit.HOURS.toMillis(6L);
   private static final long SHORT_MS = TimeUnit.MINUTES.toMillis(10L);
   private static final Pattern TAG = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"");
   private final FlareTokens plugin;
   private volatile String latest;
   private volatile long checkedAt;
   private volatile boolean failed;
   private boolean running;
   private final List<Consumer<UpdateChecker.State>> waiting = new ArrayList<>();
   private boolean announced;

   public UpdateChecker(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public boolean enabled() {
      return this.plugin.getConfig().getBoolean("update-check", true);
   }

   public String current() {
      return this.plugin.getDescription().getVersion();
   }

   public String latest() {
      return this.latest;
   }

   public void checkAtStartup() {
      if (this.enabled()) {
         this.check(
            false,
            state -> {
               if (state == UpdateChecker.State.AVAILABLE && !this.announced) {
                  this.announced = true;
                  this.plugin
                     .getLogger()
                     .info(
                        "A new version is available: "
                           + this.latest
                           + " (you have "
                           + this.current()
                           + "). Download: "
                           + "https://github.com/numachiamatinu/FlareTokens/releases/latest"
                     );
               }
            }
         );
      }
   }

   public void check(boolean fresh, Consumer<UpdateChecker.State> callback) {
      if (!this.enabled()) {
         callback.accept(UpdateChecker.State.OFF);
      } else {
         long maxAge = !fresh && !this.failed ? CACHE_MS : SHORT_MS;
         if (this.checkedAt > 0L && System.currentTimeMillis() - this.checkedAt < maxAge) {
            callback.accept(this.state());
         } else {
            synchronized (this.waiting) {
               this.waiting.add(callback);
               if (this.running) {
                  return;
               }

               this.running = true;
            }

            Sched.async(() -> {
               String found = null;

               try {
                  found = this.fetch();
               } catch (Throwable var3x) {
               }

               String result = found;
               if (this.plugin.isEnabled()) {
                  Sched.globalNext(() -> {
                     if (result != null) {
                        this.latest = result;
                        this.failed = false;
                     } else {
                        this.failed = true;
                     }

                     this.checkedAt = System.currentTimeMillis();
                     List<Consumer<UpdateChecker.State>> list;
                     synchronized (this.waiting) {
                        list = new ArrayList<>(this.waiting);
                        this.waiting.clear();
                        this.running = false;
                     }

                     UpdateChecker.State s = this.state();

                     for (Consumer<UpdateChecker.State> c : list) {
                        try {
                           c.accept(s);
                        } catch (Throwable var7) {
                           this.plugin.getLogger().warning("Update check: " + var7.getMessage());
                        }
                     }
                  });
               }
            });
         }
      }
   }

   private UpdateChecker.State state() {
      if (!this.failed && this.latest != null) {
         return newer(this.latest, this.current()) ? UpdateChecker.State.AVAILABLE : UpdateChecker.State.LATEST;
      } else {
         return UpdateChecker.State.FAILED;
      }
   }

   @EventHandler(
      priority = EventPriority.MONITOR
   )
   public void onJoin(PlayerJoinEvent e) {
      Player p = e.getPlayer();
      if (this.enabled() && p.hasPermission("flaretokens.admin")) {
         Sched.globalLater(
            60L,
            () -> {
               if (p.isOnline()) {
                  this.check(
                     false,
                     state -> {
                        if (state == UpdateChecker.State.AVAILABLE && p.isOnline()) {
                           this.plugin
                              .lang()
                              .send(p, "update.available", "{latest}", this.latest, "{url}", "https://github.com/numachiamatinu/FlareTokens/releases/latest");
                        }
                     }
                  );
               }
            }
         );
      }
   }

   private String fetch() throws Exception {
      HttpURLConnection con = (HttpURLConnection)new URL("https://api.github.com/repos/numachiamatinu/FlareTokens/releases/latest").openConnection();
      con.setConnectTimeout(5000);
      con.setReadTimeout(5000);
      con.setRequestProperty("Accept", "application/vnd.github+json");
      con.setRequestProperty("User-Agent", "TMDevelopment/FlareTokens/" + this.current());

      try {
         if (con.getResponseCode() != 200) {
            return null;
         } else {
            InputStream in = con.getInputStream();

            String tag;
            label158: {
               String var8;
               try {
                  ByteArrayOutputStream out = new ByteArrayOutputStream();
                  byte[] buf = new byte[8192];

                  int n;
                  while ((n = in.read(buf)) > 0 && out.size() < 524288) {
                     out.write(buf, 0, n);
                  }

                  Matcher m = TAG.matcher(new String(out.toByteArray(), StandardCharsets.UTF_8));
                  if (!m.find()) {
                     tag = null;
                     break label158;
                  }

                  tag = m.group(1).trim();
                  if (tag.startsWith("v") || tag.startsWith("V")) {
                     tag = tag.substring(1);
                  }

                  var8 = tag.matches("[0-9][0-9A-Za-z.+-]{0,39}") ? tag : null;
               } catch (Throwable var14) {
                  if (in != null) {
                     try {
                        in.close();
                     } catch (Throwable var13) {
                        var14.addSuppressed(var13);
                     }
                  }

                  throw var14;
               }

               if (in != null) {
                  in.close();
               }

               return var8;
            }

            if (in != null) {
               in.close();
            }

            return tag;
         }
      } finally {
         con.disconnect();
      }
   }

   public static boolean newer(String a, String b) {
      int[] x = numbers(a);
      int[] y = numbers(b);

      for (int i = 0; i < Math.max(x.length, y.length); i++) {
         int p = i < x.length ? x[i] : 0;
         int q = i < y.length ? y[i] : 0;
         if (p != q) {
            return p > q;
         }
      }

      return false;
   }

   private static int[] numbers(String v) {
      String s = v == null ? "" : v;
      int cut = s.indexOf(45);
      if (cut >= 0) {
         s = s.substring(0, cut);
      }

      cut = s.indexOf(43);
      if (cut >= 0) {
         s = s.substring(0, cut);
      }

      String[] parts = s.split("\\.");
      int[] out = new int[parts.length];

      for (int i = 0; i < parts.length; i++) {
         String d = parts[i].replaceAll("\\D.*$", "");

         try {
            out[i] = d.isEmpty() ? 0 : Integer.parseInt(d);
         } catch (NumberFormatException var8) {
            out[i] = 0;
         }
      }

      return out;
   }

   public static enum State {
      LATEST,
      AVAILABLE,
      FAILED,
      OFF;
   }
}
