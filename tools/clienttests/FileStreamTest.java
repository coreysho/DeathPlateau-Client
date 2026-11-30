// A CACHE SIGNLINK KEEPS IS ONE THE CLIENT CAN SEEK ALL THE WAY THROUGH (DeathPlateau-Bugs#141).
//
// FileStream.method328 refused any position past 60MB - "Badseek", a one second sleep, and then the
// 60MB mark instead of where it was asked - while signlink had been changed to keep a cache up to
// 512MB. So once a player's main_file_cache.dat passed 60MB, every sector past it stalled the client
// for a second and was read from, or written over, the wrong place.
//
// This writes real files into a scratch cache that is already past 60MB (a sparse file, so it costs
// no disk) through the client's own FileStream, and asks of each:
//
//   - it reads back byte for byte;
//   - its sectors are where the sector numbers say, not piled up on one mark;
//   - nothing printed "Badseek", and nothing stalled for the second a Badseek sleeps;
//
// at just past the old 60MB, near signlink's limit, and past that limit by what a session can add.
// Then that a file which grows when it is rewritten keeps its chain there too, and that a position
// no cache can hold is still refused the old way.
//
// Run by tools/clienttests/run_filestreamtest.py.
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

import jagex2.io.FileStream;
import sign.signlink;

public class FileStreamTest {

	static int ok;
	static int bad;
	static final PrintStream OUT = System.out;
	static final ByteArrayOutputStream SEEN = new ByteArrayOutputStream();
	static final long OLD_CAP = 62914560L;
	static final long MB = 1048576L;

	public static void main(String[] args) throws Exception {
		File dir = Files.createTempDirectory("dp-filestream").toFile();
		try {
			run(dir);
		} finally {
			for (File f : dir.listFiles()) {
				f.delete();
			}
			dir.delete();
		}
		OUT.println();
		OUT.println(ok + " ok, " + bad + " failed");
		System.exit(bad == 0 ? 0 : 1);
	}

