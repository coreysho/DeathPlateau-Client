package jagex2.dash3d;

import deob.ObfuscatedName;
import jagex2.client.ChatIcons;
import jagex2.client.Client;
import jagex2.client.LoginProfiles;
import jagex2.config.IdkType;
import jagex2.config.NpcType;
import jagex2.config.ObjType;
import jagex2.config.SeqType;
import jagex2.config.SpotAnimType;
import jagex2.datastruct.LruCache;
import jagex2.io.Packet;
import jagex2.jstring.JString;

public class ClientPlayer extends ClientEntity {

	@ObfuscatedName("ZGNGQRPJ.vb")
	public int field1670 = -1;

	@ObfuscatedName("ZGNGQRPJ.wb")
	public long field1671 = -1L;

	@ObfuscatedName("ZGNGQRPJ.zb")
	public int[] field1674 = new int[12];

	/**
	 * Where a kit past 255 sits in an appearance value. 0x100-0x1ff holds kits 0-255 and 0x200 up is
	 * a worn obj, so the Old School kits (ids up to 309) are sent as 0xc000 + kit, above every obj id
	 * (they stop under 12000). The engine writes the same window: Player.getAppearanceInSlot.
	 */
	public static final int KIT_WINDOW = 0xC000;

	/** The identity kit an appearance value names, or -1 for an obj or nothing. */
	public static int kitOf(int part) {
		if (part >= 256 && part < 512) {
			return part - 256;
		}
		if (part >= KIT_WINDOW && part < 0xFF00) {
			return part - KIT_WINDOW;
		}
		return -1;
	}

	/** The obj an appearance value names, or -1 for a kit or nothing. */
	public static int objOf(int part) {
		return part >= 512 && part < KIT_WINDOW ? part - 512 : -1;
	}

	@ObfuscatedName("ZGNGQRPJ.Db")
	public int field1678 = -1;

	@ObfuscatedName("ZGNGQRPJ.Fb")
	public boolean field1680 = false;

	@ObfuscatedName("ZGNGQRPJ.Hb")
	public int[] field1682 = new int[5];

	@ObfuscatedName("ZGNGQRPJ.Kb")
	public boolean field1685 = false;

	@ObfuscatedName("ZGNGQRPJ.Ib")
	public static LruCache field1683 = new LruCache(260);

	@ObfuscatedName("ZGNGQRPJ.qb")
	public int field1665;

	@ObfuscatedName("ZGNGQRPJ.rb")
	public int field1666;

	@ObfuscatedName("ZGNGQRPJ.sb")
	public int field1667;

	@ObfuscatedName("ZGNGQRPJ.xb")
	public int field1672;

	@ObfuscatedName("ZGNGQRPJ.Ab")
	public int field1675;

	@ObfuscatedName("ZGNGQRPJ.Cb")
	public int field1677;

	@ObfuscatedName("ZGNGQRPJ.Gb")
	public int field1681;

	@ObfuscatedName("ZGNGQRPJ.Lb")
	public int field1686;

	@ObfuscatedName("ZGNGQRPJ.Mb")
	public int field1687;

	@ObfuscatedName("ZGNGQRPJ.Nb")
	public int field1688;

	@ObfuscatedName("ZGNGQRPJ.Pb")
	public int field1690;

	@ObfuscatedName("ZGNGQRPJ.Qb")
	public int field1691;

	@ObfuscatedName("ZGNGQRPJ.Rb")
	public int field1692;

	@ObfuscatedName("ZGNGQRPJ.Sb")
	public int field1693;

	@ObfuscatedName("ZGNGQRPJ.Bb")
	public long field1676;

	@ObfuscatedName("ZGNGQRPJ.tb")
	public Model field1668;

	@ObfuscatedName("ZGNGQRPJ.Eb")
	public NpcType field1679;

	@ObfuscatedName("ZGNGQRPJ.yb")
	public String name;

