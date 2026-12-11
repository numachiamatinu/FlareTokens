# Changelog — FlareTokens

## 4.2.0

The biggest FlareTokens update so far: 16 languages, Folia, eight ways to earn tokens, seasons, floating leaderboards and podiums, a player economy, a new settings menu, a new look for the menus and a web editor. Every new feature that changes the game starts off, so nothing changes on your server until you turn it on.

### Updating from 4.1.x
- Replace the jar and restart. Balances, history, shops and your menu files are kept as they are.
- New options are added to `config.yml` with their comments. Comments you never changed are updated to the new texts; your own values and comments stay.
- `lang/en.yml`: lines you changed stay yours, lines you never touched get the new texts.
- Your menu files are not replaced. New buttons (like Missions in `/tokens menu`) are added only on a free slot inside the menu, and a button you removed is never added back. For the new look, `/tokens menus reset confirm` replaces the default menus and shops (your files are saved first).
- **Command names:** the plugin now registers only `/tokens` and `/flaretokens`. The old aliases `/token`, `/ftokens`, `/ftoken`, `/ft`, `/tmtokens` and `/coins` are gone: if your players use one, add it to `command.aliases` in `config.yml` (or Settings > Look and texts), for example `[coins]`.

### Added
**Platforms and languages**
- **Folia** support in the same jar (1.8.8 to 26.x, Java 8 or newer, Spigot, Paper, Purpur and Folia).
- **16 languages** for chat and menus: `language` in `config.yml` (en, de, es, fr, id, it, ja, ko, nl, pl, pt, ro, ru, tr, uk, zh).
- **Your own names**: extra command names (`command.aliases`), the word of the currency (`currency.name`, for example Coins) and the title of the help (`branding.title`).

**Earning tokens**
- **Votes** with Votifier or NuVotifier (`votes`): tokens per vote, a daily bonus, `/tokens vote` with your vote links. Players who are offline get the tokens too.
- **Missions** (`quests.yml`, `/tokens quests`): 13 types (kill, break, place, fish, craft, play, vote, earn, spend, buy, login, chat, command), daily, weekly, monthly, per season or once, with rotation.
- **Seasons** (`seasons`): a ranking of tokens earned (or balances) for a length, every week, every month or until a date; rewards per place with commands, an archive (`/tokens season history`) and an optional reset of the balances.
- **Drops** also for blocks, ripe crops and fishing (`drops.yml`), and more spawn reasons ignored (spawner eggs, trial spawners).
- **Exchange** of experience levels (`exchange.xp-to-tokens`), no Vault needed.
- **Redeem codes**: `/tokens code create|delete|list`, `/tokens redeem <code>`, with uses and an end date, on every server of a MySQL network.
- **Interest and wealth tax** (`economy.interest`, `economy.wealth-tax`), once a day.
- **Daily milestones** editable in Settings, with a toast for each day.
- **Titles on screen** when a player gets tokens from a mission, daily reward, vote or season (`titles`).

**Player economy**
- **Requests**: `/tokens request <player> <amount>`, paid with one click (`requests`).
- **Bounties**: `/tokens bounty <player> <amount>`, limits, expiry, server cut, protection against alt accounts and placeholders for TAB (`bounty`). Permission `flaretokens.bounty.exempt`.
- **Lottery**: `/tokens lottery`, tickets, draws at your times, a pot that grows (`lottery`).
- **Economy limits**: maximum balance, daily earn limit, daily pay limit and an alert to staff (`economy`), with bypass permissions.
- **Shop signs**: `[Tokens]` on the first line and the shop name on the second (`signs`).

**Shops and menus**
- **Dynamic prices**, **pages** in shops, **quantities** (`bulk`), **limits by hours** and **offers of the day** (rotating items, the same on every server).
- **New look** for the default menus and shops, and menus as small windows (hopper, dropper, furnace, crafting table, brewing stand, anvil).
- **In-game editor** with tools in your inventory (move, copy, delete, undo, preview, rows, add, colours, your own items); your inventory is kept in a file and always comes back (`editor.toolbar`).
- **Web editor**: `/tokens web` gives a link to editor.tmstudio.dev; changes are applied in game with `/tokens web apply <code>` after a backup, `/tokens web try` lets you see them first, `/tokens web undo` takes them back.
- **Drawn menus** (`menu-skins`): a picture behind a menu, made on editor.tmstudio.dev and shown with the free FlareCore plugin. Settings can install FlareCore for you.

