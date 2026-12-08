/*
 * Headless test for the fourth plugin round: Inventory grid, Interact highlight, Metronome and
 * Screen markers, and the API level 27 they are built on.
 *
 * WHAT THIS GUARDS.
 *   - Inventory grid draws only while the client itself calls it a drag, only on the bag and the
 *     bag beside the bank, a square per cell and the hovered one picked out, with the swap's preview.
 *   - The model outline is the silhouette's own edge, `width` thick, fading at the feather, with
 *     the faces the scene leaves out left out here too - and leaves nothing behind for the next.
 *   - Interact highlight's flash is RuneLite's, and its target is kept and let go of when RuneLite's is.
 *   - Metronome plays its tick and tock on RuneLite's beat, from the two sounds the cache names.
 *   - Screen markers are drawn with the mouse, saved as text, drawn over the whole game, and in
 *     fixed mode laid over each area only as it goes on the screen - the area's own pixels put back.
 */
package jagex2.client.plugin.builtin;

import java.util.List;
import java.util.Map;

import jagex2.client.Client;
import jagex2.client.plugin.ItemSlot;
import jagex2.client.plugin.OutlineProbe;
import jagex2.client.plugin.Overlay;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.client.plugin.event.GameTick;
import jagex2.client.plugin.event.MenuOptionClicked;
import jagex2.client.plugin.event.MenuOptionClicked.Target;
import jagex2.client.plugin.event.NpcDespawned;
import jagex2.graphics.Pix2D;
import jagex2.graphics.PixMap;

public class PluginsCTest {

	static void check(boolean ok, String what) {
		ItemSlotTesting.check(ok, what);
	}

	static final int WHIP = 4151;
	static final int LOBSTER = 379;

	/** The bag beside the bank: a root of the test's own round ItemSlot.BANK_SIDE's 4x7 grid. */
	static final int BANK_SIDE_ROOT = 2005;

	public static void main(String[] args) throws Exception {
		System.out.println("1. the level and the descriptors");
		descriptors();
		System.out.println();
		System.out.println("2. the model outline");
		outline();
		System.out.println();
		System.out.println("3. Interact highlight's flash and target");
		interact();
		sceneOrder();
		System.out.println();
		System.out.println("4. Metronome's beat");
		metronome();
		System.out.println();
		System.out.println("5. Screen markers' saved text");
		markerText();
		ItemSlotTesting.setUp("inventory-grid", "interact-highlight", "metronome", "screen-markers");
		if (ItemSlotTesting.client != null) {
			System.out.println();
			System.out.println("6. in a client: Inventory grid");
			grid();
			System.out.println();
			System.out.println("7. in a client: menu targets");
			menuTargets();
			System.out.println();
			System.out.println("8. in a client: Metronome");
			metronomeInClient();
			System.out.println();
			System.out.println("9. in a client: Screen markers");
			markers();
		}
		ItemSlotTesting.finish();
	}

	// ------------------------------------------------------------------ 1

	static void descriptors() throws Exception {
		check(PluginApi.LEVEL >= 27 && PluginApi.supports(27), "this client has API level 27 (" + PluginApi.LEVEL + ")");
		Class<?>[] plugins = { InventoryGridPlugin.class, InteractHighlightPlugin.class, MetronomePlugin.class, ScreenMarkersPlugin.class };
		String[] keys = { "inventory-grid", "interact-highlight", "metronome", "screen-markers" };
		boolean[] on = { false, false, false, true };
		for (int i = 0; i < plugins.length; i++) {
			PluginDescriptor d = plugins[i].getAnnotation(PluginDescriptor.class);
			check(d != null && d.apiLevel() == 27 && keys[i].equals(d.key()) && d.enabledByDefault() == on[i],
				d.name() + ": key " + keys[i] + ", API 27, " + (on[i] ? "on by default, as RuneLite" : "off by default"));
		}
		java.lang.reflect.Field f = PluginManager.class.getDeclaredField("BUILT_IN");
		f.setAccessible(true);
		List<String> built = java.util.Arrays.asList((String[]) f.get(null));
		for (Class<?> c : plugins) {
			check(built.contains(c.getName()), c.getSimpleName() + " is built in");
		}
		check(Overlay.LAYER_TOP == 5, "LAYER_TOP is a layer of its own, 5");
	}

	// ------------------------------------------------------------------ 2

	static int at(int[] px, int w, int x, int y) {
		return px[y * w + x] & 0xFFFFFF;
	}

