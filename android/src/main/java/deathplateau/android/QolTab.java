package deathplateau.android;

import android.widget.CompoundButton;
import android.widget.LinearLayout;

import jagex2.client.QolSettings;
import jagex2.client.plugin.PluginManager;

/**
 * DP settings: the Swing sidebar's QolPanel. Every QolSettings switch by its own label, all of
 * them (the in-game F9 panel leaves the last one off; the sidebar shows it, and so does this).
 *
 * QolSettings.toggle flips one and saves at once. The desktop calls it from the Swing thread; here
 * it is queued for the game thread, which is the thread that reads the switches.
 */
final class QolTab extends PluginPanel.Tab {

	QolTab(PluginPanel panel) {
		super(panel);
	}

	String title() {
		return "Settings";
	}

	String signature(PluginManager m) {
		StringBuilder s = new StringBuilder();
		for (int i = 0; i < QolSettings.COUNT; i++) {
			s.append(QolSettings.on(i) ? '1' : '0');
		}
		return s.toString();
	}

	void build(LinearLayout body, PluginManager m) {
		body.addView(this.ui.dim("Death Plateau's own quality-of-life switches. The same ones as F9 in game and the DP settings page on the desktop."));
		body.addView(this.ui.gap(6));
		for (int i = 0; i < QolSettings.COUNT; i++) {
			final int setting = i;
			LinearLayout row = this.ui.switchRow(QolSettings.label(i), null, QolSettings.on(i), new CompoundButton.OnCheckedChangeListener() {

				public void onCheckedChanged(CompoundButton b, final boolean checked) {
					QolTab.this.panel.game(new Runnable() {

						public void run() {
							if (QolSettings.on(setting) != checked) {
								QolSettings.toggle(setting);
							}
						}
					});
				}
			});
			row.setTag("qol:" + i);
			body.addView(row);
		}
	}
}
