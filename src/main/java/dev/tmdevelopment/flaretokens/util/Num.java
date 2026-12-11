package dev.tmdevelopment.flaretokens.util;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

public final class Num {
   private static final String SUFFIXES = "kMBTQ";
   private static String[] suffixes = new String[]{"k", "M", "B", "T", "Q"};

   private Num() {
   }

   public static void setSuffixes(List<String> list) {
      if (list != null && list.size() >= 5) {
         suffixes = list.subList(0, 5).toArray(new String[0]);
      }
   }

   private static String thousands = ",";

   /** The thousands separator of the amounts: "," "." " " "'" or "" (none). */
   public static void setThousands(String sep) {
      thousands = sep == null ? "," : sep;
   }

   /** The separator that fits a language: 1,000 in English, 1.000 in Italian, 1 000 in French. */
   public static String thousandsFor(String language) {
      String l = language == null ? "en" : language.toLowerCase(Locale.ROOT);
      switch (l) {
         case "it": case "de": case "es": case "pt": case "nl": case "id": case "tr": case "ro":
            return ".";
         case "fr": case "pl": case "ru": case "uk":
            return "\u00a0";
         default:
            return ",";
      }
   }

   public static String commas(long n) {
      String s = String.format(Locale.US, "%,d", n);
      return thousands.equals(",") ? s : s.replace(",", thousands);
   }

   public static String shortFormat(long n) {
      long abs = Math.abs(n);
      if (abs < 1000L) {
         return String.valueOf(n);
      } else {
         int exp = (int)(Math.log(abs) / Math.log(1000.0));
         if (exp > "kMBTQ".length()) {
            exp = "kMBTQ".length();
         }

         DecimalFormat f = new DecimalFormat("0.#", DecimalFormatSymbols.getInstance(Locale.US));
         String value = f.format(n / Math.pow(1000.0, exp));
         if (value.replace("-", "").equals("1000") && exp < "kMBTQ".length()) {
            exp++;
            value = f.format(n / Math.pow(1000.0, exp));
         }

         return value + suffixes[exp - 1];
      }
   }

   public static long parse(String s) {
      if (s == null) {
         return -1L;
      } else {
         String t = s.trim().replace(",", "").replace("_", "").replace("\u00a0", "").replace(" ", "").replace("'", "").toLowerCase(Locale.ROOT);
         // 1.000 / 1.000.000 written with dots as thousands (as the amounts are shown in some languages)
         if (t.matches("\\d{1,3}(\\.\\d{3})+")) {
            t = t.replace(".", "");
         }
         if (t.isEmpty()) {
            return -1L;
         } else {
            double mult = 1.0;
            char last = t.charAt(t.length() - 1);
            if (last == 'k') {
               mult = 1000.0;
            } else if (last == 'm') {
               mult = 1000000.0;
            } else if (last == 'b') {
               mult = 1.0E9;
            } else if (last == 't') {
               mult = 1.0E12;
            }

            if (mult > 1.0) {
               t = t.substring(0, t.length() - 1);
            }

            try {
               double v = Double.parseDouble(t) * mult;
               if (!Double.isNaN(v) && !Double.isInfinite(v) && !(v < 0.0) && !(v > 9.0E15)) {
                  double r = Math.floor(v);
                  return mult == 1.0 && r != v ? -1L : (long)r;
               } else {
                  return -1L;
               }
            } catch (NumberFormatException var9) {
               return -1L;
            }
         }
      }
   }

   public static long roll(String spec) {
      if (spec == null) {
         return 0L;
      } else {
         String t = spec.trim().toLowerCase(Locale.ROOT);
         int open = t.indexOf(40);
         int close = t.lastIndexOf(41);
         if (open >= 0 && close > open) {
            t = t.substring(open + 1, close);
         }

         String[] parts = t.split("[;\\-]|\\s+to\\s+");

         try {
            if (parts.length >= 2) {
               double a = Double.parseDouble(parts[0].trim());
               double b = Double.parseDouble(parts[1].trim());
               long min = (long)Math.ceil(Math.min(a, b));
               long max = (long)Math.floor(Math.max(a, b));
               return max < min ? min : ThreadLocalRandom.current().nextLong(min, max + 1L);
            } else {
               return Math.round(Double.parseDouble(t));
            }
         } catch (NumberFormatException var13) {
            return 0L;
         }
      }
   }

   public static int parseInt(String s, int def) {
      try {
         return Integer.parseInt(s.trim());
      } catch (Exception var3) {
         return def;
      }
   }

   public static double parseDouble(String s, double def) {
      try {
         return Double.parseDouble(s.trim());
      } catch (Exception var4) {
         return def;
      }
   }
}
