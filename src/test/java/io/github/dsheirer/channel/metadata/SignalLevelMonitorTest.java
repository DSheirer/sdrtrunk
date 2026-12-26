package io.github.dsheirer.channel.metadata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.settings.SettingsType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SignalLevelMonitorTest
{
    private static ComplexSamples samples(float level)
    {
        float[] i = new float[1000];
        float[] q = new float[1000];
        Arrays.fill(i, level);
        return new ComplexSamples(i, q, 0);
    }

    @Test
    void fullScaleIsZeroDb()
    {
        assertEquals(0.0, SignalLevelMonitor.toDb(1.0), 1e-9);
        assertEquals(-20.0, SignalLevelMonitor.toDb(0.01), 1e-9);
        assertTrue(Double.isInfinite(SignalLevelMonitor.toDb(0)));
    }

    @Test
    void measuresOneBufferPerInterval()
    {
        AtomicLong clock = new AtomicLong(10_000);
        List<Double> levels = new ArrayList<>();
        SignalLevelMonitor monitor = new SignalLevelMonitor(() -> true, levels::add, () -> {}, clock::get);

        monitor.getComplexSamplesListener().receive(samples(0.1f));
        clock.addAndGet(999);
        monitor.getComplexSamplesListener().receive(samples(1.0f));
        assertEquals(List.of(-20.0), levels.stream().map(l -> Math.round(l * 100) / 100.0).toList());

        clock.addAndGet(1);
        monitor.getComplexSamplesListener().receive(samples(1.0f));
        assertEquals(2, levels.size());
        assertEquals(0.0, levels.get(1), 0.01);
    }

    @Test
    void listenerIsTheSameInstance()
    {
        SignalLevelMonitor monitor = new SignalLevelMonitor(() -> true, level -> {}, () -> {});
        assertSame(monitor.getComplexSamplesListener(), monitor.getComplexSamplesListener());
    }

    @Test
    void resetAndStopClearTheLevel()
    {
        AtomicLong clock = new AtomicLong(10_000);
        List<Double> levels = new ArrayList<>();
        AtomicInteger clears = new AtomicInteger();
        SignalLevelMonitor monitor = new SignalLevelMonitor(() -> true, levels::add, clears::incrementAndGet,
            clock::get);

        monitor.reset();
        assertEquals(0, clears.get());

        monitor.getComplexSamplesListener().receive(samples(0.1f));
        monitor.reset();
        assertEquals(1, clears.get());

        //Measures again right away after a reset
        monitor.getComplexSamplesListener().receive(samples(0.1f));
        assertEquals(2, levels.size());

        monitor.stop();
        monitor.stop();
        assertEquals(2, clears.get());
    }

    @Test
    void turningTheSettingOffClearsWithoutBuffers()
    {
        AtomicBoolean enabled = new AtomicBoolean(true);
        AtomicInteger clears = new AtomicInteger();
        SignalLevelMonitor monitor = new SignalLevelMonitor(enabled::get, level -> {}, clears::incrementAndGet);

        monitor.getComplexSamplesListener().receive(samples(0.1f));
        monitor.settingsUpdated(SettingsType.TUNER);
        assertEquals(0, clears.get());

        enabled.set(false);
        monitor.settingsUpdated(SettingsType.PLAYBACK);
        assertEquals(0, clears.get());
        monitor.settingsUpdated(SettingsType.TUNER);
        assertEquals(1, clears.get());
    }

    @Test
    void stoppingDuringAMeasurementClearsTheLevelItSends()
    {
        List<String> calls = new ArrayList<>();
        SignalLevelMonitor[] monitor = new SignalLevelMonitor[1];
        monitor[0] = new SignalLevelMonitor(() -> true, level -> {
            calls.add("level");
            //The channel stops on another thread while this buffer's level is being sent
            monitor[0].stop();
        }, () -> calls.add("clear"));

        monitor[0].getComplexSamplesListener().receive(samples(0.1f));
        assertEquals("clear", calls.get(calls.size() - 1));
    }

    @Test
    void stoppedMeasuresNothingUntilStarted()
    {
        List<Double> levels = new ArrayList<>();
        SignalLevelMonitor monitor = new SignalLevelMonitor(() -> true, levels::add, () -> {});

        monitor.stop();
        monitor.getComplexSamplesListener().receive(samples(0.1f));
        assertTrue(levels.isEmpty());

        monitor.start();
        monitor.getComplexSamplesListener().receive(samples(0.1f));
        assertEquals(1, levels.size());
        monitor.stop();
    }

    @Test
    void disabledMeasuresNothingAndClearsOnce()
    {
        AtomicBoolean enabled = new AtomicBoolean(false);
        List<Double> levels = new ArrayList<>();
        AtomicInteger clears = new AtomicInteger();
        SignalLevelMonitor monitor = new SignalLevelMonitor(enabled::get, levels::add, clears::incrementAndGet);

        monitor.getComplexSamplesListener().receive(samples(0.1f));
        assertTrue(levels.isEmpty());
        assertEquals(0, clears.get());

        enabled.set(true);
        monitor.getComplexSamplesListener().receive(samples(0.1f));
        assertEquals(1, levels.size());

        enabled.set(false);
        monitor.getComplexSamplesListener().receive(samples(0.1f));
        monitor.getComplexSamplesListener().receive(samples(0.1f));
        assertEquals(1, clears.get());

        enabled.set(true);
        monitor.getComplexSamplesListener().receive(samples(0.1f));
        assertEquals(2, levels.size());
    }
}
