package lostcity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * THE PATCH NOTES THE LAUNCHER SHOWS: the "What's new" line under Play, and the panel that opens
 * by itself the first time a player starts the launcher after new notes go up.
 *
 * WHERE THEY COME FROM. news.txt on this repository's own `news` branch, read raw. Its own branch
 * and not dev-logging, because every push to dev-logging publishes a client release: putting the
 * notes there would make every player download the whole client again to read a paragraph. And
 * written by hand rather than built from commit titles, because most of what changes in the game
 * lands in the content and the engine, which never make a client release, and because some
 * changes are deliberately left out of patch notes - a list made from commits would announce them.
 *
 * THE FORMAT is plain text so it can be edited in GitHub's web editor without breaking anything a
 * parser cares about. Newest first. Each entry is one line `YYYY-MM-DD | Title` followed by its
 * text on the lines below; a blank line or the next heading ends it. Lines starting with # are
 * comments. Anything before the first heading is ignored.
 *
 *   2026-12-09 | The Ourania Altar
 *   A new altar under the ruins of the Zamorak Magical Institute binds pure essence into random
 *   runes, for extra Runecraft experience.
 *
 * NOTHING HERE MAY STOP THE GAME STARTING. Every failure - no network, GitHub down, the file
 * missing, the file nonsense - ends as "no notes", and the window shows the caption it always did.
 * The last copy that was read is kept in ~/.deathplateau/news.txt so an offline start still has
 * something to show.
 *
 * WHAT HAS BEEN SEEN is ~/.deathplateau/news.seen: one entry per line, as `date|title`. An entry
 * is new if it is not in there AND it is no older than the newest one that is. The second half is
 * what keeps an old entry whose title was corrected from popping up again as news.
 */
final class News {

	/** This repository's own `news` branch, read raw: not the API, so no 60-an-hour limit. */
	static final String URL_ = "https://raw.githubusercontent.com/coreysho/DeathPlateau-Client/news/news.txt";

	/** A notes file is a few kilobytes. Anything this size is not one, and is not read past. */
	static final int MAX_BYTES = 64 * 1024;
	static final int MAX_ENTRIES = 30;
	static final int MAX_TITLE = 80;
	static final int MAX_BODY = 600;
	/** How many seen entries are remembered. More than a file ever holds, so none falls off early. */
	static final int MAX_SEEN = 200;

