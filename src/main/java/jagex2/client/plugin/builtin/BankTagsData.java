package jagex2.client.plugin.builtin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Bank tags' model, with nothing of the client in it: which items carry which tags, the tag tabs in
 * their order, each tab's layout, and the file and the export string they are kept in. RuneLite's
 * TagManager, TabManager and Layout, folded together. Item ids are always the UNNOTED item, so a note
 * and a placeholder count as the item (the plugin canonicalises before it asks).
 */
final class BankTagsData {

	/** RuneLite's default icon for a new tab: the spade. */
	static final int DEFAULT_ICON = 952;

	/** RuneLite's FILTERED_CHARS, and the comma the lists are written with. */
	private static final String FILTERED = "</>:,";

	/** Item -> its tags, in the order they were put on. A TreeMap so the file comes out the same every time. */
	final Map<Integer, List<String>> tags = new TreeMap<Integer, List<String>>();

	/** The tag tabs, top first: name -> icon item. */
	final LinkedHashMap<String, Integer> tabs = new LinkedHashMap<String, Integer>();

	/** A tab's layout, one item per cell, -1 for a gap. Only for tabs with their layout switched on. */
	final Map<String, int[]> layouts = new TreeMap<String, int[]>();

	/** The tab open when the bank was last closed, for "Remember last Tag Tab"; null for none. */
	String active;

	/** How far the tabs were scrolled. */
	int position;

	// ------------------------------------------------------------------ tags

	/**
	 * RuneLite's standardize: colour tags taken out, trimmed and lower-cased - and the characters its
	 * tags may not hold dropped, so a tag can never be mistaken for the search's own syntax.
	 */
	static String standardize(String tag) {
		if (tag == null) {
			return "";
		}
		String plain = tag.replaceAll("<[^>]*>", "").replaceAll("@[a-z0-9]{3}@", "");
		StringBuilder out = new StringBuilder();
		for (int i = 0; i < plain.length(); i++) {
			char c = plain.charAt(i);
			if (FILTERED.indexOf(c) < 0) {
				out.append(c);
			}
		}
		return out.toString().trim().toLowerCase();
	}

	/** A comma list as RuneLite reads one: split, trimmed, standardised, empties and repeats left out. */
	static List<String> splitTags(String csv) {
		List<String> out = new ArrayList<String>();
		if (csv == null) {
			return out;
		}
		for (String part : csv.split(",")) {
			String tag = standardize(part);
			if (tag.length() > 0 && !out.contains(tag)) {
				out.add(tag);
			}
		}
		return out;
	}

	static String joinTags(List<String> tags) {
		StringBuilder out = new StringBuilder();
		for (String tag : tags) {
			if (out.length() > 0) {
				out.append(", ");
			}
			out.append(tag);
		}
		return out.toString();
	}

	List<String> tagsOf(int item) {
		List<String> list = this.tags.get(item);
		return list == null ? new ArrayList<String>() : new ArrayList<String>(list);
	}

	boolean hasTag(int item, String tag) {
		List<String> list = this.tags.get(item);
		return list != null && list.contains(tag);
	}

	/** RuneLite's findTag: whether any of the item's tags starts with what was typed. */
	boolean findTag(int item, String search) {
		List<String> list = this.tags.get(item);
		if (list == null) {
			return false;
		}
		for (String tag : list) {
			if (tag.startsWith(search)) {
				return true;
			}
		}
		return false;
	}

	/** Replaces an item's tags; an item left with none is forgotten, and leaves every layout it was in. */
	void setTags(int item, List<String> next) {
		List<String> was = this.tagsOf(item);
		List<String> clean = new ArrayList<String>();
		for (String tag : next) {
			String t = standardize(tag);
			if (t.length() > 0 && !clean.contains(t)) {
				clean.add(t);
			}
		}
		if (clean.isEmpty()) {
			this.tags.remove(item);
		} else {
			this.tags.put(item, clean);
		}
		for (String tag : was) {
			if (!clean.contains(tag)) {
				this.dropFromLayout(tag, item);
			}
		}
	}

	boolean addTag(int item, String tag) {
		String t = standardize(tag);
		if (t.length() == 0 || this.hasTag(item, t)) {
			return false;
		}
		List<String> list = this.tagsOf(item);
		list.add(t);
		this.tags.put(item, list);
		return true;
	}

	boolean removeTag(int item, String tag) {
		List<String> list = this.tagsOf(item);
		if (!list.remove(tag)) {
			return false;
		}
		this.setTags(item, list);
		return true;
	}

