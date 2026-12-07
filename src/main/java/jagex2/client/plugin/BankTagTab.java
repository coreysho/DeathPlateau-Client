package jagex2.client.plugin;

/**
 * One button in the bank's left margin, as {@link Plugin#setBankTagTabs} lays them out: a tag tab, or
 * the "new tag tab" button above them. RuneLite's Bank Tags tabs. API level 24.
 *
 * WHAT THE CLIENT DOES WITH IT. Draws it down the left side of the Old School bank with the bank's own
 * tab sprites and the item's picture on it, gives it a right-click menu of {@link #options()} with the
 * first as the left click, and tells the plugin - a
 * {@link jagex2.client.plugin.event.BankTagEvent} - when a row is chosen, an item from the bank is
 * dropped on it, or a tab is dragged onto another. The client owns the drawing and the mouse; the
 * plugin owns what the tabs mean.
 *
 * A ROW HERE DOES NOTHING IN THE CLIENT, as every plugin row does nothing: nothing is sent to the
 * server for it, and the bank's own nine tabs and their packets are untouched.
 */
public final class BankTagTab {

	/** The tab's name, shown as the menu's target after each option: "View tag tab food". */
	public final String name;

	/** The obj whose picture is drawn on it, or -1 for none - the new-tab button draws a plus. */
	public final int iconObj;

	/** Whether it is drawn as the open tab, in the bank tab's selected sprite. */
	public final boolean selected;

	private final String[] options;

	/**
	 * A button. {@code options} are its menu rows top first; the first is the left click. Colour tags
	 * ("@red@") are taken out of them, as the item menu's options are, so a row cannot pass for one of
	 * the game's own.
	 */
	public BankTagTab(String name, int iconObj, boolean selected, String... options) {
		this.name = name == null ? "" : name;
		this.iconObj = iconObj;
		this.selected = selected;
		int n = 0;
		String[] kept = new String[options == null ? 0 : options.length];
		for (int i = 0; i < kept.length; i++) {
			String o = options[i];
			if (o != null && o.trim().length() > 0) {
				kept[n++] = o.trim().replace("@", "");
			}
		}
		this.options = java.util.Arrays.copyOf(kept, n);
	}

	/** The menu rows, top first. A copy. */
	public String[] options() {
		return this.options.clone();
	}

	public int optionCount() {
		return this.options.length;
	}

	public String option(int i) {
		return i >= 0 && i < this.options.length ? this.options[i] : null;
	}

	@Override
	public boolean equals(Object other) {
		if (!(other instanceof BankTagTab)) {
			return false;
		}
		BankTagTab o = (BankTagTab) other;
		return this.name.equals(o.name) && this.iconObj == o.iconObj && this.selected == o.selected
			&& java.util.Arrays.equals(this.options, o.options);
	}

	@Override
	public int hashCode() {
		return this.name.hashCode() * 31 + this.iconObj;
	}
}
