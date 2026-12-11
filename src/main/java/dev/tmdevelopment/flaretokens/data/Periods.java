package dev.tmdevelopment.flaretokens.data;

import java.time.LocalDate;
import java.time.temporal.IsoFields;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class Periods {
   private Periods() {
   }

   static String day(LocalDate d) {
      return "d" + d;
   }

   static String week(LocalDate d) {
      return "w" + d.get(IsoFields.WEEK_BASED_YEAR) + "-" + String.format(Locale.ROOT, "%02d", d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
   }

   static String month(LocalDate d) {
      return "m" + d.getYear() + "-" + String.format(Locale.ROOT, "%02d", d.getMonthValue());
   }

   static String year(LocalDate d) {
      return "y" + d.getYear();
   }

   /** Earnings of every time (since this was added). */
   static final String ALL = "all";

   public static String[] now() {
      LocalDate d = LocalDate.now();
      return new String[]{day(d), week(d), month(d), year(d), ALL};
   }

   /** Every ranking of earnings a board can show. */
   public static final String[] KINDS = {"daily", "yesterday", "weekly", "last-week", "monthly", "last-month", "yearly", "last-year", "alltime"};

   public static String key(String kind) {
      LocalDate d = LocalDate.now();
      String var2 = kind == null ? "" : kind.toLowerCase(Locale.ROOT);
      switch (var2) {
         case "daily":
         case "day":
         case "today":
            return day(d);
         case "weekly":
         case "week":
            return week(d);
         case "monthly":
         case "month":
            return month(d);
         case "yesterday":
            return day(d.minusDays(1L));
         case "last-week":
         case "lastweek":
            return week(d.minusWeeks(1L));
         case "last-month":
         case "lastmonth":
            return month(d.minusMonths(1L));
         case "yearly":
         case "year":
            return year(d);
         case "last-year":
         case "lastyear":
            return year(d.minusYears(1L));
         case "alltime":
         case "all":
            return ALL;
         default:
            return null;
      }
   }

   public static String kind(String text) {
      String var1 = text == null ? "" : text.toLowerCase(Locale.ROOT);
      switch (var1) {
         case "daily":
         case "day":
         case "today":
            return "daily";
         case "weekly":
         case "week":
            return "weekly";
         case "monthly":
         case "month":
            return "monthly";
         case "yesterday":
            return "yesterday";
         case "last-week":
         case "lastweek":
            return "last-week";
         case "last-month":
         case "lastmonth":
            return "last-month";
         case "yearly":
         case "year":
            return "yearly";
         case "last-year":
         case "lastyear":
            return "last-year";
         case "alltime":
         case "all-time":
            return "alltime";
         default:
            return null;
      }
   }

   public static Set<String> keep() {
      LocalDate d = LocalDate.now();
      Set<String> out = new HashSet<>();
      out.add(day(d));
      out.add(day(d.minusDays(1L)));
      out.add(week(d));
      out.add(week(d.minusWeeks(1L)));
      out.add(month(d));
      out.add(month(d.minusMonths(1L)));
      out.add(year(d));
      out.add(year(d.minusYears(1L)));
      out.add(ALL);
      return out;
   }
}
