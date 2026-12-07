/*
 * The poses Animation Smoothing is judged by: a real player, npc, loc and interface model from the
 * packed cache, each posed through the client's OWN call site (ClientPlayer.method573/method239,
 * ClientNpc.method457/method239, ClientLocAnim.method239, Component.getModel) at a spread of frames
 * and cycles, with the switches on or off.
 *
 * WHY A CLASS OF ITS OWN. AnimationSmoothingTest loads this twice, in two class loaders: once over
 * the client as it is now and once over the client as it was before smoothing existed (the base
 * commit, built by run_animationsmoothingtest.py). With the switches off the two must hand back
 * the same numbers for every pose, which is the proof that "off" is the old client and not merely
 * close to it. So this file may only call what both clients have; the one call the old client
 * lacks (Component.getModel with a next frame) sits in Widgets, a class the old loader never opens,
 * and the switches are set by reflection.
 */
package jagex2.client.plugin.builtin;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.RandomAccessFile;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import jagex2.client.Client;
import jagex2.config.Component;
import jagex2.config.IdkType;
import jagex2.config.LocType;
import jagex2.config.NpcType;
import jagex2.config.SeqType;
import jagex2.config.SpotAnimType;
import jagex2.dash3d.AnimBase;
import jagex2.dash3d.AnimFrame;
import jagex2.dash3d.ClientLocAnim;
import jagex2.dash3d.ClientNpc;
import jagex2.dash3d.ClientPlayer;
import jagex2.dash3d.Model;
import jagex2.graphics.Pix3D;
import jagex2.io.FileStream;
import jagex2.io.Jagfile;
import jagex2.io.OnDemandProvider;

public class AnimationPoses {

	/** content/pack/seq.pack: human_ready, human_walk_f, human_unarmedpunch, chatneu1. */
	public static final int READY = 808;
	public static final int WALK = 819;
	public static final int PUNCH = 422;
	public static final int CHATHEAD = 588;

	static boolean loaded;
	static File pack;
	static FileStream models;

	/** What was picked from the cache, so the test can say what it posed. */
	public static int mergeSeq = -1;
	public static int spotAnim = -1;
	public static int npc = -1;
	public static int loc = -1;
	public static int locShape = 10;
	public static int[] look;

	/** Models on demand, read straight from the cache as they are asked for. */
	static final class Models extends OnDemandProvider {
		public void requestModel(int id) {
			try {
				byte[] data = inflate(models.read(id));
				if (data != null) {
					Model.method357(data, id, (byte) 7);
				}
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		}
	}

	public static synchronized void load(String where) throws Exception {
		if (loaded) {
			return;
		}
		pack = new File(where);
		Pix3D.unpackTextures(jagfile("textures"));
		Pix3D.initColourTable(0.8D);
		Pix3D.initPool(20);
		Jagfile config = jagfile("config");
		IdkType.unpack(config);
		SeqType.unpack(config);
		SpotAnimType.unpack(config);
		NpcType.unpack(config);
		LocType.unpack(config);
		Jagfile versions = jagfile("versionlist");
		Model.init(versions.read("model_version", null).length / 2, new Models());
		models = new FileStream(2, 600000, new RandomAccessFile(new File(pack, "main_file_cache.dat"), "r"),
			new RandomAccessFile(new File(pack, "main_file_cache.idx1"), "r"));
		AnimFrame.init(versions.read("anim_index", null).length / 2);
		FileStream anims = new FileStream(3, 600000, new RandomAccessFile(new File(pack, "main_file_cache.dat"), "r"),
			new RandomAccessFile(new File(pack, "main_file_cache.idx2"), "r"));
		int files = versions.read("anim_version", null).length / 2;
		for (int file = 0; file < files; file++) {
			byte[] data = inflate(anims.read(file));
			if (data != null) {
				AnimFrame.method262(data);
			}
		}
		pick();
		loaded = true;
	}

