package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Sched;
import dev.tmdevelopment.flaretokens.util.Ver;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.advancement.Advancement;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/**
 * The little window in the top right corner (an advancement toast), shown to one player.
 *
 * <p>How: a hidden advancement with the icon and the text is made once, given to the player (the toast shows) and taken
 * back right after, so it can show again and never appears in the advancement screen. Making an advancement makes the
 * server send the advancement list again to the players online, so every different text is made only once and kept
 * (up to {@link #KEEP}): texts that change with every event (an amount) cost more than fixed ones. The settings say so.
 */
public final class Toasts {
   private static final int KEEP = 256;
   private final FlareTokens plugin;
   private final Visuals visuals;
   private final Map<String, NamespacedKey> made = new LinkedHashMap<String, NamespacedKey>(64, 0.75F, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, NamespacedKey> e) {
         if (this.size() > KEEP) {
            remove(e.getValue());
            return true;
         }

         return false;
      }
   };
   private int counter;

   Toasts(FlareTokens plugin, Visuals visuals) {
      this.plugin = plugin;
      this.visuals = visuals;
   }

   public boolean on() {
      return this.visuals.config().getBoolean("toasts.enabled", false);
   }

   /** A milestone of the daily reward reached (daily.milestones.<day>.toast in config.yml). */
   public void daily(Player p, String day, String ownText) {
      org.bukkit.configuration.ConfigurationSection c = this.visuals.config().getConfigurationSection("toasts.daily");
      String text = ownText != null && !ownText.trim().isEmpty() ? ownText : (c == null ? "&#FFC83D{day} days in a row!" : c.getString("text", "&#FFC83D{day} days in a row!"));
      this.show(p, c == null ? "CLOCK" : c.getString("icon", "CLOCK"), text, c == null ? "goal" : c.getString("frame", "goal"), "{day}", day, "{streak}", day);
   }

   /** Milestones of toasts.milestones: one toast for each amount the balance went past (from below to at least it). */
   public void balance(Player p, long before, long after) {
      if (p == null || after <= before || !this.on()) {
         return;
      }

      ConfigurationSection m = this.visuals.config().getConfigurationSection("toasts.milestones");
      if (m == null || !m.getBoolean("enabled", true)) {
         return;
      }

      ConfigurationSection list = m.getConfigurationSection("amounts");
      if (list == null) {
         return;
      }

      long best = -1L;
      String bestKey = null;
      for (String k : list.getKeys(false)) {
         long v = dev.tmdevelopment.flaretokens.util.Num.parse(k);
         if (v > 0L && before < v && after >= v && v > best) {
            best = v;
            bestKey = k;
         }
      }

      if (bestKey != null) {
         // only the highest one reached at once: a big payment does not pop five windows
         ConfigurationSection one = list.getConfigurationSection(bestKey);
         String own = one != null ? one.getString("text", "") : list.getString(bestKey, "");
         // an amount without its own text ("1000": "") uses the common text
         String text = own == null || own.trim().isEmpty() ? m.getString("text", "") : own;
         String icon = one != null ? one.getString("icon", m.getString("icon", "GOLD_INGOT")) : m.getString("icon", "GOLD_INGOT");
         String frame = one != null ? one.getString("frame", m.getString("frame", "goal")) : m.getString("frame", "goal");
         this.show(p, icon, text, frame, "{milestone}", dev.tmdevelopment.flaretokens.util.Num.commas(best), "{balance}", dev.tmdevelopment.flaretokens.util.Num.commas(best));
      }
   }

   /**
    * Shows a toast. text: one line, or two lines split by "\n" or "|" (the second is the description, read only in the
    * advancement screen, so it is left out). Before 1.12 the text goes to the action bar instead.
    */
   public void show(Player p, String icon, String text, String frame, String... pairs) {
      if (p == null || !p.isOnline() || text == null || text.trim().isEmpty() || !this.on()) {
         return;
      }

      String line = this.visuals.text(text.split("\\n|\\|")[0], p, pairs);
      if (!Need.TOAST.ok()) {
         dev.tmdevelopment.flaretokens.util.Compat.actionBar(p, line);
         return;
      }

      String f = frame == null ? "goal" : frame.toLowerCase(Locale.ROOT);
      if (!f.equals("task") && !f.equals("goal") && !f.equals("challenge")) {
         f = "goal";
      }

      String mat = icon == null || icon.trim().isEmpty() ? "GOLD_INGOT" : icon.trim().toUpperCase(Locale.ROOT);
      if (org.bukkit.Material.matchMaterial(mat) == null) {
         mat = "GOLD_INGOT";
      }

      String frameFinal = f;
      String matFinal = mat;
      Sched.global(() -> {
         boolean fresh = this.made.get(matFinal + "|" + frameFinal + "|" + line) == null;
         Advancement adv = this.ensure(matFinal, frameFinal, line);
         if (adv == null) {
            dev.tmdevelopment.flaretokens.util.Compat.actionBar(p, line);
            return;
         }

         Advancement a = adv;
         // a new advancement is first sent to the players; awarded in the same moment, the client shows no toast
         Sched.later(p, fresh ? 10L : 1L, () -> {
            if (!p.isOnline()) {
               return;
            }

            AdvancementProgress pr = p.getAdvancementProgress(a);
            for (String c : pr.getRemainingCriteria()) {
               pr.awardCriteria(c);
            }

            // taken back a moment later: it can show again, and the advancement screen never lists it
            Sched.later(p, 2L, () -> {
               if (p.isOnline()) {
                  AdvancementProgress back = p.getAdvancementProgress(a);
                  for (String c : back.getAwardedCriteria()) {
                     back.revokeCriteria(c);
                  }
               }
            });
         });
      });
   }

   /** The advancement of a toast: made once and kept (main / global thread). */
   private Advancement ensure(String mat, String frame, String line) {
      String id = mat + "|" + frame + "|" + line;
      NamespacedKey key = this.made.get(id);
      Advancement adv = key == null ? null : Bukkit.getAdvancement(key);
      if (adv == null) {
         // new text, or the advancements were reloaded (/minecraft:reload) and ours went away
         key = new NamespacedKey(this.plugin, "toast/" + Integer.toString(++this.counter, 36) + "_" + Integer.toHexString(id.hashCode()));
         adv = load(key, mat, line, frame);
         if (adv != null) {
            this.made.put(id, key);
         }
      }

      return adv;
   }

   /**
    * Prepares the toasts of the milestones (balance and daily) when the plugin starts or the settings change, so that
    * reaching one costs nothing: making a toast makes the server send the advancements to everyone, once per text.
    */
   public void prepare() {
      if (!this.on() || !Need.TOAST.ok()) {
         return;
      }

      java.util.List<String[]> want = new java.util.ArrayList<>();
      ConfigurationSection m = this.visuals.config().getConfigurationSection("toasts.milestones");
      if (m != null && m.getBoolean("enabled", true) && m.getConfigurationSection("amounts") != null) {
         ConfigurationSection list = m.getConfigurationSection("amounts");
         for (String k : list.getKeys(false)) {
            long v = dev.tmdevelopment.flaretokens.util.Num.parse(k);
            ConfigurationSection one = list.getConfigurationSection(k);
            String own = one != null ? one.getString("text", "") : list.getString(k, "");
            String text = own == null || own.trim().isEmpty() ? m.getString("text", "") : own;
            String icon = one != null ? one.getString("icon", m.getString("icon", "GOLD_INGOT")) : m.getString("icon", "GOLD_INGOT");
            String frame = one != null ? one.getString("frame", m.getString("frame", "goal")) : m.getString("frame", "goal");
            String n = dev.tmdevelopment.flaretokens.util.Num.commas(v);
            want.add(new String[]{icon, frame, this.visuals.text(text.split("\\n|\\|")[0], null, "{milestone}", n, "{balance}", n)});
         }
      }

      ConfigurationSection days = this.plugin.getConfig().getConfigurationSection("daily.milestones");
      ConfigurationSection d = this.visuals.config().getConfigurationSection("toasts.daily");
      if (days != null) {
         for (String day : days.getKeys(false)) {
            if (days.getBoolean(day + ".toast", false)) {
               String own = days.getString(day + ".toast-text", "");
               String text = own != null && !own.trim().isEmpty() ? own : (d == null ? "&#FFC83D{day} days in a row!" : d.getString("text", ""));
               want.add(new String[]{d == null ? "CLOCK" : d.getString("icon", "CLOCK"), d == null ? "goal" : d.getString("frame", "goal"),
                  this.visuals.text(text.split("\\n|\\|")[0], null, "{day}", day, "{streak}", day)});
            }
         }
      }

      Sched.global(() -> {
         for (String[] w : want) {
            String mat = w[0] == null ? "GOLD_INGOT" : w[0].trim().toUpperCase(Locale.ROOT);
            if (org.bukkit.Material.matchMaterial(mat) == null) {
               mat = "GOLD_INGOT";
            }

            String f = w[1] == null ? "goal" : w[1].toLowerCase(Locale.ROOT);
            if (!f.equals("task") && !f.equals("goal") && !f.equals("challenge")) {
               f = "goal";
            }

            if (!w[2].trim().isEmpty()) {
               this.ensure(mat, f, w[2]);
            }
         }
      });
   }

   @SuppressWarnings("deprecation")
   private Advancement load(NamespacedKey key, String material, String legacyText, String frame) {
      String item = "minecraft:" + material.toLowerCase(Locale.ROOT);
      // 1.20.5 renamed the icon field
      String icon = Ver.atLeast(20, 5) ? "{\"id\":\"" + item + "\"}" : "{\"item\":\"" + item + "\"}";
      String title = component(legacyText);
      String json = "{\"criteria\":{\"shown\":{\"trigger\":\"minecraft:impossible\"}},\"display\":{\"icon\":" + icon
         + ",\"title\":" + title + ",\"description\":{\"text\":\"\"},\"frame\":\"" + frame
         + "\",\"show_toast\":true,\"announce_to_chat\":false,\"hidden\":true,\"background\":\"minecraft:textures/block/stone.png\"}}";
      try {
         return Bukkit.getUnsafe().loadAdvancement(key, json);
      } catch (Throwable e) {
         this.plugin.getLogger().warning("Could not make the toast \"" + legacyText + "\": " + e.getMessage());
         return null;
      }
   }

   @SuppressWarnings("deprecation")
   private static void remove(NamespacedKey key) {
      try {
         Sched.global(() -> Bukkit.getUnsafe().removeAdvancement(key));
      } catch (Throwable ignored) {
      }
   }

   /** Legacy text (with §x hex) as a JSON text component. */
   static String component(String legacy) {
      try {
         return net.md_5.bungee.chat.ComponentSerializer.toString(net.md_5.bungee.api.chat.TextComponent.fromLegacyText(legacy));
      } catch (Throwable e) {
         return "{\"text\":\"" + legacy.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}";
      }
   }

   /** Takes away the toasts made since the start (plugin turned off or reloaded). */
   void clear() {
      for (NamespacedKey k : this.made.values()) {
         try {
            Bukkit.getUnsafe().removeAdvancement(k);
         } catch (Throwable ignored) {
         }
      }

      this.made.clear();
   }
}
