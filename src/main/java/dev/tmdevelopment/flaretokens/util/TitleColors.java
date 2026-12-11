package dev.tmdevelopment.flaretokens.util;

import java.util.Locale;

/**
 * The colour of an item name written as {color}: it follows the icon (gold for gold, green for emeralds, wood for
 * chests...), so a menu full of buttons is easy to read at a glance. Names of the admin menus use it.
 */
public final class TitleColors {

    public static final String DEFAULT = "&#C9A7FF";

    // first match wins: the more specific words are before the generic ones
    private static final String[][] WORDS = {
            {"NETHER_STAR", "&#E9E4FF"}, {"BOOKSHELF", "&#E0A96D"},
            {"EXPERIENCE", "&#B8F05A"},
            {"ENDER_PEARL", "&#4FD1C5"}, {"ENDER_EYE", "&#4FD1C5"}, {"ENDER_CHEST", "&#4FD1C5"},
            {"REDSTONE", "&#FF6B6B"}, {"TNT", "&#FF6B6B"}, {"BARRIER", "&#FF6B6B"}, {"LAVA", "&#FF8A4C"},
            {"GOLD", "&#FFD166"}, {"CLOCK", "&#FFD166"}, {"SUNFLOWER", "&#FFD166"}, {"BELL", "&#FFD166"}, {"HONEY", "&#FFD166"},
            {"EMERALD", "&#5EE08E"}, {"SLIME", "&#8BE36B"}, {"LIME", "&#8BE36B"}, {"GREEN", "&#5EE08E"},
            {"OAK_SAPLING", "&#8BE36B"}, {"FERN", "&#8BE36B"}, {"GRASS", "&#8BE36B"},
            {"DIAMOND", "&#6FE3F2"}, {"PRISMARINE", "&#6FE3F2"}, {"CYAN", "&#6FE3F2"}, {"LIGHT_BLUE", "&#7CC4FF"},
            {"HEART_OF_THE_SEA", "&#6FE3F2"}, {"BEACON", "&#6FE3F2"},
            {"LAPIS", "&#6F9BFF"}, {"BLUE", "&#6F9BFF"}, {"WATER", "&#6F9BFF"},
            {"AMETHYST", "&#C9A7FF"}, {"PURPLE", "&#C9A7FF"}, {"MAGENTA", "&#E08BFF"}, {"ENCHANT", "&#C9A7FF"},
            {"SHULKER", "&#C9A7FF"}, {"DRAGON", "&#C9A7FF"}, {"END_", "&#E9E4FF"},
            {"PINK", "&#FF8FC7"}, {"RED", "&#FF6B6B"},
            {"ORANGE", "&#FFA552"}, {"BLAZE", "&#FFA552"}, {"FIRE", "&#FFA552"}, {"MAGMA", "&#FFA552"}, {"PUMPKIN", "&#FFA552"},
            {"YELLOW", "&#FFE066"},
            {"COMPARATOR", "&#FF7A7A"}, {"REPEATER", "&#FF7A7A"}, {"PAINTING", "&#FFB86B"},
            {"PAPER", "&#F7DFA0"}, {"BOOK", "&#F7DFA0"}, {"MAP", "&#7FE0C2"}, {"NAME_TAG", "&#FF9ECF"}, {"FEATHER", "&#DDEBFF"},
            {"QUARTZ", "&#DDEBFF"}, {"WHITE", "&#DDEBFF"}, {"SNOW", "&#BFE3FF"}, {"BONE", "&#F7DFA0"}, {"STRING", "&#DDEBFF"},
            {"HEAD", "&#8FD3FF"}, {"SKULL", "&#8FD3FF"}, {"ARROW", "&#DDEBFF"},
            {"CHEST", "&#E0A96D"}, {"BARREL", "&#E0A96D"}, {"OAK", "&#E0A96D"}, {"SPRUCE", "&#E0A96D"}, {"BIRCH", "&#E0A96D"},
            {"SIGN", "&#E0A96D"}, {"CRAFTING", "&#E0A96D"}, {"JUKEBOX", "&#E0A96D"}, {"NOTE_BLOCK", "&#E0A96D"},
            {"BOOKSHELF", "&#E0A96D"}, {"DOOR", "&#E0A96D"}, {"LEATHER", "&#D19A6B"}, {"BROWN", "&#D19A6B"}, {"BUNDLE", "&#D19A6B"},
            {"IRON", "&#D6DAE0"}, {"HOPPER", "&#BFC5CE"}, {"ANVIL", "&#BFC5CE"}, {"STONE", "&#BFC5CE"}, {"COBBLE", "&#BFC5CE"},
            {"MINECART", "&#BFC5CE"}, {"SHEARS", "&#D6DAE0"}, {"COMPASS", "&#D6DAE0"}, {"LIGHT_GRAY", "&#BFC5CE"}, {"GRAY", "&#A7ADB7"},
            {"BLACK", "&#A7ADB7"}, {"OBSIDIAN", "&#B38CFF"}, {"COAL", "&#A7ADB7"}, {"WITHER", "&#A7ADB7"},
    };