**Visuals** (`visuals.yml`, all off by default, each with a fallback for older servers)
- **Floating leaderboards**: `/tokens leaderboard create <name>`, five ready styles (1.19.4+), never saved in the world.
- **Podiums**: `/tokens podium create <name>`, statues of the first players.
- **Toasts** (1.12+) for balance milestones and daily streaks.
- **Tooltip styles** (1.21.2+), drawn into the plugin's own resource pack.
- **Dialog windows** (Paper 1.21.7+) for `/tokens pay` and purchases that ask to confirm.

**Rankings**
- Rankings for today, yesterday, this and last week, this and last month, this year and all time, with up to 100 places, and an option to hide balances of 0.
- Placeholders `%flaretokens_top_daily_<n>_name%` (also `weekly`, `monthly`), `%flaretokens_bounty%`, `%flaretokens_bounty_formatted%`, `%flaretokens_bounty_commas%`, `%flaretokens_bounty_tag%`, `%flaretokens_bounties%`, `%flaretokens_bounty_top_<n>_name%`, `%flaretokens_bounty_top_<n>_amount%`.

**Admin tools**
- **Settings** (`/tokens settings`) in 12 sections: Economy, Payments, Shops and menus, Rewards, Events, Players, Visuals, Look and texts, Sounds, Resource pack, System, Admin log. Every option is a button and is written to your files with its comment.
- **Manage a player** from Settings: balance, history, booster, bounty, daily streak, purchase limits and missions.
- **Economy today**: top earners of the day, unusual ones marked.
- **Admin log** (`admin-log`): who gave, took or set tokens and who changed what; shared on a MySQL network.
- **Undo** lines of the history (shift + right click in the history menu, permission `flaretokens.command.undo`).
- **Import** balances with `/tokens import` from TokenManager, PlayerPoints, CoinsEngine (ExcellentEconomy), BeastTokens, TokenEnchant, GemsEconomy or a file.
- **Help** in groups, with the full usage when you hover a line.

### Improved
- `/tokens migrate` also copies history, daily streaks, earnings, shop limits and stock, not only balances.
- With MySQL, players online on another server of the network count as online.
- The cheque item and its lore can be changed from Settings.

## 4.1.1

### Added
- **Discord messages**: a message in a Discord channel through a webhook when a timed sale or a booster for everyone
  starts, and when a player buys something for at least `discord.purchase-min` tokens. Set `discord.enabled: true`
  and `discord.webhook-url` in config.yml; each message can be turned off, texts are in `lang/en.yml` → `discord`.
  Mentions in product names are blocked and the address is never written in the console.
- **Booster boss bar** (1.9+): while a booster is active players see it with the time left ("2x TOKENS · 45m"),
  for everyone or only for themselves. `booster.bossbar` in config.yml (on by default, color and style),
  texts `booster.bossbar-global` / `bossbar-personal`.
- **Daily button** in `/tokens menu` (new installs): shows the days in a row and if the reward is ready, click to
  claim. It is shown only when daily rewards are on. On existing servers copy the `daily` element from the default
  `menus/tokens.yml` (see the wiki).
- New check `[enabled] <option>` for `show-if` / `hide-if` and actions: `daily`, `playtime`, `exchange`, `booster`,
  `paytoggle`, `drops`.
- Menu texts: `{daily_streak}`, `{daily_status}`, `{daily_time}`, `{booster}`, `{booster_time}` (no PlaceholderAPI
  needed).

## 4.1.0

Four new features. All of them are off by default (boosters work only when you start one), so nothing changes
until you turn them on. The new options are added to config.yml and lang/en.yml on the first start.

### Added
- **Daily reward** (`/tokens daily`): tokens once per day, more for every day in a row (`daily.rewards`, day 1, day 2
  ...). Missing a day starts again from day 1; `repeat-last` decides what happens after the last day. Players get a
  clickable reminder on join when it is ready. A new day starts at midnight of `daily.timezone` (empty = the server
  one). Saved with the balances, so with MySQL it is the same on every server. Turn it on with `daily.enabled: true`.
