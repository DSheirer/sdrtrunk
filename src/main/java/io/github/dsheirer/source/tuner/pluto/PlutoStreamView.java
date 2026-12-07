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

package io.github.dsheirer.source.tuner.pluto;

import io.github.dsheirer.util.ThreadPool;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.util.Duration;

/**
 * Live view of a PlutoSDR's sample stream over USB, refreshed once a second while it's shown: the USB data rate
 * against what USB 2.0 sustains, the delivered sample rate, and the samples dropped when the Pluto's buffer overflowed.
 */
public class PlutoStreamView
{
    private static final String WARNING_STYLE = "-fx-text-fill: #d9443a; -fx-font-weight: bold;";
    private static final String OK_STYLE = "-fx-text-fill: #3a9d43;";
    private static final long RECENT_OVERFLOW_MILLISECONDS = 10_000;
    private final ProgressBar mLoadBar = new ProgressBar(0);
    private final Label mLoadLabel = new Label();
    private final Label mRateLabel = new Label();
    private final Label mDropsLabel = new Label();
    private final Label mGainLabel = new Label();
    private final Timeline mTimeline;
    private final java.util.function.Supplier<PlutoStreamStatistics> mStatistics;
    private final java.util.function.Supplier<String> mGain;
    private final AtomicBoolean mGainReading = new AtomicBoolean();

    /**
     * Constructs an instance
     * @param statistics source, read on the JavaFX thread
     * @param gain text of the current receiver gain(s), or null when it isn't shown.  Read on a background thread,
     * since it reads the device over USB.
     */
    public PlutoStreamView(java.util.function.Supplier<PlutoStreamStatistics> statistics,
                           java.util.function.Supplier<String> gain)
    {
        mStatistics = statistics;
        mGain = gain;
        mLoadBar.setMaxWidth(Double.MAX_VALUE);
        mLoadBar.setTooltip(new Tooltip("USB data rate as a share of what USB 2.0 sustains (about 32 MB/s).  Near " +
                "100%, the Pluto drops samples: lower the sample rate or use one port."));
        mDropsLabel.setTooltip(new Tooltip("Times the Pluto's buffer overflowed and samples were lost, because the " +
                "computer or USB link didn't keep up"));
        mTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> update()));
        mTimeline.setCycleCount(Timeline.INDEFINITE);
    }

    /**
     * Row with the USB load bar and its text
     */
    public Node getLoadRow()
    {
        HBox box = new HBox(8, mLoadBar, mLoadLabel);
        HBox.setHgrow(mLoadBar, Priority.ALWAYS);
        //Refresh only while the editor is on screen
        box.sceneProperty().addListener((observable, oldScene, scene) -> {
            if(scene != null)
            {
                update();
                mTimeline.play();
            }
            else
            {
                mTimeline.stop();
            }
        });
        return box;
    }

    public Label getRateLabel()
    {
        return mRateLabel;
    }

    public Label getDropsLabel()
    {
        return mDropsLabel;
    }

    public Label getGainLabel()
    {
        return mGainLabel;
    }

    /**
     * Reads the current gain off the JavaFX thread, which mustn't wait on USB or on the tuner controller's lock, and
     * shows it when it arrives.  A read that is still running is not repeated.
     */
    private void updateGain()
    {
        if(mGain == null || !mGainReading.compareAndSet(false, true))
        {
            return;
        }

        ThreadPool.CACHED.execute(() -> {
            String gain = null;

            try
            {
                gain = mGain.get();
            }
            catch(RuntimeException e)
            {
                //Shown as blank: the tuner may be stopping
            }
            finally
            {
                String text = gain != null ? gain : "";
                Platform.runLater(() -> {
                    mGainLabel.setText(text);
                    mGainReading.set(false);
                });
            }
        });
    }

    /**
     * Refreshes the labels.
     */
    public void update()
    {
        PlutoStreamStatistics stats = mStatistics.get();

        updateGain();

        if(stats == null || !stats.streaming())
        {
            mLoadBar.setProgress(0);
            mLoadLabel.setText("not streaming");
            mRateLabel.setText("Samples stream when a channel or the spectrum uses the tuner");
            mDropsLabel.setText(stats != null && stats.overflows() > 0 ? stats.overflows() + " overflow(s)" : "");
            mDropsLabel.setStyle("");
            return;
        }

        mLoadBar.setProgress(Math.min(1.0, stats.usbLoad()));
        mLoadLabel.setText(String.format("%.1f MB/s  (%.0f%%)", stats.bytesPerSecond() / 1e6, stats.usbLoad() * 100));
        mRateLabel.setText(String.format("%.4f of %.4f MHz%s - %d port%s, %.1f MB/s needed", stats.sampleRate() / 1e6,
                stats.expectedSampleRate() / 1e6, stats.rateRatio() > 0 && stats.rateRatio() < 0.99 ? " - SHORT" : "",
                stats.receivers(), stats.receivers() == 1 ? "" : "s", stats.expectedBytesPerSecond() / 1e6));
        mRateLabel.setStyle(stats.rateRatio() > 0 && stats.rateRatio() < 0.99 ? WARNING_STYLE : "");

        if(!stats.overflowDetection())
        {
            mDropsLabel.setText("Overflow detection isn't available on this Pluto" +
                    (stats.timeouts() > 0 ? " - " + stats.timeouts() + " timeout(s)" : ""));
            mDropsLabel.setStyle("");
        }
        else if(stats.overflows() == 0)
        {
            mDropsLabel.setText("No drops");
            mDropsLabel.setStyle(OK_STYLE);
        }
        else
        {
            long seconds = stats.millisecondsSinceOverflow() / 1000;
            mDropsLabel.setText(stats.overflows() + " overflow(s), " + stats.overflowsLastSecond() + " in the last " +
                    "second - last " + (seconds < 1 ? "just now" : seconds + " s ago"));
            mDropsLabel.setStyle(stats.millisecondsSinceOverflow() < RECENT_OVERFLOW_MILLISECONDS ? WARNING_STYLE : "");
        }
    }
}
