/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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

package io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.l3harris;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.channel.IBandChannelDescriptor;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBandReceiver;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacStructureVendor;
import java.util.ArrayList;
import java.util.List;

/**
 * L3Harris Opcode 129 (0x81) HVD Channel Announcement.
 *
 * Constant broadcast that lists the site's High Volume Data (HVD) channels, with unused entries set to FFFF. This is the
 * same content as the Phase 1 TSBK with Harris opcode 1, with room for up to six channels instead of three. It doesn't
 * show that HVD is on the air. HVD was never observed with a Phase 2 control channel.
 *
 * 81A4120F110DFFFFFFFFFFFFFFFFFFFFFFFF on WACN 0x91F14, SYS 0x2D7, SITE 0x0A (recorded late in ~2020)
 * 81A4120F110DFFFFFFFFFFFFFFFFFFFFFFFF on WACN 0x91F14, SYS 0x201, SITE 0x18 (recorded in Feb 2024)
 * 81A40C09110D830A83F28536 on SYS 0x1F8, SITE 0x2C (recorded in 2021)
 *
 * Octet 4 is always 3 less than the message length. Octets 5-6 are always 110D and the meaning is unknown.
 */
public class L3HarrisHVDChannelAnnouncement extends MacStructureVendor implements IFrequencyBandReceiver
{
    private static final IntField CHANNEL_BAND = IntField.length4(OCTET_7_BIT_48);
    private static final IntField CHANNEL_NUMBER = IntField.length12(OCTET_7_BIT_48 + 4);
    private static final int CHANNEL_LENGTH = 16;
    private static final int UNUSED_CHANNEL = 0xFFFF;

    private List<APCO25Channel> mHVDChannels;

    /**
     * Constructs the message
     *
     * @param message containing the message bits
     * @param offset into the message for this structure
     */
    public L3HarrisHVDChannelAnnouncement(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    /** Channels in the order they are listed, without the unused entries */
    public List<APCO25Channel> getHVDChannels()
    {
        if(mHVDChannels == null)
        {
            mHVDChannels = new ArrayList<>();
            int length = Math.min(getLength() * 8, getMessage().size() - getOffset());

            for(int offset = 0; OCTET_7_BIT_48 + offset + CHANNEL_LENGTH <= length; offset += CHANNEL_LENGTH)
            {
                int band = getMessage().getInt(CHANNEL_BAND, getOffset() + offset);
                int number = getMessage().getInt(CHANNEL_NUMBER, getOffset() + offset);
                int value = (band << 12) + number;

                if(value != 0 && value != UNUSED_CHANNEL)
                {
                    mHVDChannels.add(APCO25Channel.create(band, number));
                }
            }
        }

        return mHVDChannels;
    }

    /** First listed channel, or null if there aren't any channels */
    public APCO25Channel getChannel()
    {
        return hasChannel() ? getHVDChannels().getFirst() : null;
    }

    public boolean hasChannel()
    {
        return !getHVDChannels().isEmpty();
    }

    @Override
    public List<IBandChannelDescriptor> getChannels()
    {
        return new ArrayList<>(getHVDChannels());
    }

    /**
     * Textual representation of this message
     */
    @Override
    public String toString()
    {
        return "L3HARRIS HVD CHANNEL ANNOUNCEMENT" +
            (getHVDChannels().isEmpty() ? " NO CHANNELS" : " CHANNELS:" + getHVDChannels()) +
            " MSG:" + getMessage().getSubMessage(getOffset(), getOffset() + (getLength() * 8)).toHexString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of();
    }
}
