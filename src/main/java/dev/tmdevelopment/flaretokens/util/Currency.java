package dev.tmdevelopment.flaretokens.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Currency {
   private static final Pattern LATIN = Pattern.compile("(?:(?<![/{%:(.\\w])|(?<=&[0-9a-fk-orA-FK-OR])|(?<=&#[0-9a-fA-F]{6}))(tokenurile|tokenului|tokenuri|tokenii|tokenul|tokeni|tokenów|tokenami|tokenach|tokeny|tokena|tokenlerin|tokenleri|tokenler|tokenin|tokens?)(?![\\w})])", 2 | 64);
   // the forms of one token (the rest is the plural): Romanian, Polish, Turkish
   private static final java.util.Set<String> ONE = new java.util.HashSet<>(java.util.Arrays.asList("token", "tokenul", "tokenului", "tokena", "tokenin"));
   private static final Pattern OTHER = Pattern.compile("(?iu)토큰|トークン|代币|токен[\\p{L}]*");
   private static String plural = "";
   private static String singular = "";
   private static String title = "";
   private static String command = "";
   private static final Pattern SLASH = Pattern.compile("(?<![\\w/])/tokens(?=[\\s\"'<&)\\],.]|$)");

   private static String symbol = "";
   private static boolean symbolBefore = false;
   private static final Pattern AMOUNT_WORD = Pattern.compile("(?<![\\d.,\\u00a0#])(\\d[\\d.,\\u00a0]*(?:[kMBTQ])?)((?:\\s|&[0-9a-fk-orA-FK-OR]|&#[0-9a-fA-F]{6})+)(tokenurile|tokenului|tokenuri|tokenii|tokenul|tokeni|tokenów|tokenami|tokenach|tokeny|tokena|tokenlerin|tokenleri|tokenler|tokenin|tokens?|토큰|トークン|代币|токен[\\p{L}]*)(?![\\w})])", 2 | 64);

   /** A symbol for the amounts ("100 ⛃" or "⛃ 100") in place of the word tokens next to a number; "" = off. */
   public static void symbol(String sym, boolean before) {
      symbol = sym == null ? "" : sym.trim();
      symbolBefore = before;
   }

   /** The first of command.aliases: the texts then show /coins instead of /tokens (both keep working). */
   public static void command(String alias) {
      command = alias == null ? "" : alias.trim().toLowerCase(Locale.ROOT).replaceAll("^/+", "");
      if (!command.matches("[a-z0-9_\\-]+")) {
         command = "";
      }
   }

   private Currency() {
   }

   private static final Pattern ONE_AMOUNT = Pattern.compile("(?<![\\d.,\\u00a0#])(1)((?:\\s|&[0-9a-fk-orA-FK-OR]|&#[0-9a-fA-F]{6}|</?[a-z]+>)+)(tokens|tokeni|tokenów|tokeny)(?![\\w})])", 2 | 64);

   /** "1 tokens" becomes "1 token" (also Romanian and Polish, and the singular of a custom currency name). */
   public static String one(String s) {
      if (s == null || s.indexOf('1') < 0) {
         return s;
      }

      Matcher m = (plural.isEmpty() ? ONE_AMOUNT
         : Pattern.compile("(?<![\\d.,\\u00a0#])(1)((?:\\s|&[0-9a-fk-orA-FK-OR]|&#[0-9a-fA-F]{6}|</?[a-z]+>)+)(" + Pattern.quote(plural) + ")(?![\\w})])", 2 | 64)).matcher(s);
      if (!m.find()) {
         return s;
      }

      StringBuffer out = new StringBuffer();
      do {
         String w = m.group(3);
         String one;
         if (!plural.isEmpty()) {
            one = match(w, false);
         } else {
            one = w.equals(w.toUpperCase(Locale.ROOT)) ? "TOKEN" : (Character.isUpperCase(w.charAt(0)) ? "Token" : "token");
         }
         m.appendReplacement(out, Matcher.quoteReplacement(m.group(1) + m.group(2) + one));
      } while (m.find());
      m.appendTail(out);
      return out.toString();
   }

   public static void set(String name, String one, String brand) {
      plural = name == null ? "" : name.trim();
      String o = one == null ? "" : one.trim();
      if (o.isEmpty() && !plural.isEmpty()) {
         o = plural.length() > 1 && plural.toLowerCase(Locale.ROOT).endsWith("s") ? plural.substring(0, plural.length() - 1) : plural;
      }

      singular = o;
      title = brand == null ? "" : brand.trim();
   }

   public static boolean active() {
      return !plural.isEmpty() || !title.isEmpty() || !command.isEmpty() || !symbol.isEmpty();
   }

   public static String plural() {
      return plural;
   }

   public static String singular() {
      return singular;
   }

   public static String title() {
      return title;
   }

   private static String match(String word, boolean many) {
      String name = many ? plural : singular;
      if (word.length() > 1 && word.equals(word.toUpperCase(Locale.ROOT))) {
         return name.toUpperCase(Locale.ROOT);
      } else {
         String out = name;
         if (name.equals(capital(name.toLowerCase(Locale.ROOT)))) {
            out = Character.isUpperCase(word.charAt(0)) ? name : name.toLowerCase(Locale.ROOT);
         }

         return out;
      }
   }

   private static String capital(String s) {
      return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
   }

   public static String rewrite(String s) {
      if (s != null && !s.isEmpty() && active()) {
         if (!title.isEmpty()) {
            s = s.replaceAll("(?i)FLARE TOKENS", Matcher.quoteReplacement(title));
         }

         if (!symbol.isEmpty()) {
            // "&f100 &7tokens" becomes "&f100 ⛃" (or "⛃ &f100"), before the word is renamed
            Matcher am = AMOUNT_WORD.matcher(s);
            StringBuffer out = new StringBuffer();
            while (am.find()) {
               String colors = am.group(2).replaceAll("\\s", "");
               String rep = symbolBefore ? symbol + " " + am.group(1) : am.group(1) + " " + colors + symbol;
               am.appendReplacement(out, Matcher.quoteReplacement(rep));
            }

            am.appendTail(out);
            s = out.toString();
         }

         if (!command.isEmpty() && s.contains("/tokens")) {
            s = SLASH.matcher(s).replaceAll("/" + command);
         }

         if (plural.isEmpty()) {
            return s;
         } else {
            Matcher m = LATIN.matcher(s);
            StringBuffer sb = new StringBuffer();

            while (m.find()) {
               String w = m.group(1);
               m.appendReplacement(sb, Matcher.quoteReplacement(match(w, !ONE.contains(w.toLowerCase(Locale.ROOT)))));
            }

            m.appendTail(sb);
            s = sb.toString();
            if (OTHER.matcher(s).find()) {
               s = OTHER.matcher(s).replaceAll(Matcher.quoteReplacement(plural));
            }

            return s;
         }
      } else {
         return s;
      }
   }
}
