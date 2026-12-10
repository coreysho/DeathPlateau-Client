package deathplateau.android;

import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

import jagex2.client.DisplaySettings;
import jagex2.client.Layout;
import jagex2.client.plugin.PluginManager;

/**
 * Display: the parts of the Swing sidebar's DisplayPanel that mean something on a phone.
 *
 * The layout (fixed, or one of the two resizable ones) and the draw distance, written through the
 * same PluginManager calls, which queue them for the game thread. The rest of the desktop page is
 * about a window: its size, stretching the fixed screen inside it, scaling the game or its panels
 * up inside it, and Alt-dragging the panels about. A phone has no window, the app already fits the
 * game to the screen, and there is no Alt key, so those are left to the desktop.
 */
final class DisplayTab extends PluginPanel.Tab {

	DisplayTab(PluginPanel panel) {
		super(panel);
	}

	String title() {
		return "Display";
	}

	String signature(PluginManager m) {
		return DisplaySettings.mode() + "/" + DisplaySettings.drawDistance();
	}

	void build(LinearLayout body, final PluginManager m) {
		body.addView(this.ui.heading("Layout"));
		body.addView(this.ui.dim("Fixed is the 2006 screen at its own shape, with black at the sides. Resizable fills the phone and lays the panels over the game, as Old School's does."));
		body.addView(this.ui.gap(6));
		int mode = DisplaySettings.mode();
		LinearLayout modes = this.ui.column();
		for (int i = 0; i < Layout.MODES; i++) {
			final int pick = i;
			Button b = this.ui.choice(Layout.modeName(i), i == mode, new View.OnClickListener() {

				public void onClick(View v) {
					m.setDisplayMode(pick);
					DisplayTab.this.panel.refresh();
				}
			});
			b.setTag("display-mode:" + i);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			lp.bottomMargin = this.ui.dp(4);
			modes.addView(b, lp);
		}
		body.addView(modes);

		body.addView(this.ui.heading("Draw distance"));
		body.addView(this.ui.dim("How far the world is drawn, in tiles. Shorter is kinder to a slow phone's battery."));
		body.addView(this.ui.gap(6));
		int distance = DisplaySettings.drawDistance();
		LinearLayout line = new LinearLayout(this.ui.context);
		line.setOrientation(LinearLayout.HORIZONTAL);
		for (final int tiles : DisplaySettings.DRAW_DISTANCES) {
			Button b = this.ui.choice(String.valueOf(tiles), tiles == distance, new View.OnClickListener() {

				public void onClick(View v) {
					m.setDrawDistance(tiles);
					DisplayTab.this.panel.refresh();
				}
			});
			b.setTag("draw-distance:" + tiles);
			LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
			lp.rightMargin = this.ui.dp(4);
			line.addView(b, lp);
		}
		body.addView(line);
	}
}
