package jagex2.client.plugin.builtin;

import jagex2.client.GpuHost;
import jagex2.client.plugin.ConfigItem;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;
import jagex2.client.plugin.Subscribe;
import jagex2.client.plugin.event.ClientTick;

/**
 * HD (DeathPlateau-Bugs#146): the GPU plugin's scene lit as 117HD lights RuneLite's - per pixel, by a
 * sun and the sky - instead of with the light the game bakes into every colour when it loads a
 * model or a map.
 *
 * WHAT DOES WHAT. The GPU plugin (GpuScene) draws the scene either way; this plugin only gives it a
 * light (GpuScene.hd) and takes it away again. Every surface's unlit colour and normal go to the
 * GPU in its vertex data (kept by Model.faceColourUnlit and World3D's ground tables, which the game
 * used to throw away), and the HD shader lights them. A surface whose unlit colour is not known keeps
 * its baked one, so nothing goes missing. With GPU off there is nothing to light: this says so.
 *
 * NOT RELEASED to players until the owner says it is ready (DeathPlateau-Bugs#146).
 */
@PluginDescriptor(
	name = "HD",
	description = "Real lighting for the GPU plugin: sunlight and shade on every surface, worked out per pixel. Needs GPU on",
	key = "hd",
	enabledByDefault = false
)
public final class HdPlugin extends Plugin {

	@ConfigItem(keyName = "brightness", name = "Brightness",
		description = "The whole picture, brighter or darker. 100 is normal")
	public int brightness = 100;

	@ConfigItem(keyName = "sunStrength", name = "Sunlight",
		description = "How strongly the sun lights what faces it. 100 is normal")
	public int sunStrength = 100;

	@ConfigItem(keyName = "ambientStrength", name = "Sky light",
		description = "How light the shade is: the sky's light that reaches everything. 100 is normal")
	public int ambientStrength = 100;

	@ConfigItem(keyName = "sunHeight", name = "Sun height",
		description = "How high the sun stands, in degrees: low gives long shading, high gives midday light")
	public int sunHeight = 50;

	@ConfigItem(keyName = "sunDirection", name = "Sun direction",
		description = "Where the sun stands, in degrees round the compass. 225 is the game's own light's side")
	public int sunDirection = 225;

	@ConfigItem(keyName = "shadows", name = "Shadows",
		description = "Shadows cast by the sun. Higher is sharper and asks more of your graphics card",
		choices = { "Off", "Low", "Medium", "High" })
	public String shadows = "Medium";

	@ConfigItem(keyName = "pointLights", name = "Lights",
		description = "Torches, fires, candles and lamps light up what is around them. 100 is normal, 0 is off")
	public int pointLights = 100;

	@ConfigItem(keyName = "skyColour", name = "Sky colour", colour = true,
		description = "The sky behind the world, and the colour distant things fade into")
	public String skyColour = "8CAED6";

	@ConfigItem(keyName = "fogDepth", name = "Fog",
		description = "How many tiles at the edge of your draw distance fade into the sky. 0 is a hard edge")
	public int fogDepth = 8;

	@ConfigItem(keyName = "gameShading", name = "Game shading",
		description = "How much of the game's own shading each surface keeps under the HD light: what the game made"
			+ " darker or brighter, a flame's glow. 0 is HD light alone, 100 the game's shading in full")
	public int gameShading = 75;

	@ConfigItem(keyName = "smoothTextures", name = "Smooth textures",
		description = "Blend each texture's texels together, so up close they are smooth rather than square blocks")
	public boolean smoothTextures = true;

	@ConfigItem(keyName = "hdTextures", name = "Model textures",
		description = "Detailed textures for walls, roofs, wood, thatch, rock, marble, tiles and lava, in the game's"
			+ " colours. From 117HD (CC0 and BSD) and ambientCG (CC0)")
	public boolean hdTextures = true;

	@ConfigItem(keyName = "groundTextures", name = "Ground textures",
		description = "Detail on grass, dirt, sand, snow and roads, in the game's own colours. From 117HD and ambientCG")
	public boolean groundTextures = true;

