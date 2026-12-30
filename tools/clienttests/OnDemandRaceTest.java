/*
 * A file wanted urgently while it is already arriving in the background.
 *
 * WHY THIS EXISTS. The client fetches models and map files in the background while a player plays,
 * and now and then the game wants one of them at once - somebody walks into view, the world map is
 * opened. If that file was part way in, the client had two entries for it, gave the next part to
 * the new one, found it had never had the first part, and closed the connection. Everything else on
 * its way was lost with it, and for up to four seconds it would not connect again.
 *
 * OnDemandTest reads the source. This runs it: the real OnDemand on its own thread, against a
 * server in here that sends a file a part at a time and stops where it is told, so the clash
 * happens every time rather than when the timing is unlucky. Like the engine's, the server does not
 * start a file again when it is asked for one it is in the middle of (OnDemandThread.enqueue).
 *
 * AND A PART THAT COMES IN PIECES (6). The client used to leave a part unread until all of it was
 * there, and Linux used to hold the rest back until what was there had been read, so each waited for
 * the other until the connection was given up. HeldBack is that, every time.
 */
package jagex2.client;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.RandomAccessFile;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.zip.CRC32;
import java.util.zip.GZIPOutputStream;

import jagex2.io.FileStream;
import jagex2.io.OnDemand;
import jagex2.io.OnDemandRequest;

public class OnDemandRaceTest {

	static final int FILES = 8;
	static final int VERSION = 1;
	static final int WAIT_MS = 8000;

	static int fails;

	static void check(boolean ok, String what) {
		System.out.println((ok ? "  ok   " : "FAIL   ") + what);
		if (!ok) {
			fails++;
		}
	}

	/** The client, with only what OnDemand asks of it. */
	public static class Host extends Client {

		static ServerSocket listening;

		public Socket openSocket(int port) throws IOException {
			return new Socket(InetAddress.getLoopbackAddress(), listening.getLocalPort()) {
				public InputStream getInputStream() throws IOException {
					return new HeldBack(super.getInputStream());
				}
			};
		}
	}

	/** What has arrived, a piece at a time: no more of it until the last piece has been read. */
	static class HeldBack extends InputStream {

		/** How big a piece is, or 0 to hold nothing back. */
		static volatile int piece;

		final InputStream real;
		int left;

		HeldBack(InputStream real) {
			this.real = real;
		}

		public int available() throws IOException {
			if (piece == 0) {
				return this.real.available();
			}
			if (this.left == 0) {
				this.left = Math.min(piece, this.real.available());
			}
			return this.left;
		}

		public int read() throws IOException {
			int b = this.real.read();
			this.left = Math.max(0, this.left - 1);
			return b;
		}

		public int read(byte[] dst, int off, int len) throws IOException {
			int n = this.real.read(dst, off, len);
			this.left = Math.max(0, this.left - Math.max(0, n));
			return n;
		}
	}

	/** The server's end: says what it was asked for, and sends the part it is told to. */
	static class Server implements Runnable {

		final ServerSocket listening;
		/** "file:priority", in the order they came. */
		final List<String> asked = Collections.synchronizedList(new ArrayList<String>());
		volatile int connections;
		volatile Socket socket;
		volatile OutputStream out;

		Server() throws IOException {
			this.listening = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
		}

		public void run() {
			while (true) {
				try {
					Socket s = this.listening.accept();
					DataInputStream in = new DataInputStream(s.getInputStream());
					if (in.readUnsignedByte() != 15) {
						s.close();
						continue;
					}
					s.getOutputStream().write(new byte[8]);
					this.socket = s;
					this.out = s.getOutputStream();
					this.connections++;
					while (true) {
						int archive = in.readUnsignedByte();
						int file = in.readUnsignedShort();
						int priority = in.readUnsignedByte();
						if (archive == 3) {
							this.asked.add(file + ":" + priority);
						}
					}
				} catch (IOException gone) {
					if (this.listening.isClosed()) {
						return;
					}
				}
			}
		}

		void header(int file, int part) throws IOException {
			int size = packed[file].length;
			this.out.write(new byte[] { 3, (byte) (file >> 8), (byte) file, (byte) (size >> 8), (byte) size, (byte) part });
			this.out.flush();
		}

		void body(int file, int part) throws IOException {
			int from = part * 500;
			this.out.write(packed[file], from, Math.min(500, packed[file].length - from));
			this.out.flush();
		}

		void parts(int file, int from, int to) throws IOException {
			for (int part = from; part < to; part++) {
				this.header(file, part);
				this.body(file, part);
			}
		}
	}

