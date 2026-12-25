package io.github.dsheirer.module.decode.opensky;

import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OpenSkySequenceDetectorTest
{
    @Test
    void tracksAnUnknownInitialPhaseAndResetsBetweenSlots()
    {
        Random rng = new Random(42);
        OpenSkySequenceDetector detector = new OpenSkySequenceDetector(0.92, 0.05, 0.75);
        for(int trial = 0; trial < 10; trial++)
        {
            double angle = rng.nextDouble() * 2 * Math.PI;
            int[] levels = rng.ints(OpenSkySlot.LENGTH, 0, 4).toArray();
            float[] samples = new float[levels.length * 8];
            for(int i = 0; i < levels.length; i++)
            {
                double phase = (2 * levels[i] - 3) * 0.92 + 0.05;
                for(int j = 0; j < 4; j++)
                {
                    double center = angle + phase * (j + 0.5) / 4;
                    samples[i * 8 + 2 * j] = (float)(Math.cos(center) + 0.05 * rng.nextGaussian());
                    samples[i * 8 + 2 * j + 1] = (float)(Math.sin(center) + 0.05 * rng.nextGaussian());
                }
                angle += phase;
            }
            assertArrayEquals(levels, detector.detect(samples));
        }
        assertThrows(IllegalArgumentException.class, () -> detector.detect(new float[2]));
        assertThrows(IllegalArgumentException.class, () -> new OpenSkySequenceDetector(1, 0, 1));
    }
}
