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

package io.github.dsheirer.gui.viewer;

import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.record.binary.BinaryReader;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import io.github.dsheirer.source.wave.IQRecording;
import io.github.dsheirer.source.wave.IQSampleDecoder;
import io.github.dsheirer.source.wave.IQSampleFormat;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Queue;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.stage.FileChooser;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.UnsupportedAudioFileException;

/**
 * Reads a demodulated bitstream for the message recording viewers, either from a demodulated bitstream (.bits)
 * recording, or by demodulating a channel baseband I/Q recording (.wav or raw I/Q) with the protocol's decoder.
 *
 * A baseband recording is streamed through the decoder in the same way as a channel in the application, and the
 * decoder's demodulated bitstream buffers (the same buffers that the application writes to a .bits recording) are
 * the buffers provided by this reader, so a viewer processes a baseband recording in the same way as the .bits
 * recording that the application would have made from it.  The decoder also decodes the messages, which a viewer can
 * use in place of its own processing of the bitstream, to see the messages that the application decodes.
 *
 * The reader can be cancelled from another thread, after which it provides no more buffers.
 */
public abstract class RecordingReader implements Iterator<ByteBuffer>, AutoCloseable
{
    /**
     * Buffer size for buffers read from a .bits recording.
     */
    private static final int BITS_BUFFER_SIZE = 200;

    /**
     * Number of complex sample frames to read from a baseband recording on each read.
     */
    private static final int BASEBAND_READ_FRAMES = 8192;

    /**
     * Frequency in the file name of a .bits or .wav recording made by the application: a date and time stamp followed
     * by a 9 digit frequency.
     */
    private static final Pattern FILE_FREQUENCY_PATTERN = Pattern.compile("\\d{8}_\\d{6}_(\\d{9})");

    /**
     * Start date and time in the file name of a recording: yyyyMMdd_HHmmss (application recordings, local time),
     * yyyyMMdd-HHmmss (application SDRSharp .iq recordings, local time), or yyyyMMdd_HHmmssZ (SDRSharp, UTC).
     */
    private static final Pattern FILE_TIMESTAMP_PATTERN = Pattern.compile("(?<!\\d)(\\d{8})[_-](\\d{6})(Z?)(?!\\d)");
    private static final DateTimeFormatter FILE_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private static final String[] BASEBAND_EXTENSIONS = concat(new String[]{"*.wav"}, IQRecording.getExtensionGlobs());
    private static final String[] BITS_EXTENSIONS = {"*.bits"};
    private static final String[] RECORDING_EXTENSIONS = concat(BITS_EXTENSIONS, BASEBAND_EXTENSIONS);

    private volatile boolean mCancelled = false;

    /**
     * Adds the extension filters for the supported recording types to the file chooser, selecting the filter for
     * all supported recording types.
     * @param fileChooser to configure
     */
    public static void addExtensionFilters(FileChooser fileChooser)
    {
        FileChooser.ExtensionFilter recordings = new FileChooser.ExtensionFilter(
            "Bitstream or Channel Baseband Recording (*.bits, *.wav, *.iq, *.cs16, *.cu8, *.cs8, *.cf32)",
            RECORDING_EXTENSIONS);
        FileChooser.ExtensionFilter bits = new FileChooser.ExtensionFilter(
            "Demodulated Bitstream Recording (*.bits)", BITS_EXTENSIONS);
        FileChooser.ExtensionFilter baseband = new FileChooser.ExtensionFilter(
            "Channel Baseband I/Q Recording (*.wav, *.iq, *.cs16, *.cu8, *.cs8, *.cf32)", BASEBAND_EXTENSIONS);
        FileChooser.ExtensionFilter all = new FileChooser.ExtensionFilter("All Files *.*", "*.*");
        fileChooser.getExtensionFilters().addAll(recordings, bits, baseband, all);
        fileChooser.setSelectedExtensionFilter(recordings);
    }

