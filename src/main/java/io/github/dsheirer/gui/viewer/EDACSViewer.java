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
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.edacs.AbstractEDACSDecoder;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.EDACSDecoder;
import io.github.dsheirer.module.decode.edacs.EDACSDecoderState;
import io.github.dsheirer.module.decode.edacs.EDACSProVoiceDecoder;
import io.github.dsheirer.module.decode.edacs.EDACSTrafficChannelManager;
import io.github.dsheirer.module.decode.edacs.message.EDACSControlMessage;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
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
import javafx.geometry.Pos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * EDACS viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings of a control
 * channel (Standard, Networked or Extended Addressing, wideband or narrowband) or of a ProVoice traffic channel.
 */
public class EDACSViewer extends RecordingViewer
{
    private ComboBox<ChannelSelection> mChannelComboBox;
    private ComboBox<Addressing> mAddressingComboBox;
    private ComboBox<SignalRate> mSignalRateComboBox;
    private CheckBox mEskCheckBox;
    private TextField mLcnFrequenciesTextField;
    private TextField mVoiceMarkerTextField;

    /**
     * Constructs an instance
     */
    public EDACSViewer()
    {
        super("EDACS", Setting.VIEWER_EDACS_LAST_DIRECTORY);
        addSettings(label("Channel:", getChannelComboBox()), getChannelComboBox(),
            label("Addressing:", getAddressingComboBox()), getAddressingComboBox(),
            label("Rate:", getSignalRateComboBox()), getSignalRateComboBox(), getEskCheckBox());

        //The settings don't fit in one row.  The second row follows the file row and the settings row.
        HBox secondRow = new HBox(5, label("LCN Frequencies:", getLcnFrequenciesTextField()),
            getLcnFrequenciesTextField(), label("Voice Marker:", getVoiceMarkerTextField()), getVoiceMarkerTextField());
        secondRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(getLcnFrequenciesTextField(), Priority.ALWAYS);
        getChildren().add(2, secondRow);
        updateControls();
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        Setting.VIEWER_EDACS_LCN_FREQUENCIES.put(getLcnFrequenciesTextField().getText());

        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setAddressing(getAddressingComboBox().getValue());
        config.setSignalRate(getSignalRateComboBox().getValue());
        config.setEsk(getEskCheckBox().isSelected());
        config.setLcnFrequencies(getLcnFrequenciesTextField().getText());
        config.setProVoiceVoiceMarker(getVoiceMarkerTextField().getText());
        return new Processor(file, config, getChannelComboBox().getValue() == ChannelSelection.PROVOICE);
    }

    /**
     * Label that keeps its full width in the settings row.
     */
    private static Label label(String text, Control control)
    {
        Label label = new Label(text);
        label.setMinWidth(Region.USE_PREF_SIZE);
        label.setLabelFor(control);
        return label;
    }

    /**
     * Enables the settings that apply to the selected type of channel.
     */
    private void updateControls()
    {
        boolean proVoice = getChannelComboBox().getValue() == ChannelSelection.PROVOICE;
        getAddressingComboBox().setDisable(proVoice);
        getSignalRateComboBox().setDisable(proVoice);
        getEskCheckBox().setDisable(proVoice);
        getLcnFrequenciesTextField().setDisable(proVoice);
        getVoiceMarkerTextField().setDisable(!proVoice);
    }

    private ComboBox<ChannelSelection> getChannelComboBox()
    {
        if(mChannelComboBox == null)
        {
            mChannelComboBox = new ComboBox<>();
            mChannelComboBox.getItems().addAll(ChannelSelection.values());
            mChannelComboBox.setValue(ChannelSelection.CONTROL);
            mChannelComboBox.setMinWidth(Region.USE_PREF_SIZE);
            mChannelComboBox.setTooltip(new Tooltip("Type of channel in the recording"));
            mChannelComboBox.setOnAction(event -> updateControls());
        }

        return mChannelComboBox;
    }

