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

package io.github.dsheirer.module.decode.tetra.message.mle;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.type.MleCellLoad;
import java.util.Arrays;

/**
 * Neighbour cell information for CA element (EN 300 392-2 clause 18.5.17).  Optional values are -1 when not present.
 */
public record NeighbourCell(int cellIdentifier, boolean synchronised, MleCellLoad cellLoad, int mainCarrier,
                            int carrierExtension, int mcc, int mnc, int locationArea, int length)
{
    private static final IntField CELL_IDENTIFIER = IntField.range(0, 4);
    private static final int SYNCHRONISED = 7;
    private static final IntField CELL_LOAD = IntField.range(8, 9);
    private static final IntField MAIN_CARRIER = IntField.range(10, 21);
    //Main carrier extension, MCC, MNC, LA, max MS power, min RX level, subscriber class, BS service details,
    //timeshare information and TDMA frame offset
    private static final int[] OPTIONAL_WIDTHS = {10, 10, 14, 14, 3, 4, 16, 12, 5, 6};

    public static NeighbourCell parse(CorrectedBinaryMessage message, int start)
    {
        int pointer = start + 22;
        int[] values = new int[OPTIONAL_WIDTHS.length];
        Arrays.fill(values, -1);

        if(message.get(pointer++))
        {
            for(int x = 0; x < OPTIONAL_WIDTHS.length; x++)
            {
                if(message.get(pointer++))
                {
                    values[x] = message.getInt(pointer, pointer + OPTIONAL_WIDTHS[x] - 1);
                    pointer += OPTIONAL_WIDTHS[x];
                }
            }
        }

        return new NeighbourCell(message.getInt(CELL_IDENTIFIER, start), message.get(start + SYNCHRONISED),
            MleCellLoad.fromValue(message.getInt(CELL_LOAD, start)), message.getInt(MAIN_CARRIER, start), values[0],
            values[1], values[2], values[3], pointer - start);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append("[CELL:").append(cellIdentifier).append(" CARRIER:").append(mainCarrier).append(" LOAD:")
            .append(cellLoad);

        if(mcc >= 0)
        {
            sb.append(" MCC:").append(mcc);
        }

        if(mnc >= 0)
        {
            sb.append(" MNC:").append(mnc);
        }

        if(locationArea >= 0)
        {
            sb.append(" LA:").append(locationArea);
        }

        return sb.append(']').toString();
    }
}
