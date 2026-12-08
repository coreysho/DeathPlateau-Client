package jagex2.client.plugin;

/**
 * The game window's mouse, handed to one plugin for a while (API 27): Screen markers, drawing a box
 * with a press and a drag. RuneLite's MouseListener, as ScreenMarkerMouseListener uses it.
 *
 * WHILE IT IS SET, A PRESS IS THE PLUGIN'S AND NOT THE GAME'S. A left or right press anywhere in
 * the game window is handed here and taken off the client, so it walks nobody, opens no menu and
 * clicks no button - which is the point: a player drawing a box over the inventory must not also
 * use the item under the first corner. The middle button is left alone, as RuneLite leaves it, so
 * the camera still turns. Set it only for as long as the plugin is waiting for a gesture, and take
 * it away again with {@code setMouseCapture(null)}; a plugin that stops loses it.
 *
 * In {@link Overlay#LAYER_TOP} coordinates - the game window's own - so what a plugin is told and
 * what it draws there line up. Called on the game thread, once a client cycle at most.
 */
public interface MouseCapture {

	/** A press: 1 for the left button, 2 for the right. */
	void pressed(int x, int y, int button);

	/** The left button is still held and the cursor has moved. */
	void dragged(int x, int y);

	/** The left button has been let go. */
	void released(int x, int y);
}
