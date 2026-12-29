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
package io.github.dsheirer.module.decode.opensky;

/**
 * Voice packet: the information field of an alternate packet.  A call sends one packet every fourth slot.
 *
 * The 288 bits are two halves of 144 bits.  Each half has three groups of 6 bits followed by three groups of 42 bits,
 * and each voice frame is one group of each.  Silence frames are all zeros.  See VocoderDetector for the vocoders.
 */
public final class VoicePacket
{
    /** Voice frames in a packet */
    public static final int FRAMES = 6;
    /** Bits in a voice frame */
    public static final int FRAME_BITS = 48;
    private static final int HALF_BITS = 144;
    private static final int FRAMES_PER_HALF = 3;
    private static final int SHORT_BITS = 6;
    private static final int LONG_BITS = FRAME_BITS - SHORT_BITS;
    private static final int[] GRAY = {0, 1, 3, 2};
    private final int mCallNumber;
    private final byte[] mData;

    private VoicePacket(int callNumber, byte[] data)
    {
        mCallNumber = callNumber;
        mData = data;
    }

    /**
     * Parses a voice packet.  A single packet isn't proof of a call: error correction accepts a packet of noise about
     * once in several thousand, so wait for a second packet with the same call number in the same timeslot.
     * @param packet to parse, or null
     * @return voice packet, or null if the packet isn't an alternate packet
     */
    static VoicePacket parse(PacketCode.Result packet)
    {
        if(packet == null || !packet.valid() || !packet.isAlternate())
        {
            return null;
        }

        int prefix = (packet.packed()[0] >>> 4) & 0xF;
        //The low bit pair is sent first
        int number = 15 - (GRAY[prefix & 3] << 2 | GRAY[prefix >>> 2]);
        return new VoicePacket(number, OpenSkyScrambler.unmask(packet.packed(),
            OpenSkyScrambler.ALTERNATE_OCTETS));
    }

    /**
     * Number, 1 to 15, that the site gives the call.  It doesn't change during the call.  Calls on two of the
     * site's channels can have the same number.  Slot headers have the same number (see Header.isForCall).
     */
    public int getCallNumber()
    {
        return mCallNumber;
    }

    /**
     * Bits of a voice frame, in transmission order: the 6-bit group, then the 42-bit group.
     * @param frame 0 to 5
     * @return six octets, first bit most significant
     */
    public byte[] getFrame(int frame)
    {
        if(frame < 0 || frame >= FRAMES)
        {
            throw new IllegalArgumentException("Invalid OpenSky voice frame " + frame);
        }

        int half = (frame / FRAMES_PER_HALF) * HALF_BITS;
        int index = frame % FRAMES_PER_HALF;
        byte[] bits = new byte[FRAME_BITS / 8];

        for(int x = 0; x < FRAME_BITS; x++)
        {
            int position = half + (x < SHORT_BITS ? index * SHORT_BITS + x :
                FRAMES_PER_HALF * SHORT_BITS + index * LONG_BITS + x - SHORT_BITS);

            if(((mData[position / 8] >>> (position % 8)) & 1) == 1)
            {
                bits[x / 8] |= (byte)(0x80 >>> (x % 8));
            }
        }

        return bits;
    }

    /** Bits of a voice frame, as getFrame(), with the first bit as bit 47 of the value. */
    long getFrameBits(int frame)
    {
        long bits = 0;

        for(byte octet : getFrame(frame))
        {
            bits = bits << 8 | octet & 0xFF;
        }

        return bits;
    }

    /** Call number and the voice frames in hexadecimal, as transmitted */
    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("VOICE CALL:").append(mCallNumber).append(" FRAMES:");

        for(int frame = 0; frame < FRAMES; frame++)
        {
            sb.append(frame == 0 ? "" : " ").append(String.format("%012X", getFrameBits(frame)));
        }

        return sb.toString();
    }
}
