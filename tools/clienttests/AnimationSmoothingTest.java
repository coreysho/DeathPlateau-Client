/*
 * Headless test for Animation Smoothing: models posed between the frames of an animation.
 *
 * WHAT THIS GUARDS. The client had no in-between poses; Model.applyTransform(frame, next, cycle,
 * delay) and the walk-merge beside it make them, from the frames' own numbers, per transform group.
 * Everything here runs against REAL frames out of the packed cache (../Engine-TS/data/pack), because
 * the failures worth catching are about real skeletons: the origin entries the decoder inserts, the
 * groups one frame has and the next does not, the walk-merge mask, the OSRS imports on a skeleton
 * of their own.
 *
 * THE PROMISE THAT MATTERS MOST is that with the switches off nothing changes at all. That is
 * checked against the client as it was BEFORE smoothing - the runner builds the base commit's
 * sources, and AnimationPoses poses the same player, npc, loc and chat head through each client's
 * own call sites, in two class loaders, and the numbers have to match to the last vertex, alpha,
 * lit colour and bound.
 *
 * WHAT IT CANNOT SAY is that the result LOOKS smooth: that is run_animationsmoothingpreview.py's
 * picture, and a person's eye in the game.
 */
package jagex2.client.plugin.builtin;

import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import jagex2.client.Client;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.PluginApi;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.PluginManager;
import jagex2.config.SeqType;
import jagex2.config.SpotAnimType;
import jagex2.dash3d.AnimBase;
import jagex2.dash3d.AnimFrame;
import jagex2.dash3d.ClientLocAnim;
import jagex2.dash3d.ClientPlayer;
import jagex2.dash3d.Model;

public class AnimationSmoothingTest {

	static int fails;
	static int skips;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	static void skip(String what) {
		System.out.println("  skip " + what);
		skips++;
	}