	/** Every item carrying the tag, lowest id first. */
	List<Integer> itemsWith(String tag) {
		List<Integer> out = new ArrayList<Integer>();
		for (Map.Entry<Integer, List<String>> e : this.tags.entrySet()) {
			if (e.getValue().contains(tag)) {
				out.add(e.getKey());
			}
		}
		return out;
	}

	void removeTagFromAll(String tag) {
		for (Integer item : this.itemsWith(tag)) {
			this.removeTag(item, tag);
		}
		this.layouts.remove(tag);
	}

	// ------------------------------------------------------------------ tabs

	boolean hasTab(String name) {
		return this.tabs.containsKey(name);
	}

	List<String> tabNames() {
		return new ArrayList<String>(this.tabs.keySet());
	}

	boolean addTab(String name, int icon) {
		if (name.length() == 0 || this.tabs.containsKey(name)) {
			return false;
		}
		this.tabs.put(name, icon);
		return true;
	}

	/** The tab goes; its tags stay on the items, as RuneLite's "Only tab". */
	void removeTab(String name) {
		this.tabs.remove(name);
		this.layouts.remove(name);
		if (name.equals(this.active)) {
			this.active = null;
		}
	}

	/**
	 * Renames a tab and its tag on every item. Into a tag that already exists, the two are merged:
	 * every item gets the new tag and the old tab goes (RuneLite asks first; this says so in the chat).
	 */
	void rename(String from, String to) {
		if (from.equals(to) || !this.tabs.containsKey(from)) {
			return;
		}
		for (Integer item : this.itemsWith(from)) {
			List<String> list = this.tagsOf(item);
			int at = list.indexOf(from);
			if (list.contains(to)) {
				list.remove(at);
			} else {
				list.set(at, to);
			}
			this.tags.put(item, list);
		}
		LinkedHashMap<String, Integer> next = new LinkedHashMap<String, Integer>();
		boolean merging = this.tabs.containsKey(to);
		for (Map.Entry<String, Integer> e : this.tabs.entrySet()) {
			if (e.getKey().equals(from)) {
				if (!merging) {
					next.put(to, e.getValue());
				}
			} else {
				next.put(e.getKey(), e.getValue());
			}
		}
		this.tabs.clear();
		this.tabs.putAll(next);
		int[] layout = this.layouts.remove(from);
		if (layout != null && !this.layouts.containsKey(to)) {
			this.layouts.put(to, layout);
		}
		if (from.equals(this.active)) {
			this.active = to;
		}
	}

	/**
	 * A tab let go on another: with the bank's insert mode it moves there and the rest shuffle along,
	 * otherwise the two swap - RuneLite reads the same setting for its tabs.
	 */
	void moveTab(String from, String to, boolean insert) {
		List<String> names = this.tabNames();
		int a = names.indexOf(from);
		int b = names.indexOf(to);
		if (a < 0 || b < 0 || a == b) {
			return;
		}
		if (insert) {
			names.remove(a);
			names.add(b, from);
		} else {
			names.set(a, to);
			names.set(b, from);
		}
		LinkedHashMap<String, Integer> next = new LinkedHashMap<String, Integer>();
		for (String name : names) {
			next.put(name, this.tabs.get(name));
		}
		this.tabs.clear();
		this.tabs.putAll(next);
	}

	// ------------------------------------------------------------------ layouts

	/** A fresh layout: the tagged items the bank holds, in the bank's order. */
	void enableLayout(String tag, int[] bank) {
		List<Integer> cells = new ArrayList<Integer>();
		if (bank != null) {
			for (int obj : bank) {
				if (obj >= 0 && this.hasTag(obj, tag) && !cells.contains(obj)) {
					cells.add(obj);
				}
			}
		}
		int[] out = new int[cells.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = cells.get(i);
		}
		this.layouts.put(tag, out);
	}

	/**
	 * RuneLite's layout catch-up: a tagged item the bank holds that the layout has no cell for goes in
	 * the first gap, or on the end. True when anything was added.
	 */
	boolean syncLayout(String tag, int[] bank) {
		int[] layout = this.layouts.get(tag);
		if (layout == null || bank == null) {
			return false;
		}
		boolean changed = false;
		for (int obj : bank) {
			if (obj < 0 || !this.hasTag(obj, tag) || indexOf(layout, obj) >= 0) {
				continue;
			}
			int gap = indexOf(layout, -1);
			if (gap < 0) {
				layout = Arrays.copyOf(layout, layout.length + 1);
				gap = layout.length - 1;
			}
			layout[gap] = obj;
			changed = true;
		}
		this.layouts.put(tag, layout);
		return changed;
	}

