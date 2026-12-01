package jagex2.client.plugin.event;

/**
 * A key came off the client's key queue, before the game looks at it. Codes are the client's own,
 * not AWT's: printable keys are their character, and the rest are the constants on GameShell
 * (KEY_ESCAPE, KEY_ALT) or the client's F-key range, 1008 for F1 up to 1019 for F12.
 *
 * {@link #consume()} swallows the key so the game never sees it, which is what a plugin with a
 * hotkey wants - otherwise its key also goes into the chat box. Keys only reach here while in game,
 * and never while a client panel (settings, swaps, ground items, plugins) is open and eating input.
 */
public final class KeyPressed {

	public final int key;

	private boolean consumed;

	/** The class that consumed it, for the key diagnostics in dev-client.log. */
	private String consumedBy;

	public KeyPressed(int key) {
		this.key = key;
	}

	public void consume() {
		this.consumed = true;
		if (this.consumedBy == null) {
			// Who, for dev-client.log (KeyDiagnostics): the caller is the plugin's handler. Only
			// paid when a key is consumed, which is a hotkey press or a key held back while locked.
			StackTraceElement[] stack = new Throwable().getStackTrace();
			if (stack.length > 1) {
				String name = stack[1].getClassName();
				this.consumedBy = name.substring(name.lastIndexOf('.') + 1);
			}
		}
	}

	/** The simple name of the class that consumed it, or null. */
	public String consumedBy() {
		return this.consumedBy;
	}

	public boolean isConsumed() {
		return this.consumed;
	}
}
