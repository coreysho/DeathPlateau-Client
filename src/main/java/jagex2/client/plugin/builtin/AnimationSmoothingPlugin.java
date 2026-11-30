package jagex2.client.plugin.builtin;

import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * RuneLite's Animation Smoothing: players, npcs, scenery and interface models move between the
 * frames of an animation instead of jumping from one to the next.
 *
 * WHAT IS RUNELITE'S. The name, the description and the three switches with their wording and
 * defaults are RuneLite's AnimationSmoothingConfig (group "animationSmoothing"): Smooth Player
 * Animations, Smooth NPC Animations and Smooth Object Animations, all on, the plugin itself off.
 * Like RuneLite it does nothing on its own but switch on posing the client can do - here that
 * posing is Model.applyTransform(int, int, int, int) and the walk-merge beside it, written for
 * this client, which had none.
 *
 * WHAT IS NOT. A fourth switch, Smooth Interface Animations. RuneLite's client can interpolate
 * interface models (setInterpolateWidgetAnimations) but its plugin never offered a switch for it;
 * this one does, worded like the other three, for the chat heads in dialogue. RuneLite's
 * "objects" are its animated scenery only - projectiles and spot animations on the ground are
 * not interpolated there and are not here either. The spot animation on a player or an npc is
 * that player's or npc's, as in RuneLite. RuneLite has since replaced its switches with a list of
 * Old School animation ids it will not blend; that list is not carried over.
 *
 * Re-applied every tick like Anti-drag, because there is no "a setting changed" event and a
 * switch flipped on the config page should take effect without restarting the plugin.
 */
@PluginDescriptor(
	name = "Animation Smoothing",
	description = "Show smoother player, NPC, and object animations",
	key = "animation-smoothing",
	apiLevel = 19
)
public final class AnimationSmoothingPlugin extends Plugin {

	@ConfigItem(keyName = "smoothPlayerAnimations", name = "Smooth Player Animations",
		description = "Configures whether the player animations are smooth or not")
	public boolean smoothPlayerAnimations = true;

	@ConfigItem(keyName = "smoothNpcAnimations", name = "Smooth NPC Animations",
		description = "Configures whether the npc animations are smooth or not")
	public boolean smoothNpcAnimations = true;

	@ConfigItem(keyName = "smoothObjectAnimations", name = "Smooth Object Animations",
		description = "Configures whether the object animations are smooth or not")
	public boolean smoothObjectAnimations = true;

	@ConfigItem(keyName = "smoothWidgetAnimations", name = "Smooth Interface Animations",
		description = "Configures whether the interface animations, such as chat heads, are smooth or not")
	public boolean smoothWidgetAnimations = true;

	protected void startUp() {
		this.apply();
	}

	protected void shutDown() {
		this.ctx.setInterpolatePlayerAnimations(false);
		this.ctx.setInterpolateNpcAnimations(false);
		this.ctx.setInterpolateObjectAnimations(false);
		this.ctx.setInterpolateWidgetAnimations(false);
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.apply();
	}

	private void apply() {
		this.ctx.setInterpolatePlayerAnimations(this.smoothPlayerAnimations);
		this.ctx.setInterpolateNpcAnimations(this.smoothNpcAnimations);
		this.ctx.setInterpolateObjectAnimations(this.smoothObjectAnimations);
		this.ctx.setInterpolateWidgetAnimations(this.smoothWidgetAnimations);
	}
}
