package jagex2.client.plugin;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import jagex2.client.DevLog;

/**
 * One plugin's settings: the {@link ConfigItem} fields on it, bound to saved values.
 *
 * HOW IT WORKS. On startup the manager hands every plugin its config, which scans the plugin for
 * annotated fields and writes each saved value into the field. From then on the plugin just reads
 * its own field - no map lookups, no getters, no cost in the game loop. Changing a setting (from
 * the panel, or by the plugin itself) writes the field and saves the store.
 *
 * WHAT A PLUGIN MAY NOT DO is rely on a config value surviving a rename: the saved key is the
 * annotation's keyName, not the field name, exactly so a field can be renamed freely and a key
 * never is.
 *
 * All values live in one file for all plugins, see {@link PluginStore}. Types are boolean, int and
 * String; anything else is reported once at load and left alone.
 */
public final class PluginConfig {

	/**
	 * A hex colour setting as a packed RGB int, or yellow when it is not one.
	 *
	 * THE ONE PLACE THIS CONVERSION LIVES. Settings are stored as text so the file survives a
	 * field being added or dropped, which means every colour setting is six characters that might
	 * be anything - a player's typo, a "#" they pasted along with it, or an empty string from a
	 * release where the field did not exist yet. None of those may throw: this is called from
	 * render, per frame, and an exception out of a draw turns the plugin off.
	 *
	 * Yellow rather than black for the fallback, because black on the scene layer reads as "the
	 * text did not draw" while yellow reads as "something is set wrong" - which it is.
	 */
	public static int parseColour(String text) {
		if (text == null) {
			return 0xFFFF00;
		}
		String cleaned = text.trim();
		if (cleaned.startsWith("#")) {
			cleaned = cleaned.substring(1);
		}
		if (cleaned.length() != 6) {
			return 0xFFFF00;
		}
		// EVERY CHARACTER, because a length check is not enough: Integer.parseInt takes a leading
		// sign, so "-00FF0" is six characters that parse happily to -4080 and come out as the
		// packed colour 0xFFFFF010. That shipped - this parse came over from Mouse highlight with
		// the hole in it, and the swatch added here is what finally made it visible. Masking the
		// result would be worse than failing: it turns nonsense into a plausible colour.
		for (int i = 0; i < 6; i++) {
			if (Character.digit(cleaned.charAt(i), 16) < 0) {
				return 0xFFFF00;
			}
		}
		try {
			return Integer.parseInt(cleaned, 16);
		} catch (RuntimeException notHex) {
			return 0xFFFF00;
		}
	}

	/** The six-character form of a packed RGB int, as a colour setting is stored. */
	public static String toHex(int rgb) {
		String hex = Integer.toHexString(rgb & 0xFFFFFF).toUpperCase();
		while (hex.length() < 6) {
			hex = "0" + hex;
		}
		return hex;
	}

	/** One annotated field, remembered so the panel can list and toggle it. */
	public static final class Item {

		final Field field;
		final Object target;

		public final String key;
		public final String name;
		public final String description;

		private final boolean colour;
		private final String[] choices;

		/**
		 * The field's value before any saved setting was read into it - what the plugin declares
		 * as its default. Kept so a settings profile that never set this item reads as the
		 * default, rather than as whatever the previous profile had (DeathPlateau-Bugs#129).
		 */
		Object declaredDefault;

		Item(Field field, Object target, ConfigItem annotation) {
			this.field = field;
			this.target = target;
			this.key = annotation.keyName();
			this.name = annotation.name();
			this.description = annotation.description();
			this.colour = annotation.colour();
			// Copied, because an annotation's array is freshly cloned on every read and a caller
			// that mutated what it was handed would be mutating nothing, confusingly.
			String[] given = annotation.choices();
			this.choices = given == null ? new String[0] : given.clone();
		}

		/** A String setting the player edits with a swatch and a picker. */
		public boolean isColour() {
			return this.colour && this.isString();
		}

		/** A String setting the player picks from a list. Empty when it is a free text box. */
		public String[] choices() {
			return this.isString() ? this.choices.clone() : new String[0];
		}

		/** This setting's colour, or yellow if whatever is stored is not one. */
		public int colourValue() {
			return parseColour(this.stringValue());
		}

		public boolean isBoolean() {
			return this.field.getType() == boolean.class;
		}

		public boolean isInt() {
			return this.field.getType() == int.class;
		}

		public boolean isString() {
			return this.field.getType() == String.class;
		}

		/** The value as the panel should show it: "on"/"off" for a boolean, otherwise toString. */
		public String displayValue() {
			Object value = this.read();
			if (value == null) {
				return "";
			}
			if (this.isBoolean()) {
				return ((Boolean) value).booleanValue() ? "on" : "off";
			}
			return String.valueOf(value);
		}

		public boolean booleanValue() {
			Object value = this.read();
			return value instanceof Boolean && ((Boolean) value).booleanValue();
		}

		public int intValue() {
			Object value = this.read();
			return value instanceof Integer ? ((Integer) value).intValue() : 0;
		}

