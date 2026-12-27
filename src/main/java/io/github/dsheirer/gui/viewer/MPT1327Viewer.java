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

import com.google.common.eventbus.EventBus;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.map.ChannelMap;
import io.github.dsheirer.controller.channel.map.ChannelRange;
import io.github.dsheirer.gui.control.IntegerTextField;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.config.DecodeConfigFMDemodulator;
import io.github.dsheirer.module.decode.mpt1327.DecodeConfigMPT1327;
import io.github.dsheirer.module.decode.mpt1327.MPT1327Decoder;
import io.github.dsheirer.module.decode.mpt1327.MPT1327DecoderState;
import io.github.dsheirer.module.decode.mpt1327.MPT1327MessageFramer;
import io.github.dsheirer.module.decode.mpt1327.MPT1327MessageProcessor;
import io.github.dsheirer.module.decode.mpt1327.MPT1327TrafficChannelManager;
import io.github.dsheirer.module.decode.mpt1327.Sync;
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
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;

/**
 * MPT-1327 viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings.  A baseband
 * recording is FM demodulated and decoded as the application decodes an MPT-1327 channel.  An optional channel map
 * range provides the traffic channel frequencies for channel grants.
 */
public class MPT1327Viewer extends RecordingViewer
{
    private static final double BIT_RATE = 1200.0;
    private ComboBox<Sync> mSyncComboBox;
    private ComboBox<Bandwidth> mBandwidthComboBox;
    private CheckBox mSoftDecisionCheckBox;
    private IntegerTextField mFirstChannelTextField;
    private IntegerTextField mLastChannelTextField;
    private IntegerTextField mBaseFrequencyTextField;
    private IntegerTextField mStepSizeTextField;

    /**
     * Constructs an instance
     */
    public MPT1327Viewer()
    {
        super("MPT-1327", Setting.VIEWER_MPT1327_LAST_DIRECTORY);
        loadChannelMap();
        addSettings(label("Sync:"), getSyncComboBox(), label("Bandwidth:"), getBandwidthComboBox(),
            getSoftDecisionCheckBox(), label("Channel Map:"), getFirstChannelTextField(), getLastChannelTextField(),
            getBaseFrequencyTextField(), getStepSizeTextField());
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        saveChannelMap();
        return new Processor(file, getSyncComboBox().getValue(), getBandwidthComboBox().getValue(), getChannelMap(),
            getSoftDecisionCheckBox().isSelected());
    }

    /**
     * Channel map with the single channel range entered by the user, or null when the range isn't valid.
     */
    private ChannelMap getChannelMap()
    {
        int first = getFirstChannelTextField().get();
        int last = getLastChannelTextField().get();
        int base = getBaseFrequencyTextField().get();
        int step = getStepSizeTextField().get();

        if(first > 0 && last >= first && base > 0 && step > 0)
        {
            ChannelMap channelMap = new ChannelMap("Viewer");
            channelMap.addRange(new ChannelRange(first, last, base, step));
            return channelMap;
        }

        return null;
    }

    /**
     * Loads the channel map range fields from the setting (first,last,base,step).
     */
    private void loadChannelMap()
    {
        String value = Setting.VIEWER_MPT1327_CHANNEL_MAP.get(null);

        if(value != null)
        {
            String[] parts = value.split(",");

            if(parts.length == 4)
            {
                try
                {
                    getFirstChannelTextField().set(Integer.parseInt(parts[0]));
                    getLastChannelTextField().set(Integer.parseInt(parts[1]));
                    getBaseFrequencyTextField().set(Integer.parseInt(parts[2]));
                    getStepSizeTextField().set(Integer.parseInt(parts[3]));
                }
                catch(NumberFormatException e)
                {
                    //Ignore an invalid setting
                }
            }
        }
    }

    /**
     * Saves the channel map range fields to the setting.
     */
    private void saveChannelMap()
    {
        Setting.VIEWER_MPT1327_CHANNEL_MAP.put(getFirstChannelTextField().get() + "," +
            getLastChannelTextField().get() + "," + getBaseFrequencyTextField().get() + "," +
            getStepSizeTextField().get());
    }

