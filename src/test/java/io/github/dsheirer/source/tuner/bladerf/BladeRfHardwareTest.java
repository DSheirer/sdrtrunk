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
package io.github.dsheirer.source.tuner.bladerf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bladerf.BladeRfDevice;
import io.github.dsheirer.bladerf.Channel;
import io.github.dsheirer.bladerf.RxMux;
import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.buffer.SignedByteNativeBuffer;
import io.github.dsheirer.libusb.UsbContext;
import io.github.dsheirer.libusb.UsbDeviceInfo;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.manager.UsbDeviceLookup;
import io.github.dsheirer.source.tuner.manager.UsbPortAddress;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Streams from a bladeRF through the tuner controller with the FPGA's 12-bit counter in place of the ADC, and checks
 * every sample, so that any dropped sample is counted, including drops too small for the sample drop monitor.  Also
 * checks that the gain set before the stream starts is the gain in use while streaming.
 *
 * Needs a bladeRF on USB, so it only runs when BLADERF_HARDWARE_TEST=1:
 *
 *   BLADERF_HARDWARE_TEST=1 ./gradlew test --tests '*BladeRfHardwareTest' --rerun
 *
 * BLADERF_HARDWARE_SECONDS sets the time per rate (default 20) and BLADERF_HARDWARE_RATES the rates in Hz (default
 * 10000000,61440000,122880000).  BLADERF_HARDWARE_FORMATS sets the sample formats run at each rate (default AUTO, or
 * e.g. AUTO,SC16,SC8); a format that can't be used at a rate is skipped.  BLADERF_HARDWARE_SWITCH=SC8 (or SC16, AUTO)
 * changes the format halfway through each run while streaming.  The first second of the stream, and of each format
 * after a change, may have one discontinuity; there must be none after it.  Each run gets a newly started tuner, as
 * when sdrtrunk starts, unless BLADERF_HARDWARE_SAME_TUNER=1, which changes the rate and format of one tuner, as the
 * tuner editor does.
 * BLADERF_HARDWARE_PRINT=N reports the first N samples of each rate.  Results are appended to
 * build/bladerf-hardware.txt.  The FPGA keeps the counter across opens, so the test sets the mux back to baseband when
 * it's done.
 */
@EnabledIfEnvironmentVariable(named = "BLADERF_HARDWARE_TEST", matches = "1|true")
class BladeRfHardwareTest
{
    private static final Path REPORT = Path.of("build", "bladerf-hardware.txt");
    private static final int GAIN = 30;

