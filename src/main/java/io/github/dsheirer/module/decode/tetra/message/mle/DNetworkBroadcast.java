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
import io.github.dsheirer.module.decode.tetra.message.MleMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.MleCellLoad;
import java.util.ArrayList;
import java.util.List;

/**
 * MLE D-NWRK-BROADCAST: serving cell reselection parameters, network time and neighbour cells
 */
public class DNetworkBroadcast extends MleMessage
{
    private static final IntField CELL_RESELECT_PARAMETERS = IntField.range(3, 18);
    private static final IntField CELL_LOAD = IntField.range(19, 20);
    private static final int OPTIONAL_START = 21;

    //Type 2 elements, relative to their start
    private static final IntField NETWORK_TIME = IntField.range(0, 31);
    private static final IntField NEIGHBOUR_COUNT = IntField.range(0, 2);
    private static final IntField[] TYPE_2_FIELDS = {NETWORK_TIME, NEIGHBOUR_COUNT};

    public DNetworkBroadcast(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return OPTIONAL_START;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    @Override
    protected int getType2Width(int index, int offset)
    {
        if(TYPE_2_FIELDS[index] == NETWORK_TIME)
        {
            return NetworkTime.LENGTH;
        }

        //The neighbour cell list follows the count
        int pointer = offset + 3;
        int count = getInt(NEIGHBOUR_COUNT, offset);

        for(int x = 0; x < count && pointer + 23 <= length(); x++)
        {
            pointer += NeighbourCell.parse(getMessage(), pointer).length();
        }

        return pointer - offset;
    }

    public int getCellReselectParameters()
    {
        return getInt(CELL_RESELECT_PARAMETERS);
    }

    public MleCellLoad getCellLoad()
    {
        return MleCellLoad.fromValue(getInt(CELL_LOAD));
    }

    /**
     * Network time, or null
     */
    public NetworkTime getNetworkTime()
    {
        return has(NETWORK_TIME) ? NetworkTime.parse(getMessage(), offset(NETWORK_TIME)) : null;
    }

    public List<NeighbourCell> getNeighbourCells()
    {
        List<NeighbourCell> cells = new ArrayList<>();

        if(has(NEIGHBOUR_COUNT))
        {
            int pointer = offset(NEIGHBOUR_COUNT) + 3;
            int count = optional(NEIGHBOUR_COUNT);

            for(int x = 0; x < count && pointer + 23 <= length(); x++)
            {
                NeighbourCell cell = NeighbourCell.parse(getMessage(), pointer);
                cells.add(cell);
                pointer += cell.length();
            }
        }

        return cells;
    }

    @Override
    public String getPduName()
    {
        return "D-NWRK-BROADCAST";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" CELL LOAD:").append(getCellLoad());
        NetworkTime time = getNetworkTime();

        if(time != null)
        {
            sb.append(' ').append(time);
        }

        List<NeighbourCell> cells = getNeighbourCells();

        if(!cells.isEmpty())
        {
            sb.append(" NEIGHBOURS:");
            cells.forEach(sb::append);
        }
    }
}