    /**
     * Joins the arrays
     */
    private static String[] concat(String[] first, String[] second)
    {
        String[] joined = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, joined, first.length, second.length);
        return joined;
    }

    /**
     * Indicates if the file is a channel baseband I/Q recording (.wav or raw I/Q), otherwise the file is treated as a
     * demodulated bitstream (.bits) recording.
     * @param file to test
     * @return true if baseband
     */
    public static boolean isBaseband(File file)
    {
        if(file == null)
        {
            return false;
        }

        String name = file.getName().toLowerCase();
        return name.endsWith(".wav") || IQRecording.hasIQExtension(file);
    }

    /**
     * Channel frequency from the recording file name, either an application .bits or .wav recording with a date and
     * time stamp followed by the frequency, or an raw I/Q recording.
     * @param file to parse
     * @return frequency or zero if the frequency can't be parsed from the file name.
     */
    public static long getFrequency(File file)
    {
        if(file == null)
        {
            return 0;
        }

        if(IQRecording.hasIQExtension(file))
        {
            IQRecording recording = IQRecording.parse(file);

            if(recording != null)
            {
                return recording.getCenterFrequency();
            }
        }

        Matcher m = FILE_FREQUENCY_PATTERN.matcher(file.getName());

        if(m.find())
        {
            try
            {
                return Long.parseLong(m.group(1));
            }
            catch(NumberFormatException e)
            {
                //Fall through
            }
        }

        return 0;
    }

    /**
     * Recording start time from the date and time stamp in the recording file name.
     * @param file to parse
     * @return start time in milliseconds since epoch or zero if the file name doesn't have a date and time stamp.
     */
    public static long getStartTimestamp(File file)
    {
        if(file != null)
        {
            Matcher m = FILE_TIMESTAMP_PATTERN.matcher(file.getName());

            while(m.find())
            {
                try
                {
                    LocalDateTime dateTime = LocalDateTime.parse(m.group(1) + m.group(2), FILE_TIMESTAMP_FORMATTER);
                    ZoneId zone = m.group(3).isEmpty() ? ZoneId.systemDefault() : ZoneOffset.UTC;
                    return dateTime.atZone(zone).toInstant().toEpochMilli();
                }
                catch(Exception e)
                {
                    //Not a valid date and time - keep looking
                }
            }
        }

        return 0;
    }

    /**
     * Opens a reader for the recording file.  A baseband recording (.wav or raw I/Q) is demodulated with a decoder from
     * the supplier, and any other file is read as a demodulated bitstream (.bits) recording.
     * @param file to read
     * @param decoderSupplier to create the protocol decoder that demodulates a baseband recording.  The decoder must
     * also implement IByteBufferProvider, IComplexSamplesListener and ISourceEventListener.
     * @param startTimestamp of the recording, for the timestamps of the baseband samples provided to the decoder.
     * @return reader
     * @throws IOException if the file can't be opened or a baseband recording is in an unsupported format or has a
     * sample rate that the decoder doesn't support.
     */
    public static RecordingReader open(File file, Supplier<? extends Decoder> decoderSupplier,
                                       long startTimestamp) throws IOException
    {
        if(isBaseband(file))
        {
            return new BasebandReader(file, decoderSupplier.get(), startTimestamp);
        }

        return new BitsReader(file);
    }

    /**
     * Indicates if this reader is demodulating a baseband recording.
     */
    public abstract boolean isBaseband();

    /**
     * Decoder that demodulates the baseband recording, or null for a .bits recording.
     */
    public abstract Decoder getDecoder();

    /**
     * Fraction of the recording that has been read, 0.0 to 1.0.
     */
    public abstract double getProgress();

    /**
     * Cancels reading so that no more buffers are provided.  This method can be invoked from any thread.
     */
    public void cancel()
    {
        mCancelled = true;
    }

    /**
     * Indicates if the reader was cancelled.
     */
    public boolean isCancelled()
    {
        return mCancelled;
    }

    /**
     * Reads a demodulated bitstream (.bits) recording.
     */
    private static class BitsReader extends RecordingReader
    {
        private final BinaryReader mBinaryReader;
        private final long mLength;

        private BitsReader(File file) throws IOException
        {
            mBinaryReader = new BinaryReader(file.toPath(), BITS_BUFFER_SIZE);
            mLength = file.length();
        }

        @Override
        public boolean isBaseband()
        {
            return false;
        }

        @Override
        public Decoder getDecoder()
        {
            return null;
        }

        @Override
        public double getProgress()
        {
            return mLength > 0 ? Math.min(1.0, (double)mBinaryReader.getByteCounter() / mLength) : 1.0;
        }

        @Override
        public boolean hasNext()
        {
            return !isCancelled() && mBinaryReader.hasNext();
        }

        @Override
        public ByteBuffer next()
        {
            if(!hasNext())
            {
                throw new NoSuchElementException("End of bitstream recording");
            }

            return mBinaryReader.next();
        }

        @Override
        public void close() throws Exception
        {
            mBinaryReader.close();
        }
    }

    /**
     * Demodulates a channel baseband I/Q recording (.wav or raw I/Q) with the protocol decoder, providing the decoder's
     * demodulated bitstream buffers as they're produced.
     */
    private static class BasebandReader extends RecordingReader
    {
        private final Queue<ByteBuffer> mBuffers = new ArrayDeque<>();
        private final AudioInputStream mInputStream;
        private final Decoder mDecoder;
        private final Listener<ComplexSamples> mSamplesListener;
        private final float mSampleRate;
        private final int mFrameSize;
        private final IQSampleFormat mSampleFormat;
        private final long mLength;
        private final long mStartTimestamp;
        private final byte[] mReadBuffer;
        private long mBytesRead = 0;
        private boolean mEndOfFile = false;

        private BasebandReader(File file, Decoder decoder, long startTimestamp) throws IOException
        {
            if(!(decoder instanceof IByteBufferProvider byteBufferProvider) ||
               !(decoder instanceof IComplexSamplesListener complexSamplesListener) ||
               !(decoder instanceof ISourceEventListener sourceEventListener))
            {
                throw new IOException("The " + (decoder == null ? "null" : decoder.getDecoderType()) +
                    " decoder can't demodulate a baseband recording");
            }

            try
            {
                mInputStream = ComplexWaveSource.getAudioInputStream(file);
            }
            catch(UnsupportedAudioFileException e)
            {
                throw new IOException("Unsupported baseband recording file format: " + file.getName(), e);
            }

            AudioFormat format = mInputStream.getFormat();

            mSampleFormat = IQSampleFormat.fromAudioFormat(format);

            if(mSampleFormat == null)
            {
                mInputStream.close();
                throw new IOException("Unsupported baseband recording format - expected 2 channel (I/Q) 8-bit, " +
                    "16-bit or 32-bit float samples but found " + format.getChannels() + " channel " +
                    format.getSampleSizeInBits() + "-bit " + format.getEncoding() + " samples");
            }

            mFrameSize = format.getFrameSize();
            mReadBuffer = new byte[mFrameSize * BASEBAND_READ_FRAMES];
            mSampleRate = format.getSampleRate();
            long frames = mInputStream.getFrameLength();
            mLength = frames > 0 ? frames * mFrameSize : file.length();
            mStartTimestamp = startTimestamp;
            mDecoder = decoder;
            mSamplesListener = complexSamplesListener.getComplexSamplesListener();

            //The decoder provides buffers that are filled and flipped and that it doesn't reuse.  Copy the remaining
            //bytes of each one to a buffer whose backing array is exactly the buffer contents, since viewers process
            //the buffer's backing array.
            byteBufferProvider.setBufferListener(buffer -> {
                byte[] bytes = new byte[buffer.remaining()];
                buffer.get(bytes);

                if(bytes.length > 0)
                {
                    mBuffers.add(ByteBuffer.wrap(bytes));
                }
            });

            try
            {
                //Sample rate change notification, as from a channel source that hasn't applied the decoder's channel
                //filter.
                sourceEventListener.getSourceEventListener().receive(SourceEvent.sampleRateChange(mSampleRate));
            }
            catch(IllegalArgumentException | IllegalStateException e)
            {
                mInputStream.close();
                throw new IOException("Baseband recording sample rate [" + mSampleRate + "] is not supported by the " +
                    decoder.getDecoderType() + " decoder: " + e.getMessage(), e);
            }

            decoder.start();
        }

        @Override
        public boolean isBaseband()
        {
            return true;
        }

        @Override
        public Decoder getDecoder()
        {
            return mDecoder;
        }

        @Override
        public double getProgress()
        {
            return mLength > 0 ? Math.min(1.0, (double)mBytesRead / mLength) : 1.0;
        }

        /**
         * Reads and demodulates baseband samples until the decoder produces a bitstream buffer or the end of the
         * recording is reached.
         */
        @Override
        public boolean hasNext()
        {
            if(isCancelled())
            {
                return false;
            }

            while(mBuffers.isEmpty() && !mEndOfFile && !isCancelled())
            {
                readAndDemodulate();
            }

            return !isCancelled() && !mBuffers.isEmpty();
        }

        @Override
        public ByteBuffer next()
        {
            if(!hasNext())
            {
                throw new NoSuchElementException("End of baseband recording");
            }

            return mBuffers.poll();
        }

        /**
         * Reads the next block of samples from the recording and sends them to the decoder.
         */
        private void readAndDemodulate()
        {
            try
            {
                //Fill the block, and trim a final partial block to an even number of sample frames since some
                //demodulators decimate by 2 and require an even sample count, as tuner channel buffers always have.
                int bytesRead = mInputStream.readNBytes(mReadBuffer, 0, mReadBuffer.length);
                bytesRead -= bytesRead % (2 * mFrameSize);

                if(bytesRead <= 0)
                {
                    endOfFile();
                    return;
                }

                //Timestamp of the first sample in this block, from the start of the recording.
                long timestamp = mStartTimestamp + (long)((mBytesRead / mFrameSize) * 1000.0 / mSampleRate);
                mBytesRead += bytesRead;

                float[] samples = IQSampleDecoder.decode(mSampleFormat, mReadBuffer, bytesRead);
                Iterator<ComplexSamples> iterator = new FloatNativeBuffer(samples, timestamp,
                    mSampleRate / 1000.0f).iterator();

                while(iterator.hasNext())
                {
                    mSamplesListener.receive(iterator.next());
                }
            }
            catch(IOException ioe)
            {
                endOfFile();
                throw new IllegalStateException("Error reading baseband recording: " + ioe.getMessage(), ioe);
            }
        }

        /**
         * Stops the decoder at the end of the recording.
         */
        private void endOfFile()
        {
            if(!mEndOfFile)
            {
                mEndOfFile = true;
                mDecoder.stop();
            }
        }

        @Override
        public void close() throws Exception
        {
            endOfFile();
            mInputStream.close();
        }
    }
}
