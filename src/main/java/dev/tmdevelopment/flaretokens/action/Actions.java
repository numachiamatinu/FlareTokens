package dev.tmdevelopment.flaretokens.action;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.feature.Boosters;
import dev.tmdevelopment.flaretokens.feature.Sales;
import dev.tmdevelopment.flaretokens.hook.VaultHook;
import dev.tmdevelopment.flaretokens.menu.MenuSession;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Text;
import dev.tmdevelopment.flaretokens.util.Ver;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.entity.Player;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public final class Actions {
   private static final Pattern TAG = Pattern.compile("^\\s*\\[([^\\]]+)]\\s?(.*)$", 32);
   private static final Pattern KV = Pattern.compile("(\\w+)=(\"[^\"]*\"|'[^']*'|\\S+)");
   private static final Pattern OLD_PERMISSION = Pattern.compile("(?i)\\[?(require|check)\\((!)?permission,(.*?)\\)]?");
   private static final Pattern OLD_EXPRESSION_1 = Pattern.compile("(?i)\\[?(require|check)\\(expression;(.*?);(.*?);(.*?)\\)]?");
   private static final Pattern OLD_EXPRESSION_2 = Pattern.compile("(?i)\\[?(require|check)\\(expression\\)]?\\s*(\\S*) (\\S*) (\\S*)");
   private static final Pattern OLD_MONEY_1 = Pattern.compile("(?i)\\[?(require|check)\\(money;(.*?)\\)]?");
   private static final Pattern OLD_MONEY_2 = Pattern.compile("(?i)\\[?(require|check)\\(money\\)]?\\s*amount=(\\S+)(\\s+remove=(\\S+))?");
   private static final Pattern OLD_TOKENS = Pattern.compile("(?i)\\[?(require|check)\\(tokens;(.*?)\\)]?");
   private static final Set<String> warned = Collections.synchronizedSet(new HashSet<>());

   private Actions() {
   }

   public static void run(Player p, List<String> lines, Actions.Context ctx) {
      if (lines != null && !lines.isEmpty() && p != null) {
         run(p, compile(lines), 0, ctx);
      }
   }

   private static void run(Player p, List<Actions.Step> steps, int from, Actions.Context ctx) {
      for (int i = from; i < steps.size(); i++) {
         Actions.Step s = steps.get(i);
         if (s.delay > 0L) {
            int next = i + 1;
            Sched.later(p, s.delay, () -> {
               if (p.isOnline()) {
                  run(p, steps, next, ctx);
               }
            });
            return;
         }

         if (s.block == null) {
            if (isCondition(s.line)) {
               if (!condition(p, s.line, ctx, true)) {
                  return;
               }
            } else {
               Long tokenPrice = tokenBuy(p, s.line, ctx);
               if (tokenPrice != null) {
                  int next = i + 1;
                  long price = tokenPrice;
                  FlareTokens plugin = FlareTokens.get();
                  plugin.tokens()
                     .spend(
                        p,
                        price,
                        ctx == null ? "action" : ctx.cause,
                        paid -> {
                           if (p.isOnline()) {
                              if (!paid) {
                                 long has = plugin.tokens().balance(p.getUniqueId());
                                 plugin.lang()
                                    .send(
                                       p,
                                       "shop.not-enough",
                                       "{price}",
                                       Num.commas(price),
                                       "{amount}",
                                       Num.commas(price),
                                       "{missing}",
                                       Num.commas(Math.max(0L, price - has))
                                    );
                                 sound(p, "sounds.error");
                              } else {
                                 run(p, steps, next, ctx);
                              }
                           }
                        }
                     );
                  return;
               }

               if (action(p, s.line, ctx) == Actions.State.STOP) {
                  return;
               }
            }
         } else {
            boolean ok = true;

            for (String c : s.block.conditions) {
               if (!condition(p, c, ctx, true)) {
                  ok = false;
                  break;
               }
            }

            List<String> branch = ok ? s.block.then : s.block.otherwise;
            if (!branch.isEmpty()) {
               run(p, compile(branch), 0, ctx);
            }
         }
      }
   }

   public static boolean check(Player p, List<String> conditions, Actions.Context ctx) {
      if (conditions == null) {
         return true;
      } else {
         for (String c : conditions) {
            if (!condition(p, c, ctx)) {
               return false;
            }
         }

         return true;
      }
   }

   private static List<Actions.Step> compile(List<String> lines) {
      List<Actions.Step> out = new ArrayList<>();

      for (int i = 0; i < lines.size(); i++) {
         String line = lines.get(i) == null ? "" : lines.get(i).trim();
         if (!line.isEmpty()) {
            if (!line.equalsIgnoreCase("if")) {
               Matcher m = TAG.matcher(line);
               if (m.find() && m.group(1).trim().equalsIgnoreCase("delay")) {
                  Actions.Step s = new Actions.Step();
                  s.delay = Math.max(1, Num.parseInt(m.group(2), 20));
                  out.add(s);
               } else {
                  Actions.Step s = new Actions.Step();
                  s.line = line;
                  out.add(s);
               }
            } else {
               Actions.Block b = new Actions.Block();
               int depth = 0;
               int mode = 0;
               i++;

               for (; i < lines.size(); i++) {
                  String l = lines.get(i) == null ? "" : lines.get(i).trim();
                  if (l.equalsIgnoreCase("if")) {
                     depth++;
                  }

                  if (depth == 0 && mode == 0 && l.equalsIgnoreCase("do")) {
                     mode = 1;
                  } else if (depth == 0 && mode == 1 && l.equalsIgnoreCase("else")) {
                     mode = 2;
                  } else {
                     if (l.equalsIgnoreCase("end")) {
                        if (depth == 0) {
                           break;
                        }

                        depth--;
                     }

                     (mode == 0 ? b.conditions : (mode == 1 ? b.then : b.otherwise)).add(l);
                  }
               }

               Actions.Step s = new Actions.Step();
               s.block = b;
               out.add(s);
            }
         }
      }

      return out;
   }

   private static boolean isCondition(String line) {
      String l = line.toLowerCase(Locale.ROOT);
      if (!l.startsWith("check(") && !l.startsWith("require(") && !l.startsWith("[check(") && !l.startsWith("[require(")) {
         Matcher m = TAG.matcher(line);
         if (!m.find()) {
            return false;
         } else {
            String t = m.group(1).trim().toLowerCase(Locale.ROOT);
            if (t.startsWith("!")) {
               t = t.substring(1);
            }

            return t.equals("has_tokens")
               || t.equals("has_money")
               || t.equals("has_permission")
               || t.equals("permission")
               || t.equals("expression")
               || t.equals("check")
               || t.equals("enabled");
         }
      } else {
         return true;
      }
   }

   private static Long tokenBuy(Player p, String raw, Actions.Context ctx) {
      Matcher m = TAG.matcher(raw);
      if (!m.find()) {
         return null;
      } else {
         String lower = m.group(1).trim().toLowerCase(Locale.ROOT);
         if (!lower.startsWith("buy")) {
            return null;
         } else {
            String currency = lower.contains("(")
               ? lower.substring(lower.indexOf(40) + 1, lower.lastIndexOf(41) < 0 ? lower.length() : lower.lastIndexOf(41))
               : "tokens";
            if (!currency.equals("tokens") && !currency.equals("token")) {
               return null;
            } else {
               long price = Num.parse(resolve(p, m.group(2), ctx).trim());
               return price < 0L ? null : price;
            }
         }
      }
   }

   public static boolean condition(Player p, String raw, Actions.Context ctx) {
      return condition(p, raw, ctx, false);
   }

   public static boolean condition(Player p, String raw, Actions.Context ctx, boolean charge) {
      String line = resolve(p, raw, ctx).trim();
      Matcher m;
      if ((m = OLD_PERMISSION.matcher(line)).find()) {
         boolean has = p.hasPermission(m.group(3).trim());
         return m.group(2) != null ? !has : has;
      } else if ((m = OLD_EXPRESSION_1.matcher(line)).find()) {
         return compare(m.group(2).trim(), m.group(3).trim(), m.group(4).trim());
      } else if ((m = OLD_EXPRESSION_2.matcher(line)).find()) {
         return compare(m.group(2).trim(), m.group(3).trim(), m.group(4).trim());
      } else if ((m = OLD_MONEY_2.matcher(line)).find()) {
         double amount = Num.parseDouble(m.group(2), 0.0);
         if (!VaultHook.has(p, amount)) {
            return false;
         } else {
            return charge && m.group(4) != null && Boolean.parseBoolean(m.group(4)) ? VaultHook.take(p, amount) : true;
         }
      } else if ((m = OLD_MONEY_1.matcher(line)).find()) {
         return VaultHook.has(p, Num.parseDouble(m.group(2), 0.0));
      } else if ((m = OLD_TOKENS.matcher(line)).find()) {
         return FlareTokens.get().tokens().balance(p.getUniqueId()) >= Num.parse(m.group(2));
      } else if (line.toLowerCase(Locale.ROOT).contains("javascript")) {
         warnOnce("javascript", "check(javascript,...) is not supported anymore (Java removed its JavaScript engine). Use check(expression;a;op;b).");
         return true;
      } else {
         m = TAG.matcher(line);
         if (!m.find()) {
            return true;
         } else {
            String tag = m.group(1).trim().toLowerCase(Locale.ROOT);
            String arg = m.group(2).trim();
            boolean not = tag.startsWith("!");
            if (not) {
               tag = tag.substring(1);
            }

            boolean result;
            switch (tag) {
               case "has_tokens":
                  result = FlareTokens.get().tokens().balance(p.getUniqueId()) >= Math.max(0L, Num.parse(arg));
                  break;
               case "has_money":
                  result = VaultHook.has(p, Num.parseDouble(arg, 0.0));
                  break;
               case "has_permission":
               case "permission":
                  result = p.hasPermission(arg);
                  break;
               case "enabled":
                  result = enabled(arg);
                  break;
               case "expression":
               case "check":
                  String[] parts = arg.split("\\s+");
                  result = parts.length >= 3 && compare(parts[0], parts[1], join(parts, 2));
                  break;
               default:
                  return true;
            }

            return not != result;
         }
      }
   }

   private static boolean enabled(String what) {
      FlareTokens plugin = FlareTokens.get();
      String var2 = what.trim().toLowerCase(Locale.ROOT);
      switch (var2) {
         case "daily":
            return plugin.daily().enabled();
         case "playtime":
            return plugin.playtime().enabled();
         case "exchange":
            return plugin.getConfig().getBoolean("exchange.enabled", false);
         case "booster":
         case "boosters":
            return plugin.getConfig().getBoolean("booster.enabled", true);
         case "paytoggle":
            return plugin.getConfig().getBoolean("pay.allow-toggle", false);
         case "drops":
            return plugin.drops().enabled();
         case "quests":
         case "missions":
            return plugin.quests().enabled();
         case "season":
         case "seasons":
            return plugin.seasons().enabled();
         default:
            return false;
      }
   }

   private static String join(String[] parts, int from) {
      StringBuilder sb = new StringBuilder();

      for (int i = from; i < parts.length; i++) {
         if (i > from) {
            sb.append(' ');
         }

         sb.append(parts[i]);
      }

      return sb.toString();
   }

   private static boolean compare(String a, String op, String b) {
      String pa = Text.plain(a).replace(",", "");
      String pb = Text.plain(b).replace(",", "");
      switch (op) {
         case "==":
         case "=":
            return number(pa) != null && number(pb) != null ? number(pa).compareTo(number(pb)) == 0 : pa.equals(pb);
         case "!=":
            return number(pa) != null && number(pb) != null ? number(pa).compareTo(number(pb)) != 0 : !pa.equals(pb);
         case "equalsignorecase":
            return pa.equalsIgnoreCase(pb);
         default:
            BigDecimal x = number(pa);
            BigDecimal y = number(pb);
            if (x != null && y != null) {
               int c = x.compareTo(y);
               switch (op) {
                  case ">":
                     return c > 0;
                  case "<":
                     return c < 0;
                  case ">=":
                     return c >= 0;
                  case "<=":
                     return c <= 0;
                  default:
                     warnOnce("op:" + op, "Unknown operator '" + op + "' in a check (use == != > < >= <=).");
                     return false;
               }
            } else {
               return false;
            }
      }
   }

   private static BigDecimal number(String s) {
      try {
         return new BigDecimal(s.trim());
      } catch (Exception var2) {
         return null;
      }
   }

   private static String resolve(Player p, String s, Actions.Context ctx) {
      return Placeholders.apply(s, p, ctx == null ? new String[0] : ctx.pairs);
   }

   private static Actions.State action(Player p, String raw, Actions.Context ctx) {
      Matcher m = TAG.matcher(raw);
      if (!m.find()) {
         warnOnce("noTag:" + raw, "Action without [type]: '" + raw + "' (example: \"[CONSOLE] say hi\").");
         return Actions.State.NEXT;
      } else {
         String tag = m.group(1).trim();
         String lower = tag.toLowerCase(Locale.ROOT);
         String arg = m.group(2);
         FlareTokens plugin = FlareTokens.get();
         String cause = ctx == null ? "action" : ctx.cause;
         if (p != null && dev.tmdevelopment.flaretokens.feature.Showcase.in(p)) {
            if (lower.startsWith("buy")) {
               dev.tmdevelopment.flaretokens.feature.Showcase.deny(p);
               return Actions.State.STOP;
            }
            if (dev.tmdevelopment.flaretokens.feature.Showcase.skipped(lower)) {
               dev.tmdevelopment.flaretokens.feature.Showcase.skippedNotice(p);
               return Actions.State.NEXT;
            }
         }
         if (lower.startsWith("buy")) {
            String currency = lower.contains("(")
               ? lower.substring(lower.indexOf(40) + 1, lower.lastIndexOf(41) < 0 ? lower.length() : lower.lastIndexOf(41))
               : "tokens";
            String value = resolve(p, arg, ctx).trim();
            if (currency.equals("money")) {
               double price = Num.parseDouble(value, -1.0);
               if (price < 0.0) {
                  return bad(raw);
               } else if (!VaultHook.available()) {
                  warnOnce("vault", "[buy(money)] needs Vault and an economy plugin.");
                  return Actions.State.STOP;
               } else if (VaultHook.has(p, price) && VaultHook.take(p, price)) {
                  return Actions.State.NEXT;
               } else {
                  plugin.lang().send(p, "shop.not-enough-money", "{price}", VaultHook.format(price), "{amount}", value);
                  sound(p, "sounds.error");
                  return Actions.State.STOP;
               }
            } else if (!currency.equals("tokens") && !currency.equals("token")) {
               warnOnce("buy:" + currency, "[buy(" + currency + ")] is not supported: use [buy(tokens)] or [buy(money)].");
               return Actions.State.STOP;
            } else {
               long price = Num.parse(value);
               if (price < 0L) {
                  return bad(raw);
               } else if (!plugin.tokens().spend(p, price, cause)) {
                  long has = plugin.tokens().balance(p.getUniqueId());
                  plugin.lang()
                     .send(
                        p, "shop.not-enough", "{price}", Num.commas(price), "{amount}", Num.commas(price), "{missing}", Num.commas(Math.max(0L, price - has))
                     );
                  sound(p, "sounds.error");
                  return Actions.State.STOP;
               } else {
                  return Actions.State.NEXT;
               }
            }
         } else if (lower.startsWith("tokens_") || lower.startsWith("token_")) {
            String op = lower.substring(lower.indexOf(95) + 1);
            long amount = Num.roll(resolve(p, arg, ctx));
            switch (op) {
               case "give":
               case "add":
                  plugin.tokens().give(p.getUniqueId(), p.getName(), amount, cause);
                  break;
               case "remove":
               case "take":
                  plugin.tokens().take(p.getUniqueId(), p.getName(), amount, false, cause);
                  break;
               case "set":
                  plugin.tokens().set(p.getUniqueId(), p.getName(), amount, cause);
                  break;
               default:
                  return bad(raw);
            }

            return Actions.State.NEXT;
         } else if (lower.equals("booster")) {
            String[] f = resolve(p, arg, ctx).trim().split("\\s+");
            if (!plugin.getConfig().getBoolean("booster.enabled", true)) {
               warnOnce("booster-off", "[booster] is used in a shop but booster.enabled is false in config.yml.");
               return Actions.State.STOP;
            } else {
               double max = Math.max(1.01, plugin.getConfig().getDouble("booster.max-multiplier", 10.0));
               double mult = f.length > 0 ? Boosters.parseMultiplier(f[0], max) : -1.0;
               long ms = f.length > 1 ? Sales.duration(f[1]) : -1L;
               if (!(mult <= 0.0) && ms > 0L) {
                  plugin.boosters().givePersonal(p.getUniqueId(), mult, ms);
                  return Actions.State.NEXT;
               } else {
                  return bad(raw);
               }
            }
         } else if (lower.startsWith("money_")) {
            if (!VaultHook.available()) {
               warnOnce("vault", "[money_...] needs Vault and an economy plugin.");
               return Actions.State.NEXT;
            } else {
               double amount = Num.parseDouble(resolve(p, arg, ctx), 0.0);
               String op = lower.substring(6);
               if (op.equals("give") || op.equals("add")) {
                  VaultHook.deposit(p, amount);
               } else if (op.equals("remove") || op.equals("take")) {
                  VaultHook.withdraw(p, amount);
               } else if (op.equals("set")) {
                  VaultHook.set(p, amount);
               }

               return Actions.State.NEXT;
            }
         } else if (lower.startsWith("message(")) {
            String opt = lower.substring(8);
            if (opt.contains("broadcast")) {
               Lang.broadcast(resolve(p, arg, ctx));
            } else {
               Lang.deliver(p, Placeholders.pairs(arg, ctx == null ? new String[0] : ctx.pairs).replace("{player}", p.getName()));
            }

            return Actions.State.NEXT;
         } else {
            switch (lower) {
               case "console":
               case "console_command":
                  Sched.console(stripSlash(resolve(p, arg, ctx)));
                  return Actions.State.NEXT;
               case "player":
               case "command":
               case "player_command":
                  p.performCommand(stripSlash(resolve(p, arg, ctx)));
                  return Actions.State.NEXT;
               case "sudo":
               case "chat":
                  p.chat(resolve(p, arg, ctx));
                  return Actions.State.NEXT;
               case "message":
               case "msg":
                  Lang.deliver(p, resolve(p, arg, ctx));
                  return Actions.State.NEXT;
               case "broadcast":
                  Lang.broadcast(resolve(p, arg, ctx));
                  return Actions.State.NEXT;
               case "actionbar":
               case "action_bar":
                  Compat.actionBar(p, Text.legacy(resolve(p, arg, ctx)));
                  return Actions.State.NEXT;
               case "title":
                  title(p, resolve(p, arg, ctx));
                  return Actions.State.NEXT;
               case "sound":
                  soundAction(p, resolve(p, arg, ctx));
                  return Actions.State.NEXT;
               case "effect":
                  effect(p, resolve(p, arg, ctx), raw);
                  return Actions.State.NEXT;
               case "bossbar":
               case "boss_bar":
                  if (Ver.atLeast(9)) {
                     BossBars.show(p, resolve(p, arg, ctx));
                  }

                  return Actions.State.NEXT;
               case "switch_server":
               case "server":
               case "connect":
                  connect(p, resolve(p, arg, ctx).trim());
                  return Actions.State.NEXT;
               case "close":
               case "exit":
               case "close_menu":
               case "bye":
               case "leave":
               case "stop":
                  closeLater(p);
                  return Actions.State.NEXT;
               case "next-page":
               case "next_page":
               case "nextpage":
                  if (ctx != null && ctx.session != null) {
                     ctx.session.turnPage(1, true);
                  }

                  return Actions.State.NEXT;
               case "previous-page":
               case "previous_page":
               case "prev-page":
               case "prev_page":
               case "prevpage":
                  if (ctx != null && ctx.session != null) {
                     ctx.session.turnPage(-1, true);
                  }

                  return Actions.State.NEXT;
               case "page":
                  if (ctx != null && ctx.session != null) {
                     ctx.session.turnPage((int)Num.parse(resolve(p, arg, ctx).trim()), false);
                  }

                  return Actions.State.NEXT;
               case "refresh":
               case "update":
                  if (ctx != null && ctx.session != null) {
                     ctx.session.refresh();
                  }

                  return Actions.State.NEXT;
               case "open":
               case "open_menu":
               case "open_shop":
               case "openmenu":
               case "openshop":
               case "menu":
               case "shop":
                  String name = resolve(p, arg, ctx).trim();
                  plugin.menus().openLater(p, name, ctx == null ? null : ctx.session);
                  return Actions.State.NEXT;
               case "back":
                  if (ctx != null && ctx.session != null) {
                     ctx.session.back();
                  } else {
                     closeLater(p);
                  }

                  return Actions.State.NEXT;
               case "op":
                  warnOnce("op", "[op] is not supported for safety reasons. Use [CONSOLE] with {player}.");
                  return Actions.State.NEXT;
               default:
                  if (lower.startsWith("op(")) {
                     warnOnce("op", "[op(...)] is not supported for safety reasons. Use [CONSOLE] with {player}.");
                     return Actions.State.NEXT;
                  } else {
                     warnOnce("unknown:" + lower, "Unknown action [" + tag + "] in: " + raw);
                     return Actions.State.NEXT;
                  }
            }
         }
      }
   }

   public static void closeLater(Player p) {
      InventoryHolder now = Compat.topHolder(p);
      Sched.next(p, () -> {
         if (p.isOnline() && Compat.topHolder(p) == now) {
            p.closeInventory();
         }
      });
   }

   private static Actions.State bad(String raw) {
      warnOnce("bad:" + raw, "Wrong value in the action: " + raw);
      return Actions.State.STOP;
   }

   private static String stripSlash(String s) {
      String t = s.trim();
      return t.startsWith("/") ? t.substring(1) : t;
   }

   public static void sound(Player p, String configPath) {
      FlareTokens plugin = FlareTokens.get();
      if (plugin.getConfig().getBoolean("sounds.enabled", true)) {
         String s = plugin.getConfig().getString(configPath, "");
         if (s != null && !s.isEmpty()) {
            Compat.sound(p, s, 1.0F, 1.0F);
         }
      }
   }

   private static void title(Player p, String arg) {
      String subtitle = "";
      int in = 10;
      int stay = 40;
      int out = 10;
      String lower = arg.toLowerCase(Locale.ROOT);
      String title;
      if (!lower.startsWith("title=") && !lower.startsWith("subtitle=")) {
         String[] parts = arg.split(";");
         title = parts[0];
         if (parts.length > 1) {
            subtitle = parts[1];
         }

         if (parts.length > 4) {
            in = (int)(Num.parseDouble(parts[2], 0.5) * 20.0);
            stay = (int)(Num.parseDouble(parts[3], 2.0) * 20.0);
            out = (int)(Num.parseDouble(parts[4], 0.5) * 20.0);
         }
      } else {
         int sub = lower.indexOf("subtitle=");
         if (lower.startsWith("subtitle=")) {
            title = "";
            subtitle = arg.substring(9);
         } else if (sub > 0) {
            title = arg.substring(6, sub).trim();
            subtitle = arg.substring(sub + 9).trim();
         } else {
            title = arg.substring(6);
         }
      }

      Compat.title(p, Text.legacy(title), Text.legacy(subtitle), in, stay, out);
   }

   private static void soundAction(Player p, String arg) {
      float volume = 1.0F;
      float pitch = 1.0F;
      String name;
      if (arg.toLowerCase(Locale.ROOT).contains("sound=")) {
         Matcher kv = KV.matcher(arg);
         name = null;

         while (kv.find()) {
            String k = kv.group(1).toLowerCase(Locale.ROOT);
            String v = unquote(kv.group(2));
            if (k.equals("sound")) {
               name = v;
            } else if (k.equals("volume")) {
               volume = (float)Num.parseDouble(v, 1.0);
            } else if (k.equals("pitch")) {
               pitch = (float)Num.parseDouble(v, 1.0);
            }
         }
      } else {
         String[] parts = arg.trim().split("[;\\s]+");
         name = parts[0];
         if (parts.length > 1) {
            volume = (float)Num.parseDouble(parts[1], 1.0);
         }

         if (parts.length > 2) {
            pitch = (float)Num.parseDouble(parts[2], 1.0);
         }
      }

      if (name != null) {
         Compat.sound(p, name, volume, pitch);
      }
   }

   private static void effect(Player p, String arg, String raw) {
      int ticks = 200;
      int amp = 0;
      String name;
      if (arg.toLowerCase(Locale.ROOT).contains("effect=")) {
         Matcher kv = KV.matcher(arg);
         name = null;

         while (kv.find()) {
            String k = kv.group(1).toLowerCase(Locale.ROOT);
            String v = unquote(kv.group(2));
            if (k.equals("effect")) {
               name = v;
            } else if (k.equals("duration")) {
               ticks = (int)Num.parseDouble(v, 200.0);
            } else if (k.equals("amplifier")) {
               amp = (int)Num.parseDouble(v, 0.0);
            }
         }
      } else {
         String[] parts = arg.trim().split("[;\\s]+");
         name = parts[0];
         if (parts.length > 1) {
            ticks = (int)(Num.parseDouble(parts[1], 10.0) * 20.0);
         }

         if (parts.length > 2) {
            amp = Math.max(0, (int)Num.parseDouble(parts[2], 1.0) - 1);
         }
      }

      PotionEffectType type = Compat.effect(name);
      if (type == null) {
         warnOnce("effect:" + name, "Unknown effect in: " + raw);
      } else {
         p.addPotionEffect(new PotionEffect(type, Math.max(1, ticks), Math.max(0, amp)), true);
      }
   }

   private static void connect(Player p, String server) {
      if (!server.isEmpty()) {
         try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeUTF("Connect");
            out.writeUTF(server);
            p.sendPluginMessage(FlareTokens.get(), "BungeeCord", bytes.toByteArray());
         } catch (Exception var4) {
            warnOnce("connect", "Could not send the player to " + server + ": " + var4.getMessage());
         }
      }
   }

   static String unquote(String v) {
      return v.length() < 2 || (!v.startsWith("\"") || !v.endsWith("\"")) && (!v.startsWith("'") || !v.endsWith("'")) ? v : v.substring(1, v.length() - 1);
   }

   static void warnOnce(String key, String message) {
      if (warned.add(key)) {
         FlareTokens.get().getLogger().warning(message);
      }
   }

   private static final class Block {
      final List<String> conditions = new ArrayList<>();
      final List<String> then = new ArrayList<>();
      final List<String> otherwise = new ArrayList<>();

      private Block() {
      }
   }

   public static final class Context {
      final String cause;
      final MenuSession session;
      final String[] pairs;

      public Context(String cause, MenuSession session, String... pairs) {
         this.cause = cause;
         this.session = session;
         this.pairs = pairs;
      }
   }

   private static enum State {
      NEXT,
      STOP;
   }

   private static final class Step {
      String line;
      Actions.Block block;
      long delay;

      private Step() {
      }
   }
}
