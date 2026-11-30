package jagex2.config;

import deob.ObfuscatedName;
import jagex2.dash3d.AnimFrame;
import jagex2.io.Jagfile;
import jagex2.io.Packet;

public class SeqType {

	@ObfuscatedName("FHWCLIAS.i")
	public int field780 = -1;

	@ObfuscatedName("FHWCLIAS.k")
	public boolean field782 = false;

	@ObfuscatedName("FHWCLIAS.l")
	public int field783 = 5;

	@ObfuscatedName("FHWCLIAS.m")
	public int field784 = -1;

	@ObfuscatedName("FHWCLIAS.n")
	public int field785 = -1;

	@ObfuscatedName("FHWCLIAS.o")
	public int field786 = 99;

	@ObfuscatedName("FHWCLIAS.p")
	public int field787 = -1;

	@ObfuscatedName("FHWCLIAS.q")
	public int field788 = -1;

	@ObfuscatedName("FHWCLIAS.r")
	public int field789 = 2;

	// WHICH ANIMATION SURVIVES WHEN THE TWO STAND ON DIFFERENT SKELETONS - seq config opcode 13,
	// which 377 never had because there was one player skeleton then and nothing for it to disagree
	// with. Model.method368 only walk-merges two frames built on the same skeleton; an animation
	// imported from Old School is not, so one of the two has to be dropped. 0 keeps the movement
	// frame, which is right for a gesture - eating while walking must not leave the player sliding
	// along the ground. 1 keeps this animation, which is right for a special attack: a swing that
	// vanishes the moment you step is worse than legs that pause for the one tick it takes.
	public int crossskeleton = 0;

	@ObfuscatedName("FHWCLIAS.c")
	public static int field774;

	@ObfuscatedName("FHWCLIAS.e")
	public int field776;

	@ObfuscatedName("FHWCLIAS.s")
	public int field790;

	@ObfuscatedName("FHWCLIAS.f")
	public int[] field777;

	@ObfuscatedName("FHWCLIAS.g")
	public int[] field778;

	@ObfuscatedName("FHWCLIAS.h")
	public int[] field779;

	@ObfuscatedName("FHWCLIAS.j")
	public int[] field781;

	@ObfuscatedName("FHWCLIAS.d")
	public static SeqType[] field775;

	@ObfuscatedName("FHWCLIAS.a(LATJMVOZR;I)V")
	public static void unpack(Jagfile arg0) {
		Packet var2 = new Packet(arg0.read("seq.dat", null));
		field774 = var2.g2();
		if (field775 == null) {
			field775 = new SeqType[field774];
		}
		for (int var3 = 0; var3 < field774; var3++) {
			if (field775[var3] == null) {
				field775[var3] = new SeqType();
			}
			field775[var3].method215(var2);
		}
	}

	@ObfuscatedName("FHWCLIAS.a(II)I")
	public int method214(int arg1) {
		int var3 = this.field779[arg1];
		if (var3 == 0) {
			AnimFrame var4 = AnimFrame.get(this.field777[arg1]);
			if (var4 != null) {
				var3 = this.field779[arg1] = var4.delay;
			}
		}
		if (var3 == 0) {
			var3 = 1;
		}
		return var3;
	}

	/**
	 * Animation Smoothing: the frame INDEX shown after index frame, or -1 when nothing follows it.
	 *
	 * Past the last frame the client does one of three things, depending on who is playing the
	 * seq, and the caller says which: replays steps back by the seq's replayoff (field780) - an
	 * entity's primary animation while it has loops left, a loc, an interface model - and a
	 * replayoff that lands outside the frames means it stops; otherwise is where it goes when it
	 * does not replay or that landing is outside: 0 for a movement seq and an interface model,
	 * which always start again, -1 for anything that ends. See Client.updateSequences,
	 * ClientLocAnim.method239 and Client.updateInterfaceAnimation for the three loops this mirrors.
	 */
	public int smoothNext(int frame, boolean replays, int otherwise) {
		if (this.field777 == null || frame < 0 || frame >= this.field776) {
			return -1;
		}
		int next = frame + 1;
		if (next >= this.field776) {
			next = replays ? next - this.field780 : otherwise;
			if (next < 0 || next >= this.field776) {
				next = otherwise;
			}
		}
		return next < 0 || next >= this.field776 ? -1 : next;
	}

	@ObfuscatedName("FHWCLIAS.a(BLMFMVIYHT;)V")
	public void method215(Packet arg1) {
		while (true) {
			int var4 = arg1.g1();
			if (var4 == 0) {
				if (this.field776 == 0) {
					this.field776 = 1;
					this.field777 = new int[1];
					this.field777[0] = -1;
					this.field778 = new int[1];
					this.field778[0] = -1;
					this.field779 = new int[1];
					this.field779[0] = -1;
				}
				if (this.field787 == -1) {
					if (this.field781 == null) {
						this.field787 = 0;
					} else {
						this.field787 = 2;
					}
				}
				if (this.field788 == -1) {
					if (this.field781 != null) {
						this.field788 = 2;
						return;
					}
					this.field788 = 0;
					return;
				}
				return;
			}
			if (var4 == 1) {
				this.field776 = arg1.g1();
				this.field777 = new int[this.field776];
				this.field778 = new int[this.field776];
				this.field779 = new int[this.field776];
				for (int var5 = 0; var5 < this.field776; var5++) {
					this.field777[var5] = arg1.g2();
					this.field778[var5] = arg1.g2();
					if (this.field778[var5] == 65535) {
						this.field778[var5] = -1;
					}
					this.field779[var5] = arg1.g2();
				}
			} else if (var4 == 2) {
				this.field780 = arg1.g2();
			} else if (var4 == 3) {
				int var6 = arg1.g1();
				this.field781 = new int[var6 + 1];
				for (int var7 = 0; var7 < var6; var7++) {
					this.field781[var7] = arg1.g1();
				}
				this.field781[var6] = 9999999;
			} else if (var4 == 4) {
				this.field782 = true;
			} else if (var4 == 5) {
				this.field783 = arg1.g1();
			} else if (var4 == 6) {
				this.field784 = arg1.g2();
			} else if (var4 == 7) {
				this.field785 = arg1.g2();
			} else if (var4 == 8) {
				this.field786 = arg1.g1();
			} else if (var4 == 9) {
				this.field787 = arg1.g1();
			} else if (var4 == 10) {
				this.field788 = arg1.g1();
			} else if (var4 == 11) {
				this.field789 = arg1.g1();
			} else if (var4 == 12) {
				this.field790 = arg1.g4();
			} else if (var4 == 13) {
				this.crossskeleton = arg1.g1();
			} else {
				System.out.println("Error unrecognised seq config code: " + var4);
			}
		}
	}
}
