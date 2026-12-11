package deathplateau.android;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/**
 * The plugin panel's look, in one place: the desktop sidebar's colours (lostcity.Theme) and the
 * handful of widgets every page is built from. Plain android.widget only, as the rest of the app is.
 */
final class PanelUi {

	// lostcity.Theme, as ARGB.
	static final int BACKGROUND = 0xFF242424;
	static final int DARKER = 0xFF1E1E1E;
	static final int ROW = 0xFF2B2B2B;
	static final int SEPARATOR = 0xFF1A1A1A;
	static final int TEXT = 0xFFD0D0D0;
	static final int TEXT_DIM = 0xFF8A8A8A;
	static final int ACCENT = 0xFFB83228;
	static final int ACCENT_BRIGHT = 0xFFC0392B;
	static final int BORDER = 0xFF3A3A3A;
	static final int SWITCH_OFF = 0xFF555555;
	static final int KNOB = 0xFFDDDDDD;

	final Context context;
	private final float density;

	PanelUi(Context context) {
		this.context = context;
		this.density = context.getResources().getDisplayMetrics().density;
	}

	int dp(float v) {
		return Math.round(v * this.density);
	}

	TextView text(CharSequence s, float sp, int colour, boolean bold) {
		TextView t = new TextView(this.context);
		t.setText(s);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
		t.setTextColor(colour);
		if (bold) {
			t.setTypeface(Typeface.DEFAULT_BOLD);
		}
		return t;
	}

	TextView heading(String s) {
		TextView t = this.text(s, 13, ACCENT_BRIGHT, true);
		t.setPadding(this.dp(4), this.dp(14), this.dp(4), this.dp(6));
		return t;
	}

	TextView dim(CharSequence s) {
		return this.text(s, 12, TEXT_DIM, false);
	}

	/** A flat button in the sidebar's style. */
	Button button(String label, View.OnClickListener click) {
		Button b = new Button(this.context);
		b.setText(label);
		b.setAllCaps(false);
		b.setTextColor(TEXT);
		b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
		b.setMinHeight(this.dp(40));
		b.setMinimumHeight(this.dp(40));
		b.setMinWidth(0);
		b.setMinimumWidth(0);
		b.setPadding(this.dp(12), 0, this.dp(12), 0);
		b.setBackground(this.box(ROW, BORDER));
		b.setOnClickListener(click);
		return b;
	}

	/** A button that shows whether it is the chosen one of a set. */
	Button choice(String label, boolean chosen, View.OnClickListener click) {
		Button b = this.button(label, click);
		if (chosen) {
			b.setBackground(this.box(0xFF4A1F1B, ACCENT));
			b.setTextColor(0xFFFFFFFF);
		}
		return b;
	}

	GradientDrawable box(int fill, int stroke) {
		GradientDrawable g = new GradientDrawable();
		g.setColor(fill);
		g.setCornerRadius(this.dp(6));
		if (stroke != 0) {
			g.setStroke(Math.max(1, this.dp(1)), stroke);
		}
		return g;
	}

	Switch toggle(boolean on, CompoundButton.OnCheckedChangeListener change) {
		Switch s = new Switch(this.context);
		s.setChecked(on);
		int[][] states = { { android.R.attr.state_checked }, {} };
		s.setThumbTintList(new ColorStateList(states, new int[] { ACCENT_BRIGHT, KNOB }));
		s.setTrackTintList(new ColorStateList(states, new int[] { ACCENT, SWITCH_OFF }));
		// Set after the state, so building the row does not count as the player flicking it.
		s.setOnCheckedChangeListener(change);
		return s;
	}

	/** A horizontal row on the row colour: what every list entry sits in. */
	LinearLayout row() {
		LinearLayout r = new LinearLayout(this.context);
		r.setOrientation(LinearLayout.HORIZONTAL);
		r.setGravity(Gravity.CENTER_VERTICAL);
		r.setPadding(this.dp(10), this.dp(8), this.dp(8), this.dp(8));
		r.setBackground(this.box(ROW, 0));
		r.setMinimumHeight(this.dp(48));
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.bottomMargin = this.dp(4);
		r.setLayoutParams(lp);
		return r;
	}

	LinearLayout column() {
		LinearLayout c = new LinearLayout(this.context);
		c.setOrientation(LinearLayout.VERTICAL);
		return c;
	}

	/** A name over a dimmer line of description, taking whatever width the row leaves. */
	LinearLayout labelled(String name, String description) {
		LinearLayout c = this.column();
		c.addView(this.text(name, 14, TEXT, true));
		if (description != null && description.length() > 0) {
			TextView d = this.dim(description);
			d.setMaxLines(3);
			d.setEllipsize(TextUtils.TruncateAt.END);
			c.addView(d);
		}
		c.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
		return c;
	}

	/** A row holding a label and a switch. */
	LinearLayout switchRow(String name, String description, boolean on, CompoundButton.OnCheckedChangeListener change) {
		LinearLayout r = this.row();
		r.addView(this.labelled(name, description));
		Switch s = this.toggle(on, change);
		r.addView(s);
		// A tap anywhere on the row flicks the switch, as a finger expects.
		final Switch target = s;
		r.setOnClickListener(new View.OnClickListener() {

			public void onClick(View v) {
				target.toggle();
			}
		});
		return r;
	}

	EditText field(String text, String hint, boolean number) {
		EditText e = new EditText(this.context);
		e.setText(text);
		e.setHint(hint);
		e.setSingleLine(true);
		e.setTextColor(TEXT);
		e.setHintTextColor(TEXT_DIM);
		e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
		e.setBackground(this.box(DARKER, BORDER));
		e.setPadding(this.dp(10), this.dp(8), this.dp(10), this.dp(8));
		e.setInputType(number ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
			: InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
		e.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
		return e;
	}

	View gap(int dp) {
		View v = new View(this.context);
		v.setLayoutParams(new LinearLayout.LayoutParams(1, this.dp(dp)));
		return v;
	}

	/** A game picture, drawn with hard pixel edges at a whole-number size, as on the desktop. */
	ImageView picture(shim.java.awt.image.BufferedImage image, int sizeDp) {
		ImageView v = new ImageView(this.context);
		Bitmap b = bitmap(image);
		if (b != null) {
			BitmapDrawable d = new BitmapDrawable(this.context.getResources(), b);
			d.setFilterBitmap(false);
			v.setImageDrawable(d);
		}
		v.setScaleType(ImageView.ScaleType.FIT_CENTER);
		v.setLayoutParams(new LinearLayout.LayoutParams(this.dp(sizeDp), this.dp(sizeDp)));
		return v;
	}

	/** The shim's image (the client's BufferedImage on a phone) as an Android bitmap. */
	static Bitmap bitmap(shim.java.awt.image.BufferedImage image) {
		if (image == null) {
			return null;
		}
		int w = image.getWidth();
		int h = image.getHeight();
		if (w <= 0 || h <= 0) {
			return null;
		}
		int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
		return Bitmap.createBitmap(argb, w, h, Bitmap.Config.ARGB_8888);
	}
}
