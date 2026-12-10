package shim.java.applet;

import java.net.URL;

/** java.applet.AppletContext: the page around an applet; on a phone, its browser. */
public interface AppletContext {

	void showDocument(URL url);

	void showDocument(URL url, String target);

	void showStatus(String status);
}
