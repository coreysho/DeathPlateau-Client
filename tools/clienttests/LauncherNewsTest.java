package lostcity;

import java.awt.Component;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import com.sun.net.httpserver.HttpServer;

/**
 * The launcher's patch notes (News, and the What's new strip and panel in LauncherWindow): see
 * run_launchernewstest.py. In package lostcity because both classes are package-private.
 */
public class LauncherNewsTest implements LauncherWindow.Actions {

	static int ok;
	static int bad;
	static final AtomicInteger plays = new AtomicInteger();

	static final String SAMPLE = "﻿# Death Plateau patch notes. Newest first.\r\n"
		+ "anything before the first heading is not an entry\r\n"
		+ "\r\n"
		+ "2026-12-09 | The Ourania Altar\r\n"
		+ "A new altar under the ruins of the Zamorak Magical Institute\r\n"
		+ "binds pure essence into random runes.\r\n"
		+ "\r\n"
		+ "2026-12-09 | Snakeskin, sacks and bracelets\n"
		+ "Sew snakeskin armour\tfrom level 45.\u0007\n"
		+ "2026-12-08 | The Champions' Challenge\n"
		+ "Larxus is taking challengers.\n"
		+ "\n"
		+ "stray text between entries belongs to none of them\n"
		+ "2026-13-01 | not a date, so not a heading\n"
		+ "\n"
		+ "2026-12-07 | A title with no text\n";

	public static void main(String[] args) throws Exception {
		parsing();
		seen();
		fetching();
		window();
		System.out.println(ok + " ok, " + bad + " FAIL");
		System.exit(bad == 0 ? 0 : 1);
	}

	// ------------------------------------------------------------ the file

	static void parsing() {
		List<News.Entry> e = News.parse(SAMPLE);
		check("four entries, newest first: comments, stray text and a bad date are none of them", e.size() == 4,
			String.valueOf(e.size()));
		if (e.size() != 4) {
			return;
		}
		check("the first heading survives a byte-order mark and Windows line ends",
			e.get(0).date.equals("2026-12-09") && e.get(0).title.equals("The Ourania Altar"), e.get(0).key());
		check("an entry's lines join into one paragraph",
			e.get(0).body.equals("A new altar under the ruins of the Zamorak Magical Institute binds pure essence into random runes."),
			e.get(0).body);
		check("a heading straight after the text starts the next entry without a blank line",
			e.get(1).title.equals("Snakeskin, sacks and bracelets") && e.get(2).title.equals("The Champions' Challenge"), "");
		check("tabs become spaces and control characters go: the text is drawn, never obeyed",
			e.get(1).body.equals("Sew snakeskin armour from level 45."), e.get(1).body);
		check("text after a blank line and before the next heading belongs to nobody",
			e.get(2).body.equals("Larxus is taking challengers."), e.get(2).body);
		check("a heading with no text under it is still an entry", e.get(3).title.equals("A title with no text") && e.get(3).body.isEmpty(), "");
		check("dates show as the day and the month", e.get(0).shortDate().equals("9 Dec") && e.get(2).shortDate().equals("8 Dec"),
			e.get(0).shortDate());

		check("no text, empty text and a file of only comments are no notes, never an error",
			News.parse(null).isEmpty() && News.parse("").isEmpty() && News.parse("# nothing\n# yet\n").isEmpty(), "");
		check("a heading with no title is not an entry", News.parse("2026-12-09 | \nsome text\n").isEmpty(), "");

		StringBuilder many = new StringBuilder();
		for (int i = 0; i < 50; i++) {
			many.append("2026-12-09 | Entry ").append(i).append("\ntext\n\n");
		}
		check("at most " + News.MAX_ENTRIES + " entries are kept", News.parse(many.toString()).size() == News.MAX_ENTRIES, "");
		String longTitle = repeat("t", 200), longBody = repeat("word ", 400);
		News.Entry capped = News.parse("2026-12-09 | " + longTitle + "\n" + longBody + "\n").get(0);
		check("a long title and a long text are cut, with an ellipsis",
			capped.title.length() == News.MAX_TITLE && capped.title.endsWith("…")
				&& capped.body.length() <= News.MAX_BODY && capped.body.endsWith("…"),
			capped.title.length() + "/" + capped.body.length());
	}

