// Driven by tools/clienttests/run_entityhidertest.py.
package jagex2.client.plugin.builtin;

import jagex2.client.Client;
import jagex2.client.plugin.EntityHider;
import jagex2.client.plugin.PluginApi;
import jagex2.config.SpotAnimType;
import jagex2.dash3d.ClientEntity;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.dash3d.ClientProj;
import jagex2.dash3d.ModelSource;

import static jagex2.client.plugin.builtin.MarkersTesting.*;

/**
 * Headless test for Entity hider, through a real Client and PluginManager.
 *
 * WHAT IS MEASURED IS THE SCENE. The client's own pushNpcs/pushPlayers/pushProjectiles are run -
 * the methods drawScene calls every frame - and the check is which entities they put into the
 * World3D. That is the claim the plugin makes: a hidden thing is not in the scene, so the software
 * pass does not draw it or pick it (picking is that pass hit-testing what it draws, which is where
 * an npc's and a player's right-click rows come from), and the GPU plugin, which draws the scene it
 * is handed, does not draw it either. The last part is checked in source: GpuScene must not reach
 * round the scene to the client's player and npc arrays.
 *
 * (The names are the decompiler's and are swapped: pushNpcs puts the PLAYERS in, pushPlayers the
 * npcs. The test calls them by what they do.)
 */
public class EntityHiderTest {

	static EntityHiderPlugin plugin;

	public static void main(String[] args) {
		setUp("entity-hider");
		plugin = (EntityHiderPlugin) plugin();
		System.out.println("1. the settings");
		settingTests();
		System.out.println("2. the rules");
		ruleTests();
		System.out.println("3. what reaches the scene");
		sceneTests();
		System.out.println("4. the words and hitsplats over them");
		overheadTests();
		System.out.println("5. projectiles, a plugin that throws, and turning it off");
		edgeTests();
		finish();
	}

	// ---------------------------------------------------------------- 1

	static void settingTests() {
		check(PluginApi.LEVEL >= 20, "EntityHider and Plugin.setEntityHider are API level 20");
		check(bool("others") && !bool("friends") && !bool("clan") && bool("othersOverhead"),
			"out of the box it hides other players and the words over them, and keeps friends and clan chat");
		check(!bool("self") && !bool("selfOverhead"), "you are always drawn unless you say otherwise");
		check(!bool("npcs") && text("npcNames").length() == 0 && !bool("yourPet") && !bool("otherPets")
				&& !bool("projectiles"),
			"and no npc, pet or projectile is hidden until asked");
		check(setting("npcNames").isString(), "the npc list is text");
		wordsCheck();
		int count = entry.getConfig().getItems().size();
		check(read("plugins/README.md").indexOf("Entity hider has eleven settings") >= 0 && count == 11,
			"the README says how many settings Entity hider has, which is " + count);
	}

	// ---------------------------------------------------------------- 2

