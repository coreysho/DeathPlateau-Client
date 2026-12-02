package jagex2.client.plugin;

/**
 * Players, npcs and projectiles a plugin asks the client not to draw - RuneLite's Entity Hider.
 * Set one with {@link Plugin#setEntityHider}; it goes when the plugin stops.
 *
 * A HIDDEN THING IS NOT THERE FOR THIS SCREEN: not drawn by the software renderer or the GPU
 * plugin, and not under the mouse, so it has no right-click rows and cannot be clicked. The client
 * asks before it puts the thing in the scene, which is the one place all three agree on. Nothing
 * is sent and nothing changes for anyone else - the player standing there is still standing there.
 *
 * ASKED EVERY FRAME FOR EVERY ONE, on the game thread, so an answer must be cheap: compare a name,
 * read a flag. {@code overhead} is false for the thing itself and true for the words, hitsplats and
 * health bar over it, which the client draws in a separate pass and a player may want to keep.
 *
 * Every method defaults to "show it", so a hider says only what it hides.
 */
public interface EntityHider {

	/**
	 * Whether to hide a player. {@code name} is the bare name, as {@link Actor#name}; {@code self}
	 * is true for the player running this client.
	 */
	default boolean hidePlayer(String name, boolean self, boolean overhead) {
		return false;
	}

	/**
	 * Whether to hide an npc. {@code name} is the one the player sees (a multinpc's child's).
	 * {@code yourPet} is true for the pet following you, {@code someonesPet} for anyone else's.
	 */
	default boolean hideNpc(int npcId, String name, boolean yourPet, boolean someonesPet, boolean overhead) {
		return false;
	}

	/** Whether to hide every projectile in flight - arrows, spells, a dragon's fire. */
	default boolean hideProjectiles() {
		return false;
	}
}
