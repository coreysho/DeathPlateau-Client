package deathplateau.android;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.HapticFeedbackConstants;
import android.view.KeyCharacterMap;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import shim.java.awt.Component;
import shim.java.awt.event.InputEvent;
import shim.java.awt.event.KeyEvent;
import shim.java.awt.event.MouseEvent;
import shim.java.awt.event.MouseWheelEvent;

/**
 * The surface the game is shown on, and where touches and keys become the mouse and keyboard
 * events the client already understands. The controls are Old School mobile's:
 *
 *   tap                      left click where the finger touched
 *   hold still (450 ms)      right click there: the menu of options
 *   swipe on the game world  turns the camera (the middle button, dragged)
 *   swipe anywhere else      left button held and dragged (moving items, scroll bars)
 *   drag with two fingers    also turns the camera
 *   pinch                    the mouse wheel: zooms
 *
 * "The game world" is decided where the finger comes down (Client.sceneAt): the scene, with no
 * panel, open window or menu over that spot. So dragging an item in the inventory or the bank
 * still moves it, and only a swipe that starts on open ground turns the view.
 *
 * The Shift button makes taps and holds count as made with Shift down; see {@link #setShift}.
 *
 * Keys come from the phone's keyboard (the keyboard button) or a real keyboard if one is plugged in.
 */
final class GameView extends SurfaceView implements SurfaceHolder.Callback {

	private static final long HOLD_MS = 450;
	/** How far (in dp) a finger may wander and still be a tap or a hold, as on the website. */
	private static final float SLOP_DP = 12f;
	/** How much (in dp) the fingers must pinch together or apart for one notch of the wheel. */
	private static final float PINCH_DP = 28f;

	private final Game game;
	private final Handler main = new Handler(Looper.getMainLooper());
	private final float slop;
	private final float pinchStep;

	// One gesture at a time; all of this is touched on the main thread only.
	private static final int IDLE = 0;
	private static final int PENDING = 1; // down, not yet a tap, hold or drag
	private static final int DRAG = 2; // left button held
	private static final int HELD = 3; // the hold fired; the rest of the gesture is ignored
	private static final int CAMERA = 4; // two fingers
	private static final int DONE = 5; // ignore until every finger is up
	private static final int SWIPE = 6; // one finger turning the camera
	private int state = IDLE;
	/** Whether the Shift button is on; see {@link #setShift}. */
	private boolean shift;
	private float downX;
	private float downY;
	private int lastX;
	private int lastY;
	private float pinchFrom;
	/** Whether the finger came down on open game world, so a swipe turns the camera. */
	private boolean onScene;
	/** When the pointer last moved to where a finger came down (SystemClock.uptimeMillis). */
	private long movedAt;
	/** A tap's click waiting for the game to see the pointer first; see {@link #settle()}. */
	private Runnable pendingClick;
	/** Wheel notches sent so far, for PhoneRunTest. */
	int wheelNotches;

	private final Runnable hold = new Runnable() {

		public void run() {
			if (GameView.this.state != PENDING) {
				return;
			}
			GameView.this.state = HELD;
			GameView.this.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
			int x = GameView.this.lastX;
			int y = GameView.this.lastY;
			GameView.this.mouse(MouseEvent.MOUSE_PRESSED, x, y, MouseEvent.BUTTON3, InputEvent.BUTTON3_DOWN_MASK | InputEvent.META_DOWN_MASK);
			GameView.this.mouse(MouseEvent.MOUSE_RELEASED, x, y, MouseEvent.BUTTON3, InputEvent.META_DOWN_MASK);
		}
	};

	GameView(Context context, Game game) {
		super(context);
		this.game = game;
		float density = context.getResources().getDisplayMetrics().density;
		this.slop = SLOP_DP * density;
		this.pinchStep = PINCH_DP * density;
		this.getHolder().addCallback(this);
		this.setFocusable(true);
		this.setFocusableInTouchMode(true);
	}

