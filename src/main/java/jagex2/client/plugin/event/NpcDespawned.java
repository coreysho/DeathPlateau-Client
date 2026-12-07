package jagex2.client.plugin.event;

/**
 * An npc has gone from the scene. RuneLite's NpcDespawned, with its {@code isDead()} answered.
 *
 * GONE IS NOT DEAD. An npc leaves the client's list when it walks out of view, when you walk away
 * from it, and when it dies; the update that removes it says nothing about which. {@link #dead}
 * is the client's best answer, and it is RuneLite's: the last health bar the server sent for it
 * read zero. An npc nobody has hit has no health bar at all and is never "dead" here.
 *
 * Posted as the npc update arrives, before that tick's {@link GameTick}.
 */
public final class NpcDespawned {

	/** The npc config id, as the content's pack/npc.pack numbers it. */
	public final int npcId;

	/** Its name as the player saw it, or "" when the client had no config for it. */
	public final String name;

	/** True when its last health bar read 0 of something. */
	public final boolean dead;

	/** Its south-west tile when it went, scene-local, the same tile as Actor.sceneTileX. */
	public final int sceneTileX;

	/** Its south-west tile when it went, scene-local, the same tile as Actor.sceneTileZ. */
	public final int sceneTileZ;

	/**
	 * Which npc went: its index in the client's npc list, its FACE_ENTITY number, the one
	 * {@code ctx.getActor} takes - or -1 when the client did not say. API level 22.
	 *
	 * The index is free from this moment, and the next npc to arrive may be given it. A plugin
	 * that kept this number for the npc that went forgets it here (Npc indicators' "Tag").
	 */
	public final int npcIndex;

	public NpcDespawned(int npcId, String name, boolean dead, int sceneTileX, int sceneTileZ) {
		this(npcId, name, dead, sceneTileX, sceneTileZ, -1);
	}

	public NpcDespawned(int npcId, String name, boolean dead, int sceneTileX, int sceneTileZ, int npcIndex) {
		this.npcId = npcId;
		this.name = name == null ? "" : name;
		this.dead = dead;
		this.sceneTileX = sceneTileX;
		this.sceneTileZ = sceneTileZ;
		this.npcIndex = npcIndex;
	}
}
