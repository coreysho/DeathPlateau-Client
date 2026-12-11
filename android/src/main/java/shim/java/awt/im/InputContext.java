package shim.java.awt.im;

import java.util.Locale;

/** java.awt.im.InputContext: only asked for its locale, for the key diagnostics log. */
public class InputContext {

	private static final InputContext INSTANCE = new InputContext();

	public static InputContext getInstance() {
		return INSTANCE;
	}

	public Locale getLocale() {
		return Locale.getDefault();
	}
}