	static void ruleTests() {
		friends("Alice", "Carol");
		clan("Bob", "Carol");
		check(plugin.hidesPlayer("Dave", false, false), "a stranger is hidden");
		check(!plugin.hidesPlayer("Alice", false, false) && !plugin.hidesPlayer("Bob", false, false)
				&& !plugin.hidesPlayer("Carol", false, false), "a friend and a clan-mate are not");
		set("friends", "true");
		check(plugin.hidesPlayer("Alice", false, false) && plugin.hidesPlayer("Carol", false, false)
				&& !plugin.hidesPlayer("Bob", false, false),
			"friends on: friends go, a friend in the clan with them, and the clan-mate stays");
		set("friends", "false");
		set("clan", "true");
		check(plugin.hidesPlayer("Bob", false, false) && !plugin.hidesPlayer("Carol", false, false),
			"clan on: the clan-mate goes, and A FRIEND IN THE CLAN IS A FRIEND and stays");
		set("clan", "false");
		set("others", "false");
		check(!plugin.hidesPlayer("Dave", false, false), "others off: the stranger stays");
		set("others", "true");

		check(!plugin.hidesPlayer("Tester", true, false), "you are not hidden");
		set("self", "true");
		check(plugin.hidesPlayer("Tester", true, false) && !plugin.hidesPlayer("Tester", true, true),
			"hide yourself: you go, but the words over you stay until that is asked for too");
		set("self", "false");
		set("selfOverhead", "true");
		check(!plugin.hidesPlayer("Tester", true, false) && plugin.hidesPlayer("Tester", true, true),
			"...and the words over you can go while you stay");
		set("selfOverhead", "false");
		set("othersOverhead", "false");
		check(plugin.hidesPlayer("Dave", false, false) && !plugin.hidesPlayer("Dave", false, true),
			"a hidden player's words can be kept");
		set("othersOverhead", "true");
		check(!plugin.hidesPlayer("Alice", false, true), "and a player who is shown keeps theirs");

		check(!plugin.hidesNpc("Goblin", false, false), "no npc is hidden out of the box");
		set("npcNames", "goblin, *impling,Man");
		check(plugin.hidesNpc("Goblin", false, false), "a listed name, ignoring case");
		check(plugin.hidesNpc("Baby impling", false, false) && plugin.hidesNpc("impling", false, false),
			"a * stands for anything, including nothing");
		check(!plugin.hidesNpc("Woman", false, false) && !plugin.hidesNpc("Goblin guard", false, false),
			"WHOLE NAMES: Man does not take Woman, nor goblin a Goblin guard");
		set("npcNames", "");
		check(EntityHiderPlugin.wildcard("a*b*c", "aXXbYc") && !EntityHiderPlugin.wildcard("a*b*c", "aXXbY")
				&& EntityHiderPlugin.wildcard("*", "") && !EntityHiderPlugin.wildcard("ab", "abc"),
			"the wildcard matches the whole text, with as many stars as it likes");

		set("npcs", "true");
		check(plugin.hidesNpc("Goblin", false, false), "every npc: a goblin goes");
		check(!plugin.hidesNpc("Prince black dragon", true, false), "...but your own pet has a switch of its own");
		check(plugin.hidesNpc("Baby mole", false, true), "...while someone else's pet is an npc like any other");
		set("npcs", "false");
		check(!plugin.hidesNpc("Baby mole", false, true), "pets are shown out of the box");
		set("otherPets", "true");
		check(plugin.hidesNpc("Baby mole", false, true) && !plugin.hidesNpc("Prince black dragon", true, false),
			"other players' pets: theirs go, yours stays");
		set("otherPets", "false");
		set("yourPet", "true");
		check(!plugin.hidesNpc("Baby mole", false, true) && plugin.hidesNpc("Prince black dragon", true, false),
			"your own pet: yours goes, theirs stay");
		set("yourPet", "false");
	}

	// ---------------------------------------------------------------- 3

	static ClientPlayer alice;
	static ClientPlayer bob;
	static ClientPlayer dave;
	static int goblin;
	static int mole;
	static int prince;

	/** Players and npcs round you, each on a tile of their own. */
	static void crowd() {
		clearPlayers();
		clearNpcs();
		alice = player("Alice", MID_X - 2, MID_Z);
		bob = player("Bob", MID_X + 2, MID_Z);
		dave = player("Dave", MID_X, MID_Z - 2);
		friends("Alice");
		clan("Bob");
		goblin = npc("Goblin", MID_X + 1, MID_Z + 1, false);
		mole = npc("Baby mole", MID_X - 1, MID_Z + 1, true);
		prince = npc("Prince black dragon", MID_X + 1, MID_Z - 1, true);
		client.followerNpcIndex = prince;
	}

