package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.EntityHider;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;

/**
 * RuneLite's Entity Hider: other players, your friends, your clan chat, yourself, npcs by name,
 * pets and projectiles, each taken off your screen with a switch - a crowded bank, a world event
 * with forty people stood on the boss, a pet that will sit on the one tile you need to click.
 *
 * HIDDEN MEANS NOT THERE, ON THIS SCREEN. The client asks before it puts a player or an npc in the
 * scene (see EntityHider), so a hidden one is drawn by neither the software renderer nor the GPU
 * plugin and is not under the mouse either: no right-click rows, nothing to misclick. Nothing is
 * sent, and everybody else still sees them - and so does the server, which is why a hidden npc can
 * still hit you. Turning the plugin off puts them all back at once.
 *
 * THE WORDS AND HITSPLATS OVER SOMEONE are asked about separately, because RuneLite does and
 * because players set them separately: "hide the people at the bank, but not my own hitsplats".
 * A hidden player's overhead goes with them unless the player asks to keep it; your own is its own
 * switch, so it can go even while you are drawn.
 *
 * WHO IS A FRIEND is the client's own friends list, and a clan-mate is someone in the channel you
 * are in now - the same answers Player indicators uses. A friend in your clan is a friend. Your pet
 * is the one the server says is following you; anyone else's is an npc whose config marks it as a
 * follower. "Every npc" leaves your pet alone, since it has a switch of its own.
 *
 * NPCS BY NAME are matched whole and without caring about case - "Man" does not hide a "Woman" -
 * with "*" standing for anything, as RuneLite's list does: "*impling" hides every impling.
 */
@PluginDescriptor(
	name = "Entity hider",
	description = "Takes other players, npcs, pets and projectiles off your screen",
	key = "entity-hider",
	apiLevel = 20
)
public final class EntityHiderPlugin extends Plugin {

	@ConfigItem(keyName = "others", name = "Hide other players",
		description = "Anyone who is neither a friend nor in your clan chat")
	public boolean others = true;

	@ConfigItem(keyName = "friends", name = "Hide your friends")
	public boolean friends = false;

	@ConfigItem(keyName = "clan", name = "Hide people in your clan chat")
	public boolean clan = false;

	@ConfigItem(keyName = "othersOverhead", name = "Hide the words and hitsplats over hidden players")
	public boolean othersOverhead = true;

	@ConfigItem(keyName = "self", name = "Hide yourself")
	public boolean self = false;

	@ConfigItem(keyName = "selfOverhead", name = "Hide the words and hitsplats over you")
	public boolean selfOverhead = false;

	@ConfigItem(keyName = "npcs", name = "Hide every npc", description = "Your own pet has a switch of its own")
	public boolean npcs = false;

	@ConfigItem(keyName = "npcNames", name = "Npcs to hide, comma separated",
		description = "Whole names; * stands for anything, so *impling hides every impling")
	public String npcNames = "";

	@ConfigItem(keyName = "yourPet", name = "Hide your own pet")
	public boolean yourPet = false;

	@ConfigItem(keyName = "otherPets", name = "Hide other players' pets")
	public boolean otherPets = false;

	@ConfigItem(keyName = "projectiles", name = "Hide projectiles", description = "Arrows, spells, a dragon's fire")
	public boolean projectiles = false;

	protected void startUp() {
		this.setEntityHider(new EntityHider() {

			public boolean hidePlayer(String name, boolean isSelf, boolean overhead) {
				return EntityHiderPlugin.this.hidesPlayer(name, isSelf, overhead);
			}

			public boolean hideNpc(int npcId, String name, boolean isYourPet, boolean someonesPet, boolean overhead) {
				return EntityHiderPlugin.this.hidesNpc(name, isYourPet, someonesPet);
			}

			public boolean hideProjectiles() {
				return EntityHiderPlugin.this.projectiles;
			}
		});
	}

	/** Package-visible for the test. Cheap first: a friends lookup is a walk of the list. */
	boolean hidesPlayer(String name, boolean isSelf, boolean overhead) {
		if (isSelf) {
			return overhead ? this.selfOverhead : this.self;
		}
		if (!this.others && !this.friends && !this.clan) {
			return false;
		}
		boolean hidden;
		if (this.ctx.isFriend(name)) {
			hidden = this.friends;
		} else if (this.ctx.isClanMember(name)) {
			hidden = this.clan;
		} else {
			hidden = this.others;
		}
		return hidden && (!overhead || this.othersOverhead);
	}

	/** The npc itself and the words over it are one answer: a hidden npc's hitsplat floats over nothing. */
	boolean hidesNpc(String name, boolean isYourPet, boolean someonesPet) {
		if (isYourPet) {
			return this.yourPet;
		}
		if (someonesPet && this.otherPets) {
			return true;
		}
		return this.npcs || named(name, this.npcNames);
	}

	/** Whether a name is on the comma-separated list, whole, ignoring case, with * for anything. */
	static boolean named(String name, String list) {
		if (name == null || list == null || list.trim().length() == 0) {
			return false;
		}
		String[] terms = list.split(",");
		for (int i = 0; i < terms.length; i++) {
			String term = terms[i].trim();
			if (term.length() > 0 && wildcard(term.toLowerCase(), name.trim().toLowerCase())) {
				return true;
			}
		}
		return false;
	}

	/** A glob with only "*", matched over the whole of the text. Iterative, so no pattern backtracks forever. */
	static boolean wildcard(String pattern, String text) {
		int p = 0;
		int t = 0;
		int star = -1;
		int resume = 0;
		while (t < text.length()) {
			if (p < pattern.length() && pattern.charAt(p) != '*' && pattern.charAt(p) == text.charAt(t)) {
				p++;
				t++;
			} else if (p < pattern.length() && pattern.charAt(p) == '*') {
				star = p++;
				resume = t;
			} else if (star >= 0) {
				p = star + 1;
				t = ++resume;
			} else {
				return false;
			}
		}
		while (p < pattern.length() && pattern.charAt(p) == '*') {
			p++;
		}
		return p == pattern.length();
	}
}