	// ------------------------------------------------------------ what has been seen

	static void seen() throws Exception {
		List<News.Entry> e = News.parse(SAMPLE);
		List<String> none = Collections.emptyList();
		check("nothing seen: every entry is new", News.unseen(e, none) == 4, "");
		List<String> all = News.markSeen(none, e);
		check("after the panel opens, nothing is new", News.unseen(e, all) == 0, "");

		List<News.Entry> next = new ArrayList<News.Entry>();
		next.add(new News.Entry("2026-12-12", "Christmas", "Snow."));
		next.addAll(e);
		check("a note added on top is the one new one", News.unseen(next, all) == 1, "");

		List<News.Entry> retitled = new ArrayList<News.Entry>(e);
		retitled.set(2, new News.Entry("2026-12-08", "The Champions' Challenge (fixed typo)", "Larxus."));
		check("an old note with its title corrected does not come back as news", News.unseen(retitled, all) == 0, "");
		List<News.Entry> sameDay = new ArrayList<News.Entry>(e);
		sameDay.add(0, new News.Entry("2026-12-09", "One more on the same day", "x"));
		check("but one added on the newest day already seen does", News.unseen(sameDay, all) == 1, "");

		check("a new player (no seen file, no client yet) is shown nothing as new", News.fresh(e, false, false, none) == 0, "");
		check("a returning player on their first start with notes is shown all of them", News.fresh(e, false, true, none) == 4, "");
		check("and after that, only what they have not seen", News.fresh(next, true, true, all) == 1 && News.fresh(next, true, false, all) == 1, "");

		List<String> big = new ArrayList<String>();
		for (int i = 0; i < 300; i++) {
			big.add(String.format("2025-01-%02d|old %d", 1 + i % 28, i));
		}
		List<String> trimmed = News.markSeen(big, e);
		check("the seen list is kept to " + News.MAX_SEEN + ", and the newest are the ones kept",
			trimmed.size() == News.MAX_SEEN && trimmed.containsAll(News.markSeen(none, e)), String.valueOf(trimmed.size()));

		File dir = Files.createTempDirectory("newsseen").toFile();
		File file = new File(dir, "news.seen");
		check("no seen file reads as nothing seen", News.readSeen(file).isEmpty(), "");
		News.writeSeen(file, all);
		check("the seen file reads back as written", News.readSeen(file).equals(all), News.readSeen(file).toString());
	}

	// ------------------------------------------------------------ fetching

