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
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * Broadcast lists of group communications on the control channel (PAS 0001-3-2):
 *
 * D_GROUP_LIST (4.4.48): REFERENCE_LIST, INDEX_LIST when the REVISION isn't 0, then sections that each start with a
 * TYPE_NB (2-bit type and 6-bit number of entries) and end with the end of list type.  An open channel entry has the
 * COVERAGE_ID, the CALL_PRIORITY and GROUP_ID, and the OCH_PARAMETERS and NEIGHBOURING_CELL bitmap.  A talk-group
 * entry has the COVERAGE_ID, an unused octet, and the TKG_PARAMETERS and NEIGHBOURING_CELL bitmap.  An emergency open
 * channel entry has the CELL_ID.
 *
 * D_GROUP_MASTER (4.4.49): REFERENCE_LIST, then TYPE_NB sections of the COVERAGE_ID, the MASTER_BN_ID and the 12-bit
 * MASTER_BN_NB of each group communication.
 *
 * D_TKG_PRIO_LIST (4.4.77): TKG_PRIO_REVISION, INDEX_LIST and TKG_NB when the revision isn't 0, then the GROUP_ID and
 * COVERAGE_ID of each priority talk-group.
 */
public class GroupListTsdu extends Tsdu
{
    private static final int TYPE_END = 0;
    private static final int TYPE_TALKGROUP = 1;
    private static final int TYPE_EMERGENCY = 2;
    private static final int TYPE_OPEN_CHANNEL = 3;

    /**
     * Group communication of the list
     * @param type label: OPEN CHANNEL, TALKGROUP or EMERGENCY
     * @param details of the entry
     */
    public record Entry(String type, String details)
    {
        @Override
        public String toString()
        {
            return "[" + type + " " + details + "]";
        }
    }

    /**
     * Constructs an instance
     */
    public GroupListTsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress,
                         TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    private int getOctetSafe(int index)
    {
        return index < getOctetCount() ? getOctet(index) : 0;
    }

    /**
     * List revision (REVISION of the REFERENCE_LIST, or TKG_PRIO_REVISION), where 0 means the list is empty.
     */
    public int getRevision()
    {
        return (getOctetSafe(1) >> 5) & 0x07;
    }

    /**
     * Wake-up mode and index of the INDEX_LIST, when present
     */
    private String getIndexList(int octet)
    {
        int value = getOctetSafe(octet);
        String mode = switch(value >> 6)
        {
            case 1 -> "PCH";
            case 2 -> "BITMAP";
            case 3 -> "PCH+BITMAP";
            default -> "NONE";
        };

        return "WAKE UP:" + mode + " INDEX:" + (value & 0x3F);
    }

    /**
     * Entries of the list
     */
    public List<Entry> getEntries()
    {
        List<Entry> entries = new ArrayList<>();

        switch(getTsduType())
        {
            case D_GROUP_LIST -> decodeGroupList(entries);
            case D_GROUP_MASTER -> decodeGroupMaster(entries);
            case D_TKG_PRIO_LIST -> decodePriorityList(entries);
            default -> {}
        }

        return entries;
    }

    private void decodeGroupList(List<Entry> entries)
    {
        if(getRevision() == 0)
        {
            return;
        }

        int octet = 3;

        while(octet < getOctetCount())
        {
            int typeNb = getOctetSafe(octet++);
            int type = typeNb >> 6;
            int number = typeNb & 0x3F;

            if(type == TYPE_END)
            {
                return;
            }

            int length = switch(type)
            {
                case TYPE_OPEN_CHANNEL -> 5;
                case TYPE_TALKGROUP -> 4;
                default -> 2;
            };

            for(int x = 0; x < number && octet + length <= getOctetCount(); x++)
            {
                int offset = octet * 8;

                entries.add(switch(type)
                {
                    case TYPE_OPEN_CHANNEL -> new Entry("OPEN CHANNEL", "COVERAGE:" + getOctet(octet) +
                        " PRIORITY:" + getMessage().getInt(offset + 8, offset + 11) +
                        " GROUP:" + getMessage().getInt(offset + 12, offset + 23) +
                        formatOchParameters(getMessage().getInt(offset + 24, offset + 27)) +
                        " NEIGHBOURS:" + formatNeighbours(getMessage().getInt(offset + 28, offset + 39)));
                    case TYPE_TALKGROUP -> new Entry("TALKGROUP", "COVERAGE:" + getOctet(octet) +
                        ((getMessage().getInt(offset + 16, offset + 19) & 0x01) != 0 ? " MULTI-BN" : "") +
                        " NEIGHBOURS:" + formatNeighbours(getMessage().getInt(offset + 20, offset + 31)));
                    default -> new Entry("EMERGENCY", "CELL:" +
                        TsduLayout.formatCellId(getMessage().getInt(offset, offset + 11)));
                });

                octet += length;
            }
        }
    }

