package jagex2.client.plugin.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;

import jagex2.client.SettingsProfiles;
import jagex2.client.SettingsSync;
import jagex2.client.plugin.PluginManager;
import lostcity.Theme;

/**
 * Settings profiles, like RuneLite's (DeathPlateau-Bugs#129): one row per profile, with Switch,
 * Rename, Duplicate, Delete and a link to the account that is logged in, and a New profile button.
 *
 * Switching runs on the game thread, through the manager - it starts and stops plugins. Everything
 * else here only changes the profile index, which SettingsProfiles keeps synchronised.
 */
final class ProfilesPanel extends JPanel {

	private final PluginManager manager;
	private final JPanel rows = new JPanel();
	private JLabel syncStatus;

	ProfilesPanel(PluginManager manager) {
		this.manager = manager;
		this.setLayout(new BorderLayout());
		this.setBackground(Theme.BACKGROUND);
		this.add(this.buildHeader(), BorderLayout.NORTH);

		this.rows.setLayout(new BoxLayout(this.rows, BoxLayout.Y_AXIS));
		this.rows.setBackground(Theme.BACKGROUND);
		Sidebar.ScrollingColumn holder = new Sidebar.ScrollingColumn();
		holder.add(this.rows, BorderLayout.NORTH);
		this.add(Sidebar.scroll(holder), BorderLayout.CENTER);
		this.rebuild();

		// A sync can change the list of profiles and always changes "last synced": redrawn when
		// it says so, and the "minutes ago" kept honest twice a minute.
		SettingsSync.addListener(new Runnable() {

			public void run() {
				javax.swing.SwingUtilities.invokeLater(new Runnable() {

					public void run() {
						ProfilesPanel.this.rebuild();
					}
				});
			}
		});
		javax.swing.Timer tick = new javax.swing.Timer(30000, new ActionListener() {

			public void actionPerformed(ActionEvent event) {
				// Rebuilt rather than setText: the label's lines are measured where it is made.
				if (ProfilesPanel.this.isShowing()) {
					ProfilesPanel.this.rebuild();
				}
			}
		});
		tick.start();
	}

