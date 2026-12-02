/*
 * Headless test for the Random events plugin.
 *
 * WHAT THIS GUARDS. "Is this random event mine" is one number on an npc - whom it is facing - and
 * the wrong reading of it is either silence when the genie comes for you or a notification for
 * every genie in Varrock. The menu half is worse wrong: pushing YOUR event's Talk-to under Walk
 * here makes it unanswerable by left click. So the face-entity is read through the real
 * PluginContext off hand-built npcs, the menu is built by hand and run through the real
 * PluginManager, and the npc table and the content's own spawning are read back.
 */
package jagex2.client.plugin.builtin;

import static jagex2.client.plugin.builtin.AreasTesting.*;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.Client;
import jagex2.client.plugin.Actor;
import jagex2.client.plugin.PluginContext;
import jagex2.client.plugin.PluginManager;
import jagex2.config.NpcType;
import jagex2.dash3d.ClientNpc;

public class RandomEventsTest {

	/** Any two npc ids out of the table, and one that is certainly not in it. */
	static final int EVENT = RandomEventData.NPC[0];
	static final int EVENT_2 = RandomEventData.NPC[1];
	static final int NOT_EVENT = 1;

	public static void main(String[] args) {
		section("1. the table");
		table();
		section("2. whose event, and when to say so");
		decide();
		section("3. the client: whom an npc faces, and the menu");
		clientSide();
		section("4. against the content and the engine");
		content();
		finish();
	}

	static void table() {
		boolean sorted = RandomEventData.NPC.length > 20;
		for (int i = 1; i < RandomEventData.NPC.length; i++) {
			sorted &= RandomEventData.NPC[i] > RandomEventData.NPC[i - 1];
		}
		check(sorted, "the random event npcs are listed once each, in order, for a binary search");
		check(RandomEventData.isEventNpc(EVENT) && !RandomEventData.isEventNpc(NOT_EVENT), "an event npc is found, Hans is not");
		check(RandomEventData.ROOM_SQUARE_X.length == RandomEventData.ROOM_SQUARE_Z.length
			&& RandomEventData.ROOM_SQUARE_X.length >= 8, "the rooms' squares are listed");
		int x = RandomEventData.ROOM_SQUARE_X[0] * 64 + 10;
		int z = RandomEventData.ROOM_SQUARE_Z[0] * 64 + 63;
		check(RandomEventData.inRoom(x, z) && !RandomEventData.inRoom(x, z + 1) && !RandomEventData.inRoom(3222, 3218),
			"a tile on a room's square is in it; the next square and Lumbridge are not");
	}

	static Actor npc(int id, String name) {
		return new Actor(name, 0, id, 64, 64, 1, false);
	}

	static List<Actor> list(Actor... actors) {
		List<Actor> out = new ArrayList<Actor>();
		for (Actor a : actors) {
			out.add(a);
		}
		return out;
	}

	static void decide() {
		RandomEventsPlugin p = new RandomEventsPlugin();
		check(p.check(100, list(), false) == null, "nobody about: nothing");
		check("A random event is here for you: Genie.".equals(p.check(101, list(npc(EVENT, "Genie")), false)),
			"an event npc turning to you is announced, by its name");
		check(p.check(102, list(npc(EVENT, "Genie")), false) == null
			&& p.check(400, list(npc(EVENT, "Genie")), false) == null,
			"...once, not every tick it stays - even long past the cooldown");
		check(new RandomEventsPlugin().check(103, list(npc(NOT_EVENT, "Goblin")), false) == null,
			"a goblin attacking you is not a random event");
		p.check(401, list(), false);
		check(p.check(110, list(npc(EVENT_2, "Drunken dwarf")), false) == null,
			"a second event inside RuneLite's 60 ticks is not announced again");
		check(p.check(200, list(), false) == null && p.check(201, list(npc(EVENT, "Genie")), false) != null,
			"after the cooldown, one that comes back is announced again");

		RandomEventsPlugin q = new RandomEventsPlugin();
		check(q.check(1, list(), true) == null, "logging in on a room is not an arrival");
		RandomEventsPlugin r = new RandomEventsPlugin();
		r.check(1, list(), false);
		check("A random event has taken you away.".equals(r.check(2, list(), true)), "landing on a room is announced");
		check(r.check(3, list(), true) == null, "...once");

		check(RandomEventsPlugin.othersEvent(EVENT, PluginContext.FACING_ANOTHER_PLAYER), "an event facing somebody else is theirs");
		check(!RandomEventsPlugin.othersEvent(EVENT, PluginContext.FACING_YOU), "one facing you is yours");
		check(!RandomEventsPlugin.othersEvent(EVENT, PluginContext.FACING_NOBODY), "one facing nobody is left alone");
		check(!RandomEventsPlugin.othersEvent(NOT_EVENT, PluginContext.FACING_ANOTHER_PLAYER),
			"a goblin fighting somebody else is left alone");
	}