	static void outline() {
		int w = 100;
		int h = 80;
		// a box 20..59 x 20..49 as two triangles
		int[][] box = { { 20, 20, 59, 20, 59, 49 }, { 20, 20, 59, 49, 20, 49 } };
		int[] px = OutlineProbe.triangles(w, h, box, 0xFF0000, 255, 3, 0);
		check(px[w * h] == 1, "an outline is drawn and says so");
		check(at(px, w, 40, 35) == 0 && at(px, w, 21, 21) == 0, "nothing on the shape itself: it is a ring round it");
		check(at(px, w, 40, 19) == 0xFF0000 && at(px, w, 40, 17) == 0xFF0000 && at(px, w, 40, 16) == 0,
			"three pixels above the top edge, and the fourth left alone");
		check(at(px, w, 62, 35) == 0xFF0000 && at(px, w, 63, 35) == 0, "three to the right, and no further");
		int ring = 0;
		for (int i = 0; i < w * h; i++) {
			ring += (px[i] & 0xFFFFFF) == 0xFF0000 ? 1 : 0;
		}
		int[] thin = OutlineProbe.triangles(w, h, box, 0xFF0000, 255, 1, 0);
		int thinRing = 0;
		for (int i = 0; i < w * h; i++) {
			thinRing += (thin[i] & 0xFFFFFF) == 0xFF0000 ? 1 : 0;
		}
		check(thinRing == 2 * (40 + 30) + 4 - 4 || thinRing == 2 * (40 + 30), "width 1 is the one-pixel ring round the box (" + thinRing + " px)");
		check(ring > thinRing * 2, "width 3 is a wider one (" + ring + " px)");
		int corner = at(px, w, 17, 17);
		check(corner == 0, "the corners are rounded off, not squared: three out diagonally is beyond the ring");

		// Two shapes apart: the gap between them stays a gap. A hull would fill it.
		int[][] two = { { 10, 10, 30, 10, 10, 60 }, { 70, 10, 90, 10, 90, 60 } };
		int[] gap = OutlineProbe.triangles(w, h, two, 0x00FF00, 255, 3, 0);
		check(at(gap, w, 50, 20) == 0, "two shapes are ringed apart, the gap between them left as it is");

		// The feather: the outer ring fainter than the inner one.
		int[] soft = OutlineProbe.triangles(w, h, box, 0xFF0000, 255, 4, 4);
		int inner = (at(soft, w, 40, 19) >> 16) & 0xFF;
		int outer = (at(soft, w, 40, 16) >> 16) & 0xFF;
		check(outer > 0 && outer < inner, "feathered: the outermost ring is fainter than the innermost (" + outer + " < " + inner + ")");
		int[] hard = OutlineProbe.triangles(w, h, box, 0xFF0000, 255, 4, 0);
		check(((at(hard, w, 40, 16) >> 16) & 0xFF) == 0xFF, "feather 0: a hard edge, the outermost ring as solid as the rest");

		int[] faint = OutlineProbe.triangles(w, h, box, 0xFF0000, 0x80, 2, 0);
		int red = (at(faint, w, 40, 19) >> 16) & 0xFF;
		check(red > 0x60 && red < 0xA0, "the opacity is an alpha over what is there (" + red + ")");

		int[] none = OutlineProbe.triangles(w, h, new int[0][], 0xFF0000, 255, 3, 0);
		check(none[w * h] == 0, "nothing filled, nothing drawn, and it says so");
		check(OutlineProbe.clearedAfterDraw(w, h), "the mask is empty after each outline, and a fill given up is cleared by the next");

		int[] model = OutlineProbe.squareModel(200, 200, 100, 1000, false, 512);
		check(model[100 * 200 + 100] == 1 && model[100 * 200 + 140] == 1 && model[100 * 200 + 160] == 0,
			"a model is projected as the scene projects it: 200 wide at depth 1000 and zoom 512 is about 102 pixels");
		int[] hidden = OutlineProbe.squareModel(200, 200, 100, 1000, true, 512);
		check(hidden[60 * 200 + 140] == 1 && hidden[140 * 200 + 60] == 0,
			"a face the scene leaves out (field1206 -1) is left out of the outline too");
		int[] behind = OutlineProbe.squareModel(200, 200, 100, 40, false, 512);
		int n = 0;
		for (int v : behind) {
			n += v;
		}
		check(n == 0, "a face nearer than the scene's near plane is not projected");

		int[] solid = OutlineProbe.spriteAlpha(0x00FF00, 0x000000, 255);
		int[] see = OutlineProbe.spriteAlpha(0x00FF00, 0x000000, 77);
		check((solid[8 * 32 + 8] & 0xFFFFFF) == 0x00FF00, "a sprite at alpha 255 is the sprite");
		int g = (see[8 * 32 + 8] >> 8) & 0xFF;
		check(g > 0x40 && g < 0x60, "at 77, RuneLite's 30% (" + g + ")");
		check((see[0] & 0xFFFFFF) == 0, "and nothing outside it");
	}

	// ------------------------------------------------------------------ 3