	static void fetching() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/news.txt", x -> reply(x, 200, SAMPLE.getBytes(StandardCharsets.UTF_8)));
		server.createContext("/missing", x -> reply(x, 404, "Not Found".getBytes(StandardCharsets.UTF_8)));
		server.createContext("/huge", x -> reply(x, 200, new byte[News.MAX_BYTES + 1]));
		server.start();
		try {
			String base = "http://127.0.0.1:" + server.getAddress().getPort();
			check("the notes are fetched as written", SAMPLE.equals(News.fetch(base + "/news.txt")), "");
			check("a missing file is no notes, not an error", News.fetch(base + "/missing") == null, "");
			check("a file far too big for notes is not read", News.fetch(base + "/huge") == null, "");
			check("nobody listening is no notes, not an error", News.fetch("http://127.0.0.1:1/news.txt") == null, "");
			check("the address is this repository's own news branch",
				News.URL_.equals("https://raw.githubusercontent.com/coreysho/DeathPlateau-Client/news/news.txt"), News.URL_);
		} finally {
			server.stop(0);
		}
		File dir = Files.createTempDirectory("newscache").toFile();
		File cache = new File(dir, "news.txt");
		check("no cached copy is null", News.cached(cache) == null, "");
		AtomicFile.write(cache, SAMPLE.getBytes(StandardCharsets.UTF_8), false);
		check("the cached copy reads back", SAMPLE.equals(News.cached(cache)), "");
	}

	static void reply(com.sun.net.httpserver.HttpExchange x, int code, byte[] body) throws java.io.IOException {
		x.sendResponseHeaders(code, body.length);
		try (OutputStream out = x.getResponseBody()) {
			out.write(body);
		}
	}

	// ------------------------------------------------------------ the window

	static void window() throws Exception {
		final List<News.Entry> entries = News.parse(SAMPLE);
		final AtomicInteger seenCalls = new AtomicInteger();
		final LauncherWindow[] w = new LauncherWindow[1];
		SwingUtilities.invokeAndWait(() -> {
			w[0] = new LauncherWindow("probe", "0", new LauncherNewsTest());
		});
		final LauncherWindow win = w[0];
		final JPanel face = face(win);

		onEdt(() -> {
			paint(face);
			check("with no notes there is no What's new link", ((Rectangle) get(win, "newsLinkBox")).isEmpty(), "");
			win.openNews();
			check("and the panel cannot be opened", !win.newsOpen(), "");

			win.setNews(entries, 2, seenCalls::incrementAndGet);
			paint(face);
			Rectangle link = (Rectangle) get(win, "newsLinkBox");
			check("with notes, the What's new link is under Play", !link.isEmpty() && link.y > 144 && link.y < 210, link.toString());
			check("setting the notes does not mark them seen: only opening the panel does", seenCalls.get() == 0, "");

			click(face, link.x + 6, link.y + link.height / 2);
			check("clicking What's new opens the panel", win.newsOpen(), "");
			check("...and marks the notes seen", seenCalls.get() == 1, String.valueOf(seenCalls.get()));

			paint(face);
			Rectangle play = (Rectangle) get(win, "playBox");
			int before = plays.get();
			click(face, play.x + play.width / 2, play.y + play.height / 2);
			check("Play, under the panel, does not answer a click while the panel is open", plays.get() == before, "");

			wheel(face, 1);
			paint(face);
			check("a list that fits does not scroll", (Integer) get(win, "newsScroll") == 0, String.valueOf(get(win, "newsScroll")));

			StringBuilder longer = new StringBuilder();
			for (int i = 0; i < 12; i++) {
				longer.append("2026-12-0").append(1 + i % 9).append(" | Update ").append(i)
					.append("\nSome text about update ").append(i).append(" that runs to a second line in the panel.\n\n");
			}
			win.setNews(News.parse(longer.toString()), 12, seenCalls::incrementAndGet);
			paint(face);
			int height = (Integer) get(win, "newsHeight");
			wheel(face, 1);
			paint(face);
			int scrolled = (Integer) get(win, "newsScroll");
			check("a long list scrolls with the wheel (it is " + height + "px tall)", scrolled > 0, String.valueOf(scrolled));
			wheel(face, 50);
			paint(face);
			int far = (Integer) get(win, "newsScroll");
			check("...and stops at the end of it, not past", far > scrolled && far < height, far + " of " + height);
			wheel(face, -100);
			paint(face);
			check("...and back to the top, not above it", (Integer) get(win, "newsScroll") == 0, "");
			win.setNews(entries, 2, seenCalls::incrementAndGet);
			paint(face);

			Rectangle close = (Rectangle) get(win, "newsCloseBox");
			click(face, close.x + close.width / 2, close.y + close.height / 2);
			check("Close shuts the panel", !win.newsOpen(), "");
			paint(face);
			click(face, play.x + play.width / 2, play.y + play.height / 2);
			check("and Play answers again", plays.get() == before + 1, "");

			win.openNews();
			check("opening it again marks the notes seen again (harmless, and the list may have grown)", seenCalls.get() == 2, "");
			check("it opens at the top of the list", (Integer) get(win, "newsScroll") == 0, "");
			win.frame().getRootPane().getActionMap().get("closeNews").actionPerformed(new ActionEvent(win, 0, "closeNews"));
			check("Escape closes it", !win.newsOpen(), "");

			win.setBusy("Downloading the game...");
			win.setProgress(450);
			win.openNews();
			paint(face);
			check("the panel can be open while the launcher works behind it", win.newsOpen(), "");
			win.closeNews();

			win.setNews(Collections.<News.Entry>emptyList(), 0, null);
			paint(face);
			check("notes taken away take the link with them", ((Rectangle) get(win, "newsLinkBox")).isEmpty(), "");

			// Long text must stay in its column: a title or a word wider than the panel is cut,
			// never drawn past the edge.
			win.setChoosing(null);
			win.setNews(Arrays.asList(new News.Entry("2026-12-09", repeat("W", 79), repeat("Wwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwwww ", 12))), 1, null);
			win.openNews();
			paint(face);
			check("a very long title and unbroken words paint without trouble", win.newsOpen(), "");
			win.dispose();
		});
	}

	// ------------------------------------------------------------ bits

	public void onPlay() {
		plays.incrementAndGet();
	}

	public void onDev() {
	}

	public void onDiscordSignIn() {
	}

	public void onDiscordCancel() {
	}

	public void onDiscordCode() {
	}

	public void onDiscordSignOut() {
	}

	static JPanel face(LauncherWindow win) {
		Container content = win.frame().getContentPane();
		for (Component c : content.getComponents()) {
			if (c instanceof JPanel && c.getClass().getName().endsWith("$Face")) {
				return (JPanel) c;
			}
		}
		throw new IllegalStateException("no Face in the launcher window");
	}

	static void paint(JPanel face) {
		BufferedImage img = new BufferedImage(Math.max(1, face.getWidth()), Math.max(1, face.getHeight()), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		face.paint(g);
		g.dispose();
	}

	static void wheel(JPanel face, int notches) {
		int step = notches < 0 ? -1 : 1;
		for (int i = 0; i < Math.abs(notches); i++) {
			face.dispatchEvent(new MouseWheelEvent(face, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), 0,
				400, 150, 0, false, MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, step));
		}
	}

	static void click(JPanel face, int x, int y) {
		long now = System.currentTimeMillis();
		face.dispatchEvent(new MouseEvent(face, MouseEvent.MOUSE_MOVED, now, 0, x, y, 0, false));
		face.dispatchEvent(new MouseEvent(face, MouseEvent.MOUSE_CLICKED, now, 0, x, y, 1, false, MouseEvent.BUTTON1));
	}

	static Object get(LauncherWindow win, String name) {
		try {
			Field f = LauncherWindow.class.getDeclaredField(name);
			f.setAccessible(true);
			return f.get(win);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("LauncherWindow has no field " + name + ": the test needs updating", e);
		}
	}

	interface Body {

		void run() throws Exception;
	}

	static void onEdt(Body body) throws Exception {
		final Exception[] thrown = new Exception[1];
		SwingUtilities.invokeAndWait(() -> {
			try {
				body.run();
			} catch (Exception e) {
				thrown[0] = e;
			}
		});
		if (thrown[0] != null) {
			throw thrown[0];
		}
	}

	static String repeat(String s, int n) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < n; i++) {
			b.append(s);
		}
		return b.toString();
	}

	static void check(String what, boolean pass, String detail) {
		if (pass) {
			ok++;
			System.out.println("ok    " + what);
		} else {
			bad++;
			System.out.println("FAIL  " + what + (detail.isEmpty() ? "" : " (" + detail + ")"));
		}
	}
}
