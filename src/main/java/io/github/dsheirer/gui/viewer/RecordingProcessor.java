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

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.StuffBitsMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.event.DecodeEventDuplicateDetector;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Processes a recording for a message recording viewer, producing a message package for each decoded message that
 * combines the message with the decoder state events, decode events, channel start requests and audio segments that
 * the message produced.
 *
 * Each protocol implements the decoder for demodulating a baseband recording, the framing of the demodulated
 * bitstream into messages, and the delivery of the messages to the protocol's decoder state(s).  An instance processes
 * a single load of a recording, with the viewer settings captured at construction.
 *
 * The messages come from the protocol's framing of the bitstream (.bits recordings, and baseband recordings by
 * default) or, optionally for a baseband recording, from the decoder that demodulates it, which is the message stream
 * that the application decodes.
 */
public abstract class RecordingProcessor
{
    private final List<MessagePackage> mMessagePackages = new ArrayList<>();
    private final MessagePackager mMessagePackager = new MessagePackager();
    private final DecodeEventDuplicateDetector mDuplicateEventDetector = new DecodeEventDuplicateDetector();
    private final ChannelStateTracker mChannelStateTracker;
    private final ByteArrayOutputStream mBitstream = new ByteArrayOutputStream();
    private final File mFile;
    private final long mStartTimestamp;
    private final long mFrequency;
    private int mBitCount = 0;
    private boolean mUsedDecoderMessages = false;

    /**
     * Constructs an instance
     * @param file recording to process
     * @param channelStateTracker for the protocol's channel or timeslots
     */
    protected RecordingProcessor(File file, ChannelStateTracker channelStateTracker)
    {
        mFile = file;
        mChannelStateTracker = channelStateTracker;
        long startTimestamp = RecordingReader.getStartTimestamp(file);
        mStartTimestamp = startTimestamp > 0 ? startTimestamp : System.currentTimeMillis();
        mFrequency = RecordingReader.getFrequency(file);
    }

    /**
     * Creates the protocol decoder to demodulate a baseband recording.  The decoder must also implement
     * IByteBufferProvider, IComplexSamplesListener and ISourceEventListener.
     */
    public abstract Decoder createDecoder();

    /**
     * Frames the demodulated bitstream buffer into messages, sending each message to receive(IMessage).
     * @param buffer of demodulated bitstream
     */
    protected abstract void processBitstream(ByteBuffer buffer);

    /**
     * Delivers the message to the protocol's decoder state(s) and any other message consumers.
     * @param message to deliver
     */
    protected abstract void dispatch(IMessage message);

    /**
     * Starts the processing components before the recording is processed.
     */
    protected void start()
    {
    }

    /**
     * Stops the processing components after the recording is processed.
     */
    protected void stop()
    {
    }

    /**
     * Optional next processing pass after this pass completes, for example to reprocess the recording with settings
     * detected from it.
     * @return next pass or null if processing is complete.
     */
    public RecordingProcessor getNextPass()
    {
        return null;
    }

    /**
     * Indicates if this pass was a probe whose messages aren't kept, in which case the messages of the previous
     * (non-probe) pass are the result when this is the last pass.
     */
    public boolean isProbe()
    {
        return false;
    }

    /**
     * Optional status for the user, for example the settings detected from the recording.
     * @return status or null.
     */
    public String getStatus()
    {
        return null;
    }

    /**
     * Recording file
     */
    public File getFile()
    {
        return mFile;
    }

    /**
     * Recording start time, from the date and time stamp in the file name, otherwise the current time.  Messages
     * framed from the bitstream are timestamped from this start time.
     */
    public long getStartTimestamp()
    {
        return mStartTimestamp;
    }

    /**
     * Channel frequency from the file name or zero.
     */
    public long getFrequency()
    {
        return mFrequency;
    }

    /**
     * Message packager for adding decode events, decoder state events, channel start requests and audio segments to
     * the current message package.
     */
    protected MessagePackager getMessagePackager()
    {
        return mMessagePackager;
    }

    /**
     * Duplicate decode event detector for the decoder states of this processor, so that the decode events of each
     * load are isolated from other loads and from the application's live decoding.  Each decoder state must be set
     * to use it.
     */
    protected DecodeEventDuplicateDetector getDuplicateEventDetector()
    {
        return mDuplicateEventDetector;
    }

    /**
     * Channel state tracker
     */
    protected ChannelStateTracker getChannelStateTracker()
    {
        return mChannelStateTracker;
    }

    /**
     * Message packages produced by processing the recording.
     */
    public List<MessagePackage> getMessagePackages()
    {
        return mMessagePackages;
    }

    /**
     * Demodulated bitstream from a baseband recording, in .bits recording format, or an empty array for a .bits
     * recording.
     */
    public byte[] getBitstream()
    {
        return mBitstream.toByteArray();
    }

    /**
     * Indicates if the messages came from the decoder that demodulated the baseband recording.
     */
    public boolean isUsedDecoderMessages()
    {
        return mUsedDecoderMessages;
    }

