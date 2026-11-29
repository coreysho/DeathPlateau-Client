package jagex2.client.plugin.event;

/**
 * A graphic (a spot animation) has been put on YOUR player - the ice over your feet when a Barrage
 * lands, the glow when you cast Vengeance. RuneLite's GraphicChanged, for the local player only.
 *
 * WHAT IT IS FOR. Some effects tell the player about themselves only through a picture: nothing is
 * said in the chat when you are frozen, or when you cast Vengeance on yourself, and the graphic is
 * the only thing the client is sent. A timer for one of those starts here.
 *
 * ONLY YOU. Other players' and npcs' graphics are not posted; a plugin reading them would be
 * reading what other people are doing to each other, and nothing here needs it.
 *
 * Posted as the player update arrives, which is the server tick the graphic was sent on - before
 * that tick's {@link GameTick}. {@link #delay} is how many client cycles (20 ms each) the client
 * waits before drawing it, which for a spell is how long the projectile is in the air.
 */
public final class GraphicChanged {

	/** The spotanim id, as the content's pack/spotanim.pack numbers it. -1 for "none". */
	public final int graphic;

	/** Client cycles before it is drawn, 50 to a second. */
	public final int delay;

	public GraphicChanged(int graphic, int delay) {
		this.graphic = graphic;
		this.delay = delay;
	}
}
