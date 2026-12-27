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
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.gui.control.IntegerTextField;
import io.github.dsheirer.identifier.IdentifierUpdateNotification;
import io.github.dsheirer.identifier.configuration.FrequencyConfigurationIdentifier;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.p25.P25FrequencyBandPreloadDataContent;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase1.message.P25FrequencyBand;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderHDQPSK;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderState;
import io.github.dsheirer.module.decode.p25.phase2.P25P2MessageFramer;
import io.github.dsheirer.module.decode.p25.phase2.P25P2MessageProcessor;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.ScrambleParameters;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.NetworkStatusBroadcastExplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.NetworkStatusBroadcastImplicit;
import io.github.dsheirer.settings.Setting;
import java.io.File;
import java.nio.ByteBuffer;
import java.util.Collections;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;

/**
 * APCO25 Phase 2 viewer panel for demodulated bitstream (.bits) and channel baseband (.wav, raw I/Q) recordings, with
 * the scrambling parameters (WACN, SYSTEM and NAC) entered or auto-detected from the recording.
 */
public class P25P2Viewer extends RecordingViewer
{
    private IntegerTextField mWACNTextField;
    private IntegerTextField mSystemTextField;
    private IntegerTextField mNACTextField;
    private CheckBox mAutoDetectCheckBox;

    /**
     * Constructs an instance
     */
    public P25P2Viewer()
    {
        super("P25 Phase 2", Setting.VIEWER_P25P2_LAST_DIRECTORY, 0, 1, 2);
        addSettings(new Label("WACN:"), getWACNTextField(), new Label("SYSTEM:"), getSystemTextField(),
            new Label("NAC:"), getNACTextField(), getAutoDetectCheckBox());
    }

    @Override
    protected RecordingProcessor createProcessor(File file)
    {
        ScrambleParameters entered = new ScrambleParameters(getWACNTextField().get(), getSystemTextField().get(),
            getNACTextField().get());
        return new Processor(file, entered, getAutoDetectCheckBox().isSelected(), false);
    }

    @Override
    protected void loadCompleted(RecordingProcessor processor)
    {
        //Show the scramble parameters that the messages were decoded with, when they were detected from the recording
        if(processor instanceof Processor p2 && p2.mAutoDetect && p2.mDetected != null &&
            equal(p2.mDetected, p2.mScrambleParameters))
        {
            getWACNTextField().set(p2.mDetected.getWACN());
            getSystemTextField().set(p2.mDetected.getSystem());
            getNACTextField().set(p2.mDetected.getNAC());
        }
    }

    /**
     * Indicates if the scramble parameters are equal.
     */
    private static boolean equal(ScrambleParameters a, ScrambleParameters b)
    {
        return a.getWACN() == b.getWACN() && a.getSystem() == b.getSystem() && a.getNAC() == b.getNAC();
    }

    /**
     * Indicates if the scramble parameters are all zero, meaning no scrambling.
     */
    private static boolean isUnscrambled(ScrambleParameters parameters)
    {
        return parameters.getWACN() == 0 && parameters.getSystem() == 0 && parameters.getNAC() == 0;
    }

    private IntegerTextField getWACNTextField()
    {
        if(mWACNTextField == null)
        {
            mWACNTextField = new IntegerTextField();
            mWACNTextField.setPrefWidth(90);
            int previous = Setting.VIEWER_P25P2_LAST_WACN.getInt(0);
            if(previous > 0)
            {
                mWACNTextField.set(previous);
            }
            mWACNTextField.textProperty().addListener((ob, ol, ne) -> Setting.VIEWER_P25P2_LAST_WACN.putInt(getWACNTextField().get()));
        }

        return mWACNTextField;
    }

    private IntegerTextField getSystemTextField()
    {
        if(mSystemTextField == null)
        {
            mSystemTextField = new IntegerTextField();
            mSystemTextField.setPrefWidth(70);
            int previous = Setting.VIEWER_P25P2_LAST_SYSTEM.getInt(0);
            if(previous > 0)
            {
                mSystemTextField.set(previous);
            }
            mSystemTextField.textProperty().addListener((ob, ol, ne) -> Setting.VIEWER_P25P2_LAST_SYSTEM.putInt(getSystemTextField().get()));
        }

        return mSystemTextField;
    }