	/**
	 * A cell dragged to another in a layout. Swap: the two cells change places. Insert: the item goes
	 * to the target and what is there moves along a cell at a time to the next gap, as RuneLite's
	 * Layout.insert. Nothing in the bank moves either way.
	 */
	void moveInLayout(String tag, int from, int to, boolean insert) {
		int[] layout = this.layouts.get(tag);
		if (layout == null || from < 0 || to < 0 || from == to) {
			return;
		}
		int size = Math.max(layout.length, Math.max(from, to) + 1);
		int[] cells = Arrays.copyOf(layout, size);
		for (int i = layout.length; i < size; i++) {
			cells[i] = -1;
		}
		int item = cells[from];
		if (!insert || cells[to] == -1) {
			cells[from] = cells[to];
			cells[to] = item;
		} else {
			cells[from] = -1;
			int gap = to;
			while (gap < cells.length && cells[gap] != -1) {
				gap++;
			}
			if (gap == cells.length) {
				cells = Arrays.copyOf(cells, cells.length + 1);
			}
			for (int i = gap; i > to; i--) {
				cells[i] = cells[i - 1];
			}
			cells[to] = item;
		}
		this.layouts.put(tag, trim(cells));
	}

	/** RuneLite's Duplicate-item: the cell's item again, in the first gap after it or on the end. */
	void duplicate(String tag, int cell) {
		int[] layout = this.layouts.get(tag);
		if (layout == null || cell < 0 || cell >= layout.length || layout[cell] < 0) {
			return;
		}
		int at = -1;
		for (int i = cell + 1; i < layout.length; i++) {
			if (layout[i] == -1) {
				at = i;
				break;
			}
		}
		if (at < 0) {
			layout = Arrays.copyOf(layout, layout.length + 1);
			at = layout.length - 1;
		}
		layout[at] = layout[cell];
		this.layouts.put(tag, layout);
	}

	/** RuneLite's Remove-layout: the cell is left empty. */
	void clearCell(String tag, int cell) {
		int[] layout = this.layouts.get(tag);
		if (layout == null || cell < 0 || cell >= layout.length) {
			return;
		}
		layout[cell] = -1;
		this.layouts.put(tag, trim(layout));
	}

	private void dropFromLayout(String tag, int item) {
		int[] layout = this.layouts.get(tag);
		if (layout == null) {
			return;
		}
		for (int i = 0; i < layout.length; i++) {
			if (layout[i] == item) {
				layout[i] = -1;
			}
		}
		this.layouts.put(tag, trim(layout));
	}

	/** How many cells of a layout show this item. */
	int countIn(String tag, int item) {
		int[] layout = this.layouts.get(tag);
		int n = 0;
		if (layout != null) {
			for (int obj : layout) {
				if (obj == item) {
					n++;
				}
			}
		}
		return n;
	}

	static int indexOf(int[] cells, int obj) {
		for (int i = 0; i < cells.length; i++) {
			if (cells[i] == obj) {
				return i;
			}
		}
		return -1;
	}

	/** Trailing gaps cut off, so a layout never grows from moves into empty space alone. */
	static int[] trim(int[] cells) {
		int end = cells.length;
		while (end > 0 && cells[end - 1] == -1) {
			end--;
		}
		return end == cells.length ? cells : Arrays.copyOf(cells, end);
	}

	// ------------------------------------------------------------------ export and import, RuneLite's format

	/**
	 * "banktags,1,name,icon,item,item,...[,layout,cell,item,cell,item...]" - RuneLite's export: the
	 * tagged items not in the layout, then the layout's cells as pairs.
	 */
	String export(String tag) {
		StringBuilder out = new StringBuilder("banktags,1,");
		Integer icon = this.tabs.get(tag);
		out.append(tag).append(',').append(icon == null ? DEFAULT_ICON : icon);
		int[] layout = this.layouts.get(tag);
		for (Integer item : this.itemsWith(tag)) {
			if (layout == null || indexOf(layout, item) < 0) {
				out.append(',').append(item);
			}
		}
		if (layout != null) {
			out.append(",layout");
			for (int i = 0; i < layout.length; i++) {
				if (layout[i] >= 0) {
					out.append(',').append(i).append(',').append(layout[i]);
				}
			}
		}
		return out.toString();
	}