	static Jagfile jagfile(String name) throws Exception {
		File file = new File(new File(pack, "client"), name);
		byte[] data = new byte[(int) file.length()];
		RandomAccessFile in = new RandomAccessFile(file, "r");
		try {
			in.readFully(data);
		} finally {
			in.close();
		}
		return new Jagfile(data);
	}

	static byte[] inflate(byte[] raw) throws Exception {
		if (raw == null || raw.length == 0) {
			return null;
		}
		GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(raw));
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] chunk = new byte[8192];
		int n;
		while ((n = in.read(chunk)) > 0) {
			out.write(chunk, 0, n);
		}
		in.close();
		return out.toByteArray();
	}

	// ---------------------------------------------------------------- choosing from the cache

	/** Every frame of the seq loaded, and at least `min` of them. */
	public static boolean playable(SeqType seq, int min) {
		if (seq == null || seq.field777 == null || seq.field776 < min) {
			return false;
		}
		for (int i = 0; i < seq.field776; i++) {
			if (seq.field777[i] < 0 || AnimFrame.get(seq.field777[i]) == null) {
				return false;
			}
		}
		return true;
	}

	/** The same skeleton, compared the way Model.sameSkeleton does: by contents. */
	public static boolean sameSkeleton(int frameA, int frameB) {
		AnimBase a = AnimFrame.get(frameA).base;
		AnimBase b = AnimFrame.get(frameB).base;
		if (a == b) {
			return true;
		}
		if (!java.util.Arrays.equals(a.types, b.types) || a.labels.length != b.labels.length) {
			return false;
		}
		for (int i = 0; i < a.labels.length; i++) {
			if (!java.util.Arrays.equals(a.labels[i], b.labels[i])) {
				return false;
			}
		}
		return true;
	}

	static void pick() {
		look = new int[18];
		for (int i = 0; i < IdkType.field1699.length; i++) {
			IdkType idk = IdkType.field1699[i];
			if (idk == null || !idk.method579()) {
				continue;
			}
			// 256 + i is the old encoding, which stops at kit 255; the Old School kits past it
			// (0xc000 + kit, ClientPlayer.kitOf) would read as an obj there, and the old client this
			// is compared with cannot draw them. A woman's jaw had no kit at all before them, so hers
			// stays empty, as it did.
			if (i > 255) {
				continue;
			}
			int part = idk.field1700;
			// The first kit of each part whose models this cache really has: a pack can list a kit
			// whose model it never packed, and a body with a hole in it is not a body to pose.
			if (part >= 0 && part < 12 && look[part] == 0 && have(idk.field1701)) {
				look[part] = 256 + i;
			}
		}
		SeqType walk = SeqType.field775[WALK];
		for (int id = 0; id < SeqType.field774 && mergeSeq == -1; id++) {
			SeqType seq = SeqType.field775[id];
			if (seq.field781 != null && playable(seq, 3) && sameSkeleton(seq.field777[0], walk.field777[0])) {
				mergeSeq = id;
			}
		}
		for (int id = 0; id < SpotAnimType.field1297.length && spotAnim == -1; id++) {
			SpotAnimType spot = SpotAnimType.field1297[id];
			// Its first two frames have to pose its model differently, or there is nothing between
			// them to see: the full cache's first spot animation, the triple fire breath, holds the
			// same scale-0 frame twice before it appears.
			if (spot != null && playable(spot.field1301, 3) && twice(spot) != null && framesDiffer(spot)) {
				spotAnim = id;
			}
		}
		for (int id = 0; id < 4000 && npc == -1; id++) {
			NpcType type;
			try {
				type = NpcType.get(id);
			} catch (RuntimeException end) {
				break;
			}
			if (type.field1429 == null || type.field1428 == null || type.field1424 < 0 || type.field1448 < 0 || type.field1424 == type.field1448
				|| type.field1425 != null) {
				continue;
			}
			SeqType ready = SeqType.field775[type.field1424];
			SeqType move = SeqType.field775[type.field1448];
			if (!playable(ready, 3) || !playable(move, 3) || !sameSkeleton(ready.field777[0], move.field777[0])) {
				continue;
			}
			if (!have(type.field1429) || !have(type.field1428)) {
				continue;
			}
			if (type.method475(-1, -1, null) == null && type.method475(-1, -1, null) == null) {
				continue;
			}
			if (type.getHeadModel() == null && type.getHeadModel() == null) {
				continue;
			}
			npc = id;
		}
		for (int id = 0; id < LocType.field1662 && loc == -1; id++) {
			LocType type = LocType.method561(id);
			if (type.field1657 < 0 || type.field1659 != null || type.field1617 == null) {
				continue;
			}
			SeqType seq = SeqType.field775[type.field1657];
			if (!playable(seq, 3) || seq.field780 == -1 || !sameSkeleton(seq.field777[0], seq.field777[1])) {
				continue;
			}
			int shape = type.field1643 == null ? 10 : type.field1643[0];
			if (type.method569(shape, 0, 0, 0, 0, 0, -1) == null && type.method569(shape, 0, 0, 0, 0, 0, -1) == null) {
				continue;
			}
			loc = id;
			locShape = shape;
		}
	}

	/** Whether every one of these models is in the cache, asking for each (which loads it here). */
	static boolean have(int[] ids) {
		if (ids == null) {
			return true;
		}
		boolean all = true;
		for (int id : ids) {
			if (!Model.method360(id) && !Model.method360(id)) {
				all = false;
			}
		}
		return all;
	}

	/** Whether frames 0 and 1 of a spot animation are on one skeleton and pose its model differently. */
	static boolean framesDiffer(SpotAnimType spot) {
		int f0 = spot.field1301.field777[0];
		int f1 = spot.field1301.field777[1];
		if (!sameSkeleton(f0, f1)) {
			return false;
		}
		return !java.util.Arrays.equals(dump(spotPosed(spot, f0)), dump(spotPosed(spot, f1)));
	}

	/** A spot animation's model posed at one frame, built as ClientPlayer.method239 builds it. */
	static Model spotPosed(SpotAnimType spot, int frame) {
		Model m = new Model(false, false, true, twice(spot), AnimFrame.isNull(frame));
		m.createLabelReferences();
		m.applyTransform(frame);
		return m;
	}

	static Model twice(SpotAnimType spot) {
		Model m = spot.method439();
		return m != null ? m : spot.method439();
	}

	// ---------------------------------------------------------------- the switches

	public static void setSwitches(boolean on) throws Exception {
		String[] names = { "smoothPlayers", "smoothNpcs", "smoothLocs", "smoothWidgets" };
		for (int i = 0; i < names.length; i++) {
			java.lang.reflect.Field f;
			try {
				f = Model.class.getField(names[i]);
			} catch (NoSuchFieldException before) {
				if (on) {
					throw before;
				}
				continue;            // the client from before smoothing: off is all it has
			}
			f.setBoolean(null, on);
		}
	}

	// ---------------------------------------------------------------- the poses

	/** Every scenario, posed at the given switch setting, by name. */
	public static Map<String, int[]> poses(String where, boolean on) throws Exception {
		load(where);
		setSwitches(on);
		Map<String, int[]> out = new LinkedHashMap<String, int[]>();
		try {
			players(out);
			npcs(out);
			locs(out);
			widgets(out, on);
		} finally {
			setSwitches(false);
		}
		return out;
	}

	/** Frame indices 0, 1 and the last, each at cycle 0, 1, half its delay and its whole delay. */
	static int[][] states(SeqType seq) {
		int[] frames = { 0, 1, seq.field776 - 1 };
		java.util.List<int[]> list = new java.util.ArrayList<int[]>();
		for (int f : frames) {
			int d = seq.method214(f);
			int[] cycles = { 0, 1, d / 2, d };
			for (int c : cycles) {
				boolean dup = false;
				for (int[] s : list) {
					dup |= s[0] == f && s[1] == c;
				}
				if (!dup) {
					list.add(new int[] { f, c });
				}
			}
		}
		return list.toArray(new int[0][]);
	}

	public static ClientPlayer player() {
		ClientPlayer p = ClientPlayer.fromFace(look);
		p.field1181 = READY;
		return p;
	}

	static void players(Map<String, int[]> out) {
		SeqType walk = SeqType.field775[WALK];
		for (int[] s : states(walk)) {
			ClientPlayer p = player();
			p.field1135 = WALK;
			p.field1136 = s[0];
			p.field1137 = s[1];
			out.put("player walk f" + s[0] + " c" + s[1], dump(twice(p)));
		}
		SeqType punch = SeqType.field775[PUNCH];
		for (int[] s : states(punch)) {
			ClientPlayer p = player();
			p.field1171 = PUNCH;
			p.field1172 = s[0];
			p.field1173 = s[1];
			out.put("player punch f" + s[0] + " c" + s[1], dump(twice(p)));
		}
		SeqType merge = SeqType.field775[mergeSeq];
		for (int[] s : states(merge)) {
			ClientPlayer p = player();
			p.field1171 = mergeSeq;
			p.field1172 = s[0];
			p.field1173 = s[1];
			p.field1135 = WALK;
			p.field1136 = s[0] % walk.field776;
			p.field1137 = Math.min(s[1], walk.method214(p.field1136));
			out.put("player walkmerge f" + s[0] + " c" + s[1], dump(twice(p)));
		}
		SeqType spot = SpotAnimType.field1297[spotAnim].field1301;
		for (int[] s : states(spot)) {
			ClientPlayer p = player();
			p.field1161 = spotAnim;
			p.field1162 = s[0];
			p.field1163 = s[1];
			Model m = p.method239();
			if (m == null) {
				m = p.method239();
			}
			out.put("player spotanim f" + s[0] + " c" + s[1], dump(m));
		}
	}

	static Model twice(ClientPlayer p) {
		Model m = p.method573();
		return m != null ? m : p.method573();
	}

	public static ClientNpc npc() {
		ClientNpc n = new ClientNpc();
		n.field1370 = NpcType.get(npc);
		n.field1181 = n.field1370.field1424;
		return n;
	}

	static void npcs(Map<String, int[]> out) {
		NpcType type = NpcType.get(npc);
		int moveId = type.field1448;
		int readyId = type.field1424;
		SeqType move = SeqType.field775[moveId];
		for (int[] s : states(move)) {
			ClientNpc n = npc();
			n.field1135 = moveId;
			n.field1136 = s[0];
			n.field1137 = s[1];
			out.put("npc walk f" + s[0] + " c" + s[1], dump(twice(n)));
		}
		SeqType ready = SeqType.field775[readyId];
		for (int[] s : states(ready)) {
			ClientNpc n = npc();
			n.field1171 = readyId;
			n.field1172 = s[0];
			n.field1173 = s[1];
			n.field1135 = moveId;
			n.field1136 = s[0] % move.field776;
			n.field1137 = Math.min(s[1], move.method214(n.field1136));
			out.put("npc primary f" + s[0] + " c" + s[1], dump(twice(n)));
		}
		SeqType spot = SpotAnimType.field1297[spotAnim].field1301;
		for (int[] s : states(spot)) {
			ClientNpc n = npc();
			n.field1161 = spotAnim;
			n.field1162 = s[0];
			n.field1163 = s[1];
			Model m = n.method239();
			if (m == null) {
				m = n.method239();
			}
			out.put("npc spotanim f" + s[0] + " c" + s[1], dump(m));
		}
	}

	static Model twice(ClientNpc n) {
		Model m = n.method457((byte) 122);
		return m != null ? m : n.method457((byte) 122);
	}

	/** A loc anim of the picked loc, made to be cycle c into frame f at the current loopCycle. */
	public static ClientLocAnim locAnim(int f, int c) {
		LocType type = LocType.method561(loc);
		ClientLocAnim a = new ClientLocAnim(type.field1657, 0, 0, 0, locShape, loc, false, 0, 0);
		Client.loopCycle = 1000;
		a.field1344 = f;
		a.field1343 = Client.loopCycle - c;
		return a;
	}

	static void locs(Map<String, int[]> out) {
		SeqType seq = SeqType.field775[LocType.method561(loc).field1657];
		for (int[] s : states(seq)) {
			Model m = locAnim(s[0], s[1]).method239();
			if (m == null) {
				m = locAnim(s[0], s[1]).method239();
			}
			out.put("loc f" + s[0] + " c" + s[1], dump(m));
		}
	}

	public static Component chathead() {
		Component c = new Component();
		c.type = 6;
		c.modelType = 2;
		c.model = npc;
		return c;
	}

	static void widgets(Map<String, int[]> out, boolean on) {
		SeqType seq = SeqType.field775[CHATHEAD];
		for (int[] s : states(seq)) {
			Component c = chathead();
			Model m = on ? Widgets.pose(c, seq, s[0], s[1]) : c.getModel(seq.field777[s[0]], seq.field778[s[0]], false);
			if (m == null) {
				m = on ? Widgets.pose(c, seq, s[0], s[1]) : c.getModel(seq.field777[s[0]], seq.field778[s[0]], false);
			}
			out.put("widget f" + s[0] + " c" + s[1], dump(m));
		}
	}

	/**
	 * Client.java's interface model call (the type 6 draw), as it reads with smoothing - kept apart
	 * because the old client has no such getModel and its loader must never open this class.
	 */
	static final class Widgets {
		static Model pose(Component c, SeqType seq, int f, int cycle) {
			int next = Model.smoothWidgets ? seq.smoothNext(f, true, 0) : -1;
			if (next >= 0) {
				return c.getModel(seq.field777[f], seq.field778[f], false, seq.field777[next], seq.field778[next], cycle, seq.method214(f));
			}
			return c.getModel(seq.field777[f], seq.field778[f], false);
		}
	}

	/** A posed model as numbers: vertices, alpha, the lit colours and the bounds. */
	public static int[] dump(Model m) {
		if (m == null) {
			return new int[] { -1 };
		}
		int n = m.field1195;
		int faces = m.field1199;
		java.util.List<Integer> v = new java.util.ArrayList<Integer>();
		v.add(n);
		for (int i = 0; i < n; i++) {
			v.add(m.field1196[i]);
			v.add(m.field1197[i]);
			v.add(m.field1198[i]);
		}
		v.add(faces);
		for (int i = 0; i < faces; i++) {
			v.add(m.field1208 == null ? -1 : m.field1208[i]);
			v.add(m.field1203 == null ? -1 : m.field1203[i]);
			v.add(m.field1204 == null ? -1 : m.field1204[i]);
			v.add(m.field1205 == null ? -1 : m.field1205[i]);
		}
		v.add(m.field1709);
		v.add(m.field1218);
		v.add(m.field1219);
		v.add(m.field1221);
		int[] out = new int[v.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = v.get(i);
		}
		return out;
	}

	/** Just the vertices of a posed model, copied out of whatever shared arrays it is in. */
	public static int[] vertices(Model m) {
		int[] out = new int[m.field1195 * 3];
		for (int i = 0; i < m.field1195; i++) {
			out[i * 3] = m.field1196[i];
			out[i * 3 + 1] = m.field1197[i];
			out[i * 3 + 2] = m.field1198[i];
		}
		return out;
	}
}