	@ConfigItem(keyName = "normalMapping", name = "Normal mapping",
		description = "Bumps on the HD textures - stone, bark, thatch, tiles, dirt, snow - that catch the light")
	public boolean normalMapping = true;

	@ConfigItem(keyName = "anisotropicFiltering", name = "Anisotropic filtering",
		description = "How sharp textures stay when seen at a slant, 0 to 16. Higher asks a little more of your graphics card")
	public int anisotropicFiltering = 16;

	@ConfigItem(keyName = "seasonalTheme", name = "Seasonal theme",
		description = "Summer is the game's own look. Autumn turns the green golden; winter brings snow and frost."
			+ " Automatic follows the date (the northern hemisphere's seasons)",
		choices = { "Summer", "Autumn", "Winter", "Automatic" })
	public String seasonalTheme = "Summer";

	@ConfigItem(keyName = "groundFog", name = "Ground fog",
		description = "Low mist in the hollows of some areas: Morytania's swamps, the Wilderness")
	public boolean groundFog = true;

	@ConfigItem(keyName = "wind", name = "Wind",
		description = "Grass, plants and tree leaves sway in the wind")
	public boolean wind = true;

	@ConfigItem(keyName = "characterDisplacement", name = "Character displacement",
		description = "Players and NPCs push the grass aside as they walk through it")
	public boolean characterDisplacement = true;

	@ConfigItem(keyName = "npcLights", name = "NPC lights",
		description = "NPCs that glow light their surroundings: fire giants, ghosts and the like")
	public boolean npcLights = true;

	@ConfigItem(keyName = "spellLights", name = "Spell lights",
		description = "Spells, projectiles and their hits light their surroundings in their colour: fire, ice, teleports and more")
	public boolean spellLights = true;

	@ConfigItem(keyName = "shadowFiltering", name = "Shadow filtering",
		description = "The edges of shadows: smooth, soft (wider) or pixelated", choices = { "Smooth", "Soft", "Pixelated" })
	public String shadowFiltering = "Smooth";

	@ConfigItem(keyName = "terrainShadows", name = "Terrain shadows",
		description = "Hills and slopes cast shadows too")
	public boolean terrainShadows = true;

	@ConfigItem(keyName = "waterReflections", name = "Water sun reflections",
		description = "The sun's glint on water")
	public boolean waterReflections = true;

	@ConfigItem(keyName = "glare", name = "Glare",
		description = "How bright the sun's glint on water and shine on polished things is, 0 to 100")
	public int glare = 100;

	@ConfigItem(keyName = "fogMode", name = "Fog mode",
		description = "Per area: each area's own fog (thicker in the swamps and the Wilderness). Static: the Fog setting"
			+ " everywhere", choices = { "Per area", "Static" })
	public String fogMode = "Per area";

	@ConfigItem(keyName = "overrideSky", name = "Override sky colour",
		description = "Use the Sky colour setting everywhere, instead of each area's own sky")
	public boolean overrideSky = false;

	@ConfigItem(keyName = "saturation", name = "Saturation",
		description = "How strong the colours are, in percent. 100 is normal, 0 is grey")
	public int saturation = 100;

	@ConfigItem(keyName = "contrast", name = "Contrast",
		description = "The difference between light and dark, in percent. 100 is normal")
	public int contrast = 100;

	@ConfigItem(keyName = "colourFilter", name = "Colour filter",
		description = "A filter over the whole picture", choices = { "None", "Greyscale", "Sepia", "Cool", "Warm" })
	public String colourFilter = "None";

	@ConfigItem(keyName = "flatShading", name = "Flat shading",
		description = "Each face lit by its own facing, for a low-poly look")
	public boolean flatShading = false;

	@ConfigItem(keyName = "vanillaBanding", name = "Game colour banding",
		description = "Light in the game's own whole shading steps, as the plain game does, instead of smoothly")
	public boolean vanillaBanding = false;

	@ConfigItem(keyName = "dayCycle", name = "Day and night",
		description = "Off: the sun stays put. Default: a day every hour. Real time: your own clock. Custom: a day every"
			+ " so many minutes (below). Or one time of day, held",
		choices = { "Off", "Default", "Real time", "Custom", "Dawn", "Sunrise", "Day", "Sunset", "Dusk", "Night" })
	public String dayCycle = "Off";

