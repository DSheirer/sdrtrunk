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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * D_NEIGHBOURING_CELL: list of adjacent (neighbour) cells.  Octet 1 is the CCR_CONFIG with the number of adjacent cells
 * in the low nibble, octet 2 the CCR_PARAM, then 3 octets per cell: BN_NB (4 bits), CHANNEL_ID (12 bits) and
 * ADJACENT_PARAM (8 bits).  Optional elements may follow the cells (PAS 0001-3-2 4.4.59): CELL_ID_LIST with the
 * 12-bit CELL_ID of each adjacent cell, in the order of the cells, and ADJACENT_BN_LIST with the 12-bit CELL_BN of
 * each base network that a BN_NB value of 1 - 15 refers to.
 */
public class NeighbouringCell extends Tsdu
{
    private static final IntField CCR_NUMBER = IntField.length4(12);
    private static final IntField CCR_PARAM = IntField.length8(16);
    private static final int CELLS_OFFSET = 24;
    private static final int CELL_LENGTH = 24;
    private List<String> mCellIds;
    private List<String> mAdjacentBaseNetworks;

    /**
     * Constructs an instance
     */
    public NeighbouringCell(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Number of adjacent cells, limited to the cells contained in the message
     */
    public int getCellCount()
    {
        return Math.min(getIntSafe(CCR_NUMBER), Math.max(0, (getMessage().size() - CELLS_OFFSET) / CELL_LENGTH));
    }

    public int getCcrParameter()
    {
        return getIntSafe(CCR_PARAM);
    }

    /**
     * Indicates if the adjacent cell belongs to the same base network as the current cell: the BN bit of the
     * ADJACENT_PARAM (PAS 0001-3-2 5.3.6), which applies when BN_NB is 0.
     */
    public boolean isSameBaseNetwork(int index)
    {
        return (getAdjacentParameter(index) & 0x80) != 0;
    }

    /**
     * Indicates if the adjacent cell belongs to the same location area as the current cell: the LOC bit of the
     * ADJACENT_PARAM.
     */
    public boolean isSameLocationArea(int index)
    {
        return (getAdjacentParameter(index) & 0x40) != 0;
    }

    /**
     * Indicates if the adjacent cell is an experimental cell: the EXP bit of the ADJACENT_PARAM.
     */
    public boolean isExperimental(int index)
    {
        return (getAdjacentParameter(index) & 0x10) != 0;
    }

    /**
     * Minimum receive level for access to the adjacent cell: the RXLEV_ACCESS of the ADJACENT_PARAM.
     */
    public int getRxLevelAccess(int index)
    {
        return getAdjacentParameter(index) & 0x0F;
    }

    /**
     * Description of the base network of the adjacent cell.  BN_NB (PAS 0001-3-2 5.3.10) is an index in the adjacent
     * BN list (1 - 15), or 0 when the BN bit of the ADJACENT_PARAM indicates the same or a different base network.
     * @param currentBaseNetwork of the current cell, or -1 when not known
     */
    public String getBaseNetworkDescription(int index, int currentBaseNetwork)
    {
        int bnNumber = getBnNumber(index);

        if(bnNumber > 0)
        {
            List<String> baseNetworks = getAdjacentBaseNetworks();
            return bnNumber <= baseNetworks.size() ? baseNetworks.get(bnNumber - 1) :
                "ADJACENT BN LIST #" + bnNumber;
        }

        if(isSameBaseNetwork(index))
        {
            return currentBaseNetwork >= 0 ? "SAME (" + currentBaseNetwork + ")" : "SAME";
        }

        return "DIFFERENT";
    }

    /**
     * Cell identifier of the adjacent cell from the optional CELL_ID_LIST, or null when the message doesn't have it.
     */
    public String getCellId(int index)
    {
        List<String> cellIds = getCellIds();
        return index < cellIds.size() ? cellIds.get(index) : null;
    }

    /**
     * Cell identifiers of the optional CELL_ID_LIST, in the order of the adjacent cells
     */
    public List<String> getCellIds()
    {
        decodeOptionalElements();
        return mCellIds;
    }

    /**
     * Base networks of the optional ADJACENT_BN_LIST, where BN_NB value n refers to entry n
     */
    public List<String> getAdjacentBaseNetworks()
    {
        decodeOptionalElements();
        return mAdjacentBaseNetworks;
    }

    private void decodeOptionalElements()
    {
        if(mCellIds != null)
        {
            return;
        }

        List<String> cellIds = new ArrayList<>();
        List<String> baseNetworks = new ArrayList<>();
        List<TsduLayout.DecodedField> fields = new ArrayList<>();
        TsduLayout.decodeOptionalElements(getMessage(), CELLS_OFFSET + getCellCount() * CELL_LENGTH, fields);

        for(TsduLayout.DecodedField field : fields)
        {
            switch(field.label())
            {
                case "CELL" -> cellIds.add(field.value());
                case "ADJACENT BN" -> baseNetworks.add(field.value());
                default -> {}
            }
        }

        mAdjacentBaseNetworks = baseNetworks;
        mCellIds = cellIds;
    }

    /**
     * Adjacent cell BN_NB: index in the adjacent BN list (1 - 15), or 0 when the ADJACENT_PARAM BN bit applies.
     */
    public int getBnNumber(int index)
    {
        int offset = CELLS_OFFSET + index * CELL_LENGTH;
        return getMessage().getInt(offset, offset + 3);
    }

    /**
     * Adjacent cell control channel identifier
     */
    public int getChannelId(int index)
    {
        int offset = CELLS_OFFSET + index * CELL_LENGTH + 4;
        return getMessage().getInt(offset, offset + 11);
    }

    /**
     * Adjacent cell parameters
     */
    public int getAdjacentParameter(int index)
    {
        int offset = CELLS_OFFSET + index * CELL_LENGTH + 16;
        return getMessage().getInt(offset, offset + 7);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        int count = getCellCount();
        sb.append(" CELLS:").append(count);

        for(int x = 0; x < count; x++)
        {
            sb.append(" [CHANNEL:").append(getChannelId(x));

            if(getCellId(x) != null)
            {
                sb.append(" CELL:").append(getCellId(x));
            }

            sb.append(" BN:").append(getBaseNetworkDescription(x, -1))
                .append(" LOC AREA:").append(isSameLocationArea(x) ? "SAME" : "DIFFERENT");

            if(isExperimental(x))
            {
                sb.append(" EXPERIMENTAL");
            }

            sb.append(" RXLEV ACCESS:").append(getRxLevelAccess(x)).append("]");
        }

        return sb.toString();
    }
}
