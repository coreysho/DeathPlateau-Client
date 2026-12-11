package jagex2.client.plugin.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;

import javax.swing.Icon;

/**
 * The sidebar's icons, painted rather than loaded.
 *
 * WHY NOT IMAGE FILES. The client's art all lives in the cache as Jagex sprites, and the sidebar
 * is Swing, outside that entirely. Adding png files would mean a second art pipeline, something to
 * keep in sync with the jar, and a licence question about where the art came from. Four shapes
 * drawn with Graphics2D cost about a hundred lines, scale to any size, and recolour on hover for
 * free.
 */
public final class Icons {

	private Icons() {
	}

	/** Base for the icons below: sizes itself, antialiases, and paints in whatever colour it is given. */
	private abstract static class Vector implements Icon {

		final int size;
		final Color colour;

		Vector(int size, Color colour) {
			this.size = size;
			this.colour = colour;
		}

		public int getIconWidth() {
			return this.size;
		}

		public int getIconHeight() {
			return this.size;
		}

		public void paintIcon(Component component, Graphics graphics, int x, int y) {
			Graphics2D g = (Graphics2D) graphics.create();
			try {
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
				g.translate(x, y);
				g.setColor(this.colour);
				this.draw(g, this.size);
			} finally {
				g.dispose();
			}
		}

		abstract void draw(Graphics2D g, int size);
	}

	/** The cog on each row, and the sidebar's own settings tab. */
	public static Icon gear(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				double centre = s / 2.0;
				double outer = s * 0.46;
				double inner = s * 0.30;
				// Eight teeth, drawn as spokes rather than a path: at 14 pixels across, a proper
				// gear outline turns to mush and this reads as a cog at any size.
				g.setStroke(new BasicStroke(Math.max(1.5f, s * 0.13f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				for (int i = 0; i < 8; i++) {
					double angle = Math.PI * i / 4.0;
					g.drawLine((int) Math.round(centre + Math.cos(angle) * inner * 0.75),
						(int) Math.round(centre + Math.sin(angle) * inner * 0.75),
						(int) Math.round(centre + Math.cos(angle) * outer),
						(int) Math.round(centre + Math.sin(angle) * outer));
				}
				g.setStroke(new BasicStroke(Math.max(1.5f, s * 0.14f)));
				double ring = inner * 1.15;
				g.draw(new Ellipse2D.Double(centre - ring, centre - ring, ring * 2, ring * 2));
			}
		};
	}

	/** The sidebar's plugin tab, matching the wrench RuneLite uses for the same thing. */
	public static Icon wrench(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(2f, s * 0.17f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				// The shaft, running from the bottom left up to the head.
				g.drawLine((int) (s * 0.26), (int) (s * 0.74), (int) (s * 0.60), (int) (s * 0.40));
				// The head: an arc with a bite taken out of the top right, which is what makes it
				// a spanner rather than a key. The gap has to face away from the shaft or the two
				// read as one closed loop.
				int d = (int) (s * 0.46);
				g.drawArc((int) (s * 0.48), (int) (s * 0.06), d, d, 75, 290);
			}
		};
	}