	static void run(File dir) throws Exception {
		// Every Badseek line comes out of System.out, so it is caught here and looked for after each step.
		System.setOut(new PrintStream(SEEN, true));

		OUT.println("1. the seek cap and signlink's limit agree");
		check(FileStream.MAX_SEEK > 0, "the seek cap is a positive position", "MAX_SEEK=" + FileStream.MAX_SEEK);
		check(FileStream.MAX_SEEK >= signlink.CACHE_LIMIT, "a cache as big as signlink keeps can be seeked to its end",
			"MAX_SEEK=" + FileStream.MAX_SEEK + " CACHE_LIMIT=" + signlink.CACHE_LIMIT);

		OUT.println("2. files written past 60MB read back, from where they were written");
		// Just past the old cap; near signlink's limit, which a cache may be at when the client starts;
		// and past that limit by more than a whole download of today's game (about 31MB), which is the
		// most one session can add before the next startup check.
		long[] starts = { OLD_CAP + 4 * MB, signlink.CACHE_LIMIT - 2 * MB, signlink.CACHE_LIMIT + 40 * MB };
		String[] names = { "just past 60MB", "near the 512MB limit", "past the limit by a session's growth" };
		Random rnd = new Random(349);
		for (int i = 0; i < starts.length; i++) {
			File dat = new File(dir, "main_file_cache" + i + ".dat");
			File idx = new File(dir, "main_file_cache" + i + ".idx0");
			try (RandomAccessFile d = new RandomAccessFile(dat, "rw"); RandomAccessFile x = new RandomAccessFile(idx, "rw")) {
				d.setLength(starts[i] / 520L * 520L);
				FileStream fs = new FileStream(2, 600000, d, x);
				// Several files of several sectors each: a single-sector file comes back right even
				// when every seek goes to the same wrong mark, because the read goes there too.
				byte[][] data = new byte[4][];
				long[] first = new long[4];
				for (int f = 0; f < data.length; f++) {
					data[f] = new byte[512 * (3 + f) + 77];
					rnd.nextBytes(data[f]);
					first[f] = (d.length() + 519L) / 520L;
					String step = names[i] + ", file " + f;
					long t0 = System.nanoTime();
					boolean wrote = fs.write(data[f].length, data[f], 40 + f);
					byte[] back = fs.read(40 + f);
					long ms = (System.nanoTime() - t0) / 1000000L;
					check(wrote, step + ": the write says it was saved", "");
					check(back != null && Arrays.equals(back, data[f]), step + ": it reads back byte for byte",
						back == null ? "read returned null" : "read returned " + back.length + " bytes, not the " + data[f].length + " written");
					check(ms < 900, step + ": no stall (a Badseek sleeps a whole second)", ms + "ms");
					checkNoBadseek(step);
				}
				// Each file's first sector carries its own id and part 0, at sector * 520 - the place the
				// sector number says - and the file ends past where it started.
				for (int f = 0; f < data.length; f++) {
					byte[] head = new byte[8];
					d.seek(first[f] * 520L);
					d.readFully(head);
					int file = ((head[0] & 0xFF) << 8) | (head[1] & 0xFF);
					int part = ((head[2] & 0xFF) << 8) | (head[3] & 0xFF);
					int store = head[7] & 0xFF;
					check(file == 40 + f && part == 0 && store == 2, names[i] + ", file " + f + ": its first sector is at sector " + first[f]
						+ " (" + (first[f] * 520L / MB) + "MB), where the index points",
						"found file " + file + " part " + part + " store " + store + " there");
				}
				check(d.length() > starts[i], names[i] + ": the cache grew where it was written",
					"length " + d.length() + " vs start " + starts[i]);

				// A file rewritten longer keeps its old chain and appends - the overwrite path, which
				// reads the old sector headers before it writes, so it seeks past 60MB too.
				String step = names[i] + ", file 0 rewritten longer";
				byte[] longer = new byte[data[0].length + 512 * 4];
				rnd.nextBytes(longer);
				long t0 = System.nanoTime();
				boolean wrote = fs.write(longer.length, longer, 40);
				byte[] back = fs.read(40);
				long ms = (System.nanoTime() - t0) / 1000000L;
				check(wrote && back != null && Arrays.equals(back, longer), step + ": it reads back byte for byte",
					back == null ? "read returned null" : "read returned " + back.length + " bytes");
				byte[] other = fs.read(41);
				check(other != null && Arrays.equals(other, data[1]), step + ": the file after it is untouched", "");
				check(ms < 900, step + ": no stall", ms + "ms");
				checkNoBadseek(step);
			}
		}

		OUT.println("3. a position no cache can hold is still refused");
		try (RandomAccessFile d = new RandomAccessFile(new File(dir, "refuse.dat"), "rw");
		     RandomAccessFile x = new RandomAccessFile(new File(dir, "refuse.idx0"), "rw")) {
			FileStream fs = new FileStream(2, 600000, d, x);
			seek(fs, -520, d);
			check(SEEN.toString().contains("Badseek - pos:-520"), "a negative position (sector * 520 overflowed) says Badseek",
				"printed: " + SEEN.toString().trim());
			check(d.getFilePointer() == FileStream.MAX_SEEK, "and goes to the cap, not past the start of the file",
				"at " + d.getFilePointer());
			SEEN.reset();
			if (FileStream.MAX_SEEK < Integer.MAX_VALUE) {
				seek(fs, FileStream.MAX_SEEK + 1, d);
				check(SEEN.toString().contains("Badseek - pos:" + (FileStream.MAX_SEEK + 1)), "a position past the cap says Badseek",
					"printed: " + SEEN.toString().trim());
				check(d.getFilePointer() == FileStream.MAX_SEEK, "and goes to the cap", "at " + d.getFilePointer());
				SEEN.reset();
			}
			seek(fs, FileStream.MAX_SEEK, d);
			check(SEEN.size() == 0 && d.getFilePointer() == FileStream.MAX_SEEK, "the cap itself is a position like any other",
				"printed: " + SEEN.toString().trim());
			SEEN.reset();
		}
	}

	// A seek that throws is a check that failed, by name - not a crash with nothing said.
	static void seek(FileStream fs, int pos, RandomAccessFile d) {
		try {
			fs.method328(pos, d);
		} catch (java.io.IOException e) {
			check(false, "seeking to " + pos + " is refused by the guard, not thrown out of it", String.valueOf(e));
		}
	}

	static void checkNoBadseek(String step) {
		String seen = SEEN.toString();
		check(!seen.contains("Badseek"), step + ": nothing said Badseek", seen.trim().split("\n")[0]);
		SEEN.reset();
	}

	static void check(boolean pass, String what, String detail) {
		if (pass) {
			ok++;
			OUT.println("  ok    " + what);
		} else {
			bad++;
			OUT.println("FAIL  " + what + (detail.isEmpty() ? "" : " - " + detail));
		}
	}
}
