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
package io.github.dsheirer.module.decode.mpt1327;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/**
 * Tests the MPT-1327 message framer against a synthetic control channel: 128-bit slots, each a control sync pattern
 * followed by random bits.
 */
public class MPT1327MessageFramerTest
{
    private static final int SLOTS = 20;
    private static final int LEAD_IN = 50;

    /**
     * Framer output: message start offsets in the stream (by content) and sync loss bit counts, in dispatch order.
     */
    private record Result(List<Integer> messages, List<Integer> syncLosses, List<String> order, List<Long> positions)
    {
        /**
         * Bits processed between the dispatch of the entry at the index and the entry before it.
         */
        long elapsed(String entry)
        {
            int index = order.indexOf(entry);
            return positions.get(index) - positions.get(index - 1);
        }
    }

    /**
     * Builds a control channel stream, applies the modification, and runs it through the framer.
     * @param modification applied to the list of stream bits, with slot k's sync starting at LEAD_IN + k * 128
     */
    private static Result run(Consumer<List<Boolean>> modification)
    {
        Random random = new Random(1327);
        boolean[] pattern = Sync.NORMAL.getControlSyncPattern().getPattern();
        List<Boolean> bits = new ArrayList<>();

        for(int x = 0; x < LEAD_IN; x++)
        {
            bits.add(false);
        }

        for(int slot = 0; slot < SLOTS; slot++)
        {
            for(boolean bit : pattern)
            {
                bits.add(bit);
            }

            //Slot number in the first 8 bits after the sync identifies the message
            for(int x = 7; x >= 0; x--)
            {
                bits.add(((slot >> x) & 1) == 1);
            }

            for(int x = 28; x < 128; x++)
            {
                bits.add(random.nextBoolean());
            }
        }

        //Trailing bits to complete the final message
        for(int x = 0; x < 400; x++)
        {
            bits.add(false);
        }

        modification.accept(bits);

        Result result = new Result(new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        long[] processed = new long[1];
        MPT1327MessageFramer framer = new MPT1327MessageFramer(Sync.NORMAL);
        framer.setMessageListener(message -> {
            int slot = message.getInt(20, 27);
            result.messages().add(slot);
            result.order().add("M" + slot);
            result.positions().add(processed[0]);
            assertEquals(MPT1327Decoder.MESSAGE_LENGTH, message.size(), "Message length");
        });
        framer.setSyncLossListener(bitCount -> {
            result.syncLosses().add(bitCount);
            result.order().add("L" + bitCount);
            result.positions().add(processed[0]);
        });

        for(boolean bit : bits)
        {
            processed[0]++;
            framer.process(bit);
        }

        return result;
    }

    private static int syncStart(int slot)
    {
        return LEAD_IN + slot * 128;
    }

    private static void flip(List<Boolean> bits, int index)
    {
        bits.set(index, !bits.get(index));
    }

    private static List<Integer> allSlots()
    {
        List<Integer> slots = new ArrayList<>();

        for(int x = 0; x < SLOTS; x++)
        {
            slots.add(x);
        }

        return slots;
    }

    @Test
    public void clean()
    {
        Result result = run(bits -> {});
        assertEquals(allSlots(), result.messages(), "Every slot framed");
        assertEquals(List.of(LEAD_IN), result.syncLosses(), "Only the lead-in is a sync loss");
        assertEquals("L" + LEAD_IN, result.order().getFirst(), "Sync loss ahead of the first message");
    }

    @Test
    public void syncBitErrorsInLock()
    {
        Result result = run(bits -> {
            flip(bits, syncStart(5) + 3);
            flip(bits, syncStart(5) + 11);
        });
        assertEquals(allSlots(), result.messages(), "Sync with 2 bit errors accepted at the expected position");
        assertEquals(List.of(LEAD_IN), result.syncLosses());
    }

    @Test
    public void syncBitErrorsAtAcquisition()
    {
        Result result = run(bits -> flip(bits, syncStart(0) + 3));
        List<Integer> expected = allSlots();
        expected.removeFirst();
        assertEquals(expected, result.messages(), "Acquisition requires an exact sync");
        assertEquals(List.of(LEAD_IN + 128), result.syncLosses());
    }

    @Test
    public void missedSlot()
    {
        Result result = run(bits -> {
            flip(bits, syncStart(7) + 1);
            flip(bits, syncStart(7) + 5);
            flip(bits, syncStart(7) + 9);
        });
        List<Integer> expected = allSlots();
        expected.remove(Integer.valueOf(7));
        assertEquals(expected, result.messages(), "Sync with 3 bit errors is missed, the framer coasts to the next");
        assertEquals(List.of(LEAD_IN, 128), result.syncLosses(), "Missed slot reported as a sync loss");
        int index = result.order().indexOf("L128");
        assertEquals("M6", result.order().get(index - 1), "Sync loss reported after the previous message");
        assertEquals("M8", result.order().get(index + 1), "Sync loss reported ahead of the next message");
        assertEquals(128, result.elapsed("L128"), "Sync loss dispatched after its bits");
        assertEquals(128, result.elapsed("M8"), "Message dispatched one slot after the sync loss");
    }

    @Test
    public void slipInsertedBit()
    {
        Result result = run(bits -> bits.add(syncStart(9) - 10, true));
        assertEquals(allSlots(), result.messages(), "Sync one bit late is accepted");
        assertEquals(List.of(LEAD_IN, 1), result.syncLosses(), "Extra bit reported as a sync loss");
        assertEquals("M8", result.order().get(result.order().indexOf("L1") - 1));
        assertEquals(1, result.elapsed("L1"), "Sync loss dispatched one bit after the previous message");
        assertEquals(128, result.elapsed("M9"), "Message dispatched one slot after the sync loss");
        assertEquals(128, result.elapsed("M10"));
    }

    @Test
    public void slipInsertedBitWithSyncBitErrors()
    {
        Result result = run(bits -> {
            flip(bits, syncStart(9) + 2);
            flip(bits, syncStart(9) + 14);
            bits.add(syncStart(9) - 10, true);
        });
        assertEquals(allSlots(), result.messages(), "Sync one bit late with 2 bit errors is accepted");
        assertEquals(List.of(LEAD_IN, 1), result.syncLosses());
    }

    @Test
    public void slipDeletedBit()
    {
        Result result = run(bits -> bits.remove(syncStart(9) - 10));
        assertEquals(allSlots(), result.messages(), "Sync one bit early is accepted");
        assertEquals(List.of(LEAD_IN), result.syncLosses(), "A lost bit isn't a sync loss");
    }

    @Test
    public void lockLostAndReacquired()
    {
        Result result = run(bits -> {
            //Slots 4 - 10 lose sync: more than the 4 codewords the framer coasts
            for(int slot = 4; slot <= 10; slot++)
            {
                for(int x = 0; x < 20; x += 2)
                {
                    flip(bits, syncStart(slot) + x);
                }
            }
        });
        List<Integer> expected = allSlots();
        expected.removeIf(slot -> slot >= 4 && slot <= 10);
        assertEquals(expected, result.messages(), "Reacquired on the next exact sync");
        assertEquals(List.of(LEAD_IN, 7 * 128), result.syncLosses(), "Lost slots reported as one sync loss");
    }

    @Test
    public void resetRestartsAccounting()
    {
        MPT1327MessageFramer framer = new MPT1327MessageFramer(Sync.NORMAL);
        List<Integer> losses = new ArrayList<>();
        framer.setSyncLossListener(losses::add);
        framer.setMessageListener((CorrectedBinaryMessage message) -> {});

        for(int x = 0; x < 1000; x++)
        {
            framer.process(false);
        }

        framer.reset();

        for(boolean bit : Sync.NORMAL.getControlSyncPattern().getPattern())
        {
            framer.process(bit);
        }

        for(int x = 0; x < 400; x++)
        {
            framer.process(false);
        }

        assertEquals(List.of(), losses, "No sync loss for a sync at the start after a reset");
    }

    /**
     * Frames slots that each carry a valid address codeword, with a 2-bit error in the codeword of slot 5 that the
     * CRC can't correct as a single bit error.
     * @param soft to provide soft values: low reliability for the errored bits, high for all other bits
     * @return first codeword of each framed message, as hex
     */
    private static List<String> repairRun(boolean soft)
    {
        String codeword = "8000040190005287";
        long value = Long.parseUnsignedLong(codeword, 16);
        boolean[] pattern = Sync.NORMAL.getControlSyncPattern().getPattern();
        List<Boolean> bits = new ArrayList<>();
        List<Float> softs = new ArrayList<>();
        int[] errors = {10, 37};

        for(int slot = 0; slot < 10; slot++)
        {
            for(boolean bit : pattern)
            {
                bits.add(bit);
                softs.add(1.0f);
            }

            for(int x = 0; x < 64; x++)
            {
                boolean bit = ((value >>> (63 - x)) & 1) == 1;
                boolean errored = slot == 5 && (x == errors[0] || x == errors[1]);
                bits.add(bit ^ errored);
                softs.add(errored ? 0.05f : 0.8f + 0.01f * (x % 10));
            }

            for(int x = 84; x < 128; x++)
            {
                bits.add(x % 3 == 0);
                softs.add(1.0f);
            }
        }

        for(int x = 0; x < 400; x++)
        {
            bits.add(false);
            softs.add(1.0f);
        }

        List<String> codewords = new ArrayList<>();
        MPT1327MessageFramer framer = new MPT1327MessageFramer(Sync.NORMAL);
        framer.setMessageListener(message -> codewords.add(new MPT1327Message(message, 0).getCodewordHex()));

        for(int x = 0; x < bits.size(); x++)
        {
            if(soft)
            {
                framer.process(bits.get(x), softs.get(x));
            }
            else
            {
                framer.process(bits.get(x));
            }
        }

        return codewords;
    }

    @Test
    public void softRepair()
    {
        List<String> codewords = repairRun(true);
        assertEquals(10, codewords.size());

        for(String codeword : codewords)
        {
            assertEquals("8000040190005287", codeword, "Codeword repaired from the least reliable bits");
        }
    }

    @Test
    public void noRepairWithoutSoftValues()
    {
        List<String> codewords = repairRun(false);
        assertEquals(10, codewords.size());
        assertTrue(!codewords.get(5).equals("8000040190005287"), "Hard bits only: the 2-bit error isn't repaired");
    }
}