	static int addNpc(int id, String name, int facing) {
		NpcType type = new NpcType();
		type.field1455 = name;
		type.field1431 = id;
		ClientNpc npc = new ClientNpc();
		npc.field1370 = type;
		npc.field1148 = 1;
		npc.field1157 = 50 * 128 + 64;
		npc.field1158 = 50 * 128 + 64;
		npc.field1156 = facing;
		int slot = client.npcCount;
		client.npcs[slot] = npc;
		client.npcIds[slot] = slot;
		client.npcCount = slot + 1;
		return slot;
	}

	static void menu(Object[]... rows) {
		client.menuSize = rows.length;
		for (int i = 0; i < rows.length; i++) {
			client.menuOption[i] = (String) rows[i][0];
			client.menuAction[i] = ((Integer) rows[i][1]).intValue();
			client.menuParamA[i] = ((Integer) rows[i][2]).intValue();
			client.menuParamB[i] = 0;
			client.menuParamC[i] = 0;
			client.menuColour[i] = 0;
		}
	}

	static Object[] row(String text, int action, int paramA) {
		return new Object[] { text, Integer.valueOf(action), Integer.valueOf(paramA) };
	}

	static String order() {
		StringBuilder out = new StringBuilder();
		for (int i = client.menuSize - 1; i >= 0; i--) {
			out.append(client.menuOption[i]).append(i > 0 ? " / " : "");
		}
		return out.toString();
	}

	static void clientSide() {
		client();
		client.localPid = 7;
		place(3222, 3218, 0);
		PluginManager.Entry entry = entry("random-events");
		check(entry != null && entry.name.equals("Random events"), "Random events is its own row in the plugin list");
		if (entry == null) {
			return;
		}
		check(!entry.isEnabled(), "and starts switched off");
		manager.setEnabled(entry, true);
		RandomEventsPlugin p = (RandomEventsPlugin) AreasTesting.plugin(entry);

		int mine = addNpc(EVENT, "Genie", 32768 + 7);
		int theirs = addNpc(EVENT, "Genie", 32768 + 9);
		int fighting = addNpc(NOT_EVENT, "Goblin", 3);
		int idle = addNpc(EVENT_2, "Genie", -1);
		PluginContext ctx = contextOf(p);
		List<Actor> facing = ctx.getNpcsFacingYou();
		check(facing.size() == 1 && facing.get(0).npcId == EVENT, "getNpcsFacingYou finds the one npc facing this player's slot");

		// The menu as the client stores it: index 0 Cancel, the top row last.
		menu(row("Cancel", 1107, 0), row("Walk here", 519, 0), row("Talk-to @yel@Genie", 318, mine),
			row("Examine @yel@Genie", 1668, theirs), row("Talk-to @yel@Genie", 318, theirs),
			row("Attack @yel@Goblin", 2000 + 921, fighting), row("Talk-to @yel@Genie", 318, idle));
		check(ctx.getMenuNpcId(4) == EVENT && ctx.getMenuNpcId(5) == NOT_EVENT && ctx.getMenuNpcId(1) == -1,
			"a menu row's npc is read off it, an outlevelled npc's +2000 row too, and Walk here has none");
		check(ctx.getMenuNpcFacing(2) == PluginContext.FACING_YOU && ctx.getMenuNpcFacing(4) == PluginContext.FACING_ANOTHER_PLAYER
			&& ctx.getMenuNpcFacing(5) == PluginContext.FACING_AN_NPC && ctx.getMenuNpcFacing(6) == PluginContext.FACING_NOBODY
			&& ctx.getMenuNpcFacing(1) == PluginContext.FACING_NOBODY, "...and whom it faces: you, somebody else, an npc, nobody");

		tick();
		check(lastLine().equals("A random event is here for you: Genie."), "your genie is announced in the chatbox");
		manager.onMenuBuilt(client.menuSize);
		check(order().equals("Talk-to @yel@Genie / Attack @yel@Goblin / Talk-to @yel@Genie / Walk here / "
			+ "Talk-to @yel@Genie / Examine @yel@Genie / Cancel"),
			"somebody else's genie goes under Walk here, its two rows in their order; yours, the goblin and an idle genie stay ("
			+ order() + ")");
		check(client.menuAction[client.menuSize - 1] == 318 && client.menuParamA[client.menuSize - 1] == idle,
			"each row's action went with its words");

		menu(row("Cancel", 1107, 0), row("Walk here", 519, 0), row("Talk-to @yel@Genie", 318, theirs));
		p.pushDown = false;
		manager.onMenuBuilt(client.menuSize);
		check(client.menuOption[2].equals("Talk-to @yel@Genie"), "with the setting off nothing moves");
		p.pushDown = true;
		place(RandomEventData.ROOM_SQUARE_X[0] * 64 + 20, RandomEventData.ROOM_SQUARE_Z[0] * 64 + 20, 0);
		tick();
		manager.onMenuBuilt(client.menuSize);
		check(client.menuOption[2].equals("Talk-to @yel@Genie"), "and nothing moves while you are in an event's room");
		check(lastLine().equals("A random event is here for you: Genie."),
			"(arriving on the room inside the cooldown said nothing new)");
	}

