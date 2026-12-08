package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Sprite;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.NpcDespawned;

/**
 * RuneLite's Special Attack Counter: how many special attacks of a defence-draining weapon have hit
 * the monster you are fighting - or, for the weapons that drain by damage, how much they dealt - so
 * a team knows when a boss's Defence is down far enough.
 *
 * THE WEAPONS ARE THIS GAME'S. RuneLite counts the drain specials Old School has; of those this
 * server has four (DeathPlateau-Content player_special_attack.rs2, read from origin/377-wip):
 * <ul>
 * <li>Dragon warhammer, Smash: a hit over 0 takes 30% of the target's CURRENT Defence
 *     (dragon_warhammer.constant ^dwh_defence_drain_pct) - counted in hits, and multiplied into
 *     the defence box as RuneLite's 0.7 is.</li>
 * <li>Bandos godsword (and its ornament kit), Warstrike: drains by the damage dealt - counted in
 *     damage.</li>
 * <li>Bone dagger, Backstab, and Dorgeshuun crossbow, Snipe: drain Defence by the damage, once
 *     (bone_weapons.rs2) - counted in damage, as RuneLite counts them.</li>
 * </ul>
 * Arclight, Darklight's Weaken, the Elder maul, Dinh's bulwark, the Barrelchest anchor, Seercull and
 * the rest of RuneLite's list have no special attack here (Darklight and the anchor exist as items
 * with no specwep), so they are not offered.
 *
 * HOW A SPEC IS SEEN. As RuneLite: special energy (varp 300, sa_energy, transmit=yes) going down
 * while one of the weapons is wielded is a spec, aimed at whoever you are facing. Every one of the
 * four lands with ~pvm_spec_land(damage, 0) - npc_queue(2) with no delay, so the splat is in the
 * NEXT tick's npc update, as RuneLite's melee hitsplatTick of one. Player info comes before npc info
 * in a tick, so that splat has arrived by the game tick after it, and the splats that are new on
 * the target since the tick before are the spec's. RuneLite takes the last of them; so does this.
 *
 * WHOSE SPLAT IS NOT SAID in this client (no "mine" flag), so in a crowd another player's hit on
 * the same tick could be taken for yours. RuneLite's party sharing is left out too - there are no
 * RuneLite servers here.
 */
@PluginDescriptor(
	name = "Special Attack Counter",
	description = "Special attacks with defence-draining weapons that hit the npc you are fighting",
	key = "specialcounter",
	apiLevel = 28
)
public final class SpecialCounterPlugin extends Plugin {

	/** One weapon RuneLite counts that this game has a special for. */
	enum Weapon {
		DRAGON_WARHAMMER("Dragon warhammer", new int[] { 11380 }, false),
		BANDOS_GODSWORD("Bandos godsword", new int[] { 8134, 11185 }, true),
		BONE_DAGGER("Bone dagger", new int[] { 11382 }, true),
		DORGESHUUN_CROSSBOW("Dorgeshuun crossbow", new int[] { 11383 }, true);

		final String name;
		/** pack/obj.pack: dragon_warhammer, bandos_godsword(_or), bone_dagger, dorgeshuun_crossbow. */
		final int[] objIds;
		/** Counted in damage rather than hits. */
		final boolean damage;

		Weapon(String name, int[] objIds, boolean damage) {
			this.name = name;
			this.objIds = objIds;
			this.damage = damage;
		}

		/** What the hit leaves of the target's Defence, as a multiplier; 0 for no drain to show. */
		float drainMultiplier(int hit) {
			// RuneLite's DRAGON_WARHAMMER.computeDrainPercent: 0.7 on a hit, nothing on a miss.
			return this == DRAGON_WARHAMMER && hit > 0 ? 1f - DWH_DRAIN_PCT / 100f : 0f;
		}

		/** What the counter adds: the damage, or one for a hit. */
		int counted(int hit) {
			return this.damage ? hit : Math.min(hit, 1);
		}

		static Weapon of(int objId) {
			for (Weapon w : values()) {
				for (int id : w.objIds) {
					if (id == objId) {
						return w;
					}
				}
			}
			return null;
		}
	}

	/** dragon_warhammer.constant: ^dwh_defence_drain_pct = 30. */
	static final int DWH_DRAIN_PCT = 30;

