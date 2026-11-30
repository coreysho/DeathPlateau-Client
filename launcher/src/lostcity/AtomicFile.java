package lostcity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * SAVING A FILE WITHOUT EVER LEAVING IT EMPTY. Opening a file for writing empties it before a byte
 * of the new contents is written, so a client or launcher closed in between - and players close
 * them whenever they like, most often straight after changing something - left an empty file, and
 * whatever it held was gone with nothing said. Saved logins went that way (DeathPlateau-Bugs#131,
 * caught on coreysho/DeathPlateau-Client#55).
 *
 * Here the new contents are written whole to a file beside the old one and then moved over it, so
 * the file is replaced whole or not at all. A kill between the two leaves the old file as it was
 * and a ".tmp" beside it, which the next save writes again.
 *
 * In the launcher's package because the launcher has files to keep too and is built on its own
 * from launcher/src; the client compiles launcher/src as well, so both use this one copy.
 */
public final class AtomicFile {

    private AtomicFile() {
    }

    /**
     * Writes `data` to `target`. `secret` narrows the new file to its owner before anything is
     * written to it, so a token is never briefly readable by others, and syncs it to the disk
     * before the move: those files are written rarely and matter. Everything else is not synced -
     * the move alone is what survives a closed client, and a sync on every save would stall the
     * game thread while a HUD panel is dragged, which saves on every move.
     */
    public static void write(File target, byte[] data, boolean secret) throws IOException {
        File dir = target.getAbsoluteFile().getParentFile();
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("cannot make " + dir);
        }
        File tmp = new File(dir, target.getName() + ".tmp");
        if (secret) {
            // These return false on filesystems without the bits, which is nothing to act on.
            if (!tmp.exists()) {
                tmp.createNewFile();
            }
            tmp.setReadable(false, false);
            tmp.setWritable(false, false);
            tmp.setReadable(true, true);
            tmp.setWritable(true, true);
        }
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            out.write(data);
            out.flush();
            if (secret) {
                out.getFD().sync();
            }
        } finally {
            out.close();
        }
        replace(tmp, target);
    }

    /** Moves `tmp` over `target`, atomically where the filesystem allows it. */
    public static void replace(File tmp, File target) throws IOException {
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException notHere) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