	// The icons others see beside this player's name - crown and XP-mode badge - as ChatIcons
	// markers, from the byte the engine appends to the appearance block. "" from a server without it.
	public String icons = "";

	/** The last body getBodyModel() built, and the field1676 it was built for. */
	private Model bodyModel;

	private long bodyModelAppearance;

	@ObfuscatedName("ZGNGQRPJ.a(Z)LLZYQDKJV;")
	public Model getHeadModel() {
		if (!this.field1680) {
			return null;
		} else if (this.field1679 == null) {
			boolean var2 = false;
			for (int var3 = 0; var3 < 12; var3++) {
				int var12 = this.field1674[var3];
				if (kitOf(var12) != -1 && !IdkType.field1699[kitOf(var12)].method579()) {
					var2 = true;
				}
				if (objOf(var12) != -1 && !ObjType.get(objOf(var12)).method220(this.field1677)) {
					var2 = true;
				}
			}
			if (var2) {
				return null;
			}
			Model[] var4 = new Model[12];
			int var5 = 0;
			for (int var6 = 0; var6 < 12; var6++) {
				int var9 = this.field1674[var6];
				if (kitOf(var9) != -1) {
					Model var10 = IdkType.field1699[kitOf(var9)].method580();
					if (var10 != null) {
						var4[var5++] = var10;
					}
				}
				if (objOf(var9) != -1) {
					Model var11 = ObjType.get(objOf(var9)).method228(this.field1677);
					if (var11 != null) {
						var4[var5++] = var11;
					}
				}
			}
			Model var7 = new Model(var5, var4, (byte) -89);
			for (int var8 = 0; var8 < 5; var8++) {
				if (this.field1682[var8] != 0) {
					var7.method373(Client.DESIGN_BODY_COLOUR[var8][0], Client.DESIGN_BODY_COLOUR[var8][this.field1682[var8]]);
					if (var8 == 1) {
						var7.method373(Client.DESIGN_HAIR_COLOUR[0], Client.DESIGN_HAIR_COLOUR[this.field1682[var8]]);
					}
				}
			}
			return var7;
		} else {
			return this.field1679.getHeadModel();
		}
	}