    private ComboBox<Addressing> getAddressingComboBox()
    {
        if(mAddressingComboBox == null)
        {
            mAddressingComboBox = new ComboBox<>();
            mAddressingComboBox.getItems().addAll(Addressing.values());
            mAddressingComboBox.setValue(Addressing.EXTENDED);
            mAddressingComboBox.setMinWidth(Region.USE_PREF_SIZE);
            mAddressingComboBox.setTooltip(new Tooltip("Addressing of the system, which can't be detected from the " +
                "recording"));
        }

        return mAddressingComboBox;
    }

    private ComboBox<SignalRate> getSignalRateComboBox()
    {
        if(mSignalRateComboBox == null)
        {
            mSignalRateComboBox = new ComboBox<>();
            mSignalRateComboBox.getItems().addAll(SignalRate.values());
            mSignalRateComboBox.setValue(SignalRate.WIDEBAND);
            mSignalRateComboBox.setMinWidth(Region.USE_PREF_SIZE);
            mSignalRateComboBox.setTooltip(new Tooltip("Data rate of the control channel.  For a .bits recording it " +
                "is only used for the message times."));
        }

        return mSignalRateComboBox;
    }

    private CheckBox getEskCheckBox()
    {
        if(mEskCheckBox == null)
        {
            mEskCheckBox = new CheckBox("ESK");
            mEskCheckBox.setMinWidth(Region.USE_PREF_SIZE);
            mEskCheckBox.setTooltip(new Tooltip("The control channel uses EDACS Security Key"));
        }

        return mEskCheckBox;
    }

    private TextField getLcnFrequenciesTextField()
    {
        if(mLcnFrequenciesTextField == null)
        {
            mLcnFrequenciesTextField = new TextField(Setting.VIEWER_EDACS_LCN_FREQUENCIES.get(""));
            mLcnFrequenciesTextField.setPrefWidth(160);
            mLcnFrequenciesTextField.setPromptText("LCN 1, LCN 2, ...");
            mLcnFrequenciesTextField.setTooltip(new Tooltip("Optional traffic channel frequencies in LCN order, " +
                "separated by commas, in Hz or in MHz with a decimal point.  Leave empty when not known."));
        }

        return mLcnFrequenciesTextField;
    }

    private TextField getVoiceMarkerTextField()
    {
        if(mVoiceMarkerTextField == null)
        {
            mVoiceMarkerTextField = new TextField(new DecodeConfigEDACS().getProVoiceVoiceMarker());
            mVoiceMarkerTextField.setPrefWidth(60);
            mVoiceMarkerTextField.setMinWidth(Region.USE_PREF_SIZE);
            mVoiceMarkerTextField.setTooltip(new Tooltip("Hexadecimal marker that ProVoice voice frames carry on the " +
                "system.  Leave empty to treat every frame as voice."));
        }

        return mVoiceMarkerTextField;
    }

    /**
     * Type of channel in the recording.
     */
    private enum ChannelSelection
    {
        CONTROL("Control"),
        PROVOICE("ProVoice Traffic");

        private final String mLabel;

