package shim.java.applet;

import java.net.URL;

import shim.java.awt.Panel;

/**
 * java.applet.Applet: GameShell's superclass. On a phone the client runs as an applet would, with
 * deathplateau.android.Boot as its stub, so the client's own applet path (parameters, code base,
 * no desktop window) is the one that runs.
 */
public class Applet extends Panel {

	private AppletStub stub;

	public final void setStub(AppletStub stub) {
		this.stub = stub;
	}

	public boolean isActive() {
		return this.stub != null && this.stub.isActive();
	}

	public URL getDocumentBase() {
		return this.stub == null ? null : this.stub.getDocumentBase();
	}

	public URL getCodeBase() {
		return this.stub == null ? null : this.stub.getCodeBase();
	}

	public String getParameter(String name) {
		return this.stub == null ? null : this.stub.getParameter(name);
	}

	public AppletContext getAppletContext() {
		return this.stub == null ? null : this.stub.getAppletContext();
	}

	public void showStatus(String msg) {
	}

	public void init() {
	}

	public void start() {
	}

	public void stop() {
	}

	public void destroy() {
	}
}