	public static void main(String[] args) throws Exception {
		String engine = System.getProperty("dp.engine", "../Engine-TS");
		File pack = new File(engine, "data/pack");
		if (!new File(pack, "main_file_cache.idx2").exists()) {
			System.out.println("SKIP no packed cache at " + pack + " - build the engine or set DP_ENGINE");
			System.exit(2);
		}
		try {
			AnimationPoses.load(pack.getPath());
			System.out.println("cache: walk-merge seq " + AnimationPoses.mergeSeq + ", spot anim " + AnimationPoses.spotAnim
				+ ", npc " + AnimationPoses.npc + ", loc " + AnimationPoses.loc);
			check(AnimationPoses.mergeSeq >= 0 && AnimationPoses.spotAnim >= 0 && AnimationPoses.npc >= 0 && AnimationPoses.loc >= 0,
				"the cache has a walk-merge seq, a spot anim, an npc with a chat head and an animated loc to pose");

			nextFrames();
			posing();
			walkMerge();
			allocation();
			sequences();
			locNext();
			locCache();
			chatHeadHalves();
			gpu();
			plugin();
			source();
			callSites(pack.getPath());
		} catch (Throwable t) {
			t.printStackTrace(System.out);
			check(false, "the suite ran to the end (" + t + ")");
		}
		System.out.println();
		System.out.println(fails == 0 ? "all passed" + (skips > 0 ? " (" + skips + " skipped)" : "") : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	// ---------------------------------------------------------------- which frame comes next

	static SeqType seq(int replayoff, int... frames) {
		SeqType s = new SeqType();
		s.field776 = frames.length;
		s.field777 = frames;
		s.field778 = new int[frames.length];
		s.field779 = new int[frames.length];
		Arrays.fill(s.field779, 4);
		s.field780 = replayoff;
		return s;
	}

	static void nextFrames() {
		System.out.println("next frame");
		SeqType once = seq(-1, 10, 11, 12, 13);
		check(once.smoothNext(1, true, -1) == 2, "in the middle of a seq the next frame is the one after");
		check(once.smoothNext(3, true, -1) == -1, "a seq with no replayoff ends after its last frame: nothing to move towards");
		SeqType loop = seq(2, 10, 11, 12, 13);
		check(loop.smoothNext(3, true, -1) == 2, "a looping seq steps back by its replayoff (4 - 2 = frame 2)");
		check(loop.smoothNext(3, false, -1) == -1, "with no loops left it ends instead");
		check(loop.smoothNext(3, false, 0) == 0, "a movement seq goes round to frame 0");
		SeqType far = seq(9, 10, 11, 12, 13);
		check(far.smoothNext(3, true, 0) == 0 && far.smoothNext(3, true, -1) == -1,
			"a replayoff that lands outside the frames: back to 0 on an interface, the end anywhere else");
		check(once.smoothNext(-1, true, 0) == -1 && once.smoothNext(4, true, 0) == -1, "a frame index outside the seq has no next frame");
	}

	// ---------------------------------------------------------------- posing one frame towards the next

	static Model base;

	static int[] snap(Model m) {
		int n = m.field1195;
		int f = m.field1199;
		int[] out = new int[n * 3 + f];
		for (int i = 0; i < n; i++) {
			out[i * 3] = m.field1196[i];
			out[i * 3 + 1] = m.field1197[i];
			out[i * 3 + 2] = m.field1198[i];
		}
		for (int i = 0; i < f; i++) {
			out[n * 3 + i] = m.field1208 == null ? 0 : m.field1208[i];
		}
		return out;
	}

	/** Frame a, the old way, on the player body: what every call site did before. */
	static int[] old(int a) {
		Model m = Model.field1190;
		m.method361(false, base);
		m.applyTransform(a);
		return snap(m);
	}

	static int[] lerp(int a, int b, int n, int d) {
		Model m = Model.field1190;
		m.method361(false, base);
		m.applyTransform(a, b, n, d);
		return snap(m);
	}

	static long dist(int[] p, int[] q) {
		long s = 0;
		for (int i = 0; i < p.length; i++) {
			s += Math.abs(p[i] - q[i]);
		}
		return s;
	}

	static int freeFrameId(int after) {
		for (int id = AnimFrame.instances.length - 1; id > after; id--) {
			if (AnimFrame.instances[id] == null) {
				return id;
			}
		}
		throw new IllegalStateException("no free frame id");
	}

	static void posing() {
		System.out.println("posing between two frames");
		ClientPlayer p = AnimationPoses.player();
		AnimationPoses.twice(p);
		base = (Model) ClientPlayer.field1683.get(p.field1671);
		check(base != null && base.field1225 != null, "the player's body is built and labelled");

		SeqType walk = SeqType.field775[AnimationPoses.WALK];
		boolean zero = true;
		boolean full = true;
		boolean clamp = true;
		boolean approach = true;
		boolean between = true;
		boolean moved = false;
		for (int i = 0; i + 1 < walk.field776; i++) {
			int a = walk.field777[i];
			int b = walk.field777[i + 1];
			int d = walk.method214(i);
			int[] pa = old(a);
			int[] pb = old(b);
			zero &= Arrays.equals(lerp(a, b, 0, d), pa) && Arrays.equals(lerp(a, b, -3, d), pa);
			full &= Arrays.equals(lerp(a, b, d, d), pb);
			clamp &= Arrays.equals(lerp(a, b, d + 5, d), pb);
			long last = dist(pa, pb);
			for (int n = 1; n <= d; n++) {
				long now = dist(lerp(a, b, n, d), pb);
				approach &= now <= last;
				last = now;
			}
			if (d >= 2 && !Arrays.equals(pa, pb)) {
				int[] mid = lerp(a, b, d / 2, d);
				long ab = dist(pa, pb);
				between &= dist(mid, pa) > 0 && dist(mid, pb) > 0 && dist(mid, pa) < ab && dist(mid, pb) < ab;
				moved = true;
			}
		}
		check(zero, "t = 0 (and before it) is frame A exactly, every frame of human_walk_f");
		check(full, "t = 1 is frame B exactly");
		check(clamp, "a cycle past the frame's delay is frame B, not past it");
		check(approach, "the pose gets no further from frame B as t goes from 0 to 1");
		check(moved && between, "half way, the pose is between A and B and is neither");

		// EVERY ANIMATION ON THE PLAYER'S SKELETON, every pair of frames: t = 0 is A and t = 1 is B,
		// to the last vertex. The decoder's inserted origins, a group only one frame has, a scale
		// that one side leaves at 128 - every one of them has to come out exact at both ends.
		int seqs = 0;
		int pairs = 0;
		List<String> wrong = new ArrayList<String>();
		for (int id = 0; id < SeqType.field774; id++) {
			SeqType s = SeqType.field775[id];
			if (!AnimationPoses.playable(s, 2) || !AnimationPoses.sameSkeleton(s.field777[0], walk.field777[0])) {
				continue;
			}
			seqs++;
			for (int i = 0; i + 1 < s.field776; i++) {
				int a = s.field777[i];
				int b = s.field777[i + 1];
				if (!AnimationPoses.sameSkeleton(a, b)) {
					continue;
				}
				pairs++;
				int d = Math.max(2, s.method214(i));
				if ((!Arrays.equals(lerp(a, b, 0, d), old(a)) || !Arrays.equals(lerp(a, b, d, d), old(b))) && wrong.size() < 5) {
					wrong.add(id + ":" + i);
				}
			}
		}
		check(seqs > 50 && wrong.isEmpty(), "all " + pairs + " frame pairs of the " + seqs + " animations on the player's skeleton: t = 0 is A and t = 1 is B exactly"
			+ (wrong.isEmpty() ? "" : " - not seq:frame " + wrong));

		// ROTATION THE SHORT WAY, on the player's own skeleton: a rotate group and the origin before it.
		AnimBase skeleton = AnimFrame.get(walk.field777[0]).base;
		int group = -1;
		int origin = -1;
		for (int g = 0; g < skeleton.types.length && group == -1; g++) {
			if (skeleton.types[g] == 0) {
				origin = g;
			}
			if (skeleton.types[g] == 2 && origin >= 0 && covers(skeleton.labels[g])) {
				group = g;
			}
		}
		check(group >= 0, "the player skeleton has a rotation group that moves the body");
		if (group >= 0) {
			int id = freeFrameId(0);
			int[] ids = new int[5];
			int[] angles = { 250, 6, 0, 253, 128 };
			for (int i = 0; i < ids.length; i++) {
				ids[i] = id - i;
				AnimFrame f = new AnimFrame();
				f.delay = 4;
				f.base = skeleton;
				f.size = 2;
				f.ti = new int[] { origin, group };
				f.tx = new int[] { 0, angles[i] };
				f.ty = new int[] { 0, 0 };
				f.tz = new int[] { 0, 0 };
				AnimFrame.instances[ids[i]] = f;
			}
			int[] half = lerp(ids[0], ids[1], 1, 2);
			check(Arrays.equals(half, old(ids[2])), "250 to 6 half way is 0: forward through 0");
			check(!Arrays.equals(half, old(ids[4])), "not 128, which is the long way round");
			check(Arrays.equals(lerp(ids[0], ids[1], 1, 4), old(ids[3])), "a quarter of the way is 253");
			boolean forward = true;
			int prev = Model.smoothAngle(250, 5, 0, 8);
			check(prev == 2000, "t = 0 is method369's own angle: 250 * 8 in the sine table");
			for (int n = 1; n <= 8; n++) {
				int now = Model.smoothAngle(250, 5, n, 8);
				int step = (now - prev) & 0x7FF;
				forward &= step > 0 && step <= 11 && (now >= 2000 || now <= 40);
				prev = now;
			}
			check(forward && prev == 40, "250 to 5 in eight steps climbs through 2047 to 0 and stops at 5 * 8, never near 1024");
			check(Model.smoothAngle(5, 250, 1, 2) == ((40 - 44) & 0x7FF), "and back the other way, 5 to 250, it goes down through 0");
			check(Model.smoothAngle(10, 20, 1, 4) == 80 + 20, "between two angles it lands between table entries (100, not a multiple of 8)");
			for (int i = 0; i < ids.length; i++) {
				AnimFrame.instances[ids[i]] = null;
			}
		}

		// FALLING BACK TO A.
		int a = walk.field777[1];
		int foreign = -1;
		for (int id = 0; id < AnimFrame.instances.length && foreign == -1; id++) {
			if (AnimFrame.instances[id] != null && !AnimationPoses.sameSkeleton(a, id)) {
				foreign = id;
			}
		}
		check(foreign >= 0, "the cache has a frame on another skeleton");
		if (foreign >= 0) {
			check(Arrays.equals(lerp(a, foreign, 2, 4), old(a)), "a next frame on another skeleton: frame A unchanged");
			check(!Model.smoothable(a, foreign), "and Model.smoothable says no");
		}
		int missing = freeFrameId(0);
		check(Arrays.equals(lerp(a, missing, 2, 4), old(a)), "a next frame that has not loaded: frame A unchanged");
		check(Arrays.equals(lerp(a, -1, 2, 4), old(a)), "no next frame at all: frame A unchanged");
		check(Model.smoothable(a, walk.field777[2]) && !Model.smoothable(a, missing) && !Model.smoothable(-1, a),
			"smoothable: yes for two loaded frames on one skeleton, no otherwise");

		alpha();
	}

	/** Whether some label of the group moves a vertex of the body. */
	static boolean covers(int[] labels) {
		for (int l : labels) {
			if (l < base.field1225.length && base.field1225[l].length > 0) {
				return true;
			}
		}
		return false;
	}

	/** A spot animation that fades: its alpha moves part way too. */
	static void alpha() {
		for (int id = 0; id < SpotAnimType.field1297.length; id++) {
			SpotAnimType spot = SpotAnimType.field1297[id];
			if (spot == null || !AnimationPoses.playable(spot.field1301, 2)) {
				continue;
			}
			SeqType s = spot.field1301;
			Model model = spot.method439();
			if (model == null) {
				model = spot.method439();
			}
			if (model == null) {
				continue;
			}
			for (int i = 0; i + 1 < s.field776; i++) {
				int a = s.field777[i];
				int b = s.field777[i + 1];
				if (AnimFrame.opaque[a] && AnimFrame.opaque[b] || !AnimationPoses.sameSkeleton(a, b)) {
					continue;
				}
				int[] fa = faceAlpha(model, a, -1, 0, 4);
				int[] fb = faceAlpha(model, b, -1, 0, 4);
				if (fa == null || Arrays.equals(fa, fb)) {
					continue;
				}
				int[] mid = faceAlpha(model, a, b, 2, 4);
				boolean inside = true;
				boolean strictly = false;
				for (int f = 0; f < fa.length; f++) {
					int lo = Math.min(fa[f], fb[f]);
					int hi = Math.max(fa[f], fb[f]);
					inside &= mid[f] >= lo && mid[f] <= hi;
					strictly |= mid[f] > lo && mid[f] < hi;
				}
				check(inside && strictly, "a fading spot animation (" + id + ", frames " + i + "-" + (i + 1)
					+ "): half way, each face's alpha is between its two frames', and some strictly");
				return;
			}
		}
		skip("no spot animation in this cache fades between two frames on one skeleton");
	}

	static int[] faceAlpha(Model source, int a, int b, int n, int d) {
		Model m = new Model(false, false, true, source, false);
		m.createLabelReferences();
		if (m.field1226 == null || m.field1208 == null) {
			return null;
		}
		m.applyTransform(a, b, n, d);
		return Arrays.copyOf(m.field1208, m.field1199);
	}

	// ---------------------------------------------------------------- the walk-merge

	static int[] merge(int movA, int primA, int[] mask, int cross, int primB, int pn, int pd, int movB, int mn, int md) {
		Model m = Model.field1190;
		m.method361(false, base);
		m.method368(movA, primA, mask, cross, primB, pn, pd, movB, mn, md);
		return snap(m);
	}

	static int[] oldMerge(int movA, int primA, int[] mask, int cross) {
		Model m = Model.field1190;
		m.method361(false, base);
		m.method368(movA, primA, mask, cross);
		return snap(m);
	}

	static void walkMerge() {
		System.out.println("the walk-merge");
		SeqType prim = SeqType.field775[AnimationPoses.mergeSeq];
		SeqType walk = SeqType.field775[AnimationPoses.WALK];
		int[] mask = prim.field781;
		int pa = prim.field777[0];
		int pb = prim.field777[1];
		int ma = walk.field777[0];
		int mb = walk.field777[1];
		int pd = prim.method214(0);
		int md = walk.method214(0);
		check(Arrays.equals(merge(ma, pa, mask, 0, pb, 0, pd, mb, 0, md), oldMerge(ma, pa, mask, 0)),
			"both halves at cycle 0: method368 exactly");
		check(Arrays.equals(merge(ma, pa, mask, 0, pb, pd, pd, mb, 0, md), oldMerge(ma, pb, mask, 0)),
			"the primary half at t = 1, the movement at 0: method368 of primary B and movement A");
		check(Arrays.equals(merge(ma, pa, mask, 0, pb, 0, pd, mb, md, md), oldMerge(mb, pa, mask, 0)),
			"the movement half at t = 1, the primary at 0: method368 of primary A and movement B");
		check(Arrays.equals(merge(ma, pa, mask, 0, pb, pd, pd, mb, md, md), oldMerge(mb, pb, mask, 0)),
			"both at t = 1: method368 of both B frames");
		int[] primMid = merge(ma, pa, mask, 0, pb, Math.max(1, pd / 2), pd, mb, 0, md);
		check(!Arrays.equals(primMid, oldMerge(ma, pa, mask, 0)) && !Arrays.equals(primMid, oldMerge(ma, pb, mask, 0)),
			"the primary half moves on its own: half way, neither of its frames");
		int[] movMid = merge(ma, pa, mask, 0, pb, 0, pd, mb, Math.max(1, md / 2), md);
		check(!Arrays.equals(movMid, oldMerge(ma, pa, mask, 0)) && !Arrays.equals(movMid, oldMerge(mb, pa, mask, 0)),
			"and so does the movement half");

		// CROSSSKELETON: a primary frame on another skeleton, with a next frame on its own.
		int fa = -1;
		int fb = -1;
		for (int id = 0; id < SeqType.field774 && fa == -1; id++) {
			SeqType s = SeqType.field775[id];
			if (AnimationPoses.playable(s, 2) && !AnimationPoses.sameSkeleton(s.field777[0], ma) && AnimationPoses.sameSkeleton(s.field777[0], s.field777[1])) {
				fa = s.field777[0];
				fb = s.field777[1];
			}
		}
		check(fa >= 0, "the cache has a seq on another skeleton to merge against");
		if (fa >= 0) {
			int c = Math.max(1, md / 2);
			Model m = Model.field1190;
			m.method361(false, base);
			m.applyTransform(ma, mb, c, md);
			int[] keptMove = snap(m);
			check(Arrays.equals(merge(ma, fa, mask, 0, fb, 2, 4, mb, c, md), keptMove),
				"crossskeleton 0 keeps the movement frame - and it still moves towards its next one");
			m.method361(false, base);
			m.applyTransform(fa, fb, 2, 4);
			int[] keptPrim = snap(m);
			check(Arrays.equals(merge(ma, fa, mask, 1, fb, 2, 4, mb, c, md), keptPrim),
				"crossskeleton 1 keeps the primary frame, moving towards its next one");
			check(Arrays.equals(merge(ma, fa, mask, 0, fb, 0, 4, mb, 0, md), oldMerge(ma, fa, mask, 0))
				&& Arrays.equals(merge(ma, fa, mask, 1, fb, 0, 4, mb, 0, md), oldMerge(ma, fa, mask, 1)),
				"and at cycle 0 both are method368's choice exactly");
		}
		check(Arrays.equals(merge(-1, pa, mask, 0, pb, 2, pd, -1, 0, 0), lerp(pa, pb, 2, pd))
			&& Arrays.equals(merge(ma, pa, null, 0, pb, 2, pd, mb, 2, md), lerp(pa, pb, 2, pd)),
			"no movement frame, or no mask: the primary alone, still moving");
	}

	// ---------------------------------------------------------------- allocation

	static void allocation() {
		System.out.println("cost");
		java.lang.management.ThreadMXBean bean = java.lang.management.ManagementFactory.getThreadMXBean();
		if (!(bean instanceof com.sun.management.ThreadMXBean)) {
			skip("this JVM cannot count allocation per thread");
			return;
		}
		com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) bean;
		long id = Thread.currentThread().getId();
		long probe = mx.getThreadAllocatedBytes(id);
		byte[][] known = new byte[64][];
		for (int i = 0; i < known.length; i++) {
			known[i] = new byte[16384];
		}
		if (mx.getThreadAllocatedBytes(id) - probe < 64 * 16384 || known[63].length == 0) {
			skip("this JVM's allocation counter did not see a megabyte allocated, so it cannot vouch for zero");
			return;
		}
		SeqType walk = SeqType.field775[AnimationPoses.WALK];
		SeqType prim = SeqType.field775[AnimationPoses.mergeSeq];
		int a = walk.field777[1];
		int b = walk.field777[2];
		Model m = Model.field1190;
		for (int i = 0; i < 2000; i++) {
			m.method361(false, base);
			m.applyTransform(a, b, 1 + i % 3, 4);
			m.method361(false, base);
			m.method368(a, prim.field777[0], prim.field781, 0, prim.field777[1], 1 + i % 3, 4, b, 2, 4);
		}
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 2000; i++) {
			m.method361(false, base);
			m.applyTransform(a, b, 1 + i % 3, 4);
			m.method361(false, base);
			m.method368(a, prim.field777[0], prim.field781, 0, prim.field777[1], 1 + i % 3, 4, b, 2, 4);
		}
		long used = mx.getThreadAllocatedBytes(id) - before;
		check(used < 4096, "4,000 in-between poses of the player allocate nothing (" + used + " bytes)");

		// The whole call site, on against off: method573 allocates what it always did, and no more.
		ClientPlayer p = AnimationPoses.player();
		p.field1135 = AnimationPoses.WALK;
		p.field1136 = 1;
		p.field1137 = 2;
		AnimationPoses.twice(p);
		long off = allocated(mx, id, p, false);
		long on = allocated(mx, id, p, true);
		check(on <= off + 4096, "a player posed in between through method573 allocates no more than posed the old way (" + on + " against " + off + " bytes for 2,000)");
	}

