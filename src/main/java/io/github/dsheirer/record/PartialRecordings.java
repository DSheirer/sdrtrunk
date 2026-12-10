/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */
package io.github.dsheirer.record;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Call recordings are written to a partial file, the final file name plus a .part suffix, while the call is in
 * progress, and renamed to the final name when the call completes.  Software that watches the recordings folder for
 * .mp3 or .wav files then only sees completed recordings.
 *
 * Tracks the partial files that are being written in this session, so that the repair of recordings left partial by
 * a previous session (startup, database switch or restore) never renames a file that is still being written.
 */
public final class PartialRecordings
{
    private static final Logger LOGGER = LoggerFactory.getLogger(PartialRecordings.class);
    public static final String SUFFIX = ".part";

    /**
     * Temporary file of the MP3 writer when the final ID3 tag doesn't fit and the file is rewritten at close
     */
    private static final String TEMP_SUFFIX = SUFFIX + ".tmp";

    /**
     * The sweep leaves partial files modified more recently than this: they may be written by another process (a
     * second instance, or the playlist editor started while the application runs) that shares the recordings folder.
     */
    public static final long SWEEP_MINIMUM_AGE_MS = 60_000;
    private static final Set<Path> ACTIVE = ConcurrentHashMap.newKeySet();

    private PartialRecordings()
    {
    }

    /**
     * Partial file path for a final recording path.
     */
    public static Path partialPath(Path finalPath)
    {
        return finalPath.resolveSibling(finalPath.getFileName() + SUFFIX);
    }

    /**
     * Indicates if the path is a partial recording file path.
     */
    public static boolean isPartial(String path)
    {
        return path != null && path.endsWith(SUFFIX);
    }

    /**
     * Final recording path for a partial recording path.
     */
    public static Path finalPath(Path partialPath)
    {
        String name = partialPath.getFileName().toString();

        if(name.endsWith(SUFFIX))
        {
            name = name.substring(0, name.length() - SUFFIX.length());
        }

        return partialPath.resolveSibling(name);
    }

    /**
     * Indicates if a recording file name is taken: the final file or its partial file exists.
     */
    public static boolean isTaken(Path finalPath)
    {
        return Files.exists(finalPath) || Files.exists(partialPath(finalPath));
    }

    /**
     * Registers a partial file that is being written in this session.
     */
    public static void setActive(Path partialPath)
    {
        ACTIVE.add(partialPath.toAbsolutePath().normalize());
    }

    /**
     * Removes a partial file from the files that are being written in this session.
     */
    public static void clearActive(Path partialPath)
    {
        ACTIVE.remove(partialPath.toAbsolutePath().normalize());
    }

    /**
     * Indicates if the partial file is being written in this session.
     */
    public static boolean isActive(Path partialPath)
    {
        return ACTIVE.contains(partialPath.toAbsolutePath().normalize());
    }

    /**
     * Renames a partial file to its final name.  If a file with the final name already exists, a versioned name
     * (_V2, _V3, ...) is used, so that an existing recording is never replaced.
     * @param partialPath to rename
     * @return final path of the recording
     * @throws IOException if the file can't be renamed
     */
    public static Path complete(Path partialPath) throws IOException
    {
        Path target = finalPath(partialPath);
        String name = target.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String extension = dot > 0 ? name.substring(dot) : "";

        for(int version = 2; ; version++)
        {
            if(!Files.exists(target))
            {
                try
                {
                    move(partialPath, target);
                    return target;
                }
                catch(FileAlreadyExistsException e)
                {
                    //Created by something else since the check - try the next version
                }
            }

            if(version > 1000)
            {
                throw new IOException("Unable to find an unused name for recording " + partialPath.getFileName());
            }

            target = partialPath.resolveSibling(base + "_V" + version + extension);
        }
    }

    /**
     * Result of a sweep of orphan partial recordings.
     * @param renamed partial files renamed to their final name
     * @param deleted empty partial files and leftover temporary files deleted
     * @param failed files that couldn't be renamed or deleted
     */
    public record SweepResult(int renamed, int deleted, int failed)
    {
    }

    /**
     * Completes the orphan partial recordings in the recordings folder and its subfolders: partial files that aren't
     * being written in this session and that no call refers to, left when the application stopped before the call's
     * database row was written.  Invoke after the calls of the previous session were marked interrupted, which
     * completes the partial files that calls refer to.
     *
     * A partial file with audio is renamed to its final name, so the audio isn't lost: the recording isn't in the
     * call database.  An empty partial file is deleted, as is a leftover temporary file of the MP3 writer.  Files
     * modified less than the minimum age ago are left alone.
     * @param recordings folder
     * @param minimumAgeMs that a file must not have been modified for
     * @return counts of the files that were renamed, deleted or failed
     */
    public static SweepResult sweep(Path recordings, long minimumAgeMs)
    {
        long modifiedBefore = System.currentTimeMillis() - minimumAgeMs;

        if(recordings == null || !Files.isDirectory(recordings))
        {
            return new SweepResult(0, 0, 0);
        }

        List<Path> partials = new ArrayList<>();
        List<Path> temporaries = new ArrayList<>();

        try
        {
            Files.walkFileTree(recordings, new SimpleFileVisitor<>()
            {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
                {
                    if(attributes.isRegularFile() && attributes.lastModifiedTime().toMillis() <= modifiedBefore)
                    {
                        String name = file.getFileName().toString();

                        if(name.endsWith(SUFFIX))
                        {
                            partials.add(file);
                        }
                        else if(name.endsWith(TEMP_SUFFIX))
                        {
                            temporaries.add(file);
                        }
                    }

                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exception)
                {
                    //Unreadable file or folder - skip it
                    return FileVisitResult.CONTINUE;
                }
            });
        }
        catch(IOException ioe)
        {
            LOGGER.warn("Unable to search the recordings folder for partial recordings - " + ioe.getMessage());
        }

        int renamed = 0;
        int deleted = 0;
        int failed = 0;

        for(Path partial: partials)
        {
            //A recording registers its partial file before creating it, so a file that isn't registered is an orphan
            if(isActive(partial))
            {
                continue;
            }

            try
            {
                if(Files.size(partial) == 0)
                {
                    Files.deleteIfExists(partial);
                    deleted++;
                }
                else
                {
                    complete(partial);
                    renamed++;
                }
            }
            catch(NoSuchFileException nsfe)
            {
                //Completed by its recording since the search
            }
            catch(IOException ioe)
            {
                LOGGER.warn("Unable to complete partial recording [" + partial + "] - " + ioe.getMessage());
                failed++;
            }
        }

        for(Path temporary: temporaries)
        {
            String name = temporary.getFileName().toString();
            Path partial = temporary.resolveSibling(name.substring(0, name.length() - ".tmp".length()));

            if(isActive(partial))
            {
                continue;
            }

            try
            {
                Files.deleteIfExists(temporary);
                deleted++;
            }
            catch(IOException ioe)
            {
                LOGGER.warn("Unable to delete temporary recording file [" + temporary + "] - " + ioe.getMessage());
                failed++;
            }
        }

        return new SweepResult(renamed, deleted, failed);
    }

    /**
     * Renames the file without replacing an existing file.  The rename is atomic where the file system supports it,
     * so a watcher never sees a final name with partial content.
     */
    private static void move(Path source, Path target) throws IOException
    {
        try
        {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);

            //An atomic move may replace an existing file on some platforms - the caller checked that it didn't exist
        }
        catch(AtomicMoveNotSupportedException e)
        {
            Files.move(source, target);
        }
    }
}
