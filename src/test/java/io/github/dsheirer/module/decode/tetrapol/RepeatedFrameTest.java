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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.module.decode.tetrapol.phy.Frame;
import io.github.dsheirer.module.decode.tetrapol.phy.FrameDecoder;
import io.github.dsheirer.module.decode.tetrapol.phy.FrameSynchronizer;
import io.github.dsheirer.module.decode.tetrapol.phy.IFrameListener;
import io.github.dsheirer.module.decode.tetrapol.sync.TetrapolSoftSyncDetector;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Signals that repeat the same frame: the scrambling code detection must not lock on a chance CRC pass that repeats
 * with the frame, and the frame synchronizer must not hold a false alignment that repeats with the frame.
 */
public class RepeatedFrameTest
{
    private static final int FRAME_LENGTH = FrameDecoder.FRAME_LENGTH;

    /**
     * Random frame with the synchronization symbols in symbols 1 - 7
     */
    private static float[] randomFrame(Random random)
    {
        float[] frame = new float[FRAME_LENGTH];

        for(int x = 0; x < FRAME_LENGTH; x++)
        {
            frame[x] = random.nextBoolean() ? 1.0f : -1.0f;
        }

        for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
        {
            frame[x] = TetrapolSoftSyncDetector.SYNC_SYMBOLS[x] ? 1.0f : -1.0f;
        }

        return frame;
    }

    @Test
    public void repeatedFrameDoesNotLockScramblingCode()
    {
        //Find a random frame that exactly one scrambling code decodes as a valid data frame by chance
        Random random = new Random(7);
        FrameDecoder decoder = new FrameDecoder(Band.UHF);
        boolean[] valid = new boolean[128];
        float[] frame;

        do
        {
            frame = randomFrame(random);
        }
        while(decoder.findScramblingParameters(frame, false, valid) != 1);

        MessageFramer framer = new MessageFramer(new DecodeConfigTetrapol());

        //Without the distinct frame requirement, the chance pass scores on every repeat and locks within 8 frames
        for(int x = 0; x < 500; x++)
        {
            framer.processFrame(frame.clone(), 0);
        }

        assertEquals(-1, framer.getScramblingCode(), "Repeated frame must not lock a scrambling code");
    }

    @Test
    public void distinctFramesLockScramblingCode()
    {
        Random random = new Random(11);
        TetrapolTestTransmitter transmitter = new TetrapolTestTransmitter(Band.UHF, 42);
        MessageFramer framer = new MessageFramer(new DecodeConfigTetrapol());

        for(int x = 0; x < 40 && framer.getScramblingCode() < 0; x++)
        {
            boolean[] payload = new boolean[Frame.DATA_PAYLOAD_LENGTH];

            for(int bit = 0; bit < payload.length; bit++)
            {
                payload[bit] = random.nextBoolean();
            }

            framer.processFrame(TetrapolTestTransmitter.toSoft(transmitter.modulate(transmitter.formatData(payload))), 0);
        }

        assertEquals(42, framer.getScramblingCode());
    }

    /**
     * Count of hard decision errors in synchronization symbols 1 - 7
     */
    private static int syncErrors(float[] frame)
    {
        int errors = 0;

        for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
        {
            if((frame[x] > 0) != TetrapolSoftSyncDetector.SYNC_SYMBOLS[x])
            {
                errors++;
            }
        }

        return errors;
    }

    @Test
    public void synchronizerLeavesFalseAlignmentOfRepeatedFrame()
    {
        //Repeated frame with a constant background (which doesn't correlate with the zero-mean sync weights) and a
        //sync lookalike with one error at symbols 41 - 47.  The first frames don't carry the true sync, so the
        //synchronizer acquires the lookalike, then the true sync appears in symbols 1 - 7.
        float[] lookalikeOnly = new float[FRAME_LENGTH];
        java.util.Arrays.fill(lookalikeOnly, 1.0f);
        int fake = 40;

        for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
        {
            lookalikeOnly[fake + x] = TetrapolSoftSyncDetector.SYNC_SYMBOLS[x] ? 1.0f : -1.0f;
        }

        //Symbol 2 is a 0 in the sync, so this is the single error in the lookalike
        lookalikeOnly[fake + 2] = 1.0f;

        float[] frame = lookalikeOnly.clone();

        for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
        {
            frame[x] = TetrapolSoftSyncDetector.SYNC_SYMBOLS[x] ? 1.0f : -1.0f;
        }

        List<Integer> errors = new ArrayList<>();
        FrameSynchronizer synchronizer = new FrameSynchronizer(new IFrameListener()
        {
            @Override
            public void processFrame(float[] symbols, long timestamp)
            {
                errors.add(syncErrors(symbols));
            }

            @Override
            public void syncLost()
            {
            }
        });

        for(int x = 0; x < FRAME_LENGTH * 10; x++)
        {
            synchronizer.process(lookalikeOnly[x % FRAME_LENGTH]);
        }

        assertTrue(synchronizer.isSynchronized());
        assertEquals(1, (int)errors.getLast(), "Test expects the acquisition on the sync lookalike " + errors);

        for(int x = 0; x < FRAME_LENGTH * 20; x++)
        {
            synchronizer.process(frame[x % FRAME_LENGTH]);
        }

        assertTrue(synchronizer.isSynchronized());
        assertEquals(0, (int)errors.getLast(), "Synchronizer must move to the true sync alignment " + errors);
    }

    @Test
    public void realignmentRequestStepsThroughErrorFreeAlignments()
    {
        //Repeated frame with error free sync symbols at two alignments: symbols 1 - 7 and 81 - 87
        float[] frame = new float[FRAME_LENGTH];
        java.util.Arrays.fill(frame, 1.0f);

        for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
        {
            float value = TetrapolSoftSyncDetector.SYNC_SYMBOLS[x] ? 1.0f : -1.0f;
            frame[x] = value;
            frame[80 + x] = value;
        }

        //Marker symbol 40 identifies which alignment the frames are produced at
        frame[40] = -1.0f;
        List<Integer> markers = new ArrayList<>();
        FrameSynchronizer synchronizer = new FrameSynchronizer(new IFrameListener()
        {
            @Override
            public void processFrame(float[] symbols, long timestamp)
            {
                markers.add(symbols[40] < 0 ? 0 : symbols[120] < 0 ? 80 : -1);
            }

            @Override
            public void syncLost()
            {
            }
        });

        for(int x = 0; x < FRAME_LENGTH * 10; x++)
        {
            synchronizer.process(frame[x % FRAME_LENGTH]);
        }

        int first = markers.getLast();
        assertTrue(first == 0 || first == 80, "Expected an error free alignment " + markers);

        //Without a request the alignment holds
        for(int x = 0; x < FRAME_LENGTH * 5; x++)
        {
            synchronizer.process(frame[x % FRAME_LENGTH]);
        }

        assertEquals(first, (int)markers.getLast());

        synchronizer.requestRealignment();

        for(int x = 0; x < FRAME_LENGTH * 5; x++)
        {
            synchronizer.process(frame[x % FRAME_LENGTH]);
        }

        assertEquals(first == 0 ? 80 : 0, (int)markers.getLast(), "A request moves to the other alignment " + markers);

        synchronizer.requestRealignment();

        for(int x = 0; x < FRAME_LENGTH * 5; x++)
        {
            synchronizer.process(frame[x % FRAME_LENGTH]);
        }

        assertEquals(first, (int)markers.getLast(), "A second request steps back " + markers);
        assertTrue(!synchronizer.isInverted());
    }
}
