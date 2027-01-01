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
package io.github.dsheirer.module.decode;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.TalkerAliasAutoAdder;
import io.github.dsheirer.alias.action.AliasActionManager;
import io.github.dsheirer.audio.*;
import io.github.dsheirer.audio.codec.mbe.JmbeAudioModule;
import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.Channel.ChannelType;
import io.github.dsheirer.controller.channel.map.ChannelMap;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.dsp.filter.iir.DeemphasisFilter;
import io.github.dsheirer.filter.AllPassFilter;
import io.github.dsheirer.filter.FilterSet;
import io.github.dsheirer.filter.IFilter;
import io.github.dsheirer.filter.SyncLossMessageFilter;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageProvider;
import io.github.dsheirer.message.MessageDirection;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.decode.am.AMDecoder;
import io.github.dsheirer.module.decode.am.AMDecoderState;
import io.github.dsheirer.module.decode.am.DecodeConfigAM;
import io.github.dsheirer.module.decode.aprs.APRSDecoder;
import io.github.dsheirer.module.decode.aprs.APRSDecoderState;
import io.github.dsheirer.module.decode.aprs.APRSMessageFilter;
import io.github.dsheirer.module.decode.aprs.DecodeConfigAPRS;
import io.github.dsheirer.module.decode.config.AccessCodeFilter;
import io.github.dsheirer.module.decode.config.AuxDecodeConfiguration;
import io.github.dsheirer.module.decode.config.DecodeConfigJMBE;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.cw.CWDecoder;
import io.github.dsheirer.module.decode.cw.CWDecoderState;
import io.github.dsheirer.module.decode.cw.CWMessageFilter;
import io.github.dsheirer.module.decode.nbfm.DeemphasisMode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSDecoderState;
import io.github.dsheirer.module.decode.squelch.dcs.DCSMessageFilter;
import io.github.dsheirer.module.decode.dmr.DMRDecoder;
import io.github.dsheirer.module.decode.dmr.DMRDecoderState;
import io.github.dsheirer.module.decode.dmr.DMRTrafficChannelManager;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.dpmr.DPMRDecoder;
import io.github.dsheirer.module.decode.dpmr.DPMRDecoderState;
import io.github.dsheirer.module.decode.dpmr.DPMRMessageFilter;
import io.github.dsheirer.module.decode.dpmr.DecodeConfigDPMR;
import io.github.dsheirer.module.decode.dpmr.audio.DPMRAudioModule;
import io.github.dsheirer.module.decode.dmr.audio.DMRAudioModule;
import io.github.dsheirer.module.decode.dmr.channel.DMRChannel;
import io.github.dsheirer.module.decode.dmr.channel.DMRLsn;
import io.github.dsheirer.module.decode.dmr.channel.DmrRestLsn;
import io.github.dsheirer.module.decode.dmr.message.DMRMessage;
import io.github.dsheirer.module.decode.dmr.message.filter.DmrMessageFilterSet;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.dstar.DSTARDecoder;
import io.github.dsheirer.module.decode.dstar.DSTARDecoderState;
import io.github.dsheirer.module.decode.dstar.DSTARMessageFilter;
import io.github.dsheirer.module.decode.dstar.DecodeConfigDSTAR;
import io.github.dsheirer.module.decode.dstar.audio.DSTARAudioModule;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.EDACSAnalogTrafficDecoderState;
import io.github.dsheirer.module.decode.edacs.EDACSDecoder;
import io.github.dsheirer.module.decode.edacs.EDACSDecoderState;
import io.github.dsheirer.module.decode.edacs.EDACSMessageFilter;
import io.github.dsheirer.module.decode.edacs.EDACSProVoiceAudioModule;
import io.github.dsheirer.module.decode.edacs.EDACSProVoiceDecoder;
import io.github.dsheirer.module.decode.edacs.EDACSTrafficChannelManager;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import io.github.dsheirer.module.decode.fleetsync2.Fleetsync2Decoder;
import io.github.dsheirer.module.decode.fleetsync2.Fleetsync2DecoderState;
import io.github.dsheirer.module.decode.fleetsync2.FleetsyncMessageFilter;
import io.github.dsheirer.module.decode.lj1200.LJ1200Decoder;
import io.github.dsheirer.module.decode.lj1200.LJ1200DecoderState;
import io.github.dsheirer.module.decode.lj1200.LJ1200MessageFilter;
import io.github.dsheirer.module.decode.ltrnet.DecodeConfigLTRNet;
import io.github.dsheirer.module.decode.ltrnet.LTRNetDecoder;
import io.github.dsheirer.module.decode.ltrnet.LTRNetDecoderState;
import io.github.dsheirer.module.decode.ltrnet.LTRNetMessageFilter;
import io.github.dsheirer.module.decode.ltrstandard.DecodeConfigLTRStandard;
import io.github.dsheirer.module.decode.ltrstandard.LTRStandardDecoder;
import io.github.dsheirer.module.decode.ltrstandard.LTRStandardDecoderState;
import io.github.dsheirer.module.decode.ltrstandard.LTRStandardMessageFilter;
import io.github.dsheirer.module.decode.mdc1200.MDCDecoder;
import io.github.dsheirer.module.decode.mdc1200.MDCDecoderState;
import io.github.dsheirer.module.decode.mdc1200.MDCMessageFilter;
import io.github.dsheirer.module.decode.moto.BackgroundNoiseProfile;
import io.github.dsheirer.module.decode.moto.BackgroundNoiseReducer;
import io.github.dsheirer.module.decode.moto.DecodeConfigMotorolaTypeII;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIAudioModule;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIAnalogAudioFilter;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIDecoder;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIDecoderState;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIDigitalTrafficDecoderState;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIILowSpeedDataFilter;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIMessageFilter;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIITrafficChannelManager;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIITrafficDecoderState;
import io.github.dsheirer.module.decode.moto.type.AnalogDeemphasis;
import io.github.dsheirer.module.decode.moto.type.NoiseReduction;
import io.github.dsheirer.module.decode.m17.DecodeConfigM17;
import io.github.dsheirer.module.decode.m17.M17Decoder;
import io.github.dsheirer.module.decode.m17.M17DecoderState;
import io.github.dsheirer.module.decode.m17.M17MessageFilter;
import io.github.dsheirer.module.decode.m17.audio.M17AudioModule;
import io.github.dsheirer.module.decode.mpt1327.DecodeConfigMPT1327;
import io.github.dsheirer.module.decode.mpt1327.MPT1327Decoder;
import io.github.dsheirer.module.decode.mpt1327.MPT1327DecoderState;
import io.github.dsheirer.module.decode.mpt1327.MPT1327MessageFilter;
import io.github.dsheirer.module.decode.mpt1327.MPT1327TrafficChannelManager;
import io.github.dsheirer.module.decode.mpt1327.Sync;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoder;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoderState;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.nxdn.NXDNDecoder;
import io.github.dsheirer.module.decode.nxdn.NXDNDecoderState;
import io.github.dsheirer.module.decode.nxdn.NXDNTrafficChannelManager;
import io.github.dsheirer.module.decode.nxdn.audio.NXDNAudioModule;
import io.github.dsheirer.module.decode.nxdn.layer3.filter.NXDNMessageFilterSet;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.dgps.DecodeConfigDGPS;
import io.github.dsheirer.module.decode.dgps.DgpsDecoder;
import io.github.dsheirer.module.decode.dgps.DgpsDecoderState;
import io.github.dsheirer.module.decode.dgps.DgpsMessageFilter;
import io.github.dsheirer.module.decode.fsk4.Fsk4BurstDecoder;
import io.github.dsheirer.module.decode.fsk4.Fsk4BurstDecoderState;
import io.github.dsheirer.module.decode.fsk4.Fsk4BurstMessageFilter;
import io.github.dsheirer.module.decode.pager.PagerDecoder;
import io.github.dsheirer.module.decode.pager.PagerDecoderState;
import io.github.dsheirer.module.decode.pager.PagerMessageFilter;
import io.github.dsheirer.module.decode.p25.audio.P25P1AudioModule;
import io.github.dsheirer.module.decode.p25.audio.P25P2AudioModule;
import io.github.dsheirer.module.decode.opensky.DecodeConfigOpenSky;
import io.github.dsheirer.module.decode.opensky.OpenSkyAudioModule;
import io.github.dsheirer.module.decode.opensky.OpenSkyDecoder;
import io.github.dsheirer.module.decode.opensky.OpenSkyDecoderState;
import io.github.dsheirer.module.decode.opensky.OpenSkyMessageFilter;
import io.github.dsheirer.module.decode.p25.hvd.DecodeConfigP25HVD;
import io.github.dsheirer.module.decode.p25.hvd.HvdDecoder;
import io.github.dsheirer.module.decode.p25.hvd.HvdDecoderState;
import io.github.dsheirer.module.decode.p25.hvd.HvdMessageFilter;
import io.github.dsheirer.module.decode.p25.audio.P25StationAlertAudio;
import io.github.dsheirer.module.decode.p25.audio.P25StationAlertHold;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderC4FM;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderLSM;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderState;
import io.github.dsheirer.module.decode.p25.phase1.message.filter.P25P1MessageFilterSet;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderHDQPSK;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderState;
import io.github.dsheirer.module.decode.p25.phase2.message.P25P2Message;
import io.github.dsheirer.module.decode.p25.phase2.message.filter.P25P2MessageFilterSet;
import io.github.dsheirer.module.decode.passport.DecodeConfigPassport;
import io.github.dsheirer.module.decode.passport.PassportDecoder;
import io.github.dsheirer.module.decode.passport.PassportDecoderState;
import io.github.dsheirer.module.decode.passport.PassportMessageFilter;
import io.github.dsheirer.module.decode.squelch.SquelchDecoderConfig;
import io.github.dsheirer.module.decode.tait.Tait1200Decoder;
import io.github.dsheirer.module.decode.tait.Tait1200DecoderState;
import io.github.dsheirer.module.decode.tait.Tait1200MessageFilter;
import io.github.dsheirer.module.decode.tetra.DecodeConfigTetra;
import io.github.dsheirer.module.decode.tetra.TetraDecoder;
import io.github.dsheirer.module.decode.tetra.TetraDecoderState;
import io.github.dsheirer.module.decode.tetra.TetraNetworkState;
import io.github.dsheirer.module.decode.tetra.TetraTrafficChannelManager;
import io.github.dsheirer.module.decode.tetra.audio.TetraAudioModule;
import io.github.dsheirer.module.decode.tetra.message.filter.TetraMessageFilterSet;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.module.decode.tetrapol.DecodeConfigTetrapol;
import io.github.dsheirer.module.decode.tetrapol.TetrapolDecoder;
import io.github.dsheirer.module.decode.tetrapol.TetrapolDecoderState;
import io.github.dsheirer.module.decode.tetrapol.TetrapolMessageFilter;
import io.github.dsheirer.module.decode.tetrapol.TetrapolTrafficChannelManager;
import io.github.dsheirer.module.decode.tetrapol.audio.TetrapolAudioModule;
import io.github.dsheirer.module.decode.ysf.DecodeConfigYSF;
import io.github.dsheirer.module.decode.ysf.YSFDecoder;
import io.github.dsheirer.module.decode.ysf.YSFDecoderState;
import io.github.dsheirer.module.decode.ysf.YSFMessageFilter;
import io.github.dsheirer.module.decode.ysf.audio.YSFAudioModule;
import io.github.dsheirer.module.decode.ysf.audio.YSFFullRateAudioModule;
import io.github.dsheirer.module.decode.traffic.TrafficChannelManager;
import io.github.dsheirer.module.demodulate.fm.FMDemodulatorModule;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.SourceType;
import io.github.dsheirer.source.config.SourceConfigTunerMultipleFrequency;
import io.github.dsheirer.source.tuner.channel.rotation.ChannelRotationMonitor;
import java.util.ArrayList;
import java.util.List;
import jmbe.iface.IAudioCodecV2;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Factory for creating decoder modules to use in a processing chain for any supported protocols.
 */
