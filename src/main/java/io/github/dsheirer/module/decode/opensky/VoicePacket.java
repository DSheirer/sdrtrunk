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
 * Voice packet: the information field of an alternate packet, or of a main packet in scene of incident (SOI) mode.  A
 * call sends one packet every fourth slot, or one of half the length every second slot in SOI mode.
 *
 * The 288 bits are two halves of 144 bits.  Each half has three groups of 6 bits followed by three groups of 42 bits,
 * and each voice frame is one group of each.  Silence frames are all zeros.  See VocoderDetector for the vocoders.
 *
 * An SOI packet has one half, in a main packet with raw prefix 1010, the same as a data link packet.  Bits, as observed
 * in recordings of a vehicle repeater:
 * <pre>
 *   0-7      0C, least significant bit first
 *   8        1
 *   9-10     0
 *   11       1 when the voice is encrypted
 *   12-155   half with three voice frames.  The groups of 42 bits are encrypted, and the groups of 6 bits aren't.
 *   156-179  0
 *   180-263  check bits, which are a linear function of the other bits
 * </pre>
 */
public final class VoicePacket
{
    /** Voice frames in a packet, except in SOI mode */
    public static final int FRAMES = 6;
    /** Bits in a voice frame */
    public static final int FRAME_BITS = 48;
    private static final int HALF_BITS = 144;
    private static final int FRAMES_PER_HALF = 3;
    private static final int SHORT_BITS = 6;
    private static final int LONG_BITS = FRAME_BITS - SHORT_BITS;
    private static final int[] GRAY = {0, 1, 3, 2};
    private static final int SOI_PREFIX = 0xA0;
    /** Octets 0 and 1 of an SOI packet, except for the encrypted bit and the first voice bits */
    private static final int SOI_TYPE = 0x0C;
    private static final int SOI_FLAGS_MASK = 0x07;
    private static final int SOI_FLAGS = 0x01;
    private static final int SOI_ENCRYPTED = 11;
    private static final int SOI_VOICE_START = 12;
    private static final int SOI_ZERO_START = SOI_VOICE_START + HALF_BITS;
    private static final int SOI_ZERO_END = 180;
    /** Number of every call in the slot headers of SOI mode */
    private static final int SOI_CALL_NUMBER = 8;
    private final int mCallNumber;
    private final byte[] mData;
    private final boolean mSceneOfIncident;

    private VoicePacket(int callNumber, byte[] data, boolean sceneOfIncident)
    {
        mCallNumber = callNumber;
        mData = data;
        mSceneOfIncident = sceneOfIncident;
    }

    /**
     * Parses a voice packet.  A single packet isn't proof of a call: error correction accepts a packet of noise about
     * once in several thousand, so wait for a second packet with the same call number in the same timeslot.
     * @param packet to parse, or null
     * @return voice packet, or null if the packet isn't an alternate packet or an SOI voice packet
     */
    static VoicePacket parse(PacketCode.Result packet)
    {
        if(packet == null || !packet.valid())
        {
            return null;
        }

        if(!packet.isAlternate())
        {
            return parseSceneOfIncident(packet);
        }

        int prefix = (packet.packed()[0] >>> 4) & 0xF;
        //The low bit pair is sent first
        int number = 15 - (GRAY[prefix & 3] << 2 | GRAY[prefix >>> 2]);
        return new VoicePacket(number, OpenSkyScrambler.unmask(packet.packed(),
            OpenSkyScrambler.ALTERNATE_OCTETS), false);
    }

    /** Parses a main packet, and returns null if it doesn't have the constant bits of an SOI voice packet. */
    private static VoicePacket parseSceneOfIncident(PacketCode.Result packet)
    {
        if((packet.packed()[0] & 0xF0) != SOI_PREFIX)
        {
            return null;
        }

        byte[] data = OpenSkyScrambler.unmask(packet.packed(), OpenSkyScrambler.MAIN_OCTETS);

        if((data[0] & 0xFF) != SOI_TYPE || (data[1] & SOI_FLAGS_MASK) != SOI_FLAGS)
        {
            return null;
        }

        for(int x = SOI_ZERO_START; x < SOI_ZERO_END; x++)
        {
            if(getBit(data, x))
            {
                return null;
            }
        }

        return new VoicePacket(SOI_CALL_NUMBER, data, true);
    }

    private static boolean getBit(byte[] data, int position)
    {
        return ((data[position / 8] >>> (position % 8)) & 1) == 1;
    }

    /** Indicates a packet of scene of incident (SOI) mode. */
    public boolean isSceneOfIncident()
    {
        return mSceneOfIncident;
    }

    /** Indicates that the voice is encrypted.  This is only known in scene of incident mode. */
    public boolean isEncrypted()
    {
        return mSceneOfIncident && getBit(mData, SOI_ENCRYPTED);
    }

    /** Voice frames in the packet: 6, or 3 in scene of incident mode */
    public int getFrameCount()
    {
        return mSceneOfIncident ? FRAMES_PER_HALF : FRAMES;
    }

    /**
     * Number, 1 to 15, that the site gives the call.  It doesn't change during the call.  Calls on two of the
     * site's channels can have the same number.  Slot headers have the same number (see Header.isForCall).  Always 8 in
     * scene of incident mode, where the packet doesn't have a number.
     */
    public int getCallNumber()
    {
        return mCallNumber;
    }

    /**
     * Bits of a voice frame, in transmission order: the 6-bit group, then the 42-bit group.
     * @param frame 0 to getFrameCount() - 1
     * @return six octets, first bit most significant
     */
    public byte[] getFrame(int frame)
    {
        if(frame < 0 || frame >= getFrameCount())
        {
            throw new IllegalArgumentException("Invalid OpenSky voice frame " + frame);
        }

        int half = (mSceneOfIncident ? SOI_VOICE_START : 0) + (frame / FRAMES_PER_HALF) * HALF_BITS;
        int index = frame % FRAMES_PER_HALF;
        byte[] bits = new byte[FRAME_BITS / 8];

        for(int x = 0; x < FRAME_BITS; x++)
        {
            int position = half + (x < SHORT_BITS ? index * SHORT_BITS + x :
                FRAMES_PER_HALF * SHORT_BITS + index * LONG_BITS + x - SHORT_BITS);

            if(getBit(mData, position))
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
        StringBuilder sb = new StringBuilder(isEncrypted() ? "ENCRYPTED " : "").append("VOICE CALL:")
            .append(mCallNumber).append(" FRAMES:");

        for(int frame = 0; frame < getFrameCount(); frame++)
        {
            sb.append(frame == 0 ? "" : " ").append(String.format("%012X", getFrameBits(frame)));
        }

        return sb.toString();
    }
}
