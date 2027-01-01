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
package io.github.dsheirer.module.decode.tonealert;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;

/**
 * One station alert tone set: a two-tone page, or a single long tone, with its own alert sound.
 */
public class StationAlertToneSet
{
    public enum Kind
    {
        TWO_TONE("Two-tone"),
        LONG_TONE("Long tone");

        private final String mLabel;

        Kind(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    public static final int DEFAULT_MINIMUM_LONG_MILLISECONDS = 3000;

    private Kind mKind = Kind.TWO_TONE;
    private String mLabel = "";
    private double mToneA;
    private double mToneB;
    private double mLongTone;
    private int mMinimumAMilliseconds = TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS;
    private int mMinimumBMilliseconds = TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS;
    private int mMinimumLongMilliseconds = DEFAULT_MINIMUM_LONG_MILLISECONDS;
    private String mAlertSound = "";

    public StationAlertToneSet()
    {
    }

    /**
     * Copy of this tone set.
     */
    public StationAlertToneSet copy()
    {
        StationAlertToneSet copy = new StationAlertToneSet();
        copy.mKind = mKind;
        copy.mLabel = mLabel;
        copy.mToneA = mToneA;
        copy.mToneB = mToneB;
        copy.mLongTone = mLongTone;
        copy.mMinimumAMilliseconds = mMinimumAMilliseconds;
        copy.mMinimumBMilliseconds = mMinimumBMilliseconds;
        copy.mMinimumLongMilliseconds = mMinimumLongMilliseconds;
        copy.mAlertSound = mAlertSound;
        return copy;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "kind")
    public Kind getKind()
    {
        return mKind;
    }

    public void setKind(Kind kind)
    {
        mKind = kind != null ? kind : Kind.TWO_TONE;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "label")
    public String getLabel()
    {
        return mLabel;
    }

    public void setLabel(String label)
    {
        mLabel = label != null ? label.trim() : "";
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneA")
    public double getToneA()
    {
        return mToneA;
    }

    public void setToneA(double toneA)
    {
        mToneA = toneA;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneB")
    public double getToneB()
    {
        return mToneB;
    }

    public void setToneB(double toneB)
    {
        mToneB = toneB;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "longTone")
    public double getLongTone()
    {
        return mLongTone;
    }

    public void setLongTone(double longTone)
    {
        mLongTone = longTone;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "minimumAMilliseconds")
    public int getMinimumAMilliseconds()
    {
        return mMinimumAMilliseconds;
    }

    public void setMinimumAMilliseconds(int milliseconds)
    {
        mMinimumAMilliseconds = milliseconds > 0 ? milliseconds : TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "minimumBMilliseconds")
    public int getMinimumBMilliseconds()
    {
        return mMinimumBMilliseconds;
    }

    public void setMinimumBMilliseconds(int milliseconds)
    {
        mMinimumBMilliseconds = milliseconds > 0 ? milliseconds : TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "minimumLongMilliseconds")
    public int getMinimumLongMilliseconds()
    {
        return mMinimumLongMilliseconds;
    }

    public void setMinimumLongMilliseconds(int milliseconds)
    {
        mMinimumLongMilliseconds = milliseconds > 0 ? milliseconds : DEFAULT_MINIMUM_LONG_MILLISECONDS;
    }

    /**
     * Alert sound file for this tone set.  Blank uses the station alert sound in Settings.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "alertSound")
    public String getAlertSound()
    {
        return mAlertSound;
    }

    public void setAlertSound(String alertSound)
    {
        mAlertSound = alertSound != null ? alertSound.trim() : "";
    }

    /**
     * Indicates if this tone set has frequencies the detector can use.
     */
    @JsonIgnore
    public boolean isConfigured()
    {
        if(mKind == Kind.LONG_TONE)
        {
            return usable(mLongTone);
        }

        return usable(mToneA) && usable(mToneB);
    }

    /**
     * Description for logs, recordings and the Events tab.
     */
    @JsonIgnore
    public String getDescription()
    {
        String tones = mKind == Kind.LONG_TONE ? "Long tone " + mLongTone + " Hz" :
            "A " + mToneA + " Hz / B " + mToneB + " Hz";
        return mLabel.isBlank() ? tones : mLabel + ": " + tones;
    }

    private static boolean usable(double frequency)
    {
        return frequency > 250 && frequency < 4000;
    }
}
