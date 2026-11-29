package jagex2.client.plugin.event;

/**
 * Your player has been told to play an animation. RuneLite's AnimationChanged, for the local
 * player only.
 *
 * For an action the server confirms with nothing but a movement - the dragonfire shield's blast
 * says nothing in the chat - this is the only thing the client sees. Posted as the player update
 * arrives, before that tick's {@link GameTick}, with the id the server sent, whether or not the
 * client then plays it over what is already playing.
 *
 * ONLY YOU, for the same reason as {@link GraphicChanged}.
 */
public final class AnimationChanged {

	/** The seq id, as the content's pack/seq.pack numbers it. -1 for "stop". */
	public final int animation;

	public AnimationChanged(int animation) {
		this.animation = animation;
	}
}