	interface Until {
		boolean yes();
	}

	static boolean waitFor(Until what) throws InterruptedException {
		long giveUp = System.currentTimeMillis() + WAIT_MS;
		while (System.currentTimeMillis() < giveUp) {
			if (what.yes()) {
				return true;
			}
			Thread.sleep(2);
		}
		return what.yes();
	}

	static byte[][] plain = new byte[FILES][];
	static byte[][] packed = new byte[FILES][];

	static OnDemand onDemand;
	static Server server;
	/** Everything printed, which is where DevLog's lines go. */
	static ByteArrayOutputStream printed = new ByteArrayOutputStream();

	static int partsOf(int file) {
		return (packed[file].length + 499) / 500;
	}

	static OnDemandRequest arrived() throws InterruptedException {
		final OnDemandRequest[] got = new OnDemandRequest[1];
		waitFor(new Until() {
			public boolean yes() {
				got[0] = onDemand.cycle();
				return got[0] != null;
			}
		});
		return got[0];
	}

	/** Starts a file in the background and waits for the server to be asked for it. */
	static boolean background(final int file) throws InterruptedException {
		onDemand.prefetchPriority(3, (byte) 2, file);
		return askedFor(file + ":0");
	}

	static boolean askedFor(final String what) throws InterruptedException {
		return waitFor(new Until() {
			public boolean yes() {
				return server.asked.contains(what);
			}
		});
	}

	static void isWhole(OnDemandRequest got, int file, String when) {
		check(got != null && got.file == file && got.data != null && Arrays.equals(got.data, plain[file]),
			when + ": the file arrives, every byte of it" + (got == null ? " (nothing came)" : ""));
		check(got != null && got.archive == 3, when + ": and as the one the game asked for, not a background one");
	}

	public static void main(String[] args) {
		PrintStream real = System.out;
		try {
			go(real);
		} catch (Throwable broken) {
			broken.printStackTrace();
			fails++;
		}
		System.setOut(real);
		System.out.println();
		System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
		System.exit(fails == 0 ? 0 : 1);
	}

