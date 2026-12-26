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

package io.github.dsheirer.source.tuner.gain;

import io.github.dsheirer.source.SourceException;

/**
 * A tuner's manual gain settings as an ordered ladder of steps, from the least gain (step 0) to the most gain.  Each
 * tuner maps its own gain controls onto the ladder, so the gain optimizer works the same way for every tuner.  The
 * steps don't need to be calibrated in dB: the optimizer only relies on each step having more gain than the step
 * below it.
 */
public interface GainLadder
{
    /**
     * Number of steps in the ladder.
     */
    int getStepCount();

    /**
     * Current step, or the closest step to the current manual gain.
     */
    int getStep();

    /**
     * Applies the step's gain to the tuner.
     * @param step from 0 to getStepCount() - 1
     * @throws SourceException if the gain can't be applied
     */
    void setStep(int step) throws SourceException;

    /**
     * Description of the step's gain for display, e.g. "29.7 dB" or "Linearity 14".
     */
    String getStepLabel(int step);

    /**
     * Remembers the current gain settings for restore() and switches the tuner to the manual gain that the ladder
     * controls, turning off any automatic gain control that would change it.
     * @throws SourceException if the tuner can't be switched to manual gain
     */
    void prepare() throws SourceException;

    /**
     * Restores the gain settings that prepare() remembered.
     * @throws SourceException if the settings can't be applied
     */
    void restore() throws SourceException;

    /**
     * Count of overload events that the tuner has reported, for tuners that detect overload in hardware.  The
     * optimizer treats a change in the count during a step's measurement as an overload at that step.
     * @return event count, or 0 for tuners that don't report overload.
     */
    default long getOverloadCount()
    {
        return 0;
    }
}