	/**
	 * An export read back in: the tab made (or its icon updated), every item tagged, and the layout
	 * set when there is one. Also RuneLite's older form without the header, "name,icon,item,...".
	 * The tab's name, or null for something that is not an export.
	 */
	String importTab(String text) {
		if (text == null) {
			return null;
		}
		String[] parts = text.trim().split(",");
		int at = 0;
		if (parts.length >= 2 && parts[0].trim().equals("banktags")) {
			if (!parts[1].trim().equals("1")) {
				return null;
			}
			at = 2;
		}
		if (parts.length - at < 2) {
			return null;
		}
		String name = standardize(parts[at]);
		int icon;
		try {
			icon = Integer.parseInt(parts[at + 1].trim());
		} catch (NumberFormatException notOne) {
			return null;
		}
		if (name.length() == 0) {
			return null;
		}
		List<Integer> items = new ArrayList<Integer>();
		int[] layout = null;
		try {
			int i = at + 2;
			for (; i < parts.length && !parts[i].trim().equals("layout"); i++) {
				items.add(Integer.parseInt(parts[i].trim()));
			}
			if (i < parts.length) {
				List<int[]> pairs = new ArrayList<int[]>();
				int size = 0;
				for (i++; i + 1 < parts.length; i += 2) {
					int cell = Integer.parseInt(parts[i].trim());
					int item = Integer.parseInt(parts[i + 1].trim());
					if (cell < 0 || cell > 5000) {
						return null;
					}
					pairs.add(new int[] { cell, item });
					size = Math.max(size, cell + 1);
				}
				layout = new int[size];
				Arrays.fill(layout, -1);
				for (int[] pair : pairs) {
					layout[pair[0]] = pair[1];
					items.add(pair[1]);
				}
			}
		} catch (NumberFormatException garbled) {
			return null;
		}
		if (this.tabs.containsKey(name)) {
			this.tabs.put(name, icon);
		} else {
			this.addTab(name, icon);
		}
		for (Integer item : items) {
			if (item >= 0) {
				this.addTag(item, name);
			}
		}
		if (layout != null) {
			this.layouts.put(name, layout);
		}
		return name;
	}

	// ------------------------------------------------------------------ the file

	/**
	 * One line each: "item=4151,melee,slayer", "tab=952,melee" in order, "layout=melee,4151,-1,1215",
	 * "active=melee", "position=2".
	 */
	String save() {
		StringBuilder out = new StringBuilder();
		for (Map.Entry<Integer, List<String>> e : this.tags.entrySet()) {
			out.append("item=").append(e.getKey());
			for (String tag : e.getValue()) {
				out.append(',').append(tag);
			}
			out.append('\n');
		}
		for (Map.Entry<String, Integer> e : this.tabs.entrySet()) {
			out.append("tab=").append(e.getValue()).append(',').append(e.getKey()).append('\n');
		}
		for (Map.Entry<String, int[]> e : this.layouts.entrySet()) {
			out.append("layout=").append(e.getKey());
			for (int obj : e.getValue()) {
				out.append(',').append(obj);
			}
			out.append('\n');
		}
		if (this.active != null) {
			out.append("active=").append(this.active).append('\n');
		}
		out.append("position=").append(this.position).append('\n');
		return out.toString();
	}

	static BankTagsData load(String text) {
		BankTagsData data = new BankTagsData();
		if (text == null) {
			return data;
		}
		for (String raw : text.split("\n")) {
			String line = raw.trim();
			int eq = line.indexOf('=');
			if (eq <= 0) {
				continue;
			}
			String key = line.substring(0, eq);
			String[] parts = line.substring(eq + 1).split(",");
			try {
				if (key.equals("item") && parts.length >= 2) {
					int item = Integer.parseInt(parts[0].trim());
					List<String> list = new ArrayList<String>();
					for (int i = 1; i < parts.length; i++) {
						list.add(parts[i]);
					}
					if (item >= 0) {
						data.setTags(item, list);
					}
				} else if (key.equals("tab") && parts.length >= 2) {
					data.addTab(standardize(parts[1]), Integer.parseInt(parts[0].trim()));
				} else if (key.equals("layout") && parts.length >= 1) {
					String tag = standardize(parts[0]);
					int[] cells = new int[parts.length - 1];
					for (int i = 1; i < parts.length; i++) {
						cells[i - 1] = Integer.parseInt(parts[i].trim());
					}
					if (tag.length() > 0) {
						data.layouts.put(tag, cells);
					}
				} else if (key.equals("active")) {
					String tag = standardize(line.substring(eq + 1));
					data.active = tag.length() == 0 ? null : tag;
				} else if (key.equals("position")) {
					data.position = Math.max(0, Integer.parseInt(parts[0].trim()));
				}
			} catch (NumberFormatException garbled) {
				// a hand-edited line, dropped
			}
		}
		if (data.active != null && !data.tabs.containsKey(data.active)) {
			data.active = null;
		}
		return data;
	}
}
