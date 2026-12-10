package shim.impl;

import java.net.URI;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

/**
 * The few things the shim needs from the running app: opening a web page, the clipboard, and a
 * thread to run Swing's invokeLater work on. GameActivity sets the context once, at start.
 */
public final class Platform {

	private static volatile Context context;
	private static final Handler MAIN = new Handler(Looper.getMainLooper());

	private Platform() {
	}

	public static void init(Context c) {
		context = c.getApplicationContext();
	}

	public static Context context() {
		return context;
	}

	/** Swing's event thread, as far as the client needs one: Android's main thread. */
	public static void post(Runnable r) {
		MAIN.post(r);
	}

	public static boolean onMainThread() {
		return Looper.myLooper() == Looper.getMainLooper();
	}

	public static boolean browse(URI uri) {
		Context c = context;
		if (c == null || uri == null) {
			return false;
		}
		Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(uri.toString()));
		i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		try {
			c.startActivity(i);
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	public static String clipboardText() {
		Context c = context;
		if (c == null) {
			return null;
		}
		final String[] out = new String[1];
		Runnable read = new Runnable() {

			public void run() {
				ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
				if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
					CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(context);
					out[0] = t == null ? null : t.toString();
				}
			}
		};
		runOnMain(read);
		return out[0];
	}

	public static void setClipboardText(final String text) {
		if (context == null) {
			return;
		}
		post(new Runnable() {

			public void run() {
				ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
				if (cm != null) {
					cm.setPrimaryClip(ClipData.newPlainText("Death Plateau", text));
				}
			}
		});
	}

	/** Runs r on the main thread and waits for it (at most a second). */
	private static void runOnMain(final Runnable r) {
		if (onMainThread()) {
			r.run();
			return;
		}
		final Object done = new Object();
		final boolean[] finished = new boolean[1];
		post(new Runnable() {

			public void run() {
				try {
					r.run();
				} finally {
					synchronized (done) {
						finished[0] = true;
						done.notifyAll();
					}
				}
			}
		});
		synchronized (done) {
			long until = System.currentTimeMillis() + 1000;
			while (!finished[0]) {
				long left = until - System.currentTimeMillis();
				if (left <= 0) {
					return;
				}
				try {
					done.wait(left);
				} catch (InterruptedException e) {
					return;
				}
			}
		}
	}
}
