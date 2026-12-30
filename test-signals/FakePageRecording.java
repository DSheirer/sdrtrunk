import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Builds a baseband I/Q recording (16-bit stereo WAV) of NBFM transmissions for testing the station alert in the
 * SDRTrunk recording tuner.
 *
 * Usage: java FakePageRecording.java <voice clip folder> <output.wav>
 *
 * Recording center frequency 461.500 MHz, channel 461.575 MHz (+75 kHz), 250 kHz sample rate.
 */
public class FakePageRecording
{
    static final double AUDIO_RATE = 8000.0;
    static final double IQ_RATE = 250_000.0;
    static final double CHANNEL_OFFSET = 75_000.0;
    static final double PEAK_DEVIATION = 2500.0;
    static final double TONE_LEVEL = 0.8;
    static final double CTCSS_FREQUENCY = 100.0;
    static final double CTCSS_LEVEL = 0.14;
    static final double CARRIER_AMPLITUDE = 0.5;
    static final double NOISE_SIGMA = 0.03;
    static final double LANE_A = 1153.4;
    static final double LANE_B = 1357.6;
    static final double NEIGHBOR_A = 1122.5;

    record Event(double start, double end, String label) {}

    public static void main(String[] args) throws Exception
    {
        File clips = new File(args[0]);
        File output = new File(args[1]);
        float[] traffic = loadClip(new File(clips, "traffic.wav"));
        float[] dispatch = loadClip(new File(clips, "dispatch.wav"));
        float[] followup = loadClip(new File(clips, "followup.wav"));
        float[] late = loadClip(new File(clips, "late.wav"));

        double total = 72.0;
        int audioLength = (int)(total * AUDIO_RATE);
        float[] audio = new float[audioLength];
        boolean[] carrier = new boolean[audioLength];
        List<Event> events = new ArrayList<>();

        //Routine traffic: muted when the alert is closed
        double t = transmission(audio, carrier, 2.0, events, "Routine traffic (no page) - muted when CLOSED",
            silence(0.4), traffic, silence(0.4));

        //Neighboring station page, tone A off by 2.7%: never alerts
        t = transmission(audio, carrier, t + 2.0, events, "Neighbor page A 1122.5 / B 1357.6 - no alert",
            silence(0.3), tone(NEIGHBOR_A, 1.0), tone(LANE_B, 3.0), silence(0.5));

        //Lane page sent twice, then dispatch
        double pageStart = t + 2.5;
        t = transmission(audio, carrier, pageStart, events, "LANE PAGE x2 then dispatch - alert twice, audio opens",
            silence(0.3), tone(LANE_A, 1.0), tone(LANE_B, 3.0), tone(LANE_A, 1.0), tone(LANE_B, 3.0),
            silence(0.4), dispatch, silence(0.5));
        double tonesEnd = pageStart + 0.3 + 8.0;
        events.add(new Event(tonesEnd, tonesEnd + 30.0, "30 second hold after tones end"));

        //Inside the hold: plays
        t = transmission(audio, carrier, tonesEnd + 21.0, events, "Follow-up inside the 30 s hold - plays",
            silence(0.3), followup, silence(0.4));

        //After the hold: muted
        transmission(audio, carrier, tonesEnd + 34.0, events, "Transmission after the hold - muted when CLOSED",
            silence(0.3), late, silence(0.4));

        writeIQ(audio, carrier, output);

        System.out.println("Wrote " + output + " (" + total + " s, " + (int)IQ_RATE + " Hz, center 461.500 MHz)");
        System.out.println("Timeline:");

        for(Event event : events)
        {
            System.out.printf("  %5.1f - %5.1f s  %s%n", event.start(), event.end(), event.label());
        }
    }

