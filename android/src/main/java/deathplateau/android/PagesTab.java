package deathplateau.android;

import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

import jagex2.client.plugin.ConfigList;
import jagex2.client.plugin.PluginManager;

/**
 * The plugins' own pages: on the desktop, the icons down the sidebar's rail (the XP tracker, the
 * loot tracker, notes, the skill calculator, the quest helper and the rest).
 *
 * Each is a PluginManager.PanelSnapshot, taken on the game thread (snapshotPanels) as the Swing
 * PanelPage takes it, and drawn here: a strip of tab pictures, a search box, a notes box or a row
 * of number boxes where the page has them, then its rows - a label, a detail line, a reading, a
 * progress bar, a button, a grid of item pictures. Every press goes back through the snapshot's
 * own methods (act, click, selectTab, search, field, typeText, iconAction, menu), on the game
 * thread. A long press on a row is the desktop's right-click menu; on a picture, its one word.
 *
 * Pages change all the time (XP ticks up, loot comes in), so a fresh snapshot is asked for every
 * second while this page is open, and the page is redrawn only when what it shows has changed.
 */
final class PagesTab extends PluginPanel.Tab {

	private final HorizontalScrollView header;
	private final LinearLayout chips;
	private List<PluginManager.PanelSnapshot> latest;
	private String selectedKey;
	private String selectedTitle;
	private String rendered;
	private LinearLayout rowsSlot;
	private boolean asking;

	PagesTab(PluginPanel panel) {
		super(panel);
		this.header = new HorizontalScrollView(this.ui.context);
		this.header.setHorizontalScrollBarEnabled(false);
		this.chips = new LinearLayout(this.ui.context);
		this.chips.setOrientation(LinearLayout.HORIZONTAL);
		this.chips.setPadding(0, this.ui.dp(6), 0, 0);
		this.header.addView(this.chips);
	}

	String title() {
		return "Pages";
	}

	View header() {
		return this.header;
	}

	void shown() {
		this.ask();
	}

	/** Shows a plugin's page next time: a plugin asked for it (PluginManager.openPanel). */
	void select(String pluginKey) {
		this.selectedKey = pluginKey;
		this.selectedTitle = null;
		this.rendered = null;
		this.ask();
	}

	/** The page showing, or null when no plugin has one. */
	PluginManager.PanelSnapshot selected() {
		List<PluginManager.PanelSnapshot> all = this.latest;
		if (all == null || all.isEmpty()) {
			return null;
		}
		for (PluginManager.PanelSnapshot s : all) {
			if (s.entry.key.equals(this.selectedKey) && (this.selectedTitle == null || s.title.equals(this.selectedTitle))) {
				return s;
			}
		}
		return all.get(0);
	}

	/** Asks the game thread for the pages; the answer redraws this page if anything changed. */
	void ask() {
		final PluginManager m = this.panel.manager();
		if (m == null || this.asking) {
			return;
		}
		this.asking = true;
		this.panel.game(new Runnable() {

			public void run() {
				final List<PluginManager.PanelSnapshot> pages = m.snapshotPanels();
				PagesTab.this.panel.ui(new Runnable() {

					public void run() {
						PagesTab.this.asking = false;
						PagesTab.this.arrived(pages);
					}
				});
			}
		});
	}

	private void arrived(List<PluginManager.PanelSnapshot> pages) {
		this.latest = pages;
		if (this.panel.current() != PluginPanel.PAGES || !this.panel.isOpen()) {
			return;
		}
		String now = this.describe();
		if (now.equals(this.rendered)) {
			return;
		}
		View focus = this.panel.findFocus();
		if (focus instanceof EditText && this.rowsSlot != null && this.rowsSlot.getParent() != null) {
			// The player is typing in this page's search, notes or number boxes: redraw the rows
			// under them (a skill calculator's answers) and leave the boxes alone.
			PluginManager.PanelSnapshot s = this.selected();
			if (s != null) {
				this.rows(this.rowsSlot, s);
				this.rendered = now;
			}
			return;
		}
		this.panel.refresh();
	}