- **Tokens for time played**: every `playtime.every-minutes` minutes online a player gets `playtime.amount` tokens,
  more with `flaretokens.playtime.<rank>` (`playtime.ranks`). Players who do not move or look around for
  `afk-minutes` are AFK and their timer stops. Message in the action bar, in chat or none. Turn it on with
  `playtime.enabled: true`.
- **Exchange** (`/tokens exchange buy|sell <amount>`): money (Vault) to tokens and tokens to money, with the prices
  in `exchange.buy-price` / `exchange.sell-price` (0 = that way is off; selling must pay less than buying). If the
  economy plugin refuses the money, the tokens are given back. Turn it on with `exchange.enabled: true`.
- **Token boosters**: `/tokens booster <multiplier> <time>` starts a booster for everyone (on every server with
  MySQL), `/tokens booster 2 1h <player>` gives one to a player, `/tokens booster stop [player]` ends it. Shops can
  sell them with the new action `[booster] 2 1h`. They multiply drops, daily rewards and playtime rewards
  (`booster.applies-to`); the highest active booster counts, and a weaker global booster does not replace a stronger
  one. `/tokens booster` shows the active ones to everyone.
- Placeholders: `%flaretokens_booster%`, `%flaretokens_booster_time%`, `%flaretokens_booster_global%`,
  `%flaretokens_booster_global_time%`, `%flaretokens_daily_streak%`, `%flaretokens_daily_ready%`,
  `%flaretokens_daily_time%`, `%flaretokens_playtime_next%`.
- Permissions: `flaretokens.command.daily` and `flaretokens.command.exchange` (everyone),
  `flaretokens.command.booster` (op), `flaretokens.playtime.<rank>`.

## 4.0.5

### Added
- Tax on payments: `pay.tax-percent` in config.yml (default 0 = off). The sender pays the full amount, the receiver
  gets it minus the tax, and the sender sees how much was taken. Decimals work (`2.5`). Players with
  `flaretokens.bypass.tax` pay no tax.
- `/tokens paytoggle` (also `/tokens togglepay`): players can refuse incoming payments. Off by default, the server
  turns it on with `pay.allow-toggle: true`. Saved with the balances, so with MySQL it is the same on every server.
  Permission `flaretokens.command.paytoggle` (everyone).

## 4.0.4

### Fixed
- Closing `/tokens editor` with a menu item still on the cursor removed that item from the menu. It now goes back to
  the slot it was taken from (or the first free one) and is saved.
- On 1.8 - 1.13 the editor showed admins an internal line in the lore of every item (`⚙ ft:i:...`). It is now
  invisible.
- After removing an `open-commands` entry and `/tokens reload`, online players kept seeing the old command in the tab
  completion until they joined again (1.13+): the command list is now sent again to everyone online.

## 4.0.3

### Fixed
- Ranks in the top were empty for offline players: the LuckPerms expansion of PlaceholderAPI gives nothing for them.
  `%luckperms_prefix%`, `%luckperms_suffix%` and `%luckperms_primary_group_name%` now come straight from LuckPerms
  for offline players (also without PlaceholderAPI). Nothing to change in your files.
- After updating from 4.0.0 / 4.0.1, `/tokens help` still showed `/tokens version`. The old line is now replaced
  with the `/tokens about` one, only if you never edited it.
- Permission multipliers of `drops.yml` were given to every OP: `flaretokens.multiplier.vip` / `mvp` are not
  plugin.yml permissions, and Bukkit gives undeclared permissions to OPs. Now a multiplier counts only when the
  permission is really given (permissions plugin, `*` included).
- Saving from `/tokens editor` wrote the whole shop file again: quotes, lists and long lines changed, and on
  1.8 - 1.17 the comments inside the file were lost. Now only what changed is written, in the same style as the
  rest of the file, everything else stays as you wrote it.
- `/tokens settings` removed a comment at the end of the line of the option it changed: now it stays.
- `/tokens remove` said "Removed 1,000" when the player had less: it now shows what was really removed.
- `/tokens shop <shop> <player>` from the console with a wrong shop sent the error to the player instead of the console.
- After removing an `open-commands` entry and `/tokens reload`, the old command kept answering "There is no shop
  called ..." until a restart (Paper): now it answers like an unknown command.

## 4.0.2

