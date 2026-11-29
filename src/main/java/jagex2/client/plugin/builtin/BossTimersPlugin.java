package jagex2.client.plugin.builtin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jagex2.client.plugin.Actor;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.NpcDespawned;

/**
 * RuneLite's Boss Timers: when a boss dies, a box on the info box row counts down to when it is
 * back.
 *
 * Which bosses and how long is {@link BossRespawns}, generated from the content by
 * tools/bosstimers/make_bosses.py; the rule is {@link BossRespawnTimers}. RuneLite's own table is
 * Old School's respawn times and would be wrong here - this server's General Graardor is back in
 * a minute, not ninety seconds, and its King Black Dragon takes ninety seconds, not ten.
 *
 * NO SETTINGS, as RuneLite has none: the boxes are only ever there right after a boss you could
 * see has died. Like RuneLite's, a timer keeps running if you log out - a respawn does not wait
 * for you.
 */
@PluginDescriptor(
	name = "Boss timers",
	description = "How long until a boss you saw die comes back",
	key = "bosstimers",
	apiLevel = 15
)
public final class BossTimersPlugin extends Plugin {

	private BossRespawnTimers timers;
	private final Map<Integer, InfoBox> boxes = new HashMap<Integer, InfoBox>();

	/** The clock. A field so BossTimersTest can run the plugin on a clock of its own. */
	TimersPlugin.Clock clock = new TimersPlugin.Clock();

	protected void startUp() {
		this.timers = new BossRespawnTimers();
		this.boxes.clear();
	}

	protected void shutDown() {
		this.timers = null;
		this.boxes.clear();
	}

	BossRespawnTimers model() {
		return this.timers;
	}

	@Subscribe
	public void onNpcDespawned(NpcDespawned event) {
		if (this.timers != null && this.timers.onDespawn(event.npcId, event.dead, this.clock.now())) {
			this.sync();
		}
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.timers == null || !this.ctx.isLoggedIn()) {
			return;
		}
		List<Actor> npcs = this.ctx.getNpcs();
		for (int i = 0; i < npcs.size(); i++) {
			this.timers.onSeen(npcs.get(i).npcId);
		}
		this.sync();
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		if (this.timers != null) {
			this.sync();
		}
	}

	/** A box per waiting boss, soonest first, each saying how long is left. */
	void sync() {
		long now = this.clock.now();
		List<BossRespawnTimers.Respawn> waiting = this.timers.waiting(now);
		java.util.Set<Integer> wanted = new java.util.HashSet<Integer>();
		for (int i = 0; i < waiting.size(); i++) {
			BossRespawnTimers.Respawn respawn = waiting.get(i);
			wanted.add(respawn.index);
			InfoBox box = this.boxes.get(respawn.index);
			if (box == null) {
				box = new InfoBox(respawn.name());
				if (BossRespawns.PET[respawn.index] >= 0) {
					box.setObjIcon(BossRespawns.PET[respawn.index]);
				}
				box.setLabel(label(respawn.name()));
				box.setTooltip(respawn.name() + "|Respawns in");
				this.boxes.put(respawn.index, box);
			}
			box.setText(EffectTimers.text(respawn.remaining(now)));
			box.setTooltip(respawn.name() + "|Respawns in " + EffectTimers.text(respawn.remaining(now)));
			if (!this.hasInfoBox(box)) {
				this.addInfoBox(box);
			}
		}
		java.util.Iterator<Map.Entry<Integer, InfoBox>> it = this.boxes.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, InfoBox> entry = it.next();
			if (!wanted.contains(entry.getKey())) {
				this.removeInfoBox(entry.getValue());
				it.remove();
			}
		}
	}

	/** "K'ril Tsutsaroth" as "K'ril", for a box whose picture the cache cannot give. */
	static String label(String name) {
		String first = name.split(" ")[0];
		return first.length() > 6 ? first.substring(0, 5) : first;
	}

	Map<Integer, InfoBox> boxes() {
		return this.boxes;
	}
}
