// SPDX-License-Identifier: GPL-3.0-or-later
package com.rs.db.local;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Map;

/** Holds exclusive ownership of a local world's save directory until shutdown. */
public final class LocalSaveLock implements AutoCloseable {
    private static final Map<Path, LocalSaveLock> OWNERS = new HashMap<>();
    private final Path path;
    private final FileChannel channel;
    private final FileLock lock;

    private LocalSaveLock(Path path, FileChannel channel, FileLock lock) {
        this.path = path;
        this.channel = channel;
        this.lock = lock;
    }

    public static synchronized LocalSaveLock acquire(Path directory) throws IOException {
        Path lockPath = directory.toRealPath().resolve(".world.lock");
        // On POSIX systems, closing any descriptor for a file can release this
        // process's locks on it. Reject duplicates before opening another channel.
        if (OWNERS.containsKey(lockPath))
            throw new IOException("This save directory is already open in this process: " + directory);
        FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        try {
            FileLock lock = channel.tryLock();
            if (lock == null) throw new IOException("This save directory is already open in another game: " + directory);
            LocalSaveLock owner = new LocalSaveLock(lockPath, channel, lock);
            OWNERS.put(lockPath, owner);
            return owner;
        } catch (IOException | RuntimeException | Error error) {
            channel.close();
            if (error instanceof OverlappingFileLockException)
                throw new IOException("This save directory is already open in this process: " + directory, error);
            throw error;
        }
    }

    @Override
    public void close() throws IOException {
        synchronized (LocalSaveLock.class) {
            try {
                try {
                    if (lock.isValid()) lock.release();
                } finally {
                    channel.close();
                }
            } finally {
                OWNERS.remove(path, this);
            }
        }
    }
}
