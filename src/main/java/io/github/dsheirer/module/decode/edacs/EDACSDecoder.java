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

import io.github.dsheirer.module.decode.edacs.message.EDACSControlMessage;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;

/**
 * EDACS control channel decoder, for Standard, Networked and Extended Addressing (EA) systems, wideband (9600 baud) or
 * narrowband (4800 baud).  Narrowband is decoded with the framing and messages of wideband at half the symbol rate, which
 * has not been tested on a live system.
 */
public class EDACSDecoder extends AbstractEDACSDecoder
{
    private final EDACSMessageFramer mMessageFramer;

    /**
     * Constructs an instance for an Extended Addressing wideband control channel
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     */
    public EDACSDecoder(boolean esk)
    {
        this(Addressing.EXTENDED, SignalRate.WIDEBAND, esk);
    }

    /**
     * Constructs an instance
     * @param addressing of the system
     * @param signalRate of the control channel
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     */
    public EDACSDecoder(Addressing addressing, SignalRate signalRate, boolean esk)
    {
        super(signalRate);
        mMessageFramer = new EDACSMessageFramer(addressing, esk);
        mMessageFramer.setTimestampSupplier(this::getTimestamp);
    }

    @Override
    public String getProtocolDescription()
    {
        return "EDACS";
    }

    @Override
    protected void processSymbol(float symbol)
    {
        EDACSControlMessage message = mMessageFramer.process(symbol);

        if(message != null)
        {
            messageDecoded();
            getMessageListener().receive(message);
        }
    }

    @Override
    protected void resetSymbolProcessing()
    {
        //The framer state does not depend on the sample rate.  A sample rate change interrupts the symbols, which
        //the framer recovers from at the next sync pattern.
    }
}
