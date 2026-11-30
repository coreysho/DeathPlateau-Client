/*
 * Headless test for the Attack Styles plugin.
 *
 * WHAT THIS GUARDS. The box is a sentence the player believes: "Aggressive (Strength)" means the
 * next hit is Strength experience. It is wrong in quiet ways - a style named off its button
 * rather than what the server awards (the salamander's "Flare" is Rapid, not Accurate), a
 * longrange style that forgets it trains Defence, a warning that misses one skill of two, a
 * "Remove warned styles" that leaves a button clickable under the gap it drew. Each still draws a
 * tidy box. So the table is checked against the content (the generator again, with --check), the
 * words and the warnings are checked as plain logic, and where a Client can be built, the whole
 * path is run: a combat tab and a style varp in the client, the box drawn, the button the plugin
 * hid neither drawn nor offered on the menu, and all of it back when the plugin stops.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.Arrays;

import jagex2.client.Client;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;
import jagex2.graphics.Pix2D;

public class AttackStylesTest {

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

	/** A tab's row in the table by its .if name, as the generated comments give it. */
	static int tab(int interfaceId) {
		return AttackStyleTable.indexOf(interfaceId);
	}

	// The content's interface ids (pack/interface.pack), checked against it in section 6.
	static final int HACKSWORD = 2423;
	static final int WHIP = 12290;
	static final int BOW = 1764;
	static final int STAFF = 328;
	static final int SALAMANDER = 29578;
	static final int UNARMED = 5855;
	static final int SPEAR = 4679;
	static final int POWERED_STAFF = 21856;

	static String say(int interfaceId, int mode) {
		return AttackStylesPlugin.text(AttackStylesPlugin.style(tab(interfaceId), mode));
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the table");
		table();
		System.out.println();
		System.out.println("2. what the box says");
		words();
		System.out.println();
		System.out.println("3. the warnings");
		warnings();
		System.out.println();
		System.out.println("4. what comes off the tab");
		hiding();
		System.out.println();
		System.out.println("5. in a client");
		inAClient();
		System.out.println();
		System.out.println("6. against the content");
		content();
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed" + (skips > 0 ? " (" + skips + " skipped)" : ""));
		System.exit(0);
	}

	// ------------------------------------------------------------------ 1

	static void table() {
		int n = AttackStyleTable.TAB.length;
		check(n >= 19 && AttackStyleTable.STYLE.length == n && AttackStyleTable.BUTTON.length == n
			&& AttackStyleTable.PARTS.length == n && AttackStyleTable.AUTO_RETALIATE.length == n,
			"every column has a row for every combat tab (" + n + ")");
		boolean shapes = true;
		boolean buttonFirst = true;
		boolean disjoint = true;
		for (int t = 0; t < n; t++) {
			shapes &= AttackStyleTable.BUTTON[t].length == AttackStyleTable.STYLE[t].length
				&& AttackStyleTable.PARTS[t].length == AttackStyleTable.STYLE[t].length;
			java.util.Set<Integer> seen = new java.util.HashSet<Integer>();
			for (int m = 0; m < AttackStyleTable.PARTS[t].length; m++) {
				buttonFirst &= AttackStyleTable.PARTS[t][m].length >= 2;
				for (int id : AttackStyleTable.PARTS[t][m]) {
					disjoint &= seen.add(id);
				}
			}
			for (int id : AttackStyleTable.AUTO_RETALIATE[t]) {
				disjoint &= seen.add(id);
			}
		}
		check(shapes, "each tab has a button word and a set of parts for every mode");
		check(buttonFirst, "...and every button is drawn with something besides itself (its icon, its caption)");
		check(disjoint, "no component is part of two buttons, or of a button and Auto Retaliate");
		check(tab(HACKSWORD) >= 0 && tab(1) < 0, "the scimitar's tab is a combat tab, and an id that is not is not");
		check(AttackStyleTable.VARP_COM_MODE == 43, "the style is varp 43, com_mode");
		check(AttackStyleTable.STYLE_NAME.length == 9 && AttackStyleTable.STYLE_SKILLS.length == 9,
			"nine damagestyles, each named and each with its skills");
		boolean noHitpoints = true;
		for (String skill : AttackStyleTable.SKILL_NAMES) {
			noHitpoints &= !skill.equalsIgnoreCase("hitpoints");
		}
		check(noHitpoints && AttackStyleTable.SKILL_NAMES.length == 5,
			"the skills are the five you can be warned about, and Hitpoints is not one of them");
		check(Arrays.equals(AttackStyleTable.BUTTON[tab(HACKSWORD)], new String[] { "Chop", "Slash", "Lunge", "Block" }),
			"the scimitar's buttons are Chop, Slash, Lunge and Block, in %com_mode order");
		check(AttackStyleTable.STYLE[tab(STAFF)].length == 5, "a staff has five modes: three swings and the two Spell boxes");
	}

	// ------------------------------------------------------------------ 2

	static void words() {
		check("Accurate (Attack)".equals(say(HACKSWORD, 0)), "a scimitar's Chop is Accurate (Attack) (" + say(HACKSWORD, 0) + ")");
		check("Aggressive (Strength)".equals(say(HACKSWORD, 1)), "its Slash is Aggressive (Strength) (" + say(HACKSWORD, 1) + ")");
		check("Controlled (Shared)".equals(say(HACKSWORD, 2)), "its Lunge is Controlled (Shared) (" + say(HACKSWORD, 2) + ")");
		check("Defensive (Defence)".equals(say(HACKSWORD, 3)), "its Block is Defensive (Defence) (" + say(HACKSWORD, 3) + ")");
		check("Controlled (Shared)".equals(say(WHIP, 1)), "a whip's Lash is Controlled (" + say(WHIP, 1) + ")");
		check("Controlled (Shared)".equals(say(SPEAR, 0)) && "Controlled (Shared)".equals(say(SPEAR, 2)),
			"a spear's first three are all Controlled");
		check("Accurate (Ranged)".equals(say(BOW, 0)), "a bow's Accurate trains Ranged, not Attack (" + say(BOW, 0) + ")");
		check("Rapid (Ranged)".equals(say(BOW, 1)), "Rapid (Ranged) (" + say(BOW, 1) + ")");
		check("Longrange (Ranged and Defence)".equals(say(BOW, 2)), "Longrange (Ranged and Defence) (" + say(BOW, 2) + ")");
		check("Casting (Magic)".equals(say(STAFF, 3)), "a staff's first Spell box is Casting (Magic) (" + say(STAFF, 3) + ")");
		check("Defensive casting (Magic and Defence)".equals(say(STAFF, 4)),
			"its second is Defensive casting (Magic and Defence) (" + say(STAFF, 4) + ")");
		check("Rapid (Ranged)".equals(say(SALAMANDER, 1)),
			"a salamander's Flare says what it trains, Rapid (Ranged), not its button's word (" + say(SALAMANDER, 1) + ")");
		check("Aggressive (Strength)".equals(say(SALAMANDER, 0)) && "Casting (Magic)".equals(say(SALAMANDER, 2)),
			"...Scorch Aggressive and Blaze Casting");
		check("Defensive casting (Magic and Defence)".equals(say(POWERED_STAFF, 2)),
			"a trident's third button casts defensively");
		check("Accurate (Attack)".equals(say(UNARMED, 0)), "bare hands Punch for Attack");
		check(say(HACKSWORD, 4) == null && say(HACKSWORD, -1) == null && say(1, 0) == null,
			"a mode the tab has no button for, or a tab that is not a combat tab, says nothing");
		boolean noHp = true;
		for (int s = 0; s < AttackStyleTable.STYLE_NAME.length; s++) {
			noHp &= AttackStylesPlugin.text(s).indexOf("Hitpoints") < 0;
		}
		check(noHp, "no style's words mention Hitpoints, which every style trains");
	}

	// ------------------------------------------------------------------ 3

	static AttackStylesPlugin fresh() {
		return new AttackStylesPlugin();
	}

	static void warnings() {
		AttackStylesPlugin p = fresh();
		check(p.alwaysShowStyle && !p.warnForAttack && !p.warnForDefence && !p.removeWarnedStyles && !p.hideAutoRetaliate,
			"RuneLite's defaults: always show the style, warn about nothing, hide nothing");
		int longrange = AttackStylesPlugin.style(tab(BOW), 2);
		int controlled = AttackStylesPlugin.style(tab(HACKSWORD), 2);
		int defensiveCast = AttackStylesPlugin.style(tab(STAFF), 4);
		check(!p.warned(longrange) && !p.warned(controlled), "nothing ticked, nothing warned");
		p.warnForDefence = true;
		check(p.warned(longrange), "Warn for Defence warns about Longrange, which trains Defence second");
		check(p.warned(defensiveCast), "...and about Defensive casting");
		check(p.warned(controlled), "...and about Controlled, which shares it");
		check(!p.warned(AttackStylesPlugin.style(tab(BOW), 1)), "...but not about Rapid");
		p.warnForDefence = false;
		p.warnForStrength = true;
		check(p.warned(AttackStylesPlugin.style(tab(HACKSWORD), 1)) && p.warned(controlled)
			&& !p.warned(AttackStylesPlugin.style(tab(HACKSWORD), 0)),
			"Warn for Strength: Aggressive and Controlled, not Accurate");
		p.warnForStrength = false;
		p.warnForAttack = true;
		check(p.warned(AttackStylesPlugin.style(tab(HACKSWORD), 0)) && !p.warned(AttackStylesPlugin.style(tab(BOW), 0)),
			"Warn for Attack: a scimitar's Accurate, not a bow's");
		p.warnForAttack = false;
		p.warnForRanged = true;
		check(p.warned(AttackStylesPlugin.style(tab(BOW), 0)) && p.warned(longrange), "Warn for Ranged: every bow style");
		p.warnForRanged = false;
		p.warnForMagic = true;
		check(p.warned(defensiveCast) && p.warned(AttackStylesPlugin.style(tab(STAFF), 3))
			&& !p.warned(AttackStylesPlugin.style(tab(STAFF), 0)),
			"Warn for Magic: both Spell boxes, not Bash");
		check(!p.warned(-1) && !p.warned(99), "no style, no warning");
	}

	// ------------------------------------------------------------------ 4

	static boolean contains(int[] ids, int id) {
		if (ids == null) {
			return false;
		}
		for (int i : ids) {
			if (i == id) {
				return true;
			}
		}
		return false;
	}

	static void hiding() {
		AttackStylesPlugin p = fresh();
		int t = tab(HACKSWORD);
		check(p.hidden(t) == null, "nothing ticked: nothing comes off");
		p.warnForAttack = true;
		check(p.hidden(t) == null, "warned but Remove warned styles off: still nothing");
		p.removeWarnedStyles = true;
		int[] hidden = p.hidden(t);
		int[][] parts = AttackStyleTable.PARTS[t];
		boolean chop = true;
		boolean lunge = true;
		for (int id : parts[0]) {
			chop &= contains(hidden, id);
		}
		for (int id : parts[2]) {
			lunge &= contains(hidden, id);
		}
		check(chop, "Warn for Attack takes Chop off, button, icon and caption");
		check(lunge, "...and Lunge, which is Controlled and trains Attack too");
		check(!contains(hidden, parts[1][0]) && !contains(hidden, parts[3][0]), "...but leaves Slash and Block");
		check(!contains(hidden, AttackStyleTable.AUTO_RETALIATE[t][0]), "...and Auto Retaliate");
		p.hideAutoRetaliate = true;
		hidden = p.hidden(t);
		boolean all = true;
		for (int id : AttackStyleTable.AUTO_RETALIATE[t]) {
			all &= contains(hidden, id);
		}
		check(all, "Hide auto retaliate takes the button and its words off");
		check(p.hidden(-1) == null, "no combat tab, nothing to hide");
		int before = p.hiddenKey(t);
		p.removeWarnedStyles = false;
		check(p.hiddenKey(t) != before, "turning Remove warned styles off changes what the frame check looks at");
		p.removeWarnedStyles = true;
		p.warnForMagic = true;
		check(p.hiddenKey(t) != before, "...and so does ticking another skill");
		check(p.hiddenKey(tab(BOW)) != p.hiddenKey(t), "...and so does the tab changing");
	}

	// ------------------------------------------------------------------ 5

	static Client client;
	static PluginManager manager;

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		int t = tab(HACKSWORD);
		int chop = AttackStyleTable.PARTS[t][0][0];
		int slash = AttackStyleTable.PARTS[t][1][0];
		interfaces(chop, slash);
		client.tabInterfaceId[0] = HACKSWORD;
		client.tabInterfaceId[3] = 3213;
		client.varps[AttackStyleTable.VARP_COM_MODE] = 2;

		manager = new PluginManager(client, new TestFont(java.awt.Font.PLAIN, 11), new TestFont(java.awt.Font.PLAIN, 12),
			new TestFont(java.awt.Font.BOLD, 12));
		manager.reload();
		client.plugins = manager;
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("attack-styles")) {
				entry = e;
				startedOn = e.isEnabled();
			}
			if (e.isEnabled()) {
				manager.setEnabled(e, false);
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn, "and starts switched off");
		manager.setEnabled(entry, true);
		AttackStylesPlugin p = (AttackStylesPlugin) plugin(entry);
		PluginContext ctx = context();
		check(ctx.getTabInterfaceId(0) == HACKSWORD && ctx.getTabInterfaceId(3) == 3213,
			"getTabInterfaceId: what each side tab shows (" + ctx.getTabInterfaceId(0) + ", " + ctx.getTabInterfaceId(3) + ")");
		check(ctx.getTabInterfaceId(-1) == -1 && ctx.getTabInterfaceId(99) == -1, "...and -1 for a tab that is not there");

		check("Controlled (Shared)".equals(p.shown()), "a scimitar on mode 2: the box says Controlled (Shared) (" + p.shown() + ")");
		int[] white = render();
		check(count(white, AttackStylesPlugin.WHITE) > 20 && count(white, AttackStylesPlugin.RED) == 0,
			"...in white (" + count(white, AttackStylesPlugin.WHITE) + " white pixels)");
		int[] box = bounds(white, SkillingBox.BORDER_OUTER);
		check(box != null && box[2] > 512 - 20 && box[3] > 334 - 20,
			"...in the bottom right of the game view, as RuneLite's sits above the chatbox (" + Arrays.toString(box) + ")");

		p.warnForAttack = true;
		int[] red = render();
		check(count(red, AttackStylesPlugin.RED) > 20, "Warn for Attack: the same box in red (" + count(red, AttackStylesPlugin.RED) + ")");
		p.alwaysShowStyle = false;
		check(p.shown() != null, "Always show style off still shows a warned style");
		p.warnForAttack = false;
		check(p.shown() == null && count(render(), 0xFFFFFF) == 0, "...and nothing at all for one that is not warned");
		p.alwaysShowStyle = true;

		client.varps[AttackStyleTable.VARP_COM_MODE] = 1;
		check("Aggressive (Strength)".equals(p.shown()), "the server moves the varp to 1: Aggressive (Strength)");
		client.tabInterfaceId[0] = BOW;
		check("Rapid (Ranged)".equals(p.shown()), "a bow put in the tab instead: Rapid (Ranged) (" + p.shown() + ")");
		client.tabInterfaceId[0] = 3213;
		check(p.shown() == null, "a tab that is not a combat tab: no box");
		client.tabInterfaceId[0] = HACKSWORD;

		// REMOVE WARNED STYLES, in the client: the button is not drawn and not on the menu.
		check(menuOffers(chop, "Chop"), "before: the client offers Chop on the menu");
		check(drawn(chop), "...and draws it");
		p.warnForAttack = true;
		p.removeWarnedStyles = true;
		client.redrawSidebar = false;
		manager.onClientTick(1);
		check(manager.isComponentHidden(chop) && !manager.isComponentHidden(slash), "warned and removed: Chop is hidden, Slash is not");
		check(client.redrawSidebar, "...and the sidebar is asked to repaint, so it goes at once");
		check(!menuOffers(chop, "Chop"), "the client offers no Chop on the menu");
		check(!drawn(chop), "...and does not draw it");
		check(menuOffers(slash, "Slash") && drawn(slash), "Slash beside it is still drawn and offered");
		p.removeWarnedStyles = false;
		manager.onClientTick(2);
		check(!manager.isComponentHidden(chop), "Remove warned styles off: Chop is back at once");
		p.removeWarnedStyles = true;
		manager.onClientTick(3);
		check(manager.isComponentHidden(chop), "on again: gone again");
		client.redrawSidebar = false;
		manager.setEnabled(entry, false);
		check(!manager.isComponentHidden(chop) && menuOffers(chop, "Chop") && drawn(chop),
			"the plugin off: Chop is back, drawn and offered");
		check(client.redrawSidebar, "...and the sidebar repainted to show it");
		manager.setEnabled(entry, true);
		check(!manager.isComponentHidden(chop), "on again, nothing is hidden before it has looked at the tab");
		manager.onClientTick(4);
		check(manager.isComponentHidden(chop), "...and after one frame its saved settings take Chop off again");
		manager.setEnabled(entry, false);
		client.plugins = null;
	}

	/** The scimitar tab, built to its .if's shape: two style buttons as filled rects. */
	static void interfaces(int chop, int slash) {
		int size = 40000;
		Component.types = new Component[size];
		Component.data = new byte[size][];
		Component a = button(chop, "Chop", 0xAA0000);
		Component b = button(slash, "Slash", 0x00AA00);
		Component root = new Component();
		root.id = HACKSWORD;
		root.type = 0;
		root.width = 190;
		root.height = 261;
		root.children = new int[] { a.id, b.id };
		root.childX = new int[] { 20, 104 };
		root.childY = new int[] { 45, 45 };
		Component.types[HACKSWORD] = root;
		Component other = new Component();
		other.id = 3213;
		other.type = 0;
		other.width = 190;
		other.height = 261;
		other.children = new int[0];
		other.childX = new int[0];
		other.childY = new int[0];
		Component.types[3213] = other;
	}

	static Component button(int id, String option, int colour) {
		Component com = new Component();
		com.id = id;
		com.type = 3;
		com.fill = true;
		com.colour = colour;
		com.width = 70;
		com.height = 46;
		com.buttonType = 5; // buttontype=select, as every style button is
		com.option = option;
		Component.types[id] = com;
		return com;
	}

	/** Whether the client's own menu build over the tab offers a button's word. */
	static boolean menuOffers(int comId, String option) {
		Component com = Component.types[comId];
		Component root = Component.types[HACKSWORD];
		int x = -1;
		int y = -1;
		for (int i = 0; i < root.children.length; i++) {
			if (root.children[i] == comId) {
				x = root.childX[i] + com.width / 2;
				y = root.childY[i] + com.height / 2;
			}
		}
		client.menuSize = 0;
		try {
			client.handleInterfaceInput(0, root, 1, 0, 0, x, y);
		} catch (Throwable error) {
			check(false, "the client's hit test ran (" + error + ")");
			return false;
		}
		for (int i = 0; i < client.menuSize; i++) {
			if (option.equals(client.menuOption[i])) {
				return true;
			}
		}
		return false;
	}

	/** Whether the client's own interface drawing puts a button's colour on the sidebar. */
	static boolean drawn(int comId) {
		int[] pixels = new int[190 * 261];
		Pix2D.bind(190, 261, pixels);
		try {
			client.drawInterface(0, 0, Component.types[HACKSWORD], 0);
		} catch (Throwable error) {
			check(false, "the client drew the tab (" + error + ")");
			return false;
		}
		return count(pixels, Component.types[comId].colour) > 1000;
	}

	static int[] render() {
		int[] pixels = new int[512 * 334];
		Arrays.fill(pixels, 0x3C5A28);
		Pix2D.bind(512, 334, pixels);
		manager.renderOverlays(512, 334, Overlay.LAYER_SCREEN);
		return pixels;
	}

	static int count(int[] pixels, int rgb) {
		int n = 0;
		for (int p : pixels) {
			if ((p & 0xFFFFFF) == rgb) {
				n++;
			}
		}
		return n;
	}

	/** {left, top, right, bottom} of every pixel of a colour, or null. */
	static int[] bounds(int[] pixels, int rgb) {
		int l = 9999;
		int t = 9999;
		int r = -1;
		int b = -1;
		for (int i = 0; i < pixels.length; i++) {
			if ((pixels[i] & 0xFFFFFF) == rgb) {
				int x = i % 512;
				int y = i / 512;
				l = Math.min(l, x);
				t = Math.min(t, y);
				r = Math.max(r, x);
				b = Math.max(b, y);
			}
		}
		return r < 0 ? null : new int[] { l, t, r, b };
	}

	// ------------------------------------------------------------------ 6

	static void content() throws Exception {
		String root = System.getProperty("dp.root", ".");
		String clientSource = read(new File(root, "src/main/java/jagex2/client/Client.java"));
		if (clientSource == null) {
			skip("Client.java not found from dp.root");
		} else {
			int draw = clientSource.indexOf("private void drawInterfaceLayer(");
			int input = clientSource.indexOf("public void handleInterfaceInput(");
			int drawHook = clientSource.indexOf("this.plugins.isComponentHidden(var14.id)", draw);
			int inputHook = clientSource.indexOf("this.plugins.isComponentHidden(var13.id)", input);
			check(draw > 0 && drawHook > draw && drawHook < draw + 1500, "the client skips a hidden component where it draws an interface");
			check(input > 0 && inputHook > input && inputHook < input + 1500, "...and where it builds the menu over one");
		}
		String manager = read(new File(root, "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.AttackStylesPlugin\"") >= 0,
			"the plugin is in the built-in list");

		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the table cannot be checked against it");
			return;
		}
		String[] out = new String[1];
		int code = run(new String[] { System.getProperty("dp.python", "python3"), "tools/attackstyles/make_styles.py", "--check",
			"--content", content.getAbsolutePath() }, root, out);
		check(code == 0, "AttackStyleTable is up to date with the content (" + out[0] + ")");
		String varps = read(new File(content, "scripts/_unpack/377/all.varp"));
		int at = varps == null ? -1 : varps.indexOf("[com_mode]");
		int next = at < 0 ? -1 : varps.indexOf("\n[", at + 1);
		check(at >= 0 && varps.substring(at, next < 0 ? varps.length() : next).indexOf("transmit=yes") >= 0,
			"com_mode is transmit=yes, so the client is sent the style at all");
		String pack = read(new File(content, "pack/interface.pack"));
		check(pack != null && pack.indexOf("\n" + HACKSWORD + "=combat_hacksword\n") >= 0 && pack.indexOf("\n" + WHIP + "=combat_whip\n") >= 0
			&& pack.indexOf("\n" + BOW + "=combat_bow\n") >= 0 && pack.indexOf("\n" + STAFF + "=combat_staff_2\n") >= 0
			&& pack.indexOf("\n" + SALAMANDER + "=combat_salamander\n") >= 0 && pack.indexOf("\n" + UNARMED + "=combat_unarmed\n") >= 0
			&& pack.indexOf("\n" + SPEAR + "=combat_spear\n") >= 0 && pack.indexOf("\n" + POWERED_STAFF + "=combat_powered_staff\n") >= 0,
			"this test's interface ids are the content's");
	}

	static int run(String[] cmd, String dir, String[] out) {
		try {
			ProcessBuilder pb = new ProcessBuilder(cmd);
			pb.directory(new File(dir));
			pb.redirectErrorStream(true);
			Process p = pb.start();
			java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
			byte[] buf = new byte[4096];
			int n;
			java.io.InputStream in = p.getInputStream();
			while ((n = in.read(buf)) > 0) {
				bytes.write(buf, 0, n);
			}
			int code = p.waitFor();
			out[0] = new String(bytes.toByteArray(), "UTF-8").trim();
			return code;
		} catch (Throwable error) {
			out[0] = error.toString();
			return -1;
		}
	}

	static PluginContext context() throws Exception {
		java.lang.reflect.Field field = PluginManager.class.getDeclaredField("ctx");
		field.setAccessible(true);
		return (PluginContext) field.get(manager);
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	/** An AWT font in the client's glyph format (PuzzlePreview's), so the box's words draw headless. */
	static final class TestFont extends jagex2.graphics.PixFont {

		TestFont(int style, int size) {
			java.awt.Font font = new java.awt.Font(java.awt.Font.SANS_SERIF, style, size);
			java.awt.image.BufferedImage probe = new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB);
			java.awt.FontMetrics metrics = probe.createGraphics().getFontMetrics(font);
			this.height = metrics.getHeight() - 2;
			for (int c = 0; c < 256; c++) {
				int w = Math.max(1, metrics.charWidth((char) c));
				int h = Math.max(1, metrics.getAscent() + metrics.getDescent());
				java.awt.image.BufferedImage glyph = new java.awt.image.BufferedImage(w + 2, h + 2, java.awt.image.BufferedImage.TYPE_INT_ARGB);
				java.awt.Graphics2D g = glyph.createGraphics();
				g.setFont(font);
				g.setColor(java.awt.Color.WHITE);
				g.drawString(String.valueOf((char) c), 1, metrics.getAscent());
				g.dispose();
				byte[] mask = new byte[(w + 2) * (h + 2)];
				for (int y = 0; y < h + 2; y++) {
					for (int x = 0; x < w + 2; x++) {
						mask[y * (w + 2) + x] = (byte) (((glyph.getRGB(x, y) >>> 24) > 128) ? 1 : 0);
					}
				}
				this.charMask[c] = mask;
				this.charMaskWidth[c] = w + 2;
				this.charMaskHeight[c] = h + 2;
				this.charOffsetX[c] = 0;
				this.charOffsetY[c] = 0;
				this.charAdvance[c] = w;
			}
		}
	}

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}
}
