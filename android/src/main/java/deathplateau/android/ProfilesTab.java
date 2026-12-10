package deathplateau.android;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputFilter;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import java.util.List;

import jagex2.client.SettingsProfiles;
import jagex2.client.plugin.PluginManager;

/**
 * Profiles: the Swing sidebar's ProfilesPanel, less the cloud sync (that signs in through a
 * desktop window; a phone keeps its profiles on the phone for now).
 *
 * A profile is a whole set of plugin and DP settings. Switching is PluginManager.switchProfile on
 * the game thread, never SettingsProfiles.setActive alone, which would skip reloading the plugins'
 * settings. Making, renaming, deleting and linking an account are SettingsProfiles' own calls,
 * which are synchronized and made straight from here, as the desktop makes them from Swing.
 */
final class ProfilesTab extends PluginPanel.Tab {

	ProfilesTab(PluginPanel panel) {
		super(panel);
	}

	String title() {
		return "Profiles";
	}

	String signature(PluginManager m) {
		StringBuilder s = new StringBuilder(SettingsProfiles.activeId());
		for (SettingsProfiles.Profile p : SettingsProfiles.list()) {
			s.append('|').append(p.id).append('=').append(p.name).append(SettingsProfiles.linkedAccounts(p.id));
		}
		return s.append(m.loggedInAccount()).toString();
	}

	void build(LinearLayout body, final PluginManager m) {
		final String active = SettingsProfiles.activeId();
		body.addView(this.ui.dim("A profile is a whole set of plugin and DP settings. Switch between them, or tie one to an account so it is used whenever that account logs in."));
		body.addView(this.ui.gap(6));
		final String account = m.loggedInAccount();
		for (final SettingsProfiles.Profile p : SettingsProfiles.list()) {
			boolean inUse = p.id.equals(active);
			List<String> linked = SettingsProfiles.linkedAccounts(p.id);
			StringBuilder detail = new StringBuilder(inUse ? "In use" : "");
			if (!linked.isEmpty()) {
				detail.append(detail.length() > 0 ? " · " : "").append("Used for ");
				for (int i = 0; i < linked.size(); i++) {
					detail.append(i > 0 ? ", " : "").append(linked.get(i));
				}
			}
			LinearLayout block = this.ui.column();
			block.setTag("profile:" + p.id);
			block.setBackground(this.ui.box(inUse ? 0xFF3A2220 : PanelUi.ROW, inUse ? PanelUi.ACCENT : 0));
			block.setPadding(this.ui.dp(10), this.ui.dp(8), this.ui.dp(8), this.ui.dp(8));
			LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
			blp.bottomMargin = this.ui.dp(4);
			block.setLayoutParams(blp);
			// labelled() is shaped for a row; in this column it takes the full width instead.
			block.addView(this.ui.labelled(p.name, detail.toString()),
				new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

			LinearLayout buttons = new LinearLayout(this.ui.context);
			buttons.setOrientation(LinearLayout.HORIZONTAL);
			buttons.setPadding(0, this.ui.dp(6), 0, 0);
			if (!inUse) {
				this.add(buttons, this.ui.button("Use", new View.OnClickListener() {

					public void onClick(View v) {
						ProfilesTab.this.panel.game(new Runnable() {

							public void run() {
								m.switchProfile(p.id);
							}
						});
					}
				}), "profile-use:" + p.id);
			}
			this.add(buttons, this.ui.button("Rename", new View.OnClickListener() {

				public void onClick(View v) {
					ProfilesTab.this.askName("Rename \"" + p.name + "\"", p.name, new Named() {

						public void named(String name) {
							if (!SettingsProfiles.rename(p.id, name)) {
								ProfilesTab.this.say("That name is empty, too long or already taken.");
							}
							ProfilesTab.this.panel.refresh();
						}
					});
				}
			}), "profile-rename:" + p.id);
			if (!inUse && !SettingsProfiles.DEFAULT_ID.equals(p.id)) {
				this.add(buttons, this.ui.button("Delete", new View.OnClickListener() {

					public void onClick(View v) {
						new AlertDialog.Builder(ProfilesTab.this.ui.context)
							.setTitle("Delete \"" + p.name + "\"?")
							.setMessage("Its settings are deleted with it. This cannot be undone.")
							.setPositiveButton("Delete", new DialogInterface.OnClickListener() {

								public void onClick(DialogInterface d, int which) {
									if (!SettingsProfiles.delete(p.id)) {
										ProfilesTab.this.say("That profile cannot be deleted.");
									}
									ProfilesTab.this.panel.refresh();
								}
							})
							.setNegativeButton("Keep it", null)
							.show();
					}
				}), "profile-delete:" + p.id);
			}
			if (account != null) {
				final boolean linkedHere = linked.contains(account);
				this.add(buttons, this.ui.button(linkedHere ? "Stop using for " + account : "Use for " + account, new View.OnClickListener() {

					public void onClick(View v) {
						if (linkedHere) {
							SettingsProfiles.unlink(account);
						} else {
							SettingsProfiles.link(account, p.id);
						}
						ProfilesTab.this.panel.refresh();
					}
				}), "profile-link:" + p.id);
			}
			block.addView(buttons);
			body.addView(block);
		}

		body.addView(this.ui.gap(8));
		Button make = this.ui.button("New profile, as a copy of this one", new View.OnClickListener() {

			public void onClick(View v) {
				ProfilesTab.this.askName("New profile", "", new Named() {

					public void named(String name) {
						if (SettingsProfiles.create(name, SettingsProfiles.activeId()) == null) {
							ProfilesTab.this.say("That name is empty, too long or already taken.");
						}
						ProfilesTab.this.panel.refresh();
					}
				});
			}
		});
		make.setTag("profile-new");
		body.addView(make);
	}

	private void add(LinearLayout buttons, Button b, String tag) {
		b.setTag(tag);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.rightMargin = this.ui.dp(4);
		buttons.addView(b, lp);
	}

	interface Named {

		void named(String name);
	}

	private void askName(String title, String now, final Named then) {
		final EditText name = this.ui.field(now, "Name", false);
		name.setFilters(new InputFilter[] { new InputFilter.LengthFilter(SettingsProfiles.MAX_NAME) });
		new AlertDialog.Builder(this.ui.context)
			.setTitle(title)
			.setView(name)
			.setPositiveButton("OK", new DialogInterface.OnClickListener() {

				public void onClick(DialogInterface d, int which) {
					then.named(name.getText().toString());
				}
			})
			.setNegativeButton("Cancel", null)
			.show();
	}

	private void say(String message) {
		Toast.makeText(this.ui.context, message, Toast.LENGTH_SHORT).show();
	}
}
