package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;

/**
 * The hiscores, asked about a name at most once a minute and never twice at once.
 *
 * WHY THIS IS ITS OWN THING. A busy bank has a dozen people typing "!lvl wc", and everyone running
 * Chat Commands looks every one of them up. Without a cache a player who types three commands is
 * three requests, and a player who types one while the first is still out is two requests for the
 * same answer. So an answer is kept for {@link #FRESH_MS} and handed to every line that wants it,
 * and a name already being fetched gets its line added to the wait rather than a second request.
 *
 * THREADS. ask() and drain() are the game thread's, and everything but the queue between them is
 * touched only there. The fetch runs on the executor and hands its answer back through the queue,
 * so nothing the game reads is written from another thread.
 *
 * No client and no network here: the fetcher and the executor are handed in, so the test can count
 * requests and decide when one answers.
 */
final class ChatLookups {

	/** How long an answer is good for. */
	static final long FRESH_MS = 60000L;

	/** Names remembered at most, so a long session in a busy place cannot grow this without end. */
	static final int MAX_NAMES = 200;

	interface Fetcher {

		/** The site's answer for a name. Runs on the executor; must not throw. */
		HiscorePlugin.Answer fetch(String name);
	}

	/** An answer handed back: what was waiting for it, and the answer. */
	static final class Ready {

		final Object waiter;
		final HiscorePlugin.Answer answer;

		Ready(Object waiter, HiscorePlugin.Answer answer) {
			this.waiter = waiter;
			this.answer = answer;
		}
	}

	private static final class Kept {

		final HiscorePlugin.Answer answer;
		final long at;

		Kept(HiscorePlugin.Answer answer, long at) {
			this.answer = answer;
			this.at = at;
		}
	}

	private final Fetcher fetcher;
	private final Executor executor;

	private final Map<String, Kept> kept = new HashMap<String, Kept>();
	private final Set<String> asking = new HashSet<String>();
	private final Map<String, List<Object>> waiting = new HashMap<String, List<Object>>();
	private final List<Ready> ready = new ArrayList<Ready>();

	/** Answers back from the executor: {key, answer}. */
	private final ConcurrentLinkedQueue<Object[]> arrived = new ConcurrentLinkedQueue<Object[]>();

	ChatLookups(Fetcher fetcher, Executor executor) {
		this.fetcher = fetcher;
		this.executor = executor;
	}

	/** The same person however the name is written: case, underscores and spacing. */
	static String key(String name) {
		return HiscorePlugin.clean(name).toLowerCase(Locale.ROOT);
	}

	/**
	 * Wants the answer for a name; the waiter comes back out of {@link #drain} with it. A fresh
	 * answer is handed over on the next drain without asking anybody.
	 */
	void ask(String name, Object waiter, long now) {
		final String key = key(name);
		if (key.length() == 0) {
			return;
		}
		Kept have = this.kept.get(key);
		if (have != null && now - have.at < FRESH_MS) {
			this.ready.add(new Ready(waiter, have.answer));
			return;
		}
		List<Object> list = this.waiting.get(key);
		if (list == null) {
			list = new ArrayList<Object>(2);
			this.waiting.put(key, list);
		}
		list.add(waiter);
		if (this.asking.contains(key)) {
			return;
		}
		this.asking.add(key);
		final String who = HiscorePlugin.clean(name);
		try {
			this.executor.execute(new Runnable() {

				public void run() {
					HiscorePlugin.Answer answer;
					try {
						answer = ChatLookups.this.fetcher.fetch(who);
					} catch (Throwable error) {
						answer = HiscorePlugin.Answer.failed(who, "Could not reach the hiscores.");
					}
					ChatLookups.this.arrived.add(new Object[] { key, answer });
				}
			});
		} catch (RuntimeException rejected) {
			// The executor is gone - the plugin is stopping. Nobody is asked, nothing waits.
			this.asking.remove(key);
			this.waiting.remove(key);
		}
	}

	/** Everything answered since the last call, each waiter with its answer. Game thread. */
	List<Ready> drain(long now) {
		Object[] got;
		while ((got = this.arrived.poll()) != null) {
			String key = (String) got[0];
			HiscorePlugin.Answer answer = (HiscorePlugin.Answer) got[1];
			this.asking.remove(key);
			this.kept.put(key, new Kept(answer, now));
			List<Object> list = this.waiting.remove(key);
			if (list != null) {
				for (int i = 0; i < list.size(); i++) {
					this.ready.add(new Ready(list.get(i), answer));
				}
			}
		}
		if (this.kept.size() > MAX_NAMES) {
			for (Iterator<Map.Entry<String, Kept>> it = this.kept.entrySet().iterator(); it.hasNext();) {
				if (now - it.next().getValue().at >= FRESH_MS) {
					it.remove();
				}
			}
		}
		if (this.ready.isEmpty()) {
			return java.util.Collections.emptyList();
		}
		List<Ready> out = new ArrayList<Ready>(this.ready);
		this.ready.clear();
		return out;
	}

	/** Names being fetched right now, for the test. */
	int inFlight() {
		return this.asking.size();
	}
}
