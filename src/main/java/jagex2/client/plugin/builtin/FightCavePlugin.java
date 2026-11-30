package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ChatMessage;
import jagex2.client.plugin.event.GameStateChanged;

/**
 * RuneLite's Fight Cave wave overlay: the wave you are on and the monsters of the next one, with
 * their combat levels, in a small box while you are in the TzHaar Fight Cave.
 *
 * WHAT IS TAKEN FROM RUNELITE. Its "Current wave" and "Next wave" sections, its "2x Ket-Zek -
 * Level 360" lines, and its choice of showing the current wave, the next or both.
 *
 * WHAT IS LEFT OUT. RuneLite's Fight Cave plugin also marks which prayer to use against TzTok-Jad's
 * next attack. Nothing in this client shows or advises on prayer (the owner's rule), so that half
 * is not here at all - no prayer icon, no attack-style warning, no Jad timer.
 *
 * HOW IT KNOWS THE WAVE. The server keeps the wave in %fightcave_wave, which is not sent to the
 * client (fightcave.varp:11-13, no transmit), but it says each one in chat: "@red@Wave N@bla@" when
 * you go in and each time a wave is cleared (fightcave.rs2:63 and :195). The cave is an instance,
 * so where you stand says nothing either; the chat lines in and out are what say you are inside.
 */
@PluginDescriptor(
	name = "Fight Cave",
	description = "The wave you are on and the monsters of the next one, in the TzHaar Fight Cave",
	key = "fight-cave",
	apiLevel = 15
)
public final class FightCavePlugin extends Plugin {

	static final String SHOW_BOTH = "Both";
	static final String SHOW_CURRENT = "Current wave";
	static final String SHOW_NEXT = "Next wave";

	@ConfigItem(keyName = "waveDisplay", name = "Waves shown",
		description = "The wave you are on, the next one, or both",
		choices = { SHOW_BOTH, SHOW_CURRENT, SHOW_NEXT })
	public String waveDisplay = SHOW_BOTH;

	@ConfigItem(keyName = "font", name = "Text size", choices = {
		OverlayGraphics.FONT_CHOICE_SMALL,
		OverlayGraphics.FONT_CHOICE_NORMAL,
		OverlayGraphics.FONT_CHOICE_BOLD
	})
	public String font = OverlayGraphics.FONT_CHOICE_SMALL;

	/** Chat type 0 is a game message, which is what mes() sends (Client.addMessage). */
	static final int CHAT_GAME = 0;

	// The content's own lines, word for word, colour tags taken off (ChatMatcher.strip).
	/** fightcave.rs2:45, as the cave is entered. */
	static final String ENTER = "You enter the TzHaar Fight Cave...";
	/** fightcave.rs2:48, when there was no instance free: you never got in. */
	static final String FULL = "The cave is full. Try again shortly.";
	/** fightcave.rs2:83, through the exit. */
	static final String LEAVE = "You leave the cave.";
	/** fightcave.rs2:242, after dying in the cave. */
	static final String DRAGGED_OUT = "The TzHaar drag you out of the cave.";
	/** fightcave.rs2:231, the run is over. */
	static final String JAD_DEFEATED = "You have defeated TzTok-Jad!";
	/** fightcave.rs2:63 and :195, "@red@Wave <n>@bla@". */
	static final String WAVE_PREFIX = "Wave ";

	/** The section headings' colour: RuneLite's orange. */
	static final int HEADING = 0xFF981F;
	static final int TEXT = 0xFFFFFF;

	/** Where the box starts before the player drags it (hold Alt). */
	private static final int X = 6;
	private static final int Y = 24;

	/** Whether the chat has put you in the cave, and the wave it last named (0 for none yet). */
	boolean inCave;
	int wave;

	@Override
	protected void startUp() {
		this.inCave = false;
		this.wave = 0;
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				FightCavePlugin.this.draw(g);
			}
		});
	}

	@Override
	protected void shutDown() {
		this.inCave = false;
		this.wave = 0;
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		// Logging out in the cave is leaving it (~fightcave_logout, fightcave.rs2:224-228).
		this.inCave = false;
		this.wave = 0;
	}

	@Subscribe
	public void onChatMessage(ChatMessage event) {
		if (event.type == CHAT_GAME) {
			this.chat(event.message);
		}
	}

	/** One game message. */
	void chat(String message) {
		String plain = ChatMatcher.strip(message).trim();
		if (plain.equals(ENTER)) {
			this.inCave = true;
			this.wave = 0;
		} else if (plain.equals(FULL) || plain.equals(LEAVE) || plain.equals(DRAGGED_OUT)
				|| plain.equals(JAD_DEFEATED)) {
			this.inCave = false;
			this.wave = 0;
		} else {
			int n = waveNumber(plain);
			if (n > 0) {
				this.inCave = true;
				this.wave = n;
			}
		}
	}

	/** The n of "Wave n", or 0 when the line is not one or n is not a wave of this cave. */
	static int waveNumber(String plain) {
		if (!plain.startsWith(WAVE_PREFIX)) {
			return 0;
		}
		String digits = plain.substring(WAVE_PREFIX.length());
		if (digits.length() == 0 || digits.length() > 2) {
			return 0;
		}
		for (int i = 0; i < digits.length(); i++) {
			if (!Character.isDigit(digits.charAt(i))) {
				return 0;
			}
		}
		int n = Integer.parseInt(digits);
		return n >= 1 && n <= FightCaveWaves.WAVES ? n : 0;
	}

	/** The box's lines and their colours, or nothing while you are not on a wave. */
	List<String> lines() {
		List<String> out = new ArrayList<String>();
		if (!this.inCave || this.wave < 1) {
			return out;
		}
		boolean current = !SHOW_NEXT.equals(this.waveDisplay);
		boolean next = !SHOW_CURRENT.equals(this.waveDisplay);
		if (current) {
			out.add(heading("Current wave", this.wave));
			out.addAll(FightCaveWaves.monsters(this.wave));
		}
		if (next) {
			if (this.wave >= FightCaveWaves.WAVES) {
				out.add(heading("Next wave", 0));
			} else {
				out.add(heading("Next wave", this.wave + 1));
				out.addAll(FightCaveWaves.monsters(this.wave + 1));
			}
		}
		return out;
	}

	/** "Current wave (12)", and "Next wave: none, this is the last" past 63. */
	static String heading(String what, int wave) {
		return wave > 0 ? what + " (" + wave + ")" : what + ": none, this is the last";
	}

	static boolean isHeading(String line) {
		return line.startsWith("Current wave") || line.startsWith("Next wave");
	}

	private void draw(OverlayGraphics g) {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		List<String> lines = this.lines();
		if (lines.isEmpty()) {
			return;
		}
		int[] colours = new int[lines.size()];
		for (int i = 0; i < colours.length; i++) {
			colours[i] = isHeading(lines.get(i)) ? HEADING : TEXT;
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		MinigameBox.draw(g, X, Y, null, TEXT, lines.toArray(new String[0]), colours);
	}
}
