package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.menu.MenuItem;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Sales {
   private final FlareTokens plugin;
   private volatile int percent;
   private volatile long until;
   private volatile String scope = "*";
   private volatile String id;
   private volatile long length;
   private Sched.Task task;
   private int polls;

   public Sales(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public void start() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.read(false);
      this.task = Sched.timer(40L, 40L, () -> {
         if (this.id != null && System.currentTimeMillis() >= this.until) {
            this.expired();
         } else {
            if (this.plugin.tokens().storage().shared() && ++this.polls % 2 == 0) {
               this.read(true);
            }
         }
      });
   }

   public void stop() {
      if (this.task != null) {
         this.task.cancel();
      }

      this.task = null;
   }

   private void read(boolean announce) {
      this.plugin.tokens().meta("sale").thenAccept(v -> {
         String oldId = this.id;
         this.parse(v);
         if (announce) {
            if (this.id != null && !this.id.equals(oldId)) {
               this.announce("sale.started");
               this.plugin.menus().renderAll();
            } else if (this.id == null && oldId != null) {
               Lang.broadcast(Placeholders.apply(this.plugin.lang().raw("sale.ended"), null));
               this.plugin.menus().renderAll();
            }
         }
      });
   }

   private void parse(String v) {
      if (v != null && !v.isEmpty()) {
         String[] f = v.split("\\|", 4);

         try {
            long u = Long.parseLong(f[2]);
            if (u <= System.currentTimeMillis()) {
               this.id = null;
               this.percent = 0;
               return;
            }

            this.id = f[0];
            this.length = lengthOf(f[0]);
            this.percent = Math.max(0, Math.min(100, Integer.parseInt(f[1])));
            this.until = u;
            this.scope = f.length > 3 && !f[3].isEmpty() ? f[3] : "*";
         } catch (Exception var5) {
            this.id = null;
            this.percent = 0;
         }
      } else {
         this.id = null;
         this.percent = 0;
      }
   }

   public void begin(int pct, long millis, String shop) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return;
      }
      this.length = Math.max(0L, millis);
      this.id = UUID.randomUUID().toString().substring(0, 8) + "." + this.length;
      this.percent = Math.max(1, Math.min(100, pct));
      this.until = System.currentTimeMillis() + millis;
      this.scope = shop != null && !shop.isEmpty() ? shop.toLowerCase(Locale.ROOT) : "*";
      this.plugin.tokens().meta("sale", this.id + "|" + this.percent + "|" + this.until + "|" + this.scope);
      this.announce("sale.started");
      this.plugin.discord().sale(this.percent, format(this.length), this.scope);
      this.plugin.menus().renderAll();
   }

   public void end(boolean announce) {
      if (dev.tmdevelopment.flaretokens.feature.Showcase.denyActor()) {
         return;
      }
      if (this.id != null) {
         this.id = null;
         this.percent = 0;
         this.plugin.tokens().meta("sale", null);
         if (announce) {
            Lang.broadcast(Placeholders.apply(this.plugin.lang().raw("sale.ended"), null));
         }

         this.plugin.menus().renderAll();
      }
   }

   private void expired() {
      String old = this.id;
      this.id = null;
      this.percent = 0;
      Lang.broadcast(Placeholders.apply(this.plugin.lang().raw("sale.ended"), null));
      this.plugin.menus().renderAll();
      this.plugin.tokens().meta("sale").thenAccept(v -> {
         if (v != null && v.startsWith(old + "|")) {
            this.plugin.tokens().meta("sale", null);
         }
      });
   }

   private void announce(String key) {
      String text = this.plugin.lang().raw(key);
      if (text != null && !text.isEmpty()) {
         Lang.broadcast(
            Placeholders.apply(
               text,
               null,
               "{percent}",
               String.valueOf(this.percent),
               "{time}",
               this.length > 0L ? format(this.length) : this.timeLeft(),
               "{shop}",
               this.scope.equals("*") ? this.plugin.lang().raw("sale.every-shop") : this.scope
            )
         );
      }
   }

   static long lengthOf(String id) {
      int dot = id == null ? -1 : id.lastIndexOf(46);
      if (dot < 0) {
         return 0L;
      } else {
         try {
            return Math.max(0L, Long.parseLong(id.substring(dot + 1)));
         } catch (NumberFormatException var3) {
            return 0L;
         }
      }
   }

   public boolean active() {
      return this.id != null && System.currentTimeMillis() < this.until;
   }

   public int percent(String shop) {
      if (!this.active()) {
         return 0;
      } else {
         return !this.scope.equals("*") && !this.scope.equalsIgnoreCase(shop) ? 0 : this.percent;
      }
   }

   public long price(String shop, MenuItem.Product p) {
      if (p == null) {
         return 0L;
      } else {
         long base = p.dynamic() == null ? p.price() : this.plugin.prices().price(p.ref(), p.dynamic(), p.price());
         if (!p.sale()) {
            return base;
         } else {
            int pct = this.percent(shop);
            return pct <= 0 ? base : Math.max(0L, base - Math.round(base * pct / 100.0));
         }
      }
   }

   public String scope() {
      return this.scope;
   }

   public int percentNow() {
      return this.active() ? this.percent : 0;
   }

   public String timeLeft() {
      return !this.active() ? "-" : format(this.until - System.currentTimeMillis());
   }

   public static String format(long ms) {
      long s = Math.max(1L, (Math.max(0L, ms) + 999L) / 1000L);
      if (s < 58L) {
         return s + "s";
      } else if (s < 600L) {
         long m = s / 60L;
         long rest = s % 60L;
         if (rest >= 58L) {
            return m + 1L + "m";
         } else {
            return rest == 0L ? m + "m" : m + "m " + rest + "s";
         }
      } else {
         long mins = (s + 59L) / 60L;
         long d = mins / 1440L;
         long h = mins % 1440L / 60L;
         long m = mins % 60L;
         if (d > 0L) {
            return h > 0L ? d + "d " + h + "h" : d + "d";
         } else if (h > 0L) {
            return m > 0L ? h + "h " + m + "m" : h + "h";
         } else {
            return m + "m";
         }
      }
   }

   public static long duration(String text) {
      if (text == null) {
         return -1L;
      } else {
         Matcher m = Pattern.compile("(\\d+)\\s*([dhms])").matcher(text.toLowerCase(Locale.ROOT));
         long total = 0L;
         boolean any = false;

         while (m.find()) {
            any = true;
            long n = Long.parseLong(m.group(1));
            String var7 = m.group(2);
            switch (var7) {
               case "d":
                  total += n * 86400000L;
                  break;
               case "h":
                  total += n * 3600000L;
                  break;
               case "m":
                  total += n * 60000L;
                  break;
               default:
                  total += n * 1000L;
            }
         }

         return any && total > 0L ? total : -1L;
      }
   }
}
