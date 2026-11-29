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

package io.github.dsheirer.module.decode.edacs;

/**
 * EDACS Extended Addressing (EA) wideband (9600 baud) control channel decoder.
 */
public class EDACSDecoder extends AbstractEDACSDecoder
{
    private final EDACSSymbolProcessor mSymbolProcessor;

    /**
     * Constructs an instance
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     */
    public EDACSDecoder(boolean esk)
    {
        mSymbolProcessor = new EDACSSymbolProcessor(this, getMessageListener(), esk);
    }

    @Override
    public String getProtocolDescription()
    {
        return "EDACS";
    }

    @Override
    public void process(float[] samples)
    {
        mSymbolProcessor.process(samples);
    }

    @Override
    protected void resetSymbolProcessing()
    {
        mSymbolProcessor.reset();
    }
}