	/** What the open page shows, as text: equal text, nothing to redraw. */
	private String describe() {
		StringBuilder b = new StringBuilder();
		List<PluginManager.PanelSnapshot> all = this.latest;
		if (all == null) {
			return "";
		}
		for (PluginManager.PanelSnapshot s : all) {
			b.append(s.entry.key).append('/').append(s.title).append(';');
		}
		PluginManager.PanelSnapshot s = this.selected();
		if (s != null) {
			b.append('#').append(s.entry.key).append(s.title).append(s.selectedTab).append(s.tabs.length);
			for (ConfigList.Row r : s.rows) {
				b.append('|').append(r.label).append('~').append(r.detail).append('~').append(r.value).append('~')
					.append(r.progress).append('~').append(r.action).append('~').append(r.collapsed).append('~')
					.append(r.icons.length);
				if (r.captions != null) {
					for (String c : r.captions) {
						b.append(',').append(c);
					}
				}
				if (r.faded != null) {
					for (boolean f : r.faded) {
						b.append(f ? 'f' : 'n');
					}
				}
			}
		}
		return b.toString();
	}

	String signature(PluginManager m) {
		// Every second while open: a fresh snapshot is asked for, and arrived() decides.
		this.ask();
		return null;
	}

	void build(LinearLayout body, PluginManager m) {
		this.chips.removeAllViews();
		List<PluginManager.PanelSnapshot> all = this.latest;
		if (all == null) {
			body.addView(this.ui.dim("Reading the plugins' pages..."));
			return;
		}
		if (all.isEmpty()) {
			body.addView(this.ui.dim("No plugin that is turned on has a page. The XP tracker, loot tracker, notes and skill calculator do: turn one on under Plugins."));
			this.rendered = this.describe();
			return;
		}
		final PluginManager.PanelSnapshot s = this.selected();
		this.selectedKey = s.entry.key;
		this.selectedTitle = s.title;
		for (final PluginManager.PanelSnapshot page : all) {
			Button chip = this.ui.choice(page.title, page == s, new View.OnClickListener() {

				public void onClick(View v) {
					PagesTab.this.selectedKey = page.entry.key;
					PagesTab.this.selectedTitle = page.title;
					PagesTab.this.rendered = null;
					PagesTab.this.panel.refresh();
				}
			});
			chip.setTag("page:" + page.entry.key + ":" + page.title);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.rightMargin = this.ui.dp(4);
			this.chips.addView(chip, lp);
		}

		body.addView(this.ui.heading(s.title));
		this.tabStrip(body, s);
		this.inputs(body, s);
		this.rowsSlot = this.ui.column();
		this.rowsSlot.setTag("page-rows");
		body.addView(this.rowsSlot);
		this.rows(this.rowsSlot, s);
		this.rendered = this.describe();
	}

	// ------------------------------------------------------------------ the parts of a page

	private void tabStrip(LinearLayout body, final PluginManager.PanelSnapshot s) {
		if (s.tabs.length == 0) {
			return;
		}
		HorizontalScrollView scroll = new HorizontalScrollView(this.ui.context);
		scroll.setHorizontalScrollBarEnabled(false);
		LinearLayout strip = new LinearLayout(this.ui.context);
		strip.setOrientation(LinearLayout.HORIZONTAL);
		for (int i = 0; i < s.tabs.length; i++) {
			final int index = i;
			ImageView pic = this.ui.picture(s.tabs[i], 40);
			pic.setPadding(this.ui.dp(4), this.ui.dp(4), this.ui.dp(4), this.ui.dp(4));
			pic.setBackground(this.ui.box(i == s.selectedTab ? 0xFF4A1F1B : PanelUi.ROW, i == s.selectedTab ? PanelUi.ACCENT : PanelUi.BORDER));
			pic.setContentDescription(s.tabTips[i]);
			pic.setOnClickListener(new View.OnClickListener() {

				public void onClick(View v) {
					PagesTab.this.call(new Runnable() {

						public void run() {
							s.selectTab(index);
						}
					});
				}
			});
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(this.ui.dp(48), this.ui.dp(48));
			lp.rightMargin = this.ui.dp(4);
			strip.addView(pic, lp);
		}
		scroll.addView(strip);
		body.addView(scroll);
		if (s.selectedTab >= 0 && s.selectedTab < s.tabTips.length && s.tabTips[s.selectedTab].length() > 0) {
			body.addView(this.ui.dim(s.tabTips[s.selectedTab]));
		}
	}