	@ConfigItem(keyName = "customCycleMinutes", name = "Custom day length",
		description = "Minutes in a day, with Day and night on Custom")
	public int customCycleMinutes = 60;

	@ConfigItem(keyName = "nightBrightness", name = "Night brightness",
		description = "How light the night stays, in percent: your eyes getting used to the dark. 100 is normal, 0 is dark")
	public int nightBrightness = 100;

	@ConfigItem(keyName = "stars", name = "Stars",
		description = "Stars in the night sky")
	public boolean stars = true;

	@ConfigItem(keyName = "sunAndMoon", name = "Sun and moon",
		description = "The sun's and the moon's discs in the sky")
	public boolean sunAndMoon = true;

	@ConfigItem(keyName = "wireframe", name = "Wireframe",
		description = "Shows the edges of every triangle; for looking at how the world is built")
	public boolean wireframe = false;

	/** The settings last handed to the scene, so a new light is made only when one changes. */
	private int[] applied;

	protected void startUp() {
		if (!GpuHost.installed() && this.ctx != null) {
			this.ctx.addChatMessage("HD: turn on the GPU plugin as well - HD lights the GPU's picture.");
		}
		this.applied = null;
		this.apply();
	}

	protected void shutDown() {
		GpuScene.hd = null;
		this.applied = null;
	}

	@Subscribe
	public void onClientTick(ClientTick event) {
		this.apply();
	}

