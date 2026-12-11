package dev.tmdevelopment.flaretokens.feature;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.action.Actions;
import dev.tmdevelopment.flaretokens.util.Compat;
import dev.tmdevelopment.flaretokens.util.ItemSpec;
import dev.tmdevelopment.flaretokens.util.Num;
import dev.tmdevelopment.flaretokens.util.Placeholders;
import dev.tmdevelopment.flaretokens.util.Ver;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

public final class Cheques implements Listener {
   private static final String MARK = "§1§3§3§7§r";
   private static final int SIGNED_LENGTH = 64;
   private final FlareTokens plugin;
   private volatile String secret;
   private final Set<UUID> busy = Collections.newSetFromMap(new ConcurrentHashMap<>());

   public Cheques(FlareTokens plugin) {
      this.plugin = plugin;
   }

   public void secret(String value) {
      this.secret = value;
   }

   private String sign(String id, long amount) {
      String key = this.secret;
      if (key == null) {
         return null;
      } else {
         try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] out = mac.doFinal((id + ":" + amount).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();

            for (int i = 0; i < 8; i++) {
               sb.append(String.format(Locale.ROOT, "%02x", out[i]));
            }

            return sb.toString();
         } catch (Exception var9) {
            return null;
         }
      }
   }

   private static boolean same(String a, String b) {
      return a != null && b != null ? MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8)) : false;
   }

   public ItemStack create(Player owner, long amount) {
      ItemSpec spec = ItemSpec.of(this.plugin.getConfig().getConfigurationSection("cheque.item"), "config.yml > cheque.item");
      String a = String.valueOf(amount);
      org.bukkit.entity.Player tipBefore = dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(owner);
      ItemStack item;
      try {
         item = spec.build(
            s -> Placeholders.apply(s, owner, "{amount}", a, "{amount_formatted}", Num.shortFormat(amount), "{amount_commas}", Num.commas(amount))
         );
      } finally {
         dev.tmdevelopment.flaretokens.visual.Tooltips.viewer(tipBefore);
      }
      item.setAmount(1);
      ItemMeta meta = item.getItemMeta();
      if (meta == null) {
         return item;
      } else {
         String id = UUID.randomUUID().toString().replace("-", "");
         String sig = this.sign(id, amount);
         if (Ver.atLeast(14)) {
            ChequeData.write(this.plugin, meta, amount);
            if (sig != null) {
               ChequeData.sign(this.plugin, meta, id, sig);
            }
         } else {
            List<String> lore = meta.hasLore() ? new ArrayList<>(meta.getLore()) : new ArrayList<>();
            String text = sig == null ? a : String.format(Locale.ROOT, "%016x", amount) + id + sig;
            StringBuilder hidden = new StringBuilder("§1§3§3§7§r");

            for (char c : text.toCharArray()) {
               hidden.append('§').append(c);
            }

            lore.add(hidden.toString());
            meta.setLore(lore);
         }

         item.setItemMeta(meta);
         return item;
      }
   }

   private boolean acceptUnsignedLore() {
      return this.plugin.getConfig().getBoolean("cheque.accept-unsigned-lore", !Ver.atLeast(14));
   }

   public long read(ItemStack item) {
      Cheques.Cheque c = this.parse(item);
      return c != null && c.valid ? c.amount : 0L;
   }

   Cheques.Cheque parse(ItemStack item) {
      if (item == null) {
         return null;
      } else {
         ItemMeta meta = item.getItemMeta();
         if (meta == null) {
            return null;
         } else {
            if (Ver.atLeast(14)) {
               long v = ChequeData.read(this.plugin, meta);
               if (v > 0L) {
                  String[] sig = ChequeData.signature(this.plugin, meta);
                  if (sig != null) {
                     return new Cheques.Cheque(v, sig[0], same(sig[1], this.sign(sig[0], v)));
                  }

                  return new Cheques.Cheque(v, null, this.secret == null || this.plugin.getConfig().getBoolean("cheque.accept-unsigned", true));
               }
            }

            if (!meta.hasLore()) {
               return null;
            } else {
               for (String line : meta.getLore()) {
                  if (line.startsWith("§1§3§3§7§r")) {
                     String text = line.substring("§1§3§3§7§r".length()).replace("§", "");

                     try {
                        if (text.length() == 64) {
                           long amount = Long.parseLong(text.substring(0, 16), 16);
                           String id = text.substring(16, 48);
                           return new Cheques.Cheque(amount, id, amount > 0L && same(text.substring(48), this.sign(id, amount)));
                        }

                        long amount = Long.parseLong(text);
                        return new Cheques.Cheque(amount, null, amount > 0L && this.acceptUnsignedLore());
                     } catch (NumberFormatException var9) {
                        return new Cheques.Cheque(0L, null, false);
                     }
                  }
               }

               return null;
            }
         }
      }
   }

   @EventHandler(
      priority = EventPriority.HIGH
   )
   public void onInteract(PlayerInteractEvent e) {
      if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) {
         if (Compat.isMainHand(e)) {
            Player p = e.getPlayer();
            ItemStack hand = Compat.hand(p);
            Cheques.Cheque cheque = this.parse(hand);
            if (cheque != null && dev.tmdevelopment.flaretokens.feature.Showcase.in(p)) {
               // showcase: a real cheque is not cashed into demo tokens
               e.setCancelled(true);
               dev.tmdevelopment.flaretokens.feature.Showcase.deny(p);
               return;
            }
            if (cheque != null) {
               e.setCancelled(true);
               if (!cheque.valid) {
                  this.plugin.lang().send(p, "withdraw.invalid");
               } else {
                  long value = cheque.amount;
                  if (!p.hasPermission("flaretokens.redeem") && !p.hasPermission("flaretokens.withdraw")) {
                     this.plugin.lang().send(p, "general.no-permission");
                  } else if (isCreative(p) && !p.hasPermission("flaretokens.redeem.creative")) {
                     this.plugin.lang().send(p, "withdraw.creative");
                  } else if (this.plugin.tokens().isLoaded(p.getUniqueId())) {
                     // the maximum balance: the cheque stays in the hand when it does not fit
                     long room = this.plugin.economy().room(p.getUniqueId(), this.plugin.tokens().balance(p.getUniqueId()));
                     int wanted = cheque.id == null && p.isSneaking() ? hand.getAmount() : 1;
                     if (value > 0L && room < value * wanted) {
                        this.plugin.lang().send(p, "economy.cheque-full", "{max}", Num.commas(this.plugin.economy().maxBalance()));
                        return;
                     }

                     if (cheque.id == null) {
                        int count = p.isSneaking() ? hand.getAmount() : 1;
                        long total = value * count;
                        if (total / count == value) {
                           long result = this.plugin.tokens().give(p.getUniqueId(), p.getName(), total, "cheque").getNow(-1L);
                           if (result >= 0L) {
                              takeFromHand(p, hand, count);
                              this.redeemed(p, total);
                           }
                        }
                     } else if (this.busy.add(p.getUniqueId())) {
                        ItemStack one = hand.clone();
                        one.setAmount(1);
                        takeFromHand(p, hand, 1);
                        this.plugin.tokens().claim(p.getUniqueId(), "chq-" + cheque.id).whenComplete((first, error) -> {
                           this.busy.remove(p.getUniqueId());
                           if (error == null) {
                              if (!Boolean.TRUE.equals(first)) {
                                 if (p.isOnline()) {
                                    this.plugin.lang().send(p, "withdraw.used");
                                 }
                              } else {
                                 long resultx = this.plugin.tokens().give(p.getUniqueId(), p.getName(), value, "cheque").getNow(0L);
                                 if (p.isOnline() && resultx != -2L) {
                                    this.redeemed(p, value);
                                 }
                              }
                           } else {
                              if (p.isOnline()) {
                                 Map<Integer, ItemStack> left = p.getInventory().addItem(new ItemStack[]{one});

                                 for (ItemStack it : left.values()) {
                                    p.getWorld().dropItemNaturally(p.getLocation(), it);
                                 }

                                 this.plugin.lang().send(p, "withdraw.error");
                              }
                           }
                        });
                     }
                  }
               }
            }
         }
      }
   }

   private static void takeFromHand(Player p, ItemStack hand, int count) {
      if (hand.getAmount() <= count) {
         Compat.setHand(p, null);
      } else {
         hand.setAmount(hand.getAmount() - count);
         Compat.setHand(p, hand);
      }
   }

   private void redeemed(Player p, long total) {
      this.plugin
         .lang()
         .send(p, "withdraw.redeemed", "{amount}", String.valueOf(total), "{amount_commas}", Num.commas(total), "{amount_formatted}", Num.shortFormat(total));
      Actions.sound(p, "sounds.redeem");
   }

   private static boolean isCreative(Player p) {
      String mode = String.valueOf(p.getGameMode());
      return mode.equals("CREATIVE");
   }

   @EventHandler(
      priority = EventPriority.HIGH,
      ignoreCancelled = true
   )
   public void onPlace(BlockPlaceEvent e) {
      if (this.parse(e.getItemInHand()) != null) {
         e.setCancelled(true);
      }
   }

   static final class Cheque {
      final long amount;
      final String id;
      final boolean valid;

      Cheque(long amount, String id, boolean valid) {
         this.amount = amount;
         this.id = id;
         this.valid = valid;
      }
   }
}