    @Test
    void streamsEverySampleAndKeepsTheGain() throws Exception
    {
        int seconds = Integer.parseInt(System.getenv().getOrDefault("BLADERF_HARDWARE_SECONDS", "20"));
        boolean sameTuner = System.getenv().getOrDefault("BLADERF_HARDWARE_SAME_TUNER", "0").matches("1|true");
        List<BladeRfSampleRate> rates = new ArrayList<>();

        for(String rate: System.getenv().getOrDefault("BLADERF_HARDWARE_RATES", "10000000,61440000,122880000").split(","))
        {
            rates.add(rateOf(Long.parseLong(rate.trim())));
        }

        List<BladeRfSampleFormat> formats = new ArrayList<>();

        for(String format: System.getenv().getOrDefault("BLADERF_HARDWARE_FORMATS", "AUTO").split(","))
        {
            formats.add(BladeRfSampleFormat.valueOf(format.trim()));
        }

        String switchTo = System.getenv("BLADERF_HARDWARE_SWITCH");
        BladeRfSampleFormat switchFormat = switchTo == null || switchTo.isBlank() ? null :
                BladeRfSampleFormat.valueOf(switchTo.trim());
        UsbDeviceInfo usb = findBladeRf();
        List<String> failures = new ArrayList<>();
        BladeRfTunerController controller = null;

        try
        {
            for(BladeRfSampleRate rate: rates)
            {
                for(BladeRfSampleFormat format: formats)
                {
                    if(controller == null)
                    {
                        controller = start(usb);
                    }

                    Result result = run(controller, rate, format, switchFormat, seconds, sameTuner);

                    if(result == null)
                    {
                        report(rate + " " + format + ": skipped - " + format.getRestriction(true,
                                rate.isOversampled()));
                        continue;
                    }

                    String line = result.toString();
                    report(line);

                    if(result.discontinuities > 0 || result.startDiscontinuities > result.windows ||
                        result.gainWhileStreaming != GAIN)
                    {
                        failures.add(line);
                    }

                    if(!sameTuner)
                    {
                        stop(controller);
                        controller = null;
                    }
                }
            }
        }
        finally
        {
            if(controller != null)
            {
                stop(controller);
            }
        }

        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static BladeRfTunerController start(UsbDeviceInfo usb) throws Exception
    {
        BladeRfTunerController controller = new BladeRfTunerController(usb.busNumber(), UsbPortAddress.of(usb),
                new ITunerErrorListener()
                {
                    @Override
                    public void setErrorMessage(String errorMessage)
                    {
                        report("tuner error: " + errorMessage);
                    }

                    @Override
                    public void tunerRemoved()
                    {
                    }
                });

        controller.start();
        return controller;
    }

    private static void stop(BladeRfTunerController controller) throws ReflectiveOperationException
    {
        try
        {
            BladeRfDevice device = device(controller);

            if(device != null)
            {
                device.setRxMux(RxMux.BASEBAND);
            }
        }
        catch(Exception e)
        {
            report("can't set the RX mux back to baseband: " + e);
        }

        controller.stop();
    }

    /**
     * Streams the counter at the rate and format, or returns null if the format can't be used at the rate.
     */
    private static Result run(BladeRfTunerController controller, BladeRfSampleRate rate, BladeRfSampleFormat format,
                              BladeRfSampleFormat switchTo, int seconds, boolean sameTuner) throws Exception
    {
        CounterCheck check = new CounterCheck(rate.getRate());
        controller.setSampleRate(rate);

        if(!controller.isAllowed(format))
        {
            return null;
        }

        controller.setSampleFormat(format);
        BladeRfSampleFormat streamFormat = controller.getStreamSampleFormat();
        controller.setGain(GAIN);
        assertEquals(rate, controller.getBladeRfSampleRate());
        BladeRfDevice device = device(controller);
        device.setRxMux(RxMux.COUNTER_12BIT);
        int gainBefore = device.gain(Channel.RX0);

        Thread checker = Thread.ofPlatform().name("bladerf-counter-check").start(check);
        long start = System.nanoTime();
        controller.addBufferListener(check);
        Thread.sleep(500);
        int gainWhileStreaming = device(controller).gain(Channel.RX0);
        String switched = "";

        if(switchTo != null && controller.isAllowed(switchTo))
        {
            Thread.sleep(seconds * 500L - 500);
            BladeRfSampleFormat before = controller.getStreamSampleFormat();
            controller.setSampleFormat(switchTo);
            switched = ", then " + switchTo + " (" + before + " to " + controller.getStreamSampleFormat() + ")";
            Thread.sleep(seconds * 500L);
        }
        else
        {
            Thread.sleep(seconds * 1000L - 500);
        }

        controller.removeBufferListener(check);
        double elapsed = (System.nanoTime() - start) / 1e9;
        check.finish();
        checker.join(10_000);

        return new Result(rate, format + " (" + streamFormat + ")" + switched, sameTuner,
                device(controller).fpgaVersion().toString(), check.mSamples.get(), elapsed, check.mWindows,
                check.mStartDiscontinuities, check.mStartLost, check.mDiscontinuities.get(), check.mLost,
                check.mSkipped.get(), monitorDrops(controller), gainBefore,
                gainWhileStreaming, check.firstGaps());
    }

    private static BladeRfSampleRate rateOf(long hertz)
    {
        for(BladeRfSampleRate rate: BladeRfSampleRate.values())
        {
            if(rate.getRate() == hertz)
            {
                return rate;
            }
        }

        throw new IllegalArgumentException("No bladeRF sample rate of [" + hertz + "] Hz");
    }

    private static UsbDeviceInfo findBladeRf() throws Exception
    {
        try(UsbContext usb = UsbDeviceLookup.createContext())
        {
            for(UsbDeviceInfo device: UsbDeviceLookup.devices(usb))
            {
                if(TunerClass.lookup((short)device.vendorId(), (short)device.productId()) == TunerClass.BLADERF)
                {
                    return device;
                }
            }
        }

        throw new IllegalStateException("No bladeRF on USB");
    }

    private static BladeRfDevice device(BladeRfTunerController controller) throws ReflectiveOperationException
    {
        Field field = BladeRfTunerController.class.getDeclaredField("mDevice");
        field.setAccessible(true);
        return (BladeRfDevice)field.get(controller);
    }

    private static Field field(Class<?> type, String name)
    {
        try
        {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }
        catch(NoSuchFieldException e)
        {
            throw new IllegalStateException(e);
        }
    }

    private static long monitorDrops(TunerController controller) throws ReflectiveOperationException
    {
        Method method = TunerController.class.getDeclaredMethod("getSampleDropMonitor");
        method.setAccessible(true);
        Object monitor = method.invoke(controller);
        return monitor == null ? -1 : (long)monitor.getClass().getMethod("getTotalDroppedSamples").invoke(monitor);
    }

    private static synchronized void report(String line)
    {
        System.out.println(line);

        try
        {
            Files.createDirectories(REPORT.getParent());
            Files.writeString(REPORT, line + System.lineSeparator(), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        }
        catch(IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    private record Result(BladeRfSampleRate rate, String format, boolean sameTuner, String fpga, long samples,
                          double elapsed, int windows, long startDiscontinuities, long startLost, long discontinuities,
                          long lost,
                          long skippedBuffers, long monitorDrops, int gainBefore,
                          int gainWhileStreaming, List<String> firstGaps)
    {
        @Override
        public String toString()
        {
            return String.format("%s %s%s (FPGA %s): %d samples in %.2f s = %.4f%% of the rate; first second of %d " +
                            "format(s): %d discontinuities, ~%d samples lost; after it: %d discontinuities, ~%d samples " +
                            "lost; buffers not checked (checker behind) %d, drop monitor %d, gain %d dB before the " +
                            "stream, %d dB while streaming (set %d)%s", rate, format,
                    sameTuner ? " after a change" : "", fpga, samples, elapsed,
                    100.0 * samples / elapsed / rate.getRate(), windows, startDiscontinuities, startLost,
                    discontinuities, lost,
                    skippedBuffers, monitorDrops, gainBefore, gainWhileStreaming, GAIN, firstGaps.isEmpty() ? "" :
                            "\n  " + String.join("\n  ", firstGaps));
        }
    }

    /**
     * Checks the counter on its own thread, so that the stream thread only hands the buffers over.  A buffer that
     * doesn't fit in the queue isn't checked, and the check starts again after it, so it isn't taken for a drop.
     */
    private static class CounterCheck implements Listener<INativeBuffer>, Runnable
    {
        private static final INativeBuffer END = new SignedByteNativeBuffer(new byte[2048], 0, 0, 0, 1);
        private static final Field BYTES = field(SignedByteNativeBuffer.class, "mSamples");
        private static final Field FLOATS = field(FloatNativeBuffer.class, "mInterleavedComplexSamples");
        private final BlockingQueue<INativeBuffer> mQueue = new ArrayBlockingQueue<>(256);
        private final AtomicLong mSamples = new AtomicLong();
        private final AtomicLong mDiscontinuities = new AtomicLong();
        private final AtomicLong mSkipped = new AtomicLong();
        private final List<String> mFirstGaps = new ArrayList<>();
        private volatile boolean mResync;
        private int mPrevious;
        private boolean mHavePrevious;
        private int mLastI8;
        private boolean mHaveI8;
        private long mChecked;
        private final double mRate;
        private final long mStartSamples;
        private Class<?> mBufferClass;
        private long mWindowEnd;
        private int mWindows;
        private long mStartDiscontinuities;
        private long mStartLost;
        private long mLost;

        CounterCheck(double rate)
        {
            mRate = rate;
            mStartSamples = (long)rate;
        }
        private final int mPrint = Integer.parseInt(System.getenv().getOrDefault("BLADERF_HARDWARE_PRINT", "0"));
        private final StringBuilder mPrinted = new StringBuilder();

        @Override
        public void receive(INativeBuffer buffer)
        {
            mSamples.addAndGet(buffer.sampleCount());

            if(!mQueue.offer(buffer))
            {
                mSkipped.incrementAndGet();
                mResync = true;
            }
        }

        List<String> firstGaps()
        {
            List<String> lines = new ArrayList<>(mFirstGaps);

            if(!mPrinted.isEmpty())
            {
                lines.addFirst("first samples (I/Q):" + mPrinted);
            }

            return lines;
        }

        void finish() throws InterruptedException
        {
            mQueue.put(END);
        }

        @Override
        public void run()
        {
            try
            {
                for(INativeBuffer buffer = mQueue.poll(30, TimeUnit.SECONDS); buffer != null && buffer != END;
                    buffer = mQueue.poll(30, TimeUnit.SECONDS))
                {
                    if(mResync)
                    {
                        mResync = false;
                        mHavePrevious = false;
                        mHaveI8 = false;
                    }

                    check(buffer);
                }
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        }

        private void check(INativeBuffer buffer)
        {
            //A new sample format starts a new first second
            if(buffer.getClass() != mBufferClass)
            {
                mBufferClass = buffer.getClass();
                mWindows++;
                mWindowEnd = mChecked + mStartSamples;
                mHavePrevious = false;
                mHaveI8 = false;
            }

            try
            {
                if(buffer instanceof SignedByteNativeBuffer)
                {
                    byte[] samples = (byte[])BYTES.get(buffer);

                    for(int x = 0; x < samples.length; x += 2)
                    {
                        check(samples[x], samples[x + 1], true);
                    }
                }
                else if(buffer instanceof FloatNativeBuffer)
                {
                    float[] samples = (float[])FLOATS.get(buffer);

                    for(int x = 0; x < samples.length; x += 2)
                    {
                        check(Math.round(samples[x] * 2048.0f), Math.round(samples[x + 1] * 2048.0f), false);
                    }
                }
                else
                {
                    throw new IllegalStateException("Unexpected buffer " + buffer.getClass());
                }
            }
            catch(IllegalAccessException e)
            {
                throw new IllegalStateException(e);
            }
        }

        private void check(int i, int q, boolean eightBit)
        {
            if(mChecked < mPrint)
            {
                mPrinted.append(' ').append(i).append('/').append(q);
            }

            int next = mPrevious < 2047 ? mPrevious + 1 : -2047;
            int wantI = eightBit ? next >> 4 : next;
            int wantQ = eightBit ? -next >> 4 : -next;

            if(mHavePrevious && (i != wantI || q != wantQ))
            {
                //Lost samples modulo the counter's period of 4095, or of 4096 for 8-bit, to the nearest 16
                long lost = eightBit ? Math.floorMod(i - wantI, 256) * 16L : Math.floorMod(i - next, 4095);

                if(mChecked < mWindowEnd)
                {
                    mStartDiscontinuities++;
                    mStartLost += lost;
                }
                else
                {
                    mDiscontinuities.incrementAndGet();
                    mLost += lost;

                    if(mFirstGaps.size() < 5)
                    {
                        mFirstGaps.add(String.format("gap at %.3f s: expected I %d Q %d, got I %d Q %d", mChecked /
                                mRate, wantI, wantQ, i, q));
                    }
                }

                mHavePrevious = false;
                mHaveI8 = false;
            }

            if(!eightBit)
            {
                mPrevious = i;
                mHavePrevious = true;
            }
            else if(mHavePrevious)
            {
                mPrevious = next;
            }
            else if(mHaveI8 && i != mLastI8)
            {
                //I changed between two samples after the gap: the counter is a multiple of 16 here.
                mPrevious = i * 16;
                mHavePrevious = true;
            }

            mLastI8 = i;
            mHaveI8 = true;
            mChecked++;
        }
    }
}