    private ComboBox<Sync> getSyncComboBox()
    {
        if(mSyncComboBox == null)
        {
            mSyncComboBox = new ComboBox<>();
            mSyncComboBox.getItems().addAll(Sync.values());
            mSyncComboBox.setValue(Sync.NORMAL);
            mSyncComboBox.setMinWidth(Region.USE_PREF_SIZE);
        }

        return mSyncComboBox;
    }

    /**
     * Label that keeps its full width in the settings row.
     */
    private static Label label(String text)
    {
        Label label = new Label(text);
        label.setMinWidth(Region.USE_PREF_SIZE);
        return label;
    }

    private CheckBox getSoftDecisionCheckBox()
    {
        if(mSoftDecisionCheckBox == null)
        {
            mSoftDecisionCheckBox = new CheckBox("Soft Decision");
            mSoftDecisionCheckBox.setSelected(true);
            mSoftDecisionCheckBox.setMinWidth(Region.USE_PREF_SIZE);
            mSoftDecisionCheckBox.setTooltip(new Tooltip("Baseband (.wav, raw I/Q) recordings: decode with the soft " +
                "decision AFSK decoder (default), or clear to decode with the legacy hard decision AFSK decoder for " +
                "comparison.  Not used for a .bits recording."));
        }

        return mSoftDecisionCheckBox;
    }

    private ComboBox<Bandwidth> getBandwidthComboBox()
    {
        if(mBandwidthComboBox == null)
        {
            mBandwidthComboBox = new ComboBox<>();
            mBandwidthComboBox.getItems().addAll(DecodeConfigFMDemodulator.BANDWIDTHS);
            mBandwidthComboBox.setValue(DecodeConfigFMDemodulator.DEFAULT_BANDWIDTH);
            mBandwidthComboBox.setMinWidth(Region.USE_PREF_SIZE);
            mBandwidthComboBox.setTooltip(new Tooltip("FM demodulator channel bandwidth for a channel baseband " +
                "(.wav, raw I/Q) recording.  Not used for a .bits recording."));
        }

        return mBandwidthComboBox;
    }

    private IntegerTextField getFirstChannelTextField()
    {
        if(mFirstChannelTextField == null)
        {
            mFirstChannelTextField = createChannelMapField(60, "First", "First channel number in the channel map range");
        }

        return mFirstChannelTextField;
    }

    private IntegerTextField getLastChannelTextField()
    {
        if(mLastChannelTextField == null)
        {
            mLastChannelTextField = createChannelMapField(60, "Last", "Last channel number in the channel map range");
        }

        return mLastChannelTextField;
    }

    private IntegerTextField getBaseFrequencyTextField()
    {
        if(mBaseFrequencyTextField == null)
        {
            mBaseFrequencyTextField = createChannelMapField(95, "Base Hz", "Frequency (Hz) of the first channel in the range");
        }

        return mBaseFrequencyTextField;
    }

    private IntegerTextField getStepSizeTextField()
    {
        if(mStepSizeTextField == null)
        {
            mStepSizeTextField = createChannelMapField(70, "Step Hz", "Channel spacing (Hz)");
        }

        return mStepSizeTextField;
    }

    private static IntegerTextField createChannelMapField(double width, String prompt, String tooltip)
    {
        IntegerTextField field = new IntegerTextField();
        field.setPrefWidth(width);
        field.setMinWidth(Region.USE_PREF_SIZE);
        field.setPromptText(prompt);
        field.setTooltip(new Tooltip(tooltip + ".  The optional channel map provides the traffic channel " +
            "frequencies for channel grants.  Leave empty when not known."));
        return field;
    }

    /**
     * MPT-1327 recording processor.
     */
    static class Processor extends RecordingProcessor
    {
        private final Sync mSync;
        private final Bandwidth mBandwidth;
        private final boolean mSoftDecision;
        private final MPT1327MessageFramer mMessageFramer;
        private final MPT1327DecoderState mDecoderState;
        private final MPT1327TrafficChannelManager mTrafficChannelManager;
        private long mBitCount = 0;