    // a symbol for each admin item, used in place of the dot of its values and in the list of the settings home;
    // only symbols drawn in the pixel font of the game (font/nonlatin_european), so they all have the same size
    private static final java.util.Map<String, String> SYMBOLS = new java.util.HashMap<>();
    static {
        String[][] all = {
                {"pay", "⇄"}, {"pay-offline", "☽"}, {"cheques", "✉"}, {"pay-min", "▼"}, {"pay-cooldown", "⌛"}, {"first-join", "☺"},
                {"shop", "⌂"}, {"main-shop", "⚑"}, {"confirm-above", "✔"}, {"sale", "☄"}, {"menus", "☰"}, {"web", "✎"},
                {"menu-skins", "◆"}, {"pack.toggle", "◆"}, {"pack.core", "⚡"}, {"pack.state", "⇒"}, {"pack.you", "◎"}, {"pack.menus", "☰"}, {"pack.guide", "✎"},
                {"quests", "⚔"}, {"seasons", "☀"}, {"titles", "❣"}, {"drops", "☠"}, {"extras", "⚗"},
                {"access", "⛨"}, {"top", "▲"}, {"history", "⌚"},
                {"look-aliases", "⌘"}, {"look-currency", "●"}, {"look-currency-one", "○"}, {"look-prefix", "▶"}, {"look-title", "◇"}, {"language", "⚐"},
                {"sounds", "♫"}, {"sound", "♪"},
                {"requests", "⏪"}, {"max-balance", "⏹"}, {"earn-limit", "⏸"}, {"pay-limit", "⏺"},
                {"interest", "♦"}, {"wealth-tax", "♠"}, {"bounty", "☻"}, {"lottery", "⚅"}, {"economy-today", "∑"},
                {"update-check", "⏳"}, {"look-import", "◀"}, {"look-migrate", "↔"}, {"look-reset", "❌"},
                {"opt.interest", "♦"}, {"opt.wealth-tax", "♠"}, {"opt.format", "≈"}, {"opt.pay", "⇄"}, {"opt.cheques", "✉"}, {"opt.requests", "⏪"}, {"opt.exchange", "↔"}, {"opt.signs", "⌂"}, {"opt.shop-more", "⌘"}, {"opt.daily", "☀"}, {"opt.playtime", "⌛"}, {"opt.votes", "✔"}, {"opt.boosters", "⚡"}, {"opt.titles", "❣"}, {"opt.seasons", "☽"}, {"opt.season-rewards", "★"}, {"opt.bounty", "☻"}, {"opt.lottery", "⚅"}, {"opt.codes", "✎"}, {"opt.top", "▲"}, {"opt.history", "⌚"}, {"opt.toasts", "⏏"}, {"opt.tooltips", "◘"}, {"opt.tip-style", "◘"}, {"opt.dialogs", "□"}, {"opt.dialog-pay", "⇄"}, {"opt.dialog-buy", "⌂"}, {"opt.dialog-undo", "⏮"}, {"opt.leaderboards", "∑"}, {"opt.podiums", "★"}, {"opt.lb-board", "∑"}, {"opt.pd-board", "★"}, {"opt.lbs-look", "◆"}, {"opt.lbs-text", "✎"}, {"opt.lbs-color", "♥"}, {"opt.pds-look", "◆"}, {"opt.pds-text", "✎"}, {"opt.auto-install", "▼"}, {"opt.storage", "◎"}, {"opt.network", "⇔"}, {"opt.discord", "♪"}, {"opt.on", "●"}, {"opt.daily-milestones", "★"}, {"opt.toast-daily", "☀"}, {"opt.dm-day", "★"}, {"opt.dm-toast", "⏏"}, {"opt.dm-actions", "⌘"}, {"opt.stats", "≥"}, {"opt.alert-earned", "⚠"}, {"opt.pack-files", "◘"}, {"opt.toast-test", "▶"}, {"opt.dialog-try", "▶"}, {"opt.tip-try", "▶"}, {"opt.lottery-draw", "⚅"}, {"opt.board-move", "⇒"}, {"opt.board-tp", "⇒"}, {"opt.board-delete", "✘"}, {"opt.tip-delete", "✘"}, {"opt.lb-new", "☆"}, {"opt.pd-new", "☆"}, {"opt.tip-new", "☆"}, {"opt.pd-place", "▼"}, {"opt.pd-title-here", "▲"}, {"opt.pd-title-auto", "△"}, {"opt.top-open", "▶"}, {"opt.mysql-password", "⛨"}, {"opt.discord-webhook", "⛨"},
        };
        for (String[] a : all) {
            SYMBOLS.put(a[0], a[1]);
        }
    }

