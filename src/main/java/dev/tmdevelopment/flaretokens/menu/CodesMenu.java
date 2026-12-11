package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

/** The redeem codes of codes.yml: one item per code (click to delete it, with a confirm), and one to make a new one. */
final class CodesMenu extends Gui {
   private static final int[] SLOTS = {19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

   CodesMenu(FlareTokens plugin, Player viewer) {
      super(plugin, viewer);
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.settings.title").replace("{page}/{pages}", this.lang().raw("gui.opt.codes.name").replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", ""));
   }

   @Override
   protected int rows() {
      return 6;
   }

   @Override
   protected void build() {
      List<String> info = new ArrayList<>();
      for (String l : this.lang().lines("gui.opt.codes.info")) {
         info.add("&#CFCADF" + l);
      }

      this.set(4, symbol(this.item("NAME_TAG", "{color!}" + this.lang().raw("gui.opt.codes.name"), info, false), "NAME_TAG", "gui.settings.opt.codes"));
      ConfigurationSection all = this.plugin.social().codesSection();
      List<String> codes = all == null ? new ArrayList<String>() : new ArrayList<>(all.getKeys(false));
      int i = 0;
      for (String code : codes) {
         if (i >= SLOTS.length - 1) {
            break;
         }

         ConfigurationSection c = all.getConfigurationSection(code);
         long exp = c == null ? 0L : c.getLong("expires", 0L);
         String days = exp <= 0L ? "∞" : (exp < System.currentTimeMillis() ? "0" : String.valueOf((exp - System.currentTimeMillis()) / 86400000L + 1L));
         int uses = c == null ? 0 : c.getInt("uses", 0);
         String[] pairs = new String[]{"{code}", code, "{amount}", Num.commas(c == null ? 0L : c.getLong("amount", 0L)), "{uses}", uses <= 0 ? "∞" : String.valueOf(uses),
            "{days}", days, "{by}", c == null ? "-" : c.getString("created-by", "-")};
         this.set(SLOTS[i++], this.button("PAPER", "gui.codes.code", pairs), e -> {
            org.bukkit.inventory.ItemStack thing = this.button("PAPER", "gui.codes.code", pairs);
            new ConfirmMenu(this.plugin, this.viewer, "gui.delete-confirm", thing, new String[]{"{name}", code}, () -> {
               Bukkit.dispatchCommand(this.viewer, "flaretokens code delete " + code);
               new CodesMenu(this.plugin, this.viewer).openLater();
            }, () -> new CodesMenu(this.plugin, this.viewer).openLater()).openLater();
         });
      }

      this.set(SLOTS[i], this.button("ANVIL", "gui.codes.new", new String[0]), e -> this.plugin.chatInput().ask(this.viewer, "settings.ask-code", "", text -> {
         String[] p = text.trim().split("\\s+");
         if (p.length >= 2) {
            Bukkit.dispatchCommand(this.viewer, "flaretokens code create " + String.join(" ", p));
         } else {
            this.lang().send(this.viewer, "codes.usage", "{label}", "tokens");
         }

         this.openLater();
      }, this::openLater));
      this.set(48, this.button("LIME_DYE", "gui.settings.reload", new String[0]), e -> Sched.next(this.viewer, () -> {
         if (dev.tmdevelopment.flaretokens.feature.Showcase.deny(this.viewer)) {
            return;
         }
         this.plugin.social().load();
         this.open();
      }));
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.EVENTS).openLater());
      this.set(50, this.button("BARRIER", "gui.common.close", new String[0]), e -> Sched.next(this.viewer, () -> this.viewer.closeInventory()));
      this.fill();
   }
}