	/**
	 * THE ONE THING A FAKE SCENE CANNOT SAY. drawOutline finds an npc or a player by the scene's own
	 * entry for it, and drawScene takes those entries out again with clearLocChanges. With the clear
	 * first, the scene-layer overlay ran over a scene with nobody in it: locs and items outlined,
	 * npcs and players never - found in a real client, not here. So the order is read off the source.
	 */
	static void sceneOrder() throws Exception {
		String client = new String(java.nio.file.Files.readAllBytes(new java.io.File(System.getProperty("dp.root", "."),
			"src/main/java/jagex2/client/Client.java").toPath()), "UTF-8");
		int draw = client.indexOf("this.scene.draw(this.cameraX");
		int overlays = client.indexOf("jagex2.client.plugin.Overlay.LAYER_SCENE);", draw);
		int clear = client.indexOf("this.scene.clearLocChanges();", draw);
		check(draw >= 0 && overlays > draw && clear > overlays,
			"the scene-layer overlays run before clearLocChanges, so an npc or a player is still in the scene to outline");
		// Screen markers' twin of it: the fixed frame's target is chosen by every frame, before the
		// capture borrows it (section 9 checks what choosing it does).
		int frame = client.indexOf("\tpublic void draw() {");
		int choose = client.indexOf("this.chooseFixedTarget();", frame);
		int capture = client.indexOf("this.beginFrameCapture();", frame);
		check(frame >= 0 && choose > frame && capture > choose,
			"every frame chooses the fixed frame's target for the top layer, before a capture borrows it");
	}

	static void interact() {
		InteractHighlightPlugin p = new InteractHighlightPlugin();
		check("FFFF00".equals(p.npcHoverHighlightColor) && "FF0000".equals(p.npcInteractHighlightColor)
			&& "FF0000".equals(p.npcAttackHighlightColor) && "00FFFF".equals(p.objectHoverHighlightColor)
			&& "00FFFF".equals(p.playerHoverHighlightColor) && "00FFFF".equals(p.itemHoverHighlightColor),
			"RuneLite's colours: npcs yellow, the rest cyan, red when interacting");
		check(p.borderWidth == 4 && p.outlineFeather == 4 && p.opacity == 0x90, "border 4, feather 4, at RuneLite's 0x90 opacity");
		int[] c0 = InteractHighlightPlugin.clickColour(0x00FFFF, 0xFF0000, 0x90, 0);
		int[] c5 = InteractHighlightPlugin.clickColour(0x00FFFF, 0xFF0000, 0x90, 5);
		int[] c7 = InteractHighlightPlugin.clickColour(0x00FFFF, 0xFF0000, 0x90, 7);
		int[] c10 = InteractHighlightPlugin.clickColour(0x00FFFF, 0xFF0000, 0x90, 10);
		check(c0[0] == 0x00FFFF && c0[1] == 0x90, "the click starts at the hover colour");
		check(c5[0] == 0xFFFFFF && c5[1] == 255, "flashes white five cycles in");
		check(c7[0] != 0xFFFFFF && c7[0] != 0xFF0000 && ((c7[0] >> 16) & 0xFF) == 0xFF, "and fades from white to red");
		check(c10[0] == 0xFF0000 && c10[1] == 0x90, "and is the interact colour from ten cycles on");

		Target npc = new Target(Target.NPC, 50, 2, 10, 10, 7);
		Target sameNpc = new Target(Target.NPC, 51, 1, 12, 12, 7);
		Target other = new Target(Target.NPC, 50, 2, 10, 10, 8);
		check(InteractHighlightPlugin.same(npc, sameNpc) && !InteractHighlightPlugin.same(npc, other),
			"an npc is the same npc by its index, whatever it is doing");
		Target loc = new Target(Target.LOC, 1276, 1, 30, 40);
		check(InteractHighlightPlugin.same(loc, new Target(Target.LOC, 1276, 2, 30, 40))
			&& !InteractHighlightPlugin.same(loc, new Target(Target.LOC, 1276, 1, 31, 40)),
			"a loc is the same loc by its id and tile");
		check(InteractHighlightPlugin.spell(new Target(Target.NPC, 1, 0, 0, 0, 1), "Cast Wind Strike")
			&& !InteractHighlightPlugin.spell(new Target(Target.NPC, 1, 0, 0, 0, 1), "Use Bones with")
			&& !InteractHighlightPlugin.spell(new Target(Target.NPC, 1, 2, 0, 0, 1), "Attack"),
			"a spell on an npc is an attack; a Use is not");
	}

	// ------------------------------------------------------------------ 4

	static void metronome() throws Exception {
		MetronomePlugin p = new MetronomePlugin();
		check(p.tickCount == 1 && p.tickVolume == 96 && p.tockVolume == 0, "a beat every tick, ticks at 96, tocks off, as RuneLite");
		check(MetronomePlugin.volume(200) == 127 && MetronomePlugin.volume(-3) == 0, "volumes kept to 0..127");
		if (ItemSlotTesting.haveContent()) {
			Map<String, Integer> synth = ItemSlotTesting.pack("synth.pack");
			check(Integer.valueOf(MetronomePlugin.TICK_SOUND).equals(synth.get("pop2"))
				&& Integer.valueOf(MetronomePlugin.TOCK_SOUND).equals(synth.get("pop1")),
				"the tick is pop2 and the tock pop1, read from synth.pack (" + synth.get("pop2") + ", " + synth.get("pop1") + ")");
		} else {
			ItemSlotTesting.skip("no content repo, so the sound ids are not checked against synth.pack");
		}
	}

	// ------------------------------------------------------------------ 5

