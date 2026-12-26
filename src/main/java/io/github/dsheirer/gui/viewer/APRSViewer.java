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

import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.aprs.APRSDecoder;
import io.github.dsheirer.module.decode.aprs.APRSDecoderState;
import io.github.dsheirer.module.decode.aprs.APRSMessageFramer;
import io.github.dsheirer.module.decode.aprs.DecodeConfigAPRS;
import io.github.dsheirer.module.demodulate.fm.FMDemodulatorModule;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.buffer.IByteBufferProvider;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import java.io.File;
import java.nio.ByteBuffer;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;

/**
 * APRS viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings.  A baseband
 * recording is FM demodulated and decoded as the application decodes an APRS channel.
 */
public class APRSViewer extends RecordingViewer
{
    private static final double BIT_RATE = 1200.0;
    private ComboBox<Bandwidth> mBandwidthComboBox;

    /**
     * Constructs an instance
     */
    public APRSViewer()
    {
        super("APRS", Setting.VIEWER_APRS_LAST_DIRECTORY);
        Label bandwidthLabel = new Label("Bandwidth:");
        bandwidthLabel.setMinWidth(Region.USE_PREF_SIZE);
        bandwidthLabel.setLabelFor(getBandwidthComboBox());
        addSettings(bandwidthLabel, getBandwidthComboBox());
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file, getBandwidthComboBox().getValue());
    }

    private ComboBox<Bandwidth> getBandwidthComboBox()
    {
        if(mBandwidthComboBox == null)
        {
            mBandwidthComboBox = new ComboBox<>();
            mBandwidthComboBox.getItems().addAll(DecodeConfigAPRS.BANDWIDTHS);
            mBandwidthComboBox.setValue(DecodeConfigAPRS.DEFAULT_APRS_BANDWIDTH);
            mBandwidthComboBox.setMinWidth(Region.USE_PREF_SIZE);
            mBandwidthComboBox.setTooltip(new Tooltip("FM demodulator channel bandwidth for a channel baseband " +
                "(.wav, raw I/Q) recording.  Not used for a .bits recording."));
        }

        return mBandwidthComboBox;
    }

    /**
     * APRS recording processor.
     */
    static class Processor extends RecordingProcessor
    {
        private final Bandwidth mBandwidth;
        private final APRSMessageFramer mMessageFramer = new APRSMessageFramer();
        private final APRSDecoderState mDecoderState = new APRSDecoderState();
        private long mBitCount = 0;

        /**
         * Constructs an instance
         * @param file to process
         * @param bandwidth of the FM demodulator for a baseband recording
         */
        Processor(File file, Bandwidth bandwidth)
        {
            super(file, ChannelStateTracker.singleChannel());
            mBandwidth = bandwidth;

            //Message timestamps follow the bit position in the recording, at 1200 bits per second
            mMessageFramer.setTimestampSupplier(() -> getStartTimestamp() + (long)(mBitCount * 1000.0 / BIT_RATE));
            mMessageFramer.setMessageListener(this::receive);

            Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
            mDecoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            mDecoderState.setDecoderStateListener(broadcaster);
            broadcaster.addListener(getMessagePackager()::add);
            broadcaster.addListener(getChannelStateTracker());
            mDecoderState.addDecodeEventListener(getMessagePackager()::add);
        }

        @Override
        public Decoder createDecoder()
        {
            return new BasebandDecoder(mBandwidth.getValue());
        }

        @Override
        protected void start()
        {
            mDecoderState.start();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            for(byte value : buffer.array())
            {
                for(int x = 7; x >= 0; x--)
                {
                    mBitCount++;
                    mMessageFramer.process(((value >> x) & 1) == 1);
                    bitsProcessed(1);
                }
            }
        }

        @Override
        protected void dispatch(IMessage message)
        {
            mDecoderState.receive(message);
        }
    }

    /**
     * Demodulates and decodes a channel baseband recording as the application does for an APRS channel: an FM
     * demodulator producing 8 kHz audio for the APRS decoder.  Decoded message timestamps follow the timestamps of the
     * baseband samples.
     */
    static class BasebandDecoder extends Decoder implements IByteBufferProvider, IComplexSamplesListener,
        ISourceEventListener
    {
        private final FMDemodulatorModule mFMDemodulator;
        private final APRSDecoder mDecoder = new APRSDecoder();
        private volatile long mSampleTimestamp = System.currentTimeMillis();

        /**
         * Constructs an instance
         * @param channelBandwidth for the FM demodulator
         */
        BasebandDecoder(double channelBandwidth)
        {
            mFMDemodulator = new FMDemodulatorModule(channelBandwidth);
            mDecoder.setTimestampSupplier(() -> mSampleTimestamp);
            mFMDemodulator.setBufferListener(mDecoder);
        }

        @Override
        public DecoderType getDecoderType()
        {
            return DecoderType.APRS;
        }

        @Override
        public void setMessageListener(Listener<IMessage> listener)
        {
            mDecoder.setMessageListener(listener);
        }

        @Override
        public void removeMessageListener()
        {
            mDecoder.removeMessageListener();
        }

        @Override
        public Listener<ComplexSamples> getComplexSamplesListener()
        {
            return samples -> {
                mSampleTimestamp = samples.timestamp();
                mFMDemodulator.receive(samples);
            };
        }

        @Override
        public Listener<SourceEvent> getSourceEventListener()
        {
            return mFMDemodulator.getSourceEventListener();
        }

        @Override
        public void setBufferListener(Listener<ByteBuffer> listener)
        {
            mDecoder.setBufferListener(listener);
        }

        @Override
        public void removeBufferListener(Listener<ByteBuffer> listener)
        {
            mDecoder.removeBufferListener(listener);
        }

        @Override
        public boolean hasBufferListeners()
        {
            return mDecoder.hasBufferListeners();
        }

        @Override
        public void reset()
        {
            mDecoder.reset();
        }

        @Override
        public void start()
        {
            mFMDemodulator.start();
            mDecoder.start();
        }

        @Override
        public void stop()
        {
            //Stopped at the end of the recording: provide the bits of the final, partially filled buffer
            mDecoder.flushBitstream();
            mFMDemodulator.stop();
            mDecoder.stop();
        }
    }
}