	@ObfuscatedName("ZGNGQRPJ.b(B)LLZYQDKJV;")
	public Model method573() {
		if (this.field1679 != null) {
			int var2 = -1;
			if (super.field1171 >= 0 && super.field1174 == 0) {
				var2 = SeqType.field775[super.field1171].field777[super.field1172];
			} else if (super.field1135 >= 0) {
				var2 = SeqType.field775[super.field1135].field777[super.field1136];
			}
			// Animation Smoothing: a player dressed as an npc is still a player.
			if (Model.smoothPlayers) {
				this.smoothPrimary();
				return this.field1679.method475(var2, -1, null, this.smoothNext, this.smoothCycle, this.smoothDelay, -1, 0, 0);
			}
			return this.field1679.method475(var2, -1, null);
		}
		long var4 = this.field1676;
		int var6 = -1;
		int var7 = -1;
		int var8 = -1;
		int var9 = -1;
		if (super.field1171 >= 0 && super.field1174 == 0) {
			SeqType var10 = SeqType.field775[super.field1171];
			var6 = var10.field777[super.field1172];
			if (super.field1135 >= 0 && super.field1181 != super.field1135) {
				var7 = SeqType.field775[super.field1135].field777[super.field1136];
			}
			if (var10.field784 >= 0) {
				var8 = var10.field784;
				var4 += var8 - this.field1674[5] << 40;
			}
			if (var10.field785 >= 0) {
				var9 = var10.field785;
				var4 += var9 - this.field1674[3] << 48;
			}
		} else if (super.field1135 >= 0) {
			var6 = SeqType.field775[super.field1135].field777[super.field1136];
		}
		Model var11 = (Model) field1683.get(var4);
		if (var11 == null) {
			boolean var12 = false;
			for (int var13 = 0; var13 < 12; var13++) {
				int var14 = this.field1674[var13];
				if (var9 >= 0 && var13 == 3) {
					var14 = var9;
				}
				if (var8 >= 0 && var13 == 5) {
					var14 = var8;
				}
				if (kitOf(var14) != -1 && !IdkType.field1699[kitOf(var14)].method577()) {
					var12 = true;
				}
				if (objOf(var14) != -1 && !ObjType.get(objOf(var14)).method225(this.field1677)) {
					var12 = true;
				}
			}
			if (var12) {
				if (this.field1671 != -1L) {
					var11 = (Model) field1683.get(this.field1671);
				}
				if (var11 == null) {
					return null;
				}
			}
		}
		if (var11 == null) {
			Model[] var15 = new Model[12];
			int var16 = 0;
			for (int var17 = 0; var17 < 12; var17++) {
				int var19 = this.field1674[var17];
				if (var9 >= 0 && var17 == 3) {
					var19 = var9;
				}
				if (var8 >= 0 && var17 == 5) {
					var19 = var8;
				}
				if (kitOf(var19) != -1) {
					Model var20 = IdkType.field1699[kitOf(var19)].method578();
					if (var20 != null) {
						var15[var16++] = var20;
					}
				}
				if (objOf(var19) != -1) {
					Model var21 = ObjType.get(objOf(var19)).method222(this.field1677);
					if (var21 != null) {
						var15[var16++] = var21;
					}
				}
			}
			var11 = new Model(var16, var15, (byte) -89);
			for (int var18 = 0; var18 < 5; var18++) {
				if (this.field1682[var18] != 0) {
					var11.method373(Client.DESIGN_BODY_COLOUR[var18][0], Client.DESIGN_BODY_COLOUR[var18][this.field1682[var18]]);
					if (var18 == 1) {
						var11.method373(Client.DESIGN_HAIR_COLOUR[0], Client.DESIGN_HAIR_COLOUR[this.field1682[var18]]);
					}
				}
			}
			var11.createLabelReferences();
			var11.calculateNormals(64, 850, -30, -50, -30, true);
			field1683.put(var11, var4);
			this.field1671 = var4;
		}
		if (this.field1685) {
			return var11;
		}
		Model var22 = Model.field1190;
		var22.method361(AnimFrame.isNull(var6) & AnimFrame.isNull(var7), var11);
		// Animation Smoothing: off, both of these are the calls below as they always were.
		boolean smooth = Model.smoothPlayers;
		if (smooth) {
			this.smoothPrimary();
		}
		if (var6 != -1 && var7 != -1) {
			// The primary sequence decides what happens if its frame and the movement frame turn out
			// to be on different skeletons - see Model.method368 and crossskeleton. field1171 is
			// necessarily >= 0 here: var7 is only ever set in that branch above.
			SeqType var23 = SeqType.field775[super.field1171];
			if (smooth) {
				var22.method368(var7, var6, var23.field781, var23.crossskeleton, this.smoothNext, this.smoothCycle, this.smoothDelay,
					this.smoothMovementNext, this.smoothMovementCycle, this.smoothMovementDelay);
			} else {
				var22.method368(var7, var6, var23.field781, var23.crossskeleton);
			}
		} else if (var6 != -1) {
			if (smooth) {
				var22.applyTransform(var6, this.smoothNext, this.smoothCycle, this.smoothDelay);
			} else {
				var22.applyTransform(var6);
			}
		}
		var22.method363();
		var22.field1226 = null;
		var22.field1225 = null;
		return var22;
	}

