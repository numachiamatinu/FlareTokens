package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.configuration.ConfigurationSection;

public final class DynamicPrices {
   private final FlareTokens plugin;
   private final Map<String, double[]> demand = new ConcurrentHashMap<>();

   public DynamicPrices(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public static DynamicPrices.Rule parse(ConfigurationSection s) {
      if (s != null && s.getBoolean("enabled", true)) {
         DynamicPrices.Rule r = new DynamicPrices.Rule();
         List<String> modes = new ArrayList<>();
         if (s.isList("mode")) {
            modes.addAll(s.getStringList("mode"));
         } else {
            modes.add(s.getString("mode", "demand"));
         }

         for (String m : modes) {
            String mx = m.trim().toLowerCase(Locale.ROOT);
            switch (mx) {
               case "demand":
                  r.demand = true;
                  break;
               case "random":
               case "market":
                  r.random = true;
                  break;
               case "schedule":
               case "time":
                  r.schedule = true;
            }
         }

         if (s.isList("windows")) {
            r.schedule = true;
         }

         if (!r.demand && !r.random && !r.schedule) {
            return null;
         } else {
            r.min = Math.max(1.0, s.getDouble("min", 50.0));
            r.max = Math.max(r.min, s.getDouble("max", 200.0));
            r.step = Math.max(0.0, s.getDouble("step", 3.0));
            r.recover = Math.max(0.0, s.getDouble("recover", 2.0));
            r.recoverEvery = Math.max(1000L, duration(s.getString("recover-every", "10m")));
            r.changeEvery = Math.max(60000L, duration(s.getString("change-every", "1h")));
            r.swing = Math.max(0.0, s.getDouble("swing", 20.0));

            for (Map<?, ?> m : s.getMapList("windows")) {
               DynamicPrices.Window w = new DynamicPrices.Window();
               Object days = m.get("days");
               if (days != null) {
                  w.days = EnumSet.noneOf(DayOfWeek.class);

                  for (String d : String.valueOf(days).replace("[", "").replace("]", "").split("[,\\s]+")) {
                     DayOfWeek day = day(d);
                     if (day != null) {
                        w.days.add(day);
                     }
                  }
               }

               w.from = time(m.get("from"), LocalTime.MIN);
               w.to = time(m.get("to"), LocalTime.MAX);
               Object pct = m.get("percent");

               try {
                  w.percent = pct == null ? 0.0 : Double.parseDouble(String.valueOf(pct).replace("%", "").replace("+", "").trim());
               } catch (NumberFormatException var13) {
                  w.percent = 0.0;
               }

               r.windows.add(w);
            }

            return r;
         }
      } else {
         return null;
      }
   }

   private static DayOfWeek day(String d) {
      String x = d.trim().toLowerCase(Locale.ROOT);
      if (x.length() < 3) {
         return null;
      } else {
         for (DayOfWeek w : DayOfWeek.values()) {
            if (w.name().toLowerCase(Locale.ROOT).startsWith(x.substring(0, 3))) {
               return w;
            }
         }

         return null;
      }
   }

   private static LocalTime time(Object o, LocalTime def) {
      if (o == null) {
         return def;
      } else {
         try {
            return LocalTime.parse(String.valueOf(o).trim().length() == 4 ? "0" + String.valueOf(o).trim() : String.valueOf(o).trim());
         } catch (Exception var3) {
            return def;
         }
      }
   }

   static long duration(String text) {
      if (text == null) {
         return 600000L;
      } else {
         String t = text.trim().toLowerCase(Locale.ROOT);

         try {
            long n = Long.parseLong(t.replaceAll("[^0-9]", ""));
            if (t.endsWith("d")) {
               return n * 86400000L;
            } else if (t.endsWith("h")) {
               return n * 3600000L;
            } else {
               return t.endsWith("m") ? n * 60000L : n * 1000L;
            }
         } catch (NumberFormatException var4) {
            return 600000L;
         }
      }
   }

   public double change(String ref, DynamicPrices.Rule r) {
      double pct = 0.0;
      if (r.demand) {
         pct += this.demandNow(ref, r);
      }

      if (r.random) {
         long bucket = System.currentTimeMillis() / r.changeEvery;
         double x = new Random(ref.hashCode() * 31L + bucket * 7919L).nextDouble() * 2.0 - 1.0;
         pct += x * r.swing;
      }

      if (r.schedule) {
         LocalDateTime now = LocalDateTime.now();

         for (DynamicPrices.Window w : r.windows) {
            if (w.days.contains(now.getDayOfWeek())) {
               LocalTime t = now.toLocalTime();
               boolean in = !w.from.isAfter(w.to) ? !t.isBefore(w.from) && !t.isAfter(w.to) : !t.isBefore(w.from) || !t.isAfter(w.to);
               if (in) {
                  pct += w.percent;
               }
            }
         }
      }

      double total = Math.max(r.min, Math.min(r.max, 100.0 + pct));
      return total - 100.0;
   }

   public long price(String ref, DynamicPrices.Rule r, long base) {
      return r != null && base > 0L ? Math.max(1L, Math.round(base * (100.0 + this.change(ref, r)) / 100.0)) : base;
   }

   public static String trend(double change) {
      return change >= 1.0 ? "▲" : (change <= -1.0 ? "▼" : "▬");
   }

   public String nextChange(DynamicPrices.Rule r) {
      if (r != null && r.random) {
         long left = r.changeEvery - System.currentTimeMillis() % r.changeEvery;
         return Sales.format(left);
      } else {
         return "";
      }
   }

   private double demandNow(String ref, DynamicPrices.Rule r) {
      double[] d = this.demand.get(ref);
      if (d == null) {
         return 0.0;
      } else {
         double back = r.recover * Math.max(0.0, System.currentTimeMillis() - d[1]) / r.recoverEvery;
         return Math.max(0.0, d[0] - back);
      }
   }

   public void bought(String ref, DynamicPrices.Rule r) {
      if (r != null && r.demand) {
         double now = Math.min(r.max - 100.0, this.demandNow(ref, r) + r.step);
         long time = System.currentTimeMillis();
         this.demand.put(ref, new double[]{now, time});
         this.plugin.tokens().meta("dyn-" + ref, now + "|" + time);
      }
   }

   public void load(String ref, DynamicPrices.Rule r, Runnable done) {
      if (r != null && r.demand) {
         this.plugin.tokens().meta("dyn-" + ref).whenComplete((text, error) -> {
            if (error == null && text != null) {
               try {
                  String[] p = text.split("\\|");
                  double pct = Double.parseDouble(p[0]);
                  long time = Long.parseLong(p[1]);
                  double[] old = this.demand.get(ref);
                  if (old == null || old[1] < time) {
                     this.demand.put(ref, new double[]{pct, time});
                  }
               } catch (RuntimeException var11) {
               }

               if (done != null) {
                  done.run();
               }
            }
         });
      }
   }

   public static final class Rule {
      boolean demand;
      boolean random;
      boolean schedule;
      double min = 50.0;
      double max = 200.0;
      double step = 3.0;
      double recover = 2.0;
      long recoverEvery = 600000L;
      long changeEvery = 3600000L;
      double swing = 20.0;
      final List<DynamicPrices.Window> windows = new ArrayList<>();
   }

   private static final class Window {
      Set<DayOfWeek> days = EnumSet.allOf(DayOfWeek.class);
      LocalTime from = LocalTime.MIN;
      LocalTime to = LocalTime.MAX;
      double percent;

      private Window() {
      }
   }
}
