package deathplateau.android;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.PluginConfig;
import jagex2.client.plugin.PluginManager;

/**
 * The plugin list, and a plugin's settings when one is opened: the Swing sidebar's
 * PluginListPanel and ConfigPanel.
 *
 * The list is PluginManager.getPlugins() with the same search (a case-insensitive match on name or
 * description) and the plugins that would not load listed after it. A switch is
 * manager.toggle(entry), queued for the game thread. A plugin with settings opens its page:
 * every PluginConfig.Item as the desktop draws it (a switch for a boolean, a swatch for a colour, a
 * list for choices, a box for anything else), written with PluginConfig.set on the game thread,
 * and its config lists read with snapshotConfigLists there too.
 */
final class PluginsTab extends PluginPanel.Tab {

	private static final int[] PALETTE = { 0xFFFF00, 0xFF0000, 0x00FF00, 0x00FFFF, 0x0080FF, 0xFF00FF, 0xFF8000, 0xFFFFFF };

	private final LinearLayout header;
	private final EditText search;
	/** The plugin whose settings are showing, by key, or null for the list. */
	String openKey;
	private LinearLayout listsSlot;

	PluginsTab(PluginPanel panel) {
		super(panel);
		this.header = this.ui.column();
		this.search = this.ui.field("", "Search plugins", false);
		this.search.setTag("plugins:search");
		this.search.addTextChangedListener(new TextWatcher() {

			public void beforeTextChanged(CharSequence s, int start, int count, int after) {
			}

			public void onTextChanged(CharSequence s, int start, int before, int count) {
			}

			public void afterTextChanged(Editable s) {
				PluginsTab.this.rebuildWhileTyping();
			}
		});
		this.header.addView(this.search);
		LinearLayout buttons = new LinearLayout(this.ui.context);
		buttons.setOrientation(LinearLayout.HORIZONTAL);
		buttons.setPadding(0, this.ui.dp(6), 0, 0);
		Button reload = this.ui.button("Reload", new View.OnClickListener() {

			public void onClick(View v) {
				final PluginManager m = PluginsTab.this.panel.manager();
				if (m != null) {
					PluginsTab.this.panel.game(new Runnable() {

						public void run() {
							m.reload();
						}
					});
				}
			}
		});
		Button reset = this.ui.button("Reset overlay positions", new View.OnClickListener() {

			public void onClick(View v) {
				final PluginManager m = PluginsTab.this.panel.manager();
				if (m != null) {
					PluginsTab.this.panel.game(new Runnable() {

						public void run() {
							m.resetOverlayPositions();
						}
					});
				}
			}
		});
		buttons.addView(reload);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.leftMargin = this.ui.dp(6);
		buttons.addView(reset, lp);
		this.header.addView(buttons);
	}

	String title() {
		return "Plugins";
	}

	View header() {
		return this.openKey == null ? this.header : null;
	}

	boolean back() {
		if (this.openKey != null) {
			this.close();
			return true;
		}
		return false;
	}

	/** Shows a plugin's settings page. */
	void openSettings(String key) {
		this.openKey = key;
		this.panel.show(PluginPanel.PLUGINS);
	}

	private void close() {
		this.openKey = null;
		this.panel.show(PluginPanel.PLUGINS);
	}

	/** The search box is in the header, so the list can be rebuilt under it as it is typed in. */
	private void rebuildWhileTyping() {
		this.panel.refresh();
	}

	String signature(PluginManager m) {
		StringBuilder s = new StringBuilder();
		for (PluginManager.Entry e : snapshot(m)) {
			s.append(e.key).append(e.isEnabled() ? '1' : '0');
		}
		if (this.openKey != null) {
			PluginManager.Entry e = find(m, this.openKey);
			if (e != null) {
				for (PluginConfig.Item item : e.getConfig().getItems()) {
					s.append('|').append(item.displayValue());
				}
			}
		}
		return s.toString();
	}

	/** A copy, so a reload that replaces entries on the game thread cannot trip the loop here. */
	private static List<PluginManager.Entry> snapshot(PluginManager m) {
		for (int attempt = 0; ; attempt++) {
			try {
				return new ArrayList<PluginManager.Entry>(m.getPlugins());
			} catch (RuntimeException raced) {
				if (attempt == 3) {
					return new ArrayList<PluginManager.Entry>();
				}
			}
		}
	}