	private static final Pattern HEADING = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})\\s*\\|\\s*(.*)$");
	private static final String[] MONTHS = { "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec" };

	static final class Entry {

		/** As written: YYYY-MM-DD, which sorts as text the way it does as a date. */
		final String date;
		final String title;
		final String body;

		Entry(String date, String title, String body) {
			this.date = date;
			this.title = title;
			this.body = body;
		}

		/** What the seen file holds for this entry. */
		String key() {
			return this.date + "|" + this.title;
		}

		/** "9 Dec": the year is left off, because notes older than a year are not in the file. */
		String shortDate() {
			int month = Integer.parseInt(this.date.substring(5, 7));
			int day = Integer.parseInt(this.date.substring(8, 10));
			return day + " " + MONTHS[month - 1];
		}
	}

	private News() {
	}

	/** The entries in `text`, newest first as written. Never null; empty when there are none. */
	static List<Entry> parse(String text) {
		List<Entry> out = new ArrayList<Entry>();
		if (text == null) {
			return out;
		}
		String date = null, title = null;
		StringBuilder body = new StringBuilder();
		// A BOM from an editor on Windows would otherwise hide the first heading.
		if (text.startsWith("﻿")) {
			text = text.substring(1);
		}
		for (String raw : text.split("\r\n|\r|\n", -1)) {
			String line = clean(raw).trim();
			if (line.startsWith("#")) {
				continue;
			}
			Matcher m = HEADING.matcher(line);
			if (m.matches() && validDate(m.group(1), m.group(2), m.group(3))) {
				add(out, date, title, body);
				date = m.group(1) + "-" + m.group(2) + "-" + m.group(3);
				title = m.group(4).trim();
				body.setLength(0);
				continue;
			}
			if (date == null) {
				continue;
			}
			if (line.isEmpty()) {
				// The entry's text is over; anything else before the next heading is ignored.
				add(out, date, title, body);
				date = null;
				title = null;
				body.setLength(0);
				continue;
			}
			if (body.length() > 0) {
				body.append(' ');
			}
			body.append(line);
		}
		add(out, date, title, body);
		return out;
	}

	private static void add(List<Entry> out, String date, String title, StringBuilder body) {
		if (date == null || title == null || title.isEmpty() || out.size() >= MAX_ENTRIES) {
			return;
		}
		out.add(new Entry(date, cap(title, MAX_TITLE), cap(body.toString(), MAX_BODY)));
	}

	private static boolean validDate(String y, String m, String d) {
		int month = Integer.parseInt(m), day = Integer.parseInt(d);
		return month >= 1 && month <= 12 && day >= 1 && day <= 31 && Integer.parseInt(y) >= 2000;
	}

	/** Control characters out, tabs to spaces: this text is drawn, and nothing in it is obeyed. */
	static String clean(String s) {
		StringBuilder b = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c == '\t') {
				b.append(' ');
			} else if (c >= ' ' && c != 0x7F && !(c >= 0x80 && c < 0xA0) && c != ' ' && c != ' ') {
				b.append(c);
			}
		}
		return b.toString();
	}

	private static String cap(String s, int max) {
		return s.length() <= max ? s : s.substring(0, max - 1).trim() + "…";
	}

	// ------------------------------------------------------------ what has been seen

	/** The keys in the seen file, oldest line first. Empty if there is no file or it cannot be read. */
	static List<String> readSeen(File file) {
		List<String> out = new ArrayList<String>();
		if (file == null || !file.isFile()) {
			return out;
		}
		try {
			for (String line : new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\n")) {
				line = line.trim();
				if (!line.isEmpty()) {
					out.add(line);
				}
			}
		} catch (IOException e) {
			// unreadable reads as nothing seen; the worst that does is show the notes once more
		}
		return out;
	}

	/**
	 * How many of `entries` are new to someone who has seen `seen`: not seen, and no older than
	 * the newest entry that was. Counted from the top, so it is also how many of the first
	 * entries to mark as new.
	 */
	static int unseen(List<Entry> entries, List<String> seen) {
		Set<String> keys = new LinkedHashSet<String>(seen);
		String newestSeen = "";
		for (String key : seen) {
			int bar = key.indexOf('|');
			String date = bar > 0 ? key.substring(0, bar) : "";
			if (date.compareTo(newestSeen) > 0) {
				newestSeen = date;
			}
		}
		int n = 0;
		for (Entry e : entries) {
			if (!keys.contains(e.key()) && e.date.compareTo(newestSeen) >= 0) {
				n++;
			}
		}
		return n;
	}

	/**
	 * How many entries to show as new when the launcher starts. A player who has never played -
	 * no seen file, and no client on disk before this start - gets none: a pile of notes about
	 * changes to a game they have not seen yet is noise, and their first panel should be for the
	 * first update after they started. Everyone else gets what they have not seen.
	 */
	static int fresh(List<Entry> entries, boolean seenFileExists, boolean returning, List<String> seen) {
		if (!seenFileExists && !returning) {
			return 0;
		}
		return unseen(entries, seen);
	}

	/** `seen` with every one of `entries` added, the most recent MAX_SEEN kept. */
	static List<String> markSeen(List<String> seen, List<Entry> entries) {
		Set<String> all = new LinkedHashSet<String>(seen);
		// Oldest first, so the newest end up last and survive the trim below.
		List<Entry> reversed = new ArrayList<Entry>(entries);
		Collections.reverse(reversed);
		for (Entry e : reversed) {
			all.remove(e.key());
			all.add(e.key());
		}
		List<String> out = new ArrayList<String>(all);
		return out.size() <= MAX_SEEN ? out : new ArrayList<String>(out.subList(out.size() - MAX_SEEN, out.size()));
	}

	static void writeSeen(File file, List<String> seen) throws IOException {
		StringBuilder b = new StringBuilder();
		for (String key : seen) {
			b.append(key).append('\n');
		}
		AtomicFile.write(file, b.toString().getBytes(StandardCharsets.UTF_8), false);
	}

	// ------------------------------------------------------------ fetching

	/**
	 * The notes from `url`, or null for any failure at all. Short timeouts, because this runs
	 * beside the update check and a player who has already pressed Play is not waiting on it.
	 */
	static String fetch(String url) {
		HttpURLConnection c = null;
		try {
			c = (HttpURLConnection) new URL(url).openConnection();
			c.setRequestProperty("User-Agent", "LostCity-Launcher");
			c.setConnectTimeout(5_000);
			c.setReadTimeout(5_000);
			c.setInstanceFollowRedirects(true);
			if (c.getResponseCode() != 200) {
				return null;
			}
			try (InputStream in = c.getInputStream()) {
				ByteArrayOutputStream out = new ByteArrayOutputStream();
				byte[] buf = new byte[8192];
				int n;
				while ((n = in.read(buf)) != -1) {
					if (out.size() + n > MAX_BYTES) {
						return null;
					}
					out.write(buf, 0, n);
				}
				return new String(out.toByteArray(), StandardCharsets.UTF_8);
			}
		} catch (IOException | RuntimeException e) {
			return null;
		} finally {
			if (c != null) {
				c.disconnect();
			}
		}
	}

	/** The cached copy, or null. */
	static String cached(File file) {
		try {
			if (file.isFile() && file.length() <= MAX_BYTES) {
				return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
			}
		} catch (IOException e) {
			// no cache is no notes
		}
		return null;
	}
}
