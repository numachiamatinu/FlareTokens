package dev.tmdevelopment.flaretokens.menu;

import dev.tmdevelopment.flaretokens.FlareTokens;
import dev.tmdevelopment.flaretokens.config.ConfigWriter;
import dev.tmdevelopment.flaretokens.util.Compat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Picks the sound of one event (settings, page 4) by ear: every sound of this server version, sorted in categories and
 * groups. Left click plays it, right click uses it. Three levels: categories, groups of a category, sounds.
 */
public final class SoundMenu extends Gui {

    /** Categories in the order they are shown; the first word of the sound name decides (anything else is "other"). */
    private static final String[] CATEGORIES = {"suggested", "entity", "block", "item", "ui", "ambient", "music", "other"};
    // every category its own icon, none like the note block of the top item or the sounds
    private static final String[] CATEGORY_ICONS = {"NETHER_STAR", "SKELETON_SKULL", "GRASS_BLOCK", "IRON_SWORD", "OAK_SIGN", "WATER_BUCKET", "MUSIC_DISC_CAT", "BOOKSHELF"};
    private static final String[] CATEGORY_ICONS_OLD = {"NETHER_STAR", "BONE", "GRASS", "IRON_SWORD", "SIGN", "WATER_BUCKET", "GREEN_RECORD", "BOOKSHELF"};
    /** Suggested alone in the middle, the other seven on the row under it. */
    private static final int[] CATEGORY_SLOTS = {13, 19, 20, 21, 22, 23, 24, 25};
    private static final List<String> SUGGESTED = Arrays.asList(
            "ENTITY_EXPERIENCE_ORB_PICKUP", "ENTITY_PLAYER_LEVELUP", "ENTITY_ITEM_PICKUP", "ENTITY_VILLAGER_YES", "ENTITY_VILLAGER_NO",
            "ENTITY_VILLAGER_TRADE", "ENTITY_ARROW_HIT_PLAYER", "ENTITY_FIREWORK_ROCKET_TWINKLE", "ENTITY_ENDERMAN_TELEPORT", "ENTITY_BAT_TAKEOFF",
            "BLOCK_NOTE_BLOCK_PLING", "BLOCK_NOTE_BLOCK_BELL", "BLOCK_NOTE_BLOCK_CHIME", "BLOCK_NOTE_BLOCK_HARP", "BLOCK_NOTE_BLOCK_BASS",
            "BLOCK_CHEST_OPEN", "BLOCK_CHEST_CLOSE", "BLOCK_ENDER_CHEST_OPEN", "BLOCK_BARREL_OPEN", "BLOCK_ANVIL_LAND", "BLOCK_ANVIL_USE",
            "BLOCK_AMETHYST_BLOCK_CHIME", "BLOCK_BEACON_ACTIVATE", "BLOCK_ENCHANTMENT_TABLE_USE", "BLOCK_LEVER_CLICK",
            "UI_BUTTON_CLICK", "UI_TOAST_CHALLENGE_COMPLETE", "UI_TOAST_IN", "ITEM_BOOK_PAGE_TURN", "ITEM_ARMOR_EQUIP_GOLD", "ITEM_TOTEM_USE",
            // names of the versions before 1.9
            "ORB_PICKUP", "LEVEL_UP", "ITEM_PICKUP", "VILLAGER_YES", "VILLAGER_NO", "NOTE_PLING", "NOTE_PIANO", "NOTE_BASS", "CLICK",
            "CHEST_OPEN", "CHEST_CLOSE", "ANVIL_LAND", "ANVIL_USE", "SUCCESSFUL_HIT", "ENDERMAN_TELEPORT", "BAT_TAKEOFF", "FIREWORK_TWINKLE");
    private static final int[] LIST_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};

    private static volatile List<String> all;

    private final String key;
    private final String category;
    private final String group;
    private final int page;

    public SoundMenu(FlareTokens plugin, Player viewer, String key) {
        this(plugin, viewer, key, null, null, 0);
    }

    private SoundMenu(FlareTokens plugin, Player viewer, String key, String category, String group, int page) {
        super(plugin, viewer);
        this.key = key;
        this.category = category;
        this.group = group;
        this.page = Math.max(0, page);
    }

    /** Every sound name of this server, sorted. Read once. */
    public static List<String> all() {
        List<String> a = all;
        if (a != null) return a;
        List<String> out = new ArrayList<>();
        try {
            // the constants of the class, on every version (enum before 1.21.3, interface after): the same names
            // the sound options and the [sound] action take
            for (java.lang.reflect.Field f : Sound.class.getFields()) {
                if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) && Sound.class.isAssignableFrom(f.getType())
                        && f.getName().matches("[A-Z0-9_]{1,80}")) {
                    out.add(f.getName());
                }
            }
        } catch (Throwable t) {
            // no list on this server: nothing to browse, the name can still be written in chat
        }
        Collections.sort(out);
        all = Collections.unmodifiableList(out);
        return all;
    }

    private static String categoryOf(String sound) {
        int i = sound.indexOf('_');
        String first = (i < 0 ? sound : sound.substring(0, i)).toLowerCase(Locale.ROOT);
        for (int c = 1; c < CATEGORIES.length - 1; c++) if (CATEGORIES[c].equals(first)) return first;
        return "other";
    }

    /** Sounds of a category, in order. */
    private static List<String> of(String category) {
        List<String> out = new ArrayList<>();
        if (category.equals("suggested")) {
            for (String s : SUGGESTED) if (Collections.binarySearch(all(), s) >= 0) out.add(s);
            return out;
        }
        for (String s : all()) if (categoryOf(s).equals(category)) out.add(s);
        return out;
    }

    /** ENTITY_PLAYER_LEVELUP is in the group PLAYER; a sound of "other" is grouped by its first word. */
    private static String groupOf(String category, String sound) {
        String[] parts = sound.split("_");
        if (category.equals("other")) return parts[0];
        return parts.length > 1 ? parts[1] : parts[0];
    }

    private static Map<String, List<String>> groups(String category) {
        Map<String, List<String>> out = new TreeMap<>();
        for (String s : of(category)) out.computeIfAbsent(groupOf(category, s), k -> new ArrayList<>()).add(s);
        return out;
    }

    private String eventName() {
        return this.lang().raw("gui.settings.sound-names." + this.key);
    }

    private String current() {
        return this.plugin.getConfig().getString("sounds." + this.key, "");
    }

    private int pages() {
        int n;
        if (this.category == null) return 1;
        if (this.group != null) n = groups(this.category).getOrDefault(this.group, Collections.emptyList()).size();
        else n = grouped() ? groups(this.category).size() : of(this.category).size();
        return Math.max(1, (n + LIST_SLOTS.length - 1) / LIST_SLOTS.length);
    }

    /** A category small enough to show at once has no groups. */
    private boolean grouped() {
        return !this.category.equals("suggested") && of(this.category).size() > LIST_SLOTS.length * 2;
    }

    @Override
    protected String title() {
        String where = this.category == null ? "" : this.lang().raw("gui.sound-menu.categories." + this.category);
        if (this.group != null) where = this.group.toLowerCase(Locale.ROOT);
        return this.lang().raw("gui.sound-menu.title")
                .replace("{event}", eventName())
                .replace("{where}", where)
                .replace("{page}", String.valueOf(Math.min(this.page, pages() - 1) + 1))
                .replace("{pages}", String.valueOf(pages()));
    }

    @Override
    protected int rows() {
        return 6;
    }

    @Override
    protected boolean clickSound(int slot) {
        // a sound that is being listened to must not be covered by the click sound
        return this.category == null || (this.group == null && grouped()) || Arrays.binarySearch(LIST_SLOTS, slot) < 0;
    }

    @Override
    protected void build() {
        String now = current();
        // the top item: left click plays the sound in use now, right click keeps it
        this.set(4, this.button(Material.matchMaterial("BELL") != null ? "BELL" : "NOTE_BLOCK", "gui.sound-menu.help", "{event}", eventName(), "{value}", now.isEmpty() ? "-" : now), e -> {
            if (e.isRightClick()) choose(now);
            else if (!now.isEmpty()) Compat.sound(this.viewer, now, 1.0F, 1.0F);
        });
        if (this.category == null) {
            categories();
        } else if (this.group == null && grouped()) {
            groupList();
        } else {
            soundList(this.group != null ? groups(this.category).getOrDefault(this.group, Collections.emptyList()) : of(this.category), now);
        }
        this.set(48, this.button("BARRIER", "gui.sound-menu.none"), e -> choose(""));
        this.set(49, this.button("ARROW", "gui.common.back"), e -> {
            if (this.group != null) new SoundMenu(this.plugin, this.viewer, this.key, this.category, null, 0).openLater();
            else if (this.category != null) new SoundMenu(this.plugin, this.viewer, this.key).openLater();
            else new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.SOUNDS).openLater();
        });
        this.set(50, this.button(Material.matchMaterial("WRITABLE_BOOK") != null ? "WRITABLE_BOOK" : "BOOK", "gui.sound-menu.type"), e -> type(now));
        if (this.page > 0) this.set(45, this.button("ARROW", "gui.common.previous"), e -> go(this.page - 1));
        if (this.page < pages() - 1) this.set(53, this.button("ARROW", "gui.common.next"), e -> go(this.page + 1));
        this.fill();
    }

    private void go(int to) {
        new SoundMenu(this.plugin, this.viewer, this.key, this.category, this.group, to).openLater();
    }

    private void categories() {
        for (int i = 0; i < CATEGORIES.length; i++) {
            String c = CATEGORIES[i];
            int count = of(c).size();
            if (count == 0) continue;
            String icon = Material.matchMaterial(CATEGORY_ICONS[i]) != null ? CATEGORY_ICONS[i] : CATEGORY_ICONS_OLD[i];
            this.set(CATEGORY_SLOTS[i],
                    this.button(icon, "gui.sound-menu.category", "{name}", this.lang().raw("gui.sound-menu.categories." + c), "{count}", String.valueOf(count)),
                    e -> new SoundMenu(this.plugin, this.viewer, this.key, c, null, 0).openLater());
        }
    }

    private void groupList() {
        List<Map.Entry<String, List<String>>> list = new ArrayList<>(groups(this.category).entrySet());
        int from = Math.min(this.page, pages() - 1) * LIST_SLOTS.length;
        for (int i = 0; i < LIST_SLOTS.length && from + i < list.size(); i++) {
            Map.Entry<String, List<String>> g = list.get(from + i);
            this.set(LIST_SLOTS[i],
                    this.button(groupIcon(g.getKey()), "gui.sound-menu.category", "{name}", g.getKey().toLowerCase(Locale.ROOT), "{count}", String.valueOf(g.getValue().size())),
                    e -> new SoundMenu(this.plugin, this.viewer, this.key, this.category, g.getKey(), 0).openLater());
        }
    }

    /** The block, the spawn egg or the item with the name of the group when there is one, else a note block. */
    private String groupIcon(String group) {
        for (String m : new String[]{group, group + "_SPAWN_EGG", group + "_BLOCK", group + "S"}) {
            try {
                Material mat = Material.matchMaterial(m);
                if (mat != null && isItem(mat)) return mat.name();
            } catch (Throwable ignored) {
                // next guess
            }
        }
        return "NOTE_BLOCK";
    }

    private static boolean isItem(Material m) {
        try {
            return (Boolean) Material.class.getMethod("isItem").invoke(m) && !m.name().equals("AIR");
        } catch (Throwable t) {
            return false; // before 1.13 materials are not guessed
        }
    }

    private void soundList(List<String> sounds, String now) {
        int from = Math.min(this.page, pages() - 1) * LIST_SLOTS.length;
        for (int i = 0; i < LIST_SLOTS.length && from + i < sounds.size(); i++) {
            String s = sounds.get(from + i);
            boolean used = s.equalsIgnoreCase(now);
            List<String> lore = new ArrayList<>(this.lang().lines("gui.sound-menu.sound.lore"));
            if (used) lore.addAll(0, this.lang().lines("gui.sound-menu.sound.used"));
            ItemStack it = this.item(used ? "JUKEBOX" : "NOTE_BLOCK", this.lang().raw("gui.sound-menu.sound.name"), lore, used, "{name}", shortName(s), "{key}", s);
            this.set(LIST_SLOTS[i], it, e -> {
                if (e.isRightClick()) choose(s);
                else Compat.sound(this.viewer, s, 1.0F, 1.0F);
            });
        }
    }

    /**
     * ENTITY_PLAYER_LEVELUP in the group PLAYER reads "Levelup", BLOCK_NOTE_BLOCK_PLING in the suggested list
     * "Note block pling": the words that the category and the group already say are left out. The full name is in the lore.
     */
    private String shortName(String sound) {
        List<String> words = new ArrayList<>(Arrays.asList(sound.toLowerCase(Locale.ROOT).split("_")));
        if (words.size() > 1 && Arrays.asList(CATEGORIES).subList(1, CATEGORIES.length - 1).contains(words.get(0))) words.remove(0);
        if (this.group != null && words.size() > 1 && words.get(0).equalsIgnoreCase(this.group)) words.remove(0);
        String out = String.join(" ", words).trim();
        if (out.isEmpty()) out = sound.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(out.charAt(0)) + out.substring(1);
    }

    private void choose(String sound) {
        if (ConfigWriter.set(this.plugin, "config.yml", "sounds." + this.key, sound)) {
            this.plugin.applyConfig();
            this.lang().send(this.viewer, "settings.changed", "{option}", eventName(), "{value}", "&f" + (sound.isEmpty() ? "-" : sound));
            if (!sound.isEmpty()) Compat.sound(this.viewer, sound, 1.0F, 1.0F);
        }
        new SettingsMenu(this.plugin, this.viewer, SettingsMenu.Section.SOUNDS).openLater();
    }

    /** The old way stays: write any name in chat. */
    private void type(String now) {
        this.plugin.chatInput().ask(this.viewer, "settings.ask-sound", now, text -> {
            String v = text.trim().equals("-") ? "" : text.trim().toUpperCase(Locale.ROOT);
            choose(v);
        }, () -> new SoundMenu(this.plugin, this.viewer, this.key, this.category, this.group, this.page).openLater());
    }

    /** For the wiki list: name -> category of every sound of this server. */
    public static Map<String, String> catalogue() {
        Map<String, String> out = new LinkedHashMap<>();
        for (String s : all()) out.put(s, categoryOf(s));
        return out;
    }
}