    private IntegerTextField getNACTextField()
    {
        if(mNACTextField == null)
        {
            mNACTextField = new IntegerTextField();
            mNACTextField.setPrefWidth(70);
            int previous = Setting.VIEWER_P25P2_LAST_NAC.getInt(0);
            if(previous > 0)
            {
                mNACTextField.set(previous);
            }
            mNACTextField.textProperty().addListener((ob, ol, ne) -> Setting.VIEWER_P25P2_LAST_NAC.putInt(getNACTextField().get()));
        }

        return mNACTextField;
    }

    /**
     * Option to detect the scramble parameters from a network status broadcast in the recording and reprocess the
     * recording with them.
     */
    private CheckBox getAutoDetectCheckBox()
    {
        if(mAutoDetectCheckBox == null)
        {
            mAutoDetectCheckBox = new CheckBox("Auto-Detect");
            mAutoDetectCheckBox.setSelected(Setting.VIEWER_P25P2_AUTO_DETECT_SCRAMBLE.getBoolean(true));
            mAutoDetectCheckBox.selectedProperty().addListener((ob, ol, ne) ->
                Setting.VIEWER_P25P2_AUTO_DETECT_SCRAMBLE.putBoolean(ne));
            mAutoDetectCheckBox.setTooltip(new Tooltip("Detect the scramble parameters from a Network Status " +
                "Broadcast in the recording and reprocess the recording with them.  When the entered parameters " +
                "don't produce one, the recording is also probed without scrambling (ie a control channel).  A " +
                "scrambled traffic channel recording without a readable Network Status Broadcast needs the " +
                "parameters entered."));
        }

        return mAutoDetectCheckBox;
    }

    /**
     * P25 Phase 2 recording processor, one pass with one set of scramble parameters.
     */
    static class Processor extends RecordingProcessor
    {
        private final ScrambleParameters mScrambleParameters;
        private final boolean mAutoDetect;
        private final boolean mProbe;
        private final P25P2MessageFramer mMessageFramer = new P25P2MessageFramer();
        private final P25P2DecoderState mDecoderState1;
        private final P25P2DecoderState mDecoderState2;
        private final P25FrequencyBandPreloadDataContent mPreloadContent;
        private ScrambleParameters mDetected;
        private int mMacCount = 0;
        private int mValidMacCount = 0;

        /**
         * Constructs an instance
         * @param file to process
         * @param scrambleParameters for descrambling, all zero for no scrambling.
         * @param autoDetect to detect the scramble parameters from the recording and reprocess with them
         * @param probe to indicate that this pass is an unscrambled probe for a network status broadcast
         */
        Processor(File file, ScrambleParameters scrambleParameters, boolean autoDetect, boolean probe)
        {
            super(file, ChannelStateTracker.multiChannel(1, 2));
            mScrambleParameters = scrambleParameters;
            mAutoDetect = autoDetect;
            mProbe = probe;

            mMessageFramer.setScrambleParameters(scrambleParameters);
            mMessageFramer.setTimestamp(getStartTimestamp());
            P25P2MessageProcessor messageProcessor = new P25P2MessageProcessor();
            mMessageFramer.setListener(messageProcessor);
            messageProcessor.setMessageListener(this::receive);

            //TODO: testing use - PCWIN TDMA Frequency Band as preload data
            //ID:2 OFFSET:-45000000 SPACING:12500 BASE:851012500 TDMA BW:12500 TIMESLOTS:2 VOCODER:HALF_RATE
            P25FrequencyBand band = new P25FrequencyBand(2, 851012500L, -45000000L, 12500, 12500, 2);
            mPreloadContent = new P25FrequencyBandPreloadDataContent(Collections.singleton(band));
            messageProcessor.preload(mPreloadContent);

            Channel empty = new Channel("Empty");
            empty.setDecodeConfiguration(new DecodeConfigP25Phase2());

            //Temporary event bus to capture channel start processing requests
            EventBus eventBus = new EventBus("debug");
            eventBus.register(getMessagePackager());
            P25TrafficChannelManager trafficChannelManager = new P25TrafficChannelManager(empty);
            trafficChannelManager.setInterModuleEventBus(eventBus);
            trafficChannelManager.addDecodeEventListener(decodeEvent -> getMessagePackager().add(decodeEvent));

            PatchGroupManager patchGroupManager = new PatchGroupManager();
            mDecoderState1 = createDecoderState(empty, 1, trafficChannelManager, patchGroupManager);
            mDecoderState2 = createDecoderState(empty, 2, trafficChannelManager, patchGroupManager);

            if(getFrequency() > 0)
            {
                trafficChannelManager.setCurrentControlFrequency(getFrequency(), empty);
                FrequencyConfigurationIdentifier id = FrequencyConfigurationIdentifier.create(getFrequency());
                mDecoderState1.getConfigurationIdentifierListener().receive(new IdentifierUpdateNotification(id,
                    IdentifierUpdateNotification.Operation.ADD, 1));
                mDecoderState2.getConfigurationIdentifierListener().receive(new IdentifierUpdateNotification(id,
                    IdentifierUpdateNotification.Operation.ADD, 2));
            }
        }

