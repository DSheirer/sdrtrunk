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

import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.gain.GainLadder;

/**
 * Manual gain of one PlutoSDR receiver as a gain ladder for the gain optimizer.  Each step is 1 dB, from 0 dB to the
 * maximum that the AD9363 allows at the current frequency, so the step number is the gain in dB.
 *
 * The ladder keeps the receiver that it was created for, so that a change of the receive ports can't restore one
 * receiver's gain settings to the other.
 */
class PlutoGainLadder implements GainLadder
{
    private final PlutoTunerController mController;
    private final int mReceiver;
    private PlutoGainMode mSavedGainMode;
    private int mSavedGain;

    /**
     * Constructs an instance
     * @param controller that owns the device
     * @param receiver 0 for RX1, 1 for RX2
     */
    PlutoGainLadder(PlutoTunerController controller, int receiver)
    {
        mController = controller;
        mReceiver = receiver;
    }

    @Override
    public int getStepCount()
    {
        return mController.getMaximumGain() + 1;
    }

    @Override
    public int getStep()
    {
        return Math.clamp(mController.getGain(mReceiver), 0, getStepCount() - 1);
    }

    @Override
    public void setStep(int step) throws SourceException
    {
        mController.setGain(mReceiver, step);
    }

    @Override
    public String getStepLabel(int step)
    {
        return step + " dB";
    }

    @Override
    public void prepare() throws SourceException
    {
        mSavedGainMode = mController.getGainMode(mReceiver);
        mSavedGain = mController.getGain(mReceiver);
        mController.setGainMode(mReceiver, PlutoGainMode.MANUAL);
    }

    @Override
    public void restore() throws SourceException
    {
        mController.setGain(mReceiver, mSavedGain);
        mController.setGainMode(mReceiver, mSavedGainMode);
    }
}
