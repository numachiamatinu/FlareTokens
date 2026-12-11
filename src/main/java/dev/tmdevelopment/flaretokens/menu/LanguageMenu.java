package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.ConfigWriter;
import dev.tmdevelopment.flaretokens.util.Sched;
import java.util.Locale;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class LanguageMenu extends Gui {
   static final String[][] LANGUAGES = new String[][]{
      {
            "en",
            "English",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTYyM2NiNjc1NzU0MTU1MGRhMWMxMWYzNmI3NWVjNjBmZDczYjA2YzkzMzkwOWZmOTZhZWZmYWM0M2M2YTM2NCJ9fX0="
      },
      {
            "it",
            "Italiano",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvODVjZTg5MjIzZmE0MmZlMDZhZDY1ZDhkNDRjYTQxMmFlODk5YzgzMTMwOWQ2ODkyNGRmZTBkMTQyZmRiZWVhNCJ9fX0="
      },
      {
            "de",
            "Deutsch",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNWU3ODk5YjQ4MDY4NTg2OTdlMjgzZjA4NGQ5MTczZmU0ODc4ODY0NTM3NzQ2MjZiMjRiZDhjZmVjYzc3YjNmIn19fQ=="
      },
      {
            "es",
            "Español",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMzJiZDQ1MjE5ODMzMDllMGFkNzZjMWVlMjk4NzQyODc5NTdlYzNkOTZmOGQ4ODkzMjRkYThjODg3ZTQ4NWVhOCJ9fX0="
      },
      {
            "fr",
            "Français",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNjkwMzM0OWZhNDViZGQ4NzEyNmQ5Y2QzYzZjMGFiYmE3ZGJkNmY1NmZiOGQ3ODcwMTg3M2ExZTdjOGVlMzNjZiJ9fX0="
      },
      {
            "pt",
            "Português",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZWJkNTFmNDY5M2FmMTc0ZTZmZTE5NzkyMzNkMjNhNDBiYjk4NzM5OGUzODkxNjY1ZmFmZDJiYTU2N2I1YTUzYSJ9fX0="
      },
      {
            "nl",
            "Nederlands",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvYzIzY2YyMTBlZGVhMzk2ZjJmNWRmYmNlZDY5ODQ4NDM0ZjkzNDA0ZWVmZWFiZjU0YjIzYzA3M2IwOTBhZGYifX19"
      },
      {
            "pl",
            "Polski",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTIxYjJhZjhkMjMyMjI4MmZjZTRhMWFhNGYyNTdhNTJiNjhlMjdlYjMzNGY0YTE4MWZkOTc2YmFlNmQ4ZWIifX19"
      },
      {
            "ro",
            "Română",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZGNlYjE3MDhkNTQwNGVmMzI2MTAzZTdiNjA1NTljOTE3OGYzZGNlNzI5MDA3YWM5YTBiNDk4YmRlYmU0NjEwNyJ9fX0="
      },
      {
            "tr",
            "Türkçe",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvOTg1MmI5YWJhMzQ4MjM0ODUxNGMxMDM0ZDBhZmZlNzM1NDVjOWRlNjc5YWU0NjQ3Zjk5NTYyYjVlNWY0N2QwOSJ9fX0="
      },
      {
            "id",
            "Bahasa Indonesia",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvY2JlNjNmY2FhMDIwM2Y4MDQ2ZmI5NjM3NWQwNzlhNWMwOWI0MTYxZDAxMTlkNzE5NDU2NmU2ODljYWIxOGY2OCJ9fX0="
      },
      {
            "ru",
            "Русский",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMTZlYWZlZjk4MGQ2MTE3ZGFiZTg5ODJhYzRiNDUwOTg4N2UyYzQ2MjFmNmE4ZmU1YzliNzM1YTgzZDc3NWFkIn19fQ=="
      },
      {
            "uk",
            "Українська",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvMjhiOWY1MmUzNmFhNWM3Y2FhYTFlN2YyNmVhOTdlMjhmNjM1ZThlYWM5YWVmNzRjZWM5N2Y0NjVmNWE2YjUxIn19fQ=="
      },
      {
            "ja",
            "日本語",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDZjMmNhNzIzODY2NmFlMWI5ZGQ5ZGFhM2Q0ZmM4MjlkYjIyNjA5ZmI1NjkzMTJkZWMxZmIwYzhkNmRkNmMxZCJ9fX0="
      },
      {
            "ko",
            "한국어",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZmMxYmU1ZjEyZjQ1ZTQxM2VkYTU2ZjNkZTk0ZTA4ZDkwZWRlOGUzMzljN2IxZThmMzI3OTczOTBlOWE1ZiJ9fX0="
      },
      {
            "zh",
            "中文",
            "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvN2Y5YmMwMzVjZGM4MGYxYWI1ZTExOThmMjlmM2FkM2ZkZDJiNDJkOWE2OWFlYjY0ZGU5OTA2ODE4MDBiOThkYyJ9fX0="
      }
   };
   private static final int[] SLOTS = new int[]{10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 30, 32};

   public LanguageMenu(FlareTokens plugin, Player viewer) {
      super(plugin, viewer);
   }

   static String currentName(FlareTokens plugin) {
      String code = current(plugin);

      for (String[] l : LANGUAGES) {
         if (l[0].equals(code)) {
            return l[1];
         }
      }

      return code;
   }

   static String currentHead(FlareTokens plugin) {
      String code = current(plugin);

      for (String[] l : LANGUAGES) {
         if (l[0].equals(code)) {
            return "head:" + l[2];
         }
      }

      return "BOOKSHELF";
   }

   private static String current(FlareTokens plugin) {
      String code = String.valueOf(plugin.getConfig().getString("language", "en")).toLowerCase(Locale.ROOT);
      return code.split("[_-]")[0];
   }

   @Override
   protected String title() {
      return this.lang().raw("gui.language.title");
   }

   @Override
   protected int rows() {
      return 6;
   }

   @Override
   protected void build() {
      String now = current(this.plugin);

      for (int i = 0; i < LANGUAGES.length && i < SLOTS.length; i++) {
         String code = LANGUAGES[i][0];
         String name = LANGUAGES[i][1];
         boolean here = code.equals(now);
         ItemStack stack = this.item(
            "head:" + LANGUAGES[i][2],
            this.lang().raw("gui.language.entry.name"),
            this.lang().lines(here ? "gui.language.entry.current" : "gui.language.entry.lore"),
            here,
            new String[]{"{name}", name, "{code}", code}
         );
         this.set(SLOTS[i], stack, here ? null : e -> {
            if (ConfigWriter.set(this.plugin, "config.yml", "language", code)) {
               Sched.next(this.viewer, () -> {
                  this.plugin.reloadAll();
                  new LanguageMenu(this.plugin, this.viewer).open();
               });
            }
         });
      }

      this.set(4, this.button(currentHead(this.plugin), "gui.language.help", new String[]{"{value}", currentName(this.plugin)}));
      this.set(49, this.button("DARK_OAK_DOOR", "gui.common.back", new String[0]), e -> new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.LOOK).openLater());
      this.fill();
   }
}