	/** AmmoItems: the worn inventory and its weapon slot. */
	static final int WORN = AmmoItems.WORN;
	static final int SLOT_WEAPON = AmmoItems.SLOT_WEAPON;

	/** hitmark.constant: 0 a block, 1 damage. Poison (2), venom (5) and the rest are not a spec. */
	static final int HIT_BLOCK = 0;
	static final int HIT_DAMAGE = 1;

	/** RuneLite's PlayerInfoDrop: up for 100 client cycles, rising 400 units from 100 over the head. */
	static final int DROP_CYCLES = 100;
	static final int DROP_START = 300;
	static final int DROP_RISE = 400;

	@ConfigItem(keyName = "thresholdNotification", name = "Threshold notifications",
		description = "A notification when a weapon's counter reaches its threshold")
	public boolean thresholdNotification = false;

	@ConfigItem(keyName = "specDrops", name = "Spec drops",
		description = "A number rising over your head when a special attack hits")
	public boolean specDrops = true;

	@ConfigItem(keyName = "specDropMisses", name = "Spec drop misses",
		description = "A rising number when a special attack misses, too")
	public boolean specDropMisses = false;

	@ConfigItem(keyName = "specDropColor", name = "Spec drop colour",
		description = "The colour of the rising numbers", colour = true)
	public String specDropColor = "#FFFFFF";

	@ConfigItem(keyName = "infobox", name = "Infobox",
		description = "A box counting special attacks, one per weapon")
	public boolean infobox = true;

	@ConfigItem(keyName = "defenceDrainInfobox", name = "Show defence drain infobox",
		description = "With the boxes on, a box saying how much the Dragon warhammer has taken off")
	public boolean defenceDrainInfobox = true;

	@ConfigItem(keyName = "dragonWarhammerThreshold", name = "Dragon warhammer",
		description = "Threshold for the Dragon warhammer (0 to disable)")
	public int dragonWarhammerThreshold = 0;

	@ConfigItem(keyName = "bandosGodswordThreshold", name = "Bandos godsword",
		description = "Threshold for the Bandos godsword (0 to disable)")
	public int bandosGodswordThreshold = 0;

	/** Special energy last tick, or -1 before the first look. */
	int lastEnergy = -1;

	/** The spec waiting for its splat: the weapon, the target, the tick it was seen on. */
	Weapon pending;
	int pendingTarget = -1;
	int pendingTick;

	/** Game ticks counted here, from the GameTick event. */
	int tick;

	/** The splats on the watched target at the last tick, to tell new ones from old. */
	int watched = -1;
	int[] lastSplats = new int[0];

	/** The npcs specced since the counters were last cleared - RuneLite's interactedNpcIndexes. */
	final Set<Integer> interacted = new HashSet<Integer>();

	/** Count per weapon, by ordinal; and the defence left as a multiplier, 1 for none drained. */
	final int[] counts = new int[Weapon.values().length];
	float defenceLeft = 1f;

	private final InfoBox[] boxes = new InfoBox[Weapon.values().length];
	private InfoBox drainBox;

	/** Rising numbers: {client cycle started, number, obj icon}. */
	final List<int[]> drops = new ArrayList<int[]>();

	protected void startUp() {
		this.lastEnergy = -1;
		this.pending = null;
		this.watched = -1;
		this.lastSplats = new int[0];
		this.drops.clear();
		this.removeCounters();
		this.addOverlay(new Overlay() {

			public int layer() {
				return Overlay.LAYER_SCENE;
			}

			public boolean movable() {
				return false;
			}

			public void render(OverlayGraphics g) {
				SpecialCounterPlugin.this.drawDrops(g);
			}
		});
	}

