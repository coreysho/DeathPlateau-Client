/*
 * Headless test for the Fairy rings plugin.
 *
 * WHAT THIS GUARDS. The plugin turns a ring's dial by pressing its arrows, and nothing on screen
 * says it pressed the wrong ones: a left arrow taken for a right, a dial counted alphabetically
 * instead of in turning order, a second click sent while the first is still turning - each leaves
 * the dial on a plausible code that goes somewhere else, and the player pulls the lever anyway.
 *
 * So the dial is a model with no client under it (FairyRingDial), checked against a copy of the
 * server's own turning rule for every code from every starting code; the page is checked with a
 * recorder in place of the client's button; the three PluginContext methods it rests on are
 * checked against a hand-built window; and the generated table is checked against the content.
 */
package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigList;

public class FairyRingsTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String why) {
		System.out.println("  skip " + why);
		skips++;
	}

	public static void main(String[] args) {
		System.out.println("1. the table");
		table();
		System.out.println();
		System.out.println("2. reading the dial");
		reading();
		System.out.println();
		System.out.println("3. turning it");
		turning();
		System.out.println();
		System.out.println("4. searching");
		searching();
		System.out.println();
		System.out.println("5. one dial at a time");
		pacing();
		System.out.println();
		System.out.println("6. the page");
		page();
		System.out.println();
		System.out.println("7. the window, through the client");
		window();
		System.out.println();
		System.out.println("8. against the content");
		content();
		System.out.println();
		if (fails == 0) {
			System.out.println("ALL PASS" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		} else {
			System.out.println(fails + " FAILED");
		}
		System.exit(fails == 0 ? 0 : 1);
	}

	/**
	 * The server's turn, copied from [label,fairy_ring_turn] (fairy_rings.rs2:173-181): the stored
	 * index plus the change, wrapping 3 -> 0 and 0 -> 3. Which arrow is which comes from the six
	 * [if_button] lines under it: left is -1, right is +1.
	 */
	static String serverPress(String code, int com) {
		char[] letters = code.toCharArray();
		for (int dial = 0; dial < 3; dial++) {
			int change = com == FairyRingCodes.LEFT[dial] ? -1 : com == FairyRingCodes.RIGHT[dial] ? 1 : 0;
			if (change == 0) {
				continue;
			}
			String order = FairyRingCodes.DIALS[dial];
			int next = order.indexOf(letters[dial]) + change;
			if (next > 3) {
				next = 0;
			} else if (next < 0) {
				next = 3;
			}
			letters[dial] = order.charAt(next);
			return new String(letters);
		}
		throw new IllegalStateException("not an arrow: " + com);
	}

	static List<String> everyCode() {
		List<String> out = new ArrayList<String>();
		for (char a : FairyRingCodes.DIALS[0].toCharArray()) {
			for (char b : FairyRingCodes.DIALS[1].toCharArray()) {
				for (char c : FairyRingCodes.DIALS[2].toCharArray()) {
					out.add("" + a + b + c);
				}
			}
		}
		return out;
	}

	static void table() {
		check(FairyRingCodes.CODE.length == 30, "thirty codes go somewhere");
		check(FairyRingCodes.PLACE.length == 30 && FairyRingCodes.NEEDS.length == 30, "each with a place and a gate");
		boolean sorted = true;
		for (int i = 1; i < FairyRingCodes.CODE.length; i++) {
			sorted &= FairyRingCodes.CODE[i - 1].compareTo(FairyRingCodes.CODE[i]) < 0;
		}
		check(sorted, "in code order, each once, as RuneLite lists them");
		check(FairyRingCodes.DIALS[0].equals("ADCB") && FairyRingCodes.DIALS[1].equals("ILKJ")
			&& FairyRingCodes.DIALS[2].equals("PSRQ"), "the dials turn A D C B / I L K J / P S R Q, not alphabetically");
		check(FairyRingDial.destination("BKS").equals("Zanaris"), "BKS is Zanaris");
		check(FairyRingDial.destination("DKR").equals("Edgeville"), "DKR is Edgeville");
		check(FairyRingDial.destination("DLS").equals("Myreque's cave (needs In Search of the Myreque)"),
			"DLS says what it needs");
		check(FairyRingDial.destination("AIP").equals("Nothing happens"), "a code that goes nowhere says the game's own words");
		check(FairyRingDial.destination(null).equals(""), "no code, no words");
	}

	static void reading() {
		check("BKS".equals(FairyRingDial.code("B", "K", "S")), "three letters are a code");
		check("BKS".equals(FairyRingDial.code("b", " k", "s ")), "whatever their case and spacing");
		check(FairyRingDial.code("I", "K", "S") == null, "a letter the first dial does not carry is no code");
		check(FairyRingDial.code("B", "K", null) == null, "nor is a missing one");
		check(FairyRingDial.code("B", "KS", "S") == null, "nor two letters in one place");
		check(FairyRingDial.letterIndex(0, "D") == 1 && FairyRingDial.letterIndex(2, "Q") == 3,
			"a letter's place is its turning order");
	}

	static void turning() {
		int[] p = FairyRingDial.presses("AIP", "BKS");
		check(p != null && p.length == 4, "AIP to BKS is four presses");
		check(p != null && p.length == 4 && p[0] == FairyRingCodes.LEFT[0] && p[1] == FairyRingCodes.RIGHT[1]
			&& p[2] == FairyRingCodes.RIGHT[1] && p[3] == FairyRingCodes.RIGHT[2],
			"A back to B, I on two to K, P on one to S");
		check(FairyRingDial.presses("BKS", "BKS").length == 0, "already there is no presses");
		check(FairyRingDial.presses("XKS", "BKS") == null, "an unreadable dial is not turned");

		int wrong = 0;
		int most = 0;
		int mostDial = 0;
		for (String from : everyCode()) {
			for (String to : FairyRingCodes.CODE) {
				int[] presses = FairyRingDial.presses(from, to);
				String at = from;
				int[] perDial = new int[3];
				for (int com : presses) {
					at = serverPress(at, com);
					for (int d = 0; d < 3; d++) {
						if (com == FairyRingCodes.LEFT[d] || com == FairyRingCodes.RIGHT[d]) {
							perDial[d]++;
						}
					}
				}
				if (!at.equals(to)) {
					wrong++;
				}
				most = Math.max(most, presses.length);
				for (int d = 0; d < 3; d++) {
					mostDial = Math.max(mostDial, perDial[d]);
				}
			}
		}
		check(wrong == 0, "from every one of the 64 codes, the presses land on each of the 30 (by the server's own turn)");
		check(most <= 6 && mostDial <= 2, "never more than two presses a dial, six in all");

		boolean noLever = true;
		for (String from : everyCode()) {
			for (String to : FairyRingCodes.CODE) {
				for (int com : FairyRingDial.presses(from, to)) {
					noLever &= com != FairyRingCodes.ENTER;
				}
			}
		}
		check(noLever, "the lever is never one of them");
	}

	static void searching() {
		check(FairyRingDial.search("").size() == 30, "an empty search shows every code");
		check(FairyRingDial.search("zan").size() == 1 && FairyRingCodes.CODE[FairyRingDial.search("zan").get(0)].equals("BKS"),
			"part of a place finds its code");
		check(FairyRingDial.search("EDGE").size() == 1, "without caring about case");
		check(FairyRingDial.search("bks").size() == 1, "a code finds itself");
		check(FairyRingDial.search("b k s").size() == 1, "with RuneLite's spaces taken out");
		// "in search", not "myreque": the place is "Myreque's cave" too, so that word would be
		// found without the gate ever being read.
		check(FairyRingDial.search("in search").size() == 1
			&& FairyRingCodes.CODE[FairyRingDial.search("in search").get(0)].equals("DLS"),
			"what a code needs is searchable too");
		check(FairyRingDial.search("zzz").isEmpty(), "nothing finds nothing");
		check(FairyRingDial.search("dl").size() == 3, "a partial code finds DLQ, DLR and DLS");
	}

	static void pacing() {
		FairyRingDial d = new FairyRingDial();
		int[] first = d.request("AIP", "BKS");
		check(first != null && first.length == 4 && "BKS".equals(d.pending), "a dial goes out and is waited on");
		check(d.request("AIP", "DKR") == null && "DKR".equals(d.queued),
			"a second one while the first is turning waits, rather than counting from stale letters");
		check(d.tick("AIP") == null, "the letters have not caught up yet: nothing more is sent");
		int[] next = d.tick("BKS");
		check(next != null && "DKR".equals(d.pending), "once they show BKS, the queued one goes");
		String at = "BKS";
		for (int com : next) {
			at = serverPress(at, com);
		}
		check(at.equals("DKR"), "counted from BKS, where the dial now is");
		check(d.tick("DKR") == null && d.pending == null, "and when it lands, nothing is waiting");

		FairyRingDial lost = new FairyRingDial();
		lost.request("AIP", "BKS");
		for (int i = 0; i < FairyRingDial.TIMEOUT; i++) {
			lost.tick("AIP");
		}
		check("BKS".equals(lost.pending), "a dial that has not shown yet is still waited on");
		lost.tick("AIP");
		check(lost.pending == null, "but not for ever - a lost press frees the dial");

		FairyRingDial same = new FairyRingDial();
		check(same.request("BKS", "BKS") == null && same.pending == null, "dialling where it already is sends nothing");
		check(same.request("AIP", "AIP") == null, "nor does a code that goes nowhere");
	}

	static final class Recorder implements FairyRingsPlugin.Buttons {
		final List<Integer> pressed = new ArrayList<Integer>();
		boolean refuse;

		public boolean press(int comId) {
			if (this.refuse) {
				return false;
			}
			this.pressed.add(comId);
			return true;
		}
	}

	static int row(ConfigList page, String code) {
		for (int i = 0; i < page.size(); i++) {
			if (code.equals(page.label(i))) {
				return i;
			}
		}
		return -1;
	}

	static void page() {
		FairyRingsPlugin p = new FairyRingsPlugin();
		Recorder rec = new Recorder();
		p.buttons = rec;
		ConfigList page = p.page;
		check(page.size() == 30, "the page lists every code");
		check(page.label(row(page, "BKS")).equals("BKS") && page.detail(row(page, "BKS")).equals("Zanaris"),
			"a row is the code and where it goes");
		check(page.action(row(page, "BKS")) == null, "with the dial closed there is nothing to press");
		check(page.searchAsYouType() && page.searchHint() != null, "the search runs as you type");

		check(p.update(true, "A", "I", "P"), "the dial opening opens the page");
		check(!p.update(true, "A", "I", "P"), "once, not every tick it stays open");
		check("Dial".equals(page.action(row(page, "BKS"))), "with it open, a row can be dialled");
		page.onAction(row(page, "BKS"));
		String at = "AIP";
		for (int com : rec.pressed) {
			at = serverPress(at, com);
		}
		check(at.equals("BKS"), "pressing Dial sends the arrows that turn AIP to BKS");
		int sent = rec.pressed.size();
		page.onAction(row(page, "BKS"));
		check(rec.pressed.size() == sent, "pressing it again before the letters move sends nothing more");

		p.update(true, "B", "K", "S");
		check("On the dial".equals(page.value(row(page, "BKS"))) && page.action(row(page, "BKS")) == null,
			"the code on the dial is marked, with nothing to press");
		check(page.value(row(page, "DKR")) == null, "and no other row is");

		p.update(false, null, null, null);
		check(p.current == null && page.action(row(page, "DKR")) == null, "closing the dial forgets it");
		p.autoOpen = false;
		check(!p.update(true, "A", "I", "P"), "with the setting off, the page stays where it is");

		rec.refuse = true;
		page.onAction(row(page, "DKR"));
		check(p.dial.pending == null, "a press the client would not send frees the dial rather than waiting on it");
		rec.refuse = false;

		page.onSearch("edge");
		check(page.size() == 1 && page.label(0).equals("DKR"), "a search narrows the page");
		page.onSearch("nowhere at all");
		check(page.size() == 0 && page.emptyMessage().indexOf("nowhere at all") >= 0, "and says what found nothing");
		page.onSearch("");
		check(page.size() == 30, "and an empty one shows them all again");

		// The box hearing every keystroke is Swing, which no run here drives; the two lines it
		// rests on are read out of the source instead.
		String panel = read("src/main/java/jagex2/client/plugin/ui/PanelPage.java");
		check(panel.indexOf("if (shown != null && shown.searchAsYouType) {\n\t\t\t\t\tPanelPage.this.runSearch(") >= 0,
			"the page searches on a keystroke only for a page that asked to");
		check(panel.indexOf("&& !(shown.searchAsYouType && this.search.isFocusOwner())") >= 0,
			"and does not write the plugin's lagging text back over what is being typed");
		String manager = read("src/main/java/jagex2/client/plugin/PluginManager.java");
		check(manager.indexOf("this.searchAsYouType = hint != null && panel.list.searchAsYouType();") >= 0,
			"the snapshot carries the plugin's answer, read on the game thread");
		check(new ConfigList() {
			public int size() {
				return 0;
			}

			public String label(int index) {
				return null;
			}
		}.searchAsYouType() == false, "and a page that says nothing still searches on Enter, as the hiscores do");
	}

	static String read(String rel) {
		try {
			byte[] bytes = java.nio.file.Files.readAllBytes(
				java.nio.file.Paths.get(System.getProperty("dp.root", "."), rel));
			return new String(bytes, "UTF-8").replace("\r\n", "\n");
		} catch (Throwable missing) {
			return "";
		}
	}

	/** The client half: a hand-built window and the three PluginContext methods that read it. */
	static void window() {
		jagex2.client.Client client;
		try {
			client = new jagex2.client.Client();
		} catch (Throwable noDisplay) {
			skip("needs a display to build a Client - run under xvfb-run");
			return;
		}
		jagex2.client.plugin.PluginContext ctx;
		try {
			java.lang.reflect.Constructor<jagex2.client.plugin.PluginContext> make =
				jagex2.client.plugin.PluginContext.class.getDeclaredConstructor(jagex2.client.Client.class);
			make.setAccessible(true);
			ctx = make.newInstance(client);
		} catch (Throwable error) {
			check(false, "cannot build a PluginContext: " + error);
			return;
		}
		// The real dial's ids: clickComponent presses its arrows and nothing else (DeathPlateau-Bugs#201).
		int win = FairyRingCodes.WINDOW;
		int letter = FairyRingCodes.LETTER[0];
		int arrow = FairyRingCodes.LEFT[0];
		int right = FairyRingCodes.RIGHT[2];
		int coded = FairyRingCodes.LEFT[1];
		int lever = FairyRingCodes.ENTER;
		int other = 100; // an ordinary button of the same window that is not an arrow
		int notButton = FairyRingCodes.RIGHT[0]; // an arrow's id, in the window, that is not a button
		int bankWin = 200;
		int bankButton = 201; // an ordinary button of some other window, open
		int elsewhere = FairyRingCodes.RIGHT[1]; // an arrow, but not placed in the open window
		jagex2.config.Component.types = new jagex2.config.Component[FairyRingCodes.ENTER + 1];
		jagex2.config.Component.data = new byte[FairyRingCodes.ENTER + 1][];
		jagex2.config.Component root = com(win, 0, 0);
		root.children = new int[] { letter, arrow, right, coded, lever, other, notButton };
		root.childX = new int[] { 132, 89, 300, 10, 200, 20, 150 };
		root.childY = new int[] { 97, 196, 196, 10, 250, 20, 196 };
		com(letter, 4, 0).text = "D";
		com(arrow, 5, 1);
		com(right, 5, 1);
		com(coded, 5, 1).clientCode = 7;
		com(lever, 5, 1);
		com(other, 5, 1);
		com(notButton, 5, 0);
		com(elsewhere, 5, 1);
		jagex2.config.Component bank = com(bankWin, 0, 0);
		bank.children = new int[] { bankButton };
		bank.childX = new int[] { 50 };
		bank.childY = new int[] { 50 };
		com(bankButton, 5, 1);
		jagex2.config.Component.types[letter].width = 9;
		jagex2.config.Component.types[letter].height = 17;

		check(ctx.getComponentText(letter) == null, "with nothing open, no component has text");
		client.viewportInterfaceId = win;
		check("D".equals(ctx.getComponentText(letter)), "a letter of the open window reads as the server wrote it");
		check(ctx.getComponentText(elsewhere) == null, "a component of some other window does not");
		int[] b = ctx.getComponentBounds(letter);
		check(b != null && b[0] == 132 && b[1] == 97 && b[2] == 9 && b[3] == 17, "and its bounds are where the window puts it");

		check(!ctx.clickComponent(arrow), "logged out, nothing is pressed");
		client.ingame = true;
		jagex2.client.Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		jagex2.io.Packet out = new jagex2.io.Packet(new byte[64]);
		out.field1284 = new jagex2.io.Isaac(new int[4]);
		client.out = out;
		jagex2.io.Isaac twin = new jagex2.io.Isaac(new int[4]);
		check(ctx.clickComponent(arrow), "an arrow of the open window is pressed");
		check(out.pos == 3 && (out.data[0] & 0xFF) == ((79 + twin.nextInt()) & 0xFF)
			&& ((out.data[1] & 0xFF) << 8 | (out.data[2] & 0xFF)) == arrow,
			"as IF_BUTTON (79) and its id - the packet a mouse click sends");
		check(ctx.clickComponent(right) && out.pos == 6, "and so is a right arrow, on the third dial");
		twin.nextInt();
		check(!ctx.clickComponent(letter), "a component that is not a button is not");
		check(!ctx.clickComponent(notButton), "even with an arrow's id");
		check(!ctx.clickComponent(coded), "nor a button the client handles itself");
		check(!ctx.clickComponent(elsewhere), "nor one in a window that is not open");
		check(!ctx.clickComponent(lever), "nor the lever: travelling is the player's own click");
		check(!ctx.clickComponent(other), "nor any other ordinary button of the dial window");
		check(out.pos == 6, "and none of those wrote a byte");
		client.viewportInterfaceId = bankWin;
		check(!ctx.clickComponent(bankButton), "nor an ordinary button of some other open window - the bot hook that was");
		check(out.pos == 6, "which wrote nothing either");
		client.viewportInterfaceId = -1;
		check(!ctx.clickComponent(arrow), "once the window closes, its arrow cannot be pressed either");
		jagex2.client.Client.localPlayer = null;
	}

	static jagex2.config.Component com(int id, int type, int buttonType) {
		jagex2.config.Component c = new jagex2.config.Component();
		c.id = id;
		c.type = type;
		c.buttonType = buttonType;
		jagex2.config.Component.types[id] = c;
		jagex2.config.Component.data[id] = new byte[0];
		return c;
	}

	static void content() {
		String root = System.getProperty("dp.root", ".");
		String named = System.getProperty("dp.content", "");
		java.io.File dir = named.length() > 0 ? new java.io.File(named)
			: new java.io.File(new java.io.File(root).getAbsoluteFile().getParentFile(), "DeathPlateau-Content");
		if (!dir.isDirectory()) {
			skip("no content repo beside this one, so the table cannot be checked against it");
			return;
		}
		String out = null;
		int code = -1;
		for (String python : new String[] { "python3", "python" }) {
			try {
				ProcessBuilder pb = new ProcessBuilder(python, "tools/fairyrings/make_codes.py",
					"--check", "--content", dir.getAbsolutePath());
				pb.directory(new java.io.File(root));
				pb.redirectErrorStream(true);
				Process p = pb.start();
				java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
				byte[] buf = new byte[4096];
				int n;
				while ((n = p.getInputStream().read(buf)) > 0) {
					bytes.write(buf, 0, n);
				}
				code = p.waitFor();
				out = new String(bytes.toByteArray(), "UTF-8").trim();
				if (out.indexOf("make_codes") >= 0) {
					break;
				}
			} catch (Throwable notThere) {
				out = null;
			}
		}
		if (out == null || out.indexOf("make_codes") < 0) {
			skip("no python to run the generator with");
			return;
		}
		check(code == 0, "FairyRingCodes matches the content (" + out + ")");
	}
}
