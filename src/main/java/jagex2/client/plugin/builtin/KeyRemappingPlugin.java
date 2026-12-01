package jagex2.client.plugin.builtin;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jagex2.client.GameShell;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.GameStateChanged;
import jagex2.client.plugin.event.KeyPressed;

/**
 * RuneLite's Key Remapping: the chat line is locked until you press Enter, and while it is, W A S
 * D turn the camera as the arrow keys do, and another key can stand in for Escape or for space in
 * a conversation.
 *
 * HOW THIS CLIENT TAKES KEYS, which is what decided the shape of it.
 * <ul>
 * <li>GameShell.keyPressed turns AWT's key into the client's own code - the arrows are 1-4, Escape
 *     7, F1 to F12 1008-1019, a printable key its character - and does two things with it: marks it
 *     HELD in actionKey[], and, above 4, puts it on the key queue. The camera reads only the held
 *     table (Client.updateOrbitCamera: actionKey[1] and [2] yaw, [3] and [4] pitch), so the arrows
 *     never reach the queue at all. That is why the remap is asked from the listener itself
 *     (Plugin.remapKey, on the input thread): answering W as 3 there marks the up arrow held and
 *     its release lets it go, exactly as RuneLite's KeyRemappingListener rewrites the KeyEvent.</li>
 * <li>Client.handleInputKey takes the queue, and a key reaches the chat line only in its last
 *     branch: no friend's name or private message being typed, no "Enter amount", no bank search,
 *     no report-abuse name, no bank PIN keypad, no conversation in the chatbox and no full-screen
 *     interface. ctx.isChatInputFocused is that test. While it holds and chat is locked, this
 *     plugin swallows printable keys (KeyPressed, on the game thread), so nothing goes onto the
 *     line; while any OTHER text box is open, ctx.isTextInputOpen, every key is left alone - you
 *     can always type a bank search or an amount. The sidebar's own text boxes are Swing fields
 *     and never send keys to the game in the first place.</li>
 * <li>Space already continues a conversation and Escape already closes an interface - the F9
 *     panel's "Space advances dialogue" and "Escape closes interfaces", both on unless switched
 *     off. So the Space and ESC settings here are, as in RuneLite, a key that stands in for them.</li>
 * </ul>
 *
 * WHAT IS LEFT OUT: RuneLite's F-key section, on the owner's word - no key opens a side tab. The
 * client never had F-key tabs, so neither the number keys nor F1-F12 switch tabs here, and F7, F8
 * and F9 stay the client's world map, plugin sidebar and settings. Also RuneLite's Control remap
 * (this client's Ctrl is only the run-on-click flag sent with a walk), and its per-modifier bindings
 * (a binding here is a plain key; shift does not change it).
 *
 * LOCKING, as RuneLite does it: Enter, '/' or ':' on the chat line unlocks (Enter is swallowed so a
 * line left over from before cannot be sent by it; '/' and ':' are typed, since they start a clan
 * message and a command). Enter sends and locks again; Escape locks and empties the line; Backspace
 * that leaves the line empty locks it. Every login starts locked.
 */
@PluginDescriptor(
	name = "Key Remapping",
	description = "Allows use of WASD keys for camera movement with 'Press Enter to Chat'",
	key = "key-remapping",
	apiLevel = 18
)
public final class KeyRemappingPlugin extends Plugin {

	/** RuneLite's words for a locked chat line (KeyRemappingPlugin.PRESS_ENTER_TO_CHAT). */
	static final String PRESS_ENTER_TO_CHAT = "Press Enter to Chat...";

	// ---- Camera, RuneLite's "Camera remapping" section.

	@ConfigItem(keyName = "cameraRemap", name = "Remap camera",
		description = "Configures whether the camera movement uses remapped keys.")
	public boolean cameraRemap = true;

	@ConfigItem(keyName = "up", name = "Camera up key", description = "The key which will replace up.")
	public String up = "W";

	@ConfigItem(keyName = "down", name = "Camera down key", description = "The key which will replace down.")
	public String down = "S";

	@ConfigItem(keyName = "left", name = "Camera left key", description = "The key which will replace left.")
	public String left = "A";

	@ConfigItem(keyName = "right", name = "Camera right key", description = "The key which will replace right.")
	public String right = "D";

	// ---- Escape and space.

	@ConfigItem(keyName = "esc", name = "ESC", description = "The key which will replace Escape.")
	public String esc = "Esc";

	@ConfigItem(keyName = "space", name = "Space",
		description = "The key which will replace space when dialogs are open.")
	public String space = "Space";

	/** The client's code for Enter and Backspace (GameShell.keyPressed). */
	static final int ENTER = 10;
	static final int BACKSPACE = 8;

	/** No key: what an empty or unreadable binding is. */
	static final int NONE = -1;

	// ---- State. Written on the input thread (remapKey) and read on the game thread, or both.

	/** The chat line is unlocked: keys type, and nothing is remapped. */
	volatile boolean typing;

	/** Escape locked the line on the input thread; the game thread swallows it and empties the line. */
	volatile boolean clearOnEscape;

	/**
	 * What each held key was answered as, by AWT key code, so its release lets go of the same
	 * thing even if the lock changed while it was down (RuneLite's {@code modified} map).
	 */
	private final Map<Integer, Integer> modified = new ConcurrentHashMap<Integer, Integer>();

	protected void startUp() {
		this.typing = false;
		this.clearOnEscape = false;
		this.modified.clear();
		this.ctx.requestChatRedraw();
	}

