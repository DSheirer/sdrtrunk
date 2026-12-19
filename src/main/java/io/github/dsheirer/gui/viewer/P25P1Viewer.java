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
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.SingleChannelState;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.IdentifierUpdateNotification;
import io.github.dsheirer.identifier.configuration.FrequencyConfigurationIdentifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.audio.P25P1AudioModule;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderC4FM;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderLSM;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderState;
import io.github.dsheirer.module.decode.p25.phase1.P25P1MessageFramer;
import io.github.dsheirer.module.decode.p25.phase1.P25P1MessageProcessor;
import io.github.dsheirer.sample.Broadcaster;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.io.File;
import java.nio.ByteBuffer;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;

/**
 * APCO25 Phase 1 viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings
 */
public class P25P1Viewer extends RecordingViewer
{
    private final Settings mSettings;
    private ComboBox<Modulation> mModulationComboBox;

    /**
     * Constructs an instance
     * @param settings for the audio module
     */
    public P25P1Viewer(Settings settings)
    {
        super("P25 Phase 1", Setting.VIEWER_P25P1_LAST_DIRECTORY);
        mSettings = settings;
        addSettings(new Label("Baseband Modulation:"), getModulationComboBox());
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        return new Processor(file, getModulationComboBox().getValue(), mSettings);
    }

    /**
     * Modulation of the P25 Phase 1 channel, for demodulating a channel baseband recording.
     */
    private ComboBox<Modulation> getModulationComboBox()
    {
        if(mModulationComboBox == null)
        {
            mModulationComboBox = new ComboBox<>();
            mModulationComboBox.getItems().addAll(Modulation.C4FM, Modulation.CQPSK);
            mModulationComboBox.setValue(Modulation.C4FM);
            mModulationComboBox.setTooltip(new Tooltip("Modulation used to demodulate a channel baseband " +
                "(.wav, raw I/Q) recording.  Not used for a .bits recording."));
        }

        return mModulationComboBox;
    }

    /**
     * P25 Phase 1 recording processor
     */
    static class Processor extends RecordingProcessor
    {
        private final Modulation mModulation;
        private final P25P1MessageFramer mMessageFramer = new P25P1MessageFramer();
        private final P25P1DecoderState mDecoderState;
        private final P25P1AudioModule mAudioModule;
        private final SingleChannelState mSingleChannelState;

        /**
         * Constructs an instance
         * @param file to process
         * @param modulation for demodulating a baseband recording
         * @param settings for the audio module
         */
        Processor(File file, Modulation modulation, Settings settings)
        {
            super(file, ChannelStateTracker.singleChannel());
            mModulation = modulation;

            P25P1MessageProcessor messageProcessor = new P25P1MessageProcessor();
            mMessageFramer.setListener(messageProcessor);
            mMessageFramer.setTimestamp(getStartTimestamp());
            messageProcessor.setMessageListener(this::receive);

            Channel empty = new Channel("Empty");
            empty.setDecodeConfiguration(new DecodeConfigP25Phase1());

            //Temporary event bus to capture channel start processing requests
            EventBus eventBus = new EventBus("debug");
            eventBus.register(getMessagePackager());
            P25TrafficChannelManager trafficChannelManager = new P25TrafficChannelManager(empty);
            trafficChannelManager.setInterModuleEventBus(eventBus);
            trafficChannelManager.addDecodeEventListener(getMessagePackager()::add);

            mDecoderState = new P25P1DecoderState(empty, trafficChannelManager);
            Broadcaster<DecoderStateEvent> decoderStateEventBroadcaster = new Broadcaster<>();
            mDecoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            mDecoderState.setDecoderStateListener(decoderStateEventBroadcaster);
            decoderStateEventBroadcaster.addListener(getMessagePackager()::add);
            decoderStateEventBroadcaster.addListener(getChannelStateTracker());
            mDecoderState.addDecodeEventListener(getMessagePackager()::add);

            if(getFrequency() > 0)
            {
                trafficChannelManager.setCurrentControlFrequency(getFrequency(), empty);
                FrequencyConfigurationIdentifier id = FrequencyConfigurationIdentifier.create(getFrequency());
                mDecoderState.getConfigurationIdentifierListener().receive(new IdentifierUpdateNotification(id,
                    IdentifierUpdateNotification.Operation.ADD, 1));
            }

            mAudioModule = new P25P1AudioModule(settings, new AliasList("debug"));
            mDecoderState.setIdentifierUpdateListener(mAudioModule.getIdentifierUpdateListener());
            mAudioModule.setAudioSegmentListener(getMessagePackager()::add);
            mSingleChannelState = new SingleChannelState(empty, new AliasModel());
            mSingleChannelState.setSquelchStateListener(squelchStateEvent ->
                mAudioModule.getSquelchStateListener().receive(squelchStateEvent));
            decoderStateEventBroadcaster.addListener(mSingleChannelState.getDecoderStateListener());
        }

        @Override
        public Decoder createDecoder()
        {
            return mModulation == Modulation.CQPSK ? new P25P1DecoderLSM() : new P25P1DecoderC4FM();
        }

        @Override
        protected void start()
        {
            mMessageFramer.start();
            mDecoderState.start();
            mAudioModule.start();
            mSingleChannelState.start();
        }

        @Override
        protected void stop()
        {
            mAudioModule.stop();
            mDecoderState.stop();
            mSingleChannelState.stop();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            processDibits(buffer, mMessageFramer::processWithHardSyncDetect);
        }

        @Override
        protected void dispatch(IMessage message)
        {
            mDecoderState.receive(message);
            mAudioModule.receive(message);
        }
    }
}
