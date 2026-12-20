package jagex2.client.plugin.builtin;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.lang.reflect.Method;
import java.net.SocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;

/**
 * Talks to the Discord app on this computer, for the Discord status plugin.
 *
 * HOW DISCORD LISTENS. A running Discord app opens a local pipe - \\.\pipe\discord-ipc-0 on
 * Windows, a socket called discord-ipc-0 in the temp directory elsewhere, -1 to -9 when 0 is
 * taken - and anything on the same computer may connect to it. Every message both ways is a frame:
 * a little-endian int opcode, a little-endian int length, then that many bytes of JSON. A client
 * says who it is with a HANDSHAKE (opcode 0) naming a Discord application, Discord answers with a
 * READY, and from then on SET_ACTIVITY commands (opcode 1) change what the player's profile shows
 * under "Playing". Nothing goes over the network from here, and nothing needs a login: it is the
 * Discord app that is signed in, and it decides who sees the status.
 *
 * ONE THREAD, AND IT IS NOT THE GAME'S. Opening the pipe, the handshake and every command block
 * until Discord answers, so all of it runs on a daemon thread of its own. The plugin only hands it
 * the activity it wants shown ({@link #show}); the thread connects when Discord is there, sends
 * when the activity has changed, and tries again every {@link #RETRY_MS} when it is not.
 *
 * REQUEST, THEN ANSWER, ON THE SAME THREAD. On Windows the pipe is opened as a plain file, and a
 * file opened that way does its reads and writes one at a time: a read left waiting on another
 * thread would hold every write up behind it. So nothing reads in the background. Each command is
 * written and its answer read straight after it, which is all the protocol needs - Discord only
 * speaks unasked to a client that subscribed to events, and this one never does.
 *
 * DISCORD LIMITS SET_ACTIVITY to five in twenty seconds, so a change is sent at most once every
 * {@link #MIN_GAP_MS}. Walking about changes the place line often; the last one wins. An unchanged
 * status goes again once every {@link #RESEND_MS}, which is how a Discord that quit is noticed.
 *
 * WHERE IT DOES NOT WORK, it does nothing, quietly: no Discord running, a browser or a phone, or a
 * Linux or Mac Java older than 16, which cannot open a local socket (the launcher's own Java is 8,
 * so on those two it is the players who run the jar on a newer Java who see it).
 */
final class DiscordIpc implements Runnable {

	static final int OP_HANDSHAKE = 0;
	static final int OP_FRAME = 1;
	static final int OP_CLOSE = 2;
	static final int OP_PING = 3;
	static final int OP_PONG = 4;

	/** How long between tries while Discord is not there. */
	static final long RETRY_MS = 20000L;

	/** The least time between two SET_ACTIVITY commands: five in twenty seconds is Discord's limit. */
	static final long MIN_GAP_MS = 5000L;

	/**
	 * How often an unchanged status is sent again. Writing is the only way to find out Discord has
	 * gone - a pipe nobody writes to never says it is closed - so without this a Discord restarted
	 * while the player stands still would show nothing until they moved.
	 */
	static final long RESEND_MS = 60000L;

	/** How often the thread looks for a change to send. */
	static final long POLL_MS = 250L;

	/** The biggest frame this will read. Discord's answers are a few kilobytes; more is not Discord. */
	static final int MAX_FRAME = 1 << 20;

	/** One end of a pipe to Discord. */
	interface Connection {
		InputStream in();

		OutputStream out();

		void close();
	}

	/** Opens the pipe numbered {@code index} (0 to 9), or throws when there is none. */
	interface Opener {
		Connection open(int index) throws IOException;
	}

	/** The time, so a test can move it. */
	interface Clock {
		long now();
	}

	static final Clock SYSTEM = new Clock() {
		@Override
		public long now() {
			return System.currentTimeMillis();
		}
	};

	private final String applicationId;
	private final Opener opener;
	private final Clock clock;
	private final long pid;

	/** What the plugin wants shown, as an activity object's JSON; null for nothing. */
	private volatile String wanted;
	private volatile boolean running;
	private Thread thread;

	// The thread's own state from here down.
	private Connection connection;
	private String sent;
	private boolean sentOnce;
	private long nextConnectAt;
	private long lastSendAt = Long.MIN_VALUE / 2;
	private int nonce;

