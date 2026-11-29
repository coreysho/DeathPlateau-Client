package jagex2.client.plugin.builtin;

import jagex2.client.GpuHost;
import jagex2.client.plugin.Plugin;
import jagex2.client.plugin.PluginDescriptor;

/**
 * GPU (DeathPlateau-Bugs#131): the game drawn through OpenGL in the game window, RuneLite's way.
 *
 * THIS IS PHASE 2 OF FIVE. Turned on, the game's finished frame - every pixel the client draws
 * today - is put on the screen by an OpenGL canvas instead of by Java2D, scaled on the graphics card
 * when the game is scaled or stretched. The 3D scene is still drawn by the client's own renderer;
 * drawing it on the GPU is the next phase. What this phase proves, on a player's machine, is the part
 * that can fail before any of that matters: that OpenGL loads, a window gets a context, and the
 * game is still played through it with nothing else changed.
 *
 * OFF BY DEFAULT, and everything that can fail here falls back to the software path the client has
 * always used: no OpenGL, no context, a driver that throws mid-frame, the browser build (which has no
 * natives to load). The OpenGL code is in GpuPresenter, in src/gpu/java with the rest of the LWJGL
 * code, so a client whose GPU classes do not load at all is just a client without this plugin.
 */
@PluginDescriptor(
	name = "GPU",
	description = "Draws the game through your graphics card (OpenGL). Preview: the picture is the same, the 3D is still drawn in software for now",
	key = "gpu",
	enabledByDefault = false
)
public final class GpuPlugin extends Plugin {

	private GpuPresenter presenter;

	protected void startUp() {
		if (GpuHost.isBrowser()) {
			this.say("GPU: not available in the browser - the game stays drawn in software.");
			throw new IllegalStateException("no OpenGL in the browser build");
		}
		if (GpuHost.gameComponent() == null) {
			throw new IllegalStateException("the game window is not ready");
		}
		try {
			this.presenter = GpuPresenter.attach(GpuHost.gameComponent());
		} catch (Throwable error) {
			this.say("GPU: OpenGL could not start (" + reason(error) + ") - the game stays drawn in software.");
			throw new IllegalStateException("OpenGL could not start", error);
		}
		GpuHost.install(this.presenter);
		this.say("GPU: on - " + this.presenter.renderer() + ".");
	}

	protected void shutDown() {
		GpuPresenter p = this.presenter;
		this.presenter = null;
		if (p != null) {
			GpuHost.uninstall(p);
			p.detach();
		}
	}

	private void say(String line) {
		if (this.ctx != null) {
			this.ctx.addChatMessage(line);
		}
	}

	private static String reason(Throwable error) {
		String message = error.getMessage();
		return message == null || message.isEmpty() ? error.getClass().getSimpleName() : message;
	}
}