	static void go(final PrintStream real) throws Exception {
		System.setOut(new PrintStream(new OutputStream() {
			public void write(int b) {
				real.write(b);
				printed.write(b);
			}
		}, true));

		Random random = new Random(377);
		int[] crcs = new int[FILES];
		int[] versions = new int[FILES];
		for (int i = 0; i < FILES; i++) {
			// Noise, so that it does not pack down to a single part.
			plain[i] = new byte[2600 + i * 10];
			random.nextBytes(plain[i]);
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			GZIPOutputStream zip = new GZIPOutputStream(out);
			zip.write(plain[i]);
			zip.close();
			CRC32 crc = new CRC32();
			crc.update(out.toByteArray());
			crcs[i] = (int) crc.getValue();
			versions[i] = VERSION;
			out.write(VERSION >> 8);
			out.write(VERSION);
			packed[i] = out.toByteArray();
		}

		server = new Server();
		Host.listening = server.listening;
		Thread serving = new Thread(server);
		serving.setDaemon(true);
		serving.start();

		java.lang.reflect.Field unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
		unsafe.setAccessible(true);
		Host app = (Host) ((sun.misc.Unsafe) unsafe.get(null)).allocateInstance(Host.class);
		app.ingame = true;
		app.fileStreams = new FileStream[5];
		RandomAccessFile store = new RandomAccessFile(new File("store.dat"), "rw");
		for (int i = 0; i < 5; i++) {
			app.fileStreams[i] = new FileStream(i + 1, 600000, store, new RandomAccessFile(new File("store.idx" + i), "rw"));
		}
		onDemand = new OnDemand();
		onDemand.app = app;
		for (int archive = 0; archive < 4; archive++) {
			onDemand.crcs[archive] = crcs;
			onDemand.versions[archive] = versions;
			onDemand.priorities[archive] = new byte[FILES];
		}
		Thread fetching = new Thread(onDemand);
		fetching.setDaemon(true);
		fetching.start();

		System.out.println("1. wanted when two of its parts are already here");
		check(background(1), "the file is asked for in the background");
		server.parts(1, 0, 2);
		check(waitFor(new Until() {
			public boolean yes() {
				OnDemandRequest at = onDemand.current;
				return at != null && at.file == 1 && at.data != null && onDemand.partAvailable == 0;
			}
		}), "its first parts are in");
		onDemand.request(3, 1);
		check(askedFor("1:2"), "then the game wants it at once");
		server.parts(1, 2, partsOf(1));
		isWhole(arrived(), 1, "part way in");
		check(server.connections == 1, "part way in: on the same connection (" + server.connections + " opened)");

		System.out.println();
		System.out.println("2. wanted between the last part's header and its bytes, which is what finishes it");
		check(background(2), "the file is asked for in the background");
		final int last = partsOf(2) - 1;
		server.parts(2, 0, last);
		server.header(2, last);
		check(waitFor(new Until() {
			public boolean yes() {
				return onDemand.current != null && onDemand.current.file == 2 && onDemand.partOffset == last * 500 && onDemand.partAvailable > 0;
			}
		}), "a header is in and its bytes are not");
		onDemand.request(3, 2);
		check(askedFor("2:2"), "then the game wants it at once");
		server.body(2, last);
		isWhole(arrived(), 2, "between the two");

		System.out.println();
		System.out.println("3. wanted when none of it is here yet");
		check(background(3), "the file is asked for in the background");
		onDemand.request(3, 3);
		check(askedFor("3:2"), "then the game wants it at once, and the server is told");
		server.parts(3, 0, partsOf(3));
		isWhole(arrived(), 3, "not started");

		System.out.println();
		System.out.println("4. nothing is left over, and nothing else was disturbed");
		check(onDemand.pending.head() == null, "no second entry is waiting for a file that has come");
		check(onDemand.remaining() == 0, "and the game is waiting for nothing");
		check(background(4), "a file nobody is in a hurry for");
		server.parts(4, 0, partsOf(4));
		OnDemandRequest quiet = arrived();
		check(quiet != null && quiet.file == 4 && quiet.archive == 93 && Arrays.equals(quiet.data, plain[4]), "still arrives as a background one");
		check(server.connections == 1, "all of it on one connection (" + server.connections + " opened)");
		check(printed.toString().indexOf("[DOWNLOAD]") < 0, "and nothing was logged, because nothing went wrong");

		System.out.println();
		System.out.println("5. a connection that does go is said once, with why, and so is getting it back");
		onDemand.request(3, 5);
		check(askedFor("5:2"), "a file is wanted");
		// The one thing the client cannot make sense of: the middle of a file it has no start of.
		server.parts(5, 2, 3);
		check(waitFor(new Until() {
			public boolean yes() {
				return server.connections == 2;
			}
		}), "it connects again by itself");
		server.asked.clear();
		check(askedFor("5:2"), "and asks again");
		server.parts(5, 0, partsOf(5));
		isWhole(arrived(), 5, "after a lost connection");
		String log = printed.toString();
		check(log.indexOf("[DOWNLOAD] connection lost: missing start of file, reading | 1 files wanted now") >= 0, "the log says it was lost, why, and what was waiting");
		check(log.indexOf("[DOWNLOAD] connection lost") == log.lastIndexOf("[DOWNLOAD] connection lost"), "once");
		check(log.indexOf("[DOWNLOAD] connected again after ") >= 0, "and that it came back");

		System.out.println();
		System.out.println("6. no more comes until what is here has been read");
		int before = server.connections;
		HeldBack.piece = 706;
		onDemand.request(3, 6);
		check(askedFor("6:2"), "a file is wanted, and arrives cut 200 bytes into a part");
		server.parts(6, 0, partsOf(6));
		isWhole(arrived(), 6, "cut inside a part");
		HeldBack.piece = 509;
		onDemand.request(3, 7);
		check(askedFor("7:2"), "another, cut three bytes into a header");
		server.parts(7, 0, partsOf(7));
		isWhole(arrived(), 7, "cut inside a header");
		HeldBack.piece = 0;
		check(background(0), "and one in the background");
		server.parts(0, 0, 1);
		server.header(0, 1);
		server.out.write(packed[0], 500, 200);
		server.out.flush();
		check(waitFor(new Until() {
			public boolean yes() {
				return onDemand.current != null && onDemand.current.file == 0 && onDemand.partAvailable == 300;
			}
		}), "200 bytes of a part are taken without the other 300");
		onDemand.request(3, 0);
		check(askedFor("0:2"), "then the game wants it at once");
		server.out.write(packed[0], 700, 300);
		server.out.flush();
		server.parts(0, 2, partsOf(0));
		isWhole(arrived(), 0, "taken over inside a part");
		check(server.connections == before, "all of it on the connection there was (" + (server.connections - before) + " more opened)");
	}
}
