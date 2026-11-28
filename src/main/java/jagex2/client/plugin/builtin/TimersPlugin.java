package jagex2.client.plugin.builtin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.AnimationChanged;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.GraphicChanged;
import jagex2.client.plugin.event.MenuOptionClicked;

/**
 * RuneLite's Timers: a small box with a countdown for each timed effect on you.
 *
 * Every rule - what starts each one, how long it runs, what a second sip does, what survives a
 * logout - is in {@link EffectTimers}, which has no client under it and cites the content line
 * each number came from. This class only listens, hands what it hears to that, and keeps one
 * {@link InfoBox} per running timer on the shared row.
 *
 * WHAT IS NOT HERE, because this game does not have it: teleblock, stamina, overloads, divine
 * potions, super antifire, prayer enhance, Staff of the Dead, Tzhaar timers and the Arceuus
 * spells. And two that the game has but tells the client too little about: Vengeance Other's
 * cooldown on the caster (the caster is sent only a casting animation every Lunar "other" spell
 * shares) and the Abyssal tentacle's bind (its only sign is the whip special's graphic).
 */
@PluginDescriptor(
	name = "Timers",
	description = "Countdowns for potions, spells, holds and cooldowns that are running on you",
	key = "timers",
	apiLevel = 15
)
public final class TimersPlugin extends Plugin {

	// One switch per RuneLite Timers option that has anything behind it in this game. The keys
	// are RuneLite's where the option is the same option.

	@ConfigItem(keyName = "showHomeMinigameTeleports", name = "Home teleport cooldown",
		description = "How long until Home Teleport can be cast again")
	public boolean showHomeTeleport = true;

	@ConfigItem(keyName = "showAntiPoison", name = "Antipoison and anti-venom",
		description = "How long your poison immunity lasts")
	public boolean showAntiPoison = true;

	@ConfigItem(keyName = "showAntiFire", name = "Antifire potion")
	public boolean showAntiFire = true;

	@ConfigItem(keyName = "showCannon", name = "Cannon",
		description = "How long until your cannon breaks, or decays once broken")
	public boolean showCannon = true;

	@ConfigItem(keyName = "showMagicImbue", name = "Magic Imbue")
	public boolean showMagicImbue = true;

	@ConfigItem(keyName = "showCharge", name = "Charge")
	public boolean showCharge = true;

	@ConfigItem(keyName = "showImbuedHeart", name = "Imbued heart cooldown")
	public boolean showImbuedHeart = true;

	@ConfigItem(keyName = "showVengeance", name = "Vengeance cooldown")
	public boolean showVengeance = true;

	@ConfigItem(keyName = "showVengeanceActive", name = "Vengeance active",
		description = "A box while your next hit taken will be rebounded")
	public boolean showVengeanceActive = true;

	@ConfigItem(keyName = "showFreezes", name = "Freezes",
		description = "Bind, Snare, Entangle, the ice spells and jade bolts")
	public boolean showFreezes = true;

	@ConfigItem(keyName = "showGodWarsAltar", name = "God Wars altar cooldown")
	public boolean showGodWarsAltar = true;

	@ConfigItem(keyName = "showPickpocketStun", name = "Pickpocket stun")
	public boolean showPickpocketStun = true;

	@ConfigItem(keyName = "showDFSSpecial", name = "Dragonfire shield cooldown")
	public boolean showDfsSpecial = true;

	@ConfigItem(keyName = "showSpellbookSwap", name = "Spellbook Swap")
	public boolean showSpellbookSwap = true;

	/** Protect from Magic (content _unpack/377/all.varp [prayer12], varp 95, transmit=yes). */
	static final int VARP_PROTECT_MAGIC = 95;

	/** The cannon's two varps, CannonPlugin's HUD_VARP and TICKS_VARP. */
	static final int VARP_CANNON_STATE = CannonPlugin.HUD_VARP;
	static final int VARP_CANNON_TICKS = CannonPlugin.TICKS_VARP;

