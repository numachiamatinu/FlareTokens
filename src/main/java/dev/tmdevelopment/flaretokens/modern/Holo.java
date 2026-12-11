package dev.tmdevelopment.flaretokens.modern;

import java.util.Locale;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Text displays (1.19.4+), loaded only on servers that have them. They are never saved with the world
 * (persistent false): after a restart or a crash nothing is left behind, the plugin draws them again.
 */
public final class Holo {
   private Holo() {
   }

   /** One block of text. Offsets are in the board's own space: x to the right of who reads, y up, z toward him. */
   public static Entity spawn(Location at, String legacy, int argb, boolean shadow, boolean seeThrough, String align, String billboard,
                              float scale, float sx, float sy, float ox, float oy, float oz, float viewRange, String tag) {
      // spawned and set in the same tick: players get it already set (no consumer: its type changed between versions)
      TextDisplay t = at.getWorld().spawn(at, TextDisplay.class);
      {
         t.setPersistent(false);
         t.addScoreboardTag(tag);
         t.setText(legacy);
         t.setLineWidth(4096);
         t.setShadowed(shadow);
         t.setSeeThrough(seeThrough);
         t.setDefaultBackground(false);
         t.setBackgroundColor(Color.fromARGB(argb));
         t.setAlignment(alignment(align));
         t.setBillboard(billboard(billboard));
         t.setBrightness(new Display.Brightness(15, 15));
         t.setViewRange(viewRange);
         t.setRotation(at.getYaw(), 0.0F);
         t.setTransformation(new Transformation(new Vector3f(ox, oy, oz), new AxisAngle4f(), new Vector3f(scale * sx, scale * sy, scale), new AxisAngle4f()));
      }
      return t;
   }

   public static void text(Entity e, String legacy) {
      if (e instanceof TextDisplay && !legacy.equals(((TextDisplay) e).getText())) {
         ((TextDisplay) e).setText(legacy);
      }
   }

   private static TextDisplay.TextAlignment alignment(String a) {
      try {
         return TextDisplay.TextAlignment.valueOf(a.toUpperCase(Locale.ROOT));
      } catch (Exception e) {
         return TextDisplay.TextAlignment.CENTER;
      }
   }

   private static Display.Billboard billboard(String b) {
      try {
         return Display.Billboard.valueOf(b.toUpperCase(Locale.ROOT));
      } catch (Exception e) {
         return Display.Billboard.FIXED;
      }
   }
}