    /** The symbol of a settings item from its message path ("gui.settings.pay" gives ⇄); null if it has none. */
    public static String symbol(String path) {
        if (path == null || !path.startsWith("gui.settings.")) {
            return null;
        }

        String key = path.substring(13);
        String found = SYMBOLS.get(key);
        if (found == null && key.startsWith("menu-skins")) {
            found = SYMBOLS.get("menu-skins");
        }

        if (found == null && key.startsWith("pack.core")) {
            found = SYMBOLS.get("pack.core");
        }

        if (found == null && key.startsWith("opt.")) {
            // the options of the submenus without a symbol of their own: one that fits the words of the name
            found = byWords(key.substring(4));
        }

        return found;
    }

    /** Bright colours for symbols whose icon is grey (an item turned off, iron, stone...): the symbol stays coloured. */
    private static final String[] BRIGHT = {"&#FFC83D", "&#7FE0C2", "&#8FD3FF", "&#FF9ECF", "&#B388FF", "&#FFB86B", "&#5EE08E", "&#FF7A7A", "&#E07BFF", "&#6FD6FF"};

    /** The colour of a symbol: the colour of its icon, or a bright one of its own when the icon is grey. */
    public static String symbolColor(String material, String path) {
        String c = of(material);
        try {
            int rgb = Integer.parseInt(c.substring(2), 16);
            float[] hsb = java.awt.Color.RGBtoHSB(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, null);
            if (hsb[1] >= 0.25F) {
                return c;
            }
        } catch (RuntimeException ignored) {
        }

        int h = path == null ? 0 : Math.abs(path.hashCode());
        return BRIGHT[h % BRIGHT.length];
    }