    private void decodeGroupMaster(List<Entry> entries)
    {
        if(getRevision() == 0)
        {
            return;
        }

        int octet = 2;

        while(octet < getOctetCount())
        {
            int typeNb = getOctetSafe(octet++);
            int type = typeNb >> 6;
            int number = typeNb & 0x3F;

            if(type == TYPE_END)
            {
                return;
            }

            for(int x = 0; x < number && octet + 4 <= getOctetCount(); x++)
            {
                int offset = octet * 8;
                entries.add(new Entry(type == TYPE_OPEN_CHANNEL ? "OPEN CHANNEL" : type == TYPE_TALKGROUP ?
                    "TALKGROUP" : "EMERGENCY", "COVERAGE:" + getOctet(octet) + " MASTER BN:" + getOctet(octet + 1) +
                    " MASTER BN NB:" + getMessage().getInt(offset + 20, offset + 31)));
                octet += 4;
            }
        }
    }

    private void decodePriorityList(List<Entry> entries)
    {
        if(getRevision() == 0)
        {
            return;
        }

        int number = getOctetSafe(3);
        int octet = 4;

        for(int x = 0; x < number && octet + 3 <= getOctetCount(); x++)
        {
            int offset = octet * 8;
            entries.add(new Entry("TALKGROUP", "GROUP:" + getMessage().getInt(offset + 4, offset + 15) +
                " COVERAGE:" + getOctet(octet + 2)));
            octet += 3;
        }
    }

    /**
     * Formats the OCH_PARAMETERS (PAS 0001-3-2 5.3.51): MBN (multi BN) and ADD (additional participants) flags.
     */
    private static String formatOchParameters(int value)
    {
        StringBuilder sb = new StringBuilder();

        if((value & 0x01) != 0)
        {
            sb.append(" MULTI-BN");
        }

        if((value & 0x02) != 0)
        {
            sb.append(" ADDITIONAL PARTICIPANTS");
        }

        return sb.toString();
    }

    /**
     * Formats the NEIGHBOURING_CELL bitmap (PAS 0001-3-2 5.3.48) as the numbers of the covered neighbour cells, where
     * bit i (b1 the least significant bit) is the cell number i in the D_NEIGHBOURING_CELL TSDU.
     */
    private static String formatNeighbours(int bitmap)
    {
        List<String> cells = new ArrayList<>();

        for(int x = 0; x < 12; x++)
        {
            if((bitmap & (1 << x)) != 0)
            {
                cells.add(String.valueOf(x + 1));
            }
        }

        return cells.isEmpty() ? "NONE" : String.join(",", cells);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        int reference = getOctetSafe(1);
        sb.append(" REVISION:").append(getRevision());

        if(getTsduType() == TsduType.D_TKG_PRIO_LIST)
        {
            if(getRevision() != 0)
            {
                sb.append(" ").append(getIndexList(2)).append(" TALKGROUPS:").append(getOctetSafe(3));
            }
        }
        else
        {
            sb.append((reference & 0x10) != 0 ? " UMBRELLA CELL" : " COVERED CELL");

            if(getTsduType() == TsduType.D_GROUP_LIST && getRevision() != 0)
            {
                sb.append(" ").append(getIndexList(2));
            }
        }

        for(Entry entry : getEntries())
        {
            sb.append(" ").append(entry);
        }

        return sb.toString();
    }
}
