package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameTick;

/**
 * RuneLite's Metronome: a sound on every game tick, or every few, to keep time by - tick-manipulated
 * skilling, prayer flicking, eating on the beat. "Tick" and "tock" alternate, and the tock is off
 * unless it is given a volume, so by default every beat is a tick.
 *
 * THE SOUNDS ARE POP2 AND POP1 (synth 476 and 475). RuneLite uses the Grand Exchange's "up amount"
 * and "down amount" plops, which this game has neither of - it has no Grand Exchange and its sound
 * effects are 2006's. pop2 and pop1 are the closest thing in the cache: a short pop each, about 50
 * milliseconds of sound, pop2 the higher of the two (some 1700 Hz to pop1's 1000) - as the up plop
 * is above the down one. A tick sound longer than that would run into the next at one tick a beat,
 * and the metronome is only as good as the edge of its click.
 *
 * ITS OWN VOLUME, NOT THE GAME'S. RuneLite plays these at the volume set here whatever the game's
 * sound effect volume is (it sets the game's volume for the length of the call and puts it back),
 * so a player with sound effects off still hears the beat they asked for. ctx.playSound(id, volume)
 * does the same without touching the game's setting, and plays straight away rather than queuing
 * behind the sounds the server sent that tick. 0 to 127 is RuneLite's scale: 96 is its
 * "medium high", 127 its "high".
 *
 * COUNTED IN SERVER TICKS (GameTick, the player-info packet), as RuneLite counts GameTick: the beat
 * is the game's clock, and stops while the connection does.
 */
@PluginDescriptor(
	name = "Metronome",
	description = "Play a sound on a specified tick to aid in efficient skilling",
	key = "metronome",
	apiLevel = 27
)
public final class MetronomePlugin extends Plugin {

	/** synth.pack: pop2, the higher - the tick. */
	static final int TICK_SOUND = 476;
	/** synth.pack: pop1, the lower - the tock. */
	static final int TOCK_SOUND = 475;

	/** RuneLite's SoundEffectVolume: MUTED, MEDIUM_HIGH and HIGH. */
	static final int VOLUME_MUTED = 0;
	static final int VOLUME_MEDIUM_HIGH = 96;
	static final int VOLUME_MAX = 127;

	@ConfigItem(keyName = "tickCount", name = "Tick count",
		description = "Configures the tick on which a sound will be played.")
	public int tickCount = 1;

	@ConfigItem(keyName = "tickVolume", name = "Tick volume",
		description = "Configures the volume of the tick sound. A value of 0 will disable tick sounds.")
	public int tickVolume = VOLUME_MEDIUM_HIGH;

	@ConfigItem(keyName = "tockVolume", name = "Tock volume",
		description = "Configures the volume of the tock sound. A value of 0 will disable tock sounds.")
	public int tockVolume = VOLUME_MUTED;

	private int tickCounter;
	private boolean shouldTock;

	/** The last beat played, sound and volume - what a test reads, since the voices are not. */
	int lastSound = -1;
	int lastVolume;

	protected void shutDown() {
		this.tickCounter = 0;
		this.shouldTock = false;
		this.lastSound = -1;
	}

	@Subscribe
	public void onGameTick(GameTick tick) {
		if (this.tickCount <= 0) {
			return;
		}
		if (++this.tickCounter % this.tickCount != 0) {
			return;
		}
		int tock = volume(this.tockVolume);
		int tickVol = volume(this.tickVolume);
		if (this.shouldTock && tock > 0) {
			this.play(TOCK_SOUND, tock);
		} else if (tickVol > 0) {
			this.play(TICK_SOUND, tickVol);
		}
		this.shouldTock = !this.shouldTock;
	}

	private void play(int sound, int volume) {
		this.lastSound = sound;
		this.lastVolume = volume;
		this.ctx.playSound(sound, volume);
	}

	/** A volume setting on RuneLite's 0..127 range, as its @Range keeps it. */
	static int volume(int value) {
		return value < 0 ? 0 : value > VOLUME_MAX ? VOLUME_MAX : value;
	}
}
