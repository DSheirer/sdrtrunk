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

package io.github.dsheirer.jmbe;

import io.github.dsheirer.jmbe.github.GitHub;
import io.github.dsheirer.jmbe.github.Release;
import io.github.dsheirer.jmbe.github.Version;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.util.ThreadPool;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Checks the JMBE repository on GitHub for a release that is newer than the installed JMBE library, shortly after
 * startup and then once a day.  Only releases that match the JMBE API major version are considered.
 */
public class JmbeUpdateMonitor
{
    private static final Logger LOG = LoggerFactory.getLogger(JmbeUpdateMonitor.class);
    private static final long INITIAL_DELAY_SECONDS = 10;
    private static final long INTERVAL_SECONDS = TimeUnit.DAYS.toSeconds(1);

    private final Settings mSettings;
    private final Supplier<Release> mReleaseSupplier;
    private volatile Version mLatestVersion;
    private volatile Runnable mListener;
    private ScheduledFuture<?> mScheduledFuture;

    /**
     * Constructs an instance that checks GitHub.
     * @param settings for the installed JMBE library
     */
    public JmbeUpdateMonitor(Settings settings)
    {
        this(settings, () -> GitHub.getLatestRelease(JmbeCreator.GITHUB_JMBE_RELEASES_URL,
            JmbeCreator.JMBE_API_MAJOR_VERSION));
    }

    /**
     * Constructs an instance.
     * @param settings for the installed JMBE library
     * @param releaseSupplier for the latest compatible release, or null when it can't be determined
     */
    public JmbeUpdateMonitor(Settings settings, Supplier<Release> releaseSupplier)
    {
        mSettings = settings;
        mReleaseSupplier = releaseSupplier;
    }

    /**
     * Sets the listener to notify, on a background thread, after each successful check.
     */
    public void setListener(Runnable listener)
    {
        mListener = listener;
    }

    /**
     * Starts the periodic check.
     */
    public synchronized void start()
    {
        if(mScheduledFuture == null)
        {
            //The check waits on the network, so it doesn't run on the small scheduled thread pool
            mScheduledFuture = ThreadPool.SCHEDULED.scheduleAtFixedRate(() -> ThreadPool.CACHED.execute(this::check),
                INITIAL_DELAY_SECONDS, INTERVAL_SECONDS, TimeUnit.SECONDS);
        }
    }

    /**
     * Stops the periodic check.
     */
    public synchronized void stop()
    {
        if(mScheduledFuture != null)
        {
            mScheduledFuture.cancel(false);
            mScheduledFuture = null;
        }
    }

    /**
     * Checks for the latest release now, on the calling thread.  A failed check keeps the previous result.
     */
    public void check()
    {
        try
        {
            Release release = mReleaseSupplier.get();

            if(release != null)
            {
                mLatestVersion = release.getVersion();
                Version update = getAvailableUpdate();

                if(update != null)
                {
                    LOG.info("JMBE library update is available - installed [" + getInstalledVersion() +
                        "] latest [" + update + "]");
                }

                Runnable listener = mListener;

                if(listener != null)
                {
                    listener.run();
                }
            }
        }
        catch(Exception e)
        {
            LOG.error("Error checking for a JMBE library update", e);
        }
    }

    /**
     * Version of the installed library, or null when there is no library or its file name doesn't have a version.
     */
    public Version getInstalledVersion()
    {
        return mSettings.getJmbeLibrarySettings().getCurrentVersion();
    }

    /**
     * Version of the latest release when it is newer than the installed library, otherwise null.  Compares against the
     * currently installed library, so the result changes as soon as the user updates it.
     */
    public Version getAvailableUpdate()
    {
        Version latest = mLatestVersion;
        Version installed = getInstalledVersion();
        return latest != null && installed != null && latest.compareTo(installed) > 0 ? latest : null;
    }
}