public class DecoderFactory
{
    private final static Logger mLog = LoggerFactory.getLogger(DecoderFactory.class);
    private static final boolean AUDIO_FILTER_ENABLE = true;

    /**
     * Returns a list of one primary decoder and any auxiliary decoders, as
     * specified in the configurations.
     *
     * @return list of configured decoders
     */
    public static List<Module> getModules(ChannelMapModel channelMapModel, Channel channel, AliasModel aliasModel,
                                          Settings settings, TrafficChannelManager trafficChannelManager,
                                          IChannelDescriptor channelDescriptor)
    {
        List<Module> modules = getPrimaryModules(channelMapModel, channel, aliasModel, settings,
                trafficChannelManager, channelDescriptor);
        modules.addAll(getAuxiliaryDecoders(channel.getAuxDecodeConfiguration()));
        return modules;
    }

    /**
     * Constructs a primary decoder as specified in the decode configuration
     *
     * @param channelMapModel for channel map lookups
     * @param channel configuration
     * @param aliasModel for alias lookups
     * @param settings instance
     * @param trafficChannelManager optional traffic channel manager to use
     * @param channelDescriptor to preload into the decoder state as the current channel.
     * @return list of modules to use for a processing chain
     */
    public static List<Module> getPrimaryModules(ChannelMapModel channelMapModel, Channel channel, AliasModel aliasModel,
                                                 Settings settings, TrafficChannelManager trafficChannelManager,
                                                 IChannelDescriptor channelDescriptor)
    {
        List<Module> modules = new ArrayList<>();

        AliasList aliasList = aliasModel.getAliasList(channel.getAliasListName());
        modules.add(new AliasActionManager(aliasList));

        ChannelType channelType = channel.getChannelType();

        /* Baseband low-pass filter pass and stop frequencies */
        DecodeConfiguration decodeConfig = channel.getDecodeConfiguration();

        switch(decodeConfig.getDecoderType())
        {
            case AM:
                processAM(channel, modules, aliasList, decodeConfig);
                break;
            case APRS:
                processAPRS(channel, modules, (DecodeConfigAPRS)decodeConfig);
                break;
            case DGPS:
                modules.add(new DgpsDecoder());
                modules.add(new DgpsDecoderState());
                break;
            case DMR:
                processDMR(channel, settings, modules, aliasList, (DecodeConfigDMR)decodeConfig,
                    trafficChannelManager, channelDescriptor);
                break;
            case TETRAPOL:
                processTetrapol(channel, settings, modules, aliasList, (DecodeConfigTetrapol)decodeConfig,
                    trafficChannelManager, channelDescriptor);
                break;
            case EDACS:
                processEDACS(settings, channel, modules, aliasList, decodeConfig, trafficChannelManager,
                    channelDescriptor);
                break;
            case LTR:
                processLTRStandard(channel, modules, aliasList, (DecodeConfigLTRStandard) decodeConfig);
                break;
            case LTR_NET:
                processLTRNet(channel, modules, aliasList, (DecodeConfigLTRNet) decodeConfig);
                break;
            case MPT1327:
                processMPT1327(channelMapModel, channel, modules, aliasList, channelType,
                        (DecodeConfigMPT1327) decodeConfig);
                break;
            case NBFM:
                processNBFM(channel, modules, aliasList, decodeConfig);
                break;
            case NXDN:
                processNXDN(channel, settings, modules, aliasList, decodeConfig, trafficChannelManager, channelDescriptor);
                break;
            case PASSPORT:
                processPassport(channel, modules, aliasList, (DecodeConfigPassport) decodeConfig);
                break;
            case OPENSKY:
                OpenSkyDecoder openSky = new OpenSkyDecoder();
                modules.add(openSky);

                for(int timeslot: decodeConfig.getTimeslots())
                {
                    OpenSkyDecoderState openSkyState = new OpenSkyDecoderState(timeslot);
                    openSky.addSyncListener(openSkyState::syncDetected);
                    openSkyState.setCurrentChannel(channelDescriptor);
                    modules.add(openSkyState);
                }

                //The audio modules must follow the decoder states, which control the squelch for each message
                for(int timeslot: decodeConfig.getTimeslots())
                {
                    OpenSkyAudioModule openSkyAudio = new OpenSkyAudioModule(settings, aliasList, timeslot);
                    configureJMBEAudioModule(openSkyAudio, (DecodeConfigOpenSky)decodeConfig);
                    modules.add(openSkyAudio);
                }
                break;
            case P25_HVD:
                HvdDecoder hvd = new HvdDecoder();
                modules.add(hvd);
                P25TrafficChannelManager hvdTCM;

                if(channel.isTrafficChannel() && trafficChannelManager instanceof P25TrafficChannelManager parentTCM)
                {
                    hvdTCM = parentTCM;
                }
                else
                {
                    hvdTCM = new P25TrafficChannelManager(channel);
                    modules.add(hvdTCM);
                }

                HvdDecoderState hvdState = new HvdDecoderState(hvdTCM);
                hvd.addSyncListener(hvdState::syncDetected);
                hvdState.setCurrentChannel(channelDescriptor);
                modules.add(hvdState);
                break;
            case P25_PHASE1:
                processP25Phase1(channel, settings, modules, aliasList, trafficChannelManager, channelDescriptor);
                break;
            case P25_PHASE2:
                processP25Phase2(channel, settings, modules, aliasList, trafficChannelManager, channelDescriptor);
                break;
            case MOTOROLA_TYPE_II:
                processMotorolaTypeII(channel, settings, modules, aliasList, (DecodeConfigMotorolaTypeII)decodeConfig);
                break;
            case TETRA:
                processTetra(channel, settings, modules, aliasList, (DecodeConfigTetra)decodeConfig,
                    trafficChannelManager, channelDescriptor);
                break;
            case M17:
                processM17(modules, aliasList, (DecodeConfigM17)decodeConfig);
                break;
            case YSF:
                processYSF(settings, modules, aliasList, (DecodeConfigYSF)decodeConfig);
                break;
            case DPMR:
                processDPMR(settings, modules, aliasList, (DecodeConfigDPMR)decodeConfig);
                break;
            case DSTAR:
                processDSTAR(settings, modules, aliasList, (DecodeConfigDSTAR)decodeConfig);
                break;
            default:
                throw new IllegalArgumentException("Unknown decoder type [" + decodeConfig.getDecoderType().toString() + "]");
        }

        configureTalkerAliasAutoAdd(channel, modules, aliasModel);

        for(Module module: modules)
        {
            if(module instanceof TrafficChannelManager tcm)
            {
                tcm.setAliasList(aliasList);
            }
        }

        return modules;
    }