### New
- Ranks in the top: PlaceholderAPI placeholders in the top menu (`menus/top.yml`) and in `/tokens top chat`
  are now of the player of each line, not of the one looking at it. For a rank before the name:
  `"&#b57bff#{position} %luckperms_prefix%&f{name}"`. With LuckPerms the rank shows also for offline players.
- `/tokens about` (also `/tokens version`): plugin version in green when it is the latest or in red
  "OUTDATED! Please update!" with the download link, server version and type, Java and storage,
  update notifier on/off, plugin hooks (PlaceholderAPI, LuckPerms, Vault, ItemsAdder, ExecutableItems)
  and a clickable list of every permission with what it does. The new texts are added to `lang/en.yml` by themselves.

### Fixed
- A sale started on one server of the network was announced on the others with the time left when they got it
  ("1m 29s" or "57s" instead of "1m 30s" / "1m"). Now every server announces the same time.

## 4.0.1

### Fixed
- The Confirm button of the confirm menu also bought with Q, Ctrl+Q, the number keys and F.
  Now every menu (shops, plugin menus, settings) reacts only to left, right and shift clicks.
  Shop items that ask for another click on purpose (`[DROP]`, `[MIDDLE]`...) still get it.
- Items given by a product didn't stack with the same items got in another way.
- On 1.8 the titles with a gradient were cut after a few letters.
- Editor: the first value written in chat in the product settings (price, limit, stock, permission...) was not saved,
  and the first click on confirm / sale / admins only could be lost.
- Updates added the new options to `config.yml`, `lang/en.yml` and `menus/admin.yml` by saving the whole file again:
  on 1.8 - 1.17 every comment was lost, on newer versions the quotes changed. New options are now added with their
  comment, in their section, and the rest of the file is not touched.

### Improved
- When another server of the network gives or takes tokens, the player gets the "You received ..." message
  (`network.notify-changes: true`, added to your config by itself).
- A sale started or stopped on one server reaches the others within a few seconds (was about 30).
- The time left of a sale reads the same on every server: "1m", "1m 30s", "2h", "1h 30m"
  (before, another server could announce a 2m sale as "1m", and a 1m sale showed "60s").
- Open menus update by themselves when the balance changes (price lines, "you need X more"), and every
  few seconds when `show-if` / `hide-if` / permissions now show another item.
- Offline-mode servers without BungeeCord / Velocity no longer look up the skins of player heads:
  no more warnings in the console. Online players still show their skin when the server knows it
  (for example with SkinsRestorer).
- Items sold with the editor are given exactly as they were in your hand.
- Changing the main shop from `/tokens settings` now confirms it in chat.
- Example files: the history icon for "set" and the golden apples name use the plugin colors.

## 4.0.0
FlareTokens is back: rebuilt from scratch, faster, and now the coin of your whole server or network,
with an in-game store you build with drag and drop.
Updating from 3.x is automatic: just replace the jar, your balances, shops and cheques keep working.

### Compatibility
- One jar for Spigot, Paper, Purpur and forks from **1.8.8 to 26.x**, Java 8 or newer.
  Newer features (boss bars, hex colors, title timings) are used only where the server supports them.

### Updating from 3.x
- Your old files are saved in `backup-3.x/`, the settings move to the new `config.yml`
  and your shops move to `shops/` (same format, they work as they are).
- **Balances are not touched**: same SQLite file, MySQL table and YAML file.
- Cheques made with 3.x can still be redeemed. The 3.x placeholders and permissions keep working.
- Messages are now in `lang/en.yml`: if you edited the old `locale/en.yml`, copy your texts from the backup.

### New
- **In-game store**: as many menus as you want in `shops/` (a hub with categories, ranks, kits, keys...),
  linked with `[open] <menu>` and `[back]`. New example files: `main.yml` (hub), `ranks.yml`, `items.yml`.
- **Products**: `price`, `give` (items), `commands`, `confirm` (confirm menu), `limit` per player
  (once, per day, week or month), `stock` for the whole server, `permission`, `show-if` / `hide-if`.
  The price, "you need X more tokens", "sold out" lines are added by themselves (texts in each shop file).
- **Drag and drop editor**: `/tokens editor`. Move items, add glass panes and buttons, link menus, create new menus
  and sell the item in your hand with exactly its enchantments and name. Price, limit, stock, permission and commands
  from a menu, no YAML needed. Same editor as the other Flare plugins.