	/**
	 * The whole player as they are dressed, unlit and unanimated, for an interface to light and pose
	 * itself - 474's Equipment Stats screen shows you standing in what you wear (Client client code 328,
	 * Component model type 6). The same parts method573 builds the scene model from, or null while any
	 * of them has not loaded yet.
	 *
	 * Cached here on the whole appearance rather than in Component.modelCache, whose key for an
	 * interface model is a 15-bit fold of field1676 that every worn item falls outside of - see
	 * Component.loadModel. Built afresh whenever field1676 changes, which is once per change of
	 * clothes, and handed back unchanged in between: the doll is redrawn every frame.
	 */
	public Model getBodyModel() {
		if (!this.field1680 || this.field1679 != null) {
			return null;
		}
		if (this.bodyModel != null && this.bodyModelAppearance == this.field1676) {
			return this.bodyModel;
		}
		for (int i = 0; i < 12; i++) {
			int part = this.field1674[i];
			if (kitOf(part) != -1 && !IdkType.field1699[kitOf(part)].method577()) {
				return null;
			}
			if (objOf(part) != -1 && !ObjType.get(objOf(part)).method225(this.field1677)) {
				return null;
			}
		}
		Model[] parts = new Model[12];
		int count = 0;
		for (int i = 0; i < 12; i++) {
			int part = this.field1674[i];
			if (kitOf(part) != -1) {
				Model m = IdkType.field1699[kitOf(part)].method578();
				if (m != null) {
					parts[count++] = m;
				}
			}
			if (objOf(part) != -1) {
				Model m = ObjType.get(objOf(part)).method222(this.field1677);
				if (m != null) {
					parts[count++] = m;
				}
			}
		}
		Model body = new Model(count, parts, (byte) -89);
		for (int i = 0; i < 5; i++) {
			if (this.field1682[i] != 0) {
				body.method373(Client.DESIGN_BODY_COLOUR[i][0], Client.DESIGN_BODY_COLOUR[i][this.field1682[i]]);
				if (i == 1) {
					body.method373(Client.DESIGN_HAIR_COLOUR[0], Client.DESIGN_HAIR_COLOUR[this.field1682[i]]);
				}
			}
		}
		this.bodyModel = body;
		this.bodyModelAppearance = this.field1676;
		return body;
	}

	@ObfuscatedName("ZGNGQRPJ.b(I)Z")
	public boolean method351() {
		return this.field1680;
	}

	@ObfuscatedName("ZGNGQRPJ.a(B)LLZYQDKJV;")
	public Model method239() {
		if (!this.field1680) {
			return null;
		}
		Model var2 = this.method573();
		if (var2 == null) {
			return null;
		}
		super.field1141 = var2.field1709;
		var2.field1227 = true;
		if (this.field1685) {
			return var2;
		}
		if (super.field1161 != -1 && super.field1162 != -1) {
			SpotAnimType var3 = SpotAnimType.field1297[super.field1161];
			Model var4 = var3.method439();
			if (var4 != null) {
				Model var5 = new Model(false, false, true, var4, AnimFrame.isNull(super.field1162));
				var5.method372(0, 0, -super.field1165);
				var5.createLabelReferences();
				if (Model.smoothPlayers) {
					// Animation Smoothing: the spot animation on a player is the player's (RuneLite's too).
					this.smoothSpotAnim(var3.field1301);
					var5.applyTransform(var3.field1301.field777[super.field1162], this.smoothNext, this.smoothCycle, this.smoothDelay);
				} else {
					var5.applyTransform(var3.field1301.field777[super.field1162]);
				}
				var5.field1226 = null;
				var5.field1225 = null;
				if (var3.field1304 != 128 || var3.field1305 != 128) {
					var5.method375(var3.field1305, var3.field1304, var3.field1304);
				}
				var5.calculateNormals(var3.field1307 + 64, var3.field1308 + 850, -30, -50, -30, true);
				Model[] var6 = new Model[] { var2, var5 };
				var2 = new Model(2, true, 0, var6);
			}
		}
		if (this.field1668 != null) {
			if (Client.loopCycle >= this.field1687) {
				this.field1668 = null;
			}
			if (Client.loopCycle >= this.field1686 && Client.loopCycle < this.field1687) {
				Model var7 = this.field1668;
				var7.method372(this.field1665 - super.field1157, this.field1667 - super.field1158, this.field1666 - this.field1672);
				if (super.field1131 == 512) {
					var7.method370(true);
					var7.method370(true);
					var7.method370(true);
				} else if (super.field1131 == 1024) {
					var7.method370(true);
					var7.method370(true);
				} else if (super.field1131 == 1536) {
					var7.method370(true);
				}
				Model[] var8 = new Model[] { var2, var7 };
				var2 = new Model(2, true, 0, var8);
				if (super.field1131 == 512) {
					var7.method370(true);
				} else if (super.field1131 == 1024) {
					var7.method370(true);
					var7.method370(true);
				} else if (super.field1131 == 1536) {
					var7.method370(true);
					var7.method370(true);
					var7.method370(true);
				}
				var7.method372(super.field1157 - this.field1665, super.field1158 - this.field1667, this.field1672 - this.field1666);
			}
		}
		var2.field1227 = true;
		return var2;
	}