	private void inputs(LinearLayout body, final PluginManager.PanelSnapshot s) {
		if (s.searchHint != null) {
			final EditText search = this.ui.field(s.searchText, s.searchHint, false);
			search.setTag("page-search");
			search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
			search.setOnEditorActionListener(new TextView.OnEditorActionListener() {

				public boolean onEditorAction(TextView v, int action, KeyEvent event) {
					final String text = search.getText().toString();
					PagesTab.this.call(new Runnable() {

						public void run() {
							s.search(text);
						}
					});
					search.clearFocus();
					return true;
				}
			});
			if (s.searchAsYouType) {
				search.addTextChangedListener(new Watcher() {

					void changed(final String text) {
						PagesTab.this.call(new Runnable() {

							public void run() {
								s.search(text);
							}
						});
					}
				});
			}
			body.addView(search);
			body.addView(this.ui.gap(6));
		}
		if (s.textArea) {
			final EditText notes = this.ui.field(s.textAreaText, "", false);
			notes.setTag("page-notes");
			notes.setSingleLine(false);
			notes.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
			notes.setMinLines(6);
			notes.setGravity(Gravity.TOP | Gravity.START);
			notes.addTextChangedListener(new Watcher() {

				void changed(final String text) {
					PagesTab.this.panel.game(new Runnable() {

						public void run() {
							s.typeText(text);
						}
					});
				}
			});
			body.addView(notes);
		}
		for (int i = 0; i < s.fields.length; i++) {
			final int index = i;
			LinearLayout line = new LinearLayout(this.ui.context);
			line.setOrientation(LinearLayout.HORIZONTAL);
			line.setGravity(Gravity.CENTER_VERTICAL);
			line.setPadding(0, this.ui.dp(2), 0, this.ui.dp(2));
			TextView label = this.ui.text(s.fields[i], 13, PanelUi.TEXT, false);
			label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			line.addView(label);
			EditText box = this.ui.field(s.fieldTexts[i], s.fieldTips[i] == null ? "" : s.fieldTips[i], false);
			box.setTag("page-field:" + i);
			box.addTextChangedListener(new Watcher() {

				void changed(final String text) {
					PagesTab.this.call(new Runnable() {

						public void run() {
							s.field(index, text);
						}
					});
				}
			});
			line.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
			body.addView(line);
		}
	}

	private void rows(LinearLayout slot, final PluginManager.PanelSnapshot s) {
		slot.removeAllViews();
		if (s.rows.isEmpty()) {
			slot.addView(this.ui.dim(s.emptyMessage == null || s.emptyMessage.length() == 0 ? "Nothing here yet." : s.emptyMessage));
			return;
		}
		for (final ConfigList.Row row : s.rows) {
			LinearLayout block = this.ui.column();
			block.setBackground(this.ui.box(PanelUi.ROW, 0));
			block.setPadding(this.ui.dp(10), this.ui.dp(8), this.ui.dp(8), this.ui.dp(8));
			LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			blp.bottomMargin = this.ui.dp(4);
			block.setLayoutParams(blp);

			LinearLayout line = new LinearLayout(this.ui.context);
			line.setOrientation(LinearLayout.HORIZONTAL);
			line.setGravity(Gravity.CENTER_VERTICAL);
			if (row.icon != null) {
				ImageView pic = this.ui.picture(row.icon, 36);
				LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(this.ui.dp(36), this.ui.dp(36));
				plp.rightMargin = this.ui.dp(8);
				line.addView(pic, plp);
			}
			line.addView(this.ui.labelled(row.label == null ? "" : row.label, row.detail));
			if (row.value != null && row.value.length() > 0) {
				TextView v = this.ui.text(row.value, 13, PanelUi.TEXT, true);
				v.setPadding(this.ui.dp(6), 0, this.ui.dp(4), 0);
				line.addView(v);
			}
			if (row.action != null && row.action.length() > 0) {
				line.addView(this.ui.button(row.action, new View.OnClickListener() {

					public void onClick(View v) {
						PagesTab.this.call(new Runnable() {

							public void run() {
								s.act(row.index);
							}
						});
					}
				}));
			}
			block.addView(line);

			if (row.progress >= 0) {
				ProgressBar bar = new ProgressBar(this.ui.context, null, android.R.attr.progressBarStyleHorizontal);
				bar.setMax(100);
				bar.setProgress(row.progress);
				bar.setProgressTintList(android.content.res.ColorStateList.valueOf(PanelUi.ACCENT_BRIGHT));
				block.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, this.ui.dp(10)));
			}
			if (row.icons.length > 0 && !row.collapsed) {
				block.addView(this.grid(s, row));
			}

