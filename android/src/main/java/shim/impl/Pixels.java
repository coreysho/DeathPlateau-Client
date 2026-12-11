package shim.impl;

/**
 * What an Image hands to a Graphics to be drawn: a window onto an int array, not a copy. The game
 * redraws into the same arrays every frame, so a copy would only be a frame's worth of garbage.
 */
public final class Pixels {

	public int[] data;
	public int offset;
	public int scan;
	public int width;
	public int height;
	/** True when the alpha byte is real (ARGB); false when it should be read as opaque. */
	public boolean alpha;

	public Pixels set(int[] data, int offset, int scan, int width, int height, boolean alpha) {
		this.data = data;
		this.offset = offset;
		this.scan = scan;
		this.width = width;
		this.height = height;
		this.alpha = alpha;
		return this;
	}
}
