package jagex2.client.plugin;

/**
 * What this client's plugin API can do, as a number a plugin can be checked against.
 *
 * WHY THIS EXISTS. A plugin is compiled against the client, and a jar built against a newer
 * client than the one running it does not fail politely: the first call into a method that is
 * not there throws {@link NoSuchMethodError}, mid-frame, and the manager's answer to a plugin
 * that keeps throwing is to turn the whole plugin off. The player sees a plugin that installed
 * cleanly and then quietly stopped working, with nothing anywhere saying why. That happened
 * here once already, with a jar that called addPanel against a client that had no addPanel.
 *
 * So the API gets a level, a plugin says which level it needs, and a mismatch is caught in one
 * place with one sentence: "built for a newer client". The number only ever goes up, and only
 * when something is ADDED - a level is a promise that everything up to it is present, which is
 * why nothing in it may ever be removed or have its meaning changed. Take something away and
 * every plugin's declared level becomes a lie.
 *
 * <h3>The levels</h3>
 * <dl>
 * <dt>0</dt><dd>Does not say. Every plugin built before levels existed is in this bucket, so it
 *     means "run it and hope" - which is what the client did for all of them anyway. Never
 *     refused; the {@link LinkageError} path in PluginManager is the only net under it.</dd>
 * <dt>1</dt><dd>Overlays, config items, config lists with a value and a progress bar, sidebar
 *     panels ({@code addPanel}), and the context as it was then: skills, position, the menu
 *     with swapping and left-click, chat messages out, ground item piles, modifier keys, drag
 *     delay, tile and world projection.</dd>
 * <dt>2</dt><dd>{@code ctx.notify}, {@code ctx.playSound} and {@code ctx.hasSound}.
 *     <p>
 *     Note what is NOT here. Alt-drag arrived in the same stretch and did not move the level,
 *     because a plugin calls nothing for it: overlays became movable underneath them. A level
 *     only goes up when there is something new to CALL - a level is a promise to a compiler,
 *     not a changelog.</dd>
 * <dt>3</dt><dd>The cursor: {@code ctx.getMouseX}, {@code ctx.getMouseY},
 *     {@code ctx.getHoverTileX}, {@code ctx.getHoverTileZ}, and {@code ctx.sceneToWorldX} /
 *     {@code sceneToWorldZ} for keeping a tile across a region change.</dd>
 * <dt>4</dt><dd>Who else is in the scene: {@code ctx.getNpcs} and {@code ctx.getPlayers},
 *     returning {@link Actor} snapshots - name, combat level, npc id, fine and tile position,
 *     size, and whether it is you - sorted nearest first.
 *     <p>
 *     Reads only. An Actor is a copy taken on the game thread and carries no handle on the
 *     entity, so there is nothing on it to click, attack or follow: the client still owns input
 *     and the socket. That is also why it is a snapshot rather than a live object - the client's
 *     own npc config is a 20-entry round-robin cache that recycles under you, which Actor's
 *     comment covers.</dd>
 * <dt>5</dt><dd>Two richer editors for a String setting: {@code @ConfigItem(colour = true)} for a
 *     swatch and a picker, and {@code @ConfigItem(choices = {...})} for a drop-down. Plus
 *     {@code PluginConfig.parseColour} and {@code PluginConfig.toHex}, which are the one place a
 *     hex setting becomes a colour.
 *     <p>
 *     Both are annotation elements with defaults, so a plugin built for an older client still
 *     compiles and still runs here - but a plugin that SETS one needs a client that reads it, and
 *     on an older client the setting would silently fall back to a plain text box. That is the
 *     kind of quiet wrong-looking UI a level exists to prevent, so it moves.</dd>
 * <dt>6</dt><dd>Restyling the right-click menu: {@code ctx.setMenuColour} to draw one row in
 *     another colour, {@code ctx.deprioritiseMenuEntry} to move one to the bottom, and
 *     {@code ctx.isGroundItemTake} to ask whether a row is a Take without knowing the action id.
 * <dt>7</dt><dd>{@code ctx.isMenuOpen}, for an overlay near the cursor that should stand aside
 *     while a menu is open, and {@code OverlayGraphics.fontFor} with {@code FONT_CHOICES} - one
 *     list of the three sizes and one parse of it, rather than a copy in each plugin.</dd>
 * <dt>8</dt><dd>{@code ctx.getTrueTileX} / {@code getTrueTileZ}: the tile the SERVER has the
 *     player on, which during a walk is ahead of the one they appear to stand on.</dd>
 * <dt>9</dt><dd>{@code ctx.findLocs}: where the scenery is. The client keeps no list of locs -
 *     it keeps a 104x104 grid of squares with four slots each - so this walks the grid for a
 *     set of ids and answers with {@code SceneLoc}s: an id, a place, a layer and the size the
 *     thing covers, already turned by its rotation. One entry per loc rather than per tile.
 *     <p>
 *     A READ, AND ONLY A READ. There is no handle on the scene entry behind it and no way to
 *     put a loc anywhere, change one, or click one. The scene stays the client's.</dd>
 *     <p>
 *     STILL NO TEXT AND NO ACTION. A row's words and what it does are not writable, and that is
 *     the point rather than an omission: a plugin that could relabel a row could put "Bank"
 *     where "Attack" is. A colour and a position can only change how the menu looks and what
 *     order it offers things in - the client still decides what each row does, and nothing here
 *     adds or removes a row.</dd>
 * <dt>10</dt><dd>What the server has told the client, rather than what is on the screen:
 *     {@code ctx.getVarp} and {@code ctx.getVarbit} (with {@code getVarpCount},
 *     {@code getVarbitCount} and {@code hasVarbit}), and the inventory -
 *     {@code ctx.getInventorySize}, {@code getInventoryObjId}, {@code getInventoryObjCount},
 *     {@code countObj}, {@code hasObj} and {@code ctx.getObjName}.
 *     <p>
 *     This is the level farm timers and a slayer tracker need: a patch's stage and a task's
 *     monster live in varps, and nothing before this could read one.
 *     <p>
 *     NOT the loot tracker, which was written next and turned out to need none of it - it infers
 *     a kill from the npcs and the floor, both of which level 4 already had. Said here because
 *     this entry claimed it did, and a level's list of what it is FOR is the thing a later reader
 *     trusts when deciding what to reach for.
 *     <p>
 *     READS, AS EVERYTHING HERE IS. There is no setVarp and no way to move, drop or use an item.
 *     A varp is the server's copy of the truth and writing the client's would only make the two
 *     disagree until the next update - which is exactly how a plugin would make a quest look
 *     finished. The client still owns input and the socket.
 *     <p>
 *     KNOWING WHICH NUMBER MEANS WHAT IS STILL THE PLUGIN'S PROBLEM, and some of them cannot be
 *     read at all: a varp the content has not marked {@code transmit=yes} never reaches the
 *     client, and reads 0 here however correct the id is.</dd>
 * <dt>11</dt><dd>What a loc looks like RIGHT NOW: {@code ctx.resolveLoc} turns a multiloc into
 *     the form its varbit currently selects, and {@code ctx.getLocName},
 *     {@code ctx.getLocDesc} and {@code ctx.getLocOp} read that form's name, examine text and
 *     right-click options. {@code ctx.getLocVarbit} / {@code getLocVarp} say which varbit drives
 *     one, and {@code ctx.getLocCount} bounds the lot.
 *     <p>
 *     The multiloc table is the only place in this client that says what a state MEANS. A
 *     farming patch's state byte is 23, and nothing but the table knows 23 is a fully grown
 *     cabbage that can be harvested - the crop names, the stages and the Harvest option are all
 *     cache data and exist nowhere else. Without this a plugin would carry a copy of the
 *     server's crop tables and watch it rot.
 *     <p>
 *     getLocVarbit is there so a plugin can FIND its locs rather than be told their ids: a loc
 *     id is assigned by whoever packed the content and moves when it is renumbered, while the
 *     varbit behind a farming patch is original cache data and does not.
 *     <p>
 *     VALUES, NOT A HANDLE, as everywhere else here - LocType.get hands out references into a
 *     20-entry round-robin cache - and a read, as everywhere else: nothing added here changes a
 *     loc, places one, or clicks one.</dd>
 * <dt>12</dt><dd>The dialogue on screen: {@code ctx.getDialogueOptions} gives the lines of a
 *     "Select an Option" box in the order they are drawn, {@code ctx.getDialogueOptionBounds}
 *     says where one of them sits, and {@link Overlay#LAYER_CHAT} is a fourth place to draw -
 *     the chatbox, over whatever interface is open there. {@code ctx.requestChatRedraw} is its
 *     {@code requestSidebarRedraw}: that raster is kept between frames too.
 *     <p>
 *     The option ids are not guessed. The client already finds a line for its own number-key
 *     hotkey - the open interface's id plus one plus the line's place - and this asks the same
 *     method, so a plugin marking an option and the hotkey pressing one cannot disagree about
 *     which line is which.
 *     <p>
 *     READS AND A RECTANGLE. Nothing here clicks an option or answers a conversation; what a
 *     plugin can do with it is draw.</dd>
 * <dt>13</dt><dd>What the player just clicked, and whether a conversation is open.
 *     {@code MenuOptionClicked.target} says which npc, loc, obj or player a row acts on, which
 *     op slot the word came from, and the tile it stands on; {@code ctx.isDialogueOpen} says
 *     whether the chatbox is given over to a conversation.
 *     <p>
 *     THE CLIENT RESOLVES IT, ONCE. paramA is an index into npcs[] for one action id and a
 *     packed loc id for another, and which it is depends on a list of action numbers that
 *     belongs to the menu. A plugin reading the parameters itself had to carry a copy of that
 *     list and would go quietly stale the day the menu changed, so Client.resolveMenuTarget
 *     answers it for the dev log and for this event out of the same switch.
 *     <p>
 *     WHAT IT IS FOR. A click is the only record of a step that leaves no trace - a talk, a
 *     door - which is how the quest helper can move on to the next step the moment you take
 *     one, rather than when the quest's own progress catches up a leg later.</dd>
 * <dt>14</dt><dd>RuneLite's hiscore panel and loot tracker, which needed four things:
 *     <ul>
 *     <li>{@code Plugin.addPlayerMenuOption}: a word of the plugin's own on other players'
 *         right-click menus - in the world, in the chatbox, in the friends list - and
 *         {@link jagex2.client.plugin.event.PlayerMenuOptionClicked} when it is chosen. The row
 *         does nothing in the client; it cannot send, move or act, only tell the plugin. Which
 *         is why it is allowed where relabelling one of the game's rows is not.</li>
 *     <li>{@link jagex2.client.plugin.event.LootReceived}: what a kill dropped, as the SERVER
 *         says it - who, what level, every item - rather than inferred from the floor.</li>
 *     <li>A page's search box ({@code ConfigList.searchHint/searchText/onSearch}), words,
 *         tooltips and fading on a row's pictures ({@code iconCaptions}, {@code iconTips},
 *         {@code iconFaded}), a right-click word on them ({@code iconAction}) and a row
 *         heading that folds ({@code clickable/onClick/collapsed}).</li>
 *     <li>{@code Plugin.openPanel}, {@code Plugin.readData/writeData} for a file of the
 *         plugin's own, and {@code ctx.getSiteUrl}.</li>
 *     </ul></dd>
 * <dt>15</dt><dd>RuneLite plugins ported in one round:
 *     <ul>
 *     <li>XP tracker: a right-click menu on a page's row, several words long
 *         ({@code ConfigList.menu} / {@code ConfigList.onMenu}, carried as
 *         {@code ConfigList.Row.menu}) - the popup a picture's {@code iconAction} opens, for a
 *         whole row. RuneLite's xp boxes are reset, paused and put on the canvas from one.</li>
 *     <li>Pest Control: {@code Actor.health} / {@code Actor.maxHealth}, an npc's hitpoints as its
 *         health bar last showed them (-1 until a hitsplat says, and always -1 for a player).</li>
 *     <li>Fairy rings: {@code ctx.getComponentText}, {@code ctx.getComponentBounds} and
 *         {@code ctx.clickComponent} for the open main window - what a component says, where it
 *         is, and one press of an ordinary button, sent as the IF_BUTTON a mouse click sends (since
 *         DeathPlateau-Bugs#201 only the fairy ring dial's arrows: any other button is refused);
 *         and {@code ConfigList.searchAsYouType}, a page search that runs on every keystroke.</li>
 *     <li>Item prices: {@code ctx.getHoveredItem} - the item under the cursor in any inventory
 *         grid, from the client's own menu hit test, with the layer it is drawn in;
 *         {@code ctx.getInvCounts} and {@code ctx.getInvShownSlots} (the bank tab on screen);
 *         {@code ctx.getSidebarMouseX/Y}; and {@code Plugin.setTextSuffix}, words after a text
 *         component's own (the bank title's value). After, never instead.</li>
 *     <li>Chat notifications: {@code Plugin.chatLineColour}, a colour for a chat message's text
 *         as it arrives, and {@code ctx.notifyDesktop}, a desktop notification without the chat
 *         line {@code ctx.notify} adds - for a line that is already in the chatbox.</li>
 *     <li>{@link InfoBox} and {@code Plugin.addInfoBox/removeInfoBox/hasInfoBox}: small squares
 *         with a picture, a countdown and a tooltip, drawn by the client as ONE shared row that
 *         moves with Alt-drag, so two plugins' boxes never land on each other.</li>
 *     <li>{@code ctx.getComponentSprite}: the picture an interface component shows, which is how
 *         a box gets a spell's own icon.</li>
 *     <li>{@link jagex2.client.plugin.event.GraphicChanged} and
 *         {@link jagex2.client.plugin.event.AnimationChanged}: a graphic or an animation sent for
 *         YOUR player - the only sign the client gets of a freeze, a Vengeance cast or a
 *         dragonfire shield blast. Nobody else's.</li>
 *     <li>{@link jagex2.client.plugin.event.NpcDespawned}: an npc left the scene, with whether
 *         its last health bar read zero.</li>
 *     <li>{@code ctx.captureFrame}: a picture of the next frame drawn - the whole game in any layout,
 *         overlays and all, optionally inside the window's own title bar and sidebar - handed to the
 *         plugin to encode on a thread of its own. {@code ctx.getScreenshotDirectory} says where the
 *         client keeps screenshots.</li>
 *     <li>{@code ctx.getChatInterfaceId} and {@code ctx.getInterfaceText}: which box is open in the
 *         chatbox, and the words the server put on a component - a level-up box, a quest scroll's
 *         name. Reads; the server still writes the interfaces.</li>
 *     <li>{@link jagex2.client.plugin.event.ChatMessage#id} and {@code ctx.editChatMessage}: a chat
 *         line rewritten after it went in, by its number, as RuneLite answers "!lvl wc". On this
 *         screen only - nothing is sent, and nobody else sees it.</li>
 *     <li>{@code ctx.getPlayerAnimation}: the seq the local player is playing, or -1. What
 *         RuneLite's Woodcutting, Fishing, Mining and Cooking plugins judge "is skilling" by.
 *         A read; nothing here plays one.</li>
 *     </ul></dd>
 * <dt>16</dt><dd>RuneLite plugins ported in one round:
 *     <ul>
 *     <li>Item identification, Item charges and Inventory tags: {@link ItemOverlay} and
 *         {@code Plugin.addItemOverlay/removeItemOverlay} - something drawn on every item in the
 *         bag, the bank or the worn tab, called by the client from inside its own item loop with an
 *         {@link ItemSlot} (grid, real slot, obj, count, where it is drawn), so a bank tab, a
 *         scrolled grid and a dragged item are all right without the plugin knowing about them.
 *         {@code OverlayGraphics.itemOutline} and {@code itemFill} draw round or over the item's
 *         own picture. RuneLite's WidgetItemOverlay.</li>
 *     <li>Inventory tags: {@link jagex2.client.plugin.event.ItemMenuOpening}, rows of a plugin's
 *         own on an item's right-click menu, and
 *         {@link jagex2.client.plugin.event.ItemMenuOptionClicked} when one is chosen - the item
 *         twin of level 14's player rows, and like them a row that does nothing in the client.</li>
 *     <li>Attack Styles: {@code ctx.getTabInterfaceId}, which interface a side tab shows - tab 0
 *         is the combat tab the server picks for the weapon - and
 *         {@code Plugin.setHiddenComponents}, components the client neither draws nor lets the
 *         player click while the plugin runs (RuneLite's "Remove warned styles"). Hiding is not
 *         pressing: nothing is sent, and they come back when the plugin stops.</li>
 *     </ul></dd>
 * <dt>17</dt><dd>{@code ctx.isVarpSent}: whether the server has sent a varp since login, so a
 *     plugin can tell a real 0 from a varp this server does not send. Ammo and Item charges read the
 *     blowpipe's darts and three items' charges from their varps when they are sent, and count
 *     from chat when they are not.</dd>
 * <dt>18</dt><dd>Quality of life:
 *     <ul>
 *     <li>Key Remapping: {@code Plugin.remapKey}, a key answered as another on the input thread
 *         (W as the up arrow, 1 as F1; 0 swallows it), and {@code Plugin.chatInputText}, what the
 *         chat line shows after your name ("Press Enter to Chat..."). {@code ctx.isChatInputFocused}
 *         (typed keys go onto the chat line), {@code ctx.isTextInputOpen} (another text box has
 *         them), {@code ctx.getChatInput} / {@code clearChatInput}, and {@code ctx.openTab} /
 *         {@code getSelectedTab} (a side tab shown as clicking its icon does; nothing sent).</li>
 *     <li>Combat Level: {@code ctx.getCombatLevel} (yours, as the server sent it),
 *         {@code ctx.getSidebarComponentBounds} (a component of the open side tab, in sidebar
 *         coordinates), and {@code ctx.getOverlayInterfaceId} / {@code getOverlayComponentBounds}
 *         (the interface laid over the game view, such as the Wilderness level, and where its
 *         pieces are drawn in every display mode).</li>
 *     <li>Friend Notes: {@link jagex2.client.plugin.event.FriendMenuOpening}, rows of a plugin's own
 *         on a name in the friends or ignore list (chosen, they arrive as
 *         {@link jagex2.client.plugin.event.PlayerMenuOptionClicked}); {@code ctx.getSocialListRows},
 *         the names those lists show right now and where ({@link SocialListRow}, sidebar
 *         coordinates, after the scroll); {@code ctx.getFriendNames}, the whole friends list or null
 *         while it loads; and {@code Plugin.openTextInput}, a line typed into the game's own input
 *         box over the chat (the "Enter name" one), handed back on Enter.</li>
 *     <li>Notes: {@code ConfigList.textArea}, {@code textAreaText} and {@code onTextArea} - a page
 *         that is one box of free text, as RuneLite's Notes panel is.</li>
 *     <li>Chat history, Chat filter and Chat colour: {@code Plugin.filterChatMessage} (what a
 *         chat message says in the chatbox, or null to leave it out - asked as it arrives, while
 *         ChatMessage still reports what really arrived), {@code Plugin.filterOverheadText} (the
 *         same for the words over a player's head), and {@code Plugin.chatPartColour} with
 *         {@code Plugin.CHAT_TEXT}, {@code CHAT_NAME} and {@code CHAT_CHANNEL} (the colour of a
 *         line's words, its name or a clan line's channel, asked as the chatbox is drawn).</li>
 *     <li>{@link jagex2.client.plugin.event.ChatMenuOpening} and
 *         {@link jagex2.client.plugin.event.ChatMenuOptionClicked}: rows of a plugin's own on a
 *         chat line or a button under the chatbox, never the left click and doing nothing in the
 *         client - Copy to clipboard and Clear history.</li>
 *     <li>{@code ctx.restoreChatMessage} (a line put back without an event),
 *         {@code ctx.removeChatMessage}, {@code ctx.clearChatMessages}, {@code ctx.getChatChannel},
 *         {@code ctx.isFriend}, {@code ctx.isClanMember}, and
 *         {@code ctx.getPrivateMessageTarget} / {@code setPrivateMessageTarget} for the private
 *         message being typed. On this screen only: nothing here sends anything.</li>
 *     </ul></dd>
 * <dt>19</dt><dd>Animation Smoothing: {@code ctx.setInterpolatePlayerAnimations},
 *     {@code setInterpolateNpcAnimations}, {@code setInterpolateObjectAnimations} and
 *     {@code setInterpolateWidgetAnimations}, with an {@code is} for each - whether players, npcs,
 *     animated scenery and interface models are posed between the frames of their animations.
 *     Settings the model code reads; a plugin that turns one on turns it off when it stops.</dd>
 * <dt>20</dt><dd>The Markers round - Ground markers, Object markers, Player indicators and Entity
 *     hider:
 *     <ul>
 *     <li>{@code ctx.getMenuTarget}: what a row of the menu is about, as
 *         {@link jagex2.client.plugin.event.MenuOptionClicked.Target} - read in a
 *         {@link jagex2.client.plugin.event.SettingsMenuOpening} handler, where a loc's id and tile
 *         are only in the row's parameters. The settings menu is now also offered over bare ground,
 *         so a plugin can add a row about the tile; if none does, the real menu opens as before.</li>
 *     <li>{@code ctx.getLocHull}: a loc's model outline as last drawn, the convex hull of its
 *         projected vertices.</li>
 *     <li>{@link Overlay#LAYER_MINIMAP} and {@code ctx.projectMinimap}: drawing on the minimap, at
 *         the place the game would put its own dot.</li>
 *     <li>{@link EntityHider} and {@code Plugin.setEntityHider}: players, npcs (your pet and other
 *         people's told apart) and projectiles the client neither draws - in either renderer -
 *         nor lets the mouse find. On this screen only; nothing is sent.</li>
 *     <li>{@code ctx.getRunEnergy} (Item stats round): run energy as the orb shows it, 0 to 100,
 *         for what an energy potion would restore.</li>
 *     <li>{@code ctx.getNpcsFacingYou}, {@code ctx.getMenuNpcId}, {@code ctx.getMenuNpcFacing} and
 *         the {@code FACING_*} constants (Areas round): whom an npc is facing, read from the
 *         face-entity the server already sends with every npc - how Random events tells your
 *         event from someone else's.</li>
 *     <li>{@code ctx.setWorldMapLayer} / {@code ctx.clearWorldMapLayer} with {@link WorldMapPoint}
 *         (Map round): a named layer of points over the world map, each with a tooltip, replaced
 *         whole; prefix the name with your plugin's key.</li>
 *     </ul></dd>
 * <dt>21</dt><dd>The status round - the status orbs, Regeneration Meter, Status bars and Opponent
 *     information:
 *     <ul>
 *     <li>{@code ctx.getStatusOrb} with the {@code ORB_*} constants: where an orb's ball is, in the
 *         minimap panel's coordinates, or null with the orbs off in F9; and
 *         {@code ctx.getSpecialAttackEnergy}, varp 300 as the server keeps it, 0 to 1000.</li>
 *     <li>{@code ctx.getSidebarInvBounds} and {@code ctx.getOwnHitsplats}: an inventory grid's whole
 *         pixel bounds on the side panel showing, and the splats over your own head with the cycle
 *         each appeared on.</li>
 *     <li>An npc or a player named by its FACE_ENTITY number (an npc's index, a player's slot plus
 *         32768), so a plugin can follow one from tick to tick: {@code ctx.getLocalEntity},
 *         {@code ctx.getInteracting}, {@code ctx.getActor} (which, for a player, carries their last
 *         health bar; {@code getPlayers} still does not), {@code ctx.getEntitiesFacingYou} and
 *         {@code ctx.isInCombat}; and {@code OverlayGraphics.covers}, a hover test that still works
 *         after the overlay is dragged.</li>
 *     </ul></dd>
 * <dt>22</dt><dd>Npc indicators' single-npc tag - WHICH npc, where the API so far said what:
 *     <ul>
 *     <li>{@code SettingsMenuOpening.Target.npcIndex}: the npc a settings menu target is about, by
 *         the same FACE_ENTITY number level 21 named actors with, or -1 for a target that is not
 *         an npc. Two npcs of the same name under the cursor are now two targets rather than one,
 *         told apart by it; a plugin wanting one row per name skips the repeats, as the built-in
 *         ones do.</li>
 *     <li>{@code NpcDespawned.npcIndex}: which npc left the list, so a plugin keeping that number
 *         forgets it the moment it is free to be given to another.</li>
 *     <li>{@code ctx.getMenuNpcIndex}: the same number for a row of the ordinary menu, beside
 *         level 20's {@code getMenuNpcId}.</li>
 *     </ul>
 *     Reads, as everything here is: a number names an npc and does nothing to it.</dd>
 * <dt>23</dt><dd>The Bank plugin (RuneLite's), and Shift at the bank for Left-click swaps:
 *     <ul>
 *     <li>{@code Plugin.matchesBankSearch}: an item the bank search's name test leaves out is shown
 *         when a running plugin says so, given the box's text and how many of the obj the whole
 *         bank holds - a value search, {@code >1m}. It can only add items, never hide one.</li>
 *     <li>{@code ctx.isBankOpen} and {@code ctx.openBankSearch}: the bank's search box opened as its
 *         Search button opens it, never over another text box.</li>
 *     <li>{@code ctx.isCtrlHeld}: Ctrl and a letter puts nothing on the key queue, so a Ctrl
 *         shortcut is a {@code remapKey} that asks this.</li>
 *     <li>{@code ctx.forceRightClick}: from a {@code MenuBuilt} handler, a left click opens this
 *         menu instead of doing its top row (RuneLite's {@code MenuShouldLeftClick}). Every row is
 *         still there; only the click that chooses without looking is gone.</li>
 *     </ul></dd>
 * <dt>24</dt><dd>Bank tags - tag tabs down the Old School bank's left side, and a view of its grid.
 *     Level 23 is the bank's quality-of-life round, which this one follows; a plugin that needs only
 *     23 runs here too:
 *     <ul>
 *     <li>{@code Plugin.setBankTagTabs} with {@link BankTagTab}: buttons down the bank's left margin,
 *         drawn by the client in the bank's own tab sprites in fixed and resizable mode, with a
 *         new-tab button above them and arrows when there are more than fit; and
 *         {@link jagex2.client.plugin.event.BankTagEvent}, which says what the player did to them -
 *         a row chosen, an item dropped on a tab, a tab dropped on another, the tabs scrolled.</li>
 *     <li>{@code Plugin.setBankView} with {@link BankView}: the bank grid showing one tag's items,
 *         or a layout of them with gaps and faded missing items, instead of the tab the server sent.
 *         A view moves nothing and sends nothing; every cell withdraws its own real slot. A layout's
 *         drags come back as {@code BankTagEvent.LAYOUT_MOVED}, and a real tab clicked or the search
 *         opened closes the view ({@code VIEW_CLOSED}).</li>
 *     <li>{@code Plugin.bankSearchMatch}: a say in the bank search, item by item - how "tag:food"
 *         works. Unlike 23's {@code matchesBankSearch} it can hide an item as well as show one; a
 *         hide is final, and 23's widening is asked only about what is left.</li>
 *     <li>{@code ItemMenuOpening.cell} and {@code ItemMenuOptionClicked.cell}: the bank grid's cell
 *         a menu is on, since in a layout two cells can show one slot and a faded cell shows none
 *         ({@code slot} -1).</li>
 *     <li>{@code ctx.isOsrsBankOpen} and {@code ctx.getUnnotedObj}: whether the Old School bank is
 *         on screen (23's {@code isBankOpen} with the switch on as well), and the item a note is a
 *         note of.</li>
 *     </ul>
 *     Only while the Old School bank's switch (varp 2567) is on; with it off nothing is drawn and the
 *     bank is the server's.</dd>
 * <dt>25</dt><dd>Batch A - RuneLite's Chat Timestamps, Report Button, Friend List, Examine and Logout
 *     Timer:
 *     <ul>
 *     <li>{@code Plugin.chatTimestamp} and {@code Plugin.chatTimestampColour}: words in front of a
 *         chat message's first line, given when it arrived, drawn by the client in the line's colour
 *         or the plugin's. The client keeps each message's time (and its whole text, so a change of
 *         the stamp's width wraps the chatbox again); {@code ctx.getChatMessageTime} reads it, and
 *         {@code ctx.restoreChatMessage} takes a time, so a line Chat history puts back keeps its own.</li>
 *     <li>{@code Plugin.reportButtonText}: the words on the Report button under the chatbox - a clock,
 *         a session timer. The button still opens the report screen.</li>
 *     <li>{@code Plugin.setComponentText}: other words on a text LABEL - the friends list's title -
 *         and never on a button: the client applies it only to a component with no button type, so
 *         setTextSuffix's promise that a plugin cannot make a button say something else still holds.</li>
 *     <li>{@code ctx.getWorld}, {@code ctx.getFriendCount} / {@code getIgnoreCount} (-1 while loading),
 *         {@code ctx.getFriendListLimit} / {@code getIgnoreListLimit} (the server's 200 or 100, and
 *         100) and {@code ctx.getFriendWorld}.</li>
 *     <li>{@code ctx.getMillisSinceInput}: how long since the client last sent the server anything it
 *         counts as the player being there - the clock the server's idle logout runs on - and
 *         {@code ctx.isAdministrator}, the rank that logout leaves alone.</li>
 *     </ul>
 *     Reads and words on this screen, as everything here is: nothing is sent, and no stamp, label or
 *     clock changes what a message says or what a button does.</dd>
 * <dt>26</dt><dd>Batch B - RuneLite's Virtual Levels, XP Globes, Prayer, Rune Pouch and Inventory
 *     Viewer:
 *     <ul>
 *     <li>{@code Plugin.skillTabValue} with {@code SKILL_TAB_LEVEL}, {@code SKILL_TAB_MAX_LEVEL} and
 *         {@code SKILL_TAB_TOTAL}: a say in three numbers the skills tab shows - a skill's level, the
 *         level it tops out at and the total - RuneLite's skillTab script callbacks. Asked only for
 *         the interface on the skills tab; anything else reading a level reads the real one.</li>
 *     <li>{@code OverlayGraphics.fillCircle}, {@code arc} (Java2D's Arc2D angles, stroked) and
 *         {@code spriteScaled}, and {@code Sprite.trimmed}: an XP globe, and an 11-pixel rune.</li>
 *     <li>{@code ctx.setStatusOrbText} and {@code ctx.setStatusOrbMarker}: words in place of an
 *         orb's number and the flick helper's line across its ball, drawn by the client with the
 *         orbs; {@code ctx.getHoveredStatusOrb} and {@code ctx.getMinimapMouseX/Y} for a tooltip on
 *         one from the minimap layer.</li>
 *     <li>{@code ctx.getHealthBarPoint}: where the client draws an actor's health bar, for a bar
 *         under it.</li>
 *     </ul>
 *     Display only, as everything here: nothing is sent, and the server's levels are untouched.</dd>
 * <dt>27</dt><dd>Inventory grid, Interact highlight, Metronome and Screen markers (a plugin that
 *     needs only 26 runs here too):
 *     <ul>
 *     <li>{@code ctx.getDraggedItem} and {@code ctx.getSidebarInvCellBounds}: the item being dragged
 *         - its grid, slot, obj, count and layer - once the client itself calls it a drag, and where
 *         a side-panel grid's cell is.</li>
 *     <li>{@code ctx.drawOutline}: an npc, player, object or floor item ringed round its silhouette
 *         as the scene draws it (RuneLite's ModelOutlineRenderer), with width and feather.
 *         {@code ctx.getHoveredMenuIndex} is the menu row the cursor is on, or the left click's;
 *         {@code ctx.hasDestination} whether the walk flag is down. A floor item's menu rows now
 *         resolve to {@code MenuOptionClicked.Target.GROUND}, and every npc and player target
 *         carries its {@code index}.</li>
 *     <li>{@code ctx.playSound(id, volume)}: a sound effect at a volume of its own, 0 to 127,
 *         played now and whether or not the game's sound effects are on.</li>
 *     <li>{@link Overlay#LAYER_TOP} (with {@link Overlay#active}): one layer over the whole game in
 *         the window's coordinates, never cached; {@code Plugin.setMouseCapture} with
 *         {@link MouseCapture}, the mouse in those coordinates with the game kept from seeing it;
 *         {@code ctx.requestFrameRedraw}; and {@code OverlayGraphics.sprite} with an alpha.</li>
 * <dt>28</dt><dd>RuneLite's Npc aggression timer, Special attack counter, Smelting and Quest list:
 *     <ul>
 *     <li>{@code ctx.getTeleportCount} and {@code ctx.isLastTeleportJump}: how many times the server
 *         has placed your player rather than walked it, and whether the last placement carried the
 *         telejump bit - the engine keeps its aggression tiles differently for a jump, and a jump of
 *         one tile looks exactly like a step.</li>
 *     <li>{@code ctx.getHitsplats} and {@code ctx.getClientCycle}: the splats over any npc or player
 *         by its FACE_ENTITY number, as level 21's {@code getOwnHitsplats} gives your own - which
 *         splat a special attack made.</li>
 *     <li>{@code ctx.getSidebarChildren}, {@code ctx.getSidebarComponentPlace} and
 *         {@code ctx.getSidebarComponentColour}: a side panel layer's rows, where the interface puts
 *         each, and the colour the server drew one in (a quest's red, yellow or green).</li>
 *     <li>{@code Plugin.moveComponent} and {@code Plugin.setScrollHeight}: a component of the side
 *         panel drawn - and clicked - somewhere else, as the server's if_setposition would put it,
 *         and a scroll layer's height; both put back when the plugin stops. Moving is not pressing:
 *         nothing is sent and every row still does what it did.</li>
 *     <li>{@link jagex2.client.plugin.event.SidebarMenuOpening} and
 *         {@link jagex2.client.plugin.event.SidebarMenuOptionClicked}: rows of a plugin's own at a
 *         point of the side panel - buttons a plugin draws there. Asked for before the tab's own
 *         rows and sorted below them, so they are the left click only over empty panel.</li>
 *     <li>{@code Plugin.getOpenTextInput}: what has been typed so far into the box a plugin opened
 *         with {@code openTextInput}, for a search that narrows as you type.</li>
 *     </ul></dd>
 * <dt>29</dt><dd>The Mage Training Arena's maze solver: {@code ctx.canStep}, whether one step north,
 *     south, east or west from a scene tile is walkable on your level - the client's own route
 *     finder's test against its collision map, so walls, solid locs and blocked floors say no.
 *     RuneLite's {@code WorldArea.canTravelInDirection} for a one-tile area.
 *     A plugin needing 28 or less runs here too.</dd>
 * <dt>30</dt><dd>Skill calculator - a page that works its rows out from numbers the player types:
 *     <ul>
 *     <li>{@code ConfigList.fields}, {@code fieldText}, {@code fieldTip} and {@code onField}: a block
 *         of labelled boxes under the page's tabs, two to a line - RuneLite's calculator input area.
 *         Each hands its text to the plugin on Enter and when it loses focus, and takes the plugin's
 *         answer back unless the player is part way through typing in it.</li>
 *     <li>{@link Sprite#copy()}: an image the plugin keeps, which the cache can never draw over -
 *         for a page of more item icons than the cache's hundred.</li>
 *     </ul></dd>
 * <dt>31</dt><dd>Underwater Agility, which follows the game's own arrow:
 *     <ul>
 *     <li>{@link PluginContext#getHintArrowTile}: the world tile the yellow arrow points at.</li>
 *     <li>{@link PluginContext#findNpcs}: the npcs of a type in view, by the numbers
 *         {@link PluginContext#getActor} and {@link PluginContext#drawOutline} take.</li>
 *     </ul></dd>
 * </dl>
 */
public final class PluginApi {

	/**
	 * The highest API level this client provides. Compared against
	 * {@link PluginDescriptor#apiLevel()} before a plugin is constructed.
	 */
	public static final int LEVEL = 31;

	private PluginApi() {
	}

	/** Whether a plugin asking for this level can run here. Level 0 - "does not say" - always can. */
	public static boolean supports(int apiLevel) {
		return apiLevel <= LEVEL;
	}
}