	// ------------------------------------------------------------------ surface

	public void surfaceCreated(SurfaceHolder holder) {
	}

	public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
		this.game.screen.surface(holder, width, height);
	}

	public void surfaceDestroyed(SurfaceHolder holder) {
		this.game.screen.surfaceGone();
	}

	// ------------------------------------------------------------------ touch

	@Override
	public boolean onTouchEvent(MotionEvent e) {
		Screen s = this.game.screen;
		switch (e.getActionMasked()) {
		case MotionEvent.ACTION_DOWN: {
			// A click still waiting from the last tap goes now, before the pointer leaves it.
			this.flushClick();
			this.state = PENDING;
			this.downX = e.getX();
			this.downY = e.getY();
			this.lastX = s.toLogicalX(this.downX);
			this.lastY = s.toLogicalY(this.downY);
			// The pointer is where the finger is, before anything is pressed: hover text and the
			// press then both see the same spot, as with a mouse.
			this.mouse(MouseEvent.MOUSE_MOVED, this.lastX, this.lastY, MouseEvent.NOBUTTON, 0);
			this.movedAt = SystemClock.uptimeMillis();
			jagex2.client.Client c = this.game.client();
			this.onScene = c != null && c.sceneAt(this.lastX, this.lastY);
			this.main.postDelayed(this.hold, HOLD_MS);
			return true;
		}
		case MotionEvent.ACTION_POINTER_DOWN: {
			this.main.removeCallbacks(this.hold);
			if (this.state == DRAG) {
				this.mouse(MouseEvent.MOUSE_RELEASED, this.lastX, this.lastY, MouseEvent.BUTTON1, 0);
			} else if (this.state == SWIPE) {
				this.endCamera();
			}
			if (e.getPointerCount() == 2 && (this.state == PENDING || this.state == DRAG || this.state == SWIPE)) {
				this.state = CAMERA;
				this.lastX = s.toLogicalX(mid(e, true));
				this.lastY = s.toLogicalY(mid(e, false));
				this.pinchFrom = spread(e);
				this.mouse(MouseEvent.MOUSE_PRESSED, this.lastX, this.lastY, MouseEvent.BUTTON2, InputEvent.BUTTON2_DOWN_MASK);
			} else if (this.state == CAMERA) {
				this.endCamera();
				this.state = DONE;
			} else {
				this.state = DONE;
			}
			return true;
		}
		case MotionEvent.ACTION_MOVE: {
			if (this.state == PENDING) {
				float dx = e.getX() - this.downX;
				float dy = e.getY() - this.downY;
				if (dx * dx + dy * dy <= this.slop * this.slop) {
					return true;
				}
				// Moved too far to be a tap or a hold. On open world the middle button goes down
				// where the finger first touched and the camera turns with it; anywhere else it is
				// the left button, and the rest is a drag.
				this.main.removeCallbacks(this.hold);
				if (this.onScene) {
					this.state = SWIPE;
					this.mouse(MouseEvent.MOUSE_PRESSED, this.lastX, this.lastY, MouseEvent.BUTTON2, InputEvent.BUTTON2_DOWN_MASK);
				} else {
					this.state = DRAG;
					this.mouse(MouseEvent.MOUSE_PRESSED, this.lastX, this.lastY, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK);
				}
			}
			if (this.state == SWIPE) {
				this.lastX = s.toLogicalX(e.getX());
				this.lastY = s.toLogicalY(e.getY());
				this.mouse(MouseEvent.MOUSE_DRAGGED, this.lastX, this.lastY, MouseEvent.NOBUTTON, InputEvent.BUTTON2_DOWN_MASK);
			} else if (this.state == DRAG) {
				this.lastX = s.toLogicalX(e.getX());
				this.lastY = s.toLogicalY(e.getY());
				this.mouse(MouseEvent.MOUSE_DRAGGED, this.lastX, this.lastY, MouseEvent.NOBUTTON, InputEvent.BUTTON1_DOWN_MASK);
			} else if (this.state == CAMERA && e.getPointerCount() >= 2) {
				this.lastX = s.toLogicalX(mid(e, true));
				this.lastY = s.toLogicalY(mid(e, false));
				this.mouse(MouseEvent.MOUSE_DRAGGED, this.lastX, this.lastY, MouseEvent.NOBUTTON, InputEvent.BUTTON2_DOWN_MASK);
				float now = spread(e);
				int notches = (int) ((now - this.pinchFrom) / this.pinchStep);
				if (notches != 0) {
					this.pinchFrom += notches * this.pinchStep;
					// Fingers apart is closer, as on a map; the wheel turned towards you is further.
					this.wheel(-notches);
				}
			}
			return true;
		}
		case MotionEvent.ACTION_POINTER_UP: {
			if (this.state == CAMERA) {
				this.endCamera();
				this.state = DONE;
			}
			return true;
		}
		case MotionEvent.ACTION_UP: {
			this.main.removeCallbacks(this.hold);
			if (this.state == PENDING) {
				final int x = this.lastX;
				final int y = this.lastY;
				this.pendingClick = new Runnable() {

					public void run() {
						if (GameView.this.pendingClick != this) {
							return;
						}
						GameView.this.pendingClick = null;
						GameView.this.mouse(MouseEvent.MOUSE_PRESSED, x, y, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK);
						GameView.this.mouse(MouseEvent.MOUSE_RELEASED, x, y, MouseEvent.BUTTON1, 0);
						GameView.this.mouse(MouseEvent.MOUSE_CLICKED, x, y, MouseEvent.BUTTON1, 0);
					}
				};
				long wait = this.settle() - (SystemClock.uptimeMillis() - this.movedAt);
				if (wait > 0) {
					this.main.postDelayed(this.pendingClick, wait);
				} else {
					this.pendingClick.run();
				}
			} else if (this.state == DRAG) {
				this.mouse(MouseEvent.MOUSE_RELEASED, s.toLogicalX(e.getX()), s.toLogicalY(e.getY()), MouseEvent.BUTTON1, 0);
			} else if (this.state == CAMERA || this.state == SWIPE) {
				this.lastX = s.toLogicalX(e.getX());
				this.lastY = s.toLogicalY(e.getY());
				this.endCamera();
			}
			this.state = IDLE;
			return true;
		}
		case MotionEvent.ACTION_CANCEL: {
			this.main.removeCallbacks(this.hold);
			if (this.state == DRAG) {
				this.mouse(MouseEvent.MOUSE_RELEASED, this.lastX, this.lastY, MouseEvent.BUTTON1, 0);
			} else if (this.state == CAMERA || this.state == SWIPE) {
				this.endCamera();
			}
			this.state = IDLE;
			return true;
		}
		default:
			return true;
		}
	}

	/**
	 * How long the game needs to have seen the pointer before a press there means what is under it.
	 *
	 * A left click does whatever the top row of the menu says, and the game builds that menu from
	 * where the pointer was when it last drew. A mouse is always over a thing before it clicks it;
	 * a finger arrives and presses at once, and a quick tap's move and press can reach the game
	 * between the same two frames. The click then does what was under the PREVIOUS tap, so a quick
	 * tap on a button misses it (PhoneRunTest's instant tap on Accept did, every time). So a tap's
	 * press waits until two
	 * frames have been drawn since the pointer moved: 40 ms at the game's 50 frames a second,
	 * shorter than almost any tap, so it is only ever felt on a phone that is drawing slowly.
	 */
	private long settle() {
		jagex2.client.Client c = this.game.client();
		int fps = c == null ? 50 : Math.max(5, c.fps);
		return Math.min(400, 2 * 1000 / fps + 5);
	}

	/** Sends a tap's waiting click now. */
	private void flushClick() {
		Runnable r = this.pendingClick;
		if (r != null) {
			this.main.removeCallbacks(r);
			r.run();
		}
	}

	private void endCamera() {
		this.mouse(MouseEvent.MOUSE_RELEASED, this.lastX, this.lastY, MouseEvent.BUTTON2, 0);
	}

	private static float mid(MotionEvent e, boolean x) {
		return x ? (e.getX(0) + e.getX(1)) / 2f : (e.getY(0) + e.getY(1)) / 2f;
	}

	private static float spread(MotionEvent e) {
		float dx = e.getX(0) - e.getX(1);
		float dy = e.getY(0) - e.getY(1);
		return (float) Math.sqrt(dx * dx + dy * dy);
	}

	private Component target() {
		return this.game.client();
	}

	private void mouse(int id, int x, int y, int button, int mods) {
		Component c = this.target();
		if (c == null) {
			return;
		}
		if (this.shift) {
			mods |= InputEvent.SHIFT_DOWN_MASK;
		}
		int clicks = id == MouseEvent.MOUSE_MOVED || id == MouseEvent.MOUSE_DRAGGED ? 0 : 1;
		c.shimDispatch(new MouseEvent(c, id, System.currentTimeMillis(), mods, x, y, clicks, button == MouseEvent.BUTTON3, button));
	}

	private void wheel(int notches) {
		Component c = this.target();
		if (c == null) {
			return;
		}
		this.wheelNotches += Math.abs(notches);
		c.shimDispatch(new MouseWheelEvent(c, MouseEvent.MOUSE_WHEEL, System.currentTimeMillis(), this.shift ? InputEvent.SHIFT_DOWN_MASK : 0, this.lastX, this.lastY, 0, false,
			MouseWheelEvent.WHEEL_UNIT_SCROLL, 3, notches));
	}

	// ------------------------------------------------------------------ keys

	/**
	 * Holds Shift down for the player, or lets it go: a finger has no Shift, and the game's
	 * settings menu (left-click swaps, markers), shift-drop and the bank's shift-clicks all need
	 * one. The game is told with the key's own press and release, so nothing in it has to know.
	 *
	 * @return whether Shift is held now; it cannot be before the game has started
	 */
	boolean setShift(boolean on) {
		Component c = this.target();
		if (c == null) {
			return this.shift;
		}
		if (on != this.shift) {
			// A tap still waiting to be sent was made before the button was.
			this.flushClick();
			this.shift = on;
			c.shimDispatch(new KeyEvent(c, on ? KeyEvent.KEY_PRESSED : KeyEvent.KEY_RELEASED, System.currentTimeMillis(),
				on ? InputEvent.SHIFT_DOWN_MASK : 0, KeyEvent.VK_SHIFT, KeyEvent.CHAR_UNDEFINED));
		}
		return this.shift;
	}

	/** A key down and up, as a desktop keyboard gives one press. */
	void key(int code, char ch) {
		Component c = this.target();
		if (c == null) {
			return;
		}
		long now = System.currentTimeMillis();
		c.shimDispatch(new KeyEvent(c, KeyEvent.KEY_PRESSED, now, 0, code, ch));
		if (ch != KeyEvent.CHAR_UNDEFINED) {
			c.shimDispatch(new KeyEvent(c, KeyEvent.KEY_TYPED, now, 0, KeyEvent.VK_UNDEFINED, ch));
		}
		c.shimDispatch(new KeyEvent(c, KeyEvent.KEY_RELEASED, now, 0, code, ch));
	}

	/** One typed character from the phone's keyboard. */
	void type(char ch) {
		if (ch == '\n') {
			this.key(KeyEvent.VK_ENTER, '\n');
		} else if (ch == '\b') {
			this.key(KeyEvent.VK_BACK_SPACE, '\b');
		} else {
			this.key(codeFor(ch), ch);
		}
	}

	/** The key code a desktop would send with this character, so key remapping sees what it expects. */
	static int codeFor(char ch) {
		if (ch >= 'a' && ch <= 'z') {
			return ch - 'a' + 'A';
		}
		if (ch >= 'A' && ch <= 'Z' || ch >= '0' && ch <= '9' || ch == ' ') {
			return ch;
		}
		return KeyEvent.VK_UNDEFINED;
	}

	void showKeyboard(boolean on) {
		InputMethodManager imm = (InputMethodManager) this.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
		if (imm == null) {
			return;
		}
		if (on) {
			this.requestFocus();
			imm.showSoftInput(this, 0);
		} else {
			imm.hideSoftInputFromWindow(this.getWindowToken(), 0);
		}
	}

	@Override
	public boolean onCheckIsTextEditor() {
		return true;
	}

	@Override
	public InputConnection onCreateInputConnection(EditorInfo out) {
		// Plain text with no suggestions and nothing composed: each key arrives as it is pressed,
		// which is how the game's chat box has always taken it.
		out.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
		out.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_SEND;
		return new Keys(this);
	}

	/**
	 * What the phone's keyboard talks to. Some keyboards compose a word and replace it as you type
	 * even when asked not to, so text being composed is followed by difference: backspaces for what
	 * was taken away and keys for what was added, never the whole word again.
	 */
	private static final class Keys extends BaseInputConnection {

		private final GameView view;
		private String composing = "";

		Keys(GameView view) {
			super(view, false);
			this.view = view;
		}

		private void becomes(String next) {
			String was = this.composing;
			int same = 0;
			while (same < was.length() && same < next.length() && was.charAt(same) == next.charAt(same)) {
				same++;
			}
			for (int i = was.length(); i > same; i--) {
				this.view.type('\b');
			}
			for (int i = same; i < next.length(); i++) {
				this.view.type(next.charAt(i));
			}
			this.composing = next;
		}

		@Override
		public boolean commitText(CharSequence text, int newCursorPosition) {
			this.becomes(text.toString());
			this.composing = "";
			return true;
		}

		@Override
		public boolean setComposingText(CharSequence text, int newCursorPosition) {
			this.becomes(text.toString());
			return true;
		}

		@Override
		public boolean finishComposingText() {
			this.composing = "";
			return true;
		}

		@Override
		public boolean deleteSurroundingText(int beforeLength, int afterLength) {
			for (int i = 0; i < beforeLength; i++) {
				this.view.type('\b');
			}
			return true;
		}

		@Override
		public boolean performEditorAction(int action) {
			this.view.type('\n');
			return true;
		}

		@Override
		public boolean sendKeyEvent(android.view.KeyEvent e) {
			// Keyboards send Enter, backspace and sometimes plain letters as key events.
			return this.view.dispatchKeyEvent(e);
		}
	}

	@Override
	public boolean onKeyDown(int keyCode, android.view.KeyEvent e) {
		return this.hardKey(e, KeyEvent.KEY_PRESSED) || super.onKeyDown(keyCode, e);
	}

	@Override
	public boolean onKeyUp(int keyCode, android.view.KeyEvent e) {
		return this.hardKey(e, KeyEvent.KEY_RELEASED) || super.onKeyUp(keyCode, e);
	}

	/** A key from a real keyboard, or a key event from the phone's: pressed and released as it is. */
	private boolean hardKey(android.view.KeyEvent e, int id) {
		int code = awtCode(e.getKeyCode());
		int uc = e.getUnicodeChar(e.getMetaState());
		if (code == KeyEvent.VK_UNDEFINED && (uc == 0 || (uc & KeyCharacterMap.COMBINING_ACCENT) != 0)) {
			return false;
		}
		char ch = uc > 0 ? (char) uc : KeyEvent.CHAR_UNDEFINED;
		if (code == KeyEvent.VK_ENTER) {
			ch = '\n';
		} else if (code == KeyEvent.VK_BACK_SPACE) {
			ch = '\b';
		} else if (code == KeyEvent.VK_UNDEFINED && ch != KeyEvent.CHAR_UNDEFINED) {
			code = codeFor(ch);
		}
		if (code == KeyEvent.VK_SHIFT && this.shift) {
			// The button holds it. Phone keyboards press and let go of Shift around a capital
			// letter, which would otherwise let the button's go while it still shows as on.
			return true;
		}
		Component c = this.target();
		if (c == null) {
			return true;
		}
		int mods = (e.isShiftPressed() ? InputEvent.SHIFT_DOWN_MASK : 0) | (e.isCtrlPressed() ? InputEvent.CTRL_DOWN_MASK : 0)
			| (e.isAltPressed() ? InputEvent.ALT_DOWN_MASK : 0);
		long now = System.currentTimeMillis();
		c.shimDispatch(new KeyEvent(c, id, now, mods, code, ch));
		if (id == KeyEvent.KEY_PRESSED && ch != KeyEvent.CHAR_UNDEFINED) {
			c.shimDispatch(new KeyEvent(c, KeyEvent.KEY_TYPED, now, mods, KeyEvent.VK_UNDEFINED, ch));
		}
		return true;
	}

	/** Android's key codes as AWT's, for the keys the game reads by code. */
	static int awtCode(int k) {
		switch (k) {
		case android.view.KeyEvent.KEYCODE_DPAD_LEFT:
			return KeyEvent.VK_LEFT;
		case android.view.KeyEvent.KEYCODE_DPAD_RIGHT:
			return KeyEvent.VK_RIGHT;
		case android.view.KeyEvent.KEYCODE_DPAD_UP:
			return KeyEvent.VK_UP;
		case android.view.KeyEvent.KEYCODE_DPAD_DOWN:
			return KeyEvent.VK_DOWN;
		case android.view.KeyEvent.KEYCODE_ENTER:
		case android.view.KeyEvent.KEYCODE_NUMPAD_ENTER:
			return KeyEvent.VK_ENTER;
		case android.view.KeyEvent.KEYCODE_DEL:
			return KeyEvent.VK_BACK_SPACE;
		case android.view.KeyEvent.KEYCODE_FORWARD_DEL:
			return KeyEvent.VK_DELETE;
		case android.view.KeyEvent.KEYCODE_TAB:
			return KeyEvent.VK_TAB;
		case android.view.KeyEvent.KEYCODE_ESCAPE:
			return KeyEvent.VK_ESCAPE;
		case android.view.KeyEvent.KEYCODE_SHIFT_LEFT:
		case android.view.KeyEvent.KEYCODE_SHIFT_RIGHT:
			return KeyEvent.VK_SHIFT;
		case android.view.KeyEvent.KEYCODE_CTRL_LEFT:
		case android.view.KeyEvent.KEYCODE_CTRL_RIGHT:
			return KeyEvent.VK_CONTROL;
		case android.view.KeyEvent.KEYCODE_ALT_LEFT:
		case android.view.KeyEvent.KEYCODE_ALT_RIGHT:
			return KeyEvent.VK_ALT;
		case android.view.KeyEvent.KEYCODE_MOVE_HOME:
			return KeyEvent.VK_HOME;
		case android.view.KeyEvent.KEYCODE_MOVE_END:
			return KeyEvent.VK_END;
		case android.view.KeyEvent.KEYCODE_PAGE_UP:
			return KeyEvent.VK_PAGE_UP;
		case android.view.KeyEvent.KEYCODE_PAGE_DOWN:
			return KeyEvent.VK_PAGE_DOWN;
		default:
			if (k >= android.view.KeyEvent.KEYCODE_F1 && k <= android.view.KeyEvent.KEYCODE_F12) {
				return KeyEvent.VK_F1 + (k - android.view.KeyEvent.KEYCODE_F1);
			}
			return KeyEvent.VK_UNDEFINED;
		}
	}
}
