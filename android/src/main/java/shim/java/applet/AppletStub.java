package shim.java.applet;

import java.net.URL;

/** java.applet.AppletStub: where an applet's parameters and addresses come from. */
public interface AppletStub {

	boolean isActive();

	URL getDocumentBase();

	URL getCodeBase();

	String getParameter(String name);

	AppletContext getAppletContext();

	void appletResize(int width, int height);
}