		public String stringValue() {
			Object value = this.read();
			return value == null ? "" : String.valueOf(value);
		}

		Object read() {
			try {
				return this.field.get(this.target);
			} catch (Throwable error) {
				return null;
			}
		}
	}

	private final String pluginKey;
	private final PluginStore store;
	private final List<Item> items = new ArrayList<Item>();

	PluginConfig(String pluginKey, PluginStore store) {
		this.pluginKey = pluginKey;
		this.store = store;
	}

	/** The key of the plugin these settings belong to. */
	String pluginKey() {
		return this.pluginKey;
	}

	/**
	 * Finds the annotated fields on a plugin and loads their saved values. A field of a type that
	 * is not supported, or one that cannot be made accessible, is skipped with a log line and the
	 * plugin keeps whatever it initialised the field to.
	 */
	void bind(Plugin plugin) {
		Class<?> type = plugin.getClass();
		while (type != null && type != Plugin.class && type != Object.class) {
			Field[] fields = type.getDeclaredFields();
			for (int i = 0; i < fields.length; i++) {
				Field field = fields[i];
				ConfigItem annotation = field.getAnnotation(ConfigItem.class);
				if (annotation == null) {
					continue;
				}
				Class<?> fieldType = field.getType();
				if (fieldType != boolean.class && fieldType != int.class && fieldType != String.class) {
					DevLog.log("PLUGIN", this.pluginKey + "." + field.getName()
						+ ": @ConfigItem supports boolean, int and String only");
					continue;
				}
				try {
					field.setAccessible(true);
				} catch (Throwable error) {
					DevLog.log("PLUGIN", this.pluginKey + "." + field.getName() + " is not accessible");
					continue;
				}
				Item item = new Item(field, plugin, annotation);
				item.declaredDefault = item.read();
				this.items.add(item);
				this.load(item);
			}
			type = type.getSuperclass();
		}
	}

	/** Every setting this plugin declared, in the order it declared them. */
	public List<Item> getItems() {
		return this.items;
	}

	/** Flips a boolean setting and saves it. Does nothing for the other types. */
	public void toggle(Item item) {
		if (item != null && item.isBoolean()) {
			this.set(item, item.booleanValue() ? "0" : "1");
		}
	}

	/**
	 * Writes a setting from its saved form - "1"/"0" for a boolean, digits for an int, the text
	 * itself for a String - and saves it. Returns false, changing nothing, when the text does not
	 * fit the field: that is how the config page tells the player their "12x" is not a number
	 * rather than quietly storing a zero.
	 *
	 * Call it on the game thread (PluginManager.invokeOnClientThread), not from the UI: it writes
	 * a field a running plugin may be reading.
	 */
	public boolean set(Item item, String text) {
		if (item == null || text == null) {
			return false;
		}
		try {
			Class<?> type = item.field.getType();
			if (type == boolean.class) {
				item.field.setBoolean(item.target, text.equals("1") || text.equalsIgnoreCase("true"));
			} else if (type == int.class) {
				item.field.setInt(item.target, Integer.parseInt(text.trim()));
			} else {
				item.field.set(item.target, text);
			}
		} catch (Throwable error) {
			DevLog.log("PLUGIN", "could not set " + this.pluginKey + "." + item.key + " to \"" + text + "\": " + error);
			return false;
		}
		this.store.put(this.pluginKey + "." + item.key, item.isBoolean() ? (item.booleanValue() ? "1" : "0") : text);
		this.store.save();
		return true;
	}

	/**
	 * Reads every setting again from the store, which a settings profile switch has just pointed
	 * at another file. An item the new profile never set goes back to its declared default.
	 * Writes fields a running plugin reads, so it runs on the game thread, as set() does.
	 */
	void reload() {
		for (int i = 0; i < this.items.size(); i++) {
			Item item = this.items.get(i);
			if (this.store.get(this.pluginKey + "." + item.key) == null) {
				try {
					item.field.set(item.target, item.declaredDefault);
				} catch (Throwable error) {
					DevLog.log("PLUGIN", "could not restore the default of " + this.pluginKey + "." + item.key + ": " + error);
				}
			} else {
				this.load(item);
			}
		}
	}

	private void load(Item item) {
		String saved = this.store.get(this.pluginKey + "." + item.key);
		if (saved == null) {
			return;                                      // never set: the field's initialiser stands
		}
		try {
			Class<?> type = item.field.getType();
			if (type == boolean.class) {
				item.field.setBoolean(item.target, saved.equals("1") || saved.equalsIgnoreCase("true"));
			} else if (type == int.class) {
				item.field.setInt(item.target, Integer.parseInt(saved.trim()));
			} else {
				item.field.set(item.target, saved);
			}
		} catch (Throwable error) {
			// A hand-edited file with "banana" where a number goes. The default stands and the
			// player gets a working plugin rather than one that refuses to start.
			DevLog.log("PLUGIN", "bad saved value for " + this.pluginKey + "." + item.key + ": " + saved);
		}
	}
}