			if (row.clickable) {
				block.setOnClickListener(new View.OnClickListener() {

					public void onClick(View v) {
						PagesTab.this.call(new Runnable() {

							public void run() {
								s.click(row.index);
							}
						});
					}
				});
			}
			if (row.menu != null && row.menu.length > 0) {
				block.setOnLongClickListener(new View.OnLongClickListener() {

					public boolean onLongClick(View v) {
						PagesTab.this.menu(v, s, row);
						return true;
					}
				});
			}
			slot.addView(block);
		}
	}

	/** A row's pictures: five across, or three with words beside them, as the desktop lays them. */
	private View grid(final PluginManager.PanelSnapshot s, final ConfigList.Row row) {
		LinearLayout grid = this.ui.column();
		grid.setPadding(0, this.ui.dp(6), 0, 0);
		int across = row.captions != null ? 3 : 5;
		LinearLayout line = null;
		for (int i = 0; i < row.icons.length; i++) {
			if (i % across == 0) {
				line = new LinearLayout(this.ui.context);
				line.setOrientation(LinearLayout.HORIZONTAL);
				grid.addView(line);
			}
			final int index = i;
			LinearLayout cell = new LinearLayout(this.ui.context);
			cell.setOrientation(LinearLayout.HORIZONTAL);
			cell.setGravity(Gravity.CENTER_VERTICAL);
			ImageView pic = this.ui.picture(row.icons[i], 36);
			if (row.faded != null && i < row.faded.length && row.faded[i]) {
				pic.setAlpha(0.35f);
			}
			cell.addView(pic);
			if (row.captions != null && i < row.captions.length && row.captions[i] != null) {
				TextView c = this.ui.text(row.captions[i], 12, PanelUi.TEXT, false);
				c.setPadding(this.ui.dp(4), 0, 0, 0);
				cell.addView(c);
			}
			final String tip = row.tips != null && i < row.tips.length ? row.tips[i] : null;
			if (tip != null) {
				cell.setContentDescription(tip);
				cell.setOnClickListener(new View.OnClickListener() {

					public void onClick(View v) {
						Toast.makeText(PagesTab.this.ui.context, tip, Toast.LENGTH_SHORT).show();
					}
				});
			}
			if (row.iconAction != null && row.iconAction.length() > 0) {
				cell.setOnLongClickListener(new View.OnLongClickListener() {

					public boolean onLongClick(View v) {
						PopupMenu pop = new PopupMenu(PagesTab.this.ui.context, v);
						pop.getMenu().add(Menu.NONE, 0, 0, row.iconAction + (tip == null ? "" : " " + tip));
						pop.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {

							public boolean onMenuItemClick(MenuItem item) {
								PagesTab.this.call(new Runnable() {

									public void run() {
										s.iconAction(row.index, index);
									}
								});
								return true;
							}
						});
						pop.show();
						return true;
					}
				});
			}
			cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
			line.addView(cell);
		}
		// Pad the last line so its pictures keep the width of the ones above.
		if (line != null) {
			for (int i = row.icons.length % across; i != 0 && i < across; i++) {
				View pad = new View(this.ui.context);
				line.addView(pad, new LinearLayout.LayoutParams(0, 1, 1f));
			}
		}
		return grid;
	}

	private void menu(View anchor, final PluginManager.PanelSnapshot s, final ConfigList.Row row) {
		PopupMenu pop = new PopupMenu(this.ui.context, anchor);
		for (int i = 0; i < row.menu.length; i++) {
			pop.getMenu().add(Menu.NONE, i, i, row.menu[i]);
		}
		pop.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {

			public boolean onMenuItemClick(final MenuItem item) {
				PagesTab.this.call(new Runnable() {

					public void run() {
						s.menu(row, item.getItemId());
					}
				});
				return true;
			}
		});
		pop.show();
	}

	/** A press on the page: done on the game thread, then the page is read again. */
	private void call(Runnable press) {
		this.panel.game(press);
		this.ask();
	}

	/** A TextWatcher that only cares about the text after a change. */
	private abstract static class Watcher implements TextWatcher {

		abstract void changed(String text);

		public void beforeTextChanged(CharSequence s, int start, int count, int after) {
		}

		public void onTextChanged(CharSequence s, int start, int before, int count) {
		}

		public void afterTextChanged(Editable e) {
			this.changed(e.toString());
		}
	}

	/** For PhoneRunTest: the pages last read. */
	List<String> titles() {
		List<String> out = new ArrayList<String>();
		if (this.latest != null) {
			for (PluginManager.PanelSnapshot s : this.latest) {
				out.add(s.title);
			}
		}
		return out;
	}
}
