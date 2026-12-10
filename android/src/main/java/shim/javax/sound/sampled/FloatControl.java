package shim.javax.sound.sampled;

/** javax.sound.sampled.FloatControl: a value between a minimum and a maximum (here, gain in dB). */
public abstract class FloatControl extends Control {

	public static class Type extends Control.Type {

		public static final Type MASTER_GAIN = new Type("Master Gain");
		public static final Type VOLUME = new Type("Volume");

		protected Type(String name) {
			super(name);
		}
	}

	private final float minimum;
	private final float maximum;
	private float value;

	protected FloatControl(Type type, float minimum, float maximum, float initial) {
		super(type);
		this.minimum = minimum;
		this.maximum = maximum;
		this.value = initial;
	}

	public float getMinimum() {
		return this.minimum;
	}

	public float getMaximum() {
		return this.maximum;
	}

	public float getValue() {
		return this.value;
	}

	public void setValue(float v) {
		if (v < this.minimum || v > this.maximum) {
			throw new IllegalArgumentException("value " + v + " outside " + this.minimum + ".." + this.maximum);
		}
		this.value = v;
		this.changed(v);
	}

	protected abstract void changed(float v);
}