        /**
         * Constructs an instance
         * @param file to process
         * @param sync pattern variant of the system
         * @param bandwidth of the FM demodulator for a baseband recording
         * @param channelMap for traffic channel frequencies, or null
         */
        Processor(File file, Sync sync, Bandwidth bandwidth, ChannelMap channelMap)
        {
            this(file, sync, bandwidth, channelMap, true);
        }

        /**
         * Constructs an instance
         * @param file to process
         * @param sync pattern variant of the system
         * @param bandwidth of the FM demodulator for a baseband recording
         * @param channelMap for traffic channel frequencies, or null
         * @param softDecision to decode a baseband recording with the soft decision AFSK decoder, or false for the
         * legacy hard decision AFSK decoder
         */
        Processor(File file, Sync sync, Bandwidth bandwidth, ChannelMap channelMap, boolean softDecision)
        {
            super(file, ChannelStateTracker.singleChannel());
            mSync = sync;
            mBandwidth = bandwidth;
            mSoftDecision = softDecision;

            //Message timestamps follow the bit position in the recording, at 1200 bits per second
            MPT1327MessageProcessor messageProcessor = new MPT1327MessageProcessor();
            messageProcessor.setTimestampSupplier(() -> getStartTimestamp() + (long)(mBitCount * 1000.0 / BIT_RATE));
            messageProcessor.setMessageListener(this::receive);
            mMessageFramer = new MPT1327MessageFramer(sync);
            mMessageFramer.setMessageListener(messageProcessor);
            mMessageFramer.setSyncLossListener(messageProcessor::syncLoss);

            DecodeConfigMPT1327 config = new DecodeConfigMPT1327();
            config.setSync(sync);
            Channel empty = new Channel("Empty");
            empty.setDecodeConfiguration(config);

            //Temporary event bus to capture channel start processing requests
            EventBus eventBus = new EventBus("debug");
            eventBus.register(getMessagePackager());
            mTrafficChannelManager = new MPT1327TrafficChannelManager(empty, channelMap);
            mTrafficChannelManager.setInterModuleEventBus(eventBus);
            mTrafficChannelManager.addDecodeEventListener(getMessagePackager()::add);

            mDecoderState = new MPT1327DecoderState(mTrafficChannelManager, Channel.ChannelType.STANDARD,
                config.getCallTimeoutSeconds() * 1000L);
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
            return new BasebandDecoder(mSync, mBandwidth.getValue(), mSoftDecision);
        }

        @Override
        protected void start()
        {
            mTrafficChannelManager.start();
            mDecoderState.start();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            for(byte value : buffer.array())
            {
                for(int x = 7; x >= 0; x--)
                {
                    boolean bit = ((value >> x) & 1) == 1;
                    mBitCount++;
                    mMessageFramer.process(bit);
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
     * Demodulates and decodes a channel baseband recording as the application does for an MPT-1327 channel: an FM
     * demodulator producing 8 kHz audio for the MPT-1327 AFSK decoder.  Decoded message timestamps follow the
     * timestamps of the baseband samples.
     */
    static class BasebandDecoder extends Decoder implements IByteBufferProvider, IComplexSamplesListener,
        ISourceEventListener
    {
        private final FMDemodulatorModule mFMDemodulator;
        private final MPT1327Decoder mDecoder;
        private volatile long mSampleTimestamp = System.currentTimeMillis();

        /**
         * Constructs an instance
         * @param sync pattern variant
         * @param channelBandwidth for the FM demodulator
         * @param softDecision for the soft decision AFSK decoder, or false for the legacy hard decision decoder
         */
        BasebandDecoder(Sync sync, double channelBandwidth, boolean softDecision)
        {
            mFMDemodulator = new FMDemodulatorModule(channelBandwidth);
            mDecoder = new MPT1327Decoder(sync, softDecision);
            mDecoder.setTimestampSupplier(() -> mSampleTimestamp);
            mFMDemodulator.setBufferListener(mDecoder);
        }

        @Override
        public DecoderType getDecoderType()
        {
            return DecoderType.MPT1327;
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