	private static PluginManager.Entry find(PluginManager m, String key) {
		for (PluginManager.Entry e : snapshot(m)) {
			if (e.key.equals(key)) {
				return e;
			}
		}
		return null;
	}

	void build(LinearLayout body, PluginManager m) {
		if (this.openKey != null) {
			PluginManager.Entry e = find(m, this.openKey);
			if (e != null) {
				this.buildSettings(body, m, e);
				return;
			}
			this.openKey = null;
		}
		this.buildList(body, m);
	}

	// ------------------------------------------------------------------ the list

	private void buildList(LinearLayout body, final PluginManager m) {
		String q = this.search.getText().toString().trim().toLowerCase();
		List<PluginManager.Entry> all = snapshot(m);
		int shown = 0;
		for (final PluginManager.Entry e : all) {
			if (q.length() > 0 && !e.name.toLowerCase().contains(q) && !e.description.toLowerCase().contains(q)) {
				continue;
			}
			shown++;
			LinearLayout row = this.ui.row();
			row.setTag("plugin:" + e.key);
			LinearLayout label = this.ui.labelled(e.name, e.description);
			row.addView(label);
			if (e.hasSettings()) {
				TextView more = this.ui.text("Settings ›", 12, PanelUi.ACCENT_BRIGHT, false);
				more.setPadding(this.ui.dp(6), 0, this.ui.dp(6), 0);
				row.addView(more);
				row.setOnClickListener(new View.OnClickListener() {

					public void onClick(View v) {
						PluginsTab.this.openSettings(e.key);
					}
				});
			}
			android.widget.Switch on = this.ui.toggle(e.isEnabled(), new CompoundButton.OnCheckedChangeListener() {

				public void onCheckedChanged(CompoundButton b, boolean checked) {
					PluginsTab.this.panel.game(new Runnable() {

						public void run() {
							if (e.isEnabled() != checked) {
								m.toggle(e);
							}
						}
					});
				}
			});
			on.setTag("plugin-switch:" + e.key);
			row.addView(on);
			body.addView(row);
		}

		List<PluginManager.Refused> refused;
		try {
			refused = new ArrayList<PluginManager.Refused>(m.getRefused());
		} catch (RuntimeException raced) {
			refused = new ArrayList<PluginManager.Refused>();
		}
		boolean headed = false;
		for (PluginManager.Refused r : refused) {
			if (q.length() > 0 && !r.name.toLowerCase().contains(q) && !r.reason.toLowerCase().contains(q)) {
				continue;
			}
			if (!headed) {
				body.addView(this.ui.heading("Could not be loaded"));
				headed = true;
			}
			LinearLayout row = this.ui.row();
			row.addView(this.ui.labelled(r.name, r.reason));
			body.addView(row);
			shown++;
		}
		if (shown == 0) {
			body.addView(this.ui.dim(all.isEmpty() ? "No plugins are loaded." : "No plugin matches \"" + q + "\"."));
		}
	}

	// ------------------------------------------------------------------ one plugin's settings

	private void buildSettings(LinearLayout body, final PluginManager m, final PluginManager.Entry e) {
		LinearLayout top = new LinearLayout(this.ui.context);
		top.setOrientation(LinearLayout.HORIZONTAL);
		top.setGravity(android.view.Gravity.CENTER_VERTICAL);
		Button back = this.ui.button("‹ Plugins", new View.OnClickListener() {

			public void onClick(View v) {
				PluginsTab.this.close();
			}
		});
		back.setTag("settings:back");
		top.addView(back);
		TextView name = this.ui.text(e.name, 16, PanelUi.TEXT, true);
		name.setPadding(this.ui.dp(10), 0, 0, 0);
		top.addView(name);
		body.addView(top);
		if (e.description.length() > 0) {
			TextView d = this.ui.dim(e.description);
			d.setPadding(this.ui.dp(2), this.ui.dp(8), 0, this.ui.dp(4));
			body.addView(d);
		}
		LinearLayout onRow = this.ui.switchRow("Turned on", null, e.isEnabled(), new CompoundButton.OnCheckedChangeListener() {

			public void onCheckedChanged(CompoundButton b, final boolean checked) {
				PluginsTab.this.panel.game(new Runnable() {

					public void run() {
						if (e.isEnabled() != checked) {
							m.toggle(e);
						}
					}
				});
			}
		});
		onRow.setTag("settings:enabled");
		body.addView(onRow);
		if (!e.isEnabled()) {
			body.addView(this.ui.dim("This plugin is turned off. Its settings are kept and used when it is turned on."));
		}

		final PluginConfig config = e.getConfig();
		List<PluginConfig.Item> items = config.getItems();
		if (!items.isEmpty()) {
			body.addView(this.ui.heading("Settings"));
		}
		for (final PluginConfig.Item item : items) {
			body.addView(this.item(config, item));
		}

		// The config lists are read on the game thread and filled in when they arrive.
		this.listsSlot = this.ui.column();
		body.addView(this.listsSlot);
		this.loadLists(m, e);
	}