	/**
	 * One frame's worth of putting things in the scene, exactly as drawScene does it: the hiders asked
	 * once, then the client's own push methods. Returns the entities the scene was handed.
	 */
	static java.util.List<ModelSource> push() {
		client.scene = new jagex2.dash3d.World3D(client.levelHeightmap, 104, 4, 104);
		client.sceneCycle++;
		try {
			java.lang.reflect.Field f = Client.class.getDeclaredField("hidingEntities");
			f.setAccessible(true);
			f.setBoolean(client, manager.refreshEntityHiders());
		} catch (Throwable error) {
			check(false, "the client has its once-a-frame switch (" + error + ")");
		}
		client.pushNpcs(true);
		client.pushPlayers(true);
		client.pushNpcs(false);
		client.pushPlayers(false);
		client.pushProjectiles();
		java.util.List<ModelSource> in = new java.util.ArrayList<ModelSource>();
		for (int i = 0; i < client.scene.field1020; i++) {
			in.add(client.scene.field1021[i].field80);
		}
		return in;
	}

	static boolean has(java.util.List<ModelSource> scene, ModelSource thing) {
		for (int i = 0; i < scene.size(); i++) {
			if (scene.get(i) == thing) {
				return true;
			}
		}
		return false;
	}

	static void sceneTests() {
		crowd();
		manager.setEnabled(entry, false);
		java.util.List<ModelSource> all = push();
		check(all.size() == 7, "with the plugin off, all seven - you, three players, three npcs - are put in the scene ("
			+ all.size() + ")");
		check(!manager.refreshEntityHiders(), "...and nothing is hiding, so every check below it is one boolean");
		manager.setEnabled(entry, true);
		plugin = (EntityHiderPlugin) plugin();

		java.util.List<ModelSource> scene = push();
		check(!has(scene, dave), "the stranger is not put in the scene: neither renderer draws them and nothing picks them");
		check(has(scene, alice) && has(scene, bob), "the friend and the clan-mate are");
		check(has(scene, Client.localPlayer), "and so are you");
		check(has(scene, client.npcs[goblin]) && has(scene, client.npcs[mole]) && has(scene, client.npcs[prince]),
			"and every npc, until asked");

		set("self", "true");
		check(!has(push(), Client.localPlayer), "hide yourself: you are not in the scene");
		set("self", "false");

		set("npcNames", "Goblin");
		scene = push();
		check(!has(scene, client.npcs[goblin]) && has(scene, client.npcs[mole]), "a named npc is not in the scene, the rest are");
		set("npcNames", "");
		set("yourPet", "true");
		scene = push();
		check(!has(scene, client.npcs[prince]) && has(scene, client.npcs[mole]),
			"YOUR PET IS THE ONE THE FOLLOWER SLOT NAMES: the prince goes and the other player's mole stays");
		set("yourPet", "false");
		set("otherPets", "true");
		scene = push();
		check(has(scene, client.npcs[prince]) && !has(scene, client.npcs[mole]),
			"other players' pets: the mole, a follower that is not yours, goes");
		client.followerNpcIndex = -1;
		check(!has(push(), client.npcs[prince]), "and with no pet of your own, the prince is somebody else's too");
		client.followerNpcIndex = prince;
		set("otherPets", "false");

		// Two players on one tile: the client puts only the first in, so a hidden first one must not
		// take the tile from a shown second.
		clearPlayers();
		ClientPlayer hidden = player("Dave", MID_X, MID_Z - 2);
		ClientPlayer shown = player("Alice", MID_X, MID_Z - 2);
		scene = push();
		check(!has(scene, hidden) && has(scene, shown),
			"a hidden player standing on a friend's tile does not take the tile from them");

		// The software renderer and the GPU plugin both draw what the scene holds; the GPU one must
		// not reach past it to the client's own arrays, or a hidden player would still be drawn.
		String gpu = read("src/gpu/java/jagex2/client/plugin/builtin/GpuScene.java");
		check(gpu.length() > 0 && gpu.indexOf(".players[") < 0 && gpu.indexOf(".npcs[") < 0
				&& gpu.indexOf("playerIds") < 0 && gpu.indexOf("npcIds") < 0,
			"GpuScene draws from the scene and never reads the client's player or npc arrays");
	}