    /**
     * Receives a decoded message, packages it with the events that it produces and adds the package to the message
     * package list.
     * @param message to package
     */
    public void receive(IMessage message)
    {
        if(message instanceof StuffBitsMessage)
        {
            return;
        }

        //Add the initial message to the packager so that it can be combined with any decoder state events.
        mMessagePackager.add(message);
        mChannelStateTracker.update(message.getTimestamp());
        dispatch(message);

        //Collect the packaged message with events
        MessagePackage messagePackage = mMessagePackager.getMessageWithEvents();
        messagePackage.setChannelState(mChannelStateTracker.getState(message.getTimeslot()));
        mMessagePackages.add(messagePackage);
    }

    /**
     * Updates the bit count for message packages that follow.
     * @param bits processed since the last update
     */
    protected void bitsProcessed(int bits)
    {
        mBitCount += bits;
        mMessagePackager.updateBitCount(mBitCount);
    }

    /**
     * Processes each dibit in the buffer, updating the bit count for each dibit.
     * @param buffer of dibits, 4 per byte, most significant dibit first.
     * @param consumer for each dibit
     */
    protected void processDibits(ByteBuffer buffer, Consumer<Dibit> consumer)
    {
        for(byte value : buffer.array())
        {
            for(int x = 0; x <= 3; x++)
            {
                consumer.accept(Dibit.parse(value, x));
                bitsProcessed(2);
            }
        }
    }

    /**
     * Processes the recording from the reader.
     * @param reader for the recording
     * @param useDecoderMessages to use the messages decoded by the decoder that demodulates a baseband recording,
     * instead of framing the demodulated bitstream.  Ignored for a .bits recording.
     * @param progressListener to receive the reading progress, 0.0 to 1.0
     */
    public void process(RecordingReader reader, boolean useDecoderMessages, DoubleConsumer progressListener)
    {
        mUsedDecoderMessages = useDecoderMessages && reader.isBaseband();

        if(mUsedDecoderMessages)
        {
            reader.getDecoder().setMessageListener(this::receive);
        }

        start();

        try
        {
            while(reader.hasNext())
            {
                ByteBuffer buffer = reader.next();

                if(reader.isBaseband())
                {
                    mBitstream.write(buffer.array(), 0, buffer.array().length);
                }

                if(mUsedDecoderMessages)
                {
                    bitsProcessed(buffer.array().length * 8);
                }
                else
                {
                    processBitstream(buffer);
                }

                if(progressListener != null)
                {
                    progressListener.accept(reader.getProgress());
                }
            }
        }
        finally
        {
            stop();
        }
    }

    /**
     * Result of processing a recording in one or more passes.
     * @param processor whose messages are the result: the last pass that isn't a probe, otherwise the first pass.
     * @param status from the last pass that provided a status, or null.
     * @param error that stopped the processing, or null.
     */
    public record Result(RecordingProcessor processor, String status, Throwable error) {}

    /**
     * Monitor for processing passes.
     */
    public interface PassMonitor
    {
        /**
         * Indicates if processing is cancelled, checked before each pass.
         */
        default boolean isCancelled()
        {
            return false;
        }

        /**
         * Reader for the pass in progress, or null when a pass completes, for cancelling the pass.
         */
        default void readerChanged(RecordingReader reader)
        {
        }

        /**
         * Progress listener for the pass, numbered from 1.
         */
        default DoubleConsumer getProgressListener(int pass)
        {
            return null;
        }
    }

    /**
     * Processes the recording with the first processor and then with each next pass that it, and each pass after it,
     * provides, up to the maximum number of passes.
     * @param first pass
     * @param useDecoderMessages see process(RecordingReader, boolean, DoubleConsumer)
     * @param maximumPasses to process
     * @param monitor for cancellation and progress
     * @return result
     */
    public static Result processPasses(RecordingProcessor first, boolean useDecoderMessages, int maximumPasses,
                                       PassMonitor monitor)
    {
        RecordingProcessor result = null;
        RecordingProcessor pass = first;
        String status = null;
        int passCount = 0;

        try
        {
            while(pass != null && !monitor.isCancelled() && passCount++ < maximumPasses)
            {
                try(RecordingReader reader = RecordingReader.open(pass.getFile(), pass::createDecoder,
                    pass.getStartTimestamp()))
                {
                    monitor.readerChanged(reader);

                    if(monitor.isCancelled())
                    {
                        reader.cancel();
                    }

                    pass.process(reader, useDecoderMessages, monitor.getProgressListener(passCount));
                }
                finally
                {
                    monitor.readerChanged(null);
                }

                if(!pass.isProbe() || result == null)
                {
                    result = pass;
                }

                if(pass.getStatus() != null)
                {
                    status = pass.getStatus();
                }

                pass = pass.getNextPass();
            }
        }
        catch(Throwable t)
        {
            return new Result(result != null ? result : (pass != null ? pass : first), status, t);
        }

        return new Result(result != null ? result : first, status, null);
    }

    /**
     * Opens the recording and processes it, without any further passes.  Intended for use outside of the viewer.
     * @param useDecoderMessages see process(RecordingReader, boolean, DoubleConsumer)
     * @return message packages
     * @throws Exception if the recording can't be read
     */
    public List<MessagePackage> load(boolean useDecoderMessages) throws Exception
    {
        try(RecordingReader reader = RecordingReader.open(getFile(), this::createDecoder, getStartTimestamp()))
        {
            process(reader, useDecoderMessages, null);
        }

        return getMessagePackages();
    }
}
