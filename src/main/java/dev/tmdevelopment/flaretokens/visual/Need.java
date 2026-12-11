package dev.tmdevelopment.flaretokens.visual;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Ver;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;

/**
 * What a visual needs from the server, checked once. Every settings item of a visual shows in its lore what is missing
 * ("Needs Minecraft 1.21.2+ (this server: 1.20.4)"), and the visual itself quietly falls back to what the server can do.
 */
public enum Need {
   /** advancement toasts: 1.12 */
   TOAST(12, 0, false),
   /** text displays for the floating leaderboard: 1.19.4 (armor stand lines before) */
   DISPLAY(19, 4, false),
   /** item tooltip styles: 1.21.2 (and the pictures in the resource pack) */
   TOOLTIP(21, 2, false),
   /** mannequins for the podium statues: 1.21.9 (armor stands with the head before) */
   MANNEQUIN(21, 9, false),
   /** dialog windows: Paper (or a fork) 1.21.7, the Dialog API */
   DIALOG(21, 7, true);

   final int minor;
   final int patch;
   final boolean paper;
   private Boolean ok;

   Need(int minor, int patch, boolean paper) {
      this.minor = minor;
      this.patch = patch;
      this.paper = paper;
   }

   public String version() {
      return "1." + this.minor + (this.patch > 0 ? "." + this.patch : "");
   }

   public boolean ok() {
      if (this.ok == null) {
         boolean v = Ver.atLeast(this.minor, this.patch);
         if (v && this == DIALOG) {
            v = exists("io.papermc.paper.dialog.Dialog") && exists("io.papermc.paper.registry.data.dialog.action.DialogActionCallback");
         } else if (v && this == MANNEQUIN) {
            v = exists("org.bukkit.entity.Mannequin");
         } else if (v && this == DISPLAY) {
            v = exists("org.bukkit.entity.TextDisplay");
         }

         this.ok = v;
      }

      return this.ok;
   }

   /** Paper's own API for the mannequin (skin from a name); Spigot has its own methods. */
   public static boolean paperMannequin() {
      return MANNEQUIN.ok() && exists("io.papermc.paper.datacomponent.item.ResolvableProfile");
   }

   /** The lore lines that say what is missing; empty when everything is there. */
   public List<String> missing(FlareTokens plugin) {
      List<String> out = new ArrayList<>();
      if (!this.ok()) {
         String key = this.paper ? "gui.need.paper" : "gui.need.version";
         out.add(plugin.lang().raw(key).replace("{version}", this.version()).replace("{server}", Ver.text()).replace("{software}", Bukkit.getName()));
         out.addAll(plugin.lang().lines("gui.need.fallback-" + this.name().toLowerCase(java.util.Locale.ROOT)));
      }

      return out;
   }

   static boolean exists(String cls) {
      try {
         Class.forName(cls);
         return true;
      } catch (Throwable e) {
         return false;
      }
   }
}