	static void markerText() {
		ScreenMarkersPlugin.Marker m = new ScreenMarkersPlugin.Marker();
		check(m.border == 0x00FF00 && m.thickness == 3 && m.fillOpacity == 0 && m.visible && !m.labelled,
			"a new marker is RuneLite's: green, three thick, empty, shown, unlabelled");
		m.x = 10;
		m.y = 20;
		m.width = 30;
		m.height = 40;
		m.fill = 0x123456;
		m.fillOpacity = 90;
		m.labelled = true;
		m.visible = false;
		m.name = "Prayer, protect";
		List<ScreenMarkersPlugin.Marker> back = ScreenMarkersPlugin.parse(ScreenMarkersPlugin.format(java.util.Collections.singletonList(m)));
		ScreenMarkersPlugin.Marker r = back.size() == 1 ? back.get(0) : null;
		check(r != null && r.x == 10 && r.y == 20 && r.width == 30 && r.height == 40 && r.fill == 0x123456
			&& r.fillOpacity == 90 && r.labelled && !r.visible && "Prayer, protect".equals(r.name),
			"a marker survives the saved text, a comma in its name and all");
		List<ScreenMarkersPlugin.Marker> some = ScreenMarkersPlugin.parse("1,2,3,4;banana;5,6,0,4;7,8,9,10,red,2,-,0,v,Two");
		check(some.size() == 2 && some.get(0).name.equals("Marker 1") && some.get(1).border == 0xFF0000 && some.get(1).thickness == 2,
			"a bad or empty-sized entry is skipped, the rest kept; colours may be names");
		int[] b = ScreenMarkersPlugin.box(50, 60, 20, 10);
		check(b[0] == 20 && b[1] == 10 && b[2] == 30 && b[3] == 50, "a box can be drawn from any corner");
		int[] tiny = ScreenMarkersPlugin.box(5, 5, 5, 6);
		check(tiny[2] == 2 && tiny[3] == 2, "and is never under RuneLite's 2x2");
	}

	// ------------------------------------------------------------------ 6

	static int[] sidebarOverlays() {
		int[] px = new int[190 * 261];
		java.util.Arrays.fill(px, ItemSlotTesting.BACKGROUND);
		Pix2D.bind(190, 261, px);
		ItemSlotTesting.manager.renderOverlays(190, 261, Overlay.LAYER_SIDEBAR);
		return px;
	}

	static void drag(int com, int slot, int cycles) {
		Client c = ItemSlotTesting.client;
		c.objDragArea = 2;
		c.objGrabThreshold = true;
		c.objDragCycles = cycles;
		c.objDragInterfaceId = com;
		c.objDragSlot = slot;
	}

	static void over(int slot) {
		Client c = ItemSlotTesting.client;
		c.mouseX = 547 + ItemSlotTesting.bagX(slot) + 10;
		c.mouseY = 205 + ItemSlotTesting.bagY(slot) + 10;
	}

