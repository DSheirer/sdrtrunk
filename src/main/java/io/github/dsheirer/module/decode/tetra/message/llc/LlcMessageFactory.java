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

package io.github.dsheirer.module.decode.tetra.message.llc;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Creates LLC PDUs
 */
public class LlcMessageFactory
{
    private LlcMessageFactory()
    {
    }

    /**
     * Creates the LLC PDU from the TM-SDU
     * @return message or null for a reserved or truncated PDU
     */
    public static LlcMessage create(CorrectedBinaryMessage message, TetraContext context)
    {
        if(message.size() < 4)
        {
            return null;
        }

        int type = message.getInt(0, 3);

        return switch(type)
        {
            case 0, 4 -> new BlAData(message, context);
            case 1, 5 -> new BlData(message, context);
            case 2, 6 -> new BlUData(message, context);
            case 3, 7 -> new BlAck(message, context);
            case 8 -> new AlSetup(message, context);
            case 9 -> message.get(4) ?
                (message.get(5) ? new AlFinalAr(message, context) : new AlFinal(message, context)) :
                (message.get(5) ? new AlDataAr(message, context) : new AlData(message, context));
            case 10 -> message.get(4) ? new AlUFinal(message, context) : new AlUData(message, context);
            case 11 -> message.get(4) ? new AlAck(message, context) : new AlRnr(message, context);
            case 12 -> new AlReconnect(message, context);
            case 13 -> createExtended(message, context);
            case 14 -> createSignalling(message, context);
            case 15 -> new AlDisc(message, context);
            default -> null;
        };
    }

    private static LlcMessage createExtended(CorrectedBinaryMessage message, TetraContext context)
    {
        if(message.size() < 8)
        {
            return null;
        }

        return switch(message.getInt(4, 5))
        {
            case 0 -> message.get(6) ?
                (message.get(7) ? new AlXFinalAr(message, context) : new AlXFinal(message, context)) :
                (message.get(7) ? new AlXDataAr(message, context) : new AlXData(message, context));
            case 1 -> message.get(6) ? new AlXUFinal(message, context) : new AlXUData(message, context);
            case 2 -> message.get(6) ? new AlXAck(message, context) : new AlXRnr(message, context);
            default -> null;
        };
    }

    private static LlcMessage createSignalling(CorrectedBinaryMessage message, TetraContext context)
    {
        if(message.size() < 8)
        {
            return null;
        }

        return switch(message.getInt(4, 7))
        {
            case 0 -> new L2DataPriority(message, context);
            case 1 -> new L2ScheduleSync(message, context);
            case 2 -> new L2LinkFeedbackControl(message, context);
            case 3 -> new L2LinkFeedbackInfo(message, context);
            case 4 -> new L2LinkFeedbackInfoAndResidualDataPriority(message, context);
            default -> null;
        };
    }
}