	static long allocated(com.sun.management.ThreadMXBean mx, long id, ClientPlayer p, boolean smooth) {
		Model.smoothPlayers = smooth;
		for (int i = 0; i < 500; i++) {
			p.method573();
		}
		long before = mx.getThreadAllocatedBytes(id);
		for (int i = 0; i < 2000; i++) {
			p.method573();
		}
		long used = mx.getThreadAllocatedBytes(id) - before;
		Model.smoothPlayers = false;
		return used;
	}

	// ---------------------------------------------------------------- the next frame is the one the client shows

	static void sequences() throws Exception {
		System.out.println("the next frame is the one the client shows next");
		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so a Client cannot be constructed for updateSequences");
			return;
		}
		Client client = new Client();
		Client.loopCycle = 100;
		int looping = -1;
		for (int id = 0; id < SeqType.field774 && looping == -1; id++) {
			SeqType s = SeqType.field775[id];
			if (AnimationPoses.playable(s, 3) && s.field780 > 0 && s.field780 <= s.field776 && s.field786 >= 2 && s.field786 <= 4) {
				looping = id;
			}
		}
		check(looping >= 0, "the cache has a seq that replays a few times");
		int[] primaries = { AnimationPoses.PUNCH, looping };
		for (int seq : primaries) {
			if (seq < 0) {
				continue;
			}
			ClientPlayer p = AnimationPoses.player();
			p.field1171 = seq;
			int[] r = run(client, p, 0);
			check(r[1] == 0 && r[0] > 0 && r[2] == 1, "primary seq " + seq + ": each of " + r[0] + " frame changes went to the predicted frame, and the end was predicted as nothing ("
				+ r[1] + " wrong)");
		}
		ClientPlayer walker = AnimationPoses.player();
		walker.field1135 = AnimationPoses.WALK;
		int[] r = run(client, walker, 1);
		check(r[1] == 0 && r[0] >= SeqType.field775[AnimationPoses.WALK].field776 * 2,
			"the movement seq: " + r[0] + " frame changes, round past its end twice, all predicted (" + r[1] + " wrong)");
		ClientPlayer spotted = AnimationPoses.player();
		spotted.field1161 = AnimationPoses.spotAnim;
		spotted.field1164 = Client.loopCycle;
		r = run(client, spotted, 2);
		check(r[1] == 0 && r[2] == 1, "a spot animation: " + r[0] + " frame changes predicted, and its end as nothing (" + r[1] + " wrong)");