	static PluginContext contextOf(RandomEventsPlugin p) {
		try {
			java.lang.reflect.Field f = jagex2.client.plugin.Plugin.class.getDeclaredField("ctx");
			f.setAccessible(true);
			return (PluginContext) f.get(p);
		} catch (Exception error) {
			throw new RuntimeException(error);
		}
	}

	static void content() {
		String list = repoFile("src/main/java/jagex2/client/plugin/PluginManager.java");
		check(list != null && list.indexOf("\"jagex2.client.plugin.builtin.RandomEventsPlugin\"") >= 0,
			"Random events is in the built-in list");
		String clientSource = repoFile("src/main/java/jagex2/client/Client.java");
		check(clientSource != null && clientSource.indexOf("if (this.localPid == var6) {") >= 0
			&& clientSource.indexOf("int var6 = arg1.field1156 - 32768;") >= 0,
			"the client reads a face-entity as a player slot plus 32768, compared with localPid, as the context does");
		if (!AreasTesting.content().isDirectory()) {
			skip("no content repo at " + AreasTesting.content() + ", so the table cannot be checked against it");
			return;
		}
		check(generator("RandomEvent"), "RandomEventData is up to date with the content");
		String pack = contentFile("pack/npc.pack");
		String enums = contentFile("scripts/macro events/configs/macro_events.enum");
		int missing = 0;
		int general = 0;
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^val=\\d+,(\\w+)$").matcher(
			enums.substring(enums.indexOf("[general_macro_events_members]"), enums.indexOf("[general_macro_events_free]")));
		while (m.find()) {
			general++;
			java.util.regex.Matcher id = java.util.regex.Pattern.compile("(?m)^(\\d+)=" + m.group(1) + "$").matcher(pack);
			if (!id.find() || !RandomEventData.isEventNpc(Integer.parseInt(id.group(1)))) {
				missing++;
				System.out.println("       not in the table: " + m.group(1));
			}
		}
		check(general >= 20 && missing == 0, "every general event's npc (" + general + ") is in the table");
		String genie = contentFile("scripts/macro events/scripts/general/macro_event_genie.rs2");
		check(genie != null && genie.indexOf("%npc_macro_event_target = uid;\n// this matches") >= 0
			&& genie.indexOf("npc_setmode(playerfollow);") >= 0,
			"a genie is set to follow the player it came for, which is what puts its face on them");
		String drill = contentFile("scripts/macro events/scripts/general/macro_event_drilldemon.rs2");
		check(drill != null && drill.indexOf("queue(macro_drill_arrive, 0, 0);\nnpc_del;") >= 0,
			"the room events take their npc away the tick they fetch you, which is why arriving on a room notifies");
		String engine = engineFile("src/engine/entity/PathingEntity.ts");
		if (engine == null) {
			skip("no Engine-TS, so the face-entity's encoding cannot be checked");
		} else {
			check(engine.indexOf("const playerSlot: number = this.target.slot + 32768;") >= 0,
				"the engine sends an npc's target player as its slot plus 32768");
		}
	}
}
