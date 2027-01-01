package io.github.dsheirer.module.decode.opensky;

import java.util.ArrayList;
import java.util.List;

/**
 * Bit-continuous HDLC-style stream observed on Dallas main packets with raw prefix A.
 * A packet can contain a partial frame, idle flags or several frames. No separate FCS
 * has been established. Only frames with a valid link address and control field are reported.
 */
public final class ControlFramer
{
    // Two octets, the shortest link frame, and the closing flag
    private static final int MINIMUM_BITS = 24;
    // Bounded scratch space including stuffing and the terminating flag.
    private final boolean[] mBits = new boolean[4096];
    private int mWindow = 0xFF;
    private int mCount = -1;
    /** Not reset with the framer, since the radios stay on the channel through a loss of sync */
    private final RoamingDetector mRoamingDetector = new RoamingDetector();

    public void reset()
    {
        mCount = -1;
        mWindow = 0xFF;
    }

    /** Indicates that the packet is part of the data link stream. */
    static boolean isLinkPacket(PacketCode.Result packet)
    {
        return packet != null && packet.informationBits() == 268 && (packet.packed()[0] & 0xF0) == 0xA0 &&
            VoicePacket.parse(packet) == null;
    }

    /** Feed every packet in order. Invalid or missing packets break continuity. */
    public List<LinkFrame> receive(PacketCode.Result packet)
    {
        if(packet == null || !packet.valid())
        {
            reset();
            return List.of();
        }
        if(!isLinkPacket(packet))
        {
            return List.of();
        }

        List<LinkFrame> frames = new ArrayList<>();
        for(byte octet: OpenSkyScrambler.unmask(packet.packed(), OpenSkyScrambler.MAIN_OCTETS))
        {
            for(int bit = 0; bit < 8; bit++)
            {
                receiveBit((octet >>> bit) & 1, frames);
            }
        }
        return List.copyOf(frames);
    }

    void receiveBit(int bit, List<LinkFrame> frames)
    {
        mWindow = ((mWindow << 1) | bit) & 0xFF;
        if(mCount == mBits.length)
        {
            mCount = -1;
        }
        if(mCount >= 0)
        {
            mBits[mCount++] = bit != 0;
        }
        if(mWindow == 0x7E)
        {
            if(mCount >= MINIMUM_BITS)
            {
                LinkFrame frame = decode(mCount - 8);
                if(frame != null)
                {
                    frame.setRoaming(mRoamingDetector.process(frame));
                    frames.add(frame);
                }
            }
            mCount = 0;
        }
    }

    private LinkFrame decode(int length)
    {
        byte[] data = new byte[(length + 7) / 8];
        int ones = 0;
        int size = 0;
        for(int i = 0; i < length; i++)
        {
            if(ones == 5)
            {
                if(mBits[i])
                {
                    return null;
                }
                ones = 0;
                continue;
            }
            if(mBits[i])
            {
                data[size / 8] |= (byte)(1 << (size % 8));
                ones++;
            }
            else
            {
                ones = 0;
            }
            size++;
        }
        return ones == 5 || size % 8 != 0 ? null :
            LinkFrame.parse(java.util.Arrays.copyOf(data, size / 8));
    }
}
