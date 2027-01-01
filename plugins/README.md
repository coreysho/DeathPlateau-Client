# Plugins

A plugin is a client feature in its own jar. It is loaded at startup, turned on and off from a
panel in game, and can be added or updated without rebuilding the client.

The API is shaped after RuneLite's on purpose - `Plugin` with `startUp`/`shutDown`, `@Subscribe`
event handlers, overlays, `@ConfigItem` settings - so what you know from writing one there carries
over. It is **not** RuneLite and is not compatible with it: RuneLite's API describes the modern
Old School client, and this one describes a 2006 client with a different cache, different
interfaces and different ids. Porting a plugin means keeping its logic and replacing its ids and
widget lookups.

## Installing one

**From the hub.** Open the sidebar's second tab (the download arrow), find the plugin, press
Install. It downloads, is checked, and appears in the plugin list ready to switch on. See
[The hub](#the-hub) for what it does and does not guarantee.

**By hand.**

1. Put the jar in `~/.deathplateau/plugins` (`%USERPROFILE%\.deathplateau\plugins` on Windows),
   beside the `client.jar` the launcher keeps there. The client creates the folder on first run.
2. Start the client. The plugin sidebar is down the right-hand side of the window.
3. Flip the switch on the plugin's row. It stays on next time.

**F8** shows and hides the sidebar.

**A new plugin starts switched off, and that is deliberate.** A plugin is ordinary Java running
inside your client, with your client's access to your filesystem and your connection. There is no
sandbox. Only install plugins whose source you can see and whose author you trust.

The reload button next to the search box re-reads the folder, so a plugin can be rebuilt and
picked up without restarting the client.

## The hub

The second sidebar tab lists plugins from an index and installs them, so a plugin arrives by
pressing a button rather than by finding a folder.

The index is read from
`https://raw.githubusercontent.com/coreysho/DeathPlateau-Plugins/main/index.json`, overridable
with `-Dlostcity.pluginindex=<url>` (or `LOSTCITY_PLUGININDEX`). Until that repo exists the hub
says so and shows the address it tried.

### Publishing plugins

Make a repo with an `index.json` at its root - `plugins/index.example.json` in this repo is a
filled-in sample with every field explained. Put the jars wherever the index can point at over
http or https; release assets are the usual answer, because their urls are stable.

Updating a plugin is: upload the new jar, bump its `version` and `sha256` in the index. Every
client sees the update the next time it opens the hub.

Give every entry a `clientApi` - see [Client API levels](#client-api-levels). It is what stops a
player on an older client installing a jar that cannot run there.

The Android app installs an entry's `androidUrl` (checked against `androidSha256`) instead of its
`url`: the plugin converted for phones by `plugin-dexer.jar`, which every client release attaches.
The plugin repository's CI makes and publishes it; an entry without one is listed on phones as
having no phone version. See [android/README.md](../android/README.md#plugins-from-the-hub).

### What the hub checks, and what it does not

Before a downloaded jar is moved into the plugins folder:

- the url is http or https, so an index cannot point the client at its own disk
- the id is letters, digits, dash and underscore, so an index cannot write outside the folder
- the download is capped at 32MB
- if the index gives a `sha256`, it must match
- the file must open as a jar

A failed install leaves whatever was there working: the download lands in a temp file and is only
moved over once it has passed all of the above.

**None of that makes a plugin safe.** A plugin is ordinary Java running in the client's process
with the client's access to your machine - there is no sandbox. A checksum proves the jar is the
one the index meant, not that the jar is harmless. Install what you trust, from people you trust.

An index served over plain http is worth less than one over https: anything that can rewrite the
index can rewrite the checksum in it. The hub marks plugins whose jar is plain http, and the
default index address is https.

## The sidebar

A Swing panel beside the game, like RuneLite's, added to the window rather than drawn over the
game - the game keeps whatever size its display mode gives it and the window gets wider. In the
resizable modes the window's minimum grows by the sidebar's width, so the game is never squeezed
below its own minimum.

A rail of icons down its outer edge is the way in: the plugin list, the hub, and one per plugin
that has asked for a page. Clicking a different icon switches page; clicking the open one folds
the page away and leaves the rail, so the window goes back to the width of the game without
losing the way back. F8 and the title bar's chevron hide the lot.

### A page of your own

`addPanel(title, icon, rows)` in `startUp()` puts an icon on the rail and a page behind it. The
page is a `ConfigList` - the same rows the config page uses, with two more things a readout
wants:

```java
this.addPanel("Loot nearby", "list", new ConfigList() {
    public int size()            { return nearby().size(); }
    public String label(int i)   { return nearby().get(i).name; }
    public String detail(int i)  { return nearby().get(i).tiles + " tiles away"; }
    public String value(int i)   { return money(nearby().get(i).worth); }   // right-hand column
    public int progress(int i)   { return -1; }                             // 0-100, or -1 for no bar
});
```

| What | Where it goes |
| --- | --- |
| `label(i)` | The row's name. |
| `detail(i)` | A dimmer second line under it. |
| `value(i)` | A reading in a column on the right, where the eye can run down it. |
| `progress(i)` | 0 to 100, drawn as a bar under the row. -1 for none. |
| `action(i)` / `onAction(i)` | A button on the row. |
| `emptyMessage()` | Shown instead of the rows when there are none. Say what would put something there. |

**You hand over rows, not components.** There is no way to put a Swing component of your own in
the sidebar, and that is deliberate: a jar from the hub showing a readout should not also be
holding the event thread with a blank rectangle to do as it likes with. The cost is real - if
the list above has no word for what you want to show, you cannot show it. Ask for a new kind of
row rather than working around it.

**The icon is named, not supplied**: `"chart"`, `"list"`, `"wrench"`, `"download"`, `"refresh"`,
`"pin"`.
An unknown name gets the plain one. Plugins do not ship artwork into the client's own furniture,
and the rail stays one set of icons rather than a row of everybody's.

**It is read on the game thread** and re-read while it is open, so a readout is never frozen at
what it said when you opened it. Write `size()` and the rest as plain reads of your own state;
nothing needs locking.

**Guard it if you publish to the hub.** `addPanel` arrived in a client newer than some players
are running, and calling a method their client does not have throws `NoSuchMethodError` - which
the manager answers by switching your whole plugin off. See the note in the hub repo's README;
`XpTrackerPlugin` does it.

The applet has no window to put a panel in, so there F8 opens a simpler list drawn inside the
game viewport instead. It can toggle plugins and their on/off settings, but it has no text boxes,
so numbers and names there are edited in `plugins.dat` by hand.

## The examples

`plugins/src` has two, which between them use most of the API:

- **Coordinates** - the smallest useful plugin: a descriptor, two settings, one overlay.
- **XP tracker** - events, per-session state, a hotkey, a multi-line overlay.

Build them:

```sh
./gradlew examplePlugins
cp build/plugins/example-plugins.jar ~/.deathplateau/plugins/
```

They appear in the sidebar; flip their switches on.

## Writing one

A plugin needs the client on its compile classpath (the client jar, or `build/classes/java/main`)
and nothing else.

```java
package example;

import jagex2.client.plugin.*;
import jagex2.client.plugin.event.*;

@PluginDescriptor(name = "Tick counter", description = "Counts game ticks", key = "tickcounter")
public final class TickCounterPlugin extends Plugin {

    @ConfigItem(keyName = "showTotal", name = "Show the total")
    public boolean showTotal = true;

    private int ticks;

    @Override
    protected void startUp() {
        this.ticks = 0;
        this.addOverlay(new Overlay() {
            public void render(OverlayGraphics g) {
                if (showTotal && ctx.isLoggedIn()) {
                    g.text(6, 300, "ticks: " + ticks, 0xFFFF00);
                }
            }
        });
    }

    @Subscribe
    public void onGameTick(GameTick event) {
        this.ticks++;
    }
}
```

Pack it with a `Plugin-Class` manifest attribute naming your plugin classes, comma separated:

```
Plugin-Class: example.TickCounterPlugin
```

Without it every class in the jar is checked instead, which also works and is just slower.

### Rules

- **Handlers run on the client thread, inside the game loop.** Whatever yours does, the frame
  waits for it. No IO, no sleeping, no long loops.
- **`shutDown()` undoes `startUp()`.** A player can toggle a plugin repeatedly in one session, and
  a plugin that is off must leave nothing behind. Overlays are removed for you.
- **Throwing is survivable but not free.** An exception is caught and logged; five in a row from
  the same handler or overlay and the client turns your plugin off and says so in chat.
- **Settings are fields.** Tag a `boolean`, `int` or `String` field with `@ConfigItem` and it is
  loaded on startup and saved when changed. Booleans are clickable in the panel; ints and Strings
  are text boxes in the sidebar. Never rename a `keyName` after release - it resets that setting
  for everyone.
- **Lists are not settings.** A `@ConfigItem` is one value the player chooses. For rows the
  plugin accumulates - the swaps you have set, the items you are hiding - add a `ConfigList` in
  `startUp()`. The config page lists them with a button to cycle a row and one to remove it.
  There is no "add" field, because those rows are made in game.

## The API

Everything is in `jagex2.client.plugin`.

| Class | What it is |
| --- | --- |
| `Plugin` | What you extend. `startUp`, `shutDown`, `addOverlay`, `ctx`, `config`. |
| `PluginContext` (`ctx`) | What you may read and do: position, skills, the right-click menu, world-to-screen projection, a chat message. |
| `Overlay` | What you draw. `render(OverlayGraphics)`, `priority()`. |
| `OverlayGraphics` | Text, rectangles, lines and a ready-made `panel(...)`, in viewport coordinates. `width()` and `height()` are the drawable area for this frame - ask each frame, since the display mode changes it. |
| `@PluginDescriptor` | Name, description, saved key and `apiLevel`. |
| `PluginApi` | `PluginApi.LEVEL` - what this client's API can do, as a number. See below. |
| `@ConfigItem` | A player-facing setting. |
| `@Subscribe` | Marks an event handler. |
| `ConfigList` | Rows the plugin produces, on its config page or on a page of its own. Read on the game thread, drawn on the UI thread. |
| `Plugin.addPanel` | Gives the plugin an icon on the sidebar's rail and a page behind it. See [A page of your own](#a-page-of-your-own). |
| `Sprite` | An image from the cache, such as `ctx.getSkillIcon(skill)`, drawn with `g.sprite(...)`. |

Events, in `jagex2.client.plugin.event`:

| Event | When |
| --- | --- |
| `GameTick` | A server cycle, about every 600ms. The clock for game logic. |
| `ClientTick` | A client frame, 50 a second. |
| `ChatMessage` | Any line arriving in the chatbox, whoever sent it. |
| `StatChanged` | A skill's level or experience changed. Carries the amount gained. |
| `MenuBuilt` | The right-click menu is built and can be read or reordered. |
| `MenuOptionClicked` | An option was clicked, before anything is sent. Can be consumed. |
| `KeyPressed` | A key, before the game sees it. Can be consumed. |
| `GameStateChanged` | Logged in, or back at the login screen. |
| `ChatMenuOpening` | The menu is being built over a chat line or a button under the chatbox; add rows to it. |
| `ChatMenuOptionClicked` | One of those rows was chosen. |

`PluginContext` is deliberately small - it is the promise the client keeps, and everything behind
it is free to change. If what you need is not there, add a method that answers the question you
are really asking rather than reaching past it into `Client`.

### Client API levels

A plugin is compiled against the client, so a jar built against a newer client than the one
running it is a jar calling methods that are not there. That does not fail politely: the first
call throws `NoSuchMethodError` mid-frame, and a plugin that keeps throwing gets turned off. The
player sees a plugin that installed cleanly and then quietly stopped working.

So the API has a level. `PluginApi.LEVEL` is what the running client provides, and a plugin says
what it needs:

```java
@PluginDescriptor(name = "My tool", apiLevel = 1)
public class MyToolPlugin extends Plugin {
```

| Level | What it includes |
| --- | --- |
| 0 | Does not say. The default, and never refused - every plugin written before levels existed. |
| 1 | Overlays, config items, config lists with a value and a progress bar, `addPanel`, and `PluginContext` as it was then. |
| 2 | `ctx.notify`, `ctx.playSound`, `ctx.hasSound`. |
| 3 | The cursor: `ctx.getMouseX`, `ctx.getMouseY`, `ctx.getHoverTileX`, `ctx.getHoverTileZ`, `ctx.sceneToWorldX`, `ctx.sceneToWorldZ`. |
| 4 | Who else is in the scene: `ctx.getNpcs`, `ctx.getPlayers`, and the `Actor` they hand back. |
| 5 | Richer editors for a String setting: `@ConfigItem(colour = true)` and `@ConfigItem(choices = {...})`, plus `PluginConfig.parseColour` / `toHex`. |
| 6 | Restyling the right-click menu: `ctx.setMenuColour`, `ctx.deprioritiseMenuEntry`, `ctx.isGroundItemTake`. |
| 7 | `ctx.isMenuOpen`, for an overlay near the cursor that should stand aside while a menu is open; `OverlayGraphics.fontFor` with `FONT_CHOICES`. |
| 8 | `ctx.getTrueTileX` / `getTrueTileZ`: the tile the server has the player on, which during a walk is ahead of the one they appear to stand on. |
| 9 | Where the scenery is: `ctx.findLocs`, and the `SceneLoc` it hands back. |
| 10 | What the server told the client: `ctx.getVarp`, `ctx.getVarbit` (with the count and `hasVarbit`), and the inventory - `ctx.getInventorySize`, `getInventoryObjId`, `getInventoryObjCount`, `countObj`, `hasObj`, `ctx.getObjName`. |
| 11 | What a loc looks like right now: `ctx.resolveLoc`, `ctx.getLocName`, `getLocDesc`, `getLocOp`, `getLocVarbit`, `getLocVarp`, `getLocCount`. |
| 12 | The dialogue on screen: `ctx.getDialogueOptions`, `ctx.getDialogueOptionBounds`, `ctx.requestChatRedraw`, and `Overlay.LAYER_CHAT`. |
| 15 | The info box row (`InfoBox`, `Plugin.addInfoBox` / `removeInfoBox` / `hasInfoBox`), `ctx.getComponentSprite`, and three events about you and the scene: `GraphicChanged`, `AnimationChanged`, `NpcDespawned`. |
| 15 | Screenshot and Chat commands: `ctx.captureFrame` (a picture of the next frame, optionally inside the window), `ctx.getScreenshotDirectory`, `ctx.getChatInterfaceId`, `ctx.getInterfaceText`, `ChatMessage.id` and `ctx.editChatMessage` (a chat line rewritten on this screen only). |
| 16 | Drawing on items (`ItemOverlay`, `ItemSlot`, `Plugin.addItemOverlay` / `removeItemOverlay`, `OverlayGraphics.itemOutline` / `itemFill`) and rows of your own on an item's menu (`ItemMenuOpening`, `ItemMenuOptionClicked`). Attack Styles: `ctx.getTabInterfaceId` (which interface a side tab shows; tab 0 is the combat tab the server picks for the weapon) and `Plugin.setHiddenComponents` (components the client neither draws nor lets the player click while the plugin runs; nothing is sent, and they come back when it stops). |
| 17 | `ctx.isVarpSent`: whether the server has sent a varp since login, so a real 0 can be told from a varp this server does not send. |
| 18 | Key Remapping: `Plugin.remapKey` (a key answered as another, on the input thread; 0 swallows it) and `Plugin.chatInputText` (what the chat line shows after your name), `ctx.isChatInputFocused`, `ctx.isTextInputOpen`, `ctx.getChatInput` / `clearChatInput`, `ctx.openTab` / `getSelectedTab`. Combat Level: `ctx.getCombatLevel`, `ctx.getSidebarComponentBounds`, `ctx.getOverlayInterfaceId` / `getOverlayComponentBounds`. Friend Notes: `FriendMenuOpening` (rows of your own on a name in the friends or ignore list; chosen, they arrive as `PlayerMenuOptionClicked`), `ctx.getSocialListRows` and `SocialListRow` (the names those lists show and where, on the sidebar), `ctx.getFriendNames`, and `Plugin.openTextInput` (a line typed into the game's own input box over the chat). Notes: `ConfigList.textArea` / `textAreaText` / `onTextArea`, a page that is one box of free text. Chat history, Chat filter and Chat colour: `Plugin.filterChatMessage` and `filterOverheadText` (what a chat message says, or nothing, on this screen), `Plugin.chatPartColour` with `CHAT_TEXT`, `CHAT_NAME` and `CHAT_CHANNEL`, rows of a plugin's own on a chat line or a chat button (`ChatMenuOpening`, `ChatMenuOptionClicked`), and `ctx.restoreChatMessage`, `removeChatMessage`, `clearChatMessages`, `getChatChannel`, `isFriend`, `isClanMember`, `getPrivateMessageTarget` and `setPrivateMessageTarget`. |
| 19 | Animation Smoothing: `ctx.setInterpolatePlayerAnimations`, `setInterpolateNpcAnimations`, `setInterpolateObjectAnimations` and `setInterpolateWidgetAnimations`, each with an `is`: whether players, npcs, animated scenery and interface models are posed between the frames of their animations. Settings the model code reads; a plugin that turns one on turns it off when it stops. |
| 20 | The Markers round: `ctx.getMenuTarget` (what a menu row is about, read in a `SettingsMenuOpening` handler - which is now also offered over bare ground), `ctx.getLocHull` (a loc's model outline as drawn), `Overlay.LAYER_MINIMAP` with `ctx.projectMinimap`, and `EntityHider` with `Plugin.setEntityHider` (players, npcs, pets and projectiles neither drawn, by either renderer, nor clickable; on this screen only). The same round also added `ctx.getRunEnergy` (Item stats), `ctx.getNpcsFacingYou`, `ctx.getMenuNpcId` and `ctx.getMenuNpcFacing` (Random events), and `ctx.setWorldMapLayer` / `ctx.clearWorldMapLayer` with `WorldMapPoint` (World map). |
| 21 | The status round: `ctx.getStatusOrb` with the `ORB_*` constants (where an orb's ball is, null with the orbs off) and `ctx.getSpecialAttackEnergy` (varp 300, 0 to 1000); `ctx.getSidebarInvBounds` and `ctx.getOwnHitsplats` (Status bars); and an npc or a player named by its FACE_ENTITY number (an npc's index, a player's slot plus 32768) so a plugin can follow one from tick to tick - `ctx.getLocalEntity`, `ctx.getInteracting` (whom an actor faces, which for you is what you are interacting with), `ctx.getActor` (with a player's last health bar), `ctx.getEntitiesFacingYou` and `ctx.isInCombat` (its health bar is up) - and `OverlayGraphics.covers`, for a hover test that still works after the player drags the overlay. |
| 22 | Npc indicators' single-npc tag - *which* npc, where the API so far said *what*: `SettingsMenuOpening.Target.npcIndex` (the npc a settings menu target is about, by the same FACE_ENTITY number level 21 uses, or -1; two npcs of the same name under the cursor are now two targets, so a plugin wanting one row per name skips the repeats), `NpcDespawned.npcIndex` (which npc left, so a plugin keeping its number forgets it as the slot frees), and `ctx.getMenuNpcIndex` (the same number for a row of the ordinary menu). |
| 23 | The Bank plugin, and Shift at the bank: `Plugin.matchesBankSearch` (an item the bank search's name test leaves out is shown when a running plugin says so, given the text and how many of the obj the whole bank holds - only ever more items, never fewer), `ctx.isBankOpen` and `ctx.openBankSearch` (the search box as its button opens it, never over another text box), `ctx.isCtrlHeld` (Ctrl and a letter puts nothing on the key queue, so a Ctrl shortcut is a `remapKey` that asks it), and `ctx.forceRightClick` (from a `MenuBuilt` handler, a left click opens the menu instead of doing its top row). |
| 24 | Bank tags, after level 23's bank round: `Plugin.setBankTagTabs` with `BankTagTab` (buttons down the Old School bank's left margin, drawn by the client in the bank's own tab sprites, a new-tab button above them and arrows when there are more than fit) and `BankTagEvent` (a row chosen, an item dropped on a tab, a tab dropped on a tab, the tabs scrolled); `Plugin.setBankView` with `BankView` (the grid showing one tag's items, or a layout of them with gaps and faded missing items - a view moves nothing and sends nothing, every cell withdraws its own real slot; a layout's drags come back as `LAYOUT_MOVED`, and a real tab or the search closes it with `VIEW_CLOSED`); `Plugin.bankSearchMatch` (a say in the bank search, item by item); `ItemMenuOpening.cell` / `ItemMenuOptionClicked.cell` (the bank grid's cell); `ctx.isOsrsBankOpen` (level 23's `isBankOpen`, but only the Old School bank) and `ctx.getUnnotedObj`. Only while the Old School bank's switch is on. |
| 25 | Batch A - Chat timestamps, Report button, Friend list, Examine and Logout timer: `Plugin.chatTimestamp` and `Plugin.chatTimestampColour` (words before a chat message's first line, given when it arrived, drawn by the client, which keeps each message's time and wraps the chatbox again when a stamp's width changes; `ctx.getChatMessageTime`, and a time on `ctx.restoreChatMessage` so Chat history's lines keep theirs); `Plugin.reportButtonText` (the Report button's words - it still opens the report screen); `Plugin.setComponentText` (other words on a text *label* such as a list's title, never on a button); `ctx.getWorld`, `ctx.getFriendCount` / `getIgnoreCount`, `ctx.getFriendListLimit` / `getIgnoreListLimit` (the server's 200 or 100, and 100) and `ctx.getFriendWorld`; and `ctx.getMillisSinceInput` (the clock the server's idle logout runs on) with `ctx.isAdministrator`. |
| 26 | Batch B - Virtual levels, XP globes, Prayer, Rune pouch and Inventory viewer: `Plugin.skillTabValue` with `SKILL_TAB_LEVEL`, `SKILL_TAB_MAX_LEVEL` and `SKILL_TAB_TOTAL` (a say in a skill's level, its top level and the total as the skills tab shows them - RuneLite's skillTab script callbacks; only the interface on the skills tab is asked, so nothing gated on a level sees anything but the real one); `OverlayGraphics.fillCircle`, `arc` (Java2D's angles, stroked) and `spriteScaled`, and `Sprite.trimmed` (an XP globe, an 11-pixel rune); `ctx.setStatusOrbText` and `ctx.setStatusOrbMarker` (words in place of an orb's number, and the prayer flick line across its ball, drawn by the client with the orbs), `ctx.getHoveredStatusOrb` and `ctx.getMinimapMouseX/Y` (a tooltip on an orb from the minimap layer); and `ctx.getHealthBarPoint` (where the client draws an actor's health bar). |
| 27 | Inventory grid, Interact highlight, Metronome and Screen markers: `ctx.getDraggedItem` and `ctx.getSidebarInvCellBounds` (the item being dragged, once the client calls it a drag, and where a side-panel grid's cell is); `ctx.drawOutline` (an npc, player, object or floor item ringed round its silhouette as drawn, with width and feather), `ctx.getHoveredMenuIndex`, `ctx.hasDestination`, `MenuOptionClicked.Target.GROUND` and `Target.index`; `ctx.playSound(id, volume)` (a sound at its own volume, now, with the game's sound effects on or off); `Overlay.LAYER_TOP` with `Overlay.active` (one layer over the whole game in window coordinates, never cached), `Plugin.setMouseCapture` with `MouseCapture`, `ctx.requestFrameRedraw`, and `OverlayGraphics.sprite` with an alpha. |
| 28 | Npc aggression timer, Special attack counter, Smelting and Quest list: `ctx.getTeleportCount` / `isLastTeleportJump` (how often the server has placed your player, and whether the last was a jump), `ctx.getHitsplats` and `getClientCycle` (the splats over any npc or player by FACE_ENTITY number), `ctx.getSidebarChildren`, `getSidebarComponentPlace` and `getSidebarComponentColour` (a side panel layer's rows, where the interface puts each, and the colour the server drew one in), `Plugin.moveComponent` and `setScrollHeight` (a side panel component drawn and clicked somewhere else, as if_setposition would, and a scroll layer's height - both put back when the plugin stops; nothing is sent), `SidebarMenuOpening` / `SidebarMenuOptionClicked` (rows of your own at a point of the side panel, below the tab's own, so the left click only over empty panel), and `Plugin.getOpenTextInput` (what is typed so far into a box from `openTextInput`). |
| 29 | The Mage Training Arena's maze solver: `ctx.canStep` (whether one step north, south, east or west from a scene tile is walkable on your level - the client's own route finder's test against its collision map, so walls, solid locs and blocked floors say no; RuneLite's `WorldArea.canTravelInDirection` for a one-tile area). A plugin needing 28 or less runs here too. |
| 30 | The Skill calculator: `ConfigList.fields` with `fieldText`, `fieldTip` and `onField` (labelled boxes under a page's tabs, two to a line, each handed to the plugin on Enter or when it loses focus and given the plugin's answer back unless the player is still typing in it), and `Sprite.copy` (an image the plugin keeps, which the cache cannot draw over - for a page with more item icons than the cache's hundred). |
| 31 | The Fossil Island plugins: `ctx.getHintArrowTile` (the world tile the yellow hint arrow points at, or null while there is none or it is over somebody; RuneLite's `getHintArrowPoint`) and `ctx.findNpcs` (the npcs of the types you name in view, as the FACE_ENTITY numbers `getActor` and an npc `Target` take). |

Note what did **not** move the level: Alt-drag arrived between 1 and 2 and a plugin calls nothing
for it - overlays became movable underneath them. A level only goes up when there is something new
to **call**. It is a promise to a compiler, not a changelog.

The number only goes up, and only when something is **added**. A level is a promise that
everything up to it is present, so nothing in one may ever be removed or change meaning.

Say the level that added what you call, not the newest one going: `apiLevel = 2` on a plugin that
only needs level 1 features locks out clients that would have run it perfectly.

A client below the declared level refuses the plugin before constructing it, and the plugin panel
shows it greyed out with the reason. A jar that declares nothing still gets caught by a net - a
`LinkageError` out of the constructor or `startUp` is reported as "built for a different client"
rather than as a mystery - but the net only fires once the jar is already on the player's disk.
The index's `clientApi` is what keeps it from getting there.

## Settings a player can edit

A `@ConfigItem` field gets an editor chosen by its type:

| Field | Editor |
| --- | --- |
| `boolean` | a switch |
| `int` | a numeric box |
| `String` | a text box |
| `String` with `colour = true` | a swatch that opens a colour picker |
| `String` with `choices = {...}` | a drop-down of exactly those values |

```java
@ConfigItem(keyName = "colour", name = "Marker colour", colour = true)
public String colour = "00FF00";

@ConfigItem(keyName = "tagPosition", name = "Where the name sits",
    choices = { "Above", "At feet" })
public String tagPosition = "Above";
```

**A colour is still stored as hex**, `"00FF00"` and not a packed int. That is what makes
`colour = true` safe to add to a setting that already shipped: the file keeps its contents, every
`PluginConfig.parseColour` call keeps working, and a player who typed a colour by hand keeps what
they typed. Only the editor changes. Read it with `PluginConfig.parseColour`, which is the one
place that conversion lives - never write your own, because the swatch and your drawing have to
agree.

**Nothing in a settings file may make a render throw.** `parseColour` answers yellow for anything
that is not six hex characters - a typo, a pasted `#`, an empty string from a release where the
field did not exist. Yellow rather than black, because black on the scene layer reads as "the text
did not draw" while yellow reads as "something is set wrong", which it is.

**A drop-down keeps a value it does not recognise.** If a later release drops a choice, the panel
still offers what the player has alongside the real ones. Silently rewriting someone's settings
because they opened a panel is worse than showing them something odd.

Longer lists - rules per item, things a player adds and removes - are a `ConfigList` instead; see
*A page of your own*. The panel scrolls, so a list is not capped by the height of anything.

### Ground items, in detail

The most configured plugin here, and the one to copy from. 35 settings:

| | |
| --- | --- |
| Colours | Ordinary, highlighted, and hidden items - three swatches, plus one per rule |
| Value tiers | Four tiers, each a price you type and a colour you pick |
| Shown | How far away, hide under value, show hidden, only highlighted, outline tiles |
| Rows | Name only / Name and value / Name, value and each |
| Notify | On a highlighted drop, and from a tier up |
| Beams | Over highlighted items, from a tier up, the shape, how tall, how solid, a fade, a core, a ground glow and a pulse |
| Reading | Outlined text instead of a drop shadow |
| Input | A key that hides and shows the labels, and double-tap Alt to do the same |
| Menu | Colour the Take rows for highlighted and for hidden items, and move hidden ones to the bottom |

Plus the hide/highlight rules themselves, added by right-clicking an item rather than typed, up
to 128 of them - each of which can have **a colour of its own**, cycled through ten named ones in
the *Item colours* list. A rule's own colour wins over the plugin's, which is the point: three
highlighted clue steps in the same magenta tell you nothing.

That is a cycle rather than a picker because a config list row has one action button and no room
for a swatch, and giving rows two would change the `ConfigList` contract every plugin is written
against. The rule file stays readable by older clients: rule lines are untouched and a colour goes
on a line of its own, keyed by the rule's name, which such a client skips as a key it does not
know.

One trap worth knowing if you work on this: `colourFor` answers **0** for a row it is not drawing,
so a colour of `000000` would be an item that silently vanishes. A stored black is read as "no
colour of its own" for that reason, and the cycle never produces one.

**"Top tier" means the highest price, not the top box.** Tier thresholds are sorted before use,
because the tier walk takes the first threshold an item's worth clears - prices typed out of order
would otherwise give an item the wrong tier's colour silently. A consequence worth knowing: set
"Top tier from" to 0 and the 0 sorts to the bottom, so "Top tier" in the notify and beam
drop-downs becomes the next price down. Zeroing a price turns off that **colour** tier; turning a
notification off means choosing **Off**.

**A beam is light, not a translucent slab.** The first version was a stack of boxes at one flat
alpha, which reads as a block standing on a tile. Four things make the difference, and each is a
property of light rather than a number off anybody's palette:

- **It fades as it rises** — brightest at the item, faint at the top. This is the single biggest
  one. The ramp runs over `segments + 1` so the last segment is faint rather than *absent*: a beam
  whose top segment is invisible is a beam one segment shorter, and the height setting would quietly
  lose its last notch.
- **It has a brighter core** than its edges, because light is dense in the middle. Two passes per
  segment — a wide soft one and a narrow bright one — is the cheapest thing that reads that way.
- **It lights the ground under it**, drawn first and beneath everything, which roots the beam to the
  tile instead of leaving it hovering over one.
- **It can pulse**, off by default, because motion catches the eye hardest and a beam is already
  doing its job standing still.

Height and opacity are settings now; both were constants. **The opacity setting is the beam's
brightest**, and the pulse dims below it — the first version swung symmetrically about it and peaked
a third over, 129 where the player asked for 96, which is a setting that does not mean what its
label says. The taper is computed over the beam's own height, so a forty-segment beam is not a
needle halfway up and a four-segment one is not barely narrowed. A segment is 24 scene units, so
the default of 24 segments stands about four and a half tiles tall - the proportion the sprite has.
The setting used to say 14 units was "about one and a half tiles"; a tile is 128 units, so that was
wrong by a factor of thirteen and the beam stood at well under half the height it should have.

The pulse takes the time as an argument rather than reading the clock, so its curve can be checked
across two whole cycles. It is a triangle rather than a sine: `Math.sin` in a per-frame draw for a
35% wobble is not a trade anybody would make, and at this speed the two are indistinguishable.

**The shape is measured off Jagex's own sprite, not guessed** - and the first attempt measured the
wrong thing. The asset is 383x1586. Taking the OUTER EXTENT of each row gives 12% of full width at
the halfway mark, and the beam was built by cubing the distance below the tip to fit that one
figure. It shipped as a dotted hairline, because both steps were wrong.

The outer extent at halfway is 35.7%, not 12%, and nearly all of that is the pair of HELICAL
RIBBONS wound round the beam - which this does not draw. Measuring the widest *contiguous* run per
row instead, which is the body on its own, gives:

| below the tip | 0.05 | 0.10 | 0.20 | 0.30 | 0.40 | 0.50 | 0.60 | 0.70 | 0.80 | 0.90 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| body width | 1.1% | 2.2% | 4.4% | 6.9% | 9.2% | 11.4% | 13.9% | 15.8% | 23.9% | 39.7% |

which is **a straight line at 22.6% per unit** through the top seven tenths, and a flare over the
last three into the disc on the ground. A cube gives 0.1% a tenth below the tip where the sprite has
2.2%, so the whole top half came out one pixel wide. That is the `Loot beam` style, and it is the
default.

**Every width is a share of the tile the beam stands on, not a count of pixels.** The first version
used pixel constants - 22 across, 14 tall a segment, a 44x6 pool on the ground - and a beam drawn in
pixels over a scene measured in units is wrong at every distance but one. It stayed 22 across
whether the drop was underfoot or across the square. The segment height was the same mistake twice:
`BEAM_SEGMENT_H` is 24 *scene units*, and the draw loop used it as a count of *pixels*, so the
segments overlapped up close and left visible gaps further off, which is what made the beam look
dashed. Each segment now spans the gap its own two ends project to, so it cannot gap or overlap at
any distance, and the pool of light is simply the tile's own projected box.

**The flare is squared, not straight.** The last three tenths go 15.8%, 23.9%, 39.7% - the gaps
roughly double each step - so interpolating straight from the end of the line to the foot gives a
cone, which is the one shape the sprite is not. Squaring it gives the bell.

**Drawn a screen row at a time, in three passes.** One rectangle per segment is twenty-four visible
steps down each edge of a thing that is meant to be light, and it makes the height setting a
resolution as well as a height. A row at a time is a smooth outline for the same arithmetic. The
three passes are a soft halo at twice the body's width and a third of its alpha, the body, and a
bright narrow core - that layering, rather than the silhouette, is most of why the reference reads
as light and a single translucent wedge reads as a slab. The loop is clamped to `Pix2D`'s clip
bounds, because the tip of a nearby beam projects thousands of pixels above the viewport and
`fillAlpha` clips the drawing but not the loop around it.

**The pool of light is the tile's own quad, as nested rings.** It was the tile's BOUNDING BOX,
which is axis-aligned where a tile is a diamond, so it painted a hard-edged rectangle with corners
sticking out past the tile on four sides - a sticker on the floor. Filling the real quad once is
still a sharp lozenge, so it is filled five times, each ring pulled in toward the centre at a fifth
of the alpha: the middle is covered by every ring and the rim by one, which is a falloff for
nothing. The spans come from Tile indicators, where the scanline fill already lives.

**The helical ribbons are drawn after all.** They were left out on the grounds that they are a
separate element from the body - which is true, and is why the body is measured without them, and
was still the wrong call: they are most of what the eye picks out as "a loot beam" rather than "a
green cone". Two strands half a turn apart, wound twice round the lower 45%, swinging out to about
the body's own width. The sparkles near the base are still not drawn; they are animated, and at the
size a beam is actually seen they are a few pixels.

**The four colours Jagex ships, sampled from the assets**, for anyone setting their tiers to match:

| | Body | Bright core |
| --- | --- | --- |
| Green | `3EEE95` | `B9FDD5` |
| Red | `EE4D3E` | `FDBDB9` |
| Purple | `AF3EEE` | `E1B9FD` |
| Yellow | `EEBA3E` | `FDEAB9` |

The plugin takes the body colour and brightens its own core, so the body column is the one to type
in. The wiki is explicit that these four are what the game ships and that **which value gets which
colour is the player's**, which is how this plugin already works: four thresholds, four colours. The
defaults here are unchanged, because those same colours also draw the item labels and nobody asked
for those to move.

**A new drop is a difference between two ticks**, which no pile can tell you - a pile is what is
on a tile now. `GroundItemArrivals` remembers the last scan and answers the difference, keyed on
**world** coordinates rather than scene ones, because the scene slides under the player. The count
is deliberately not part of that key: taking one coin off a stack is not a drop, and neither is a
kill adding to a stack already there. The first scan after a login reports nothing, so walking up
to a loot pile is silent.

### Skills, Anti-drag and Left-click swaps, in detail

Six settings, four and three. The last of the eleven, and each gained the thing it was actually
missing rather than a set of options for the sake of a number.

**Skills** gets the skill filter, a switch for the combat row, a switch for the experience line,
and an order for the page: skill order, level, experience, or closest to a level. The combat row is
never sorted with the others — a page ordered by level with "Combat level" somewhere in the middle
reads as a skill. The sort is a **stable insertion sort** written out rather than handed to
`Collections.sort` with a comparator per order: twenty-three rows once a tick is nothing either way,
and "closest to a level" is very nearly not a consistent comparator, two skills both 0 away being a
real case. Stability matters because a page that reshuffles its ties every tick is unreadable. A
maxed skill has nothing left to reach, which a plain comparison on 0 puts *first* — it goes last.

**Anti-drag** gets shift, a suspend key, and a chat line. Hold shift and the client's own hold time
is back for as long as you hold it — shift already means "the quick way" here, since shift-click
drops and shift-right-click is the settings menu, so the hand is already on the key. The suspend
key is for the session, not the settings file: a key pressed once by accident should not be a change
to what a player saved. **The chat line is on by default**, unlike the Ground items hotkey, because
this feature has no visible state: hiding the ground labels is its own feedback, whereas a suspended
drag delay looks exactly like a live one until you try to drag something — by which point you have
already dropped it in the wrong slot.

**Left-click swaps** gets the one thing it could not do before level 6: **colour the row a swap
promoted**. A swap is invisible by design — the point is that the option is simply there under the
left button — and that is also what makes a wrong one hard to find, because the menu looks normal
and the click does the wrong thing. The colour is set *after* the promotion, or it lands on whatever
index the row came from. Its chat lines can be turned off, with one exception: "you can only have
128 swaps" always speaks, because that one is the answer to a row that did nothing, and a silent
failure is the one thing worse than a chatty success.

**One hotkey parse, shared.** Ground items and Anti-drag both read a key out of a settings box, and
two readings of `F3` would eventually differ by one — which is a hotkey that fires the wrong key,
indistinguishable from one that does nothing. It lives in `Hotkey` now, with no delegate left behind
in either plugin.

**The Barrows door's green is one switch, and that is the answer.** It was the whole of Barrows
doors before Barrows took that row over. The green is the cache's own data that 377 threw away —
the unlocked form of each door ships with a recolour and a little extra light — so there is no
drawn highlight to configure and no colour to expose: on or off, and nothing more.

### Boosts and the Idle notifier, in detail

Boosts has nine settings, the Idle notifier seven, and they share one piece of code: **"only these
skills"**, a comma-separated list where part of a name is enough.

| Boosts | |
| --- | --- |
| Shown | When nothing is boosted, the difference instead of the levels, the heading |
| As | The panel (the default), a box per stat on the info box row with the stat's icon and level as RuneLite draws them, or both |
| Looks | A colour for boosted and for drained, text size |
| Which | Only these skills |
| Notify | When a boost wears off |

| Idle notifier | |
| --- | --- |
| When | Seconds without experience, only counting these skills |
| Again | Repeat every so many seconds, or say it once |
| Anyway | Warn before you have trained at all |
| Sound | An alert sound id, with a Test row to find one |
| Oxygen | RuneLite's: whether to say when your oxygen underwater falls to a percentage, and which |

**Matching is by prefix, and an empty list means every skill.** Prefix because `wood` for
Woodcutting and `att` for Attack are what people type — a substring rule would make `tack` match
Attack and a one-letter term match half the list. And an empty list meaning *everything* is the
opposite of the rule in Npc indicators, which is right in both places: there, an empty list is a
plugin nobody has set up yet and "everything" would outline the whole scene; here, the filter
*narrows* something already useful, so "no filter" has to mean "do not narrow it". A list of nothing
but commas is not a filter either — honouring it literally would show an empty panel with nothing
to explain it.

**The Idle notifier's repeat is a wind-back of its one counter**, not a second timer: after a
warning the tick count is set to the repeat interval short of the threshold, so the next warning is
due exactly then and nothing else is tracked. With no repeat the counter is left *at* the threshold,
so disarming is what stops it rather than the arithmetic.

**Hitpoints and prayer are not in this plugin at all** — not as a row, not as a notification. In
377 the server sends a skill's *current* level in `UPDATE_STAT`, so for hitpoints that is current
health and for prayer it is points left: a drained row read `Hitpoints 35/50`, which is a health
reading in a panel. The panel listed them until that was noticed and ruled on; it does not now.
Everything else wearing off is a potion to drink again, which is about what you are doing rather
than how close to death you are — and that distinction is the whole reason this half of the old
Status bars work survived when the rest was taken out.

One method, `isVital`, is what both the panel and the notice ask, by name rather than by index
because a `3` in a condition tells nobody why. Two separate exclusions could come to disagree about
which skills they covered, and the one that stayed would be the leak. The exclusion is on the
**skill**, not on the direction: a *boosted* hitpoints is left out too, or a hitpoints potion would
report a vital upward.

### Tile indicators, in detail

Eleven settings: three tiles, a colour and a fill each, outline thickness, and how solid a fill is.

**Three tiles, and two of them are not the same square while you move.** The cursor's tile is the
cursor's. "Your tile" is the *rendered* one: the client keeps a fine coordinate it interpolates
between tiles, so a marker drawn from it tracks your feet. **The true tile is what the server
sent** — `routeTileX[0]`, the newest entry in the step queue, which the renderer is still catching
up to. Mid-step it is the tile you are walking *onto*; standing still the two describe the same
square and the outlines sit on top of each other. Tick-perfect movement is read off the true one,
because that is where the server will act from, which is why RuneLite offers both and why they want
different colours.

The true tile is drawn **first**, so where the two coincide the one that tracks your feet is on top
— otherwise a stationary player sees the server's colour and concludes their own setting does
nothing.

**A tile is not a rectangle.** It is a quadrilateral whose four edges run at four different angles,
which is why two things here are built the way they are. The outline is drawn from four projected
corners rather than as a rect — the version that draws a rect looks fine under the player and wrong
everywhere else. And **thickness is concentric rings** pulled toward the tile's own centre, because
"thicken that edge" is a polygon-offset problem rather than a drawing one; rings cannot leave the
tile the way an outward offset could, and each ring's corners clamp at the centre so a distant tile
a few pixels across cannot grow a ring *bigger* than the one it was meant to sit inside.

**A fill is scanlines.** `OverlayGraphics` fills rectangles, so the honest version of a filled
quadrilateral is one one-pixel-high rect per screen row between the quad's edges — which is what a
polygon fill is, and is cheap at the size of a tile. It goes through `fillAlpha` so it can be seen
through, which is the only way a fill on the tile you are standing on does not hide you, and the
outline is drawn *after* it so it sits on top of its own fill.

The span arithmetic is pure and carries the most valuable checks in the plugin, because a wrong
span is not a slightly wrong tile — it is a bar of colour across the screen. Three cases matter: a
horizontal edge lying exactly on a row has to contribute **both** its ends, or the top and bottom
row of every tile is one pixel wide; a row the quad does not reach has to read as "draw nothing"
rather than as a span; and a tile seen exactly edge-on has every edge horizontal, which is a divide
by zero in the obvious implementation, inside a render loop.

### Mouse highlight, in detail

Eight settings: the text's colour and size, an outline instead of a box, the box and its colour,
opacity and border, and whether to show `Walk here`.

**`Walk here` was a rule and is now a setting, with the same default.** Everything that is not
something is walk-here, so showing it means a label following the cursor across every empty tile —
noise with a 100% duty cycle. It is offered because someone learning the interface may want it.

**While a right-click menu is open, the label stands aside.** That is not a setting. The label says
what a *left* click would do, and with a menu open in front of the player that is a click they are
not about to make — so it would be describing the wrong thing while sitting next to the list of
right ones. `ctx.isMenuOpen()` is what makes it askable, and is level 7.

### Npc indicators, in detail

Fourteen settings, plus the two ways of filling the list.

| | |
| --- | --- |
| Which | A comma-separated list of names, part of a name being enough |
| Marks | Outline their tiles, name them, include the combat level, where the name sits, outline the text |
| Outline | Which tiles of a big npc, and how thick the border is |
| Menu | Colour their right-click options |
| Bounds | Most marked at once |
| Notify | When one you named appears |
| Respawn | When a killed npc comes back, on the tile it comes back to - for marked npcs or every npc |

**Shift-right-click any npc for RuneLite's two rows, `Tag` above `Tag-All`.**

- **Tag** marks *that* npc and no other — one goblin out of six. It lasts while the npc is in
  view: it goes when the npc leaves (walks off, dies, or you walk away), when you log out or
  change worlds, and when the plugin is turned off. The goblin that respawns is a new one and is
  not marked. It is not saved. Choosing it again on a tagged npc reads `Un-tag`.
- **Tag-All** marks every npc with that name, and reads `Un-tag-All` once the name is on the list.
  It writes the same comma-separated setting the config box holds — through the plugin's own
  `PluginConfig`, so it survives a restart rather than living in a field. Typing the list is the
  escape hatch; this is the path, and a second store keyed differently would be two things to
  keep in step.

The two are independent: a goblin marked by its name offers `Tag` for itself and `Un-tag-All`
for the name, and taking either away leaves the other. A single-tagged npc is drawn exactly as a
listed one — tiles, name, menu colour — in its name's own colour if the name is listed with one,
and in the marker colour otherwise.

**Why single tags are by index and not saved.** The npc's index (its FACE_ENTITY number) is the
only thing that tells one goblin from another — `Actor`'s npc id is the config every goblin
shares — and indices are handed out again: when an npc leaves, the next to arrive may be given
its number. So a tag is dropped as the npc leaves the client's list (`NpcDespawned.npcIndex`) and
checked once a tick and on use; an empty slot or a different npc id there and it is gone, so a
stale tag can never mark a stranger. RuneLite keeps a tag across a respawn; here a tag is one npc.

**Matching is substring; tagging is exact.** `goblin` finds a Goblin and a Goblin Guard, because
the alternative reads as "nothing happened" the first time someone guesses a name slightly wrong.
But `Un-tag-All Goblin` must not take `Goblin Guard` with it, and a Goblin Guard merely *matched* by
`Goblin` must still offer **Tag-All** rather than Un-tag-All — or the menu would offer to remove
something it never added. Those are two different questions about the same list and the plugin
answers them with two different methods on purpose.

**A term may carry its own colour**, written `Goblin=FF0000`. Three monsters marked in the same
green tell you which three are interesting and nothing else — the same argument the per-item
colours in Ground items are built on. The first matching term wins, which is the order they are
written in, so a narrower rule goes above a broader one. A term coloured `000000` is read as having
no colour of its own, because 0 is already what the match walk answers for "no match": a marker
drawn in the colour that means "not drawn" is an npc that silently stops being marked.

**One walk answers both questions.** "Does this npc match" and "in what colour" are the same
search, so `matches` is `termColour` with a non-zero fallback and 0 means no. Two methods walking
the list separately could disagree about which term won.

**Border thickness is concentric rings, not a thick line.** A tile seen in perspective is a
quadrilateral whose four edges run at four angles, so "thicken that edge" is a polygon-offset
problem rather than a drawing one. Rings pulled in toward the tile's own centre are the honest
cheap version, and they cannot leave the tile the way an outward offset could. Each ring's corners
clamp at the centre, because a distant tile is a few pixels across and an inset that overshot would
draw a ring *bigger* than the one it was meant to sit inside.

**Appearances are by name, not by npc.** `Actor` carries the config id, which every Goblin shares,
so there is nothing here that could tell one Goblin from another — and a notice fired every time
one of six wandered in and out of the scene would be noise. A *name* going from absent to present
is the question a player actually has: the boss has spawned. The first tick after turning it on
reports nothing, and "nothing was here last tick" is tracked separately from "there was no last
tick" — conflating them made the first arrival after a scene emptied go unreported, which is the
exact case the feature exists for.

**Menu colouring uses only the colour.** Level 6 offers a row's order too, and this takes none of
it: moving an npc's `Attack` row is a change to what a click does, which is the client's business.
A row is identified by its kind tag (`@yel@` is an npc), because that is the only thing separating
`Attack @yel@Goblin` from `Take @lre@Bones` — without the check, a term like `bones` would colour
rows about items.

**Respawn timers know where, rather than learning it.** RuneLite's version waits for an npc to die
and come back once before it can say anything. Here the content's own spawn table ships with the
client (`NpcRespawns`, generated by `tools/bosstimers/make_respawns.py` from the same readers as
Boss timers' table): every npc the maps place, its spawn tiles, its `respawnrate` and how far from
its spawn it can be when it dies. A death - the npc leaving with its health bar at zero - starts a
countdown of `respawnrate` ticks from the despawn, which is when the engine's `npc_del` starts its
own, on the nearest spawn of that npc within its reach that is not already waiting. That is the
tile the engine puts it back on, whatever tile it died on. One goblin is never ambiguous; in a field
of six, two killed side by side get two different spawns, and the time is right whichever goblin
each was, because every spawn of one npc shares its respawn time. An npc no map places - a summon,
a random event - gets no timer, because it never comes back. The engine brings npcs back a few
percent early when the world is busy, and the client cannot see how busy, so an npc seen standing
on its spawn in the last tenth of the wait ends its timer.

### World map, in detail

Seven layers over the world map's own icons, each with its own switch, every point a disc in its
layer's colour with a tooltip saying what it is, and a key in the map's corner while any is on.
Discs rather than the cache's pictures, because most of what a layer marks sits a few tiles from
one of the map's own icons, and the same picture twice reads as the map drawing everything double.

Every position is the content's, generated into `WorldMapPoints` by `tools/worldmap/make_layers.py`:
a quest's first npc from the quest helper table and its spawn in the maps; every `[oploc]` outside
the agility courses that gates on `stat(agility) < n`, at its placed locs; the spell rows with a
`tele_coord` and the enchanted jewellery's destinations; each fairy ring code's far end; the placed
farming patches, trees from teak up and mining rocks, grouped into sites. Minigames and dungeon
entrances are not a layer: the map already draws both, and the content says nothing more about
either than its icon does.

A plugin of your own can add a layer the same way: `ctx.setWorldMapLayer(name, title, colour,
points)` with a list of `WorldMapPoint` (world tile, colour, tooltip lines), and
`ctx.clearWorldMapLayer(name)` in `shutDown`. A layer is replaced whole and keyed by name, so prefix
the name with your plugin's key.

### Agility, in detail

Marks every agility obstacle around you - all three courses, every shortcut, and the Yanille
dungeon - in a colour that says which kind it is and whether your level can use it.

**The obstacles come from this server's own content, not from OSRS.** The rooftop locs here
were grafted in from OSRS and re-encoded, so they carry new ids - OSRS's loc 11404, Draynor's
rough wall, is **18897** in this build. A table copied from a wiki, or from the OSRS ids the
scripts' own comments name, marks nothing at all. `AgilityObstacles` is generated from
DeathPlateau-Content's **default branch** by reading every `[oploc*,name]` handler under
`scripts/skill_agility/scripts`, resolving each name through `pack/loc.pack`, and taking the
requirement from the `stat(agility) < n` the handler gates on - or, where the gate is on the
course's entry rather than on each obstacle, from that course's own `^name_level` constant.
The labels are the `name=` the cache ships, so a mark reads the same as the right-click menu.

**126 obstacles across fifteen sources**: the gnome (9), barbarian (6) and wilderness (8)
courses; the nine rooftop courses - Draynor (7, level 1), Al Kharid (8, 20), Varrock (7, 30),
Canifis (8, 40), Falador (14, 50), Seers (6, 60), Pollnivneach (9, 70), Rellekka (7, 80) and
Ardougne (7, 90); 26 shortcuts and log balances; and 4 in the Yanille dungeon.

**The skill's own directory is the source, and getting that wrong shipped the plugin with nine
courses missing.** The first table was generated from a content checkout three weeks stale, on
a branch that predated the rooftop courses - so the plugin marked the barbarian course and the
shortcuts and silently ignored two thirds of the skill. Two narrower definitions also fail:
searching for files *named* "agility" finds the directory but not that it has grown, and
searching for handlers that *grant agility experience* misses six rooftop courses, which award
it through a shared helper rather than calling `agility_xp` themselves. Every `[oploc*]`
handler under that directory is an obstacle by construction. The test pins the count and one
anchor per course, so a regeneration from a stale checkout fails rather than quietly shrinking.

**Five handlers are deliberately not in the table.** Three of them -
`_monkeybars`, `_island_rope_swing` and `_karamja_stepping_stone` - bind loc CATEGORIES, and no
loc in this content belongs to any of them: they were ported ahead of the locs they are for, and
are dead code until those land. The other two are `shuttwistedchest` and `trappedchaosaltar`, a
locked chest and a prayer altar with a trapdoor under it, which are in the Yanille dungeon's
script file only because that is where Yanille's scripts live. Marking them as agility obstacles
would be the table believing its source too literally.

**Twenty-three settings.** One switch per course, not one for "courses": there are twelve of them and a player trains
one at a time, so a single switch is the wrong grain: it is on for the course you are running
and on for the eleven you are not. Shortcuts and the dungeon keep a switch each, making
fourteen. `wanted()` looks the switch up BY INDEX against a list in the courses' own order,
which is compact and buys one risk - a list one out of step would map Falador's switch onto
Seers' obstacles, and every switch would still appear to work. The check for it turns each
course on alone and asserts only that course's obstacles answer, which is the only arrangement
that catches a crossed mapping.

**A shortcut you cannot use yet is drawn in a third colour rather than hidden.** Knowing a 70
Agility crevice is there is most of why anyone trains the skill. The switch to hide them is for
players who would rather not see what they cannot use, and it is off.

**The level is read by NAME, not by a hardcoded index.** Agility is 16 in a stock 377 cache and
this server is free to change that; a wrong constant would gate every shortcut by some other
skill's level, which looks like the plugin working. If the cache has no Agility skill at all,
nothing is locked - marking an obstacle a player cannot use is the lesser mistake.

**Scanned once a tick, not once a frame.** The client keeps no list of locs: it keeps a 104x104
grid of squares with four slots each, so finding obstacles is a walk of the whole grid. That is
cheap once a tick and silly fifty times a second. It is rescanned every tick rather than cached
against a scene-change event because obstacles are ordinary scenery - a gate the server opens is
a different loc in the same square, and a cache would go on marking the old one.

**All four layers are scanned**, because the obstacles alone span all of them: a gate is a wall,
a stile is scenery, a strange floor is a ground decoration. A multi-tile obstacle is marked on
every tile it stands on, with its size turned by its rotation - a three-by-one log laid
north-south covers three tiles of z, and the loc type gives its size unrotated.

### XP drops, in detail

Fifteen settings, and the thing to know before changing any of them is the rule the feature was
tuned around:

**A row's fade is set when the row is created and never refreshed.** Every row leaves on its own
schedule no matter what gains experience after it, which is what makes the column read as drops
rather than as a list. The numbers came out of that tuning - 3000ms was too slow, 600ms too fast,
1500ms right - and they are the defaults the boxes start at.

| | |
| --- | --- |
| Looks | Drop colour, text size, outline instead of a shadow, the skill icon, the skill's name on the row |
| Motion | Which way the column runs, how fast rows settle, how long one stays, how many at once |
| Grouping | Add up gains in the same skill instead of a row per gain |
| The panel | Show it, how long it stays, the progress bar's colour, experience per hour |
| Notify | On a level up |

**Grouping had to be built inside that fade rule rather than around it.** Adding a gain into the
row that is already there does not extend it: a running total that refreshed its own fade would be
a row that never leaves while you train, which is a different feature and one the drops were
explicitly tuned away from. It also only ever grows the *newest* row - a row further down has
already eased into place and had others arrive after it, and growing it would make a number change
in the middle of the column with nothing arriving to explain it.

**Experience per hour stays at 0 for the first second.** Dividing a gain by a few milliseconds
gives a figure in the hundreds of millions, which measures the denominator rather than the player.
The figure is a `long` the whole way through for the same reason: a short session of a maxed
account leaves `int` behind long before it stops being a number worth printing.

**A 99 never announces a level up.** `getExperienceForLevel` has nothing past level 100 and answers
level 99's own figure for it, so a maxed skill's "next level" threshold is experience the player
already has. Without the guard, every single drop at 99 would announce a level up for the rest of
that account's life. The level-up check also reads the level from *before* the change, because the
packet handler posts `StatChanged` before it recomputes `skillBaseLevel` - which is what lets the
plugin compare without keeping a copy of the experience curve.

### Timers and Boss timers, in detail

Both are RuneLite's plugins of the same name, and both draw on the **info box row**: small squares
with a picture, a countdown along the bottom and a tooltip, which the client draws as one row for
every plugin that has boxes - so two plugins' boxes never land on each other, and Alt-drag moves
the whole row. A plugin puts one up with `addInfoBox(new InfoBox("Name").setObjIcon(id))` and
changes its text as the countdown moves; turning the plugin off takes its boxes away. Four in a row,
35 pixels each, RuneLite's layout and background.

**Timers** shows the effects this game actually has, each from the server's own words or pictures:
antifire, the antipoisons and anti-venoms (one box - the server keeps one poison counter), Charge,
Vengeance and Vengeance active, every freeze (Bind, Snare, Entangle, the four ice spells, a jade
bolt), the imbued heart, home teleport, Magic Imbue, Spellbook Swap, the God Wars altars, a
pickpocket stun, the dragonfire shield and the cannon. One switch for each, as RuneLite has. The
rules - how long, what a second sip does, what survives a logout - are in `EffectTimers`, with the
content line each number came from. Three of them are counted by the server in whole real minutes,
so their end is worked out to the turn of the minute, not as "about N minutes".

Left out, because the game does not have them: teleblock, stamina, overloads, divine potions,
super antifire, prayer enhance. Left out because the client is told too little: Vengeance Other's
cooldown on the caster, and the Abyssal tentacle's bind.

**Boss timers** starts a box when a boss you can see dies, counting down to its return. The table
is generated from the content by `tools/bosstimers/make_bosses.py` - the content's own boss list
and each npc's `respawnrate` - so it is this server's times, not Old School's.

### Attack Styles and Ammo, in detail

Both are RuneLite's plugins of the same name. **Attack Styles** names the style you fight with and
what it trains - "Aggressive (Strength)", "Longrange (Ranged and Defence)" - from the combat tab the
server put up (`ctx.getTabInterfaceId(0)`) and the style varp. The table behind it is generated from
the content by `tools/attackstyles/make_styles.py`: the tab each weapon category shows, its style
rows, what `give_combat_experience` awards, and each tab's buttons. Warn for a skill and the box
turns red; Remove warned styles takes those buttons off the tab with `setHiddenComponents`, so they
are neither drawn nor clickable. Hitpoints is never named.

**Ammo** puts the ammo slot on the info box row with how many are left - or the weapon, when it is a
pile you throw (darts, knives, throwing axes, javelins, chinchompas). The slots and the thrown
weapons are generated from the content by `tools/ammo/make_ammo.py`. A toxic blowpipe shows its
darts as its last Check said, because the server does not send the darts varp.

### Fight Cave, Castle Wars and Duel Arena, in detail

Three minigame plugins, each checked against the content before it was built.

**Fight Cave** is RuneLite's wave overlay: "Current wave" and "Next wave", each monster as `2x Ket-Zek -
Level 360`, and a choice of either or both. The server does not send the wave, and the cave is an
instance, so the wave comes from the game's own `Wave N` chat line and the lines in and out say
whether you are inside. The monsters are worked out the way the content spawns them - greedy
subtraction over thresholds 1, 3, 7, 15 and 31 - rather than copied from Old School's table; the test
checks the result against the wiki cells the content itself was checked against. RuneLite's prayer
helper for TzTok-Jad is not here, nor anything else about prayer.

**Castle Wars** reads what the game's own Castle Wars overlays read: the two sides' varps (score in
the top byte, standard two bits under it) and the timer varp, all three already sent. The team is not
sent, but the hooded cloak a waiting room puts on you is, and cannot be taken off inside. The timer
counts whole minutes; once one turns over in front of you the box counts to the second. Your own
captures and kills show only on a server that sends `castlewars_main`.

**Duel Arena** sets out the rules from the `dueloptions` varp in the 2006 screen's own words, No
Forfeit and No Movement in red, ending with what you may still fight with. After you press Accept it
remembers their stake and the rules, and if either changes it says exactly what - "Coins: 5,000,000 now
500,000" - with a notification, and keeps saying it through the confirm screen. Your own stake is not
watched: only you can change it. Wins and losses come from the game's result lines, counted only in
the arenas; the game says nothing when you forfeit, so a forfeit is the trapdoor's question followed by
leaving with no other result. The record is saved per account and can be reset from the plugin's page.
### Hunter, Implings and Pyramid Plunder, in detail

All three are RuneLite's plugins of the same name, and none needs anything new from the API.

**Hunter** draws RuneLite's pie on every trap you set: yellow while it is open (its fill turning
red in the last quarter), red once it has sprung empty, green with something in it, a whole orange
circle in the tick it spends shutting. The pie runs down over this game's own trap time - 200
ticks from the trap's last change, after which it falls over - not RuneLite's fixed minute. Which
traps are yours comes from the server's five trap varps when it sends them (`ctx.isVarpSent`), and
otherwise RuneLite's way: the trap that appears on, or beside, the tile you knelt on when "You begin
setting up the trap." arrived. RuneLite's one notification is for maniacal monkeys, which this game
does not have, so it is offered for every trap: off by default, it says when one of yours catches
something or comes up empty. The trap states are listed by id in `HunterTraps`, and
`run_huntertest.py` checks them against the content's own list.

**Implings** marks implings by type - the tile and the name, in RuneLite's colour for each - with
None, Highlight or Notify per type and RuneLite's defaults (dragon and lucky highlighted). Notify
says "Baby impling is in the area" when one more of that type comes into view. Show spawn
locations labels Puro-Puro's 51 fixed impling spawns, read from the maze's own map. There is no
crystal impling in this game and no minimap drawing for plugins, so neither is offered.

**Pyramid Plunder** reads the run from its two varps, which the content already sends: a box with
the pharaoh's sceptre and the time left, red under the warning you set, its tooltip the room and
the Thieving level it needs. The time is counted to the tick from the moment the half-minute count
goes down. It outlines the urns (not emptied, no snake found), the Grand Gold Chest (shut) and the
sarcophagus (not yet emptied) from the room you choose on; the tomb doors still locked and not
already found to lead nowhere; and the spear trap into the room you are up to, until you are
through it. There is no on-screen game timer here to hide, so RuneLite's Hide default timer is not
offered.
### Kingdom of Miscellania and the Warriors' Guild, in detail

**Kingdom of Miscellania** is RuneLite's plugin: a box reading your approval as a percentage while
you stand in the kingdom, its tooltip the approval out of 127 and the coffer, and RuneLite's three
settings for a chat line at login when either is low. The coffer is sent by the server; the
approval is not yet, so until it is the box shows what Advisor Ghrim or the quest journal last said,
aged by the kingdom's own daily decay, and says so. The coffer tops out at 5,000,000 here, as it did
before Royal Trouble.

**Warriors' Guild** has no RuneLite plugin of its own. In a cyclops room it shows two boxes: your
tokens, and a countdown to the next ten the room takes, counted from the game's own "10 of your
tokens crumble away." An Attack cape takes nothing, so it has no countdown. The cyclopes in the
room and any animated armour can be outlined.

### Chat history, Chat filter and Chat colour, in detail

Three of RuneLite's plugins that all touch the chatbox, built so they do not fight: **the filter
decides whether a line shows, the colour decides how it looks, and the history keeps what arrived.**
The filter is asked once, as a message arrives (`Plugin.filterChatMessage`); every other plugin is
still told what really arrived (`ChatMessage`), so the history keeps a line you censored, and a line
put back after a login goes through the filter again. The colour is asked as the chatbox is drawn
(`Plugin.chatPartColour`), so a colour picked now repaints the lines already there; Chat
notifications' highlight, set on a line as it arrived, still wins.

**Chat history** keeps the last hundred public, private and clan messages - never game messages,
as RuneLite's - for as long as the client is open, and puts them back after the game's welcome line
("Welcome to Death Plateau.", content `login.rs2`). Tab, while a private message is open, moves its
target back through the last five people you swapped private messages with, newest first, and
wraps; the client's own Tab, which opens one to whoever last messaged you, is untouched. Copy to
clipboard is on every chat line's right-click menu and copies the words without tags or the name.
Clear history is on the six buttons under the chatbox, each clearing the kinds its button shows;
the buttons had no menu before, so a right click on one now opens it in the chatbox just above. A
plugin's chat row is never the left click: the client passes over it for the click and the hover
text.

**Chat filter** has RuneLite's settings and rules: words are literal and found anywhere, any case;
regexes and names are regular expressions, and one that does not compile is dropped. The settings
box is one line, so regexes and names are separated with `;;` as well as one per line. Your own
lines are never filtered, friends' and clan members' only when you say. Of the server's lines only
game messages (examines included) are filtered, and only with "Filter game chat" on - not trade or
duel requests or friends logging in and out, which RuneLite leaves alone too. Colour tags in a game
message are not words: they are skipped when matching and left standing when censoring. The words
over a player's head follow the chatbox. A list changed applies to what arrives next: the client
has no record of a line's words from before they were filtered.

**Chat colour** has RuneLite's names for every kind this game has, each defaulting to the colour
the game already draws it in, so it changes nothing until a colour is picked: public chat, private
messages sent and received (friends logging in and out with the received ones, as the game draws
them), clan chat and its channel name, trade requests, duel requests, game messages and examines,
and the names - usernames, private chat usernames, clan chat usernames, a friend's in public chat
and your own. An examine is a game message here; the client marks the ones it writes itself (an
object's or scenery's) so they can be told apart. A game message keeps the server's own coloured
words: `@bla@`, which closes a coloured span, goes back to the colour you picked rather than black.

Left out, because the game does not have them: friends chat and guest clan chat (this game has one
channel, which it calls clan chat), autochat, RuneLite's trade chat channel, a separate server
message colour, Filtered, and the "highlight" colours - the server's colour tags are a fixed set
this client cannot draw in a colour of the player's, and Chat notifications has its own highlight.
RuneLite's opaque and transparent sets are one set: this client has one chatbox. The split private
chat over the game view keeps its own shadowed colours.

### Ground markers, Object markers, Player indicators and Entity hider, in detail

Four of RuneLite's plugins about what is in the world: tiles you chose, objects you chose, people by
who they are to you, and what you would rather not see at all.

**Ground markers has seven settings**: the colour for new markers, whether each marker keeps its own
colour, the outline's thickness, the fill, labels, the minimap, and the saved markers themselves.
Shift-right-click a tile and choose Mark tile; on a marked tile the menu offers Unmark tile, Label
tile and Colour tile, and the last two ask in the game's own input box (a colour by name - red,
green, cyan, orange - or six hex digits). Bare ground has no target in a menu, only Walk here, so
the tile is the one under the cursor; that is read only while Shift is held, so nobody who never
marks a tile pays for the hit test, and only after a few frames of it, because the first answer is
whatever was last asked.

**Object markers has seven settings**: the colour, keeping each marker's own, the object's shape,
its tiles, the thickness, the fill and the saved objects. Shift-right-click an object and Mark
object; marked, it offers Unmark object and Colour object. A marker is the object's id AND its tile,
as RuneLite keys it, so marking one tree does not light up the forest; for a door or a farming patch
the id is the one the scene holds, so it stays marked whichever way it is showing. The shape is the
outline of the model as the scene drew it - the convex hull of its projected vertices,
`ctx.getLocHull` - and where there is no shape to be had (a diagonal wall decoration, or no model)
its tiles are drawn instead, so a marker never silently draws nothing. The scene is walked once a
game tick, and only when something is marked on your level.

Both keep their markers **in their own setting, as text** - `x,z,level,colour,label` per tile and
`id,x,z,level,colour` per object, separated by `;`. That is saved with every other setting, so it
follows a settings profile (which can be linked to an account), and it is RuneLite's import and
export: copy the box, paste it into someone else's. A paste is read leniently - an entry that does
not parse is skipped rather than costing the rest.

**Player indicators has thirteen settings**: whether to mark yourself, your friends, the people in
your clan chat and everyone else, a colour for each, where the name goes (over the head, at the
feet, or not at all), the combat level, tiles, the minimap and the menu. Friends are the client's
friends list and the clan is the channel you are in now. The groups are checked in RuneLite's order -
you, friends, clan chat, everyone else - and a switched-off group hands a person on: with friends off,
a friend in your clan is drawn in the clan colour. "Everyone else" is only people in neither group.
Menu rows are coloured, never moved. Left out: team-cape colours and clan rank icons, which the
client is not told.

**Entity hider has eleven settings**: other players, friends, clan chat, the words and hitsplats over
the players hidden, yourself, the words over you, every npc, npcs by name (whole names, `*` for
anything), your own pet, other players' pets, and projectiles. A hidden thing is kept out of the
scene before it is drawn, so neither the software renderer nor the GPU plugin draws it and the mouse
cannot find it - no right-click rows, nothing to misclick. It is only gone from this screen: nothing
is sent, the server still has it, and turning the plugin off brings everyone back at once. Your pet
is the one the server's follower slot names; anyone else's is an npc whose config marks it a
follower. Left out from RuneLite: thralls (not in this game), random events (they have to be
answered, so hiding one only hides the question), dead npcs and the npcs attacking you.

**The minimap** (`Overlay.LAYER_MINIMAP`, `ctx.projectMinimap`) is new with these: a dot drawn where
the game would put its own for the same place, turned and zoomed with the map, and never on the
frame round it. "Zoomed" includes the player's own minimap zoom (the wheel over the map, from the
F9 settings): `projectMinimap` reads it, so a plugin that draws through it needs nothing of its
own to follow the zoom, and its reach is the round map's 80 pixels at every zoom. Player indicators colours a marked person's dot over the game's white one; Ground
markers puts a dot on each marked tile.

### Status bars, in detail

RuneLite's Status Bars, asked back for after the earlier version was taken out: two bars beside the
inventory, hitpoints on the left and prayer on the right unless the player picks run energy, special
attack or nothing for a side. Off until the player turns it on.

**The bars are inside the side panel**, in the sixteen pixels between the bag and the panel's edge,
drawn on `Overlay.LAYER_SIDEBAR`. RuneLite hangs them off the inventory widget; here the panel is one
190x261 picture that fixed mode draws at 547,205 and both resizable layouts copy wherever the window
has room, so one placement is right in all three modes and at every HUD scale. They are drawn only
while a bag is what the panel shows - the inventory tab, or the bag beside a bank, shop, trade or
duel - because every other tab is full to its edges; and a panel folded away in the modern layout
takes them with it. That is RuneLite's "hidden when the inventory is" in this client's terms.

**The numbers**: hitpoints and prayer are the current level over the base, run energy is
`ctx.getRunEnergy`, and special attack is varp 300, `sa_energy`, over ten - the packed id, which the
test reads back out of the engine's `varp.dat`. Any of the prayer varps (83-100, 1209-1216) being
on brightens the prayer bar. Pointing at food or a potion in the bag puts a lighter section on top of
the fill for what it would restore - Item stats' own figure, uncapped as RuneLite draws it, turning
pale green where it would go past full.

**Poison is read off the screen.** The server never sends `%poison` or `%venom`, so the hitpoints bar
goes green on a poison splat over your head or "You have been poisoned!", darker green for venom, and
back to red on an antipoison's, anti-venom's or Cure Me's line, on death, or 35 ticks after the last
splat - the poison timer's 30 and a little over. 377's disease splats are never sent by anything, so
there is no disease colour. The two context methods it added are `ctx.getSidebarInvBounds` and
`ctx.getOwnHitsplats`.

**Left out from RuneLite**: the bar width setting (the strip beside a 377 bag is what it is, 13
pixels), "hide after combat" (the client is not told when you are in combat), and the special attack
icon (377 has no special attack orb to take one from). The skill icons are the stats tab's, shrunk to
the bar's width; run energy's is the Options tab's.

### Opponent information, in detail

**Who you are fighting** is RuneLite's rule. It is whatever your own player is facing - the server
keeps that on what you are interacting with - once something has hit it, so talking to a banker
draws nothing. Failing that it is whatever is hitting you: with auto retaliate off you face nothing,
but the npc or player attacking you faces you, and the nearest one with a combat level is taken.
The box goes five seconds after the fight ends, and five seconds after the killing blow.

**The numbers are the server's.** The 377 hit mask sends an npc's current and most hitpoints as two
bytes - the bar over its head is drawn from them - so "12/31" is what the server said, exactly. Above
255 hitpoints the engine squeezes the pair into a byte, and the content's own hitpoints for every npc
(`NpcHitpoints`, generated by `tools/opponent/make_hitpoints.py`) turn it back into numbers, never
more than one out for anything in this game. A big npc the table does not know shows a percentage.
Nothing is shown for an npc until something has hit it in view, rather than a guess.

**Settings**: health as hitpoints, a percentage or both, and whom it is fighting - under the bar
whenever that is somebody else, and when you hover over the box if it is you. A player you fight
gets the same box, with their exact hitpoints once you or anyone has hit them. Left out from
RuneLite: marking your opponent in the right-click menu (a menu row names an npc's kind, so every
goblin's rows would be marked for the one you are fighting).

### Bank, in detail

**Value search** is RuneLite's syntax, typed into the bank's own search box: `>1m`, `<100k`, `=5`,
`>=500`, `<=10k` or a range `100k-1m`; numbers take `k`, `m` and `b` and a decimal point (`1.5m`).
A prefix says which number: `qty` the quantity, `ge` the value, `ha` or `alch` high alchemy, and
none the larger of value and high alchemy, as RuneLite does. There is no Grand Exchange here, so
`ge` is the store value Item prices shows as **Value**, coins and platinum tokens at face value.
The **stack** is compared, the bank's whole holding of the item - `>1m` finds a million feathers -
and RuneLite's `i` (or `per`) after the prefix compares one of it instead. A placeholder holds
nothing and is worth nothing; a bank filler is never a value match. Anything else typed is the
name search it always was, and an item whose name contains what you typed still shows.

**Disable left-click**, three switches, all off: Deposit inventory, Deposit worn items, and the
placeholder padlock (Always set placeholders, with Release all placeholders under it). Switched on,
a left click on the button opens its menu, as a right click does, and the action is chosen from
there. The Old School bank's buttons, so only while the content speaks it (varp 2567).

**The search shortcut**, Ctrl+F unless changed: `Ctrl+`, `Alt+` and `Shift+` in front of a key, an
F-key, or a key alone. Only while the bank is open, never while another text box has the keyboard -
an amount, a name, the PIN keypad, the search itself - and a key that types a letter not while a
chat line is half typed. The bank's value on its title is Item prices', where it already was.

### Bank tags, in detail

**Tags.** Right-click a bank item for `Edit-tags` and type its tags as a comma list - `food, melee`.
Several to an item; they are RuneLite's, so trimmed, lower case and without `<`, `>`, `/` or `:`.
A tag belongs to the item, so its note and its placeholder carry it too. `tag:food` in the bank
search shows only what is tagged food (a tag found by its start, as RuneLite finds it), and a plain
search finds an item by a tag as well as by its name.

**Tag tabs** go down the bank's left side, in the margin beside the items, as RuneLite puts them:
a new-tab button level with the bank's own tabs, then the tabs under an up arrow, as many as fit,
and a down arrow. The tabs are the bank's own tab sprite. In resizable mode the bank is taller and
so is the column; with the incinerator shown the column stops above it. Click a tab to see its items
(click it again to go back), drag an item onto one to tag it, drag a tab onto another to move it (a
swap, or an insert with the bank's Insert switch), and use the wheel or the arrows when there are
more than fit. Right-click: `Change icon` (type an item's name), `Enable layout` / `Disable layout`,
`Export tag tab`, `Rename tag tab` (into a name that exists, the two are merged), `Delete tag tab`
(the tags stay on the items) and `Delete tab and tags`. The button's right-click has `Import tag tab`.

**A tag tab is a view, not a move.** Nothing in the bank is rearranged to show one and nothing is
sent: each cell stands for the item's real slot, so Withdraw from a tag tab withdraws exactly what
it does from the main bank. A layout places a tab's items where you put them, gaps and all; dragging
in a layout moves the item in the layout and nowhere else. An item the layout names that the bank
no longer holds is drawn faded, with `Duplicate-item` and `Remove-layout`; a tagged item you deposit
takes the layout's first gap. Clicking one of the bank's own tabs, or opening the search, closes the
tag tab.

**Export is RuneLite's format** - `banktags,1,name,icon,items...[,layout,cell,item...]`, copied to
the clipboard - so a tab exported from RuneLite imports here and one exported here imports there.

**Settings**: RuneLite's four - use tag tabs, remember the last tag tab, remove tab separators (the
lines between the bank's own tabs inside a tag tab), and prevent dragging items inside a tag tab.
Kept per account in the plugin's own file; nothing goes to the server. Only with the Old School bank
(varp 2567); the 377 bank is untouched.

**Left out from RuneLite**: variation tags (`*`, which needs RuneLite's item variation table), the
`View tag tabs` list, the Grand Exchange's tag search (there is no Grand Exchange), `Tag-inventory` /
`Tag-equipment` on the deposit buttons, and the delete prompt's three choices (the chatbox has no menu
of choices, so they are two rows).

### Chat timestamps, Report button, Friend list, Examine and Logout timer, in detail

**Chat timestamps** writes the time a message reached you in front of it, in the format you give
(Java's letters: `HH:mm` is 14:05, `hh:mm a` is 02:05 PM) and in the time zone your computer is set
to - the server's zone never comes into it. The stamp is on every kind of line and on the split
private chat; the lines move right to make room, and the chatbox is wrapped again when the format
changes. Chat history keeps each line's time, so a line put back after a login keeps its own.

**Report button** keeps the button working - it still opens the report screen - and changes only
its words. "Server Time" stands where RuneLite has "Jagex HQ Time" and is US Eastern, where the
server is; "Idle Time" is the server's idle clock (see the Logout timer).

**Friend list**'s limits are the server's (FriendServerRepository): 200 friends for a member, 100
otherwise, and 100 ignored names. The titles are plain labels, retitled with `setComponentText`,
which never applies to a button.

**Examine** prices what you examine in the bag, the bank, the worn tab or a shop, or on the ground:
the store value (there is no Grand Exchange) and high alchemy, for the stack and for one. Coins say
nothing; a note is priced as its item; a shop's stock and a ground item are priced as one.

**Logout timer** cannot stretch the idle logout as RuneLite's does, because here the server decides
it: ten minutes (1000 ticks) after the last thing the server counted as you being there - an action,
a click, the camera, the mouse moved over the game, a chat line sent - it logs you out once you are
out of combat, and after thirty minutes even in combat. Typing without pressing Enter sends nothing
and does not count. The client keeps the same clock from the packets it sends, so the warning comes
when the server's time is really running out. Administrators are never idled out and never warned.
### Mage Training Arena, in detail

RuneLite's plugin of the same name, with its four settings (one per room, all on), ported to the
arena this game actually has (the content's `area_mage_training_arena`), which is not Old School's.
**No room here has an interface**: Old School draws the alchemy values, the bonus shape and the
points on screen and RuneLite reads them off it; here the values are worked out on the server from
its clock and never sent. So the plugin learns the two rotations from the game's own lines - a
cupboard's "It is worth 15 coins to the arena right now", the coins an alchemy pays, the points an
Enchant earns - and keeps time from there. One reading names the round; the first reading after a
change says when it turns over, and from then on it is right to a few ticks until you log out.

**Alchemists' Playground.** The cupboards never shuffle here (boots, kiteshield, med helm, emerald,
longsword, then three empty), so every cupboard shows its item from the start; what moves is the
value - 1, 5, 8, 15 and 30 coins dealt round the five items, one place a minute. Each cupboard's
item carries its value under it and `(free)` on the one that costs no runes; the best cupboard is
outlined (RuneLite points its hint arrow at it, which plugins here cannot set) and the best item is
outlined in the pack. `Time until items swap` appears on the info box row once a swap has been seen.

**Telekinetic Theatre.** RuneLite's solver: the fewest casts from where the statue is (or, while it
slides, from where it will stop) to the exit, on the map's own walls (`ctx.canStep`, level 29). The
statue's square is green when you stand on the side for the next cast, red when not and yellow while
it moves, with where it will stop in orange; the place to stand for this cast is the same colour and
the one after is cyan. The exit is outlined in white too - nothing on this map marks it.

**Enchantment Chamber.** The shape worth two extra points (it changes every 24 seconds) on the info
box row, its piles outlined and the shape outlined in the pack, learnt from what an Enchant cast
earns. Dragonstones come out of the piles here, never onto the floor, so RuneLite's arrow to the
nearest floor dragonstone has nothing to point at and is left out.

**Creature Graveyard.** RuneLite's counter: the fruit the bones you hold will make (the piles always
give bones worth 1, 2, 3 and 4). Red with none, orange, then green once the fruit will fill the
pack - fruit that does not fit is lost here, which matters more than RuneLite's 16.

### Inventory grid, Interact highlight, Metronome and Screen markers, in detail

**Inventory grid** draws while an item is dragged round the bag or the bag beside the bank (the 2006
bank's and the Old School bank's alike) - from the moment the client itself calls it a drag, so
Anti-drag's longer hold delays it too. Not on the bank's own grid, as RuneLite's is not. Its two
colours have an opacity setting each, since a colour setting here has no alpha.

**Interact highlight** rings the npc, player, object or floor item under the cursor, and the one you
clicked or are facing, round its silhouette as the scene draws it (`ctx.drawOutline`). A loc or floor
item is let go of when you arrive at it, an npc when it despawns, and Walk here lets go of anything.
One opacity setting stands in for the alpha RuneLite's twelve colours each carry.

**Metronome** plays pop2 for the tick and pop1 for the tock (synth.pack 476 and 475; RuneLite's Grand
Exchange plops are not in this game's cache), at its own volume whatever the game's sound effects are
set to, straight away rather than in the server's sound queue.

**Screen markers** has a page on the rail (the marker icon). Add, then drag a box anywhere on the game
- over the scene, the side panel, the chatbox or the minimap - and Save; a right-click while drawing
cancels. Each marker's row has Show/Hide, and its right-click menu Rename, Border colour, Border
thickness, Fill colour, Fill opacity, Show/Hide label, Redraw and Delete. Saved in the plugin's
`markers` setting as text, so it can be copied and pasted between clients.

**Left out from RuneLite**: Screen markers' snapping a new box to the interface component under the
cursor, resizing or moving a marker by dragging it (Redraw instead), RuneLite's colour picker
(colours are typed, a name or six hex digits) and its delete confirmation; Inventory grid's worn
items beside the bank (the 2006 bank has no such panel); and per-colour alpha in all three.

### Skill calculator, in detail

**Everything on it is the content's.** RuneLite's calculator is a set of tables of Old School
actions; this game's actions, levels and experience are not those, so the page reads
`SkillCalculatorData`, generated by `tools/skillcalc/make_skillcalc.py` from the content - one
module per skill in `tools/skillcalc/skills/`, each reading the dbtables, configs and scripts its
skill is built from. Every script that pays a skill experience is either read for that skill's rows
or named with the reason it is not (a quest reward, a shortcut, a minigame's own payout), so a new
way to train a skill is a failing build until it is one or the other. The suite reruns the
generator with `--check` against the content.

**The options are the content's too:** the skilling outfits' 2.5% where an outfit pays one (read
out of the scripts that apply it), the Goldsmith gauntlets on gold bars, and the Prayer altars this
game multiplies bones at - which, like RuneLite's, cannot be stacked with one another. Each is
applied the way its script applies it, rounding down. RuneLite's XP multiplier box is the choice of
this game's three experience rates, kept between sessions, since the server does not tell the client
which rate an account plays at.

**What is different.** A page row cannot see Shift, so a click adds an action to the sum at the top
and a second click takes it out, with a Clear button. RuneLite's green, orange and red edges are
words on the row: "unlocks on the way" and "not before the target". Members' actions are listed on
every world. Sailing and the experience-goal target are not here, because this game has neither.

### The Fossil Island plugins, in detail

Six plugins, and rows on two that were here already, for what there is to do on Fossil Island. Each
follows the RuneLite or Plugin Hub plugin of its name - its settings, their defaults, its words and
its colours - and `resources/deathplateau/plugins/NOTICE.txt` says whose each one is. None of them
does anything on a world without the island.

**Herbiboar.** RuneLite's settings. It reads this game's own trail: which prints you have found are
varbits, as in Old School, and the thing to search next and the place the trail has led to are two
varps the server sends. The tunnel is marked only where the trail ends, since the other eight holes
in the forest are empty.

**Drift Net.** RuneLite's settings but one. There is no "Tagged timeout": a shoal you chase here
becomes another npc until it calms down, so the game says which are frightened and nothing has to be
timed.

**Sulliuscep run.** The Hub plugin's settings and its own list of vines.

**Volcanic Mine.** The same warnings at the same times, read off the clock on the mine's own overlay,
so joining a game half way through is right as well.

**Seaweed Spore Notifier.** Its two settings, and its words. Spores nobody has picked up are not
announced twice.

**Underwater Agility.** Everything off until it is chosen, as in the original. The chest is found by
the hint arrow over it. Left out: replacing the swim animation, hiding the water and hiding scenery,
which plugins here cannot do; one colour per thing rather than a line and a fill; and the panel
counts from when you went into the water and not from a right-click reset.

**Farm patches** has RuneLite's Time Tracking rows for the island: hardwood, seaweed and bird houses,
a tab each. Patches count down by the server's own minutes. A bird house is **Done** when the server
says it is; the minutes before that are counted from when this client saw the seed go in, so a house
seeded on another computer says the longest it could be. "Notify when bird houses are done" is off
until chosen.

**The Idle notifier's oxygen notification** is RuneLite's, off, at 1%. It reads the percentage the
game puts on the screen underwater, says so once, and again only after you have breathed.

Notices from these wait their turn: the client lets one through every second and a half, and two
things happening on one tick are both said, a moment apart.

## Restyling the right-click menu

Level 6. From a `MenuBuilt` handler, a plugin can draw one row in another colour and move one row
to the bottom:

```java
@Subscribe
public void onMenuBuilt(MenuBuilt event) {
    for (int i = 1; i < event.size; i++) {
        if (this.ctx.isGroundItemTake(i)) {
            this.ctx.setMenuColour(i, 0x707070);
            this.ctx.deprioritiseMenuEntry(i);
        }
    }
}
```

**There is no way to change what a row says or what it does**, and there will not be. A plugin that
could relabel a row could put "Bank" where "Attack" is; one that could remove a row could take an
option away without the player ever knowing it was offered. The line the whole API is drawn on is
that a plugin draws and reads while the client owns input, and the menu is the sharpest place that
line matters. This is why RuneLite's *Collapse ground item menu* has no equivalent here.

Three things about it are easy to get wrong:

**The array is upside down.** Index 0 is `Cancel` at the bottom of the menu and the HIGHEST index
is the top row - the one a left click performs, which `ctx.getLeftClickIndex()` will tell you. So
"deprioritise" moves a row *down* toward index 1, which is the opposite of what the indices look
like.

**Colours are cleared every frame.** They are stored by index, and an index means nothing once the
list behind it has been rebuilt - so the same rebuild that writes `Cancel` into index 0 wipes every
override. Set them again from each `MenuBuilt`, which is also why a handler for it should do as
little as possible: it fires on every frame the cursor is over anything, menu open or not.

**Hovering still wins.** A row under the cursor is drawn in the hover colour whatever override it
carries. The hover is the only thing on screen that says which row a click is about to take, and a
coloured row that stopped answering the cursor would have traded feedback for decoration.

`swapMenuEntries` carries a row's action, its parameters **and** its colour, so a row you recolour
and then move keeps its colour rather than leaving it on whatever takes its place.

Moving several rows to the bottom is not a loop over them: each move shifts everything below it, so
the indices you read before the first move are stale by the second, and the row moved **last** ends
up lowest. `GroundItemsPlugin.deprioritiseOrder` is the worked version of that arithmetic if you
need it.

## Telling the player something

```java
this.ctx.notify("Your prayer is low.");              // chat, and the desktop if unfocused
this.ctx.notify("Death Plateau", "Your prayer is low.");
this.ctx.playSound(id);                              // one of the game's own sound effects
this.ctx.hasSound(id);                               // whether this cache has that one
```

`notify` always puts a line in the chatbox, and additionally shows a desktop notification **only
when the game window is not focused**. Popping a tray balloon at someone who is already looking at
the screen is how a useful feature becomes an irritating one, and it is also why desktop
notifications default on: the only time one appears is a time it is worth appearing. Players can
turn that half off in the F9 panel.

**Both are rate limited, silently.** One notification per 1.5 seconds and one sound per 0.25
seconds, shared across every plugin - there is a single `PluginContext`, so there is nothing to
attribute a call to. A plugin that calls these every tick gets the limit and no error: throwing
out of a game handler for something that is only enthusiasm would be worse than dropping it.

**Sound ids are cache-specific and there is no sensible default.** Nothing in the client hardcodes
one - every sound the game plays is an id the server sent - so which ids exist depends on the cache
this server ships. `hasSound` is there so a plugin can check rather than guess, and the Idle
Idle notifier's page has a Test row for finding one by ear. An id with no sound behind it is dropped and
logged: the client's audio loop reports a playback failure **to the server**, so an unchecked id
would be a plugin causing a packet to be sent, which is the one thing this API does not do.

## The cursor

```java
int x = this.ctx.getMouseX();        // viewport coordinates, or -1 when off the game view
int y = this.ctx.getMouseY();
int tx = this.ctx.getHoverTileX();   // the scene tile under it, or -1
int tz = this.ctx.getHoverTileZ();
int worldX = this.ctx.sceneToWorldX(tx);   // for anything that must outlive the loaded area
```

**The hovered tile is one frame behind, and costs nothing until you read it.** The scene answers
"what is at this screen point" while it draws, so the question has to be asked before a frame and
read after it - twenty milliseconds at fifty frames a second. Answering it is a hit test per tile,
which the client only ever paid on a click, so **reading it is what asks for the next answer**.
There is nothing to subscribe to: read it every frame you want it, stop reading and the cost goes
away within about a fifth of a second.

**Save world coordinates, not scene ones.** Scene coordinates are relative to whichever chunk of
the map is loaded, so the same tile is a different pair of numbers after you walk far enough for
the client to reload around you. A marker saved in scene coordinates comes back pointing somewhere
else.

### Why the tile is deferred rather than asked for directly

The scene has exactly **one** "what is at this screen point" slot, and the client already uses it
for walk-here: whatever lands in it is read a frame later by the walk code. A plugin borrowing it
naively would walk the player to wherever the cursor happened to be. So the slot is shared with a
flag saying whose answer is coming - a plugin's request is only armed when nothing else has armed
one, the answer is taken before the walk code can see it, and the click path disowns the flag the
moment it arms its own pick. Without that last part, clicking the ground while a plugin was
hovering would have its walk swallowed.

None of that is a plugin's problem, and none of it is reachable from one. It is written down
because it is the reason this reads as a value rather than as a method you call with a point.

## Who else is in the scene

`ctx.getNpcs()` and `ctx.getPlayers()` hand back `Actor`s, nearest first. An Actor is a name, a
combat level, an npc id, a position, a size, and whether it is you:

```java
for (Actor npc : ctx.getNpcs()) {
    if (!npc.name.equalsIgnoreCase("Goblin")) {
        continue;
    }
    if (ctx.project(npc.centreX(), npc.centreZ(), 230)) {
        g.textCentred(ctx.getProjectedX(), ctx.getProjectedY(), npc.name, 0x00FF00);
    }
}
```

**The name is the one the player reads.** An npc can be a *multinpc*: one id whose name, combat
level and right-click words live on a child type chosen by a varp, which is how a quest npc has
something new to say as the quest moves. `getNpcs` resolves that child, exactly as the client does
for its own right-click menu, so `npc.name` is what the menu says and not the shell's placeholder -
the four letters `null`, which is a real string in the config rather than a missing value. An npc
whose type has not arrived yet still reads `?`, and one that genuinely has no name still reads
`null`, so check for both before you draw a name you did not choose.

**Two positions, and the difference matters.** `sceneX`/`sceneZ` are fine coordinates, 128 to a
tile, and are where the actor is *mid-step* - `ctx.project` takes these, and a name tag drawn from
them follows a walking npc smoothly. `sceneTileX`/`sceneTileZ` are the tile it stands on, for
`ctx.projectTile`; a label drawn from those snaps tile to tile, which is right for an outline and
wrong for a tag.

**Use `centreX()`/`centreZ()` for anything bigger than one tile.** A large npc is anchored at its
south-west tile, so drawing at `sceneX` puts the label on that corner rather than over the thing.
That is the bug every first boss overlay has.

**It is a snapshot, not a handle.** Everything is copied on the game thread, and an Actor holds no
reference to the entity behind it - so there is nothing on it to click, follow or attack. That is
the same line everything else here is drawn on: a plugin draws and reads, the client owns input
and the socket. It is also a correctness matter rather than only a design one: the client's npc
config is a 20-entry round-robin cache that recycles once more than 20 npc types are on screen, so
a plugin holding a live reference would eventually be reading a different npc than the one it
asked about.

`ctx.getPlayers()` includes you, with `self` set, because the client keeps the local player apart
from the others and a plugin drawing a marker under its own feet would otherwise have to rebuild
half an Actor by hand. Filter on the flag when you want everyone else.

Both allocate and walk the scene, so call them once a frame and walk the result. Sort a list you
filtered back into order with `Actor.compareByDistance`.

## Moving overlays

**Hold Alt and drag any overlay anywhere in the viewport.** The one under the cursor is outlined
so you can see what you are about to pick up, it turns white while you hold it, and it stays
where you drop it. Drop one within a few pixels of where it started and it snaps exactly back.

The move button beside Reload in the plugin panel puts every overlay back where its plugin draws
it, which is also the way back for one dragged somewhere unreachable.

**No plugin had to change for this, and none can opt out.** An overlay works out where it wants
to be and `OverlayGraphics` adds the player's offset on the way to the screen, so the overlay
never learns it moved - which is why the plugins already published are draggable without being
rebuilt, and why a plugin cannot put itself somewhere the player did not. The client owns it, the
way it owns the rest of input.

What this means if you are writing one:

- **Do not add x and y settings.** Position is the player's, through Alt-drag. Keep settings for
  things that are actually yours - what to show, how big, which colour. Boosts had an x and a y
  for the few hours before this existed and lost them: two ways to position one overlay means
  its real position is a sum of both, which nobody can read off either number.
- **Draw where you mean to.** Everything you draw is what you occupy, and what you occupy is what
  a player can grab. An overlay that draws a stray pixel in the far corner has a grab area the
  size of the viewport.
- **Scene-layer overlays do not move.** They are drawn over a tile in the world, so an offset on
  one is a label pointing at the wrong thing. `layer()` decides, and `LAYER_SCENE` opts out by
  being what it is.
- Positions are saved in `plugins.dat` under `overlay.<plugin key>#<n>.at`, where n is the
  overlay's index within your plugin. Reorder your `addOverlay` calls and the ones after the
  change go back to where you draw them.

Alt is also what Ground items reveals hidden piles with, and the two do not collide: that is a
key held with no button, and its own controls are on the right button, while dragging needs a
left press on something a screen overlay drew.

## Drawing on items

Item identification, Item charges and Inventory tags draw on the items in the bag, the bank and the
worn tab - RuneLite's `WidgetItemOverlay`. An `ItemOverlay` is handed each item as the client draws
it, from inside the client's own item loop, with an `ItemSlot`: the grid, the real slot, the obj, how
many, and where its 32x32 square is.

```java
this.addItemOverlay(new ItemOverlay() {
    public int shownOn() { return ItemSlot.IN_INVENTORY | ItemSlot.IN_BANK; }
    public void render(OverlayGraphics g, ItemSlot item) {
        if (item.itemId() == 207) {
            g.setFont(OverlayGraphics.FONT_SMALL);
            g.text(item.x() - 1, item.y() + 31, "R", 0xFFFFFF);
        }
    }
});
```

Because the client draws it, a bank tab (where a cell shows some other slot), a scrolled or clipped
grid and an item being dragged are all right without the plugin knowing about them. The sidebar is
cached between frames and the marks are part of its picture, so a plugin whose marks change while
nothing in the game does calls `ctx.requestSidebarRedraw()`; a setting changed on its page repaints
it without being asked. `g.itemOutline(item, colour)` draws a one-pixel line round the item's own
picture and `g.itemFill(item, colour, alpha)` tints it.

A plugin can also put rows of its own on an item's right-click menu: subscribe to `ItemMenuOpening`
and `add(option, target)`, and choosing one posts `ItemMenuOptionClicked`. The rows go below the
item's options, beside Examine, so they are never the left click, and like level 14's player rows
they do nothing in the client - nothing is sent and nothing moves.

## What comes with the client

Eleven plugins ship built in. All of them were features of the client before they were plugins, or
are small enough that a jar of their own would be more ceremony than code:

| Plugin | On by default | What it does |
| --- | --- | --- |
| Anti-drag | yes | How long a click is held before an item drags, with shift and a key to suspend it. |
| Ground items | yes | Names and values over what is on the floor, with rules per item, value tiers you colour, notifications and beams. |
| Left-click swaps | yes | Which option a left click performs, optionally colouring the row it promoted. RuneLite's bank shift-clicks too: with Shift held, a bank item withdraws 1, 5, 10, X, All, All-but-1 or a Placeholder, and an inventory item at the bank deposits 1, 5, 10, X or All - each off until chosen. |
| XP drops | yes | Experience gained, in the top-right corner, with the colour, the motion, grouping, experience per hour and a level-up notification. |
| Barrows | yes | RuneLite's Barrows Brothers: brothers slain and the reward potential, which brother is in the tunnel, each grave named over its mound and sarcophagus, the prayer drain's countdown, the door puzzle's answer outlined and the chest's worth in chat. Took over Barrows doors, whose green on the opening door is a setting here. |
| Boosts | no | Which stats are boosted or drained, by how much, in your colours, with a notice when one wears off. |
| Skills | no | Levels, true levels past 99, combat level, experience to the next level, in the order you choose. |
| Idle notifier | no | Says when you stop gaining experience, optionally in one skill only, once or repeating, and, if you ask it to, when your oxygen underwater is low. |
| Mouse highlight | no | What a left click would do, next to the cursor - its colour, size, outline and box, and it stands aside for a menu. |
| Tile indicators | no | Outlines and optionally fills the cursor's tile, your own, and the one the server has you on, at a thickness you choose. |
| Npc indicators | no | Marks the npcs you name - tiles, name tags, a colour per name, their menu options. Shift-right-click an npc: **Tag** marks just that one until it leaves, **Tag-All** marks every npc with its name. A countdown on the tile a killed npc respawns on, for marked npcs or every npc. |
| Timers | no | Countdown boxes for potions, spells, freezes and cooldowns running on you. |
| Boss timers | no | A countdown box to a boss's return, after you see it die. |
| Screenshot | no | RuneLite's: saves a picture on level ups, quests, caskets and Barrows chests, pets, boss kills, valuable drops, deaths, PvP kills, duels won, collection log entries and a hotkey, into `screenshots/<name>/<folder>/`. |
| Chat commands | yes | RuneLite's: `!lvl`, `!total`, `!qp`, `!kc`, `!cl` and `!cmb` in chat are answered from the sender's hiscores, in your own chatbox. |
| Item identification | no | RuneLite's: a few letters on look-alike items - herbs, seeds, saplings, potions, ores, bars and more, one switch per kind. |
| Item charges | no | RuneLite's: the charges left on teleport jewellery, potions and other charged items, and a notification when one breaks. |
| Inventory tags | no | RuneLite's: shift and right-click an item to tag it into one of six coloured groups, drawn as an outline, an underline or a fill. |
| Attack styles | no | RuneLite's: the style you fight with and the skills it trains, a warning for a skill you chose not to train, and those styles taken off the combat tab if you like. |
| Ammo | no | RuneLite's: the arrows, bolts or thrown weapon you have worn and how many are left, on the info box row. |
| Fight Cave | no | RuneLite's wave overlay: the wave you are on and the next one's monsters with their levels. No prayer helper. |
| Castle Wars | no | Your team, the time left, each side's captures and standard, and a notice when your game starts. |
| Duel Arena | no | The duel's rules set out on the confirm screen, a warning when their stake or a rule changes after you accepted, and your wins and losses. |
| Runecraft | no | RuneLite's: the Abyss's rifts boxed and named by their rune, a switch per rift, the outer ring's ways in, the essence in each pouch and the fills before it wears, and the Dark mage marked while a pouch needs mending. |
| Blast furnace | no | RuneLite's: the ores and bars in the machine, the belt and the bar dispenser coloured for load-ore and take-bars, the Foreman's ten minutes on the info box row, and a notice as bars come out. |
| Hunter | no | RuneLite's: a timer on each trap you set, coloured open, full, empty or shutting, running down to when it falls over. |
| Implings | no | RuneLite's: implings marked by type in a colour each, a notice when one you chose appears, and Puro-Puro's spawn points. |
| Pyramid Plunder | no | RuneLite's: the time left in a run on the info box row, and outlines on the urns, chest, sarcophagus, doors and spear trap still worth your time. |
| Kingdom of Miscellania | no | RuneLite's: your kingdom's approval and coffer on the info box row while you are in Miscellania, and a chat line at login when either is below a threshold. |
| Warriors' Guild | no | Your warrior guild tokens and the time until the next ten crumble away in the cyclops rooms, with the cyclopes and animated armour outlined. |
| Key Remapping | no | RuneLite's: chat is locked until you press Enter ("Press Enter to Chat..."), and meanwhile W A S D turn the camera, and another key can stand in for Escape or for space in a conversation. No key switches the side tabs: RuneLite's F-key section is left out. Another text box - a bank search, an amount, a name - always gets its keys. |
| Combat Level | no | RuneLite's: your combat level with its decimal on the combat tab and the Character Summary, the Attack/Strength, Defence, Ranged and Magic levels the next one needs when you mouse over it (no Hitpoints or Prayer row), and the levels you can attack under the Wilderness level. |
| Friend Notes | no | RuneLite's: Add Note or Edit Note on a name in the friends or ignore list, typed into the game's own input box (80 characters), an icon beside a name that has one, and the note on hover. Kept per account. |
| Notes | no | RuneLite's: a side panel that is one box of free text, wrapped at words, with undo and redo, kept across restarts. |
| Chat history | no | RuneLite's: your chat back after a logout or a world hop, Tab through the people you have messaged, Copy to clipboard on a chat line and Clear history on the buttons under the chatbox. |
| Chat filter | no | RuneLite's: words, regexes and names censored with asterisks, replaced or hidden, repeated lines collapsed with a count, and a player repeating themselves cut off. |
| Chat colour | no | RuneLite's: a colour of your own for public, private, clan, trade, duel, game and examine lines, and for the names on them. |
| Animation Smoothing | no | RuneLite's: players, npcs, animated scenery and interface models such as the chat heads move between the frames of an animation instead of jumping from one to the next, each with a switch of its own. |
| Ground markers | no | RuneLite's: shift-right-click a tile to mark it, with a label and a colour of its own, a fill, and a dot on the minimap; the list copies and pastes to share. |
| Object markers | no | RuneLite's: shift-right-click an object to outline its shape (or its tiles), in a colour of its own, wherever you see it again. |
| Player indicators | no | RuneLite's: you, your friends, your clan chat and everyone else in their own colours - names, tiles, minimap dots and menu rows. |
| Entity hider | no | RuneLite's: other players (friends and clan chat separately), yourself, npcs by name, pets and projectiles off your screen, and not clickable while hidden. |
| God Wars | no | The altar's ten-minute cooldown on the info box row, /40 after each count on the dungeon's own killcount panel, and which gods' followers leave you alone in what you are wearing. |
| Random events | no | RuneLite's: a notification when a random event is for you or takes you away, and other players' random events moved to the bottom of the menu. |
| Player-owned house | no | RuneLite's, in words rather than icons: where each portal goes, the exit, the altar with what it pays, the glory and lectern, and which burners, torches and fireplaces are lit. |
| World map | no | RuneLite's: quest starts, Agility shortcuts (green or red by your level), teleport destinations, fairy rings by code, farming patches, rare trees and mining sites on the world map, a switch per layer and a tooltip on every point. |
| Regeneration Meter | no | RuneLite's: an arc round the hitpoints and special attack orbs, in RuneLite's colours and stroke, filling towards the next point and the next tenth, timed from the changes you have seen rather than guessed, with Rapid Heal and Rapid Restore counted. With the orbs off in F9 it is a row of info boxes instead. |
| Status bars | no | RuneLite's: hitpoints and prayer as bars down either side of the inventory - or run energy, special attack or nothing on either side - with the number and the icon at the top, green while poisoned, and a lighter section for what the food or potion you point at would restore. |
| Opponent information | no | RuneLite's: the name of what you are fighting and its health bar with its hitpoints (12/31), as a percentage or both, in the top-left corner, and whom it is fighting under the bar. A player you fight shows their hitpoints too. |
| Bank | no | RuneLite's: search the bank by value (`>1m`, `<100k`, `=5`, `100k-1m`, after `qty`, `ge` or `ha`), Deposit inventory, Deposit worn items and the placeholder padlock kept off left-click (three switches, all off), and Ctrl+F to open the search. |
| Bank tags | yes | RuneLite's: tag bank items (`Edit-tags`, `tag:food` in the search) and file them into tag tabs down the bank's left side - click one to see its items, drag items onto it, lay it out freely, export and import RuneLite's tab strings. A view, never a move: withdrawing from a tag tab withdraws the real item. Old School bank only. |
| Chat timestamps | no | RuneLite's: a time in front of every chat line, `[HH:mm]` or any format you write, in your own computer's time zone, in the line's colour or one you pick. |
| Report button | no | RuneLite's: the Report button shows how long you have been logged in, the time (local, UTC or the server's), the date, game ticks or how long you have been idle. |
| Friend list | no | RuneLite's: `Friends - W1 (12/200)` and `Ignores - W1 (3/100)` on the lists' titles, against this server's limits; a friend's world on their login message; and Hide notifications on a friend. |
| Examine | no | RuneLite's: an item's store value and high alchemy value after its examine text, for the whole stack with the price of one beside it. |
| Logout timer | no | A warning, and a countdown box, before the server logs you out for being idle (ten minutes without a click, a mouse move, the camera or an action). |
| Inventory grid | no | RuneLite's: while an item is dragged round the inventory (or the inventory beside the bank), a faint square on every slot, the one it would land in in green, and a see-through preview of the swap. |
| Interact highlight | no | RuneLite's: a ring round the npc, player, object or floor item under the cursor, and round what you are interacting with - red when attacking, with RuneLite's flash on the click. Colours, width and feather are settings. |
| Metronome | no | RuneLite's: a tick on every game tick, or every few, with an optional alternating tock, at a volume of its own whether or not sound effects are on. |
| Screen markers | yes | RuneLite's: draw boxes anywhere on the game screen - round a prayer, an inventory slot, the minimap - from its own panel on the rail, and name, colour, fill, label, hide or redraw them. Nothing is drawn until you make one. |
| NPC Aggression Timer | no | RuneLite's: how long until npcs stop being aggressive, on the info box row, and optional lines round the area. It follows this server's own rule: ten minutes inside a 21x21 box, which resets when you walk out of both of the two boxes it remembers. Shown for npcs you name, for your slayer task or always, and never in the Wilderness, where npcs here never lose interest. |
| Special Attack Counter | no | RuneLite's: how many times your dragon warhammer special has hit the npc you are fighting, the damage from the Bandos godsword, bone dagger and Dorgeshuun crossbow specials, the defence the warhammer has drained, a threshold per weapon, and the number rising off you. |
| Smelting | no | RuneLite's: a box with the bars smelted and cannonballs made this session, smithing actions an hour, and whether you are smelting. |
| Quest List | no | RuneLite's: a filter on the quest tab (not started, in progress, completed, not completed or all), a search that narrows the list as you type, and the list closed up round what is left. Also an order that puts the quests you are on first. |
| Mage Training Arena | no | RuneLite's, on this game's own arena: each cupboard's item and its value now in the Alchemists' Playground, the best one outlined there and in the pack, and the time until the values swap; the casts that get the Telekinetic Theatre's statue to its exit, where to stand for each and the exit itself; the bonus shape in the Enchantment Chamber; and how much fruit your bones will make in the Creature Graveyard. |
| Shooting Stars | no | Where the shooting star is, its size and the Mining level it needs, how far through its layer it is, and the quickest ways there from every landing site - on the info box row, a page of its own and the world map, with Dusuri's estimate of the next landing when none is down and an optional notice when one you can mine lands. |
| Skill Calculator | yes | RuneLite's: a side panel that says how many of each action it takes to reach a level - pick a skill, set the current and target level or experience (the current filled from yours), tick an outfit or an altar, and every action shows its level, its experience and how many to go. The actions and their numbers are this game's own, generated from the content. |
| Herbiboar | no | RuneLite's: the starting rocks, the prints you have found, the next thing to search and the tunnel at the end, in a colour each, with dots on the minimap. |
| Drift Net | no | RuneLite's: each net in yellow, green or red for not set, catching or full with its count out of ten, the shoals nobody has chased, and Annette while you have no nets on you. |
| Sulliuscep run | no | The Hub's: the sulliuscep that is up, the vines on the way, and the mud pit with a warning while it is empty. |
| Volcanic Mine | no | The Hub's: a notice before the vents shift, before the eruption, when the platform under you is about to go, and when a boulder stage is complete. |
| Seaweed Spore Notifier | no | The Hub's: a notice when seaweed spores appear on the sea bed off Fossil Island. |
| Underwater Agility | no | The Hub's: bubbles, holes, currents, obstacles, puffer fish and the open chest or clam marked on the sea bed, lines to them, your oxygen by your feet, the chest's timer and a panel - every one off until chosen. |

The first five were client features and are on because turning them off would change what
existing players see. The other six are additions and start off: an addition that turns itself
on rewrites everyone's screen on their next launch.

### What is not here, and why

Two things RuneLite has that this deliberately does not:

- **Animation-based idling.** RuneLite's idle notifier catches the moment a woodcutting swing
  stops; this one waits for the experience that would have followed. Animation state is not
  something `PluginContext` exposes, and a notifier that guessed at it would fire at the wrong
  moments. Waiting for the xp is later, but it is never wrong.
- **Virtual levels and combat level on the stats tab.** RuneLite writes over the tab itself. That
  needs drawing into the game's own interfaces, which `PluginContext` does not offer and should
  not offer lightly. The Skills page shows the same numbers without reaching into the interface.

Health, prayer, run energy and special attack used to be on this list. They are on the screen now:
as the client's own status orbs beside the minimap (F9, "Status orbs on the minimap"), display
only, with no menu options, so a click on one neither walks nor toggles anything; as the Status
bars plugin beside the inventory; and, for a player you are fighting, in Opponent information.

**Boosts leaves Hitpoints and Prayer out.** They are skills as far as the client is concerned,
and the panel once listed a damaged Hitpoints like any other drained stat. The test for it is
driven through damage rather than asked of the exclusion directly, because the claim is that the
exclusion is in the right place.

## Where things are saved

| What | Where |
| --- | --- |
| Plugin jars | `~/.deathplateau/plugins` |
| The Screenshot plugin's pictures | `~/.deathplateau/screenshots/<display name>/<folder>/`, beside the camera button's |
| Where overlays have been dragged to | `plugins.dat`, as `overlay.<key>#<n>.at` |
| What the hub installed, and at which version | `installed.txt`, in the plugins folder |
| Which plugins are on, and their settings | `plugins.dat` in the client's cache folder, beside `qol_settings.dat` |

Jars live in the home folder because a player has to put them there by hand and has to be able to
find it. Settings live with the client's other settings.

## Testing

```sh
python3 tools/clienttests/run_plugintest.py        # the system
python3 tools/clienttests/run_hubtest.py           # the hub, against a real HTTP server
python3 tools/clienttests/run_mousetest.py         # the cursor, Mouse highlight, Tile indicators
python3 tools/clienttests/run_notifytest.py        # notifications, sound and Idle notifier
python3 tools/clienttests/run_fossilislandtest.py  # the Fossil Island plugins
python3 tools/clienttests/run_dragtest.py          # Alt-drag
python3 tools/clienttests/run_skilltest.py         # Boosts and Skills
python3 tools/clienttests/run_groundtest.py        # Ground items
python3 tools/clienttests/run_sidebarpreview.py    # the sidebar, rendered to build/preview/*.png
```

Each has a mutation suite beside it - `mutate_apilevel.py`, `mutate_dragtest.py`,
`mutate_mousetest.py`, `mutate_notifytest.py`, `mutate_skilltest.py`, `mutate_groundtest.py` - which breaks the code one plausible way at a time and fails unless every
break is caught **by a named check**. A test that only goes red because something threw is not
measuring the thing it claims to. Run one before trusting a test you have just written: the first
run of each of these found holes in its own tests.

The first covers event delivery and consumption, a handler that throws, settings surviving a
restart, and loading plugins out of real jars (manifest and scanned, including a corrupt one).
The hub test serves a real index and real jars over localhost and drives the real downloader
through them, mostly to check the refusals: an id that would climb out of the plugins folder, a
url that is not http, a jar that does not match its checksum, a download that is not a jar.

`run_skilltest` drives the two skill plugins through the real manager and checks what a player
would see - the text the overlays actually draw, the rows the sidebar page actually offers. The
part worth the most is the experience curve: the Skills page continues the client's experience
table past where it ends, and the test points that continuation at all 99 levels the client does
table, because a formula right at 2 and 99 and wrong at 73 is exactly the bug worth catching.

`run_dragtest` drags a test plugin around with Pix2D bound to an int[] it reads back, so "the
overlay moved" is a pixel in a new place rather than a field with a new number in it. That
distinction is the point: the whole mechanism is a translation applied on the way to the screen,
and an offset that changed without the pixels following would be exactly the bug.

`run_sidebarpreview` builds the real sidebar over a real plugin jar and paints it into png files
you can look at, failing if a page comes out blank or if the window does not paint the sidebar at
all.