		// A loc's own loop (ClientLocAnim.method239), one cycle at a time, smoothing off.
		ClientLocAnim loc = AnimationPoses.locAnim(0, 0);
		SeqType ls = loc.field1338;
		int changes = 0;
		int wrong = 0;
		for (int i = 0; i < 400 && loc.field1338 != null; i++) {
			int index = loc.field1344;
			int next = ls.smoothNext(index, true, -1);
			int predicted = next < 0 ? -1 : ls.field777[next];
			Client.loopCycle++;
			loc.method239();
			if (loc.field1338 == null) {
				wrong += predicted == -1 ? 0 : 1;
			} else if (loc.field1344 != index) {
				changes++;
				wrong += ls.field777[loc.field1344] == predicted ? 0 : 1;
			}
		}
		check(changes > ls.field776 && wrong == 0, "an animated loc: " + changes + " frame changes through replayoff, all predicted (" + wrong + " wrong)");
	}

	/** The loc call site moves its last frame towards the frame its replayoff goes back to. */
	static void locNext() {
		System.out.println("a loc's last frame");
		jagex2.config.LocType type = jagex2.config.LocType.method561(AnimationPoses.loc);
		SeqType s = SeqType.field775[type.field1657];
		int last = s.field776 - 1;
		int back = s.field777[s.field776 - s.field780];
		int d = s.method214(last);
		int c = Math.max(1, d / 2);
		int[] still = AnimationPoses.dump(AnimationPoses.locAnim(last, c).method239());
		Model.smoothLocs = true;
		int[] drawn = AnimationPoses.dump(AnimationPoses.locAnim(last, c).method239());
		int[] towards = AnimationPoses.dump(type.method569(AnimationPoses.locShape, 0, 0, 0, 0, 0, s.field777[last], back, c, d));
		Model.smoothLocs = false;
		check(Arrays.equals(drawn, towards) && !Arrays.equals(drawn, still),
			"half way through its last frame, a looping loc moves towards frame " + (s.field776 - s.field780) + ", where its replayoff takes it");
	}

	/**
	 * The GPU plugin draws the same models: GpuScene.model asks each moving thing for method239 and
	 * copies its vertices out. With smoothing on, what it builds must be the in-between pose - the
	 * solid triangles' corners, in order, are the posed model's.
	 */
	static void gpu() throws Exception {
		System.out.println("the GPU plugin");
		Class<?> scene;
		try {
			scene = Class.forName("jagex2.client.plugin.builtin.GpuScene");
		} catch (ClassNotFoundException none) {
			skip("GpuScene is not on the class path (no build/libs jar for LWJGL; run ./gradlew build)");
			return;
		}
		Class<?> targetClass = Class.forName("jagex2.client.plugin.builtin.GpuScene$Target");
		java.lang.reflect.Constructor<?> make = targetClass.getDeclaredConstructor();
		make.setAccessible(true);
		Method model = scene.getDeclaredMethod("model", targetClass, int.class, jagex2.dash3d.ModelSource.class, int.class, int.class, int.class, int.class);
		model.setAccessible(true);

		SeqType s = SeqType.field775[jagex2.config.LocType.method561(AnimationPoses.loc).field1657];
		int c = Math.max(1, s.method214(1) / 2);
		Model.smoothLocs = true;
		ClientLocAnim loc = AnimationPoses.locAnim(1, c);
		Object t = make.newInstance();
		model.invoke(null, t, 1, loc, 0, 0, 0, 0);
		Model drawn = loc.method239();          // the same cycle: the pose the GPU was handed
		Model.smoothLocs = false;
		int[] still = AnimationPoses.dump(AnimationPoses.locAnim(1, c).method239());
		check(!Arrays.equals(AnimationPoses.dump(drawn), still) && Arrays.equals(meshCorners(t), solidCorners(drawn)),
			"a loc half way through a frame: the GPU builds the in-between pose, triangle for triangle");

		Model.smoothPlayers = true;
		ClientPlayer p = AnimationPoses.player();
		p.field1171 = AnimationPoses.PUNCH;
		p.field1172 = 2;
		p.field1173 = 4;
		AnimationPoses.twice(p);
		t = make.newInstance();
		model.invoke(null, t, 1, p, 0, 0, 0, 0);
		int[] gpuPlayer = meshCorners(t);
		int[] posed = solidCorners(p.method239());
		Model.smoothPlayers = false;
		int[] held = solidCorners(p.method239());
		check(Arrays.equals(gpuPlayer, posed) && !Arrays.equals(gpuPlayer, held),
			"a player half way through a punch frame: the GPU builds the in-between pose, not the held frame");
	}

	static int[] meshCorners(Object target) throws Exception {
		Object mesh = field(target, "solid");
		float[] v = (float[]) field(mesh, "v");
		int n = (Integer) field(mesh, "n");
		java.lang.reflect.Field floats = Class.forName("jagex2.client.plugin.builtin.GpuScene").getDeclaredField("FLOATS");
		floats.setAccessible(true);
		int stride = floats.getInt(null);
		int[] out = new int[n / stride * 3];
		for (int i = 0, k = 0; i + stride <= n; i += stride) {
			out[k++] = Math.round(v[i]);
			out[k++] = Math.round(v[i + 1]);
			out[k++] = Math.round(v[i + 2]);
		}
		return out;
	}

	/** The corners of a model's opaque, drawn faces, in face order - what GpuScene puts in its solid mesh. */
	static int[] solidCorners(Model m) {
		List<Integer> out = new ArrayList<Integer>();
		for (int f = 0; f < m.field1199; f++) {
			int info = m.field1206 == null ? 0 : m.field1206[f];
			float opacity = m.field1208 == null ? 1f : (256 - (m.field1208[f] & 0xFF)) / 256f;
			if (info == -1 || opacity < 1f) {
				continue;
			}
			for (int v : new int[] { m.field1200[f], m.field1201[f], m.field1202[f] }) {
				out.add(m.field1196[v]);
				out.add(m.field1197[v]);
				out.add(m.field1198[v]);
			}
		}
		int[] a = new int[out.size()];
		for (int i = 0; i < a.length; i++) {
			a[i] = out.get(i);
		}
		return a;
	}

	static Object field(Object o, String name) throws Exception {
		java.lang.reflect.Field f = o.getClass().getDeclaredField(name);
		f.setAccessible(true);
		return f.get(o);
	}

	/**
	 * LocType keeps posed loc models by FRAME in field1616 (40 of them, for every loc in view). A
	 * half-way pose must neither go in - the next caller asking for that frame would be handed it -
	 * nor come out, which would hand a half-way caller frame A. Each is only visible when the cache
	 * is empty at the right moment, so it is emptied here first.
	 */
	static void locCache() {
		System.out.println("the loc model cache");
		jagex2.config.LocType type = jagex2.config.LocType.method561(AnimationPoses.loc);
		SeqType s = SeqType.field775[type.field1657];
		int c = Math.max(1, s.method214(1) / 2);
		jagex2.config.LocType.field1616.clear();
		int[] a = AnimationPoses.dump(AnimationPoses.locAnim(1, 0).method239());
		jagex2.config.LocType.field1616.clear();
		Model.smoothLocs = true;
		int[] mid = AnimationPoses.dump(AnimationPoses.locAnim(1, c).method239());
		Model.smoothLocs = false;
		int[] after = AnimationPoses.dump(AnimationPoses.locAnim(1, 0).method239());
		check(!Arrays.equals(mid, a) && Arrays.equals(after, a),
			"a half-way loc built first into an empty cache is not kept: the next plain build of its frame is frame A");
		int[] cached = AnimationPoses.dump(AnimationPoses.locAnim(1, 0).method239());
		Model.smoothLocs = true;
		int[] midAgain = AnimationPoses.dump(AnimationPoses.locAnim(1, c).method239());
		Model.smoothLocs = false;
		check(Arrays.equals(cached, a) && Arrays.equals(midAgain, mid),
			"and with frame A in the cache, a half-way build is still half way, not the cached frame");
	}

	/**
	 * A chat head poses two frames at once, the seq's frames and its iframes (Component.getModel),
	 * and each moves towards its own next one. chatneu1's frames come in pairs, so a frame where the
	 * first list changes is chosen, and each list is tried alone.
	 */
	static void chatHeadHalves() {
		System.out.println("a chat head's two frame lists");
		SeqType s = SeqType.field775[AnimationPoses.CHATHEAD];
		int f = -1;
		for (int i = 0; i + 1 < s.field776 && f == -1; i++) {
			if (s.field777[i] != s.field777[i + 1] && s.field778[i] != -1 && s.field778[i + 1] != -1 && s.field778[i] != s.field778[i + 1]) {
				f = i;
			}
		}
		check(f >= 0, "chatneu1 has a frame where both lists change");
		if (f < 0) {
			return;
		}
		int d = s.method214(f);
		int c = Math.max(1, d / 2);
		int[] primary = AnimationPoses.dump(AnimationPoses.chathead().getModel(s.field777[f], -1, false, s.field777[f + 1], -1, c, d));
		int[] primaryHeld = AnimationPoses.dump(AnimationPoses.chathead().getModel(s.field777[f], -1, false));
		int[] second = AnimationPoses.dump(AnimationPoses.chathead().getModel(-1, s.field778[f], false, -1, s.field778[f + 1], c, d));
		int[] secondHeld = AnimationPoses.dump(AnimationPoses.chathead().getModel(-1, s.field778[f], false));
		check(!Arrays.equals(primary, primaryHeld), "the seq's frame moves towards its next one on its own");
		check(!Arrays.equals(second, secondHeld), "and so does the iframe");
	}

	/** Steps updateSequences; returns {frame changes, mispredicted, whether the end was seen and predicted}. */
	static int[] run(Client client, ClientPlayer p, int which) {
		int changes = 0;
		int wrong = 0;
		int ended = 0;
		for (int i = 0; i < 3000; i++) {
			int seqId = which == 0 ? p.field1171 : which == 1 ? p.field1135 : p.field1161;
			if (seqId < 0) {
				break;
			}
			SeqType seq = which == 2 ? SpotAnimType.field1297[seqId].field1301 : SeqType.field775[seqId];
			int index;
			if (which == 2) {
				p.smoothSpotAnim(seq);
				index = p.field1162;
			} else {
				p.smoothPrimary();
				index = which == 0 ? p.field1172 : p.field1136;
			}
			int predicted = p.smoothNext;
			Client.loopCycle++;
			client.updateSequences(p);
			int after = which == 0 ? p.field1171 : which == 1 ? p.field1135 : p.field1161;
			if (after == -1) {
				ended = predicted == -1 ? 1 : 0;
				wrong += predicted == -1 ? 0 : 1;
				break;
			}
			int now = which == 0 ? p.field1172 : which == 1 ? p.field1136 : p.field1162;
			if (now != index) {
				changes++;
				wrong += seq.field777[now] == predicted ? 0 : 1;
			}
			if (which == 1 && changes >= 3 * seq.field776) {
				break;
			}
		}
		return new int[] { changes, wrong, ended };
	}

	// ---------------------------------------------------------------- the plugin

	static void plugin() throws Exception {
		System.out.println("the plugin");
		PluginDescriptor d = AnimationSmoothingPlugin.class.getAnnotation(PluginDescriptor.class);
		check(d.name().equals("Animation Smoothing") && d.description().equals("Show smoother player, NPC, and object animations"),
			"RuneLite's name and description");
		check(!d.enabledByDefault(), "off by default, as RuneLite's is");
		check(d.apiLevel() == 19 && PluginApi.supports(d.apiLevel()) && PluginApi.LEVEL >= 19, "API level 19, which this client provides");
		String[][] items = {
			{ "smoothPlayerAnimations", "Smooth Player Animations", "Configures whether the player animations are smooth or not" },
			{ "smoothNpcAnimations", "Smooth NPC Animations", "Configures whether the npc animations are smooth or not" },
			{ "smoothObjectAnimations", "Smooth Object Animations", "Configures whether the object animations are smooth or not" },
			{ "smoothWidgetAnimations", "Smooth Interface Animations", "Configures whether the interface animations, such as chat heads, are smooth or not" },
		};
		AnimationSmoothingPlugin fresh = new AnimationSmoothingPlugin();
		boolean words = true;
		for (String[] item : items) {
			java.lang.reflect.Field f = AnimationSmoothingPlugin.class.getField(item[0]);
			ConfigItem c = f.getAnnotation(ConfigItem.class);
			words &= c != null && c.keyName().equals(item[0]) && c.name().equals(item[1]) && c.description().equals(item[2]) && f.getBoolean(fresh);
		}
		check(words, "four switches, RuneLite's three with its wording and an interface one worded the same, all on");

		if (java.awt.GraphicsEnvironment.isHeadless()) {
			skip("no display, so the plugin cannot be run in a Client");
			return;
		}
		Client client = new Client();
		PluginManager manager = new PluginManager(client, null, null, null);
		client.plugins = manager;
		manager.reload();
		PluginManager.Entry entry = null;
		boolean startedOn = false;
		for (PluginManager.Entry e : manager.getPlugins()) {
			if (e.key.equals("animation-smoothing")) {
				entry = e;
				startedOn = e.isEnabled();
			}
		}
		check(entry != null, "the plugin is built in");
		if (entry == null) {
			return;
		}
		check(!startedOn && !anyOn(), "and starts switched off, with every switch in the client off");
		manager.setEnabled(entry, true);
		AnimationSmoothingPlugin p = (AnimationSmoothingPlugin) plugin(entry);
		check(Model.smoothPlayers && Model.smoothNpcs && Model.smoothLocs && Model.smoothWidgets, "switched on, it turns all four on");
		p.smoothNpcAnimations = false;
		p.smoothWidgetAnimations = false;
		manager.onClientTick(1);
		check(Model.smoothPlayers && !Model.smoothNpcs && Model.smoothLocs && !Model.smoothWidgets, "a switch turned off on its page is off by the next tick, and only that one");
		p.smoothNpcAnimations = true;
		p.smoothPlayerAnimations = false;
		p.smoothObjectAnimations = false;
		manager.onClientTick(2);
		check(!Model.smoothPlayers && Model.smoothNpcs && !Model.smoothLocs && !Model.smoothWidgets, "and back on again by the next");
		p.smoothPlayerAnimations = true;
		p.smoothObjectAnimations = true;
		p.smoothWidgetAnimations = true;
		manager.onClientTick(3);
		manager.setEnabled(entry, false);
		check(!anyOn(), "switched off, it turns every switch off again");
		manager.setEnabled(entry, false);
	}

	static boolean anyOn() {
		return Model.smoothPlayers || Model.smoothNpcs || Model.smoothLocs || Model.smoothWidgets;
	}

	static Object plugin(PluginManager.Entry entry) throws Exception {
		java.lang.reflect.Field field = PluginManager.Entry.class.getDeclaredField("plugin");
		field.setAccessible(true);
		return field.get(entry);
	}

	// ---------------------------------------------------------------- what can only be read

	static void source() throws Exception {
		System.out.println("Client.java");
		String root = System.getProperty("dp.root", ".");
		String client = new String(Files.readAllBytes(new File(root, "src/main/java/jagex2/client/Client.java").toPath()), "UTF-8");
		check(client.contains("int smoothNext = Model.smoothWidgets ? var53.smoothNext(var14.field717, true, 0) : -1;"),
			"the interface model draw asks for a next frame only when the interface switch is on");
		check(client.contains("var53.field777[smoothNext], var53.field778[smoothNext], var14.field709, var53.method214(var14.field717)"),
			"and poses both of its transforms towards it, field709 cycles into the frame's delay");
		check(client.contains("if (Model.smoothWidgets && arg0 > 0) {\n\t\t\t\t\t\tvar4 = true;")
			|| client.contains("if (Model.smoothWidgets && arg0 > 0) {\r\n\t\t\t\t\t\tvar4 = true;"),
			"an animated interface is drawn again every cycle while it is on");
		boolean noPlugins = true;
		for (String line : client.split("\n")) {
			if (line.toLowerCase().contains("smooth")) {
				noPlugins &= !line.contains("plugins") && !line.contains("PluginManager");
			}
		}
		check(noPlugins, "Client.java reads the switches on Model and calls nothing in the plugin system for them (no browser stub needed)");
	}

	// ---------------------------------------------------------------- the call sites, against the old client

	@SuppressWarnings("unchecked")
	static Map<String, int[]> poses(ClassLoader loader, String pack, boolean on) throws Exception {
		Class<?> c = Class.forName("jagex2.client.plugin.builtin.AnimationPoses", true, loader);
		Method m = c.getMethod("poses", String.class, boolean.class);
		return (Map<String, int[]>) m.invoke(null, pack, on);
	}

	static ClassLoader loader(String... dirs) throws Exception {
		URL[] urls = new URL[dirs.length];
		for (int i = 0; i < dirs.length; i++) {
			urls[i] = new File(dirs[i]).toURI().toURL();
		}
		return new URLClassLoader(urls, ClassLoader.getSystemClassLoader().getParent());
	}

	static final String[] KINDS = { "player", "npc", "loc", "widget" };

	static void callSites(String pack) throws Exception {
		System.out.println("the call sites");
		String classes = System.getProperty("dp.classes");
		ClassLoader now = loader(classes);
		Map<String, int[]> off = poses(now, pack, false);
		Map<String, int[]> on = poses(now, pack, true);
		Map<String, int[]> offAgain = poses(now, pack, false);
		check(off.size() > 40 && off.keySet().equals(on.keySet()), off.size() + " poses of a player, an npc, a loc and a chat head, each through its own call site");

		// Each call site on its own: the player's walk, punch, walk-merge and spot animation, the npc's
		// movement, primary and spot animation, the loc and the chat head.
		java.util.Set<String> scenes = new java.util.LinkedHashSet<String>();
		for (String key : off.keySet()) {
			scenes.add(key.substring(0, key.lastIndexOf(" f")));
		}
		for (String kind : scenes) {
			int same = 0;
			int moved = 0;
			int mid = 0;
			int zeroWrong = 0;
			int built = 0;
			for (String key : off.keySet()) {
				if (!key.startsWith(kind + " ")) {
					continue;
				}
				built += off.get(key)[0] > 0 ? 1 : 0;
				boolean equal = Arrays.equals(off.get(key), on.get(key));
				if (key.endsWith(" c0")) {
					zeroWrong += equal ? 0 : 1;
				} else {
					mid++;
					moved += equal ? 0 : 1;
				}
				same += Arrays.equals(off.get(key), offAgain.get(key)) ? 1 : 0;
			}
			int total = mid + (int) off.keySet().stream().filter(k -> k.startsWith(kind + " ") && k.endsWith(" c0")).count();
			check(built == total && total > 0, kind + ": every pose was built (" + built + " of " + total + ")");
			check(zeroWrong == 0, kind + ": switched on, a model at cycle 0 of its frame is that frame exactly");
			check(moved > 0, kind + ": switched on, a model part way through a frame is posed in between (" + moved + " of " + mid + " poses moved)");
			check(same == total, kind + ": switched off again, every pose is what it was before - nothing in between was kept in a cache");
		}

		String baseline = System.getProperty("dp.baseline", "");
		String scen = System.getProperty("dp.scen", "");
		if (baseline.isEmpty() || !new File(baseline).isDirectory()) {
			skip("no build of the client before smoothing to compare with (" + System.getProperty("dp.baselineWhy", "not given") + ")");
			return;
		}
		Map<String, int[]> before = poses(loader(scen, baseline), pack, false);
		check(before.keySet().equals(off.keySet()), "the client before smoothing posed the same " + before.size() + " scenarios");
		for (String kind : KINDS) {
			List<String> differ = new ArrayList<String>();
			int n = 0;
			for (String key : off.keySet()) {
				if (key.startsWith(kind + " ")) {
					n++;
					if (!Arrays.equals(off.get(key), before.get(key))) {
						differ.add(key);
					}
				}
			}
			check(differ.isEmpty(), kind + "s: switched off, all " + n + " poses are bit for bit the client's before smoothing"
				+ (differ.isEmpty() ? "" : " - not " + differ));
		}
	}
}