	private View item(final PluginConfig config, final PluginConfig.Item item) {
		if (item.isBoolean()) {
			LinearLayout r = this.ui.switchRow(item.name, item.description, item.booleanValue(), new CompoundButton.OnCheckedChangeListener() {

				public void onCheckedChanged(CompoundButton b, boolean checked) {
					PluginsTab.this.write(config, item, checked ? "1" : "0", null);
				}
			});
			r.setTag("item:" + item.key);
			return r;
		}
		LinearLayout box = this.ui.column();
		box.setTag("item:" + item.key);
		box.setPadding(this.ui.dp(10), this.ui.dp(8), this.ui.dp(10), this.ui.dp(10));
		box.setBackground(this.ui.box(PanelUi.ROW, 0));
		LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		blp.bottomMargin = this.ui.dp(4);
		box.setLayoutParams(blp);
		box.addView(this.ui.text(item.name, 14, PanelUi.TEXT, true));
		if (item.description != null && item.description.length() > 0) {
			box.addView(this.ui.dim(item.description));
		}
		box.addView(this.ui.gap(6));

		if (item.isColour()) {
			final View swatch = new View(this.ui.context);
			swatch.setBackground(this.ui.box(0xFF000000 | item.colourValue(), PanelUi.BORDER));
			LinearLayout line = new LinearLayout(this.ui.context);
			line.setOrientation(LinearLayout.HORIZONTAL);
			line.setGravity(android.view.Gravity.CENTER_VERTICAL);
			line.addView(swatch, new LinearLayout.LayoutParams(this.ui.dp(36), this.ui.dp(36)));
			final EditText hex = this.ui.field(PluginConfig.toHex(item.colourValue()), "RRGGBB", false);
			hex.setTag("item-field:" + item.key);
			LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
			hlp.leftMargin = this.ui.dp(8);
			line.addView(hex, hlp);
			box.addView(line);
			this.commitOn(hex, config, item);
			LinearLayout palette = new LinearLayout(this.ui.context);
			palette.setOrientation(LinearLayout.HORIZONTAL);
			palette.setPadding(0, this.ui.dp(8), 0, 0);
			for (final int rgb : PALETTE) {
				View chip = new View(this.ui.context);
				chip.setBackground(this.ui.box(0xFF000000 | rgb, PanelUi.BORDER));
				chip.setContentDescription(PluginConfig.toHex(rgb));
				chip.setOnClickListener(new View.OnClickListener() {

					public void onClick(View v) {
						PluginsTab.this.write(config, item, PluginConfig.toHex(rgb), hex);
					}
				});
				LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(this.ui.dp(30), this.ui.dp(30));
				clp.rightMargin = this.ui.dp(6);
				palette.addView(chip, clp);
			}
			box.addView(palette);
			return box;
		}

		String[] choices = item.choices();
		if (choices.length > 0) {
			// The current value goes first if the plugin's list does not have it, as on the desktop.
			final List<String> options = new ArrayList<String>();
			String now = item.stringValue();
			boolean listed = false;
			for (String c : choices) {
				listed |= c.equals(now);
			}
			if (!listed) {
				options.add(now);
			}
			for (String c : choices) {
				options.add(c);
			}
			Spinner spinner = new Spinner(this.ui.context);
			spinner.setTag("item-choice:" + item.key);
			ArrayAdapter<String> adapter = new ArrayAdapter<String>(this.ui.context, android.R.layout.simple_spinner_item, options);
			adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
			spinner.setAdapter(adapter);
			spinner.setBackground(this.ui.box(PanelUi.DARKER, PanelUi.BORDER));
			spinner.setSelection(options.indexOf(now), false);
			spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {

				public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
					String pick = options.get(position);
					if (!pick.equals(item.stringValue())) {
						PluginsTab.this.write(config, item, pick, null);
					}
				}

				public void onNothingSelected(AdapterView<?> parent) {
				}
			});
			box.addView(spinner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, this.ui.dp(44)));
			return box;
		}

		EditText field = this.ui.field(item.isInt() ? String.valueOf(item.intValue()) : item.stringValue(), "", item.isInt());
		field.setTag("item-field:" + item.key);
		box.addView(field);
		this.commitOn(field, config, item);
		return box;
	}

	/** A box's text is written when the keyboard's Done is pressed or the box is left. */
	private void commitOn(final EditText field, final PluginConfig config, final PluginConfig.Item item) {
		field.setOnEditorActionListener(new TextView.OnEditorActionListener() {

			public boolean onEditorAction(TextView v, int action, KeyEvent event) {
				if (action == EditorInfo.IME_ACTION_DONE || event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER) {
					field.clearFocus();
					return true;
				}
				return false;
			}
		});
		field.setOnFocusChangeListener(new View.OnFocusChangeListener() {

			public void onFocusChange(View v, boolean has) {
				if (!has && !field.getText().toString().equals(item.displayValue())) {
					PluginsTab.this.write(config, item, field.getText().toString().trim(), field);
				}
			}
		});
	}

	/**
	 * PluginConfig.set, on the game thread. A value it will not take leaves the setting as it was,
	 * and the box says so, as the desktop's red outline does.
	 */
	void write(final PluginConfig config, final PluginConfig.Item item, final String text, final EditText field) {
		this.panel.game(new Runnable() {

			public void run() {
				final boolean ok = config.set(item, text);
				PluginsTab.this.panel.ui(new Runnable() {

					public void run() {
						if (!ok && field != null) {
							field.setError("Not a value this setting takes");
						} else {
							PluginsTab.this.panel.refresh();
						}
					}
				});
			}
		});
	}

	// ------------------------------------------------------------------ config lists

	private void loadLists(final PluginManager m, final PluginManager.Entry e) {
		final LinearLayout slot = this.listsSlot;
		this.panel.game(new Runnable() {

			public void run() {
				final List<PluginManager.ListSnapshot> lists = m.snapshotConfigLists(e);
				PluginsTab.this.panel.ui(new Runnable() {

					public void run() {
						if (slot == PluginsTab.this.listsSlot) {
							PluginsTab.this.showLists(slot, m, e, lists);
						}
					}
				});
			}
		});
	}

	private void showLists(LinearLayout slot, final PluginManager m, final PluginManager.Entry e, List<PluginManager.ListSnapshot> lists) {
		slot.removeAllViews();
		for (final PluginManager.ListSnapshot list : lists) {
			slot.addView(this.ui.heading(list.title));
			if (list.rows.isEmpty()) {
				slot.addView(this.ui.dim(list.emptyMessage == null ? "Nothing here yet." : list.emptyMessage));
				continue;
			}
			for (final ConfigList.Row row : list.rows) {
				LinearLayout r = this.ui.row();
				r.addView(this.ui.labelled(row.label, row.detail));
				if (row.value != null) {
					TextView v = this.ui.text(row.value, 13, PanelUi.TEXT, false);
					v.setPadding(this.ui.dp(6), 0, this.ui.dp(6), 0);
					r.addView(v);
				}
				if (row.action != null && row.action.length() > 0) {
					r.addView(this.ui.button(row.action, new View.OnClickListener() {

						public void onClick(View v) {
							PluginsTab.this.listCall(m, e, list, row.index, false);
						}
					}));
				}
				if (row.removable) {
					Button x = this.ui.button("Remove", new View.OnClickListener() {

						public void onClick(View v) {
							PluginsTab.this.listCall(m, e, list, row.index, true);
						}
					});
					LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
					lp.leftMargin = this.ui.dp(4);
					r.addView(x, lp);
				}
				slot.addView(r);
			}
		}
	}

	private void listCall(final PluginManager m, final PluginManager.Entry e, final PluginManager.ListSnapshot list, final int index, final boolean remove) {
		this.panel.game(new Runnable() {

			public void run() {
				if (remove) {
					list.remove(index);
				} else {
					list.act(index);
				}
			}
		});
		this.loadLists(m, e);
	}
}