	/** Whether the handshake has been answered and the pipe is still open. Read by tests. */
	volatile boolean ready;
	/** The last thing Discord refused or that went wrong, or null. Read by tests. */
	volatile String lastError;
	/** How many SET_ACTIVITY commands Discord has answered. Read by tests. */
	volatile int answered;

	DiscordIpc(String applicationId, Opener opener, Clock clock) {
		this.applicationId = applicationId;
		this.opener = opener;
		this.clock = clock;
		this.pid = pid();
	}

	DiscordIpc(String applicationId) {
		this(applicationId, platformOpener(), SYSTEM);
	}

	/** Starts the thread. */
	synchronized void start() {
		if (this.running) {
			return;
		}
		this.running = true;
		this.thread = new Thread(this, "discord-status");
		this.thread.setDaemon(true);
		this.thread.start();
	}

	/**
	 * Stops the thread, which clears the status and closes the pipe on its way out. Waits a moment
	 * for that, so a plugin switched off is a status gone, but never long: the game is waiting.
	 */
	void stop() {
		Thread t;
		synchronized (this) {
			this.running = false;
			t = this.thread;
			this.thread = null;
		}
		if (t != null) {
			t.interrupt();
			try {
				t.join(1000L);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/** Asks for this activity to be shown; null clears it. Cheap: the thread does the work. */
	void show(String activityJson) {
		this.wanted = activityJson;
	}

	@Override
	public void run() {
		try {
			while (this.running) {
				this.step();
				try {
					Thread.sleep(POLL_MS);
				} catch (InterruptedException e) {
					break;
				}
			}
		} finally {
			// Off, or the client closing: take the status down rather than leave it saying the
			// player is still out there. (A client that dies outright closes the pipe, and Discord
			// clears it then by itself.)
			Connection c = this.connection;
			if (c != null) {
				try {
					this.command(null);
				} catch (IOException ignored) {
					// Closing anyway.
				}
				this.disconnect();
			}
		}
	}

	/** One look: connect if it is time to, send if there is something new. Package-private for tests. */
	void step() {
		long now = this.clock.now();
		if (this.connection == null) {
			if (now < this.nextConnectAt) {
				return;
			}
			this.nextConnectAt = now + RETRY_MS;
			if (!this.connect()) {
				return;
			}
		}
		String want = this.wanted;
		if (!this.sentOnce && want == null) {
			// A Discord that has been shown nothing has nothing to clear: wait for the first status
			// rather than spending one of the five in twenty seconds on an empty one.
			return;
		}
		if (this.sentOnce && same(want, this.sent) && now - this.lastSendAt < RESEND_MS) {
			return;
		}
		if (now - this.lastSendAt < MIN_GAP_MS) {
			return;
		}
		this.lastSendAt = now;
		try {
			this.command(want);
			this.sent = want;
			this.sentOnce = true;
		} catch (IOException e) {
			this.lastError = "lost: " + e.getMessage();
			this.disconnect();
			// Discord just went: quitting, or restarting. Either way it is not back this instant.
			this.nextConnectAt = now + RETRY_MS;
		}
	}

	/** Finds Discord's pipe and says hello. False, and nothing open, when there is no Discord. */
	private boolean connect() {
		for (int index = 0; index < 10; index++) {
			Connection c;
			try {
				c = this.opener.open(index);
			} catch (IOException | RuntimeException e) {
				continue;
			}
			try {
				write(c.out(), OP_HANDSHAKE, "{\"v\":1,\"client_id\":" + quote(this.applicationId) + "}");
				Frame answer = this.answer(c);
				if (answer.payload.indexOf("\"READY\"") < 0) {
					throw new IOException("no READY: " + answer.payload);
				}
				this.connection = c;
				this.ready = true;
				// A new Discord has seen nothing yet, whatever the last one was shown.
				this.sentOnce = false;
				this.sent = null;
				return true;
			} catch (IOException | RuntimeException e) {
				this.lastError = "handshake: " + e.getMessage();
				c.close();
			}
		}
		return false;
	}

	private void disconnect() {
		Connection c = this.connection;
		this.connection = null;
		this.ready = false;
		if (c != null) {
			c.close();
		}
	}

	/** Sends one SET_ACTIVITY and reads its answer. A refusal is noted, not thrown: the pipe is fine. */
	private void command(String activityJson) throws IOException {
		Connection c = this.connection;
		if (c == null) {
			throw new IOException("not connected");
		}
		write(c.out(), OP_FRAME, setActivity(this.pid, activityJson, Integer.toString(++this.nonce)));
		Frame answer = this.answer(c);
		this.answered++;
		if (answer.payload.indexOf("\"evt\":\"ERROR\"") >= 0) {
			this.lastError = "refused: " + answer.payload;
		}
	}

	/** Reads frames until one that answers: a ping is ponged, a close is the pipe ending. */
	private Frame answer(Connection c) throws IOException {
		while (true) {
			Frame f = read(c.in());
			if (f.op == OP_PING) {
				write(c.out(), OP_PONG, f.payload);
				continue;
			}
			if (f.op == OP_CLOSE) {
				throw new IOException("Discord closed the pipe: " + f.payload);
			}
			return f;
		}
	}

	// ------------------------------------------------------------------ the wire, for tests too

	/** One frame as it came off the pipe. */
	static final class Frame {
		final int op;
		final String payload;

		Frame(int op, String payload) {
			this.op = op;
			this.payload = payload;
		}
	}

	/** A frame's bytes: opcode and length little-endian, then the JSON as UTF-8. */
	static byte[] frame(int op, String json) {
		byte[] body = json.getBytes(StandardCharsets.UTF_8);
		byte[] out = new byte[8 + body.length];
		putIntLE(out, 0, op);
		putIntLE(out, 4, body.length);
		System.arraycopy(body, 0, out, 8, body.length);
		return out;
	}

	static void write(OutputStream out, int op, String json) throws IOException {
		out.write(frame(op, json));
		out.flush();
	}

	static Frame read(InputStream in) throws IOException {
		byte[] head = new byte[8];
		readFully(in, head);
		int op = getIntLE(head, 0);
		int length = getIntLE(head, 4);
		if (length < 0 || length > MAX_FRAME) {
			throw new IOException("a frame of " + length + " bytes is not Discord");
		}
		byte[] body = new byte[length];
		readFully(in, body);
		return new Frame(op, new String(body, StandardCharsets.UTF_8));
	}

	private static void readFully(InputStream in, byte[] into) throws IOException {
		int at = 0;
		while (at < into.length) {
			int n = in.read(into, at, into.length - at);
			if (n < 0) {
				throw new EOFException("the pipe closed");
			}
			at += n;
		}
	}

	static void putIntLE(byte[] b, int at, int v) {
		b[at] = (byte) v;
		b[at + 1] = (byte) (v >>> 8);
		b[at + 2] = (byte) (v >>> 16);
		b[at + 3] = (byte) (v >>> 24);
	}

	static int getIntLE(byte[] b, int at) {
		return (b[at] & 0xFF) | (b[at + 1] & 0xFF) << 8 | (b[at + 2] & 0xFF) << 16 | (b[at + 3] & 0xFF) << 24;
	}

	/** The SET_ACTIVITY command; a null activity clears the status. */
	static String setActivity(long pid, String activityJson, String nonce) {
		return "{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":" + pid + ",\"activity\":"
			+ (activityJson == null ? "null" : activityJson) + "},\"nonce\":" + quote(nonce) + "}";
	}

	/** A JSON string, quotes and all. */
	static String quote(String s) {
		StringBuilder b = new StringBuilder(s.length() + 2).append('"');
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			switch (ch) {
				case '"':
					b.append("\\\"");
					break;
				case '\\':
					b.append("\\\\");
					break;
				case '\n':
					b.append("\\n");
					break;
				case '\r':
					b.append("\\r");
					break;
				case '\t':
					b.append("\\t");
					break;
				default:
					if (ch < 0x20) {
						b.append(String.format("\\u%04x", (int) ch));
					} else {
						b.append(ch);
					}
			}
		}
		return b.append('"').toString();
	}

	private static boolean same(String a, String b) {
		return a == null ? b == null : a.equals(b);
	}

	// ------------------------------------------------------------------ finding the pipe

	/** Windows' named pipe, or a local socket everywhere else. */
	static Opener platformOpener() {
		String os = System.getProperty("os.name", "");
		if (os.toLowerCase().startsWith("windows")) {
			return new Opener() {
				@Override
				public Connection open(int index) throws IOException {
					return pipe("\\\\.\\pipe\\discord-ipc-" + index);
				}
			};
		}
		return new Opener() {
			@Override
			public Connection open(int index) throws IOException {
				IOException last = new IOException("no discord-ipc-" + index);
				for (String dir : socketDirs()) {
					File f = new File(dir, "discord-ipc-" + index);
					if (!f.exists()) {
						continue;
					}
					try {
						return socket(f.getPath());
					} catch (IOException e) {
						last = e;
					}
				}
				throw last;
			}
		};
	}

	/**
	 * Where Discord puts its socket off Windows: the runtime or temp directory, or inside the
	 * Flatpak's or the Snap's own directory under it when Discord was installed that way.
	 */
	static String[] socketDirs() {
		String base = null;
		for (String name : new String[] { "XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP" }) {
			String v = System.getenv(name);
			if (v != null && v.length() > 0) {
				base = v;
				break;
			}
		}
		if (base == null) {
			base = "/tmp";
		}
		return new String[] { base, base + "/app/com.discordapp.Discord", base + "/snap.discord" };
	}

	/** A Windows named pipe, opened the way any file is. */
	static Connection pipe(String path) throws IOException {
		final RandomAccessFile file = new RandomAccessFile(path, "rw");
		final InputStream in = new InputStream() {
			@Override
			public int read() throws IOException {
				return file.read();
			}

			@Override
			public int read(byte[] b, int off, int len) throws IOException {
				return file.read(b, off, len);
			}
		};
		final OutputStream out = new OutputStream() {
			@Override
			public void write(int b) throws IOException {
				file.write(b);
			}

			@Override
			public void write(byte[] b, int off, int len) throws IOException {
				file.write(b, off, len);
			}
		};
		return new Connection() {
			@Override
			public InputStream in() {
				return in;
			}

			@Override
			public OutputStream out() {
				return out;
			}

			@Override
			public void close() {
				try {
					file.close();
				} catch (IOException ignored) {
					// Already gone.
				}
			}
		};
	}

	/**
	 * A local (Unix domain) socket. Java has these from 16, and this client is built for 8, so
	 * they are reached by name: on an older Java it is an IOException like any missing Discord.
	 */
	static Connection socket(String path) throws IOException {
		final SocketChannel channel;
		try {
			Class<?> family = Class.forName("java.net.StandardProtocolFamily");
			Object unix = family.getMethod("valueOf", String.class).invoke(null, "UNIX");
			Class<?> protocolFamily = Class.forName("java.net.ProtocolFamily");
			Method open = SocketChannel.class.getMethod("open", protocolFamily);
			channel = (SocketChannel) open.invoke(null, unix);
			Object address = Class.forName("java.net.UnixDomainSocketAddress").getMethod("of", String.class).invoke(null, path);
			try {
				channel.connect((SocketAddress) address);
			} catch (IOException e) {
				channel.close();
				throw e;
			}
		} catch (IOException e) {
			throw e;
		} catch (Exception e) {
			throw new IOException("this Java cannot open a local socket (" + e + ")");
		}
		final InputStream in = Channels.newInputStream(channel);
		final OutputStream out = Channels.newOutputStream(channel);
		return new Connection() {
			@Override
			public InputStream in() {
				return in;
			}

			@Override
			public OutputStream out() {
				return out;
			}

			@Override
			public void close() {
				try {
					channel.close();
				} catch (IOException ignored) {
					// Already gone.
				}
			}
		};
	}

	/**
	 * This process's id, which Discord ties the status to so it goes when the game does. Found by
	 * name because ProcessHandle is Java 9 and the management classes are not on a phone; 0 when
	 * neither is there.
	 */
	static long pid() {
		try {
			Class<?> handle = Class.forName("java.lang.ProcessHandle");
			Object current = handle.getMethod("current").invoke(null);
			return ((Long) handle.getMethod("pid").invoke(current)).longValue();
		} catch (Throwable ignored) {
			// Java 8.
		}
		try {
			Object runtime = Class.forName("java.lang.management.ManagementFactory").getMethod("getRuntimeMXBean").invoke(null);
			String name = (String) Class.forName("java.lang.management.RuntimeMXBean").getMethod("getName").invoke(runtime);
			int at = name.indexOf('@');
			return Long.parseLong(at > 0 ? name.substring(0, at) : name);
		} catch (Throwable ignored) {
			return 0L;
		}
	}

	/** For tests: everything written to a pipe, as frames. */
	static String describe(byte[] bytes) {
		StringBuilder b = new StringBuilder();
		int at = 0;
		while (at + 8 <= bytes.length) {
			int op = getIntLE(bytes, at);
			int len = getIntLE(bytes, at + 4);
			b.append(op).append(' ').append(new String(bytes, at + 8, len, StandardCharsets.UTF_8)).append('\n');
			at += 8 + len;
		}
		return b.toString();
	}
}
