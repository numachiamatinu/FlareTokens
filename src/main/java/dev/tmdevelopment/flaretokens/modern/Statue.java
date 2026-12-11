package dev.tmdevelopment.flaretokens.modern;

import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mannequin;
import org.bukkit.inventory.ItemStack;

/** Mannequins (1.21.9+): a statue with the skin of a player. Paper's API where there is one, Spigot's otherwise. */
public final class Statue {
   private Statue() {
   }

   public static Entity spawn(Location at, UUID uuid, String name, ItemStack hand, String tag, boolean paper) {
      Mannequin m = at.getWorld().spawn(at, Mannequin.class);
      m.setPersistent(false);
      m.addScoreboardTag(tag);
      m.setInvulnerable(true);
      m.setSilent(true);
      m.setGravity(false);
      m.setCollidable(false);
      m.setRotation(at.getYaw(), 0.0F);
      m.setImmovable(true);
      if (hand != null && m.getEquipment() != null) {
         m.getEquipment().setItemInMainHand(hand);
      }

      profile(m, uuid, name, paper);
      if (paper) {
         // no line of text under the name: our own label floats above
         m.setDescription(null);
      } else {
         call(m, "setHideDescription", boolean.class, true);
      }

      return m;
   }

   /** Another player on the same place: only the skin changes. */
   public static void profile(Entity e, UUID uuid, String name, boolean paper) {
      if (!(e instanceof Mannequin)) {
         return;
      }

      Mannequin m = (Mannequin) e;
      if (paper) {
         io.papermc.paper.datacomponent.item.ResolvableProfile.Builder b = io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile();
         if (name != null && name.matches("[A-Za-z0-9_]{1,16}")) {
            b.name(name);
         }

         if (uuid != null) {
            b.uuid(uuid);
         }

         m.setProfile(b.build());
      } else {
         try {
            Object profile = Bukkit.class.getMethod("createPlayerProfile", UUID.class, String.class).invoke(null, uuid, name);
            m.getClass().getMethod("setPlayerProfile", Class.forName("org.bukkit.profile.PlayerProfile")).invoke(m, profile);
         } catch (Throwable ignored) {
         }
      }
   }

   private static void call(Object o, String method, Class<?> type, Object value) {
      try {
         o.getClass().getMethod(method, type).invoke(o, value);
      } catch (Throwable ignored) {
      }
   }
}