	@ObfuscatedName("ZGNGQRPJ.a(LMFMVIYHT;I)V")
	public void method574(Packet arg0) {
		arg0.pos = 0;
		this.field1677 = arg0.g1();
		this.field1678 = arg0.g1b();
		this.field1670 = arg0.g1b();
		this.field1679 = null;
		this.field1688 = 0;
		for (int var3 = 0; var3 < 12; var3++) {
			int var4 = arg0.g1();
			if (var4 == 0) {
				this.field1674[var3] = 0;
			} else {
				int var5 = arg0.g1();
				this.field1674[var3] = (var4 << 8) + var5;
				if (var3 == 0 && this.field1674[0] == 65535) {
					this.field1679 = NpcType.get(arg0.g2());
					break;
				}
				if (objOf(this.field1674[var3]) != -1 && objOf(this.field1674[var3]) < ObjType.field817) {
					int var12 = ObjType.get(objOf(this.field1674[var3])).field814;
					if (var12 != 0) {
						this.field1688 = var12;
					}
				}
			}
		}
		for (int var6 = 0; var6 < 5; var6++) {
			int var11 = arg0.g1();
			if (var11 < 0 || var11 >= Client.DESIGN_BODY_COLOUR[var6].length) {
				var11 = 0;
			}
			this.field1682[var6] = var11;
		}
		super.field1181 = arg0.g2();
		if (super.field1181 == 65535) {
			super.field1181 = -1;
		}
		super.field1182 = arg0.g2();
		if (super.field1182 == 65535) {
			super.field1182 = -1;
		}
		super.field1166 = arg0.g2();
		if (super.field1166 == 65535) {
			super.field1166 = -1;
		}
		super.field1167 = arg0.g2();
		if (super.field1167 == 65535) {
			super.field1167 = -1;
		}
		super.field1168 = arg0.g2();
		if (super.field1168 == 65535) {
			super.field1168 = -1;
		}
		super.field1169 = arg0.g2();
		if (super.field1169 == 65535) {
			super.field1169 = -1;
		}
		super.field1176 = arg0.g2();
		if (super.field1176 == 65535) {
			super.field1176 = -1;
		}
		this.name = JString.formatDisplayName(JString.fromBase37(arg0.g8()));
		this.field1675 = arg0.g1();
		this.field1681 = arg0.g2();
		this.icons = arg0.pos < arg0.data.length ? ChatIcons.forPlayer(arg0.g1()) : "";
		this.field1680 = true;
		this.field1676 = 0L;
		int var7 = this.field1674[5];
		int var8 = this.field1674[9];
		this.field1674[5] = var8;
		this.field1674[9] = var7;
		for (int var9 = 0; var9 < 12; var9++) {
			this.field1676 <<= 0x4;
			if (this.field1674[var9] >= 256) {
				this.field1676 += this.field1674[var9] - 256;
			}
		}
		if (this.field1674[0] >= 256) {
			this.field1676 += this.field1674[0] - 256 >> 4;
		}
		if (this.field1674[1] >= 256) {
			this.field1676 += this.field1674[1] - 256 >> 8;
		}
		this.field1674[5] = var7;
		this.field1674[9] = var8;
		for (int var10 = 0; var10 < 5; var10++) {
			this.field1676 <<= 0x3;
			this.field1676 += this.field1682[var10];
		}
		this.field1676 <<= 0x1;
		this.field1676 += this.field1677;

		// THE FACE THE LOGIN SCREEN DRAWS. This is the only moment the client is ever told what a
		// player looks like, and the login screen - where it is wanted - runs long before it. So
		// the local player's appearance is written down here as it arrives, for the NEXT start.
		//
		// At the end of the method on purpose: the two swaps above are a temporary rearrangement
		// for the hash and are undone again, so this is the arrangement getHeadModel reads.
		// rememberFace drops it unless it has changed, so wearing a different hat is not a file
		// write, and nothing here can fail in a way that matters - a face is decoration.
		if (this == Client.localPlayer) {
			try {
				LoginProfiles.rememberFace(this.name, this.faceForLogin());
			} catch (Throwable ignored) {
			}
		}
	}

