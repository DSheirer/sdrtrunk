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
import io.github.dsheirer.module.decode.tetrapol.phy.FrameSynchronizer;
import io.github.dsheirer.module.decode.tetrapol.phy.IFrameListener;
import io.github.dsheirer.module.decode.tetrapol.sync.TetrapolSoftSyncDetector;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Configured signal polarity: downlink / direct mode (default), uplink and automatic detection.
 */
public class PolarityTest
{
    private static final int FRAMES = 20;

    /**
     * Ideal soft symbols for a run of data frames in the decoder's convention (positive is a 1), which is the
     * polarity of the downlink.
     */
    private static float[] downlinkSymbols()
    {
        Random random = new Random(5);
        TetrapolTestTransmitter transmitter = new TetrapolTestTransmitter(Band.UHF, 42);
        int frames = FRAMES;
        float[] symbols = new float[frames * FrameSynchronizer.FRAME_LENGTH];

        for(int frame = 0; frame < frames; frame++)
        {
            boolean[] payload = new boolean[Frame.DATA_PAYLOAD_LENGTH];

            for(int bit = 0; bit < payload.length; bit++)
            {
                payload[bit] = random.nextBoolean();
            }

            float[] soft = TetrapolTestTransmitter.toSoft(transmitter.modulate(transmitter.formatData(payload)));
            System.arraycopy(soft, 0, symbols, frame * FrameSynchronizer.FRAME_LENGTH, soft.length);
        }

        return symbols;
    }

    private static float[] invert(float[] symbols)
    {
        float[] inverted = new float[symbols.length];

        for(int x = 0; x < symbols.length; x++)
        {
            inverted[x] = -symbols[x];
        }

        return inverted;
    }

    /**
     * Result of processing symbols: the synchronizer and the count of frames with error free sync symbols.
     */
    private record Result(FrameSynchronizer synchronizer, int errorFreeFrames)
    {
    }

    /**
     * Processes the symbols with the polarity.  Random payload data produces occasional chance acquisitions, which the
     * synchronizer drops again, so a polarity is accepted when it produces frames with error free sync symbols.
     */
    private static Result synchronize(Polarity polarity, float[] symbols)
    {
        int[] errorFree = new int[1];
        FrameSynchronizer synchronizer = new FrameSynchronizer(new IFrameListener()
        {
            @Override
            public void processFrame(float[] frame, long timestamp)
            {
                for(int x = 1; x < TetrapolSoftSyncDetector.SYNC_LENGTH; x++)
                {
                    if((frame[x] > 0) != TetrapolSoftSyncDetector.SYNC_SYMBOLS[x])
                    {
                        return;
                    }
                }

                errorFree[0]++;
            }

            @Override
            public void syncLost()
            {
            }
        });
        synchronizer.setPolarity(polarity);

        for(float symbol : symbols)
        {
            synchronizer.process(symbol);
        }

        return new Result(synchronizer, errorFree[0]);
    }

    @Test
    public void defaultIsDownlink()
    {
        assertEquals(Polarity.DOWNLINK, new DecodeConfigTetrapol().getPolarity());
        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        config.setPolarity(null);
        assertEquals(Polarity.DOWNLINK, config.getPolarity());
    }

    @Test
    public void downlinkAcceptsOnlyDownlinkPolarity()
    {
        Result downlink = synchronize(Polarity.DOWNLINK, downlinkSymbols());
        assertTrue(downlink.errorFreeFrames() >= FRAMES - 1, "Error free frames " + downlink.errorFreeFrames());
        assertFalse(downlink.synchronizer().isInverted());

        //A spectral image (opposite polarity) is rejected
        Result image = synchronize(Polarity.DOWNLINK, invert(downlinkSymbols()));
        assertTrue(image.errorFreeFrames() <= 2, "Error free frames " + image.errorFreeFrames());
    }

    @Test
    public void uplinkAcceptsOnlyUplinkPolarity()
    {
        Result uplink = synchronize(Polarity.UPLINK, invert(downlinkSymbols()));
        assertTrue(uplink.errorFreeFrames() >= FRAMES - 1, "Error free frames " + uplink.errorFreeFrames());
        assertTrue(uplink.synchronizer().isInverted());

        Result image = synchronize(Polarity.UPLINK, downlinkSymbols());
        assertTrue(image.errorFreeFrames() <= 2, "Error free frames " + image.errorFreeFrames());
    }

    @Test
    public void automaticAcceptsBothPolarities()
    {
        Result normal = synchronize(Polarity.AUTOMATIC, downlinkSymbols());
        assertTrue(normal.errorFreeFrames() >= FRAMES - 1, "Error free frames " + normal.errorFreeFrames());
        assertFalse(normal.synchronizer().isInverted());

        Result inverted = synchronize(Polarity.AUTOMATIC, invert(downlinkSymbols()));
        assertTrue(inverted.errorFreeFrames() >= FRAMES - 1, "Error free frames " + inverted.errorFreeFrames());
        assertTrue(inverted.synchronizer().isInverted());
    }
}
