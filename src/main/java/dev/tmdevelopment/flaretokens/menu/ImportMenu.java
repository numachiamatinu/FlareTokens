package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.data.Sources;
import dev.tmdevelopment.flaretokens.util.Sched;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Settings → System → Import balances: every plugin people move from, one per item, with what was found on this
 * server. A plugin that is not here only says so; one that is here is read in the background and asks to confirm.
 */
public final class ImportMenu extends Gui {
   public ImportMenu(FlareTokens plugin, Player viewer) {
      super(plugin, viewer);
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.import.title");
   }

   @Override
   protected int rows() {
      return 6;
   }

   @Override
   protected void build() {
      this.set(4, this.button("KNOWLEDGE_BOOK", "gui.import.info", new String[0]));
      int count = Sources.ALL.size();
      int first = (9 - count) / 2;
      for (int i = 0; i < count; i++) {
         Sources.Source s = Sources.ALL.get(i);
         Sources.State st = Sources.state(s);
         String shown = s.plugin;

         String value;
         switch (st) {
            case RUNNING:
               value = "&#5EE08E" + this.lang().raw("gui.import.running");
               break;
            case FILES:
               value = "&#FFD166" + this.lang().raw("gui.import.files");
               break;
            default:
               value = "&#8C8799" + this.lang().raw("gui.import.missing");
         }

         String hint = this.lang().raw(st == Sources.State.MISSING ? "gui.import.hint-no" : "gui.import.hint-ok");
         String name = shown;
         this.set(
            18 + first + i,
            this.button(st == Sources.State.MISSING ? "GRAY_DYE" : s.icon, "gui.import." + s.id, new String[]{"{plugin}", shown, "{value}", value, "{hint}", hint}),
            e -> {
               if (st == Sources.State.MISSING) {
                  dev.tmdevelopment.flaretokens.config.Lang.chat(this.viewer, this.lang().prefix() + "&7" + this.lang().raw("gui.import.missing-message").replace("{plugin}", name));
                  return;
               }

               // the same as /tokens import <plugin>: reads in the background, shows what it found and a [confirm]
               Sched.next(this.viewer, () -> {
                  this.viewer.closeInventory();
                  Bukkit.dispatchCommand(this.viewer, "flaretokens import " + s.id);
               });
            }
         );
      }

      this.set(31, this.button("PAPER", "gui.import.file", new String[0]), e -> this.plugin.chatInput().ask(this.viewer, "settings.ask-import", "", text -> {
         String file = text.trim();
         if (!file.isEmpty()) {
            Bukkit.dispatchCommand(this.viewer, "flaretokens import from " + file);
         }
      }, this::openLater));
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.SYSTEM).openLater());
      this.set(50, this.button("BARRIER", "gui.common.close", new String[0]), e -> Sched.next(this.viewer, () -> this.viewer.closeInventory()));
      this.fill();
   }
}