    private static final String[][] WORDS_SYMBOLS = {
            {"delete", "✘"}, {"tp", "⇒"}, {"move", "⇒"}, {"try", "▶"}, {"test", "▶"}, {"open", "▶"}, {"new", "☆"},
            {"password", "⛨"}, {"webhook", "⛨"}, {"ip", "⛨"}, {"color", "●"}, {"colour", "●"}, {"background", "●"}, {"bg-", "●"},
            {"border", "◇"}, {"corner", "◇"}, {"inner", "◇"}, {"separator", "◇"}, {"opacity", "◎"}, {"through", "◎"}, {"shadow", "◎"},
            {"min", "▼"}, {"max", "▲"}, {"above", "▲"}, {"limit", "▲"}, {"top", "▲"}, {"bold", "▲"},
            {"percent", "%"}, {"tax", "%"}, {"cut", "%"}, {"keep", "%"},
            {"cooldown", "⌛"}, {"expire", "⌛"}, {"every", "⌛"}, {"refresh", "⌛"}, {"sync", "⌛"}, {"days", "⌛"}, {"fade", "⌛"}, {"stay", "⌛"},
            {"length", "⌛"}, {"minutes", "⌛"}, {"afk", "⌛"}, {"times", "⌚"}, {"start", "⏵"}, {"end", "⏹"}, {"timezone", "⌚"},
            {"header", "✎"}, {"footer", "✎"}, {"title", "✎"}, {"name", "✎"}, {"label", "✎"}, {"text", "✎"}, {"line", "✎"}, {"body", "✎"},
            {"rank", "✎"}, {"empty", "○"}, {"yes", "✔"}, {"no", "✘"}, {"escape", "✘"},
            {"size", "↔"}, {"width", "↔"}, {"scale", "↔"}, {"height", "⇔"}, {"padding", "↔"}, {"gap", "↔"}, {"range", "↔"}, {"step", "↔"},
            {"icon", "◘"}, {"item", "◘"}, {"hand", "◘"}, {"armor", "◘"}, {"statue", "◘"}, {"style", "◘"}, {"frame", "◘"}, {"layout", "◘"}, {"billboard", "◘"},
            {"broadcast", "☄"}, {"announce", "☄"}, {"notify", "☄"}, {"remind", "☄"}, {"alert", "⚠"},
            {"players", "☺"}, {"player", "☺"}, {"offline", "☽"}, {"tickets", "⚅"}, {"price", "⇄"}, {"buy", "⇄"}, {"sell", "⇄"},
            {"reward", "★"}, {"participation", "★"}, {"tokens", "●"}, {"amount", "●"}, {"pot", "●"}, {"xp", "☆"},
            {"history", "⌚"}, {"season", "☽"}, {"daily", "☀"}, {"quest", "⚔"}, {"vote", "✔"}, {"playtime", "⌛"},
            {"commands", "⌘"}, {"command", "⌘"}, {"toolbar", "✂"}, {"editor", "✎"}, {"web", "✎"}, {"logs", "✎"},
            {"install", "▼"}, {"papi", "▼"}, {"vault", "▼"}, {"mysql", "◎"}, {"storage", "◎"}, {"table", "◎"}, {"flags", "⌘"},
            {"server", "⇔"}, {"network", "⇔"}, {"discord", "♪"}, {"sale", "☄"}, {"booster", "⚡"}, {"bar", "◘"},
            {"glow", "☆"}, {"repeat", "⇄"}, {"mode", "◘"}, {"reset", "✘"}, {"ranking", "▲"}, {"applies", "⚡"},
            {"thousands", "≈"}, {"symbol", "◆"}, {"position", "⇔"}, {"suffixes", "≈"}, {"caps", "✎"}, {"milestones", "★"},
    };

    private static String byWords(String key) {
        // the last word says what it is ("daily-repeat" → repeat): words are read from the end, whole words only
        String[] parts = key.split("-");
        for (int i = parts.length - 1; i >= 0; i--) {
            for (String[] w : WORDS_SYMBOLS) {
                String word = w[0].endsWith("-") ? w[0].substring(0, w[0].length() - 1) : w[0];
                if (parts[i].equals(word) || word.length() >= 4 && parts[i].startsWith(word)) {
                    return w[1];
                }
            }
        }

        return "◆";
    }

    private TitleColors() {
    }

    public static String of(String material) {
        if (material == null) return DEFAULT;
        String m = material.toUpperCase(Locale.ROOT);
        if (m.startsWith("HEAD:") || m.startsWith("BASE64:") || m.startsWith("TEXTURE:")) return "&#8FD3FF";
        int colon = m.indexOf(':');
        if (colon >= 0 && !m.startsWith("MINECRAFT:")) m = m.substring(0, colon);
        if (m.startsWith("MINECRAFT:")) m = m.substring(10);
        for (String[] w : WORDS) if (m.contains(w[0])) return w[1];
        return DEFAULT;
    }

    private static final String VALUE = "&#9A95B0<sc>";
    private static final String HINT = "&#7D7893[";
    private static final String BULLET = "&#5F5A70 ▪ ";

    /**
     * "{color}Payments" becomes "Payments · Enabled": a gradient in the colour of the icon, and the
     * first short value of the lore (status, current...) after a dot, to read it without opening the tooltip.
     * "{color!}" is the same in bold, for the main buttons.
     */
    public static String title(String shown, String material, String value) {
        boolean bold = shown.contains("{color!}");
        String token = bold ? "{color!}" : "{color}";
        int at = shown.indexOf(token);
        String before = shown.substring(0, at);
        String rest = shown.substring(at + token.length());
        String base = of(material);
        String hex = base.substring(2);
        String light = lighter(hex);
        StringBuilder b = new StringBuilder(before);
        b.append(base);
        if (rest.indexOf('&') >= 0 || rest.indexOf('<') >= 0) {
            // own colours in the name: keep them
            b.append(bold ? "&l" : "").append(rest);
        } else {
            b.append("<gradient:#").append(hex).append(":#").append(light).append('>');
            b.append(bold ? "<bold>" + rest + "</bold>" : rest).append("</gradient>");
        }

        if (value != null) {
            b.append(" &#5F5A70· ").append(value);
        }

        return b.toString();
    }