	protected void shutDown() {
		this.pending = null;
		this.drops.clear();
		this.removeCounters();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		if (!event.isLoggedIn()) {
			this.lastEnergy = -1;
			this.pending = null;
			this.watched = -1;
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		PluginContext ctx = this.ctx;
		this.tick++;
		if (!ctx.isLoggedIn()) {
			return;
		}
		// 1. The splats that arrived since last tick, on whoever is being watched.
		int[] fresh = new int[0];
		if (this.watched >= 0) {
			int[] now = ctx.getHitsplats(this.watched);
			fresh = newSplats(this.lastSplats, now);
			this.lastSplats = now;
		}
		// 2. A spec waiting for its splat: due the tick after the npc update after it.
		if (this.pending != null && this.tick >= this.pendingTick + 2) {
			int hit = specHit(fresh);
			if (hit >= 0) {
				this.specialAttackHit(this.pending, hit);
			}
			// RuneLite's timeout: no splat on the tick it was due, and the spec is let go.
			this.pending = null;
		}
		// 3. A new spec: the energy went down with one of the weapons in hand.
		int energy = ctx.getSpecialAttackEnergy();
		if (this.lastEnergy >= 0 && energy < this.lastEnergy) {
			this.specUsed();
		}
		this.lastEnergy = energy;
	}

	private void specUsed() {
		int[] worn = this.ctx.getInvSlots(WORN);
		Weapon weapon = worn == null || SLOT_WEAPON >= worn.length ? null : Weapon.of(worn[SLOT_WEAPON]);
		if (weapon == null) {
			return;              // RuneLite: an unrecognised special attack weapon
		}
		int target = this.ctx.getInteracting(this.ctx.getLocalEntity());
		if (target < 0 || target >= 32768) {
			return;              // nobody, or a player: RuneLite counts specs on npcs
		}
		this.pending = weapon;
		this.pendingTarget = target;
		this.pendingTick = this.tick;
		if (this.watched != target) {
			this.watched = target;
			this.lastSplats = this.ctx.getHitsplats(target);
		}
		// RuneLite: a spec on an npc not specced before starts the counters again.
		if (!this.interacted.contains(target)) {
			this.removeCounters();
			this.interacted.add(target);
		}
	}

	/**
	 * The splats in {@code now} that were not in {@code before}, three ints to a splat. A multiset
	 * difference: two blocks of 0 on the same cycle are two splats.
	 */
	static int[] newSplats(int[] before, int[] now) {
		boolean[] used = new boolean[before.length / 3];
		int[] out = new int[now.length];
		int n = 0;
		for (int i = 0; i + 2 < now.length; i += 3) {
			boolean old = false;
			for (int j = 0; j < used.length; j++) {
				if (!used[j] && before[j * 3] == now[i] && before[j * 3 + 1] == now[i + 1]
					&& before[j * 3 + 2] == now[i + 2]) {
					used[j] = true;
					old = true;
					break;
				}
			}
			if (!old) {
				out[n++] = now[i];
				out[n++] = now[i + 1];
				out[n++] = now[i + 2];
			}
		}
		return java.util.Arrays.copyOf(out, n);
	}

	/**
	 * The spec's number from the tick's new splats: RuneLite's instant-hit choice, the last of them.
	 * Only a block or a hit - a poison or venom splat landing on the same tick is not a spec. -1 when
	 * none came.
	 */
	static int specHit(int[] fresh) {
		int hit = -1;
		for (int i = 0; i + 2 < fresh.length; i += 3) {
			if (fresh[i] == HIT_BLOCK || fresh[i] == HIT_DAMAGE) {
				hit = fresh[i] == HIT_BLOCK ? 0 : fresh[i + 1];
			}
		}
		return hit;
	}

	/** RuneLite's specialAttackHit, without the party. */
	void specialAttackHit(Weapon weapon, int hit) {
		int counted = weapon.counted(hit);
		float drain = weapon.drainMultiplier(hit);
		if (this.infobox) {
			this.updateCounter(weapon, counted, drain);
		}
		if (counted > 0 || drain > 0f || this.specDropMisses) {
			this.drops.add(new int[] { this.ctx.getClientCycle(), counted, weapon.objIds[0] });
		}
	}

	private void updateCounter(Weapon weapon, int counted, float drain) {
		if (drain > 0f && this.defenceDrainInfobox) {
			this.defenceLeft *= drain;
			if (this.drainBox == null) {
				this.drainBox = new InfoBox("Defence drain").setObjIcon(weapon.objIds[0]).setLabel("Def");
				this.addInfoBox(this.drainBox);
			}
			String pct = drainPercent(this.defenceLeft);
			this.drainBox.setText(pct).setTooltip("Opponent defence has been reduced by " + pct + ".");
		}
		if (counted == 0) {
			return;
		}
		int i = weapon.ordinal();
		this.counts[i] += counted;
		if (this.boxes[i] == null) {
			this.boxes[i] = new InfoBox(weapon.name).setObjIcon(weapon.objIds[0]).setLabel("Spec");
			this.addInfoBox(this.boxes[i]);
		}
		int threshold = this.threshold(weapon);
		this.boxes[i].setText(Integer.toString(this.counts[i]))
			.setTextColour(colour(threshold, this.counts[i]))
			.setTooltip(tooltip(weapon, this.counts[i]));
		if (this.thresholdNotification && threshold > 0 && this.counts[i] >= threshold) {
			this.ctx.notify(weapon.name + " special attack threshold reached!");
		}
	}

	/** RuneLite's PercentageInfobox text: how much is gone, whole percent, rounded down. */
	static String drainPercent(float left) {
		return (int) ((1f - left) * 100f) + "%";
	}

	/** RuneLite's SpecialCounter tooltip. */
	static String tooltip(Weapon weapon, int count) {
		if (!weapon.damage) {
			return weapon.name + " special has hit " + count + (count == 1 ? " time." : " times.");
		}
		return weapon.name + " special has hit " + count + " total.";
	}

	/** RuneLite's counter colour: with a threshold, green once reached and red before; else white. */
	static int colour(int threshold, int count) {
		if (threshold > 0) {
			return count >= threshold ? 0x00FF00 : 0xFF0000;
		}
		return 0xFFFFFF;
	}

	int threshold(Weapon weapon) {
		if (weapon == Weapon.DRAGON_WARHAMMER) {
			return this.dragonWarhammerThreshold;
		}
		if (weapon == Weapon.BANDOS_GODSWORD) {
			return this.bandosGodswordThreshold;
		}
		return 0;   // RuneLite has no threshold for the bone weapons: (c) -> 0
	}

	/** RuneLite: the npc that was specced dying ends the count. */
	@Subscribe
	public void onNpcDespawned(NpcDespawned event) {
		if (event.npcIndex == this.pendingTarget) {
			this.pending = null;
		}
		if (event.npcIndex == this.watched) {
			this.watched = -1;
		}
		if (event.dead && this.interacted.contains(event.npcIndex)) {
			this.removeCounters();
		}
	}

	void removeCounters() {
		this.interacted.clear();
		for (int i = 0; i < this.boxes.length; i++) {
			if (this.boxes[i] != null) {
				this.removeInfoBox(this.boxes[i]);
				this.boxes[i] = null;
			}
			this.counts[i] = 0;
		}
		if (this.drainBox != null) {
			this.removeInfoBox(this.drainBox);
			this.drainBox = null;
		}
		this.defenceLeft = 1f;
	}

	// ------------------------------------------------------------------ the rising numbers

	private void drawDrops(OverlayGraphics g) {
		PluginContext ctx = this.ctx;
		int cycle = ctx.getClientCycle();
		for (int i = this.drops.size() - 1; i >= 0; i--) {
			if (cycle - this.drops.get(i)[0] > DROP_CYCLES) {
				this.drops.remove(i);
			}
		}
		if (!this.specDrops || !ctx.isLoggedIn() || this.drops.isEmpty()) {
			return;
		}
		Actor me = ctx.getActor(ctx.getLocalEntity());
		if (me == null) {
			return;
		}
		int colour = PluginConfig.parseColour(this.specDropColor);
		g.setFont(OverlayGraphics.FONT_BOLD);
		for (int i = 0; i < this.drops.size(); i++) {
			int[] d = this.drops.get(i);
			int height = dropHeight(cycle - d[0]);
			if (!ctx.project(me.centreX(), me.centreZ(), height)) {
				continue;
			}
			int x = ctx.getProjectedX();
			int y = ctx.getProjectedY();
			String text = Integer.toString(d[1]);
			Sprite icon = ctx.getObjIcon(d[2], 1);
			int textW = g.textWidth(text);
			int iconW = icon == null ? 0 : icon.width();
			int left = x - (iconW + 2 + textW) / 2;
			if (icon != null) {
				g.sprite(left, y - icon.height() / 2 - g.lineHeight() / 2, icon);
			}
			g.text(left + iconW + 2, y, text, colour);
		}
	}

	/** RuneLite's rise: a straight climb from the start height over the drop's hundred cycles. */
	static int dropHeight(int elapsed) {
		int clamped = Math.max(0, Math.min(DROP_CYCLES, elapsed));
		return DROP_START + DROP_RISE * clamped / DROP_CYCLES;
	}
}
