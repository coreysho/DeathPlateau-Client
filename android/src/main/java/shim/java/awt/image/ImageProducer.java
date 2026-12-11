package shim.java.awt.image;

/** java.awt.image.ImageProducer: what PixMap is. */
public interface ImageProducer {

	void addConsumer(ImageConsumer ic);

	boolean isConsumer(ImageConsumer ic);

	void removeConsumer(ImageConsumer ic);

	void startProduction(ImageConsumer ic);

	void requestTopDownLeftRightResend(ImageConsumer ic);
}
