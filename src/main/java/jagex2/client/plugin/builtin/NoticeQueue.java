package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.PluginContext;

/**
 * Notifications that arrive together, sent one after another.
 *
 * PluginContext.notify drops a second one inside a second and a half, which is right for a plugin
 * that repeats itself and wrong for two different things on the same tick - the vents about to shift
 * as the platform under you goes. So a plugin that can say two things queues them here and calls
 * tick() on every game tick.
 */
final class NoticeQueue {

	/** Three game ticks is 1.8 seconds: past the 1.5 notify holds back. */
	static final int GAP_TICKS = 3;

	private final List<String> waiting = new ArrayList<String>();

	private int wait;

	void add(String message) {
		this.waiting.add(message);
	}

	void clear() {
		this.waiting.clear();
		this.wait = 0;
	}

	/** What to say this tick, or null. */
	String next() {
		if (this.wait > 0) {
			this.wait--;
		}
		if (this.wait > 0 || this.waiting.isEmpty()) {
			return null;
		}
		this.wait = GAP_TICKS;
		return this.waiting.remove(0);
	}

	void tick(PluginContext ctx) {
		String message = this.next();
		if (message != null) {
			ctx.notify("Death Plateau", message);
		}
	}
}