        ChannelSelection(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    /**
     * EDACS recording processor.
     */
    static class Processor extends RecordingProcessor
    {
        private final DecodeConfigEDACS mConfig;
        private final boolean mProVoice;
        private final AbstractEDACSDecoder mBitstreamDecoder;
        private final EDACSDecoderState mDecoderState;
        private long mBitCount = 0;

        /**
         * Constructs an instance
         * @param file to process
         * @param config with the settings of the system
         * @param proVoice true for a ProVoice traffic channel, false for a control channel
         */
        Processor(File file, DecodeConfigEDACS config, boolean proVoice)
        {
            super(file, ChannelStateTracker.singleChannel());
            mConfig = config;
            mProVoice = proVoice;

            //Message timestamps follow the bit position in the recording
            double bitRate = proVoice ? SignalRate.WIDEBAND.getSymbolRate() : config.getSignalRate().getSymbolRate();
            mBitstreamDecoder = createEDACSDecoder();
            mBitstreamDecoder.setTimestampSupplier(() -> getStartTimestamp() + (long)(mBitCount * 1000.0 / bitRate));
            mBitstreamDecoder.setMessageListener(this::receive);

            Channel channel = new Channel("Empty", proVoice ? Channel.ChannelType.TRAFFIC :
                Channel.ChannelType.STANDARD);
            channel.setDecodeConfiguration(config);
            mDecoderState = new EDACSDecoderState(channel, proVoice ? null : createTrafficChannelManager(channel));
            Broadcaster<DecoderStateEvent> broadcaster = new Broadcaster<>();
            mDecoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            mDecoderState.setDecoderStateListener(broadcaster);
            broadcaster.addListener(getMessagePackager()::add);
            broadcaster.addListener(getChannelStateTracker());
            mDecoderState.addDecodeEventListener(getMessagePackager()::add);
        }

        /**
         * Creates the traffic channel manager, which provides the call events and channel start requests.  The manager
         * is not started, because its stale call check uses the current time and not the time in the recording.
         */
        private EDACSTrafficChannelManager createTrafficChannelManager(Channel channel)
        {
            //Temporary event bus to capture channel start processing requests
            EventBus eventBus = new EventBus("debug");
            eventBus.register(getMessagePackager());

            //One traffic channel for each LCN, since a traffic channel is only released by the next call on its LCN
            EDACSTrafficChannelManager manager = new EDACSTrafficChannelManager(EDACSControlMessage.MAXIMUM_LCN);
            manager.createTrafficChannels(channel, mConfig);
            manager.setInterModuleEventBus(eventBus);
            manager.addDecodeEventListener(getMessagePackager()::add);

            //No traffic channel is running, so a request to stop one is complete straight away
            manager.setChannelEventListener(event ->
            {
                if(event.getEvent() == ChannelEvent.Event.REQUEST_DISABLE)
                {
                    manager.getChannelEventListener().receive(new ChannelEvent(event.getChannel(),
                        ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
                }
            });

            return manager;
        }

        private AbstractEDACSDecoder createEDACSDecoder()
        {
            return mProVoice ? new EDACSProVoiceDecoder(mConfig.getProVoiceVoiceMarkerValue()) :
                new EDACSDecoder(mConfig.getAddressing(), mConfig.getSignalRate(), mConfig.isEsk());
        }

        @Override
        public Decoder createDecoder()
        {
            return new BasebandDecoder(createEDACSDecoder());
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
                    mBitstreamDecoder.processBit(((value >> x) & 1) == 1);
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
     * Demodulates and decodes a channel baseband recording with the application's decoder.  Decoded message timestamps
     * follow the timestamps of the baseband samples.
     */
    static class BasebandDecoder extends Decoder implements IByteBufferProvider, IComplexSamplesListener,
        ISourceEventListener
    {
        private final AbstractEDACSDecoder mDecoder;
        private volatile long mSampleTimestamp = System.currentTimeMillis();

        /**
         * Constructs an instance
         * @param decoder for the control or ProVoice channel
         */
        BasebandDecoder(AbstractEDACSDecoder decoder)
        {
            mDecoder = decoder;
            mDecoder.setTimestampSupplier(() -> mSampleTimestamp);

            //The decoder requires a listener, which is replaced when the decoder's messages are used
            mDecoder.setMessageListener(message -> {});
        }

        @Override
        public DecoderType getDecoderType()
        {
            return DecoderType.EDACS;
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
                mDecoder.receive(samples);
            };
        }

        @Override
        public Listener<SourceEvent> getSourceEventListener()
        {
            return mDecoder.getSourceEventListener();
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
            mDecoder.start();
        }

        @Override
        public void stop()
        {
            //Stopped at the end of the recording: provide the bits of the final, partially filled buffer
            mDecoder.flushBitstream();
            mDecoder.stop();
        }
    }
}