        /**
         * Creates a decoder state for the timeslot
         */
        private P25P2DecoderState createDecoderState(Channel channel, int timeslot,
                                                     P25TrafficChannelManager trafficChannelManager,
                                                     PatchGroupManager patchGroupManager)
        {
            P25P2DecoderState decoderState = new P25P2DecoderState(channel, timeslot, trafficChannelManager,
                patchGroupManager);
            decoderState.setDuplicateEventDetector(getDuplicateEventDetector());
            decoderState.setDecoderStateListener(decoderStateEvent -> {
                getMessagePackager().add(decoderStateEvent);
                getChannelStateTracker().receive(decoderStateEvent);
            });
            decoderState.addDecodeEventListener(decodeEvent -> getMessagePackager().add(decodeEvent));
            return decoderState;
        }

        @Override
        public Decoder createDecoder()
        {
            DecodeConfigP25Phase2 config = new DecodeConfigP25Phase2();
            config.setScrambleParameters(mScrambleParameters);
            P25P2DecoderHDQPSK decoder = new P25P2DecoderHDQPSK(config);
            decoder.process(mPreloadContent);
            return decoder;
        }

        @Override
        protected void start()
        {
            mMessageFramer.start();
            mDecoderState1.start();
            mDecoderState2.start();
        }

        @Override
        protected void processBitstream(ByteBuffer buffer)
        {
            mMessageFramer.receive(buffer);
            bitsProcessed(buffer.array().length * 8);
        }

        @Override
        protected void dispatch(IMessage message)
        {
            if(message instanceof MacMessage)
            {
                mMacCount++;

                if(message.isValid())
                {
                    mValidMacCount++;
                }
            }

            if(mDetected == null && message.isValid() && message instanceof MacMessage macMessage)
            {
                if(macMessage.getMacStructure() instanceof NetworkStatusBroadcastImplicit nsbi)
                {
                    mDetected = nsbi.getScrambleParameters();
                }
                else if(macMessage.getMacStructure() instanceof NetworkStatusBroadcastExplicit nsbe)
                {
                    mDetected = nsbe.getScrambleParameters();
                }
            }

            if(message.getTimeslot() == 1)
            {
                mDecoderState1.receive(message);
            }
            else if(message.getTimeslot() == 2)
            {
                mDecoderState2.receive(message);
            }
        }

        @Override
        public boolean isProbe()
        {
            return mProbe;
        }

        /**
         * Next pass for auto-detection: reprocess with detected parameters that differ from the parameters of this
         * pass, or probe without scrambling when this pass didn't detect any parameters.
         */
        @Override
        public RecordingProcessor getNextPass()
        {
            if(!mAutoDetect)
            {
                return null;
            }

            if(mDetected != null)
            {
                return equal(mDetected, mScrambleParameters) ? null :
                    new Processor(getFile(), mDetected.copy(), true, false);
            }

            //Probe without scrambling only when the scramble parameters don't decode the MAC messages.  Correct
            //parameters decode nearly all MAC messages and incorrect parameters very few.
            if(!mProbe && !isUnscrambled(mScrambleParameters) && !isMacDecoded())
            {
                return new Processor(getFile(), new ScrambleParameters(0, 0, 0), true, true);
            }

            return null;
        }

        @Override
        public String getStatus()
        {
            if(!mAutoDetect)
            {
                return null;
            }

            if(mDetected != null)
            {
                return "scramble parameters detected: WACN " + mDetected.getWACN() + " SYSTEM " +
                    mDetected.getSystem() + " NAC " + mDetected.getNAC();
            }

            if(isMacDecoded())
            {
                return null;
            }

            return "no Network Status Broadcast found to detect the scramble parameters - " + mValidMacCount + " of " +
                mMacCount + " MAC messages valid";
        }

        /**
         * Indicates if at least half of the MAC messages are valid, meaning that the scramble parameters are correct.
         */
        private boolean isMacDecoded()
        {
            return mMacCount > 0 && mValidMacCount * 2 >= mMacCount;
        }
    }
}
