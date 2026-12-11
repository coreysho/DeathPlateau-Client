package shim.impl;

/**
 * Something a Graphics draws into: the phone's screen (deathplateau.android.Screen) or a
 * BufferedImage. Pixels are 0xAARRGGBB ints, row by row. Every read or write of them happens
 * while holding {@link #lock()}, because the screen's are read by the thread that presents them
 * while the game thread draws.
 */
public interface Raster {

	int[] pixels();

	int width();

	int height();

	/** True when the alpha byte means something (an ARGB image); false for the always-opaque screen. */
	boolean alpha();

	Object lock();

	/** Called, still holding the lock, after pixels were written. */
	void changed();
}