	/**
	 * Asks the update server for the models this head is built from.
	 *
	 * getHeadModel CHECKS whether the parts are ready - IdkType.method579, ObjType.method220, both
	 * of them Model.method360 - and gives up when they are not. It never asks for them. In the
	 * world that is fine: the player's own kit came down with the player. At the login screen
	 * nothing has asked for anything, so the check answers no for ever and the portrait on a
	 * freshly started client stays empty - which is the one place it is wanted, since a login
	 * screen seen after a logout is not the one anybody starts the game at.
	 *
	 * Model.tryGet queues a request when it misses and returns null, so asking is simply reading.
	 * The answers arrive on the update stream and the next attempt at the head finds them.
	 */
	public void requestHeadParts() {
		for (int i = 0; i < 12; i++) {
			int part = this.field1674[i];
			if (kitOf(part) != -1) {
				IdkType idk = IdkType.field1699[kitOf(part)];
				if (idk == null) {
					continue;
				}
				for (int m = 0; m < idk.field1704.length; m++) {
					if (idk.field1704[m] != -1) {
						Model.tryGet(idk.field1704[m]);
					}
				}
			} else if (objOf(part) != -1) {
				ObjType obj = ObjType.get(objOf(part));
				if (obj == null) {
					continue;
				}
				// The same pair method220 checks, and which pair depends on the body.
				int worn = this.field1677 == 1 ? obj.field857 : obj.field816;
				int extra = this.field1677 == 1 ? obj.field844 : obj.field843;
				if (worn != -1) {
					Model.tryGet(worn);
				}
				if (extra != -1) {
					Model.tryGet(extra);
				}
			}
		}
	}

	/** The appearance as LoginProfiles keeps it: twelve slots, five recolours, then the body. */
	public int[] faceForLogin() {
		int[] look = new int[LoginProfiles.LOOK_LEN];
		for (int i = 0; i < 12; i++) {
			look[i] = this.field1674[i];
		}
		for (int i = 0; i < 5; i++) {
			look[12 + i] = this.field1682[i];
		}
		look[17] = this.field1677;
		return look;
	}

	/**
	 * Puts a kept face back on, so a head can be built for a player who is not here.
	 *
	 * The login screen has a name and eighteen numbers and no player behind them; this makes a
	 * ClientPlayer that is enough of one for getHeadModel and nothing else.
	 */
	public static ClientPlayer fromFace(int[] look) {
		if (look == null || look.length != LoginProfiles.LOOK_LEN) {
			return null;
		}
		ClientPlayer player = new ClientPlayer();
		for (int i = 0; i < 12; i++) {
			player.field1674[i] = look[i];
		}
		for (int i = 0; i < 5; i++) {
			player.field1682[i] = look[12 + i];
		}
		player.field1677 = look[17];
		player.field1680 = true;
		return player;
	}
}