	/** Back, on the config page. */
	public static Icon back(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(2f, s * 0.15f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				int midY = s / 2;
				g.drawLine((int) (s * 0.22), midY, (int) (s * 0.78), midY);
				g.drawLine((int) (s * 0.22), midY, (int) (s * 0.46), (int) (midY - s * 0.24));
				g.drawLine((int) (s * 0.22), midY, (int) (s * 0.46), (int) (midY + s * 0.24));
			}
		};
	}

	/** The magnifier in the search box. */
	public static Icon search(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.5f, s * 0.13f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				double d = s * 0.52;
				g.draw(new Ellipse2D.Double(s * 0.12, s * 0.12, d, d));
				g.drawLine((int) (s * 0.62), (int) (s * 0.62), (int) (s * 0.86), (int) (s * 0.86));
			}
		};
	}

	/** The hub tab: an arrow into a tray, which is what "install from somewhere else" looks like. */
	public static Icon download(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(2f, s * 0.14f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				// The shaft.
				g.drawLine(s / 2, (int) (s * 0.14), s / 2, (int) (s * 0.56));
				// The head, as a filled triangle: two strokes read as a blob at tab size.
				Path2D head = new Path2D.Double();
				head.moveTo(s * 0.28, s * 0.48);
				head.lineTo(s * 0.72, s * 0.48);
				head.lineTo(s / 2.0, s * 0.74);
				head.closePath();
				g.fill(head);
				// The tray it lands in.
				g.drawLine((int) (s * 0.18), (int) (s * 0.84), (int) (s * 0.82), (int) (s * 0.84));
			}
		};
	}

	/** A pile of coins, for a page about loot on the floor. */
	/**
	 * A drawstring sack, for loot.
	 *
	 * NOT A PILE OF COINS, deliberately: the ground items page already wears that one, and
	 * IconsTest refuses two pages the same icon - which is how this got drawn rather than
	 * shipping a rail with two identical rows on it.
	 */
	public static Icon bag(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.4f, s * 0.09f)));
				// Sides that flare OUT and a wide, nearly flat bottom. A round body on a long
				// neck is a flask, which is what the first version of this looked like.
				Path2D.Double body = new Path2D.Double();
				body.moveTo(s * 0.38, s * 0.32);
				body.curveTo(s * 0.10, s * 0.46, s * 0.02, s * 0.78, s * 0.10, s * 0.90);
				body.lineTo(s * 0.90, s * 0.90);
				body.curveTo(s * 0.98, s * 0.78, s * 0.90, s * 0.46, s * 0.62, s * 0.32);
				g.draw(body);
				// A SHORT gathered top, and a tie wider than it, so the tie reads as the knot
				// rather than as the shoulders of a bottle.
				Path2D.Double neck = new Path2D.Double();
				neck.moveTo(s * 0.42, s * 0.32);
				neck.lineTo(s * 0.46, s * 0.10);
				neck.moveTo(s * 0.58, s * 0.32);
				neck.lineTo(s * 0.54, s * 0.10);
				neck.moveTo(s * 0.24, s * 0.32);
				neck.lineTo(s * 0.76, s * 0.32);
				g.draw(neck);
			}
		};
	}

	/** A seedling: one stem and two leaves, for the farming page. */
	public static Icon sprout(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.4f, s * 0.09f)));
				Path2D.Double stem = new Path2D.Double();
				stem.moveTo(s * 0.50, s * 0.94);
				stem.lineTo(s * 0.50, s * 0.26);
				g.draw(stem);
				// Two leaves at DIFFERENT heights. Level with each other the whole thing reads
				// as a goblet at tab size.
				Path2D.Double left = new Path2D.Double();
				left.moveTo(s * 0.50, s * 0.66);
				left.curveTo(s * 0.18, s * 0.66, s * 0.08, s * 0.50, s * 0.12, s * 0.36);
				left.curveTo(s * 0.34, s * 0.38, s * 0.48, s * 0.50, s * 0.50, s * 0.66);
				g.draw(left);
				Path2D.Double right = new Path2D.Double();
				right.moveTo(s * 0.50, s * 0.48);
				right.curveTo(s * 0.80, s * 0.48, s * 0.90, s * 0.32, s * 0.88, s * 0.18);
				right.curveTo(s * 0.66, s * 0.20, s * 0.52, s * 0.32, s * 0.50, s * 0.48);
				g.draw(right);
			}
		};
	}

	/** A skull, for the slayer page. */
	public static Icon skull(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.2f, s * 0.07f)));
				// The cranium: wider than it is tall, and flat across the brow, or it reads as
				// an egg. Drawn filled so the two eyes can be punched out of it in the
				// background colour, which is what makes a skull a skull at tab size.
				Path2D.Double head = new Path2D.Double();
				head.moveTo(s * 0.12, s * 0.52);
				head.curveTo(s * 0.12, s * 0.12, s * 0.88, s * 0.12, s * 0.88, s * 0.52);
				head.curveTo(s * 0.88, s * 0.70, s * 0.70, s * 0.74, s * 0.70, s * 0.74);
				head.lineTo(s * 0.30, s * 0.74);
				head.curveTo(s * 0.30, s * 0.74, s * 0.12, s * 0.70, s * 0.12, s * 0.52);
				head.closePath();
				g.fill(head);
				// The jaw: three short teeth under it, so the shape is not a plain dome.
				g.fill(new java.awt.geom.Rectangle2D.Double(s * 0.34, s * 0.74, s * 0.10, s * 0.16));
				g.fill(new java.awt.geom.Rectangle2D.Double(s * 0.46, s * 0.74, s * 0.10, s * 0.16));
				g.fill(new java.awt.geom.Rectangle2D.Double(s * 0.58, s * 0.74, s * 0.10, s * 0.16));
				// The eyes, cut back out. CLEAR rather than a colour: the rail paints this over
				// whatever the row behind it is, and a black pair of holes would be a black pair
				// of holes on a dark panel.
				g.setComposite(java.awt.AlphaComposite.Clear);
				g.fill(new Ellipse2D.Double(s * 0.24, s * 0.36, s * 0.22, s * 0.24));
				g.fill(new Ellipse2D.Double(s * 0.54, s * 0.36, s * 0.22, s * 0.24));
				g.setComposite(java.awt.AlphaComposite.SrcOver);
			}
		};
	}

	/**
	 * A rolled scroll, for the clue page.
	 *
	 * NOT THE PLAIN LIST ICON, which the clue page asked for first and which IconsTest let
	 * through: the list icon is also what an UNKNOWN name falls back to, so any plugin that
	 * ever asked for an icon this set has not got would have been indistinguishable from the
	 * clues. The test cannot see that - a fallback is not a plugin asking - so the answer is
	 * not to take the fallback for anything.
	 */
	public static Icon scroll(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.3f, s * 0.08f)));
				// The sheet, inset either side so the two rolls read as thicker than it.
				g.draw(new java.awt.geom.Rectangle2D.Double(s * 0.26, s * 0.18, s * 0.48, s * 0.64));
				// The rolls, top and bottom, drawn as filled bars rather than outlines - at tab
				// size an outlined roll is three lines in a row and reads as writing.
				g.fill(new java.awt.geom.RoundRectangle2D.Double(
					s * 0.12, s * 0.10, s * 0.76, s * 0.16, s * 0.10, s * 0.10));
				g.fill(new java.awt.geom.RoundRectangle2D.Double(
					s * 0.12, s * 0.74, s * 0.76, s * 0.16, s * 0.10, s * 0.10));
				// Two short lines of writing between them.
				g.setStroke(new BasicStroke(Math.max(1.0f, s * 0.06f)));
				Path2D.Double writing = new Path2D.Double();
				writing.moveTo(s * 0.36, s * 0.40);
				writing.lineTo(s * 0.64, s * 0.40);
				writing.moveTo(s * 0.36, s * 0.56);
				writing.lineTo(s * 0.58, s * 0.56);
				g.draw(writing);
			}
		};
	}

	public static Icon coins(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.4f, s * 0.09f)));
				double d = s * 0.46;
				// Two behind and one in front, offset, so it reads as a pile. One circle at tab
				// size is a dot, and three in a row is a chart.
				g.draw(new Ellipse2D.Double(s * 0.04, s - d - s * 0.06, d, d));
				g.draw(new Ellipse2D.Double(s - d - s * 0.04, s - d - s * 0.16, d, d));
				g.fill(new Ellipse2D.Double((s - d) / 2.0, s * 0.08, d, d));
			}
		};
	}

	/** A bell, for a page that is about being told something. */
	public static Icon bell(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				Path2D body = new Path2D.Double();
				body.moveTo(s * 0.16, s * 0.70);
				body.curveTo(s * 0.30, s * 0.60, s * 0.26, s * 0.40, s * 0.31, s * 0.30);
				body.curveTo(s * 0.37, s * 0.14, s * 0.63, s * 0.14, s * 0.69, s * 0.30);
				body.curveTo(s * 0.74, s * 0.40, s * 0.70, s * 0.60, s * 0.84, s * 0.70);
				body.closePath();
				g.fill(body);
				// The clapper, detached, which is what stops it reading as a plain dome.
				g.fill(new Ellipse2D.Double(s * 0.41, s * 0.76, s * 0.18, s * 0.18));
			}
		};
	}

	/** Reload, on the plugin list's header. */
	/**
	 * The icon a plugin's rail page asked for, by name.
	 *
	 * A SMALL FIXED SET, and a plain one for anything it does not know. A plugin names an icon
	 * rather than shipping one so that a jar from the hub cannot put arbitrary artwork into the
	 * client's furniture, and so the rail reads as one set of icons rather than as a row of
	 * everybody's. Adding to the set is adding a case here.
	 */
	public static final String[] KNOWN = { "chart", "coins", "bag", "sprout", "skull", "scroll", "bell", "wrench", "download", "move", "refresh", "pin", "list", "trophy", "trend", "ring", "note", "marker", "calc", "star" };

	/**
	 * Whether the set has an icon of this name, which is what stops two pages wearing the same
	 * one by accident.
	 *
	 * An unknown name falls through to the plain list icon, silently - and two plugins that both
	 * fell through got the SAME icon, so the rail had three identical rows of bars on it and the
	 * only way to tell the pages apart was to click them. Nothing failed; it just could not be
	 * read. IconsTest reads the names straight out of the plugins and checks them against this.
	 */
	public static boolean isKnown(String name) {
		for (int i = 0; i < KNOWN.length; i++) {
			if (KNOWN[i].equals(name)) {
				return true;
			}
		}
		return false;
	}

	public static Icon named(String name, int size, Color colour) {
		if ("chart".equals(name)) {
			return chart(size, colour);
		}
		if ("coins".equals(name)) {
			return coins(size, colour);
		}
		if ("bag".equals(name)) {
			return bag(size, colour);
		}
		if ("sprout".equals(name)) {
			return sprout(size, colour);
		}
		if ("skull".equals(name)) {
			return skull(size, colour);
		}
		if ("scroll".equals(name)) {
			return scroll(size, colour);
		}
		if ("bell".equals(name)) {
			return bell(size, colour);
		}
		if ("wrench".equals(name)) {
			return wrench(size, colour);
		}
		if ("download".equals(name)) {
			return download(size, colour);
		}
		if ("move".equals(name)) {
			return move(size, colour);
		}
		if ("refresh".equals(name)) {
			return refresh(size, colour);
		}
		if ("pin".equals(name)) {
			return pin(size, colour);
		}
		if ("trophy".equals(name)) {
			return trophy(size, colour);
		}
		if ("trend".equals(name)) {
			return trend(size, colour);
		}
		if ("ring".equals(name)) {
			return ring(size, colour);
		}
		if ("note".equals(name)) {
			return note(size, colour); // Notes (level 18)
		}
		if ("marker".equals(name)) {
			return marker(size, colour); // Screen markers (level 27)
		}
		if ("calc".equals(name)) {
			return calc(size, colour); // Skill calculator (level 30)
		}
		if ("star".equals(name)) {
			return star(size, colour); // Shooting Stars
		}
		return list(size, colour);
	}

	/** A five-pointed star with a short tail behind it: Shooting Stars (level 20). */
	public static Icon star(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				double cx = s * 0.58;
				double cy = s * 0.42;
				double outer = s * 0.38;
				double inner = outer * 0.42;
				Path2D points = new Path2D.Double();
				for (int i = 0; i < 10; i++) {
					double r = i % 2 == 0 ? outer : inner;
					double a = -Math.PI / 2 + i * Math.PI / 5;
					double x = cx + r * Math.cos(a);
					double y = cy + r * Math.sin(a);
					if (i == 0) {
						points.moveTo(x, y);
					} else {
						points.lineTo(x, y);
					}
				}
				points.closePath();
				g.fill(points);
				// The tail, down to the lower left, so it reads as falling rather than as a rating.
				g.setStroke(new BasicStroke(Math.max(1.2f, s * 0.08f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				g.draw(new java.awt.geom.Line2D.Double(s * 0.10, s * 0.90, s * 0.34, s * 0.66));
			}
		};
	}

	/** A box drawn round something, its corners marked: Screen markers. */
	public static Icon marker(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int size) {
				int a = 3;
				int b = size - 4;
				int c = Math.max(3, size / 4);
				g.setStroke(new java.awt.BasicStroke(2f));
				g.drawRect(a, a, b - a, b - a);
				g.fillRect(a - 1, a - 1, c, 2);
				g.fillRect(a - 1, a - 1, 2, c);
				g.fillRect(b - c + 2, b, c, 2);
				g.fillRect(b, b - c + 2, 2, c);
			}
		};
	}

	/** A cup on a stem: the hiscores, as RuneLite marks its own hiscore page. */
	public static Icon trophy(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				// The bowl, flat across the top and rounded underneath.
				g.fill(new java.awt.geom.Arc2D.Double(s * 0.25, s * 0.02, s * 0.50, s * 0.56, 180, 180,
					java.awt.geom.Arc2D.CHORD));
				g.fill(new java.awt.geom.Rectangle2D.Double(s * 0.25, s * 0.18, s * 0.50, s * 0.12));
				// The handles, as open rings either side.
				g.setStroke(new java.awt.BasicStroke(Math.max(1f, s / 14f)));
				g.draw(new Ellipse2D.Double(s * 0.12, s * 0.22, s * 0.18, s * 0.18));
				g.draw(new Ellipse2D.Double(s * 0.70, s * 0.22, s * 0.18, s * 0.18));
				// The stem and the foot.
				g.fill(new java.awt.geom.Rectangle2D.Double(s * 0.45, s * 0.56, s * 0.10, s * 0.18));
				g.fill(new java.awt.geom.Rectangle2D.Double(s * 0.30, s * 0.74, s * 0.40, s * 0.10));
			}
		};
	}

	/** Three rising bars, for a plugin that keeps a count of something. */
	public static Icon chart(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int size) {
				int w = Math.max(2, size / 6);
				int base = size - 3;
				g.fillRect(3, base - size / 3, w, size / 3);
				g.fillRect(3 + w + 2, base - size / 2, w, size / 2);
				g.fillRect(3 + 2 * (w + 2), base - size * 2 / 3, w, size * 2 / 3);
			}
		};
	}

	/** A screen on a stand: the Display page, which is about how big things are drawn on one. */
	public static Icon monitor(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int size) {
				int w = size - 6;
				int h = Math.max(4, (size - 8) * 3 / 4);
				g.drawRect(3, 3, w, h);
				// The stand: a neck in the middle and a foot under it, both centred on the screen
				// so the icon still reads as a monitor at 20px where the outline is all there is.
				int mid = 3 + w / 2;
				g.fillRect(mid - 1, 3 + h, 2, 3);
				g.fillRect(mid - w / 4, 3 + h + 3, w / 2, 1);
			}
		};
	}

	/** A head and shoulders: the settings profiles page, which is about whose settings these are. */
	public static Icon person(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int size) {
				int head = Math.max(4, size / 3);
				int x = (size - head) / 2;
				g.fillOval(x, 3, head, head);
				// Shoulders as the top half of a wider oval, so it still reads at 20px.
				int w = size - 6;
				g.fillArc(3, 3 + head + 1, w, (size - head - 6) * 2, 0, 180);
			}
		};
	}

	/** Three stacked lines: the plain one, for a page that is simply a list of things. */
	public static Icon list(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int size) {
				int gap = size / 4;
				for (int i = 0; i < 3; i++) {
					g.fillRect(3, gap + i * gap - 1, size - 6, 2);
				}
			}
		};
	}

	/**
	 * Four arrows out of a centre: "this thing can be moved", and so also the button that puts
	 * every moved thing back. Distinct from refresh on purpose - the two sit next to each other
	 * in the plugin panel's header, and two arrows-in-a-circle would read as one button twice.
	 */
	public static Icon move(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.2f, s * 0.11f), BasicStroke.CAP_BUTT,
					BasicStroke.JOIN_ROUND));
				int mid = s / 2;
				int reach = (int) Math.round(s * 0.34);
				g.drawLine(mid, mid - reach, mid, mid + reach);
				g.drawLine(mid - reach, mid, mid + reach, mid);
				// Filled heads, for the same reason refresh has one: at 14 pixels a pair of
				// short strokes is indistinguishable from a thicker line.
				double wing = s * 0.15;
				g.fill(head(mid, mid - reach, 0, -1, wing));
				g.fill(head(mid, mid + reach, 0, 1, wing));
				g.fill(head(mid - reach, mid, -1, 0, wing));
				g.fill(head(mid + reach, mid, 1, 0, wing));
			}

			/** An arrow head at x,y pointing along dx,dy. */
			private Path2D head(int x, int y, int dx, int dy, double wing) {
				Path2D path = new Path2D.Double();
				path.moveTo(x + dy * wing, y + dx * wing);
				path.lineTo(x - dy * wing, y - dx * wing);
				path.lineTo(x + dx * wing * 1.4, y + dy * wing * 1.4);
				path.closePath();
				return path;
			}
		};
	}

	/**
	 * A map pin, for a page that is about somewhere to go.
	 *
	 * A RING, A TRIANGLE AND A DOT rather than one teardrop outline: at fourteen pixels a drawn
	 * teardrop's shoulders close up into a blob, and the dot is what stops the whole thing
	 * reading as a balloon.
	 */
	public static Icon pin(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.2f, s * 0.10f), BasicStroke.CAP_ROUND,
					BasicStroke.JOIN_ROUND));
				double r = s * 0.26;
				double cx = s / 2.0;
				double cy = s * 0.34;
				g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
				Path2D tip = new Path2D.Double();
				tip.moveTo(cx - r * 0.62, cy + r * 0.78);
				tip.lineTo(cx + r * 0.62, cy + r * 0.78);
				tip.lineTo(cx, s - s * 0.08);
				tip.closePath();
				g.fill(tip);
				double dot = s * 0.09;
				g.fill(new Ellipse2D.Double(cx - dot, cy - dot, dot * 2, dot * 2));
			}
		};
	}

	public static Icon refresh(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.5f, s * 0.13f), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
				int inset = (int) Math.round(s * 0.20);
				int d = s - inset * 2;
				g.drawArc(inset, inset, d, d, 70, 280);
				// A filled head on the open end, because two short strokes at 14 pixels across
				// just look like a thicker bit of the arc.
				double angle = Math.toRadians(70);
				double cx = inset + d / 2.0 + Math.cos(angle) * d / 2.0;
				double cy = inset + d / 2.0 - Math.sin(angle) * d / 2.0;
				double wing = s * 0.17;
				Path2D head = new Path2D.Double();
				head.moveTo(cx + wing, cy);
				head.lineTo(cx - wing, cy);
				head.lineTo(cx, cy - wing * 1.3);
				head.closePath();
				g.fill(head);
			}
		};
	}
	/**
	 * A line climbing to an arrowhead: the XP tracker, whose page is experience going up. Not
	 * the bars, which are the Skills page's - two pages wearing one icon cannot be told apart.
	 */
	public static Icon trend(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.5f, s * 0.11f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				Path2D line = new Path2D.Double();
				line.moveTo(s * 0.14, s * 0.80);
				line.lineTo(s * 0.38, s * 0.54);
				line.lineTo(s * 0.54, s * 0.66);
				line.lineTo(s * 0.76, s * 0.34);
				g.draw(line);
				// A filled head, as refresh() has: two short strokes at this size read as a smudge.
				Path2D head = new Path2D.Double();
				head.moveTo(s * 0.88, s * 0.16);
				head.lineTo(s * 0.86, s * 0.46);
				head.lineTo(s * 0.62, s * 0.30);
				head.closePath();
				g.fill(head);
				// The ground it climbs from.
				g.fill(new java.awt.geom.Rectangle2D.Double(s * 0.10, s * 0.86, s * 0.80, Math.max(1.0, s * 0.07)));
			}
		};
	}

	/**
	 * A circle of mushroom caps: the fairy ring list. Eight caps round an empty middle, so it
	 * reads as a ring and not as coins, which are stacked discs.
	 */
	public static Icon ring(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				double cx = s * 0.50;
				double cy = s * 0.52;
				double r = s * 0.34;
				double cap = Math.max(2.0, s * 0.19);
				for (int i = 0; i < 8; i++) {
					double a = Math.PI * 2 * i / 8;
					double x = cx + Math.cos(a) * r;
					double y = cy + Math.sin(a) * r;
					// A cap: the top half of a disc, flat underneath, as a mushroom is.
					g.fill(new java.awt.geom.Arc2D.Double(x - cap / 2, y - cap / 2, cap, cap, 0, 180,
						java.awt.geom.Arc2D.CHORD));
					g.fill(new java.awt.geom.Rectangle2D.Double(x - cap * 0.12, y, cap * 0.24, cap * 0.35));
				}
			}
		};
	}

	/**
	 * A sheet of paper with its corner turned down and lines written on it: the Notes page.
	 * Distinct from scroll(), which is rolled at both ends, and from list(), which is bare lines.
	 */
	/** A pocket calculator - a display over a three-by-three keypad - as RuneLite marks its own. */
	public static Icon calc(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.2f, s * 0.08f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				double left = s * 0.22;
				double top = s * 0.08;
				double w = s * 0.56;
				double h = s * 0.84;
				g.draw(new java.awt.geom.RoundRectangle2D.Double(left, top, w, h, s * 0.12, s * 0.12));
				// the display
				g.fill(new java.awt.geom.Rectangle2D.Double(left + s * 0.10, top + s * 0.10, w - s * 0.20, s * 0.16));
				// the keys
				double key = s * 0.09;
				for (int row = 0; row < 3; row++) {
					for (int col = 0; col < 3; col++) {
						double x = left + s * 0.10 + col * (w - s * 0.20 - key) / 2;
						double y = top + s * 0.40 + row * s * 0.14;
						g.fill(new java.awt.geom.Rectangle2D.Double(x, y, key, key));
					}
				}
			}
		};
	}

	public static Icon note(int size, Color colour) {
		return new Vector(size, colour) {

			void draw(Graphics2D g, int s) {
				g.setStroke(new BasicStroke(Math.max(1.2f, s * 0.08f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				double left = s * 0.20;
				double right = s * 0.80;
				double top = s * 0.10;
				double bottom = s * 0.90;
				double fold = s * 0.22;
				Path2D sheet = new Path2D.Double();
				sheet.moveTo(left, top);
				sheet.lineTo(right - fold, top);
				sheet.lineTo(right, top + fold);
				sheet.lineTo(right, bottom);
				sheet.lineTo(left, bottom);
				sheet.closePath();
				g.draw(sheet);
				// the turned-down corner
				Path2D corner = new Path2D.Double();
				corner.moveTo(right - fold, top);
				corner.lineTo(right - fold, top + fold);
				corner.lineTo(right, top + fold);
				g.draw(corner);
				// the writing
				for (int i = 0; i < 3; i++) {
					double y = s * (0.46 + i * 0.14);
					g.draw(new java.awt.geom.Line2D.Double(left + s * 0.12, y, right - s * (i == 2 ? 0.26 : 0.12), y));
				}
			}
		};
	}
}