- **`/tokens settings`**: every option in one menu, plus **player access** (what normal players can use).
- **`/tokens menu`** (balance, shop, top, history), a **top menu** and a **history menu** with pages. Their layouts are
  in `menus/` and can be edited like the shops.
- **History**: every change of balance is saved (who, how much, why, on which server, when): `/tokens history [player]`.
  Kept 90 days by default (`history.keep-days`).
- **Timed sales**: `/tokens sale 20 2h [shop]` lowers the prices by 20% for 2 hours, with an announcement;
  `%flaretokens_sale%` and `%flaretokens_sale_time%` for scoreboards.
- **Network coin**: with MySQL, balances changed on another server show up within about a second, and history,
  limits, stock and sales are shared by every server. `tokens give <uuid> <amount>` for web stores.
- Menu files use the same format as the other Flare plugins: `title`, `rows`, `open-commands`, `open-permission`,
  `slots: "0-8,45-53"`, `material: head:{player}` / `texture:<value>`, `admin-only`, and `decorations` drawn
  under the items (a border can't cover a button any more).
- Hex colors, gradients, rainbow, click and hover in every message (MiniMessage tags and `&` codes).
  The 3.x `<GRADIENT:#a-#b>` syntax still works.
- Clear files with short explanations: `config.yml`, `lang/en.yml`, `shops/`, `menus/`, `drops.yml`.
  New options and messages are added to your files by themselves in future updates.
- `/tokens top`, `/tokens migrate <yaml|sqlite|mysql>`, `/tokens withdraw all`, amounts like `2.5k`.
- `/tokens version`: plugin, server and Java version, and whether a new FlareTokens is out.
  Admins also get a clickable message when they join (turn it off with `update-check: false`).
- New aliases: `/token`, `/ftokens`, `/ftoken` (the 3.x ones keep working).
- Sneak + right click redeems a whole stack of cheques.
- **Mob drops** (`drops.yml`): tokens for kills with chance, random amounts, permission multipliers,
  spawner and world filters (off by default).
- 3.x shop options still work, plus `priority`, `view_requirements`, separate `[LEFT]` / `[RIGHT]` actions,
  live items (`update: true`), `{missing:<price>}` placeholder and a click cooldown against double purchases.
- New actions: `[open]`, `[back]`, `[BROADCAST]`, `[REFRESH]`, `[DELAY]`, short `[TITLE]`, `[SOUND]`, `[EFFECT]`
  and `[BOSSBAR]` forms.
- New checks: `[has_tokens] 100`, `[has_money] 100`, `[has_permission] node`, `[expression] a >= b`
  (the 3.x `check(...)` forms still work).
- PlaceholderAPI: `%flaretokens_tokens%`, `_tokens_formatted`, `_tokens_commas`, `top_<n>_name`, `top_<n>_tokens`,
  `position`, `sale`, `sale_time`. They also work for offline players (holograms, leaderboards).
- Developer API: `FlareTokensAPI` and the cancellable `TokensChangeEvent`.
- Every balance change is written in `logs/transactions.log`.
- Missing PlaceholderAPI is downloaded and started automatically.

### Improved
- Balances of online players are kept in memory and saved in the background: the server never waits for the database.
- Placeholders of offline players no longer freeze the server: the balance is read in the background.
- Several servers can share one MySQL database: changes are atomic, so no token is lost or created twice.
- Balances go up to 9 quintillion (3.x stopped at 2.1 billion).
- Cheques can't be redeemed in creative mode (permission `flaretokens.redeem.creative` to allow it).

### Fixed
- `[tokens_give]`, `[tokens_set]` and `[tokens_remove]` did nothing.
- `drops.yml` did nothing.
- "Pay to offline players: false" also blocked payments to online players.
- `/tokens balance <player>` showed the wrong message.
- The help showed `pay [amount] [player]`: both orders are accepted now.

### Removed
- `check(javascript,...)`: Java no longer includes a JavaScript engine. Use `check(expression;a;op;b)`.
- `[op(...)]`: unsafe. Use `[CONSOLE]` with `{player}`.

### Anonymous statistics
- bStats is replaced by TMDStats. Turn it off with `stats: false` in `config.yml`,
  or for every TMDevelopment plugin in `plugins/TMDStats/config.yml`.
- The update check only reads the latest release from GitHub: nothing is sent.
