package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.message.IMessage;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class OpenSkyPacketCodeTest
{
    // Synthetic information bits with check vectors calculated independently in Python.
    private static int bit(int i)
    {
        return (i * 13 + i / 3 + 5) % 7 % 2;
    }

    private static int[] word(int length, String checks)
    {
        int[] levels = new int[length / 2 + checks.length() * 2];
        for(int i = 0; i < length; i += 2)
        {
            levels[i / 2] = 2 * bit(i) + bit(i + 1);
        }
        BigInteger parity = new BigInteger(checks, 16);
        for(int i = 0; i < checks.length() * 2; i++)
        {
            levels[length / 2 + i] = parity.shiftRight(checks.length() * 4 - 2 - 2 * i).intValue() & 3;
        }
        return levels;
    }

    @Test
    void correctFullSymbolsInBothFormats()
    {
        verifyWord(268, "5759996360c3bd5989f55dff707", 9);
        verifyWord(292, "8918a376cd6b95544a4b7", 7);
    }

    private static void verifyWord(int length, String checks, int capacity)
    {
        int[] levels = word(length, checks);
        byte[] clean = new byte[47];
        for(int i = 0; i < levels.length; i++)
        {
            clean[i / 4] |= (byte)(levels[i] << (6 - 2 * (i % 4)));
        }

        for(int start = 0; start < 63; start++)
        {
            byte[] noisy = clean.clone();
            int bits = 0;
            for(int j = 0; j < capacity; j++)
            {
                int symbol = (start + j) % 63;
                for(int i = Math.max(0, 3 * symbol - 1); i < 3 * symbol + 2; i++)
                {
                    noisy[i / 4] ^= (byte)(3 << (6 - 2 * (i % 4)));
                    bits += 2;
                }
            }
            OpenSkyPacketCode.Result result = OpenSkyPacketCode.correct(noisy);
            assertEquals(bits, result.corrections());
            assertEquals(length, result.informationBits());
            assertArrayEquals(clean, result.packed());
        }
    }

    @Test
    void shortenedHeader()
    {
        int[] header = word(54, "c342bdad6906575414eff");
        int[] slot = new int[280];
        System.arraycopy(header, 0, slot, 6, 34);
        System.arraycopy(header, 34, slot, 42, 33);
        System.arraycopy(header, 67, slot, 77, 2);
        slot[6] ^= 2;
        slot[77] ^= 1;
        slot[78] ^= 2;
        OpenSkyPacketCode.Header result = new OpenSkyMessage(0, slot, 0, false).decodePacketHeader();
        assertEquals(3, result.corrections());
        assertArrayEquals(header, result.levels());
    }

    @Test
    void contiguousSlotsAndDiscontinuities()
    {
        int[] packet = word(292, "8918a376cd6b95544a4b7");
        int[] previous = new int[280];
        int[] current = new int[280];
        System.arraycopy(packet, 0, previous, 183, 2);
        System.arraycopy(packet, 2, previous, 186, 29);
        System.arraycopy(packet, 31, previous, 217, 32);
        System.arraycopy(packet, 63, previous, 251, 29);
        System.arraycopy(packet, 92, current, 79, 31);
        System.arraycopy(packet, 123, current, 113, 32);
        System.arraycopy(packet, 155, current, 147, 33);
        OpenSkyPacketCode.Result clean = OpenSkyPacketCode.decode(previous, current);
        assertEquals(0, clean.corrections());
        previous[183] ^= 1;
        current[79] ^= 2;
        current[179] ^= 1;

        List<IMessage> messages = new ArrayList<>();
        OpenSkySlotAssembler assembler = new OpenSkySlotAssembler(messages::add);
        assembler.start(0, 0);
        feed(assembler, previous);
        assertNull(((OpenSkyMessage)messages.get(0)).decodePacket());
        assembler.start(0, 1);
        feed(assembler, current);
        feed(assembler, previous);
        OpenSkyPacketCode.Result result = ((OpenSkyMessage)messages.get(1)).decodePacket();
        assertEquals(3, result.corrections());
        assertArrayEquals(clean.packed(), result.packed());
        assembler.receive(0, 2);
        assembler.start(0, 3);
        feed(assembler, current);
        assertNull(((OpenSkyMessage)messages.get(messages.size() - 1)).decodePacket());
        assembler.reset();
        assembler.start(0, 4);
        feed(assembler, current);
        assertNull(((OpenSkyMessage)messages.get(messages.size() - 1)).decodePacket());
    }

    @Test
    void uncorrectableWordIsPreserved()
    {
        byte[] invalid = new byte[47];
        OpenSkyPacketCode.Result result = OpenSkyPacketCode.correct(invalid);
        assertFalse(result.valid());
        assertArrayEquals(invalid, result.packed());
    }

    private static void feed(OpenSkySlotAssembler assembler, int[] levels)
    {
        for(int level: levels)
        {
            assembler.receive(level, 0);
        }
    }
}
