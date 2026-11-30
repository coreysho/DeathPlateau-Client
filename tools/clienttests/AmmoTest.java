/*
 * Headless test for the Ammo plugin.
 *
 * WHAT THIS GUARDS. The box is a number a ranger trusts mid-fight: how many arrows are left. It is
 * wrong in quiet ways - the arrows in the quiver counted while the hand throws knives, a blowpipe
 * shown as the arrows it does not fire, "12K" for 12,999 rounded up, a box left up after the last
 * dart, one account's blowpipe darts shown to the next. Each draws a tidy box. So the rule is fed
 * worn slots directly, the blowpipe's words are the content's own, the table is regenerated against
 * the content with --check, and where a Client can be built the plugin is run against the real
 * worn-items component the server fills.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.util.Arrays;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.InfoBox;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.config.Component;
import jagex2.dash3d.ClientPlayer;

public class AmmoTest {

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

	// The content's obj ids (pack/obj.pack), checked against it in section 6.
	static final int RUNE_DART = 811;
	static final int RUNE_KNIFE = 868;
	static final int RUNE_THROWNAXE = 805;
	static final int CHINCHOMPA = 8520;
	static final int BLOWPIPE = 9952;
	static final int BLOWPIPE_EMPTY = 9951;
	static final int RUNE_ARROW = 892;
	static final int MAGIC_SHORTBOW = 861;
	static final int ADAMANT_DART = 810;

	/** The worn slots, with a weapon and some ammo in them. */
	static int[][] worn(int weapon, int weaponCount, int ammo, int ammoCount) {
		int[] ids = new int[14];
		int[] counts = new int[14];
		Arrays.fill(ids, -1);
		ids[AmmoItems.SLOT_WEAPON] = weapon;
		counts[AmmoItems.SLOT_WEAPON] = weapon < 0 ? 0 : weaponCount;
		ids[AmmoItems.SLOT_AMMO] = ammo;
		counts[AmmoItems.SLOT_AMMO] = ammo < 0 ? 0 : ammoCount;
		return new int[][] { ids, counts };
	}

	static AmmoPlugin.Shown shown(AmmoPlugin p, int weapon, int weaponCount, int ammo, int ammoCount) {
		int[][] w = worn(weapon, weaponCount, ammo, ammoCount);
		return p.shown(w[0], w[1], false, 0, -1);
	}

	/** A blowpipe in hand, with the darts varps as the server would have them. */
	static AmmoPlugin.Shown sentShown(AmmoPlugin p, boolean sent, int darts, int dart) {
		int[][] w = worn(BLOWPIPE, 1, -1, 0);
		return p.shown(w[0], w[1], sent, darts, dart);
	}

	static String said(AmmoPlugin.Shown s) {
		return s == null ? "nothing" : s.obj + " x" + s.count + (s.detail.length() > 0 ? " (" + s.detail + ")" : "");
	}

	public static void main(String[] args) throws Exception {
		System.out.println("1. the table");
		table();
		System.out.println();
		System.out.println("2. the count");
		counts();
		System.out.println();
		System.out.println("3. what counts");
		what();
		System.out.println();
		System.out.println("4. the blowpipe");
		blowpipe();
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
		check(AmmoItems.WORN == 1688, "the worn items arrive in component 1688, wornitems:worn");
		check(AmmoItems.SLOT_WEAPON == 3 && AmmoItems.SLOT_AMMO == 13, "the weapon is slot 3 and the ammo slot 13, the wearpos constants");
		int[] sorted = AmmoItems.THROWN.clone();
		Arrays.sort(sorted);
		check(Arrays.equals(sorted, AmmoItems.THROWN) && AmmoItems.THROWN.length > 20, "the thrown list is sorted, for the binary search (" + AmmoItems.THROWN.length + ")");
		check(AmmoPlugin.isThrown(RUNE_DART) && AmmoPlugin.isThrown(RUNE_KNIFE) && AmmoPlugin.isThrown(RUNE_THROWNAXE)
			&& AmmoPlugin.isThrown(CHINCHOMPA), "darts, knives, throwing axes and chinchompas are thrown");
		check(!AmmoPlugin.isThrown(BLOWPIPE) && !AmmoPlugin.isThrown(MAGIC_SHORTBOW) && !AmmoPlugin.isThrown(RUNE_ARROW) && !AmmoPlugin.isThrown(-1),
			"a blowpipe, a bow and an arrow are not");
		check(AmmoPlugin.holdsDarts(BLOWPIPE) && AmmoPlugin.holdsDarts(BLOWPIPE_EMPTY) && !AmmoPlugin.holdsDarts(RUNE_DART),
			"both blowpipes hold their darts inside; a dart does not");
		check(AmmoItems.DART.length == AmmoItems.DART_NAME.length && AmmoItems.DART.length == 7
			&& AmmoItems.DART_NAME[6].equals("Rune dart") && AmmoItems.DART[6] == RUNE_DART,
			"the seven darts a blowpipe takes, bronze to rune, by name and id");
	}

	// ------------------------------------------------------------------ 2

	static void counts() {
		String[][] cases = {
			{ "1", "1" }, { "9999", "9999" }, { "10000", "10K" }, { "12345", "12.3K" }, { "12399", "12.3K" },
			{ "123456", "123.4K" }, { "999999", "999.9K" }, { "1000000", "1M" }, { "1234567", "1.2M" },
			{ "2147483647", "2.1B" },
		};
		for (String[] c : cases) {
			String got = AmmoPlugin.count(Integer.parseInt(c[0]));
			check(got.equals(c[1]), c[0] + " reads " + c[1] + ", RuneLite's stack count (" + got + ")");
		}
	}

	// ------------------------------------------------------------------ 3

	static void what() {
		AmmoPlugin p = new AmmoPlugin();
		AmmoPlugin.Shown s = shown(p, MAGIC_SHORTBOW, 1, RUNE_ARROW, 250);
		check(s != null && s.obj == RUNE_ARROW && s.count == 250, "a bow and 250 rune arrows: the arrows, 250 (" + said(s) + ")");
		s = shown(p, -1, 0, RUNE_ARROW, 40);
		check(s != null && s.obj == RUNE_ARROW && s.count == 40, "arrows with nothing in hand still count (" + said(s) + ")");
		s = shown(p, RUNE_KNIFE, 77, RUNE_ARROW, 250);
		check(s != null && s.obj == RUNE_KNIFE && s.count == 77, "knives in hand win over arrows in the quiver (" + said(s) + ")");
		s = shown(p, CHINCHOMPA, 12, -1, 0);
		check(s != null && s.obj == CHINCHOMPA && s.count == 12, "chinchompas count down as they are thrown (" + said(s) + ")");
		s = shown(p, MAGIC_SHORTBOW, 1, -1, 0);
		check(s == null, "a bow and an empty ammo slot: no box (" + said(s) + ")");
		s = shown(p, -1, 0, -1, 0);
		check(s == null, "nothing worn: no box");
		check(p.shown(null, null, false, 0, -1) == null, "no worn items sent yet: no box");
	}

	// ------------------------------------------------------------------ 4

	static void blowpipe() {
		AmmoPlugin p = new AmmoPlugin();
		AmmoPlugin.Shown s = shown(p, BLOWPIPE, 1, RUNE_ARROW, 250);
		check(s == null, "a blowpipe nobody has Checked shows nothing - not the arrows it does not fire (" + said(s) + ")");
		// The content's own sentence: blowpipe.rs2 [proc,blowpipe_check].
		check(p.onMessage("Darts: Rune dart x 1,432. Scales: 2,345 (14.3%)."), "the Check line is read");
		s = shown(p, BLOWPIPE, 1, RUNE_ARROW, 250);
		check(s != null && s.obj == RUNE_DART && s.count == 1432, "...as 1,432 rune darts, comma and all (" + said(s) + ")");
		check(s != null && s.detail.indexOf("last Check") >= 0, "...and says it is the count at the last Check, which is all the client is told");
		check(p.onMessage("Darts: Adamant dart x 7. Scales: 16,383 (100.0%)."), "a new Check");
		s = shown(p, BLOWPIPE, 1, -1, 0);
		check(s != null && s.obj == ADAMANT_DART && s.count == 7, "...replaces the old dart and count (" + said(s) + ")");
		check(p.onMessage("Darts: None. Scales: 100 (0.6%)."), "\"Darts: None.\" is read");
		check(shown(p, BLOWPIPE, 1, -1, 0) == null, "...as no darts: no box");
		for (int i = 0; i < AmmoItems.EMPTY.length; i++) {
			p.onMessage("Darts: Rune dart x 5. Scales: 5 (0.0%).");
			check(p.onMessage(AmmoItems.EMPTY[i]) && shown(p, BLOWPIPE, 1, -1, 0) == null,
				"\"" + AmmoItems.EMPTY[i] + "\" empties it");
		}
		p.onMessage("Darts: Rune dart x 5. Scales: 5 (0.0%).");
		check(!p.onMessage("Darts: Dragon dart x 5. Scales: 5 (0.0%).") && shown(p, BLOWPIPE, 1, -1, 0).count == 5,
			"a dart the blowpipe cannot take is not believed");
		check(!p.onMessage("You drink some of your super attack potion."), "...nor is any other line");
		check(!p.onMessage("Darts: Rune dart x lots. Scales: 5 (0.0%)."), "...nor a count that is not a number");
		check(shown(p, BLOWPIPE_EMPTY, 1, -1, 0) != null, "the darts are the player's, so they count for whichever blowpipe is in hand");
		AmmoPlugin.Shown sent = sentShown(p, true, 1432, RUNE_DART);
		check(sent != null && sent.obj == RUNE_DART && sent.count == 1432 && sent.detail.equals("In your blowpipe"),
			"the darts varps sent: the server's count and dart, not said to be from a Check (" + said(sent) + ")");
		check(sentShown(p, true, 0, RUNE_DART) == null, "...and the server's 0 is believed over the Check's 5: no box");
		sent = sentShown(p, false, 1432, RUNE_DART);
		check(sent != null && sent.count == 5, "the varps not sent (an older server): the Check's 5, whatever the unsent varp reads");
	}

	// ------------------------------------------------------------------ 5

	static void inAClient() throws Exception {
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed");
			return;
		}
		Client client = new Client();
		client.ingame = true;
		Client.localPlayer = new ClientPlayer();
		Client.localPlayer.name = "Tester";
		objTable(new int[] { RUNE_ARROW, MAGIC_SHORTBOW, RUNE_KNIFE, BLOWPIPE, 809 },
			new String[] { "Rune arrow", "Magic shortbow", "Rune knife", "Toxic blowpipe", "Mithril dart" });
		Component.types = new Component[4000];
		Component.data = new byte[4000][];
		Component worn = new Component();
		worn.id = AmmoItems.WORN;
		worn.type = 2;
		worn.width = 3;
		worn.height = 5;
		worn.invSlotObjId = new int[14];
		worn.invSlotObjCount = new int[14];
		worn.invSlotOffsetX = new int[20];
		worn.invSlotOffsetY = new int[20];
		Component.types[AmmoItems.WORN] = worn;
		// The client keeps an obj id plus one in a slot (0 is empty), which the API undoes.
		worn.invSlotObjId[AmmoItems.SLOT_WEAPON] = MAGIC_SHORTBOW + 1;
		worn.invSlotObjCount[AmmoItems.SLOT_WEAPON] = 1;
		worn.invSlotObjId[AmmoItems.SLOT_AMMO] = RUNE_ARROW + 1;
		worn.invSlotObjCount[AmmoItems.SLOT_AMMO] = 12345;

		PluginManager manager = new PluginManager(client, null, null, null);
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("ammo")) {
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
		AmmoPlugin p = (AmmoPlugin) plugin(entry);
		InfoBox box = p.box();
		check(box != null && "Rune arrow".equals(box.getTooltip()), "...its tooltip the arrows' name (" + (box == null ? "" : box.getTooltip()) + ")");
		check(box != null && box.getObjIcon() == RUNE_ARROW && box.getText().equals("12.3K"),
			"turned on with 12,345 rune arrows worn: a box with their picture, reading 12.3K ("
				+ (box == null ? "none" : box.getObjIcon() + " " + box.getText()) + ")");
		check(rowHas(manager, box), "...on the shared info box row");
		worn.invSlotObjCount[AmmoItems.SLOT_AMMO] = 9999;
		manager.onGameTick();
		check(p.box() == box && box.getText().equals("9999"), "an arrow fired: the same box, reading 9999");
		worn.invSlotObjId[AmmoItems.SLOT_WEAPON] = RUNE_KNIFE + 1;
		worn.invSlotObjCount[AmmoItems.SLOT_WEAPON] = 30;
		manager.onGameTick();
		InfoBox knives = p.box();
		check(knives != null && knives.getObjIcon() == RUNE_KNIFE && knives.getText().equals("30"),
			"knives wielded: the box is the knives, 30");
		check(!rowHas(manager, box) && rowHas(manager, knives), "...and the arrows' box is gone from the row, not left beside it");
		worn.invSlotObjId[AmmoItems.SLOT_WEAPON] = BLOWPIPE + 1;
		worn.invSlotObjCount[AmmoItems.SLOT_WEAPON] = 1;
		manager.onGameTick();
		check(p.box() == null && !rowHas(manager, knives), "a blowpipe not yet Checked: no box at all");
		manager.onChatMessage("", "Darts: Mithril dart x 250. Scales: 1,000 (6.1%).", 0);
		InfoBox pipe = p.box();
		check(pipe != null && pipe.getObjIcon() == 809 && pipe.getText().equals("250"),
			"its Check in the chatbox: 250 mithril darts at once (" + (pipe == null ? "none" : pipe.getObjIcon() + " " + pipe.getText()) + ")");
		check(pipe != null && pipe.getTooltip().indexOf("|") > 0 && pipe.getTooltip().indexOf("last Check") > 0,
			"...the tooltip naming the dart and saying the count is from the Check (" + (pipe == null ? "" : pipe.getTooltip()) + ")");
		manager.onChatMessage("Someone", "Darts: Rune dart x 9. Scales: 1 (0.0%).", 2);
		check(p.box() != null && p.box().getText().equals("250"), "a player typing the same words in public chat changes nothing");
		// A server that sends the two varps: through the client's own varp code, as a packet would.
		sendVarp(client, AmmoItems.VARP_DARTS, 99);
		manager.onGameTick();
		check(p.box() != null && p.box().getText().equals("250"), "only the darts varp sent, not the dart's kind: still the Check's 250");
		sendVarp(client, AmmoItems.VARP_DART_TYPE, 809);
		manager.onGameTick();
		pipe = p.box();
		check(pipe != null && pipe.getText().equals("99") && pipe.getTooltip().indexOf("last Check") < 0,
			"both sent: the server's 99, and the tooltip no longer says it is from a Check (" + (pipe == null ? "none" : pipe.getText() + " " + pipe.getTooltip()) + ")");
		java.util.Arrays.fill(client.varpSent, false);
		client.varps[AmmoItems.VARP_DARTS] = 0;
		client.varps[AmmoItems.VARP_DART_TYPE] = 0;
		Client.localPlayer.name = "Other";
		manager.onGameTick();
		check(p.box() == null, "another account logs in on this client: the first one's darts are not shown for it");
		worn.invSlotObjId[AmmoItems.SLOT_WEAPON] = 0;
		worn.invSlotObjId[AmmoItems.SLOT_AMMO] = 0;
		manager.onGameTick();
		check(p.box() == null && visible(manager).isEmpty(), "nothing worn: nothing on the row");
		worn.invSlotObjId[AmmoItems.SLOT_AMMO] = RUNE_ARROW + 1;
		worn.invSlotObjCount[AmmoItems.SLOT_AMMO] = 5;
		manager.onGameTick();
		check(p.box() != null, "arrows back on: a box");
		manager.setEnabled(entry, false);
		check(visible(manager).isEmpty(), "the plugin off: its box goes with it");
		client.ingame = false;
		manager.setEnabled(entry, true);
		check(visible(manager).isEmpty(), "on again while logged out: nothing");
		manager.setEnabled(entry, false);
	}

	/** A varp as the server sends one: through Client.applyVarp, the body every varp packet shares. */
	static void sendVarp(Client client, int varp, int value) throws Exception {
		if (jagex2.config.VarpType.field1507 == null) {
			jagex2.config.VarpType.field1507 = new jagex2.config.VarpType[Client.VARP_COUNT];
			for (int i = 0; i < Client.VARP_COUNT; i++) {
				jagex2.config.VarpType.field1507[i] = new jagex2.config.VarpType();
			}
		}
		java.lang.reflect.Method m = Client.class.getDeclaredMethod("applyVarp", int.class, int.class);
		m.setAccessible(true);
		m.invoke(client, varp, value);
	}

	@SuppressWarnings("unchecked")
	static List<InfoBox> visible(PluginManager manager) throws Exception {
		java.lang.reflect.Method m = PluginManager.class.getDeclaredMethod("visibleInfoBoxes");
		m.setAccessible(true);
		return (List<InfoBox>) m.invoke(manager);
	}

	static boolean rowHas(PluginManager manager, InfoBox box) throws Exception {
		return box != null && visible(manager).contains(box);
	}

	// ------------------------------------------------------------------ 6

	static void content() throws Exception {
		String root = System.getProperty("dp.root", ".");
		String manager = read(new File(root, "src/main/java/jagex2/client/plugin/PluginManager.java"));
		check(manager != null && manager.indexOf("\"jagex2.client.plugin.builtin.AmmoPlugin\"") >= 0, "the plugin is in the built-in list");
		File content = new File(System.getProperty("dp.content", "../DeathPlateau-Content"));
		if (!content.isDirectory()) {
			skip("no content repo at " + content + ", so the table cannot be checked against it");
			return;
		}
		String[] out = new String[1];
		int code = run(new String[] { System.getProperty("dp.python", "python3"), "tools/ammo/make_ammo.py", "--check",
			"--content", content.getAbsolutePath() }, root, out);
		check(code == 0, "AmmoItems is up to date with the content (" + out[0] + ")");
		String pack = read(new File(content, "pack/obj.pack"));
		check(pack != null && pack.indexOf("\n" + RUNE_DART + "=rune_dart\n") >= 0 && pack.indexOf("\n" + RUNE_KNIFE + "=rune_knife\n") >= 0
			&& pack.indexOf("\n" + RUNE_THROWNAXE + "=rune_thrownaxe\n") >= 0 && pack.indexOf("\n" + CHINCHOMPA + "=chinchompa\n") >= 0
			&& pack.indexOf("\n" + BLOWPIPE + "=toxic_blowpipe\n") >= 0 && pack.indexOf("\n" + BLOWPIPE_EMPTY + "=toxic_blowpipe_empty\n") >= 0
			&& pack.indexOf("\n" + RUNE_ARROW + "=rune_arrow\n") >= 0 && pack.indexOf("\n" + MAGIC_SHORTBOW + "=magic_shortbow\n") >= 0
			&& pack.indexOf("\n" + ADAMANT_DART + "=adamant_dart\n") >= 0 && pack.indexOf("\n809=mithril_dart\n") >= 0,
			"this test's obj ids are the content's");
		String check = read(new File(content, "scripts/toxic_blowpipe/scripts/blowpipe.rs2"));
		check(check != null && check.indexOf("mes(\"Darts: <$darts>. Scales: <~misc_commas(%blowpipe_scales)>") >= 0
			&& check.indexOf("$darts = \"<oc_name(%blowpipe_dart_type)> x <~misc_commas(%blowpipe_darts)>\";") >= 0,
			"the Check sentence this test feeds is built the way the content builds it, commas and all");
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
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

	static String read(File file) {
		try {
			return new String(java.nio.file.Files.readAllBytes(file.toPath()), "UTF-8").replace("\r\n", "\n");
		} catch (Exception missing) {
			return null;
		}
	}

	/** A cache of objs with just a name, in the format ObjType.method227 reads (ItemPricesTest's). */
	static void objTable(int[] ids, String[] names) {
		int count = 30000;
		java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
		data.write(0); // offset 0: an obj with nothing said about it
		int[] offsets = new int[count];
		for (int i = 0; i < ids.length; i++) {
			offsets[ids[i]] = data.size();
			data.write(2);
			byte[] name = names[i].getBytes(java.nio.charset.StandardCharsets.US_ASCII);
			data.write(name, 0, name.length);
			data.write(10);
			data.write(0);
		}
		jagex2.config.ObjType.field824 = offsets;
		jagex2.config.ObjType.field855 = new jagex2.io.Packet(data.toByteArray());
		jagex2.config.ObjType.field818 = new jagex2.config.ObjType[10];
		for (int i = 0; i < 10; i++) {
			jagex2.config.ObjType.field818[i] = new jagex2.config.ObjType();
			jagex2.config.ObjType.field818[i].field845 = -1;
		}
	}
}