    /**
     * Creates decoder modules for a Motorola Type II (SmartNet/SmartZone) control channel or traffic channel
     * @param channel configuration
     * @param settings reference
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param decodeConfig for the channel
     */
    private static void processMotorolaTypeII(Channel channel, Settings settings, List<Module> modules,
                                              AliasList aliasList, DecodeConfigMotorolaTypeII decodeConfig)
    {
        if(channel.isTrafficChannel() && decodeConfig.isDigitalVoice())
        {
            //Digital traffic channel: P25 Phase 1 voice frames and IMBE audio via the JMBE library.  The talkgroup
            //and radio of the call are the ones from the control channel grant.
            modules.add(new P25P1DecoderC4FM());
            modules.add(new MotorolaTypeIIDigitalTrafficDecoderState());
            modules.add(new P25P1AudioModule(settings, aliasList));
        }
        else if(channel.isTrafficChannel())
        {
            DecodeConfigNBFM nbfmConfig = new DecodeConfigNBFM();
            modules.add(new NBFMDecoder(nbfmConfig));
            modules.add(new MotorolaTypeIITrafficDecoderState(channel.getName(), nbfmConfig));
            List<AbstractAudioFilter> filterList = new ArrayList<>();
            filterList.add(new MotorolaTypeIILowSpeedDataFilter());
            BackgroundNoiseReducer noiseReducer = null;

            if(decodeConfig.getNoiseReduction() != NoiseReduction.OFF)
            {
                //The traffic channels of a control channel share the background that they learn
                String site = channel.getSystem() + "/" + channel.getSite() + "/" + channel.getName();
                noiseReducer = new BackgroundNoiseReducer(BackgroundNoiseProfile.forSite(site),
                    decodeConfig.getNoiseReduction().getLimit());
                filterList.add(noiseReducer);
            }

            if(decodeConfig.getAnalogDeemphasis() != AnalogDeemphasis.NONE)
            {
                filterList.add(new MotorolaTypeIIAnalogAudioFilter(decodeConfig.getAnalogDeemphasis()));
            }

            modules.add(new MotorolaTypeIIAudioModule(aliasList, filterList, noiseReducer));
        }
        else
        {
            //The control channel carries no audio
            modules.add(new MotorolaTypeIIDecoder(decodeConfig));
            MotorolaTypeIITrafficChannelManager trafficChannelManager =
                new MotorolaTypeIITrafficChannelManager(channel, decodeConfig);
            modules.add(trafficChannelManager);
            modules.add(new MotorolaTypeIIDecoderState(decodeConfig, trafficChannelManager));

            //Add a channel rotation monitor when we have multiple control channel frequencies specified
            if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
                sctmf.hasMultipleFrequencies())
            {
                List<State> activeStates = new ArrayList<>();
                activeStates.add(State.CONTROL);
                modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
            }
        }
    }

    /**
     * Configures the traffic channel manager of a standard (control) channel to automatically add talker aliases to
     * the channel's alias list, when the channel is configured for it.  Traffic channels share the talker alias manager
     * of their control channel, so they use the control channel's setting.
     * @param channel configuration
     * @param modules for the channel
     * @param aliasModel to add aliases to
     */
    private static void configureTalkerAliasAutoAdd(Channel channel, List<Module> modules, AliasModel aliasModel)
    {
        if(channel.isStandardChannel() && channel.isAutoAddTalkerAliases() &&
            channel.getDecodeConfiguration().getDecoderType().providesTalkerAlias() &&
            channel.getAliasListName() != null && !channel.getAliasListName().isEmpty())
        {
            TalkerAliasAutoAdder autoAdder = new TalkerAliasAutoAdder(aliasModel, channel.getAliasListName());

            for(Module module: modules)
            {
                if(module instanceof TrafficChannelManager tcm && tcm.getTalkerAliasManager() != null)
                {
                    tcm.getTalkerAliasManager().setTalkerAliasListener(autoAdder);
                }
            }
        }
    }

    /**
     * Creates the dPMR decoder, decoder state and AMBE+2 audio module.
     */
    private static void processDPMR(Settings settings, List<Module> modules, AliasList aliasList,
                                    DecodeConfigDPMR decodeConfig)
    {
        modules.add(new DPMRDecoder(decodeConfig));
        modules.add(new DPMRDecoderState());
        DPMRAudioModule audioModule = new DPMRAudioModule(settings, aliasList);
        configureJMBEAudioModule(audioModule, decodeConfig);
        modules.add(audioModule);
    }

    /**
     * Creates decoder modules for the APRS decoder, which doesn't have audio.
     * @param channel configuration
     * @param modules collection to add to
     * @param decodeConfig for the channel
     */
    private static void processAPRS(Channel channel, List<Module> modules, DecodeConfigAPRS decodeConfig)
    {
        modules.add(new APRSDecoder());
        modules.add(new APRSDecoderState());

        SourceType sourceType = channel.getSourceConfiguration().getSourceType();

        if(sourceType == SourceType.TUNER || sourceType == SourceType.TUNER_MULTIPLE_FREQUENCIES)
        {
            modules.add(new FMDemodulatorModule(decodeConfig.getChannelBandwidth()));
        }
    }

    /**
     * Creates the D-STAR decoder, AMBE audio module and decoder state.  The audio module precedes the decoder state so
     * that it closes the audio of a transmission that has no end pattern before the decoder state updates the
     * identifiers from the header of the next transmission.
     */
    private static void processDSTAR(Settings settings, List<Module> modules, AliasList aliasList,
                                     DecodeConfigDSTAR decodeConfig)
    {
        modules.add(new DSTARDecoder(decodeConfig));
        DSTARAudioModule audioModule = new DSTARAudioModule(settings, aliasList);
        configureJMBEAudioModule(audioModule, decodeConfig);
        modules.add(audioModule);
        modules.add(new DSTARDecoderState());
    }

    /**
     * Creates the M17 decoder, decoder state and audio module.  M17 uses the Codec 2 audio codec, which is built in, so
     * it doesn't have JMBE library settings.
     */
    private static void processM17(List<Module> modules, AliasList aliasList, DecodeConfigM17 decodeConfig)
    {
        modules.add(new M17Decoder(decodeConfig));
        modules.add(new M17DecoderState());
        modules.add(new M17AudioModule(aliasList));
    }

    /**
     * Creates the Yaesu System Fusion (YSF) decoder, decoder state and audio modules.  YSF transmissions use AMBE+2
     * half-rate (V/D mode 1 and 2) or IMBE full-rate (voice full rate) audio, so the channel has an audio module for
     * each codec.
     */
    private static void processYSF(Settings settings, List<Module> modules, AliasList aliasList,
                                   DecodeConfigYSF decodeConfig)
    {
        modules.add(new YSFDecoder(decodeConfig));
        modules.add(new YSFDecoderState());

        YSFAudioModule halfRateAudioModule = new YSFAudioModule(settings, aliasList);
        configureJMBEAudioModule(halfRateAudioModule, decodeConfig);
        modules.add(halfRateAudioModule);

        YSFFullRateAudioModule fullRateAudioModule = new YSFFullRateAudioModule(settings, aliasList);
        configureJMBEAudioModule(fullRateAudioModule, decodeConfig);
        modules.add(fullRateAudioModule);
    }

    /**
     * Creates the TETRA decoder and a decoder state and audio module for each of the four timeslots.  A trunked
     * (standard) channel creates a traffic channel manager to follow calls onto the other carriers of the cell, and the
     * traffic channels share it and its network state.
     * @param trafficChannelManager of the control channel, for a traffic channel, otherwise null
     */
    private static void processTetra(Channel channel, Settings settings, List<Module> modules, AliasList aliasList,
                                     DecodeConfigTetra decodeConfig, TrafficChannelManager trafficChannelManager,
                                     IChannelDescriptor channelDescriptor)
    {
        modules.add(new TetraDecoder(decodeConfig));
        TetraTrafficChannelManager tetraTrafficChannelManager = null;

        if(channel.isStandardChannel() && decodeConfig.getMode() == TetraMode.TMO)
        {
            tetraTrafficChannelManager = new TetraTrafficChannelManager(channel);
            modules.add(tetraTrafficChannelManager);
        }
        else if(channel.isTrafficChannel() && trafficChannelManager instanceof TetraTrafficChannelManager parent)
        {
            tetraTrafficChannelManager = parent;
        }

        TetraNetworkState networkState = tetraTrafficChannelManager != null ?
            tetraTrafficChannelManager.getNetworkState() : new TetraNetworkState();

        for(int timeslot: decodeConfig.getTimeslots())
        {
            TetraDecoderState state = new TetraDecoderState(channel, timeslot, networkState,
                tetraTrafficChannelManager);
            state.setCurrentChannel(channelDescriptor);
            modules.add(state);
            modules.add(TetraAudioModule.create(settings, aliasList, timeslot, decodeConfig.getSpeechCodec()));
        }

        //Add a channel rotation monitor when we have multiple control channel frequencies specified
        if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
            sctmf.hasMultipleFrequencies())
        {
            List<State> activeStates = new ArrayList<>();
            activeStates.add(State.CONTROL);
            modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
        }
    }

    /**
     * Creates decoder modules for APCO-25 Phase 2 decoder
     * @param channel configuration
     * @param settings reference
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param trafficChannelManager from parent, if this is for a traffic channel, otherwise this can be null and it
     * will be created automatically.
     */
    private static void processP25Phase2(Channel channel, Settings settings, List<Module> modules,
                                         AliasList aliasList, TrafficChannelManager trafficChannelManager,
                                         IChannelDescriptor channelDescriptor)
    {

        modules.add(new P25P2DecoderHDQPSK((DecodeConfigP25Phase2)channel.getDecodeConfiguration()));

        P25TrafficChannelManager p25TrafficChannelManager = null;

        if(channel.getChannelType() == ChannelType.STANDARD)
        {
            p25TrafficChannelManager = new P25TrafficChannelManager(channel);
        }
        else if(trafficChannelManager instanceof P25TrafficChannelManager p25)
        {
            p25TrafficChannelManager = p25;
        }
        else
        {
            p25TrafficChannelManager = new P25TrafficChannelManager(channel);
        }

        //Only add traffic channel manager to the modules if this is the control channel
        if(channel.isStandardChannel())
        {
            modules.add(p25TrafficChannelManager);
        }

        //A single patch group manager is shared across both timeslots
        PatchGroupManager patchGroupManager = new PatchGroupManager();

        P25P2DecoderState decoderState1 = new P25P2DecoderState(channel, P25P2Message.TIMESLOT_1, p25TrafficChannelManager, patchGroupManager);
        decoderState1.setCurrentChannel(channelDescriptor);
        P25P2DecoderState decoderState2 = new P25P2DecoderState(channel, P25P2Message.TIMESLOT_2, p25TrafficChannelManager, patchGroupManager);
        decoderState2.setCurrentChannel(channelDescriptor);
        modules.add(decoderState1);
        modules.add(decoderState2);

        if(channel.getDecodeConfiguration() instanceof  DecodeConfigP25Phase2 configP25P2)
        {
            P25P2AudioModule audioModule1 = new P25P2AudioModule(settings, P25P2Message.TIMESLOT_1, aliasList);
            P25P2AudioModule audioModule2 = new P25P2AudioModule(settings, P25P2Message.TIMESLOT_2, aliasList);
            configureJMBEAudioModule(audioModule1, configP25P2);
            configureJMBEAudioModule(audioModule2, configP25P2);
            configureP25StationAlert(audioModule1, channel, configP25P2, Protocol.APCO25_PHASE2,
                P25P2Message.TIMESLOT_1);
            configureP25StationAlert(audioModule2, channel, configP25P2, Protocol.APCO25_PHASE2,
                P25P2Message.TIMESLOT_2);
            modules.add(audioModule1);
            modules.add(audioModule2);
        }

        //Add a channel rotation monitor when we have multiple control channel frequencies specified
        if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
                sctmf.hasMultipleFrequencies())
        {
            List<State> activeStates = new ArrayList<>();
            activeStates.add(State.CONTROL);
            modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
        }
    }

    /**
     * Creates decoder modules for APCO-25 Phase 1 decoder
     * @param channel configuration
     * @param settings reference
     * @param modules collection to add to
     * @param aliasList for the channel
     */
    private static void processP25Phase1(Channel channel, Settings settings, List<Module> modules,
                                         AliasList aliasList, TrafficChannelManager trafficChannelManager,
                                         IChannelDescriptor channelDescriptor)
    {
        if(channel.getDecodeConfiguration() instanceof DecodeConfigP25Phase1 configP25P1)
        {
            switch(configP25P1.getModulation())
            {
                case C4FM:
                    modules.add(new P25P1DecoderC4FM());
                    break;
                case CQPSK:
                    modules.add(new P25P1DecoderLSM());
                    break;
                default:
                    throw new IllegalArgumentException("Unrecognized P25 Phase 1 Modulation [" + configP25P1.getModulation() + "]");
            }

            if(channel.getChannelType() == ChannelType.STANDARD)
            {
                P25TrafficChannelManager primaryTCM = new P25TrafficChannelManager(channel);
                modules.add(primaryTCM);
                modules.add(new P25P1DecoderState(channel, primaryTCM));
            }
            else if(trafficChannelManager instanceof P25TrafficChannelManager parentTCM)
            {
                P25P1DecoderState decoderState = new P25P1DecoderState(channel, parentTCM);
                decoderState.setCurrentChannel(channelDescriptor);
                modules.add(decoderState);
            }
            else
            {
                mLog.warn("Expected non-null traffic channel manager for channel " + channel.getName());
            }

            P25P1AudioModule audioModule = new P25P1AudioModule(settings, aliasList);
            configureJMBEAudioModule(audioModule, configP25P1);
            audioModule.setNacFilter(configP25P1.getNacFilter());
            configureP25StationAlert(audioModule, channel, configP25P1, Protocol.APCO25, 0);
            modules.add(audioModule);

            //Add a channel rotation monitor when we have multiple control channel frequencies specified
            if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
                    sctmf.hasMultipleFrequencies())
            {
                List<State> activeStates = new ArrayList<>();
                activeStates.add(State.CONTROL);
                modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
            }
        }
    }

    /**
     * Creates decoder modules for Passport decoder
     * @param channel configuration
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param decodeConfig for the channel
     */
    private static void processPassport(Channel channel, List<Module> modules, AliasList aliasList, DecodeConfigPassport decodeConfig) {
        modules.add(new PassportDecoder(decodeConfig));
        modules.add(new PassportDecoderState());
        List<AbstractAudioFilter> filterList = new ArrayList<>();
        filterList.add(new HighPassAudioFilter());
        modules.add(new AudioModule(aliasList, filterList));
        if(channel.getSourceConfiguration().getSourceType() == SourceType.TUNER)
        {
            modules.add(new FMDemodulatorModule(decodeConfig.getChannelBandwidth()));
        }
    }

    /**
     * Creates decoder modules for MPT-1327 decoder
     * @param channelMapModel to use in calculating traffic channel frequencies
     * @param channel configuration
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param channelType for control or traffic
     * @param decodeConfig configuration
     */
    private static void processMPT1327(ChannelMapModel channelMapModel, Channel channel, List<Module> modules,
                                       AliasList aliasList, ChannelType channelType, DecodeConfigMPT1327 decodeConfig)
    {
        DecodeConfigMPT1327 mptConfig = decodeConfig;
        ChannelMap channelMap = channelMapModel.getChannelMap(mptConfig.getChannelMapName());
        Sync sync = mptConfig.getSync();
        modules.add(new MPT1327Decoder(sync, decodeConfig.getChannelBandwidth()));
        List<AbstractAudioFilter> filterList = new ArrayList<>();
        filterList.add(new HighPassAudioFilter());
        final int callTimeoutMilliseconds = mptConfig.getCallTimeoutSeconds() * 1000;

        // Set max segment audio sample length slightly above call timeout to
        // not create a new segment if the processing chain finishes a bit after
        // actual call timeout.
        long maxAudioSegmentLengthMillis = (callTimeoutMilliseconds + 5000);
        modules.add(new AudioModule(aliasList, AbstractAudioModule.DEFAULT_TIMESLOT, maxAudioSegmentLengthMillis, filterList));

        SourceType sourceType = channel.getSourceConfiguration().getSourceType();
        if(sourceType == SourceType.TUNER || sourceType == SourceType.TUNER_MULTIPLE_FREQUENCIES)
        {
            modules.add(new FMDemodulatorModule(decodeConfig.getChannelBandwidth()));
        }

        if(channelType == ChannelType.STANDARD)
        {
            MPT1327TrafficChannelManager trafficChannelManager = new MPT1327TrafficChannelManager(channel, channelMap);
            modules.add(trafficChannelManager);
            modules.add(new MPT1327DecoderState(trafficChannelManager, channelType, callTimeoutMilliseconds));
        }
        else
        {
            modules.add(new MPT1327DecoderState(channelType, callTimeoutMilliseconds));
        }

        //Add a channel rotation monitor when we have multiple control channel frequencies specified
        if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
            sctmf.hasMultipleFrequencies())
        {
            List<State> activeStates = new ArrayList<>();
            activeStates.add(State.CONTROL);
            modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
        }
    }

    /**
     * Creates decoder modules for LTR-Net decoder
     * @param channel configuration
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param decodeConfig for the channel
     */
    private static void processLTRNet(Channel channel, List<Module> modules, AliasList aliasList, DecodeConfigLTRNet decodeConfig) {
        modules.add(new LTRNetDecoder(decodeConfig));
        modules.add(new LTRNetDecoderState());
        List<AbstractAudioFilter> filterList = new ArrayList<>();
        filterList.add(new HighPassAudioFilter());
        modules.add(new AudioModule(aliasList, filterList));
        if(channel.getSourceConfiguration().getSourceType() == SourceType.TUNER)
        {
            modules.add(new FMDemodulatorModule(decodeConfig.getChannelBandwidth()));
        }
    }

    /**
     * Creates decoder modules for LTR decoder
     * @param channel configuration
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param decodeConfig for the channel
     */
    private static void processLTRStandard(Channel channel, List<Module> modules, AliasList aliasList, DecodeConfigLTRStandard decodeConfig) {
        MessageDirection direction = decodeConfig.getMessageDirection();
        modules.add(new LTRStandardDecoder(direction));
        modules.add(new LTRStandardDecoderState());
        List<AbstractAudioFilter> filterList = new ArrayList<>();
        filterList.add(new HighPassAudioFilter());
        modules.add(new AudioModule(aliasList, filterList));
        if(channel.getSourceConfiguration().getSourceType() == SourceType.TUNER)
        {
            modules.add(new FMDemodulatorModule(decodeConfig.getChannelBandwidth()));
        }
    }

    /**
     * Creates decoder modules for an EDACS control channel or traffic channel
     * @param settings instance
     * @param channel configuration
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param decodeConfig for the channel
     * @param trafficChannelManager of the control channel, when this is a traffic channel
     * @param channelDescriptor to preload into the decoder state as the current channel
     */
    private static void processEDACS(Settings settings, Channel channel, List<Module> modules,
                                     AliasList aliasList, DecodeConfiguration decodeConfig,
                                     TrafficChannelManager trafficChannelManager,
                                     IChannelDescriptor channelDescriptor)
    {
        if(!(decodeConfig instanceof DecodeConfigEDACS config))
        {
            throw new IllegalArgumentException("Can't create EDACS decoder - unrecognized decode config type: " +
                (decodeConfig != null ? decodeConfig.getClass() : "null/empty"));
        }

        if(channel.isTrafficChannel())
        {
            if(config.getVoiceMode() == VoiceMode.PROVOICE)
            {
                //Digital traffic channel: ProVoice framing and IMBE audio via the JMBE library
                modules.add(new EDACSProVoiceDecoder(config.getProVoiceVoiceMarkerValue()));
                EDACSDecoderState decoderState = new EDACSDecoderState(channel,
                    trafficChannelManager instanceof EDACSTrafficChannelManager edacs ? edacs : null);
                decoderState.setCurrentChannel(channelDescriptor);
                modules.add(decoderState);
                modules.add(new EDACSProVoiceAudioModule(settings, aliasList));
            }
            else
            {
                //Analog traffic channel
                DecodeConfigNBFM nbfmConfig = new DecodeConfigNBFM();
                modules.add(new NBFMDecoder(nbfmConfig));
                modules.add(new EDACSAnalogTrafficDecoderState(channel.getName(), nbfmConfig));
                List<AbstractAudioFilter> filterList = new ArrayList<>();
                filterList.add(new HighPassAudioFilter());
                modules.add(new AudioModule(aliasList, 0, 60000, filterList));
            }
        }
        else
        {
            //Control channel: data only, audio is on the traffic channels
            modules.add(new EDACSDecoder(config.getAddressing(), config.getSignalRate(), config.isEsk()));
            EDACSTrafficChannelManager tcm = new EDACSTrafficChannelManager(config.getTrafficChannelPoolSize());
            tcm.createTrafficChannels(channel, config);
            modules.add(tcm);
            modules.add(new EDACSDecoderState(channel, tcm));

            //Add a channel rotation monitor when we have multiple control channel frequencies specified
            if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
                    sctmf.hasMultipleFrequencies())
            {
                List<State> activeStates = new ArrayList<>();
                activeStates.add(State.CONTROL);
                modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
            }
        }
    }

    /**
     * Creates decoder modules for Narrow Band FM decoder
     * @param channel configuration
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param decodeConfig for the channel
     */
    private static void processNBFM(Channel channel, List<Module> modules, AliasList aliasList, DecodeConfiguration decodeConfig)
    {
        if(!(decodeConfig instanceof DecodeConfigNBFM))
        {
            throw new IllegalArgumentException("Can't create NBFM decoder - unrecognized decode config type: " +
                    (decodeConfig != null ? decodeConfig.getClass() : "null/empty"));
        }

        DecodeConfigNBFM decodeConfigNBFM = (DecodeConfigNBFM)decodeConfig;
        NBFMDecoderState decoderState = new NBFMDecoderState(channel.getName(), decodeConfigNBFM);
        NBFMDecoder decoder = new NBFMDecoder(decodeConfigNBFM, channel.getName());
        modules.add(decoder);
        modules.add(decoderState);
        modules.add(new AudioModule(aliasList, 0, 60000, NBFMDecoder.createAudioFilters(decodeConfigNBFM)));
    }

    /**
     * Creates decoder modules for AM decoder
     * @param channel configuration
     * @param modules collection to add to
     * @param aliasList for the channel
     * @param decodeConfig for the channel
     */
    private static void processAM(Channel channel, List<Module> modules, AliasList aliasList, DecodeConfiguration decodeConfig)
    {
        if(decodeConfig instanceof DecodeConfigAM configAM)
        {
            modules.add(new AMDecoder(configAM));
            modules.add(new AMDecoderState(channel.getName(), configAM));
            List<AbstractAudioFilter> filterList = new ArrayList<>();   // no default filtering for AM
            modules.add(new AudioModule(aliasList, 0, 60000, filterList));
        }
        else
        {
            throw new IllegalArgumentException("Can't create AM decoder - unrecognized decode config type: " +
                    (decodeConfig != null ? decodeConfig.getClass() : "null/empty"));
        }
    }

    /**
     * Creates the TETRAPOL decoder modules.  A standard (control) channel has a traffic channel manager that follows
     * the traffic channels it assigns, and a traffic channel's decoder state tears the traffic channel down when its
     * call ends.  The audio module follows the decoder state, which opens the squelch for the first voice frame of a call.
     */
    private static void processTetrapol(Channel channel, Settings settings, List<Module> modules, AliasList aliasList,
                                        DecodeConfigTetrapol config,
                                        TrafficChannelManager trafficChannelManager,
                                        IChannelDescriptor channelDescriptor)
    {
        //Add a channel rotation monitor when we have multiple control channel frequencies specified
        if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
            sctmf.hasMultipleFrequencies())
        {
            List<State> activeStates = new ArrayList<>();
            activeStates.add(State.CONTROL);
            modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
        }

        modules.add(new TetrapolDecoder(config));

        if(channel.getChannelType() == ChannelType.STANDARD)
        {
            TetrapolTrafficChannelManager tetrapolTCM = new TetrapolTrafficChannelManager(channel);
            modules.add(tetrapolTCM);
            modules.add(new TetrapolDecoderState(tetrapolTCM, false));
        }
        else
        {
            //A traffic channel reports its calls to the traffic channel manager of the control channel that started it
            TetrapolDecoderState decoderState = new TetrapolDecoderState(
                trafficChannelManager instanceof TetrapolTrafficChannelManager parent ? parent : null, true);
            decoderState.setDataChannel(config.isDataChannel());
            decoderState.setCurrentChannel(channelDescriptor);
            modules.add(decoderState);
        }

        if(!config.isDataChannel())
        {
            modules.add(new TetrapolAudioModule(settings, aliasList));
        }
    }

    /**
     * Creates decoder modules for the NXDN decoder.
     * @param channel configuration with center frequency
     * @param modules to receive the decoder modules
     * @param aliasList for aliases.
     * @param decodeConfig with details
     */
    private static void processNXDN(Channel channel, Settings settings, List<Module> modules,
                                    AliasList aliasList, DecodeConfiguration decodeConfig,
                                    TrafficChannelManager trafficChannelManager, IChannelDescriptor channelDescriptor)
    {
        if(decodeConfig instanceof DecodeConfigNXDN configNXDN)
        {
            //Add a channel rotation monitor when we have multiple control channel frequencies specified
            if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
                    sctmf.hasMultipleFrequencies())
            {
                List<State> activeStates = new ArrayList<>();
                activeStates.add(State.CONTROL);
                modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
            }

            modules.add(new NXDNDecoder(configNXDN));

            NXDNAudioModule audioModule = new NXDNAudioModule(settings, aliasList);
            configureJMBEAudioModule(audioModule, configNXDN);
            audioModule.setRanFilter(configNXDN.getEffectiveRanFilter());
            modules.add(audioModule);

            if(channel.getChannelType() == ChannelType.STANDARD)
            {
                NXDNTrafficChannelManager primaryTCM = new NXDNTrafficChannelManager(channel);
                modules.add(primaryTCM);
                modules.add(new NXDNDecoderState(channel, primaryTCM));
            }
            else if(trafficChannelManager instanceof NXDNTrafficChannelManager parentTCM)
            {
                NXDNDecoderState decoderState = new NXDNDecoderState(channel, parentTCM);
                decoderState.setCurrentChannel(channelDescriptor);
                modules.add(decoderState);
            }
            else
            {
                mLog.warn("Expected non-null NXDN traffic channel manager for channel " + channel.getName());
            }

        }
        else
        {
            throw new IllegalArgumentException("Can't create NXDN decoder - unrecognized config: " + decodeConfig);
        }
    }

    /**
     * Configures the JMBE audio module with library version 2.0+ features.
     * @param audioModule with optional supported features
     * @param config with JMBE feature values
     */
    private static void configureJMBEAudioModule(JmbeAudioModule audioModule, DecodeConfigJMBE config)
    {
        audioModule.setFeature(IAudioCodecV2.FEATURE_LEGACY_TONE_LEVELS, config.isLegacyToneLevels());
        audioModule.setFeature(IAudioCodecV2.FEATURE_AUTOMATIC_GAIN_CONTROL, config.isAGC());
        audioModule.setFeature(IAudioCodecV2.FEATURE_NOISE_GENERATOR_GAIN, config.getComfortNoiseGain());
        audioModule.setFeature(IAudioCodecV2.FEATURE_TONE_GENERATOR_GAIN, config.getToneGain());
    }

    /**
     * Creates modules for DMR decoder setup.
     *
     * Note: on some DMR systems (e.g. Capacity+) we convert standard channels to traffic channels (when rest channel
     * changes) and so we reuse the traffic channel manager from the converted channel.
     *
     * @param channel for the DMR decoder
     * @param settings for access to JMBE audio library
     * @param modules list to add to
     * @param aliasList for the audio module
     * @param decodeConfig for the DMR configuration
     * @param trafficChannelManager optional traffic channel manager to re-use
     * @param channelDescriptor for the channel.
     */
    private static void processDMR(Channel channel, Settings settings, List<Module> modules,
                                   AliasList aliasList, DecodeConfigDMR decodeConfig,
                                   TrafficChannelManager trafficChannelManager, IChannelDescriptor channelDescriptor)
    {
        modules.add(new DMRDecoder(decodeConfig, channel.isTrafficChannel()));

        DMRTrafficChannelManager dmrTrafficChannelManager = null;

        if(trafficChannelManager instanceof DMRTrafficChannelManager)
        {
            dmrTrafficChannelManager = (DMRTrafficChannelManager)trafficChannelManager;
        }
        else
        {
            dmrTrafficChannelManager = new DMRTrafficChannelManager(channel);
        }

        //Only register the traffic channel manager as a module if this is the parent control channel.
        if(channel.isStandardChannel())
        {
            modules.add(dmrTrafficChannelManager);
        }

        DMRDecoderState state1 = new DMRDecoderState(channel, DMRMessage.TIMESLOT_1, dmrTrafficChannelManager);
        DMRDecoderState state2 = new DMRDecoderState(channel, DMRMessage.TIMESLOT_2, dmrTrafficChannelManager);

        //Register the states with each other so that they can pass Cap+ site status messaging to resolve current channel
        state1.setSisterDecoderState(state2);
        state2.setSisterDecoderState(state1);

        //If an LSN is provided, apply it to both of the decoder states.
        if(channelDescriptor instanceof DMRLsn lsn)
        {
            //If this is a REST descriptor, change it to a standard LSN descriptor.
            if(channelDescriptor instanceof DmrRestLsn rest)
            {
                lsn = new DMRLsn(rest.getLsn());
                lsn.setTimeslotFrequency(rest.getTimeslotFrequency());
            }

            if(lsn.getTimeslot() == DMRMessage.TIMESLOT_1)
            {
                state1.setCurrentChannel(lsn);
                state2.setCurrentChannel(lsn.getSisterTimeslot());
            }
            else
            {
                state1.setCurrentChannel(lsn.getSisterTimeslot());
                state2.setCurrentChannel(lsn);
            }
        }

        if(decodeConfig.hasChannelGrantEvent())
        {
            DecodeEvent event = decodeConfig.getChannelGrantEvent();

            if(decodeConfig.getChannelGrantEvent().getTimeslot() == DMRMessage.TIMESLOT_1)
            {
                state1.setCurrentCallEvent(event);

                if(event.getChannelDescriptor() instanceof DMRChannel dmrChannel)
                {
                    state2.setCurrentChannel(dmrChannel.getSisterTimeslot());
                }
            }
            else
            {
                state2.setCurrentCallEvent(event);

                if(event.getChannelDescriptor() instanceof DMRChannel dmrChannel)
                {
                    state1.setCurrentChannel(dmrChannel.getSisterTimeslot());
                }
            }
        }

        modules.add(state1);
        modules.add(state2);

        DMRAudioModule audioModule1 = new DMRAudioModule(settings, aliasList, DMRMessage.TIMESLOT_1);
        DMRAudioModule audioModule2 = new DMRAudioModule(settings, aliasList, DMRMessage.TIMESLOT_2);
        configureJMBEAudioModule(audioModule1, decodeConfig);
        configureJMBEAudioModule(audioModule2, decodeConfig);
        audioModule1.setColorCodeFilter(decodeConfig.getColorCodeFilter());
        audioModule2.setColorCodeFilter(decodeConfig.getColorCodeFilter());
        modules.add(audioModule1);
        modules.add(audioModule2);

        //Add a channel rotation monitor when we have multiple control channel frequencies specified
        if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency sctmf &&
            sctmf.hasMultipleFrequencies())
        {
            List<State> activeStates = new ArrayList<>();
            activeStates.add(State.CONTROL);
            modules.add(new ChannelRotationMonitor(activeStates, sctmf.getFrequencyRotationDelay()));
        }
    }

    /**
     * Constructs a list of auxiliary decoders, as specified in the channel configuration
     *
     * @param config - auxiliary configuration
     * @return - list of auxiliary decoders
     */
    public static List<Module> getAuxiliaryDecoders(AuxDecodeConfiguration config)
    {
        List<Module> modules = new ArrayList<>();

        if(config != null)
        {
            for(DecoderType auxDecoder : config.getAuxDecoders())
            {
                switch(auxDecoder)
                {
                    case CW_ID:
                        modules.add(new CWDecoder());
                        modules.add(new CWDecoderState());
                        break;
                    case DCS:
                        modules.add(new DCSDecoder());
                        modules.add(new DCSDecoderState());
                        break;
                    case FLEETSYNC2:
                        modules.add(new Fleetsync2Decoder());
                        modules.add(new Fleetsync2DecoderState());
                        break;
                    case MDC1200:
                        modules.add(new MDCDecoder());
                        modules.add(new MDCDecoderState());
                        break;
                    case LJ_1200:
                        modules.add(new LJ1200Decoder());
                        modules.add(new LJ1200DecoderState());
                        break;
                    case FSK4_9600:
                        modules.add(new Fsk4BurstDecoder());
                        modules.add(new Fsk4BurstDecoderState());
                        break;
                    case DGPS:
                        //Channels saved when this was an auxiliary decoder can still have it.
                        mLog.warn("DGPS is no longer an auxiliary decoder - create a DGPS channel to decode it");
                        break;
                    case PAGER:
                        modules.add(new PagerDecoder());
                        modules.add(new PagerDecoderState());
                        break;
                    case TAIT_1200:
                        modules.add(new Tait1200Decoder());
                        modules.add(new Tait1200DecoderState());
                        break;
                    default:
                        throw new IllegalArgumentException("Unrecognized auxiliary decoder type [" + auxDecoder + "]");
                }
            }
        }

        return modules;
    }

    /**
     * Assembles a filter set containing filters for the primary channel
     * decoder and each of the auxiliary decoders
     */
    public static FilterSet<IMessage> getMessageFilters(List<Module> modules)
    {
        FilterSet<IMessage> filterSet = new FilterSet<>("Message Filters");

        for(Module module : modules)
        {
            if(module instanceof Decoder decoder)
            {
                filterSet.addFilters(getMessageFilter(decoder.getDecoderType()));
            }
        }

        //Add an all-others filter as a catch-all for anything that isn't handled by the decoder filters.
        filterSet.addFilter(new AllPassFilter<>("All Other Messages Filter"));

        return filterSet;
    }

    /**
     * Returns a set of IMessageFilter objects (FilterSets or Filters) that
     * can process all messages produced by the specified decoder type.
     */
    public static List<IFilter<IMessage>> getMessageFilter(DecoderType decoder)
    {
        List<IFilter<IMessage>> filters = new ArrayList<>();

        switch(decoder)
        {
            case APRS:
                filters.add(new APRSMessageFilter());
                break;
            case CW_ID:
                filters.add(new CWMessageFilter());
                break;
            case DCS:
                filters.add(new DCSMessageFilter());
                break;
            case DMR:
                filters.add(new DmrMessageFilterSet());
                break;
            case EDACS:
                filters.add(new EDACSMessageFilter());
                break;
            case FLEETSYNC2:
                filters.add(new FleetsyncMessageFilter());
                break;
            case LJ_1200:
                filters.add(new LJ1200MessageFilter());
                break;
            case LTR_NET:
                filters.add(new LTRNetMessageFilter());
                break;
            case LTR:
                filters.add(new LTRStandardMessageFilter());
                break;
            case MDC1200:
                filters.add(new MDCMessageFilter());
                break;
            case MOTOROLA_TYPE_II:
                filters.add(new MotorolaTypeIIMessageFilter());
                break;
            case MPT1327:
                filters.add(new MPT1327MessageFilter());
                break;
            case NXDN:
                filters.add(new NXDNMessageFilterSet());
                break;
            case OPENSKY:
                filters.add(new OpenSkyMessageFilter());
                filters.add(new SyncLossMessageFilter());
                break;
            case P25_HVD:
                filters.add(new HvdMessageFilter());
                filters.add(new SyncLossMessageFilter());
                break;
            case P25_PHASE1:
                filters.add(new P25P1MessageFilterSet());
                break;
            case P25_PHASE2:
                filters.add(new P25P2MessageFilterSet());
                break;
            case FSK4_9600:
                filters.add(new Fsk4BurstMessageFilter());
                break;
            case DGPS:
                filters.add(new DgpsMessageFilter());
                break;
            case PAGER:
                filters.add(new PagerMessageFilter());
                break;
            case PASSPORT:
                filters.add(new PassportMessageFilter());
                break;
            case TAIT_1200:
                filters.add(new Tait1200MessageFilter());
                break;
            case TETRA:
                filters.add(new TetraMessageFilterSet());
                break;
            case TETRAPOL:
                filters.add(new TetrapolMessageFilter());
                filters.add(new SyncLossMessageFilter());
                break;
            case M17:
                filters.add(new M17MessageFilter());
                break;
            case YSF:
                filters.add(new YSFMessageFilter());
                break;
            case DPMR:
                filters.add(new DPMRMessageFilter());
                break;
            case DSTAR:
                filters.add(new DSTARMessageFilter());
                break;
            default:
                break;
        }

        return filters;
    }

    public static DecodeConfiguration getDefaultDecodeConfiguration()
    {
        return getDecodeConfiguration(DecoderType.NBFM);
    }

    public static DecodeConfiguration getDecodeConfiguration(DecoderType decoder)
    {
        switch(decoder)
        {
            case AM:
                return new DecodeConfigAM();
            case APRS:
                return new DecodeConfigAPRS();
            case DGPS:
                return new DecodeConfigDGPS();
            case DMR:
                return new DecodeConfigDMR();
            case LTR:
                return new DecodeConfigLTRStandard();
            case LTR_NET:
                return new DecodeConfigLTRNet();
            case MPT1327:
                return new DecodeConfigMPT1327();
            case EDACS:
                return new DecodeConfigEDACS();
            case NBFM:
                return new DecodeConfigNBFM();
            case NXDN:
                return new DecodeConfigNXDN();
            case MOTOROLA_TYPE_II:
                return new DecodeConfigMotorolaTypeII();
            case PASSPORT:
                return new DecodeConfigPassport();
            case OPENSKY:
                return new DecodeConfigOpenSky();
            case P25_HVD:
                return new DecodeConfigP25HVD();
            case P25_PHASE1:
                return new DecodeConfigP25Phase1();
            case P25_PHASE2:
                return new DecodeConfigP25Phase2();
            case TETRA:
                return new DecodeConfigTetra();
            case TETRAPOL:
                return new DecodeConfigTetrapol();
            case M17:
                return new DecodeConfigM17();
            case YSF:
                return new DecodeConfigYSF();
            case DPMR:
                return new DecodeConfigDPMR();
            case DSTAR:
                return new DecodeConfigDSTAR();
            default:
                throw new IllegalArgumentException("DecodeConfigFactory - unknown decoder type [" + decoder + "]");
        }
    }

    /**
     * Copy of an access code filter, or null
     */
    private static AccessCodeFilter copyOf(AccessCodeFilter filter)
    {
        return filter != null ? filter.copy() : null;
    }

    /**
     * Creates a copy of the configuration
     */
    public static DecodeConfiguration copy(DecodeConfiguration config)
    {
        if(config != null)
        {
            switch(config.getDecoderType())
            {
                case AM:
                    DecodeConfigAM copyAM = new DecodeConfigAM();
                    DecodeConfigAM origAM = (DecodeConfigAM)config;
                    copyAM.setBandwidth(origAM.getBandwidth());
                    copyAM.setTalkgroup(origAM.getTalkgroup());
                    copyAM.setSquelchThreshold(origAM.getSquelchThreshold());
                    copyAM.setSquelchAutoTrack(origAM.isSquelchAutoTrack());
                    return copyAM;
                case APRS:
                    DecodeConfigAPRS copyAPRS = new DecodeConfigAPRS();
                    copyAPRS.setBandwidth(((DecodeConfigAPRS)config).getBandwidth());
                    return copyAPRS;
                case DGPS:
                    return new DecodeConfigDGPS();
                case DMR:
                    DecodeConfigDMR originalDMR = (DecodeConfigDMR)config;
                    DecodeConfigDMR copyDMR = new DecodeConfigDMR();
                    copyDMR.setColorCodeFilter(copyOf(originalDMR.getColorCodeFilter()));
                    transferJMBESettings(originalDMR, copyDMR);
                    return copyDMR;
                case LTR_NET:
                    DecodeConfigLTRNet originalLTRNet = (DecodeConfigLTRNet)config;
                    DecodeConfigLTRNet copyLTRNet = new DecodeConfigLTRNet();
                    copyLTRNet.setMessageDirection(originalLTRNet.getMessageDirection());
                    copyLTRNet.setBandwidth(originalLTRNet.getBandwidth());
                    return copyLTRNet;
                case LTR:
                    DecodeConfigLTRStandard originalLTRStandard = (DecodeConfigLTRStandard)config;
                    DecodeConfigLTRStandard copyLTRStandard = new DecodeConfigLTRStandard();
                    copyLTRStandard.setMessageDirection(originalLTRStandard.getMessageDirection());
                    copyLTRStandard.setBandwidth(originalLTRStandard.getBandwidth());
                    return copyLTRStandard;
                case MPT1327:
                    DecodeConfigMPT1327 originalMPT = (DecodeConfigMPT1327)config;
                    DecodeConfigMPT1327 copyMPT = new DecodeConfigMPT1327();
                    copyMPT.setCallTimeoutSeconds(originalMPT.getCallTimeoutSeconds());
                    copyMPT.setChannelMapName(originalMPT.getChannelMapName());
                    copyMPT.setSync(originalMPT.getSync());
                    copyMPT.setTrafficChannelPoolSize(originalMPT.getTrafficChannelPoolSize());
                    copyMPT.setBandwidth(originalMPT.getBandwidth());
                    return copyMPT;
                case NBFM:
                    DecodeConfigNBFM origNBFM = (DecodeConfigNBFM)config;
                    DecodeConfigNBFM copyNBFM = new DecodeConfigNBFM();
                    copyNBFM.setAudioFilter(origNBFM.isAudioFilter());
                    copyNBFM.setBandwidth(origNBFM.getBandwidth());
                    copyNBFM.setSquelchHysteresisCloseThreshold(origNBFM.getSquelchHysteresisCloseThreshold());
                    copyNBFM.setSquelchHysteresisOpenThreshold(origNBFM.getSquelchHysteresisOpenThreshold());
                    copyNBFM.setSquelchNoiseOpenThreshold(origNBFM.getSquelchNoiseOpenThreshold());
                    copyNBFM.setSquelchNoiseCloseThreshold(origNBFM.getSquelchNoiseCloseThreshold());
                    copyNBFM.setTalkgroup(origNBFM.getTalkgroup());
                    copyNBFM.setAudioALC(origNBFM.isAudioALC());
                    copyNBFM.setAudioNoiseReduction(origNBFM.isAudioNoiseReduction());
                    copyNBFM.setDeemphasis(origNBFM.getDeemphasis());
                    copyNBFM.setCtcssFineResolution(origNBFM.isCtcssFineResolution());
                    copyNBFM.setToneAlertEnabled(origNBFM.isToneAlertEnabled());
                    copyNBFM.setToneAlertToneA(origNBFM.getToneAlertToneA());
                    copyNBFM.setToneAlertToneB(origNBFM.getToneAlertToneB());
                    copyNBFM.setToneAlertTolerance(origNBFM.getToneAlertTolerance());
                    copyNBFM.setToneAlertHoldSeconds(origNBFM.getToneAlertHoldSeconds());
                    copyNBFM.setToneAlertMinimumAMilliseconds(origNBFM.getToneAlertMinimumAMilliseconds());
                    copyNBFM.setToneAlertMinimumBMilliseconds(origNBFM.getToneAlertMinimumBMilliseconds());
                    copyNBFM.setToneAlertPreRollSeconds(origNBFM.getToneAlertPreRollSeconds());
                    copyNBFM.setToneAlertRecordTransmissions(origNBFM.isToneAlertRecordTransmissions());
                    List<io.github.dsheirer.module.decode.tonealert.StationAlertToneSet> copyToneSets = new ArrayList<>();

                    if(origNBFM.getToneAlertToneSets() != null)
                    {
                        for(io.github.dsheirer.module.decode.tonealert.StationAlertToneSet toneSet :
                            origNBFM.getToneAlertToneSets())
                        {
                            if(toneSet != null)
                            {
                                copyToneSets.add(toneSet.copy());
                            }
                        }
                    }

                    copyNBFM.setToneAlertToneSets(copyToneSets);

                    List<SquelchDecoderConfig> copySquelchDecoders = new ArrayList<>();

                    if(origNBFM.getSquelchDecoders() != null)
                    {
                        for(SquelchDecoderConfig squelchDecoder : origNBFM.getSquelchDecoders())
                        {
                            copySquelchDecoders.add(new SquelchDecoderConfig(squelchDecoder.getSquelchType(),
                                squelchDecoder.getValue()));
                        }
                    }

                    copyNBFM.setSquelchDecoders(copySquelchDecoders);
                    return copyNBFM;
                case NXDN:
                    DecodeConfigNXDN origNXDN = (DecodeConfigNXDN)config;
                    DecodeConfigNXDN copyNXDN = new DecodeConfigNXDN();
                    copyNXDN.setChannelMap(origNXDN.getChannelMap());
                    copyNXDN.setTransmissionMode(origNXDN.getTransmissionMode());
                    copyNXDN.setTrafficChannelPoolSize(origNXDN.getTrafficChannelPoolSize());
                    copyNXDN.setRanFilter(copyOf(origNXDN.getRanFilter()));
                    transferJMBESettings(origNXDN, copyNXDN);
                    return copyNXDN;
                case TETRA:
                    DecodeConfigTetra copyTetra = new DecodeConfigTetra();
                    copyTetra.setMode(((DecodeConfigTetra)config).getMode());
                    copyTetra.setSpeechCodec(((DecodeConfigTetra)config).getSpeechCodec());
                    copyTetra.setTrafficChannelPoolSize(((DecodeConfigTetra)config).getTrafficChannelPoolSize());
                    copyTetra.setIgnoreDataCalls(((DecodeConfigTetra)config).isIgnoreDataCalls());
                    copyTetra.setIgnoreEncryptedCalls(((DecodeConfigTetra)config).isIgnoreEncryptedCalls());
                    return copyTetra;
                case TETRAPOL:
                    DecodeConfigTetrapol copyTetrapol = new DecodeConfigTetrapol();
                    copyTetrapol.setBand(((DecodeConfigTetrapol)config).getBand());
                    copyTetrapol.setScramblingCode(((DecodeConfigTetrapol)config).getScramblingCode());
                    copyTetrapol.setTrafficChannelPoolSize(((DecodeConfigTetrapol)config).getTrafficChannelPoolSize());
                    copyTetrapol.setIgnoreDataCalls(((DecodeConfigTetrapol)config).isIgnoreDataCalls());
                    copyTetrapol.setChannelMap(new ArrayList<>(((DecodeConfigTetrapol)config).getChannelMap()));
                    copyTetrapol.setPolarity(((DecodeConfigTetrapol)config).getPolarity());
                    copyTetrapol.setChannelSpacing(((DecodeConfigTetrapol)config).getChannelSpacing());
                    copyTetrapol.setReferenceChannelId(((DecodeConfigTetrapol)config).getReferenceChannelId());
                    copyTetrapol.setReferenceFrequency(((DecodeConfigTetrapol)config).getReferenceFrequency());
                    return copyTetrapol;
                case M17:
                    return new DecodeConfigM17();
                case YSF:
                    DecodeConfigYSF copyYSF = new DecodeConfigYSF();
                    transferJMBESettings((DecodeConfigYSF)config, copyYSF);
                    return copyYSF;
                case DPMR:
                    DecodeConfigDPMR copyDPMR = new DecodeConfigDPMR();
                    transferJMBESettings((DecodeConfigDPMR)config, copyDPMR);
                    return copyDPMR;
                case DSTAR:
                    DecodeConfigDSTAR copyDSTAR = new DecodeConfigDSTAR();
                    transferJMBESettings((DecodeConfigDSTAR)config, copyDSTAR);
                    return copyDSTAR;
                case OPENSKY:
                    DecodeConfigOpenSky copyOpenSky = new DecodeConfigOpenSky();
                    transferJMBESettings((DecodeConfigOpenSky)config, copyOpenSky);
                    return copyOpenSky;
                case P25_HVD:
                    return new DecodeConfigP25HVD();
                case P25_PHASE1:
                    DecodeConfigP25Phase1 originalP25P1 = (DecodeConfigP25Phase1)config;
                    DecodeConfigP25Phase1 copyP25P1 = new DecodeConfigP25Phase1();
                    copyP25P1.setIgnoreDataCalls(originalP25P1.getIgnoreDataCalls());
                    copyP25P1.setIgnoreEncryptedCalls(originalP25P1.getIgnoreEncryptedCalls());
                    copyP25P1.setModulation(originalP25P1.getModulation());
                    copyP25P1.setTrafficChannelPoolSize(originalP25P1.getTrafficChannelPoolSize());
                    copyP25P1.setNacFilter(copyOf(originalP25P1.getNacFilter()));
                    transferJMBESettings(originalP25P1, copyP25P1);
                    originalP25P1.copyStationAlertTo(copyP25P1);
                    return copyP25P1;
                case P25_PHASE2:
                    DecodeConfigP25Phase2 originalP25P2 = (DecodeConfigP25Phase2)config;
                    DecodeConfigP25Phase2 copyP25P2 = new DecodeConfigP25Phase2();
                    copyP25P2.setIgnoreDataCalls(originalP25P2.getIgnoreDataCalls());
                    copyP25P2.setIgnoreEncryptedCalls(originalP25P2.getIgnoreEncryptedCalls());
                    copyP25P2.setTrafficChannelPoolSize(originalP25P2.getTrafficChannelPoolSize());
                    transferJMBESettings(originalP25P2, copyP25P2);
                    originalP25P2.copyStationAlertTo(copyP25P2);

                    if(originalP25P2.getScrambleParameters() != null)
                    {
                        copyP25P2.setScrambleParameters(originalP25P2.getScrambleParameters().copy());
                    }
                    return copyP25P2;
                case MOTOROLA_TYPE_II:
                    DecodeConfigMotorolaTypeII originalMoto = (DecodeConfigMotorolaTypeII)config;
                    DecodeConfigMotorolaTypeII copyMoto = new DecodeConfigMotorolaTypeII();
                    copyMoto.setBandplanType(originalMoto.getBandplanType());
                    copyMoto.setTrafficChannelPoolSize(originalMoto.getTrafficChannelPoolSize());
                    copyMoto.setAnalogDeemphasis(originalMoto.getAnalogDeemphasis());
                    copyMoto.setNoiseReduction(originalMoto.getNoiseReduction());
                    copyMoto.setObtBaseFrequency(originalMoto.getObtBaseFrequency());
                    copyMoto.setObtSpacing(originalMoto.getObtSpacing());
                    copyMoto.setObtOffset(originalMoto.getObtOffset());
                    copyMoto.setSite(originalMoto.getSite());
                    return copyMoto;
                case PASSPORT:
                    DecodeConfigPassport copyPassport = new DecodeConfigPassport();
                    copyPassport.setBandwidth(((DecodeConfigPassport)config).getBandwidth());
                    return copyPassport;
                case EDACS:
                    DecodeConfigEDACS originalEDACS = (DecodeConfigEDACS)config;
                    DecodeConfigEDACS copyEDACS = new DecodeConfigEDACS();
                    copyEDACS.setLcnFrequencies(originalEDACS.getLcnFrequencies());
                    copyEDACS.setVoiceMode(originalEDACS.getVoiceMode());
                    copyEDACS.setTrafficChannelPoolSize(originalEDACS.getTrafficChannelPoolSize());
                    copyEDACS.setProVoiceVoiceMarker(originalEDACS.getProVoiceVoiceMarker());
                    copyEDACS.setEsk(originalEDACS.isEsk());
                    copyEDACS.setAddressing(originalEDACS.getAddressing());
                    copyEDACS.setSignalRate(originalEDACS.getSignalRate());
                    return copyEDACS;
                default:
                    throw new IllegalArgumentException("Unrecognized decoder configuration type:" + config.getDecoderType());
            }
        }

        return null;
    }

    /**
     * Transfers the JMBE audio codec settings from one JMBE decode configuration to another.  This works both ways
     * since both phase 1 and phase 2 decode configurations extend from a common JMBE decode configuration.
     * @param from decode configuration
     * @param to decode configuration
     */
    public static void transferJMBESettings(DecodeConfigJMBE from, DecodeConfigJMBE to)
    {
        to.setAGC(from.isAGC());
        to.setComfortNoiseGain(from.getComfortNoiseGain());
        to.setToneGain(from.getToneGain());
        to.setLegacyToneLevels(from.isLegacyToneLevels());
    }

    /**
     * Attaches station alert detection to a P25 audio module when the channel has a configured page.
     */
    private static void configureP25StationAlert(P25P1AudioModule audioModule, Channel channel, DecodeConfigP25 config,
                                                 Protocol protocol, int timeslot)
    {
        audioModule.setStationAlert(createP25StationAlert(audioModule, channel, config, protocol, timeslot));
    }

    private static void configureP25StationAlert(P25P2AudioModule audioModule, Channel channel, DecodeConfigP25 config,
                                                 Protocol protocol, int timeslot)
    {
        audioModule.setStationAlert(createP25StationAlert(audioModule, channel, config, protocol, timeslot));
    }

    private static P25StationAlertAudio createP25StationAlert(IMessageProvider audioModule, Channel channel,
                                                              DecodeConfigP25 config, Protocol protocol, int timeslot)
    {
        String channelName = channel.getParentChannel() != null ? channel.getParentChannel().getName() :
            channel.getName();
        return P25StationAlertAudio.create(config, channelName, protocol, timeslot,
            P25StationAlertHold.forChannel(channel), message -> {
                //The processing chain sets the message listener when the channel starts
                if(audioModule instanceof P25P1AudioModule p1)
                {
                    p1.receiveStationAlert(message);
                }
                else if(audioModule instanceof P25P2AudioModule p2)
                {
                    p2.receiveStationAlert(message);
                }
            });
    }
}
