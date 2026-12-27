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

package io.github.dsheirer.module.survey;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Disk space limit of a survey folder, so that an unattended survey doesn't fill the disk.  The survey measures the
 * folder before starting recordings, starts only the recordings that fit, and stops recordings that are being written
 * when the folder reaches the limit.  The results file always keeps being written: it is small, and it is the
 * survey's record.
 */
public class SurveyDiskBudget
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyDiskBudget.class);
    private static final long BYTES_PER_MB = 1024L * 1024L;

    private final Path mFolder;
    private final long mLimitBytes;
    private volatile long mMeasuredBytes;

    /**
     * Constructs an instance
     * @param folder of the survey
     * @param limitMB most disk space the folder may use, in megabytes, or 0 or less for no limit
     */
    public SurveyDiskBudget(Path folder, int limitMB)
    {
        mFolder = folder;
        mLimitBytes = limitMB > 0 ? limitMB * BYTES_PER_MB : Long.MAX_VALUE;
    }

    /**
     * Limit in bytes, or Long.MAX_VALUE for no limit
     */
    public long getLimitBytes()
    {
        return mLimitBytes;
    }

    /**
     * Measures the space that the folder's files use
     * @return bytes used
     */
    public long measure()
    {
        long total = 0;

        if(Files.isDirectory(mFolder))
        {
            try(Stream<Path> files = Files.walk(mFolder))
            {
                total = files.filter(Files::isRegularFile).mapToLong(file -> {
                    try
                    {
                        return Files.size(file);
                    }
                    catch(IOException e)
                    {
                        return 0;
                    }
                }).sum();
            }
            catch(IOException | RuntimeException e)
            {
                mLog.warn("Unable to measure the survey folder " + mFolder + ": " + e.getMessage());
                total = mMeasuredBytes;
            }
        }

        synchronized(this)
        {
            mMeasuredBytes = total;
        }

        return total;
    }

    /**
     * Counts a file written since the last measurement
     */
    public synchronized void recorded(long bytes)
    {
        mMeasuredBytes += bytes;
    }

    /**
     * Space used at the last measurement
     */
    public long getMeasuredBytes()
    {
        return mMeasuredBytes;
    }

    /**
     * Number of recordings of the size that fit in the space left at the last measurement
     * @param bytesEach expected size of each recording
     */
    public int getRoomFor(long bytesEach)
    {
        if(mLimitBytes == Long.MAX_VALUE)
        {
            return Integer.MAX_VALUE;
        }

        long left = mLimitBytes - mMeasuredBytes;
        return left <= 0 || bytesEach <= 0 ? 0 : (int)Math.min(Integer.MAX_VALUE, left / bytesEach);
    }

    /**
     * Indicates if the folder is at its limit, counting the bytes being written since the last measurement
     * @param pendingBytes being written
     */
    public boolean isFull(long pendingBytes)
    {
        return mMeasuredBytes + pendingBytes >= mLimitBytes;
    }
}
