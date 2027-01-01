package jagex2.client.plugin.builtin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.GroundItem;
import jagex2.client.plugin.GroundItemPile;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameTick;

/**
 * The Plugin Hub's Seaweed Spore Notifier: a notification when seaweed spores appear on the sea bed.
 *
 * AFTER seaweed-spore-notifier, Copyright (c) 2022, Robbie McLeod; BSD 2-Clause, see
 * resources/deathplateau/plugins/NOTICE.txt.
 */
@PluginDescriptor(
	name = "Seaweed Spore Notifier",
	description = "Notifies you when seaweed spores spawn underwater at Fossil Island",
	key = "seaweedsporenotifier",
	apiLevel = 6
)
public final class SeaweedSporePlugin extends Plugin {

	/** pack/obj.pack: seaweed_spore. */
	static final int SPORE = 14355;

	@ConfigItem(keyName = "minQuantity", name = "Minimum quantity",
		description = "The minimum quantity of seaweed spores to trigger a notification, 1 to 3.")
	public int minQuantity = 1;

	@ConfigItem(keyName = "onlyUnderwater", name = "Only works underwater",
		description = "Check this box to only allow the plugin to work when underwater at Fossil Island.")
	public boolean onlyUnderwater = true;

	private final NoticeQueue notices = new NoticeQueue();

	/** How many spores lay on each tile the tick before, by world x << 16 | z. */
	private Map<Integer, Integer> seen = new HashMap<Integer, Integer>();

	protected void startUp() {
		this.seen.clear();
		this.notices.clear();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (!this.ctx.isLoggedIn()) {
			this.seen.clear();
			this.notices.clear();
			return;
		}
		Map<Integer, Integer> now = new HashMap<Integer, Integer>();
		List<GroundItemPile> piles = this.ctx.getGroundItemPiles(104);
		for (int i = 0; i < piles.size(); i++) {
			GroundItemPile pile = piles.get(i);
			for (int j = 0; j < pile.items.size(); j++) {
				GroundItem item = pile.items.get(j);
				if (item.id == SPORE) {
					now.put(Integer.valueOf(this.ctx.sceneToWorldX(pile.sceneTileX) << 16
						| this.ctx.sceneToWorldZ(pile.sceneTileZ)), Integer.valueOf(item.count));
				}
			}
		}
		boolean listening = !this.onlyUnderwater || FossilMarks.standsIn(this.ctx, FossilMarks.SEA);
		for (Map.Entry<Integer, Integer> e : now.entrySet()) {
			Integer before = this.seen.get(e.getKey());
			int fresh = e.getValue().intValue() - (before == null ? 0 : before.intValue());
			if (listening && fresh >= VolcanicMinePlugin.clamp(this.minQuantity, 1, 3)) {
				this.notices.add(message(fresh));
			}
		}
		this.seen = now;
		this.notices.tick(this.ctx);
	}

	static String message(int spores) {
		return spores == 1 ? "1 seaweed spore has spawned!" : spores + " seaweed spores have spawned!";
	}
}