    /** The last short value of the lore ("status Enabled" gives "Enabled"), shown next to the title; null if none. */
    public static String peek(java.util.List<String> lore, java.util.function.UnaryOperator<String> resolve) {
        Object[] at = peekAt(lore, resolve);
        return at == null ? null : (String) at[0];
    }

    /** The value shown next to the title, and where it is in the lore: {value, line, part}; null if none. */
    public static Object[] peekAt(java.util.List<String> lore, java.util.function.UnaryOperator<String> resolve) {
        return peekAt(lore, resolve, 18);
    }

    /** The same, with values up to max letters (the settings home shows longer ones too). */
    public static Object[] peekAt(java.util.List<String> lore, java.util.function.UnaryOperator<String> resolve, int max) {
        if (lore == null) {
            return null;
        }

        Object[] found = null;
        for (int i = 0; i < lore.size(); i++) {
            String line = lore.get(i);
            if (line == null || !line.startsWith(VALUE)) {
                continue;
            }

            String r = resolve == null ? line : resolve.apply(line);
            String[] parts = r.split(" &#7D7893· (?=&#9A95B0<sc>)");
            String last = parts[parts.length - 1];
            int end = last.indexOf("</sc>");
            if (end < 0) {
                continue;
            }

            String v = last.substring(end + 5).trim();
            String plain = v.replaceAll("<[^>]*>|&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "").trim();
            if (plain.isEmpty() || plain.equals("-") || plain.length() > max || v.contains("\n")) {
                continue;
            }

            found = new Object[]{v.startsWith("&") || v.startsWith("<") ? v : "&#F4F1FF" + v, i, parts.length - 1};
        }

        return found;
    }

    /**
     * The lore of an admin menu item, in blocks: an empty line under the name, the description, the values (one per
     * line, with a dot) and the clicks, each block apart.
     */
    public static java.util.List<String> layout(java.util.List<String> lore) {
        return layout(lore, -1, -1);
    }

    /** The same, without the value at (line, part): it is already written next to the title. */
    public static java.util.List<String> layout(java.util.List<String> lore, int skipLine, int skipPart) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (lore == null || lore.isEmpty()) {
            return out;
        }

        int last = -1; // 0 description, 1 value, 2 click
        out.add("");
        for (int li = 0; li < lore.size(); li++) {
            String raw = lore.get(li);
            if (raw == null || raw.trim().isEmpty()) {
                // an empty line written on purpose (the description, then the list of a submenu) stays
                if (last >= 0 && !out.get(out.size() - 1).isEmpty()) {
                    out.add("");
                }
                continue;
            }

            int kind = raw.startsWith(VALUE) ? 1 : (raw.startsWith(HINT) ? 2 : 0);
            java.util.List<String> parts = new java.util.ArrayList<>();
            if (kind == 1) {
                String[] split = raw.split(" &#7D7893· (?=&#9A95B0<sc>)");
                for (int pi = 0; pi < split.length; pi++) {
                    if (li != skipLine || pi != skipPart) {
                        parts.add(split[pi]);
                    }
                }

                if (parts.isEmpty()) {
                    continue;
                }
            }
            if (last >= 0 && kind != last && !out.get(out.size() - 1).isEmpty()) {
                out.add("");
            }

            if (kind == 1) {
                // "items 11 · products 4" becomes two lines
                for (String part : parts) {
                    out.add(BULLET + part);
                }
            } else {
                out.add(raw);
            }

            last = kind;
        }

        while (!out.isEmpty() && out.get(out.size() - 1).isEmpty()) {
            out.remove(out.size() - 1);
        }

        return out;
    }

    /**
     * The second colour of the gradient: the same colour a little further on the colour wheel and fully lit, so names
     * stay colourful instead of fading to white. Greys and whites keep their own tone.
     */
    private static String lighter(String hex) {
        try {
            int rgb = Integer.parseInt(hex, 16);
            float[] hsb = java.awt.Color.RGBtoHSB((rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, null);
            if (hsb[1] < 0.2F) {
                return hex;
            }
            float hue = (hsb[0] + 0.965F) % 1.0F;
            float sat = Math.min(1.0F, hsb[1] + 0.15F);
            int out = java.awt.Color.HSBtoRGB(hue, sat, 1.0F) & 0xFFFFFF;
            return String.format("%06X", out);
        } catch (NumberFormatException e) {
            return "FFFFFF";
        }
    }
}
