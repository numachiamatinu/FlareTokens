package dev.tmdevelopment.flaretokens.modern;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Dialog windows (Paper 1.21.7+). Loaded only when {@code Need.DIALOG} is there: nothing else in the plugin touches
 * these classes. Texts come in already coloured (legacy § codes with hex), answers come back through callbacks that
 * work once and expire after ten minutes.
 */
public final class Dialogs {
   private static final ClickCallback.Options ONCE = ClickCallback.Options.builder().uses(1).lifetime(Duration.ofMinutes(10)).build();

   private Dialogs() {
   }

   /** One window, described by the caller. */
   public static final class Spec {
      public String title = "";
      public List<String> body = new ArrayList<>();
      public ItemStack item;
      public List<String> itemText = new ArrayList<>();
      public int width = 240;
      public String yes = "Yes";
      public String yesTooltip = "";
      public String no = "No";
      public String noTooltip = "";
      public int buttonWidth = 150;
      public boolean escape = true;
      public boolean pause = false;
      /** inputs: text box (player) and amount (slider or text) */
      public String textKey;
      public String textLabel = "";
      public String textInitial = "";
      public int textMax = 16;
      public String amountKey;
      public String amountLabel = "";
      public boolean slider;
      public float sliderMin = 1;
      public float sliderMax = 100;
      public float sliderStep = 1;
      public float sliderInitial = 1;
      public String amountInitial = "";
   }

   /** What the player answered: the text of a box, or the number of the slider ("" when missing). */
   public interface Answer {
      String text(String key);
   }

   private static Component c(String legacy) {
      return LegacyComponentSerializer.legacySection().deserialize(legacy == null ? "" : legacy);
   }

   public static void show(Player p, Spec s, Consumer<Answer> yes, Runnable no) {
      List<DialogBody> body = new ArrayList<>();
      if (s.item != null) {
         body.add(DialogBody.item(s.item)
            .description(s.itemText.isEmpty() ? null : DialogBody.plainMessage(c(String.join("\n", s.itemText)), Math.max(40, s.width - 60)))
            .showDecorations(true)
            .showTooltip(true)
            .build());
      }

      for (String line : s.body) {
         body.add(DialogBody.plainMessage(c(line), s.width));
      }

      List<DialogInput> inputs = new ArrayList<>();
      if (s.textKey != null) {
         inputs.add(DialogInput.text(s.textKey, c(s.textLabel)).width(Math.max(40, s.width - 20)).initial(s.textInitial == null ? "" : s.textInitial)
            .maxLength(Math.max(1, s.textMax)).build());
      }

      if (s.amountKey != null) {
         if (s.slider) {
            inputs.add(DialogInput.numberRange(s.amountKey, c(s.amountLabel), s.sliderMin, s.sliderMax).width(Math.max(40, s.width - 20))
               .step(s.sliderStep).initial(Math.max(s.sliderMin, Math.min(s.sliderMax, s.sliderInitial))).build());
         } else {
            inputs.add(DialogInput.text(s.amountKey, c(s.amountLabel)).width(Math.max(40, s.width - 20)).initial(s.amountInitial == null ? "" : s.amountInitial)
               .maxLength(20).build());
         }
      }

      DialogBase base = DialogBase.builder(c(s.title)).body(body).inputs(inputs).canCloseWithEscape(s.escape).pause(s.pause)
         .afterAction(DialogBase.DialogAfterAction.CLOSE).build();
      ActionButton yesButton = ActionButton.builder(c(s.yes)).tooltip(s.yesTooltip == null || s.yesTooltip.isEmpty() ? null : c(s.yesTooltip))
         .width(s.buttonWidth).action(DialogAction.customClick((DialogResponseView view, Audience who) -> yes.accept(key -> read(view, key)), ONCE)).build();
      ActionButton noButton = ActionButton.builder(c(s.no)).tooltip(s.noTooltip == null || s.noTooltip.isEmpty() ? null : c(s.noTooltip))
         .width(s.buttonWidth).action(no == null ? null : DialogAction.customClick((DialogResponseView view, Audience who) -> no.run(), ONCE)).build();
      Dialog dialog = Dialog.create(b -> b.empty().base(base).type(DialogType.confirmation(yesButton, noButton)));
      ((Audience) p).showDialog(dialog);
   }

   private static String read(DialogResponseView view, String key) {
      if (view == null || key == null) {
         return "";
      }

      try {
         String t = view.getText(key);
         if (t != null) {
            return t;
         }
      } catch (Throwable ignored) {
      }

      try {
         Float f = view.getFloat(key);
         if (f != null) {
            return String.valueOf(Math.round(f));
         }
      } catch (Throwable ignored) {
      }

      return "";
   }

   public static void close(Player p) {
      try {
         ((Audience) p).closeDialog();
      } catch (Throwable ignored) {
      }
   }
}