	// ---------------------------------------------------------------- 4

	static boolean overhead(ClientEntity entity, int npcIndex) {
		try {
			java.lang.reflect.Field f = Client.class.getDeclaredField("hidingEntities");
			f.setAccessible(true);
			f.setBoolean(client, manager.refreshEntityHiders());
		} catch (Throwable error) {
			check(false, "the client has its once-a-frame switch (" + error + ")");
		}
		return ((Boolean) call(client, "hiddenOverhead", new Class<?>[] { ClientEntity.class, int.class }, entity,
			Integer.valueOf(npcIndex))).booleanValue();
	}

	static void overheadTests() {
		crowd();
		check(overhead(dave, -1), "the words and hitsplats over a hidden player are not drawn");
		check(!overhead(alice, -1), "a shown one keeps them");
		check(!overhead(Client.localPlayer, -1), "and so do you");
		set("selfOverhead", "true");
		check(overhead(Client.localPlayer, -1), "until the words over you are hidden");
		set("selfOverhead", "false");
		set("othersOverhead", "false");
		check(!overhead(dave, -1), "a hidden player's words can be kept");
		set("othersOverhead", "true");
		set("npcNames", "Goblin");
		check(overhead(client.npcs[goblin], goblin) && !overhead(client.npcs[mole], mole),
			"a hidden npc's hitsplats go with it");
		set("npcNames", "");
		String src = read("src/main/java/jagex2/client/Client.java");
		check(src.indexOf("if (var19 != null && var19.method351() && !this.hiddenOverhead(var19,") > 0,
			"draw2DEntityElements asks before drawing anything over anyone");
	}

	// ---------------------------------------------------------------- 5

	static void edgeTests() {
		crowd();
		SpotAnimType.field1297 = new SpotAnimType[] { new SpotAnimType() };
		ClientProj arrow = new ClientProj(0, 0, 0, MID_Z * 128 + 64, 0, Client.loopCycle + 1000, 0, 0, 100,
			MID_X * 128 + 64, Client.loopCycle - 1);
		arrow.field976 = MID_X * 128 + 64;
		arrow.field977 = MID_Z * 128 + 64;
		client.projectiles.push(arrow);
		check(has(push(), arrow), "a projectile in flight is in the scene out of the box");
		set("projectiles", "true");
		check(!has(push(), arrow), "and is not with projectiles hidden");
		check(client.projectiles.head() == arrow, "...though it is still in flight, so turning the switch off shows it where it has got to");
		set("projectiles", "false");
		client.projectiles.clear();

		// A hider that throws is asked for everyone every frame, so it is not given a second chance:
		// its plugin goes off, and this frame shows everyone.
		try {
			java.lang.reflect.Field f = jagex2.client.plugin.Plugin.class.getDeclaredField("entityHider");
			f.setAccessible(true);
			f.set(plugin, new EntityHider() {

				public boolean hidePlayer(String name, boolean self, boolean overhead) {
					throw new IllegalStateException("boom");
				}
			});
		} catch (Throwable error) {
			check(false, "a throwing hider can be installed (" + error + ")");
		}
		java.util.List<ModelSource> scene = push();
		// You are asked about first, so you are the one the throw lands on.
		check(has(scene, Client.localPlayer) && has(scene, dave) && has(scene, alice),
			"a hider that throws hides nobody - not even the one it threw on");
		check(!entry.isEnabled(), "...and its plugin is turned off");
		check(has(push(), dave) && !manager.refreshEntityHiders(), "and the next frame asks nobody");

		manager.setEnabled(entry, true);
		plugin = (EntityHiderPlugin) plugin();
		check(!has(push(), dave), "turned back on, it hides again");
		manager.setEnabled(entry, false);
		check(has(push(), dave), "TURNED OFF, EVERYONE IS BACK at once");
	}
}
