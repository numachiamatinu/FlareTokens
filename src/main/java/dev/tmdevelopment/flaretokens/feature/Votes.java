package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.config.Lang;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class Votes implements Listener {
   private final FlareTokens plugin;
   private boolean hooked;
   private final Map<UUID, int[]> counts = new ConcurrentHashMap<>();

   public Votes(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public boolean hooked() {
      return this.hooked;
   }

   public boolean enabled() {
      return this.plugin.getConfig().getBoolean("votes.enabled", false);
   }

   public void hook() {
      if (!this.hooked) {
         try {
            Class<? extends Event> event = (Class<? extends Event>)Class.forName("com.vexsoftware.votifier.model.VotifierEvent");
            Bukkit.getPluginManager().registerEvent(event, this, EventPriority.NORMAL, (listener, e) -> {
               if (event.isInstance(e)) {
                  try {
                     Object vote = e.getClass().getMethod("getVote").invoke(e);
                     String user = String.valueOf(vote.getClass().getMethod("getUsername").invoke(vote));
                     String service = String.valueOf(vote.getClass().getMethod("getServiceName").invoke(vote));
                     Sched.global(() -> this.vote(user, service));
                  } catch (Throwable var7) {
                     this.plugin.getLogger().warning("Could not read a vote: " + var7.getMessage());
                  }
               }
            }, this.plugin, true);
            this.hooked = true;
         } catch (NoClassDefFoundError | ClassNotFoundException var2) {
         } catch (Throwable var3) {
            this.plugin.getLogger().warning("Could not listen to votes: " + var3.getMessage());
         }
      }
   }

   public void vote(String user, String service) {
      if (this.enabled() && user != null) {
         String name = user.trim();
         if (name.matches("[A-Za-z0-9_.*]{1,32}")) {
            String site = service == null ? "" : service.replaceAll("[^A-Za-z0-9._ -]", "");
            long amount = Math.max(0L, Num.roll(this.plugin.getConfig().getString("votes.tokens", "5")));
            this.plugin
               .tokens()
               .find(name)
               .whenComplete(
                  (acc, error) -> {
                     if (error == null && acc != null) {
                        UUID id = acc.uuid;
                        String shown = acc.name == null ? name : acc.name;
                        if (amount > 0L) {
                           this.plugin.tokens().give(id, shown, amount, "vote " + site);
                        }

                        Player online = Bukkit.getPlayer(id);
                        if (online != null) {
                           Sched.run(
                              online,
                              () -> {
                                 this.plugin
                                    .lang()
                                    .send(online, "votes.thanks", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount), "{service}", site);
                                 Titles.show(online, "vote", "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount), "{service}", site);
                                 Actions.sound(online, "sounds.receive");
                              }
                           );
                        }

                        if (this.plugin.getConfig().getBoolean("votes.broadcast", true)) {
                           String text = this.plugin.lang().raw("votes.broadcast");
                           if (text != null && !text.isEmpty()) {
                              Lang.broadcast(
                                 Placeholders.apply(
                                    text, null, "{player}", shown, "{amount}", String.valueOf(amount), "{amount_commas}", Num.commas(amount), "{service}", site
                                 )
                              );
                           }
                        }

                        this.bonus(id, shown);
                        this.plugin.quests().event(id, "vote", null, 1L);
                     } else {
                        this.plugin.getLogger().info("Vote of " + name + " (" + site + "): this player never joined, no tokens given.");
                     }
                  }
               );
         }
      }
   }

   private void bonus(UUID id, String name) {
      int need = this.plugin.getConfig().getInt("votes.daily-bonus-votes", 0);
      if (need > 0) {
         String key = "votes-" + id;
         String today = LocalDate.now().toString();
         this.plugin
            .tokens()
            .meta(key)
            .whenComplete(
               (v, error) -> {
                  if (error == null) {
                     int stored = 0;
                     if (v != null && v.startsWith(today + "|")) {
                        try {
                           stored = Integer.parseInt(v.substring(today.length() + 1));
                        } catch (NumberFormatException var14) {
                        }
                     }

                     int[] mem = this.counts.get(id);
                     int count = (mem != null && mem[0] == today.hashCode() ? Math.max(mem[1], stored) : stored) + 1;
                     this.counts.put(id, new int[]{today.hashCode(), count});
                     this.plugin.tokens().meta(key, today + "|" + count);
                     if (count == need) {
                        long extra = Math.max(0L, Num.roll(this.plugin.getConfig().getString("votes.daily-bonus-tokens", "10")));
                        if (extra > 0L) {
                           this.plugin.tokens().give(id, name, extra, "vote bonus");
                           Player online = Bukkit.getPlayer(id);
                           if (online != null) {
                              Sched.run(
                                 online,
                                 () -> this.plugin
                                    .lang()
                                    .send(
                                       online,
                                       "votes.bonus",
                                       "{amount}",
                                       String.valueOf(extra),
                                       "{amount_commas}",
                                       Num.commas(extra),
                                       "{votes}",
                                       String.valueOf(need)
                                    )
                              );
                           }
                        }
                     }
                  }
               }
            );
      }
   }
}