	/** The stats tab's skill numbers, for the two boxes that have no item: prayer and thieving. */
	static final int SKILL_PRAYER = 5;
	static final int SKILL_THIEVING = 17;

	static final String SAVE_FILE = "timers.txt";

	/** Chat types (Client.addMessage): 0 a game message, 2 public chat. */
	static final int CHAT_GAME = 0;
	static final int CHAT_PUBLIC = 2;

	private EffectTimers timers;
	private final Map<String, InfoBox> boxes = new HashMap<String, InfoBox>();

	/** The clock. A field so TimersTest can run the plugin on a clock of its own. */
	Clock clock = new Clock();

	static class Clock {

		long now() {
			return System.currentTimeMillis();
		}
	}

	protected void startUp() {
		this.timers = new EffectTimers();
		this.timers.load(this.readData(SAVE_FILE), this.clock.now());
		this.boxes.clear();
	}

	protected void shutDown() {
		if (this.timers != null) {
			this.writeData(SAVE_FILE, this.timers.save(this.clock.now()));
		}
		this.boxes.clear();
		this.timers = null;
	}

	EffectTimers model() {
		return this.timers;
	}

	// ------------------------------------------------------------------ what the client saw

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (this.timers == null) {
			return;
		}
		if (event.type == CHAT_GAME) {
			this.timers.onMessage(event.message, this.clock.now());
		} else if (event.type == CHAT_PUBLIC) {
			this.timers.onPublicChat(event.sender, event.message, this.ctx == null ? "" : this.ctx.getPlayerName());
		}
		this.sync();
	}

	@Subscribe
	public void onGraphicChanged(GraphicChanged event) {
		if (this.timers == null) {
			return;
		}
		this.timers.onGraphic(event.graphic, this.clock.now(),
			this.ctx.getVarp(VARP_PROTECT_MAGIC) == 1,
			this.ctx.getTrueTileX(), this.ctx.getTrueTileZ(), this.ctx.getPlane());
		this.sync();
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event) {
		if (this.timers == null) {
			return;
		}
		this.timers.onAnimation(event.animation, this.clock.now());
		this.sync();
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked event) {
		if (this.timers == null || event.option == null) {
			return;
		}
		// An item's first option in the pack is action 961 with the obj id in paramA (Client's
		// inventory menu); a potion's is "Drink". Matched on the word, so a renumbered action
		// still finds it.
		if (event.option.startsWith("Drink")) {
			this.timers.onItemClicked(event.paramA, this.clock.now());
		}
		if (event.target.is(MenuOptionClicked.Target.LOC) && event.target.op == 1) {
			this.timers.onLocClicked(event.target.id, this.clock.now());
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (this.timers == null) {
			return;
		}
		if (!event.isLoggedIn()) {
			this.timers.onLogout(this.clock.now());
			this.writeData(SAVE_FILE, this.timers.save(this.clock.now()));
			this.sync();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.timers == null || !this.ctx.isLoggedIn()) {
			return;
		}
		long now = this.clock.now();
		// Asked every tick rather than at GameStateChanged, because the name is not always there
		// in the frame the client first counts as logged in. Cheap: a no-op for the same account.
		String name = this.ctx.getPlayerName();
		if (name.length() > 0) {
			this.timers.onLogin(name, now);
		}
		this.timers.onTick(now, this.ctx.getTrueTileX(), this.ctx.getTrueTileZ(), this.ctx.getPlane());
		this.timers.onCannon(this.ctx.getVarp(VARP_CANNON_STATE), this.ctx.getVarp(VARP_CANNON_TICKS), now);
		this.sync();
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		// The countdown text, which moves every second; the boxes themselves only change on the
		// events above.
		if (this.timers != null) {
			this.sync();
		}
	}

	// ------------------------------------------------------------------ the boxes

	/** Puts the row in step with the model: a box per running, switched-on timer, and no others. */
	void sync() {
		long now = this.clock.now();
		List<EffectTimers.Timer> running = this.timers.timers(now);
		java.util.Set<String> wanted = new java.util.HashSet<String>();
		for (int i = 0; i < running.size(); i++) {
			EffectTimers.Timer timer = running.get(i);
			if (!this.shown(timer.kind.group)) {
				continue;
			}
			wanted.add(timer.kind.key);
			InfoBox box = this.boxes.get(timer.kind.key);
			if (box == null) {
				box = this.box(timer.kind);
				this.boxes.put(timer.kind.key, box);
			}
			box.setText(EffectTimers.text(timer.remaining(now)));
			box.setTextColour(EffectTimers.warning(timer, now) ? 0xFF3030 : 0xFFFFFF);
			box.setTooltip(timer.detail.length() > 0 ? timer.kind.name + "|" + timer.detail : timer.kind.name);
			if (!this.hasInfoBox(box)) {
				this.addInfoBox(box);
			}
		}
		java.util.Iterator<Map.Entry<String, InfoBox>> it = this.boxes.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, InfoBox> entry = it.next();
			if (!wanted.contains(entry.getKey())) {
				this.removeInfoBox(entry.getValue());
				it.remove();
			}
		}
	}

	private InfoBox box(EffectTimers.Kind kind) {
		InfoBox box = new InfoBox(kind.name);
		if (kind.componentIcon >= 0) {
			box.setComponentIcon(kind.componentIcon);
		}
		if (kind.objIcon >= 0) {
			box.setObjIcon(kind.objIcon);
		}
		if (kind == EffectTimers.GOD_WARS_ALTAR && this.ctx != null) {
			box.setIcon(this.ctx.getSkillIcon(SKILL_PRAYER));
		} else if (kind == EffectTimers.PICKPOCKET_STUN && this.ctx != null) {
			box.setIcon(this.ctx.getSkillIcon(SKILL_THIEVING));
		}
		box.setLabel(label(kind));
		return box;
	}

	/** A few letters for a box whose picture the cache cannot give. */
	static String label(EffectTimers.Kind kind) {
		if (kind == EffectTimers.VENGEANCE_ACTIVE) {
			return "Veng";
		}
		String[] words = kind.name.split(" ");
		return words[0].length() > 6 ? words[0].substring(0, 5) : words[0];
	}

	/** Whether the switch for a group is on. */
	boolean shown(String group) {
		if (EffectTimers.GROUP_ANTIFIRE.equals(group)) {
			return this.showAntiFire;
		} else if (EffectTimers.GROUP_ANTIPOISON.equals(group)) {
			return this.showAntiPoison;
		} else if (EffectTimers.GROUP_CHARGE.equals(group)) {
			return this.showCharge;
		} else if (EffectTimers.GROUP_VENGEANCE.equals(group)) {
			return this.showVengeance;
		} else if (EffectTimers.GROUP_VENGEANCE_ACTIVE.equals(group)) {
			return this.showVengeanceActive;
		} else if (EffectTimers.GROUP_FREEZE.equals(group)) {
			return this.showFreezes;
		} else if (EffectTimers.GROUP_IMBUED_HEART.equals(group)) {
			return this.showImbuedHeart;
		} else if (EffectTimers.GROUP_HOME_TELEPORT.equals(group)) {
			return this.showHomeTeleport;
		} else if (EffectTimers.GROUP_MAGIC_IMBUE.equals(group)) {
			return this.showMagicImbue;
		} else if (EffectTimers.GROUP_SPELLBOOK_SWAP.equals(group)) {
			return this.showSpellbookSwap;
		} else if (EffectTimers.GROUP_GOD_WARS_ALTAR.equals(group)) {
			return this.showGodWarsAltar;
		} else if (EffectTimers.GROUP_PICKPOCKET.equals(group)) {
			return this.showPickpocketStun;
		} else if (EffectTimers.GROUP_DFS.equals(group)) {
			return this.showDfsSpecial;
		} else if (EffectTimers.GROUP_CANNON.equals(group)) {
			return this.showCannon;
		}
		return false;
	}

	/** The boxes on the row now, for TimersTest. */
	Map<String, InfoBox> boxes() {
		return this.boxes;
	}
}
