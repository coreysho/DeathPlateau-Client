/*
 * Headless test for the Notes plugin, and for the page API under it: ConfigList.textArea,
 * textAreaText and onTextArea, and the box PanelPage draws for them.
 *
 * WHAT THIS GUARDS. A note is the one thing on the page, so the test types into the real box the
 * sidebar shows and reads back what the plugin kept and what is on disk: saved a moment after the
 * typing stops and at once when the box is left, never overwritten by the plugin's echo of an older
 * text while the player is still typing, carried over when the player goes to another page, and
 * there again after a restart and on any account, as RuneLite's one global note is.
 */
package jagex2.client.plugin.ui;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;

import jagex2.client.Client;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;

public class NotesTest {

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static Client client;
	static PluginManager manager;

	public static void main(String[] args) throws Exception {
		System.out.println("1. the plugin");
		Class<?> type = Class.forName("jagex2.client.plugin.builtin.NotesPlugin");
		PluginDescriptor d = type.getAnnotation(PluginDescriptor.class);
		check(d != null && "Notes".equals(d.name()) && "Enable the Notes panel".equals(d.description()),
			"RuneLite's name and description");
		check(d != null && !d.enabledByDefault() && d.apiLevel() == 18 && "notes".equals(d.key()),
			"the plugin starts switched off, and says it needs API 18");
		check(Icons.isKnown("note"), "its rail icon is one of the sidebar's own");

		if (java.awt.GraphicsEnvironment.isHeadless()) {
			System.out.println("  SKIP  no display, so a Client cannot be constructed");
			finish();
		}
		client = new Client();
		manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.isEnabled() != entry.key.equals("notes")) {
				manager.setEnabled(entry, entry.key.equals("notes"));
			}
		}
		manager.onClientTick(1);

		System.out.println();
		System.out.println("2. the page and the file");
		PluginManager.PanelSnapshot page = notes();
		check(page != null && "Notes".equals(page.title) && "note".equals(page.icon), "a page on the rail named Notes, with the note icon");
		check(page != null && page.textArea && "".equals(page.textAreaText) && page.rows.isEmpty(),
			"a box of text and no rows, empty to begin with");
		page.typeText("Buy:\n\t100 lobsters\nSell: whip");
		check("Buy:\n\t100 lobsters\nSell: whip".equals(notes().textAreaText), "what is typed is what the plugin keeps, lines and tabs and all");
		check("Buy:\n\t100 lobsters\nSell: whip".equals(onDisk()), "and it is written to the plugin's file at once");
		restart();
		check("Buy:\n\t100 lobsters\nSell: whip".equals(notes().textAreaText), "switched off and on again: the note is read back");
		client.ingame = true;
		Client.localPlayer = new jagex2.dash3d.ClientPlayer();
		Client.localPlayer.name = "Somebody";
		manager.onClientTick(2);
		check("Buy:\n\t100 lobsters\nSell: whip".equals(notes().textAreaText), "logged in on any account: the same one note, as RuneLite's");
		client.ingame = false;
		manager.onClientTick(3);
		check("Buy:\n\t100 lobsters\nSell: whip".equals(notes().textAreaText), "and on the login screen too");

		System.out.println();
		System.out.println("3. the box on the page");
		box();
		finish();
	}

	static void finish() {
		System.out.println();
		if (fails > 0) {
			System.out.println(fails + " FAILED");
			System.exit(1);
		}
		System.out.println("all passed");
		System.exit(0);
	}

	static PluginManager.PanelSnapshot notes() {
		List<PluginManager.PanelSnapshot> all = manager.snapshotPanels();
		for (PluginManager.PanelSnapshot s : all) {
			if (s.entry.key.equals("notes")) {
				return s;
			}
		}
		return null;
	}

	static PluginManager.Entry entry(String key) {
		for (PluginManager.Entry entry : manager.getPlugins()) {
			if (entry.key.equals(key)) {
				return entry;
			}
		}
		return null;
	}

	static void restart() {
		manager.setEnabled(entry("notes"), false);
		check(notes() == null, "switched off: the page leaves the rail");
		manager.setEnabled(entry("notes"), true);
		manager.onClientTick(4);
	}

	static String onDisk() throws Exception {
		List<File> found = new ArrayList<File>();
		find(new File(System.getProperty("user.home")), found);
		if (found.size() != 1) {
			return "(" + found.size() + " notes.txt files)";
		}
		return new String(Files.readAllBytes(found.get(0).toPath()), StandardCharsets.UTF_8);
	}

	static void find(File dir, List<File> out) {
		File[] files = dir.listFiles();
		if (files == null) {
			return;
		}
		for (File f : files) {
			if (f.isDirectory()) {
				find(f, out);
			} else if (f.getName().equals("notes.txt") && f.getParentFile().getName().equals("notes")) {
				out.add(f);
			}
		}
	}

	// ------------------------------------------------------------------ 3

	static PanelPage panel;

	static void edt(final Runnable r) throws Exception {
		SwingUtilities.invokeAndWait(r);
	}

	static String boxText() throws Exception {
		final String[] out = new String[1];
		edt(new Runnable() {

			public void run() {
				out[0] = panel.notesText();
			}
		});
		return out[0];
	}

	static void show(final PluginManager.PanelSnapshot s) throws Exception {
		edt(new Runnable() {

			public void run() {
				panel.show(s);
			}
		});
	}

	static void typeInBox(final String text) throws Exception {
		edt(new Runnable() {

			public void run() {
				panel.typeNotes(text);
			}
		});
	}

	/** The box losing focus, as clicking back into the game does. */
	static void leaveBox() throws Exception {
		final javax.swing.JTextArea area = (javax.swing.JTextArea) field("notes");
		edt(new Runnable() {

			public void run() {
				// to the box's own listeners, as the focus manager hands it them: a FOCUS_LOST sent
				// through dispatchEvent to a box that never had focus is dropped on the way
				java.awt.event.FocusEvent lost = new java.awt.event.FocusEvent(area, java.awt.event.FocusEvent.FOCUS_LOST);
				for (java.awt.event.FocusListener listener : area.getFocusListeners()) {
					listener.focusLost(lost);
				}
			}
		});
	}

	static Object field(String name) throws Exception {
		java.lang.reflect.Field f = PanelPage.class.getDeclaredField(name);
		f.setAccessible(true);
		return f.get(panel);
	}

	static void action(final String name) throws Exception {
		final javax.swing.JTextArea area = (javax.swing.JTextArea) field("notes");
		edt(new Runnable() {

			public void run() {
				area.getActionMap().get(name).actionPerformed(new java.awt.event.ActionEvent(area, 0, name));
			}
		});
	}

	static void box() throws Exception {
		edt(new Runnable() {

			public void run() {
				panel = new PanelPage(manager);
			}
		});
		show(notes());
		check("Buy:\n\t100 lobsters\nSell: whip".equals(boxText()), "the box opens with the note in it");
		javax.swing.JPanel body = (javax.swing.JPanel) field("body");
		javax.swing.JPanel box = (javax.swing.JPanel) field("notesBox");
		check(box.getParent() == body, "and the box is on the page, under the heading");
		javax.swing.JPanel rows = (javax.swing.JPanel) field("rows");
		check(rows.getComponentCount() == 1, "with nothing but the heading above it: no \"Nothing here yet\" (" + rows.getComponentCount() + ")");
		javax.swing.JTextArea area = (javax.swing.JTextArea) field("notes");
		check(area.getLineWrap() && area.getWrapStyleWord() && area.getTabSize() == 2, "it wraps at words, and a tab is two, as RuneLite's");

		// Undo does not undo the note being loaded into the box.
		action("Undo");
		check("Buy:\n\t100 lobsters\nSell: whip".equals(boxText()), "Ctrl+Z straight away leaves the loaded note alone");
		edt(new Runnable() {

			public void run() {
				try {
					((javax.swing.JTextArea) field("notes")).getDocument().insertString(0, "X", null);
				} catch (Exception error) {
					throw new RuntimeException(error);
				}
			}
		});
		action("Undo");
		check("Buy:\n\t100 lobsters\nSell: whip".equals(boxText()), "Ctrl+Z takes back what was typed");
		action("Redo");
		check(("X" + "Buy:\n\t100 lobsters\nSell: whip").equals(boxText()), "and Ctrl+Y puts it back");

		// Saved a moment after the typing stops.
		typeInBox("Typed and left");
		Thread.sleep(PanelPage.NOTES_SAVE_DELAY + 500);
		edt(new Runnable() {

			public void run() {
			}
		});
		manager.onClientTick(5);
		check("Typed and left".equals(notes().textAreaText), "typing then stopping: the plugin has the text without the box being left");
		check("Typed and left".equals(onDisk()), "and it is on disk");

		// And at once when the box is left.
		typeInBox("Typed then clicked away");
		leaveBox();
		manager.onClientTick(6);
		check("Typed then clicked away".equals(notes().textAreaText), "leaving the box: saved at once, as RuneLite saves on focus lost");

		// The plugin's own change reaches the box when nobody is typing.
		PluginManager.PanelSnapshot now = notes();
		now.typeText("Changed elsewhere");
		show(notes());
		check("Changed elsewhere".equals(boxText()), "a new note from the plugin is shown in the box");

		// But never over what is being typed.
		typeInBox("Still typing");
		notes().typeText("An older echo");
		show(notes());
		check("Still typing".equals(boxText()), "the plugin's text changing while the player types does not eat the typing");
		leaveBox();
		manager.onClientTick(7);
		check("Still typing".equals(notes().textAreaText), "and what was typed is what is kept");

		// Another page: the box goes, and what was typed goes to the page it was typed on.
		manager.setEnabled(entry("loot-tracker"), true);
		manager.onClientTick(8);
		PluginManager.PanelSnapshot other = null;
		for (PluginManager.PanelSnapshot s : manager.snapshotPanels()) {
			if (!s.entry.key.equals("notes")) {
				other = s;
			}
		}
		show(notes());
		typeInBox("Typed before switching");
		show(other);
		manager.onClientTick(9);
		check(other != null && box.getParent() != body, "another plugin's page: no box on it");
		check(rows.getComponentCount() > 1 || other == null, "and its own rows or its empty message instead");
		check("Typed before switching".equals(notes().textAreaText), "what was typed before switching pages was kept, by the notes");
		show(notes());
		check("Typed before switching".equals(boxText()) && box.getParent() == body, "back on Notes: the box and the note");
		check("Typed before switching".equals(onDisk()), "and the file has it");
	}
}