    static double transmission(float[] audio, boolean[] carrier, double start, List<Event> events, String label,
                               float[]... parts)
    {
        int position = (int)(start * AUDIO_RATE);

        for(float[] part : parts)
        {
            for(float sample : part)
            {
                double ctcss = CTCSS_LEVEL * Math.sin(2 * Math.PI * CTCSS_FREQUENCY * position / AUDIO_RATE);
                audio[position] = (float)(sample + ctcss);
                carrier[position] = true;
                position++;
            }
        }

        double end = position / AUDIO_RATE;
        events.add(new Event(start, end, label));
        return end;
    }

    static float[] silence(double seconds)
    {
        return new float[(int)(seconds * AUDIO_RATE)];
    }

    static float[] tone(double frequency, double seconds)
    {
        float[] samples = new float[(int)(seconds * AUDIO_RATE)];

        for(int x = 0; x < samples.length; x++)
        {
            samples[x] = (float)(TONE_LEVEL * Math.sin(2 * Math.PI * frequency * x / AUDIO_RATE));
        }

        return samples;
    }

    static float[] loadClip(File file) throws Exception
    {
        try(AudioInputStream source = AudioSystem.getAudioInputStream(file))
        {
            AudioFormat format = source.getFormat();

            if(format.getSampleRate() != AUDIO_RATE || format.getChannels() != 1 || format.getSampleSizeInBits() != 16)
            {
                throw new IllegalArgumentException(file + " must be 8 kHz 16-bit mono: " + format);
            }

            ByteBuffer buffer = ByteBuffer.wrap(source.readAllBytes()).order(
                format.isBigEndian() ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
            float[] samples = new float[buffer.remaining() / 2];
            float peak = 1e-6f;

            for(int x = 0; x < samples.length; x++)
            {
                samples[x] = buffer.getShort() / 32768.0f;
                peak = Math.max(peak, Math.abs(samples[x]));
            }

            for(int x = 0; x < samples.length; x++)
            {
                samples[x] = samples[x] / peak * 0.85f;
            }

            return samples;
        }
    }

    static void writeIQ(float[] audio, boolean[] carrier, File output) throws IOException
    {
        long frames = (long)(audio.length / AUDIO_RATE * IQ_RATE);
        long dataBytes = frames * 4;
        Random random = new Random(42);
        double phase = 0;
        double step = AUDIO_RATE / IQ_RATE;

        try(OutputStream out = new BufferedOutputStream(new FileOutputStream(output), 1 << 20))
        {
            ByteBuffer header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
            header.put("RIFF".getBytes()).putInt((int)(36 + dataBytes)).put("WAVE".getBytes());
            header.put("fmt ".getBytes()).putInt(16).putShort((short)1).putShort((short)2);
            header.putInt((int)IQ_RATE).putInt((int)IQ_RATE * 4).putShort((short)4).putShort((short)16);
            header.put("data".getBytes()).putInt((int)dataBytes);
            out.write(header.array());

            ByteBuffer frame = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);

            for(long n = 0; n < frames; n++)
            {
                double position = n * step;
                int index = (int)position;
                double fraction = position - index;
                int next = Math.min(index + 1, audio.length - 1);
                double modulation = audio[index] + (audio[next] - audio[index]) * fraction;
                boolean keyed = carrier[index];

                phase += 2 * Math.PI * (CHANNEL_OFFSET + PEAK_DEVIATION * modulation) / IQ_RATE;

                if(phase > Math.PI)
                {
                    phase -= 2 * Math.PI;
                }

                double i = NOISE_SIGMA * random.nextGaussian();
                double q = NOISE_SIGMA * random.nextGaussian();

                if(keyed)
                {
                    i += CARRIER_AMPLITUDE * Math.cos(phase);
                    q += CARRIER_AMPLITUDE * Math.sin(phase);
                }

                frame.clear();
                frame.putShort((short)Math.max(-32767, Math.min(32767, i * 32767)));
                frame.putShort((short)Math.max(-32767, Math.min(32767, q * 32767)));
                out.write(frame.array());
            }
        }
    }
}