	/**
	 * Cloud sync, at the top of the page: the switch, what it last did, Sync now and Undo. Only
	 * the line of text without a launcher Discord sign-in, which is the one thing that turns it on.
	 */
	private JPanel syncSection() {
		JPanel box = new JPanel();
		box.setLayout(new BoxLayout(box, BoxLayout.Y_AXIS));
		box.setBackground(Theme.ROW);
		box.setAlignmentX(LEFT_ALIGNMENT);
		box.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.SEPARATOR),
			BorderFactory.createEmptyBorder(6, 8, 6, 6)));
		boolean signedIn = SettingsSync.signedIn();
		boolean on = signedIn && SettingsSync.enabled();
		box.add(Sidebar.wrappedLabel("Sync across computers" + (signedIn ? (on ? ": on" : ": off") : ""),
			on ? Theme.ACCENT : Theme.TEXT, Theme.FONT, 200));
		this.syncStatus = Sidebar.wrappedLabel(SettingsSync.describe(System.currentTimeMillis()), Theme.TEXT_DIM,
			Theme.FONT_SMALL, 200);
		box.add(this.syncStatus);
		if (signedIn) {
			JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
			buttons.setOpaque(false);
			final boolean turnOn = !on;
			buttons.add(this.button(turnOn ? "Turn on" : "Turn off", turnOn, new Runnable() {

				public void run() {
					SettingsSync.setEnabled(turnOn);
					ProfilesPanel.this.rebuild();
				}
			}));
			if (on) {
				buttons.add(this.button("Sync now", false, new Runnable() {

					public void run() {
						ProfilesPanel.this.inBackground(false);
					}
				}));
				buttons.add(this.button("Undo last sync", false, new Runnable() {

					public void run() {
						int answer = JOptionPane.showConfirmDialog(ProfilesPanel.this,
							"Put your settings back the way they were before the last sync?"
								+ "\nEvery computer you play on gets them the next time it syncs.",
							"Undo last sync", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
						if (answer == JOptionPane.OK_OPTION) {
							ProfilesPanel.this.inBackground(true);
						}
					}
				}));
			}
			buttons.setAlignmentX(LEFT_ALIGNMENT);
			box.add(buttons);
		}
		box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
		return box;
	}

	/** A sync off the event thread, which it would otherwise hold for as long as the network takes. */
	private void inBackground(final boolean undo) {
		Thread t = new Thread(new Runnable() {

			public void run() {
				SettingsSync.syncNow(undo);
			}
		}, "settings-sync-now");
		t.setDaemon(true);
		t.start();
	}

	private JPanel buildHeader() {
		JPanel header = new JPanel(new BorderLayout());
		header.setBackground(Theme.DARKER);
		header.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
		JLabel title = new JLabel("Profiles");
		title.setFont(Theme.FONT_TITLE);
		title.setForeground(Theme.TEXT);
		header.add(title, BorderLayout.WEST);
		return header;
	}

	/** Reads the profiles again. Call on the EDT. */
	void rebuild() {
		this.rows.removeAll();
		this.rows.add(this.syncSection());
		String active = SettingsProfiles.activeId();
		String account = this.manager.loggedInAccount();
		String accountsProfile = account == null ? null : SettingsProfiles.profileFor(account);
		List<SettingsProfiles.Profile> profiles = SettingsProfiles.list();
		for (int i = 0; i < profiles.size(); i++) {
			this.rows.add(this.row(profiles.get(i), active, account, accountsProfile, profiles.size()));
		}

		JPanel footer = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 8));
		footer.setBackground(Theme.BACKGROUND);
		footer.add(this.button("New profile", true, new Runnable() {

			public void run() {
				ProfilesPanel.this.create(null);
			}
		}));
		footer.add(this.button("Copy of current", false, new Runnable() {

			public void run() {
				ProfilesPanel.this.create(SettingsProfiles.activeId());
			}
		}));
		footer.setAlignmentX(LEFT_ALIGNMENT);
		footer.setMaximumSize(new Dimension(Integer.MAX_VALUE, footer.getPreferredSize().height));
		this.rows.add(footer);

		this.rows.add(Sidebar.leftStrip(Sidebar.wrappedLabel(
			"Each profile keeps which plugins are on, every plugin's settings, DP settings and Display."
				+ " Link one to an account and it loads when that account logs in; an account with no"
				+ " link keeps the profile in use. With sync on, every profile, its links, bank tags,"
				+ " notes and the plugins you installed from the hub are the same on each computer;"
				+ " Display and saved logins stay on this one.",
			Theme.TEXT_DIM, Theme.FONT_SMALL, 200), 10, 10, 10, 10));
		this.rows.revalidate();
		this.rows.repaint();
	}

	private JPanel row(final SettingsProfiles.Profile profile, String active, final String account, String accountsProfile,
		int count) {
		boolean isActive = profile.id.equals(active);
		JPanel row = new JPanel(new BorderLayout(6, 2));
		row.setBackground(Theme.ROW);
		row.setAlignmentX(LEFT_ALIGNMENT);
		row.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.SEPARATOR),
			BorderFactory.createEmptyBorder(6, 8, 6, 6)));

		JPanel text = new JPanel();
		text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
		text.setOpaque(false);
		text.add(Sidebar.wrappedLabel(profile.name + (isActive ? "  (in use)" : ""),
			isActive ? Theme.ACCENT : Theme.TEXT, Theme.FONT, 200));
		List<String> linked = SettingsProfiles.linkedAccounts(profile.id);
		if (!linked.isEmpty()) {
			StringBuilder names = new StringBuilder("Loads for: ");
			for (int i = 0; i < linked.size(); i++) {
				names.append(i > 0 ? ", " : "").append(linked.get(i));
			}
			text.add(Sidebar.wrappedLabel(names.toString(), Theme.TEXT_DIM, Theme.FONT_SMALL, 200));
		}

		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
		buttons.setOpaque(false);
		if (!isActive) {
			buttons.add(this.button("Switch", true, new Runnable() {

				public void run() {
					ProfilesPanel.this.switchTo(profile.id);
				}
			}));
		}
		buttons.add(this.button("Rename", false, new Runnable() {

			public void run() {
				ProfilesPanel.this.rename(profile);
			}
		}));
		buttons.add(this.button("Duplicate", false, new Runnable() {

			public void run() {
				ProfilesPanel.this.create(profile.id);
			}
		}));
		if (!isActive && !SettingsProfiles.DEFAULT_ID.equals(profile.id)) {
			buttons.add(this.button("Delete", false, new Runnable() {

				public void run() {
					ProfilesPanel.this.delete(profile);
				}
			}));
		}
		if (account != null) {
			final boolean linkedHere = profile.id.equals(accountsProfile);
			buttons.add(this.button(linkedHere ? "Unlink " + account : "Link to " + account, false, new Runnable() {

				public void run() {
					if (linkedHere) {
						SettingsProfiles.unlink(account);
					} else {
						SettingsProfiles.link(account, profile.id);
					}
					ProfilesPanel.this.rebuild();
				}
			}));
		}

		JPanel column = new JPanel(new BorderLayout());
		column.setOpaque(false);
		column.add(text, BorderLayout.NORTH);
		column.add(buttons, BorderLayout.SOUTH);
		row.add(column, BorderLayout.CENTER);
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
		return row;
	}

	private void switchTo(final String id) {
		this.manager.invokeOnClientThread(new Runnable() {

			public void run() {
				ProfilesPanel.this.manager.switchProfile(id);
			}
		});
	}

	/** A new profile, blank or a copy of `copyOf`, after asking its name. */
	private void create(String copyOf) {
		String name = this.askName(copyOf == null ? "New profile" : "Copy of " + nameOf(copyOf));
		if (name == null) {
			return;
		}
		if (SettingsProfiles.create(name, copyOf) == null) {
			this.refuse("A profile needs a name of 1 to " + SettingsProfiles.MAX_NAME
				+ " characters that no other profile has.");
		}
		this.rebuild();
	}

	private void rename(SettingsProfiles.Profile profile) {
		String name = this.askName(profile.name);
		if (name == null) {
			return;
		}
		if (!SettingsProfiles.rename(profile.id, name)) {
			this.refuse("A profile needs a name of 1 to " + SettingsProfiles.MAX_NAME
				+ " characters that no other profile has.");
		}
		this.rebuild();
	}

	private void delete(SettingsProfiles.Profile profile) {
		List<String> linked = SettingsProfiles.linkedAccounts(profile.id);
		String extra = linked.isEmpty() ? "" : "\nIts links to " + linked.size() + " account(s) go with it.";
		int answer = JOptionPane.showConfirmDialog(this, "Delete the profile '" + profile.name + "'?" + extra
			+ "\nIts settings are kept in a 'deleted' folder, not erased.", "Delete profile",
			JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
		if (answer == JOptionPane.OK_OPTION) {
			SettingsProfiles.delete(profile.id);
			this.rebuild();
		}
	}

	private String askName(String suggested) {
		Object answer = JOptionPane.showInputDialog(this, "Profile name:", "Settings profile",
			JOptionPane.PLAIN_MESSAGE, null, null, suggested);
		return answer == null ? null : answer.toString();
	}

	private void refuse(String why) {
		JOptionPane.showMessageDialog(this, why, "Settings profile", JOptionPane.INFORMATION_MESSAGE);
	}

	private static String nameOf(String id) {
		List<SettingsProfiles.Profile> profiles = SettingsProfiles.list();
		for (int i = 0; i < profiles.size(); i++) {
			if (profiles.get(i).id.equals(id)) {
				return profiles.get(i).name;
			}
		}
		return "profile";
	}

	private JButton button(String label, boolean primary, final Runnable action) {
		JButton button = new JButton(label);
		button.setFont(Theme.FONT_SMALL);
		button.setForeground(primary ? Theme.ACCENT : Theme.TEXT_DIM);
		button.setBackground(Theme.DARKER);
		button.setFocusPainted(false);
		button.setFocusable(false);
		button.setBorder(BorderFactory.createCompoundBorder(
			BorderFactory.createLineBorder(primary ? Theme.ACCENT : Theme.SWITCH_OFF),
			BorderFactory.createEmptyBorder(2, 6, 2, 6)));
		button.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		button.addActionListener(new ActionListener() {

			public void actionPerformed(ActionEvent event) {
				action.run();
			}
		});
		return button;
	}
}