	static void grid() throws Exception {
		Client c = ItemSlotTesting.client;
		InventoryGridPlugin p = (InventoryGridPlugin) ItemSlotTesting.plugin("inventory-grid");
		check(p != null, "Inventory grid is built in and starts");
		ItemSlotTesting.objTable(new int[] { WHIP, LOBSTER });
		ItemSlotTesting.fill(ItemSlotTesting.BAG, new int[] { WHIP, -1, -1, -1, -1, LOBSTER }, null);
		c.tabInterfaceId[c.selectedTab] = ItemSlotTesting.INV_TAB;
		c.sidebarInterfaceId = -1;
		check(p.gridOpacity == 45 && p.highlightOpacity == 45 && "00FF00".equals(p.highlightColor) && "FFFFFF".equals(p.gridColor)
			&& p.showGrid && p.showHighlight && p.showItem, "RuneLite's settings: white grid, green highlight, both at 45, preview on");

		p.gridOpacity = 255;
		p.highlightOpacity = 255;
		drag(ItemSlotTesting.BAG, 0, 10);
		over(5);
		int[] px = sidebarOverlays();
		int green = ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0x00FF00);
		int white = ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF);
		check(green == 32 * 32 && ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(5), ItemSlotTesting.bagY(5), 32, 32, 0x00FF00) == 1024,
			"the slot under the cursor is the highlight, all 32x32 of it (" + green + ")");
		// Less the lobster's 18x18 picture, previewed over the slot the whip came from - drawn when
		// the loop reaches the hovered slot, after that one's square, as RuneLite's is.
		check(white == 27 * 32 * 32 - 18 * 18, "every other slot a grid square (" + white + " px)");
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(1), ItemSlotTesting.bagY(1), 32, 32, 0xFFFFFF) == 1024,
			"an empty slot's square is whole");
		check(at(px, 190, ItemSlotTesting.bagX(0) + 33, ItemSlotTesting.bagY(0) + 5) == ItemSlotTesting.BACKGROUND,
			"the gaps between the slots are left alone");

		c.mouseX = 547 + ItemSlotTesting.bagX(5) + 36;
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0x00FF00) == 0, "in a gap no slot is picked out");
		over(5);

		drag(ItemSlotTesting.BAG, 0, 4);
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, ItemSlotTesting.BACKGROUND) == 190 * 261,
			"held for under the client's five cycles it is a click, and nothing is drawn");
		c.pluginDragCycles = 10;
		drag(ItemSlotTesting.BAG, 0, 8);
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "Anti-drag's longer hold is the grid's too");
		c.pluginDragCycles = 5;
		c.objGrabThreshold = false;
		drag(ItemSlotTesting.BAG, 0, 10);
		c.objGrabThreshold = false;
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "nor before the cursor has gone five pixels");
		// The worn tab open and an item dragged on it: its cells are found, so only the plugin's own
		// choice of grids keeps the squares off it.
		ItemSlotTesting.fill(ItemSlotTesting.WORN, new int[] { WHIP }, null);
		c.tabInterfaceId[c.selectedTab] = ItemSlotTesting.WORN_TAB;
		drag(ItemSlotTesting.WORN, 0, 10);
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "and not for a drag on the worn tab");
		c.tabInterfaceId[c.selectedTab] = ItemSlotTesting.INV_TAB;
		c.objDragArea = 0;
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 0, "and gone once the item is put down");

		// The bag beside the bank: the same grid, a different component.
		ItemSlotTesting.grid(ItemSlot.BANK_SIDE, 4, 7, ItemSlotTesting.BAG_MX, ItemSlotTesting.BAG_MY, 28);
		ItemSlotTesting.layer(BANK_SIDE_ROOT, 190, 261, new int[] { ItemSlot.BANK_SIDE },
			new int[] { ItemSlotTesting.BAG_X }, new int[] { ItemSlotTesting.BAG_Y });
		ItemSlotTesting.fill(ItemSlot.BANK_SIDE, new int[] { WHIP }, null);
		c.sidebarInterfaceId = BANK_SIDE_ROOT;
		drag(ItemSlot.BANK_SIDE, 0, 10);
		over(5);
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, ItemSlotTesting.bagX(5), ItemSlotTesting.bagY(5), 32, 32, 0x00FF00) == 1024
			&& ItemSlotTesting.count(px, 190, 0, 0, 190, 261, 0xFFFFFF) == 27 * 1024,
			"beside the bank (bank_side, the Old School bank's too) the bag gets the grid as well");
		c.sidebarInterfaceId = -1;

		// The preview: the item where it would go, and what is there back where it came from.
		p.showGrid = false;
		p.showHighlight = false;
		drag(ItemSlotTesting.BAG, 0, 10);
		over(5);
		px = sidebarOverlays();
		int there = at(px, 190, ItemSlotTesting.bagX(5) + 15, ItemSlotTesting.bagY(5) + 15);
		int back = at(px, 190, ItemSlotTesting.bagX(0) + 15, ItemSlotTesting.bagY(0) + 15);
		check(there != ItemSlotTesting.BACKGROUND && there != ItemSlotTesting.ITEM,
			"the dragged item, see-through, in the slot it would land in (" + Integer.toHexString(there) + ")");
		check(back != ItemSlotTesting.BACKGROUND && back != ItemSlotTesting.ITEM, "and the lobster it would swap with, back in the whip's slot");
		over(6);
		px = sidebarOverlays();
		check(at(px, 190, ItemSlotTesting.bagX(0) + 15, ItemSlotTesting.bagY(0) + 15) == ItemSlotTesting.BACKGROUND
			&& at(px, 190, ItemSlotTesting.bagX(6) + 15, ItemSlotTesting.bagY(6) + 15) != ItemSlotTesting.BACKGROUND,
			"an empty slot sends nothing back");
		p.showItem = false;
		px = sidebarOverlays();
		check(ItemSlotTesting.count(px, 190, 0, 0, 190, 261, ItemSlotTesting.BACKGROUND) == 190 * 261, "everything off: nothing drawn");
		p.showItem = true;
		p.showGrid = true;
		p.showHighlight = true;
		p.gridOpacity = 45;
		p.highlightOpacity = 45;
		over(5);
		px = sidebarOverlays();
		int tint = at(px, 190, ItemSlotTesting.bagX(5) + 1, ItemSlotTesting.bagY(5) + 1);
		check(tint != 0x00FF00 && tint != ItemSlotTesting.BACKGROUND && ((tint >> 8) & 0xFF) > ((ItemSlotTesting.BACKGROUND >> 8) & 0xFF),
			"at 45 the highlight is a green tint, not green (" + Integer.toHexString(tint) + ")");
		c.objDragArea = 0;
	}

	// ------------------------------------------------------------------ 7

	static void menuTargets() throws Exception {
		Client c = ItemSlotTesting.client;
		int[] ops = { 68, 26, 684, 930, 270 };
		for (int i = 0; i < ops.length; i++) {
			Target t = c.resolveMenuTarget(ops[i], 995, 50, 51);
			check(t.is(Target.GROUND) && t.id == 995 && t.op == i + 1 && t.sceneTileX == 50 && t.sceneTileZ == 51,
				"floor item op " + (i + 1) + " (action " + ops[i] + ") is a GROUND target: obj, op and tile");
		}
		check(c.resolveMenuTarget(1564, 995, 50, 51).is(Target.GROUND) && c.resolveMenuTarget(100, 995, 50, 51).is(Target.GROUND),
			"Examine and Use on a floor item too");
		Target player = c.resolveMenuTarget(200, 42, 0, 0);
		check(player.is(Target.PLAYER) && player.index == 42, "a player row carries the player's index");

		c.menuSize = 0;
		c.menuVisible = false;
		check(c.hoveredMenuIndex() == -1, "no menu, no hovered row");
		c.menuSize = 3;
		check(c.hoveredMenuIndex() == 2, "a closed menu's hovered row is the left click's, the last");
		c.menuSize = 1;

		InteractHighlightPlugin p = (InteractHighlightPlugin) ItemSlotTesting.plugin("interact-highlight");
		Target loc = new Target(Target.LOC, 1276, 1, 30, 40);
		p.onMenuOptionClicked(new MenuOptionClicked("Chop down", 1, 0, 30, 40, loc));
		check(p.interacted == loc && !p.attacked, "clicking a tree makes it the target");
		p.onMenuOptionClicked(new MenuOptionClicked("Examine", 1, 0, 30, 40, new Target(Target.LOC, 1281, 0, 31, 40)));
		check(p.interacted == loc, "Examine on something else does not take the target");
		Target goblin = new Target(Target.NPC, 101, 2, 20, 20, 9);
		p.onMenuOptionClicked(new MenuOptionClicked("Attack", 1, 9, 0, 0, goblin));
		check(p.interacted == goblin && p.attacked, "Attack on an npc targets it, as attacked");
		p.onNpcDespawned(new NpcDespawned(101, "Goblin", true, 20, 20, 8));
		check(p.interacted == goblin, "another npc despawning lets go of nothing");
		p.onNpcDespawned(new NpcDespawned(101, "Goblin", true, 20, 20, 9));
		check(p.interacted == null, "the target despawning lets go of it");
		p.onMenuOptionClicked(new MenuOptionClicked("Talk-to", 1, 9, 0, 0, new Target(Target.NPC, 101, 1, 20, 20, 9)));
		check(p.interacted != null && !p.attacked, "Talk-to targets without attacking");
		p.onMenuOptionClicked(new MenuOptionClicked("Walk here", 1, 0, 0, 0, new Target(Target.NONE, -1, 0, -1, -1)));
		check(p.interacted == null, "Walk here lets go");
	}

	// ------------------------------------------------------------------ 8

	static void metronomeInClient() throws Exception {
		MetronomePlugin p = (MetronomePlugin) ItemSlotTesting.plugin("metronome");
		p.tickCount = 1;
		p.tickVolume = 96;
		p.tockVolume = 0;
		p.onGameTick(new GameTick(1));
		check(p.lastSound == MetronomePlugin.TICK_SOUND && p.lastVolume == 96, "every tick a tick, at its volume");
		p.lastSound = -1;
		p.onGameTick(new GameTick(2));
		check(p.lastSound == MetronomePlugin.TICK_SOUND, "and the next, the tock being off");
		p.tockVolume = 50;
		p.lastSound = -1;
		p.onGameTick(new GameTick(3));
		int a = p.lastSound;
		p.onGameTick(new GameTick(4));
		int b = p.lastSound;
		check(a != b && (a == MetronomePlugin.TOCK_SOUND || b == MetronomePlugin.TOCK_SOUND) && (a == MetronomePlugin.TICK_SOUND || b == MetronomePlugin.TICK_SOUND),
			"with a tock volume, tick and tock take turns");
		p.tockVolume = 0;
		p.tickCount = 3;
		int played = 0;
		for (int t = 5; t < 17; t++) {
			p.lastSound = -1;
			p.onGameTick(new GameTick(t));
			played += p.lastSound >= 0 ? 1 : 0;
		}
		check(played == 4, "tick count 3: one beat in every three ticks (" + played + " in 12)");
		p.tickCount = 0;
		p.lastSound = -1;
		p.onGameTick(new GameTick(20));
		check(p.lastSound == -1, "tick count 0: silence");
		p.tickCount = 1;
		p.tickVolume = 0;
		p.onGameTick(new GameTick(21));
		check(p.lastSound == -1, "tick volume 0: silence");
		p.tickVolume = 96;
	}

	// ------------------------------------------------------------------ 9

	static PluginManager.PanelSnapshot panel() {
		for (PluginManager.PanelSnapshot s : ItemSlotTesting.manager.snapshotPanels()) {
			if ("Screen markers".equals(s.title)) {
				return s;
			}
		}
		return null;
	}

	static int[] top(int w, int h, int ox, int oy) {
		int[] px = new int[w * h];
		Pix2D.bind(w, h, px);
		ItemSlotTesting.manager.renderTopLayer(w, h, ox, oy);
		return px;
	}

	static void markers() throws Exception {
		Client c = ItemSlotTesting.client;
		PluginManager m = ItemSlotTesting.manager;
		ScreenMarkersPlugin p = (ScreenMarkersPlugin) ItemSlotTesting.plugin("screen-markers");
		PluginManager.PanelSnapshot s = panel();
		check(s != null && "marker".equals(s.icon) && s.rows.size() == 1 && "Add".equals(s.rows.get(0).action),
			"a rail page of its own, with the marker icon, and Add on its first row");
		check(!m.hasTopOverlays(), "no markers: no top layer at all, so fixed mode copies nothing");
		check(!m.onMouseCapture(10, 10, 1, 10, 10, 1), "and the mouse is the game's");

		s.act(0);
		check(p.creating && "Cancel".equals(panel().rows.get(0).action), "Add: drawing, and the button is Cancel");
		check(m.onMouseCapture(100, 50, 1, 100, 50, 1), "a press on the game is the plugin's, and the client throws it away");
		m.onMouseCapture(130, 70, 0, 100, 50, 1);
		check(p.drawn != null && p.drawn[2] == 30 && p.drawn[3] == 20, "the box follows the cursor while the button is held");
		m.onMouseCapture(160, 90, 0, 100, 50, 1);
		m.onMouseCapture(160, 90, 0, 100, 50, 0);
		check(p.drawn != null && p.drawn[0] == 100 && p.drawn[1] == 50 && p.drawn[2] == 60 && p.drawn[3] == 40,
			"dragging draws the box from the press to where it was let go");
		check(m.hasTopOverlays(), "the box being drawn is drawn");
		s = panel();
		check("Save".equals(s.rows.get(0).action) && s.rows.get(0).menu != null, "drawn: the button is Save, with Cancel on its menu");
		c.redrawFrame = false;
		s.act(0);
		check(!p.creating && p.markers().size() == 1, "Save keeps it");
		check(c.redrawFrame, "and asks for the whole frame again, the side panel and chat included");
		ScreenMarkersPlugin.Marker mk = p.markers().get(0);
		check(mk.x == 100 && mk.y == 50 && mk.width == 60 && mk.height == 40 && "Marker 1".equals(mk.name),
			"as Marker 1, 60x40 at 100,50");
		check(p.markers.startsWith("100,50,60,40,00FF00,3,"), "saved in the plugin's own setting (" + p.markers + ")");
		check(!m.onMouseCapture(10, 10, 1, 10, 10, 1), "and the mouse goes back to the game");

		int[] px = top(765, 503, 0, 0);
		int green = ItemSlotTesting.count(px, 765, 0, 0, 765, 503, 0x00FF00);
		check(green == 60 * 40 - 54 * 34, "a three-pixel border inside the box's own edge, RuneLite's (" + green + " px)");
		check(at(px, 765, 100, 50) == 0x00FF00 && at(px, 765, 159, 89) == 0x00FF00 && at(px, 765, 160, 89) == 0
			&& at(px, 765, 99, 50) == 0, "exactly the box drawn, no pixel over");
		check(at(px, 765, 130, 70) == 0, "and nothing inside: RuneLite's fill starts see-through");

		mk.fill = 0x0000FF;
		mk.fillOpacity = 255;
		px = top(765, 503, 0, 0);
		check(ItemSlotTesting.count(px, 765, 0, 0, 765, 503, 0x0000FF) == 54 * 34, "a fill is inside the border, not under it");
		mk.fillOpacity = 0;

		// Over a fixed-mode area: the side panel's raster is the window from 547,205.
		mk.x = 560;
		mk.y = 220;
		px = top(190, 261, 547, 205);
		check(at(px, 190, 13, 15) == 0x00FF00 && at(px, 190, 12, 15) == 0, "over the side panel, in the window's coordinates");

		// The label: on the line above the box, in the border colour.
		mk.x = 100;
		mk.y = 50;
		mk.labelled = true;
		px = top(765, 503, 0, 0);
		int label = ItemSlotTesting.count(px, 765, 100, 30, 200, 20, 0x00FF00);
		check(label > 0, "labelled: the name drawn above the box (" + label + " px)");
		mk.labelled = false;
		px = top(765, 503, 0, 0);
		check(ItemSlotTesting.count(px, 765, 100, 30, 200, 20, 0x00FF00) == 0, "unlabelled: no name");

		// Fixed mode: drawn over the area as it goes on the screen, and the area's pixels put back.
		mk.x = 560;
		mk.y = 220;
		java.lang.reflect.Field cap = Client.class.getDeclaredField("captureFixed");
		cap.setAccessible(true);
		int[] screen = new int[765 * 503];
		cap.set(c, screen);
		PixMap area = new PixMap(261, c, 190);
		java.util.Arrays.fill(area.data, ItemSlotTesting.BACKGROUND);
		int[] before = area.data.clone();
		java.awt.image.BufferedImage window = new java.awt.image.BufferedImage(765, 503, java.awt.image.BufferedImage.TYPE_INT_RGB);
		java.awt.Graphics g = window.getGraphics();
		Pix2D.bind(512, 334, new int[512 * 334]);
		int[] bound = Pix2D.data;
		c.draw(area, 547, 205, g);
		g.dispose();
		cap.set(c, null);
		check((screen[(220) * 765 + 560] & 0xFFFFFF) == 0x00FF00, "fixed mode: the marker is on what went to the screen");
		check(java.util.Arrays.equals(area.data, before), "and the side panel's kept raster has none of it afterwards");
		check(Pix2D.data == bound && Pix2D.width2d == 512, "and whatever the client had bound is bound again");

		// AND THE FRAME GETS THERE. The plain fixed frame leaves PixMap.target null, so draw() above
		// was never reached by a real frame: the markers showed in resizable mode and nowhere else.
		java.lang.reflect.Method choose = Client.class.getDeclaredMethod("chooseFixedTarget");
		choose.setAccessible(true);
		PixMap.target = null;
		choose.invoke(c);
		check(PixMap.target == c, "fixed mode: with a marker showing, the frame's areas come through the client");
		screen = new int[765 * 503];
		cap.set(c, screen);
		g = window.getGraphics();
		area.draw(205, 547, g);
		g.dispose();
		cap.set(c, null);
		check((screen[(220) * 765 + 560] & 0xFFFFFF) == 0x00FF00, "and an area put on the screen the ordinary way has the marker on it");

		// Hidden, and the menu.
		s = panel();
		check(s.rows.size() == 2 && "Hide".equals(s.rows.get(1).action), "the marker's row: Hide");
		c.redrawFrame = false;
		s.act(1);
		check(!p.markers().get(0).visible && !m.hasTopOverlays(), "hidden: not drawn, and no top layer left");
		choose.invoke(c);
		check(PixMap.target == null, "and the fixed frame goes back to the screen untouched, as 377's did");
		check(c.redrawFrame, "and the frame is drawn again, so the box leaves the side panel's pixels too");
		s = panel();
		check("Show".equals(s.rows.get(1).action), "and the button says Show");
		s.act(1);
		ConfigListRowMenu menu = new ConfigListRowMenu(panel().rows.get(1));
		check(menu.has(ScreenMarkersPlugin.RENAME) && menu.has(ScreenMarkersPlugin.BORDER_COLOUR) && menu.has(ScreenMarkersPlugin.FILL_COLOUR)
			&& menu.has(ScreenMarkersPlugin.THICKNESS) && menu.has(ScreenMarkersPlugin.FILL_OPACITY)
			&& menu.has(ScreenMarkersPlugin.SHOW_LABEL) && menu.has(ScreenMarkersPlugin.REDRAW) && menu.has(ScreenMarkersPlugin.DELETE),
			"its menu: rename, colours, thickness, opacity, label, redraw, delete");
		panel().menu(panel().rows.get(1), menu.index(ScreenMarkersPlugin.SHOW_LABEL));
		check(p.markers().get(0).labelled && p.markers.contains(",vl,"), "Show label, and it is saved");

		// Redraw: the same marker, a new box.
		panel().menu(panel().rows.get(1), menu.index(ScreenMarkersPlugin.REDRAW));
		check(p.creating && p.redrawing == p.markers().get(0), "Redraw draws that marker again");
		m.onMouseCapture(300, 300, 1, 300, 300, 1);
		m.onMouseCapture(250, 260, 0, 300, 300, 1);
		m.onMouseCapture(250, 260, 0, 300, 300, 0);
		panel().act(0);
		mk = p.markers().get(0);
		check(p.markers().size() == 1 && mk.x == 250 && mk.y == 260 && mk.width == 50 && mk.height == 40 && mk.labelled,
			"in its new place, keeping its name and look");

		// A right-click while drawing gives it up.
		panel().act(0);
		m.onMouseCapture(10, 10, 1, 10, 10, 1);
		m.onMouseCapture(40, 40, 0, 10, 10, 1);
		m.onMouseCapture(40, 40, 0, 10, 10, 0);
		m.onMouseCapture(40, 40, 2, 40, 40, 0);
		check(!p.creating && p.markers().size() == 1 && !m.onMouseCapture(1, 1, 1, 1, 1, 1), "a right-click cancels, as RuneLite's, and keeps nothing");

		// The plugin stopped in the middle of a box: the mouse is the game's again.
		panel().act(0);
		m.setEnabled(ItemSlotTesting.entry("screen-markers"), false);
		check(!m.onMouseCapture(1, 1, 1, 1, 1, 1) && !m.hasTopOverlays(), "stopped mid-box: the mouse is the game's and nothing is drawn");
		m.setEnabled(ItemSlotTesting.entry("screen-markers"), true);
		m.onClientTick(5);
		p = (ScreenMarkersPlugin) ItemSlotTesting.plugin("screen-markers");
		check(p.markers().size() == 1 && m.hasTopOverlays(), "started again: the marker is still there");

		panel().menu(panel().rows.get(1), menu.index(ScreenMarkersPlugin.DELETE));
		check(p.markers().isEmpty() && p.markers.length() == 0 && !m.hasTopOverlays(), "Delete removes it, and the saved text");
	}

	/** A row's menu, looked up by word. */
	static final class ConfigListRowMenu {

		final String[] words;

		ConfigListRowMenu(jagex2.client.plugin.ConfigList.Row row) {
			this.words = row.menu == null ? new String[0] : row.menu;
		}

		boolean has(String word) {
			return this.index(word) >= 0;
		}

		int index(String word) {
			for (int i = 0; i < this.words.length; i++) {
				if (this.words[i].equals(word)) {
					return i;
				}
			}
			return -1;
		}
	}
}
