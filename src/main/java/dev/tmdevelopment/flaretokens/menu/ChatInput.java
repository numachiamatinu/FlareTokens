package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class ChatInput implements Listener {
   private final FlareTokens plugin;
   private final Map<UUID, ChatInput.Ask> waiting = new ConcurrentHashMap<>();

   public ChatInput(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public void ask(Player p, String prompt, String current, Consumer<String> answer, Runnable cancel) {
      this.ask(p, prompt, current, answer, cancel, new String[0]);
   }

   /** The same, with more placeholders for the prompt ({option}, {hint}...). */
   public void ask(Player p, String prompt, String current, Consumer<String> answer, Runnable cancel, String... pairs) {
      this.waiting.put(p.getUniqueId(), new ChatInput.Ask(answer, cancel, System.currentTimeMillis() + 120000L));
      String[] all = new String[pairs.length + 2];
      all[0] = "{current}";
      all[1] = current == null ? "" : current;
      System.arraycopy(pairs, 0, all, 2, pairs.length);
      Sched.next(p, () -> {
         p.closeInventory();
         this.plugin.lang().send(p, prompt, all);
         // the current value only when there is one; "cancel" can be clicked as well as written
         if (current == null || current.isEmpty()) {
            this.plugin.lang().send(p, "input.hint-empty");
         } else {
            this.plugin.lang().send(p, "input.hint", "{current}", current);
         }
      });
   }

   /** Drops a question still waiting for this player's answer. */
   public void forget(UUID id) {
      this.waiting.remove(id);
   }

   public boolean waiting(Player p) {
      return this.waiting.containsKey(p.getUniqueId());
   }

   @EventHandler(
      priority = EventPriority.LOWEST,
      ignoreCancelled = true
   )
   public void onChat(AsyncPlayerChatEvent e) {
      ChatInput.Ask a = this.waiting.remove(e.getPlayer().getUniqueId());
      if (a != null) {
         e.setCancelled(true);
         String text = e.getMessage().trim();
         Sched.next(e.getPlayer(), () -> {
            if (e.getPlayer().isOnline()) {
               if (System.currentTimeMillis() <= a.until && !text.equalsIgnoreCase("cancel")) {
                  if (dev.tmdevelopment.flaretokens.feature.Showcase.in(e.getPlayer())) {
                     dev.tmdevelopment.flaretokens.feature.Showcase.as(e.getPlayer(), () -> a.answer.accept(text));
                  } else if (e.getPlayer().hasPermission("flaretokens.admin") || e.getPlayer().isOp()) {
                     dev.tmdevelopment.flaretokens.data.AdminLog.as(e.getPlayer().getName(), () -> a.answer.accept(text));
                  } else {
                     a.answer.accept(text);
                  }
               } else {
                  this.plugin.lang().send(e.getPlayer(), "input.cancelled");
                  if (a.cancel != null) {
                     a.cancel.run();
                  }
               }
            }
         });
      }
   }

   /** The clickable "cancel" of the hint runs /flaretokens input cancel: the same as writing cancel. */
   @EventHandler(priority = EventPriority.LOWEST)
   public void onCommand(org.bukkit.event.player.PlayerCommandPreprocessEvent e) {
      String m = e.getMessage().trim().toLowerCase(java.util.Locale.ROOT);
      if (!m.matches("/[a-z0-9_:]*\\s+input\\s+cancel") || !(m.startsWith("/flaretokens ") || m.startsWith("/flaretokens:flaretokens "))) {
         return;
      }

      e.setCancelled(true);
      ChatInput.Ask a = this.waiting.remove(e.getPlayer().getUniqueId());
      if (a != null) {
         this.plugin.lang().send(e.getPlayer(), "input.cancelled");
         if (a.cancel != null) {
            Sched.next(e.getPlayer(), a.cancel);
         }
      }
   }

   @EventHandler
   public void onQuit(PlayerQuitEvent e) {
      this.waiting.remove(e.getPlayer().getUniqueId());
   }

   private static final class Ask {
      final Consumer<String> answer;
      final Runnable cancel;
      final long until;

      Ask(Consumer<String> answer, Runnable cancel, long until) {
         this.answer = answer;
         this.cancel = cancel;
         this.until = until;
      }
   }
}
