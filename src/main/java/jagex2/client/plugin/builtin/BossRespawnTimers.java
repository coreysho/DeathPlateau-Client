package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

/**
 * The bosses waiting to come back, and when each will. No client under it: the plugin hands it
 * every npc that leaves the scene, BossTimersTest does the same with a clock of its own.
 *
 * RuneLite's rule, with this content's numbers: a boss in {@link BossRespawns} that leaves the
 * scene with its last health bar at zero has died, and comes back the table's ticks later. The
 * engine starts that clock at npc_del (Engine-TS NpcOps NPC_DEL -> World.removeNpc), which is the
 * removal the client sees, so the despawn is the start and nothing has to be guessed about how
 * long the death animation took.
 *
 * ONE TIMER PER BOSS. A second death of the same boss - it came back and you killed it again
 * before the box ran out, which a box running long would allow - starts it over rather than
 * adding another.
 */
final class BossRespawnTimers {

	static final long TICK = 600;

	static final class Respawn {

		final int index;
		final long start;
		final long end;

		Respawn(int index, long start, long end) {
			this.index = index;
			this.start = start;
			this.end = end;
		}

		String name() {
			return BossRespawns.NAME[this.index];
		}

		int npcId() {
			return BossRespawns.NPC[this.index];
		}

		long remaining(long now) {
			return Math.max(0, this.end - now);
		}
	}

	private final List<Respawn> waiting = new ArrayList<Respawn>();

	/** An npc left the scene. True when it started a timer. */
	boolean onDespawn(int npcId, boolean dead, long now) {
		if (!dead) {
			// Walked out of view, or you did: it is still there, just not here.
			return false;
		}
		int index = BossRespawns.indexOf(npcId);
		if (index < 0) {
			return false;
		}
		this.forget(index);
		this.waiting.add(new Respawn(index, now, now + BossRespawns.TICKS[index] * TICK));
		return true;
	}

	/**
	 * An npc is in the scene. If it is a waiting boss's spawn - the Kalphite Queen's first form,
	 * the Kraken's whirlpool, or the boss itself - it is back, and its box goes even if the clock
	 * says otherwise: the engine shortens a respawn a little when the world is busy
	 * (World.scaleByPlayerCount), and the client cannot see how busy.
	 */
	void onSeen(int npcId) {
		for (int i = this.waiting.size() - 1; i >= 0; i--) {
			if (BossRespawns.SPAWN[this.waiting.get(i).index] == npcId) {
				this.waiting.remove(i);
			}
		}
	}

	private void forget(int index) {
		for (int i = this.waiting.size() - 1; i >= 0; i--) {
			if (this.waiting.get(i).index == index) {
				this.waiting.remove(i);
			}
		}
	}

	/** What is still waiting, soonest first, dropping any whose time has come. */
	List<Respawn> waiting(long now) {
		List<Respawn> out = new ArrayList<Respawn>();
		for (int i = this.waiting.size() - 1; i >= 0; i--) {
			if (this.waiting.get(i).end <= now) {
				this.waiting.remove(i);
			}
		}
		out.addAll(this.waiting);
		java.util.Collections.sort(out, new java.util.Comparator<Respawn>() {

			public int compare(Respawn a, Respawn b) {
				return a.end < b.end ? -1 : a.end > b.end ? 1 : 0;
			}
		});
		return out;
	}

	void clear() {
		this.waiting.clear();
	}
}
