package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.OverlayGraphics;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.GameTick;

/**
 * Castle Wars: your team, the time left and the score, in a box while you are in a game, and a
 * notification when the game you are waiting for starts.
 *
 * WHERE THIS COMES FROM. RuneLite has no Castle Wars plugin of its own in its core set; the box is
 * built the way its minigame overlays are (a title, one fact a line), from what this game's own
 * Castle Wars overlays draw - the score as flags captured, each side's standard Safe, Taken or
 * Dropped, and the minutes left (inter_215.if / inter_218.if) - so the box says what the game
 * says, in one place and readable, with the clock to the second once a minute has turned over.
 * See CastleWarsGame for the varps, all of which the server already sends.
 */
@PluginDescriptor(
	name = "Castle Wars",
	description = "Your team, the time left and the score in a Castle Wars game, and a notice when it starts",
	key = "castle-wars",
	apiLevel = 17
)
public final class CastleWarsPlugin extends Plugin {

	@ConfigItem(keyName = "showGame", name = "Show the game box",
		description = "Team, time left and score while you are in a game")
	public boolean showGame = true;

	@ConfigItem(keyName = "showWaiting", name = "Show it in the waiting room",
		description = "Your team and the time until the next game starts")
	public boolean showWaiting = true;

	@ConfigItem(keyName = "showFlags", name = "Show the standards",
		description = "Whether each side's standard is safe, taken or dropped")
	public boolean showFlags = true;

	@ConfigItem(keyName = "notifyStart", name = "Notify when a game starts",
		description = "When the game you are waiting for begins")
	public boolean notifyStart = true;

	@ConfigItem(keyName = "font", name = "Text size", choices = {
		OverlayGraphics.FONT_CHOICE_SMALL,
		OverlayGraphics.FONT_CHOICE_NORMAL,
		OverlayGraphics.FONT_CHOICE_BOLD
	})
	public String font = OverlayGraphics.FONT_CHOICE_SMALL;

	static final String TITLE = "Castle Wars";
	static final String STARTED = "Your Castle Wars game has started.";
	/** inter_221.if com_0's text when the timer reads 0. */
	static final String WAITING_FOR_PLAYERS = "Waiting for players to join the other team.";

	static final int SARADOMIN_COLOUR = 0x5FA8FF;
	static final int ZAMORAK_COLOUR = 0xFF5050;
	static final int TEXT = 0xFFFFFF;

	/**
	 * Where the box starts before the player drags it (hold Alt): against the right edge, below
	 * the waiting room's line (inter_221 com_0, y 51-65). The game's own overlays keep to the left
	 * column and the top middle (inter_215/218), so the right-hand side is the free one.
	 */
	static final int MARGIN = 6;
	static final int Y = 70;

	CastleWarsGame game = new CastleWarsGame();

	/** How many start notices this plugin has given, for the test to count. */
	int notices;

	@Override
	protected void startUp() {
		this.game = new CastleWarsGame();
		this.addOverlay(new Overlay() {

			public void render(OverlayGraphics g) {
				CastleWarsPlugin.this.draw(g);
			}
		});
	}

	@Override
	protected void shutDown() {
		this.game = new CastleWarsGame();
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		this.game = new CastleWarsGame();
	}

	@Subscribe
	public void onGameTick(GameTick event) {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		int cloak = CastleWarsGame.cloakTeam(this.ctx.countWornObj(CastleWarsGame.CLOAK_SARADOMIN),
			this.ctx.countWornObj(CastleWarsGame.CLOAK_ZAMORAK));
		int main = this.ctx.isVarpSent(CastleWarsGame.VARP_MAIN) ? this.ctx.getVarp(CastleWarsGame.VARP_MAIN) : -1;
		boolean started = this.game.tick(this.ctx.getWorldX(), this.ctx.getWorldZ(), cloak,
			this.ctx.getVarp(CastleWarsGame.VARP_ZAMORAK), this.ctx.getVarp(CastleWarsGame.VARP_SARADOMIN),
			this.ctx.getVarp(CastleWarsGame.VARP_TIMER), main);
		if (started && this.notifyStart) {
			this.notices++;
			this.ctx.notify(STARTED);
		}
	}

	static int teamColour(int team) {
		return team == CastleWarsGame.SARADOMIN ? SARADOMIN_COLOUR
			: team == CastleWarsGame.ZAMORAK ? ZAMORAK_COLOUR : TEXT;
	}

	/** The box's lines, or none where nothing is to be shown. Colours in step, in {@code colours}. */
	List<String> lines(List<Integer> colours) {
		List<String> out = new ArrayList<String>();
		CastleWarsGame game = this.game;
		boolean inGame = game.place == CastleWarsGame.GAME && this.showGame;
		boolean waiting = game.place == CastleWarsGame.WAITING && this.showWaiting;
		if (!inGame && !waiting) {
			return out;
		}
		add(out, colours, "Team: " + CastleWarsGame.teamName(game.team), teamColour(game.team));
		if (waiting) {
			add(out, colours, game.timer <= 0 ? WAITING_FOR_PLAYERS : "Next game: " + game.timeText(), TEXT);
			return out;
		}
		add(out, colours, "Time left: " + game.timeText(), TEXT);
		add(out, colours, side(game, CastleWarsGame.SARADOMIN), SARADOMIN_COLOUR);
		add(out, colours, side(game, CastleWarsGame.ZAMORAK), ZAMORAK_COLOUR);
		if (game.caps >= 0) {
			add(out, colours, "Your captures: " + game.caps, TEXT);
			add(out, colours, "Your kills: " + game.kills, TEXT);
		}
		return out;
	}

	/** "Saradomin: 2 captured, standard safe". */
	String side(CastleWarsGame game, int team) {
		String line = CastleWarsGame.teamName(team) + ": " + game.score[team] + " captured";
		return this.showFlags ? line + ", standard " + CastleWarsGame.flagText(game.flag[team]) : line;
	}

	private static void add(List<String> lines, List<Integer> colours, String line, int colour) {
		lines.add(line);
		if (colours != null) {
			colours.add(colour);
		}
	}

	private void draw(OverlayGraphics g) {
		if (this.ctx == null || !this.ctx.isLoggedIn()) {
			return;
		}
		List<Integer> colours = new ArrayList<Integer>();
		List<String> lines = this.lines(colours);
		if (lines.isEmpty()) {
			return;
		}
		int[] rgb = new int[colours.size()];
		for (int i = 0; i < rgb.length; i++) {
			rgb[i] = colours.get(i);
		}
		g.setFont(OverlayGraphics.fontFor(this.font));
		String[] text = lines.toArray(new String[0]);
		int width = MinigameBox.size(g, TITLE, text)[0];
		MinigameBox.draw(g, g.width() - width - MARGIN, Y, TITLE, TEXT, text, rgb);
	}
}
