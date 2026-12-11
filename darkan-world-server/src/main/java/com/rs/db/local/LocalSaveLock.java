// SPDX-License-Identifier: GPL-3.0-or-later
package com.rs.db.local;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Holds exclusive ownership of a local world's save directory until shutdown. */
public final class LocalSaveLock implements AutoCloseable {
    private final FileChannel channel;
    private final FileLock lock;

    private LocalSaveLock(FileChannel channel, FileLock lock) {
        this.channel = channel;
        this.lock = lock;
    }

    public static LocalSaveLock acquire(Path directory) throws IOException {
        Path lockPath = directory.toRealPath().resolve(".world.lock");
        FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        try {
            FileLock lock = channel.tryLock();
            if (lock == null) throw new IOException("This save directory is already open in another game: " + directory);
            return new LocalSaveLock(channel, lock);
        } catch (IOException | RuntimeException | Error error) {
            channel.close();
            if (error instanceof OverlappingFileLockException)
                throw new IOException("This save directory is already open in this process: " + directory, error);
            throw error;
        }
    }

    @Override
    public void close() throws IOException {
        try {
            if (lock.isValid()) lock.release();
        } finally {
            channel.close();
        }
    }
}