	protected void shutDown() {
		this.typing = false;
		this.clearOnEscape = false;
		this.ctx.requestChatRedraw();
	}

	// ------------------------------------------------------------------ the input thread

	protected int remapKey(int code, int key, boolean pressed) {
		if (!pressed) {
			Integer was = this.modified.remove(code);
			return was == null ? key : was.intValue();
		}
		// Another text box has the keyboard: a bank search, an amount, a name. Never touch a key.
		if (!this.ctx.isLoggedIn() || this.ctx.isTextInputOpen()) {
			return key;
		}
		boolean chatLine = this.ctx.isChatInputFocused();
		if (this.typing) {
			if (chatLine && key == ENTER) {
				this.lock(); // the line goes as it always does, and chat is locked again
			} else if (chatLine && key == GameShell.KEY_ESCAPE) {
				this.lock();
				this.clearOnEscape = true; // swallowed and the line emptied, on the game thread
			}
			return key;
		}
		if (chatLine && (key == ENTER || key == '/' || key == ':')) {
			this.typing = true;
			this.ctx.requestChatRedraw();
			// Enter only unlocks; '/' and ':' are the first letter of a clan message or a command
			return key == ENTER ? 0 : key;
		}
		boolean dialogue = this.ctx.isDialogueOpen();
		int mapped = this.mapLocked(code, dialogue, dialogue && !this.ctx.getDialogueOptions().isEmpty());
		if (mapped == NONE) {
			return key;
		}
		this.modified.put(code, mapped);
		return mapped;
	}

	/**
	 * What a key is while chat is locked, or {@link #NONE} to leave it alone. RuneLite's order:
	 * the camera, then Escape when no conversation is open, then space when a conversation that is
	 * not an options box is open (that one never listens for space). No key opens a side tab.
	 */
	int mapLocked(int code, boolean dialogue, boolean optionsDialogue) {
		if (this.cameraRemap) {
			if (code == keyCode(this.up)) {
				return 3;
			}
			if (code == keyCode(this.down)) {
				return 4;
			}
			if (code == keyCode(this.left)) {
				return 1;
			}
			if (code == keyCode(this.right)) {
				return 2;
			}
		}
		if (!dialogue && code == keyCode(this.esc)) {
			return GameShell.KEY_ESCAPE;
		}
		if (dialogue && !optionsDialogue && code == keyCode(this.space)) {
			return ' ';
		}
		return NONE;
	}

	private void lock() {
		this.typing = false;
		this.ctx.requestChatRedraw();
	}

	// ------------------------------------------------------------------ the game thread

	@Subscribe
	public void onKeyPressed(KeyPressed event) {
		int key = event.key;
		if (key == GameShell.KEY_ESCAPE && this.clearOnEscape) {
			// RuneLite consumes it too, so Escape that leaves chat does not also close the bank
			this.clearOnEscape = false;
			event.consume();
			this.ctx.clearChatInput();
			return;
		}
		if (!this.ctx.isChatInputFocused()) {
			return;
		}
		if (this.typing) {
			// Backspace that leaves the line empty locks it (one character now, none once it is taken)
			if (key == BACKSPACE && this.ctx.getChatInput().length() <= 1) {
				this.lock();
			}
			return;
		}
		// Locked: nothing goes onto the line. Other plugins still see the key - a hotkey on a
		// letter works locked or not - and so do the client's own non-typing keys (Tab, Page Up).
		if (key == BACKSPACE || key >= 32 && key <= 126) {
			event.consume();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event) {
		// every login starts locked, with nothing held over from the last
		this.typing = false;
		this.clearOnEscape = false;
		this.modified.clear();
	}

	protected String chatInputText(String typed) {
		return this.typing ? null : PRESS_ENTER_TO_CHAT;
	}

	// ------------------------------------------------------------------ bindings

	/**
	 * The AWT key code a binding names, or {@link #NONE}: one letter, digit or punctuation key as
	 * it is printed on the key ("W", "1", "-"), or the words "Space" and "Esc". Case does not
	 * matter, and a letter is the same key shifted or not, because the code is the key's and not
	 * the character's - VK_W is 87 either way.
	 */
	static int keyCode(String binding) {
		if (binding == null) {
			return NONE;
		}
		String text = binding.trim();
		if (text.equalsIgnoreCase("space")) {
			return 32; // VK_SPACE
		}
		if (text.equalsIgnoreCase("esc") || text.equalsIgnoreCase("escape")) {
			return 27; // VK_ESCAPE
		}
		if (text.length() != 1) {
			return NONE;
		}
		char c = text.charAt(0);
		if (c >= 'a' && c <= 'z') {
			return c - 'a' + 'A'; // VK_A..VK_Z are the capitals
		}
		if (c >= 'A' && c <= 'Z' || c >= '0' && c <= '9') {
			return c; // VK_0..VK_9 too
		}
		switch (c) {
			case '-':
				return 45; // VK_MINUS
			case '=':
				return 61; // VK_EQUALS
			case ',':
				return 44; // VK_COMMA
			case '.':
				return 46; // VK_PERIOD
			case '/':
				return 47; // VK_SLASH
			case ';':
				return 59; // VK_SEMICOLON
			case '[':
				return 91; // VK_OPEN_BRACKET
			case ']':
				return 93; // VK_CLOSE_BRACKET
			case '\\':
				return 92; // VK_BACK_SLASH
			case '`':
				return 192; // VK_BACK_QUOTE
			case '\'':
				return 222; // VK_QUOTE
			default:
				return NONE;
		}
	}
}