	/** The settings as a light for the scene; made again only when one of them changed. */
	void apply() {
		int[] now = { this.brightness, this.sunStrength, this.ambientStrength, this.sunHeight, this.sunDirection, shadowSize(this.shadows),
			this.pointLights, jagex2.client.plugin.PluginConfig.parseColour(this.skyColour), this.fogDepth, this.gameShading,
			this.smoothTextures ? 1 : 0, this.hdTextures ? 1 : 0, this.groundTextures ? 1 : 0, this.anisotropicFiltering,
			this.shadowFiltering.hashCode(), this.terrainShadows ? 1 : 0, this.waterReflections ? 1 : 0, this.glare, this.fogMode.hashCode(),
			this.overrideSky ? 1 : 0, this.saturation, this.contrast, this.colourFilter.hashCode(), this.flatShading ? 1 : 0,
			this.vanillaBanding ? 1 : 0, this.wireframe ? 1 : 0, this.dayCycle.hashCode(), this.customCycleMinutes, this.nightBrightness,
			this.stars ? 1 : 0, this.sunAndMoon ? 1 : 0, this.normalMapping ? 1 : 0, this.npcLights ? 1 : 0, this.spellLights ? 1 : 0,
			this.wind ? 1 : 0, this.characterDisplacement ? 1 : 0, this.seasonalTheme.hashCode(), this.groundFog ? 1 : 0,
			season(this.seasonalTheme, this.month()) };
		if (this.applied != null && java.util.Arrays.equals(now, this.applied)) {
			return;
		}
		this.applied = now;
		GpuScene.HdLight light = light(this.brightness, this.sunStrength, this.ambientStrength, this.sunHeight, this.sunDirection,
			shadowSize(this.shadows), this.pointLights);
		int rgb = jagex2.client.plugin.PluginConfig.parseColour(this.skyColour);
		light.sky = new float[] { (rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f };
		light.fogTiles = clamp(this.fogDepth, 0, 20);
		light.gameShading = clamp(this.gameShading, 0, 100) / 100f;
		light.smoothTextures = this.smoothTextures;
		light.hdTextures = this.hdTextures;
		light.groundTextures = this.groundTextures;
		light.anisotropy = clamp(this.anisotropicFiltering, 0, 16);
		light.shadowFilter = "Soft".equals(this.shadowFiltering) ? 1 : "Pixelated".equals(this.shadowFiltering) ? 2 : 0;
		light.terrainShadows = this.terrainShadows;
		light.waterReflections = this.waterReflections;
		light.glare = clamp(this.glare, 0, 100) / 100f;
		light.staticFog = "Static".equals(this.fogMode);
		light.overrideSky = this.overrideSky;
		light.saturation = clamp(this.saturation, 0, 300) / 100f;
		light.contrast = clamp(this.contrast, 25, 300) / 100f;
		light.colourFilter = java.util.Arrays.asList("None", "Greyscale", "Sepia", "Cool", "Warm").indexOf(this.colourFilter);
		light.flatShading = this.flatShading;
		light.vanillaBanding = this.vanillaBanding;
		light.wireframe = this.wireframe;
		light.cycle = Math.max(0, java.util.Arrays.asList("Off", "Default", "Real time", "Custom", "Dawn", "Sunrise", "Day", "Sunset",
			"Dusk", "Night").indexOf(this.dayCycle));
		light.cycleMinutes = clamp(this.customCycleMinutes, 1, 24 * 60);
		light.nightBrightness = clamp(this.nightBrightness, 0, 300) / 100f;
		light.stars = this.stars;
		light.sunMoon = this.sunAndMoon;
		light.normalMapping = this.normalMapping;
		light.npcLights = this.npcLights;
		light.spellLights = this.spellLights;
		light.wind = this.wind;
		light.season = season(this.seasonalTheme, this.month());
		light.groundFog = this.groundFog;
		light.push = this.characterDisplacement;
		GpuScene.hd = light;
	}

	/**
	 * The light for these settings. The sun's direction is towards it, in the game's axes (y is down,
	 * so up is -y); direction 225 is the side the game's own light comes from, (-50, -10, -50).
	 */
	/**
	 * The season for the setting: 0 summer, 1 autumn, 2 winter. Automatic by the month (0 January):
	 * September to November autumn, December to February winter, as in the north.
	 */
	private int month = -1;
	private long monthRead;

	/**
	 * This month, read again once a minute: apply() runs every client tick, and a Calendar built twice
	 * a tick to learn the month was a steady trickle of garbage for nothing.
	 */
	private int month() {
		long now = System.currentTimeMillis();
		if (this.month < 0 || now - this.monthRead > 60000L) {
			this.month = java.util.Calendar.getInstance().get(java.util.Calendar.MONTH);
			this.monthRead = now;
		}
		return this.month;
	}

	static int season(String theme, int month) {
		if ("Autumn".equals(theme)) {
			return 1;
		}
		if ("Winter".equals(theme)) {
			return 2;
		}
		if ("Automatic".equals(theme)) {
			return month >= 8 && month <= 10 ? 1 : month == 11 || month <= 1 ? 2 : 0;
		}
		return 0;
	}

	/** "Medium" -> 2048 texels square; "Off" (or anything else) -> 0. */
	static int shadowSize(String choice) {
		if ("Low".equals(choice)) {
			return 1024;
		}
		if ("Medium".equals(choice)) {
			return 2048;
		}
		if ("High".equals(choice)) {
			return 4096;
		}
		return 0;
	}

	static GpuScene.HdLight light(int brightness, int sun, int ambient, int height, int direction, int shadowSize, int points) {
		double up = Math.toRadians(Math.max(5, Math.min(90, height)));
		double round = Math.toRadians(((direction % 360) + 360) % 360);
		float[] towards = { (float) (Math.sin(round) * Math.cos(up)), (float) -Math.sin(up), (float) (Math.cos(round) * Math.cos(up)) };
		float s = clamp(sun, 0, 300) / 100f * 0.30f;
		float a = clamp(ambient, 0, 300) / 100f * 0.24f;
		float[] sunColour = { 1.00f * s, 0.95f * s, 0.86f * s };
		float[] skyColour = { 0.88f * a, 0.93f * a, 1.00f * a };
		return new GpuScene.HdLight(towards, sunColour, skyColour, clamp(brightness, 10, 300) / 100f, true, shadowSize,
			clamp(points, 0, 300) / 100f * 0.9f);
	}

	private static int clamp(int v, int lo, int hi) {
		return Math.max(lo, Math.min(hi, v));
	}
}
