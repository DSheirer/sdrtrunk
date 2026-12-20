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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.MessageDirection;
import io.github.dsheirer.module.decode.am.DecodeConfigAM;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.cw.CWDecoder;
import io.github.dsheirer.module.decode.dmr.DMRDecoder;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.dmr.message.data.DataMessage;
import io.github.dsheirer.module.decode.dpmr.DPMRDecoder;
import io.github.dsheirer.module.decode.dpmr.DecodeConfigDPMR;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.EDACSDecoder;
import io.github.dsheirer.module.decode.edacs.message.ea.SiteId;
import io.github.dsheirer.module.decode.edacs.message.ea.UnknownMessage;
import io.github.dsheirer.module.decode.fleetsync2.Fleetsync2Decoder;
import io.github.dsheirer.module.decode.lj1200.LJ1200Decoder;
import io.github.dsheirer.module.decode.ltrnet.DecodeConfigLTRNet;
import io.github.dsheirer.module.decode.ltrnet.LTRNetDecoder;
import io.github.dsheirer.module.decode.ltrstandard.DecodeConfigLTRStandard;
import io.github.dsheirer.module.decode.ltrstandard.LTRStandardDecoder;
import io.github.dsheirer.module.decode.mdc1200.MDCDecoder;
import io.github.dsheirer.module.decode.moto.DecodeConfigMotorolaTypeII;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIDecoder;
import io.github.dsheirer.module.decode.mpt1327.DecodeConfigMPT1327;
import io.github.dsheirer.module.decode.mpt1327.MPT1327Decoder;
import io.github.dsheirer.module.decode.mpt1327.Sync;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.nxdn.NXDNDecoder;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderC4FM;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderLSM;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderHDQPSK;
import io.github.dsheirer.module.decode.pager.PagerDecoder;
import io.github.dsheirer.module.decode.passport.DecodeConfigPassport;
import io.github.dsheirer.module.decode.passport.PassportDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSMessage;
import io.github.dsheirer.module.decode.tait.Tait1200Decoder;
import io.github.dsheirer.module.decode.tetra.DecodeConfigTetra;
import io.github.dsheirer.module.decode.tetra.TetraDecoder;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.module.decode.ysf.DecodeConfigYSF;
import io.github.dsheirer.module.decode.ysf.YSFDecoder;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates the candidates that the signal analyzer tests the signal against: every primary protocol decoder, and the
 * squelch and signaling decoders that ride on an FM channel's audio.
 *
 * Confidence counts are the number of valid messages for a 95% score.  They're set from each protocol's message rate
 * and the strength of its error checks, and calibrated by running every candidate against recordings of the other
 * protocols and of noise, so that a candidate's false decodes don't build a meaningful score.
 */
public final class CandidateFactory
{
    private CandidateFactory()
    {
    }

    /**
     * Creates a new set of candidates for an analysis
     */
    public static List<ProtocolCandidate> create()
    {
        List<ProtocolCandidate> candidates = new ArrayList<>();

        //Primary protocols that demodulate the complex samples
        candidates.add(new BasebandCandidate("P25 Phase 1 C4FM", 20, P25P1DecoderC4FM::new,
            CandidateFactory::extractP25Phase1)
            .setVariant("P25 Phase 1", HeuristicResult.Heuristic.FSK));
        candidates.add(new BasebandCandidate("P25 Phase 1 LSM", 20, P25P1DecoderLSM::new,
            CandidateFactory::extractP25Phase1)
            .setVariant("P25 Phase 1", HeuristicResult.Heuristic.PSK));
        candidates.add(new BasebandCandidate("P25 Phase 2", 20,
            () -> new P25P2DecoderHDQPSK(new DecodeConfigP25Phase2()), null));
        candidates.add(new BasebandCandidate("DMR", 20, () -> new DMRDecoder(new DecodeConfigDMR(), false),
            CandidateFactory::extractDMR));
        candidates.add(new BasebandCandidate("NXDN48", 20,
            () -> new NXDNDecoder(new DecodeConfigNXDN(TransmissionMode.M4800)), null));
        candidates.add(new BasebandCandidate("NXDN96", 20,
            () -> new NXDNDecoder(new DecodeConfigNXDN(TransmissionMode.M9600)), null));
        candidates.add(new BasebandCandidate("NXDN Type-D", 20,
            () -> new NXDNDecoder(new DecodeConfigNXDN(TransmissionMode.TYPE_D)), null));
        candidates.add(new BasebandCandidate("dPMR", 20, () -> new DPMRDecoder(new DecodeConfigDPMR()), null));
        candidates.add(new BasebandCandidate("YSF", 20, () -> new YSFDecoder(new DecodeConfigYSF()), null));
        candidates.add(new BasebandCandidate("TETRA", 20, () -> new TetraDecoder(tetraConfig(TetraMode.TMO)), null));
        candidates.add(new BasebandCandidate("TETRA DMO", 20, () -> new TetraDecoder(tetraConfig(TetraMode.DMO)),
            null));
        candidates.add(edacs("EDACS", false));
        candidates.add(edacs("EDACS ESK", true));
        candidates.add(new BasebandCandidate("Motorola Type II", 30,
            () -> new MotorolaTypeIIDecoder(new DecodeConfigMotorolaTypeII()), null));

        //Primary protocols that decode the FM demodulated audio
        candidates.add(new AudioCandidate("MPT-1327", CandidateGroup.PROTOCOL, 10,
            () -> new MPT1327Decoder(Sync.NORMAL, true), null, null));
        candidates.add(new AudioCandidate("LTR", CandidateGroup.PROTOCOL, 20,
            () -> new LTRStandardDecoder(MessageDirection.OSW), null, null));
        candidates.add(new AudioCandidate("LTR-Net", CandidateGroup.PROTOCOL, 20,
            () -> new LTRNetDecoder(new DecodeConfigLTRNet()), null, null));
        candidates.add(new AudioCandidate("Passport", CandidateGroup.PROTOCOL, 20,
            () -> new PassportDecoder(new DecodeConfigPassport()), null, null));

        for(DataCandidate.Mode mode: DataCandidate.Mode.values())
        {
            candidates.add(new DataCandidate(mode));
        }

        //Waveform identification when a protocol decoder cannot identify the payload
        for(AFSKMode mode: AFSKMode.values())
        {
            candidates.add(new AFSKCandidate(mode));
        }

        //Squelch and in-band signaling on the FM demodulated audio
        candidates.add(new CTCSSCandidate(30));
        candidates.add(new AudioCandidate("DCS", CandidateGroup.SIGNALING, 10, DCSDecoder::new,
            message -> message instanceof DCSMessage dcs && !dcs.getMutedStatus() && dcs.getDCSCode() != null,
            (message, details) -> {
                if(message instanceof DCSMessage dcs && dcs.getDCSCode() != null)
                {
                    details.add("Code", dcs.getDCSCode().toString());
                }
            }));
        candidates.add(new DTMFCandidate(4));
        candidates.add(new ToneSignalingCandidate(ToneSignalingCandidate.Kind.TWO_TONE, 2));
        candidates.add(new ToneSignalingCandidate(ToneSignalingCandidate.Kind.SELCALL, 2));
        candidates.add(new AudioCandidate("MDC-1200", CandidateGroup.SIGNALING, 5, MDCDecoder::new, null, null));
        candidates.add(new AudioCandidate("Fleetsync II", CandidateGroup.SIGNALING, 5, Fleetsync2Decoder::new, null,
            null));
        candidates.add(new AudioCandidate("Tait 1200", CandidateGroup.SIGNALING, 5, Tait1200Decoder::new, null,
            null));
        candidates.add(new AudioCandidate("LJ1200", CandidateGroup.SIGNALING, 5, LJ1200Decoder::new, null, null));
        candidates.add(new AudioCandidate("Pager (POCSAG/FLEX)", CandidateGroup.SIGNALING, 5, PagerDecoder::new,
            null, null));
        candidates.add(new AudioCandidate("Morse Code ID (CW)", CandidateGroup.SIGNALING, 5, CWDecoder::new, null,
            null));

        return candidates;
    }

    /**
     * Channel decode configuration for a protocol candidate, for a playlist channel that decodes the identified
     * protocol with the candidate's settings
     * @param candidateName of a protocol candidate
     * @return decode configuration, or null when the candidate isn't a protocol that a channel can decode
     */
    public static DecodeConfiguration createDecodeConfiguration(String candidateName)
    {
        if(candidateName == null)
        {
            return null;
        }

        //Playback monitors the appropriate modulation. The framers only identify data during analysis.
        if(DataCandidate.Mode.ACARS.label.equals(candidateName))
        {
            return new DecodeConfigAM();
        }

        if(DataCandidate.Mode.AIS.label.equals(candidateName))
        {
            DecodeConfigNBFM fm = new DecodeConfigNBFM();
            fm.setBandwidth(Bandwidth.BW_25_0);
            return fm;
        }

        if(AFSKMode.isModem(candidateName) || DataCandidate.Mode.matches(candidateName))
        {
            return new DecodeConfigNBFM();
        }

        return switch(candidateName)
        {
            case "P25 Phase 1 C4FM" -> p25Phase1(Modulation.C4FM);
            case "P25 Phase 1 LSM" -> p25Phase1(Modulation.CQPSK);
            case "P25 Phase 2" -> new DecodeConfigP25Phase2();
            case "DMR" -> new DecodeConfigDMR();
            case "NXDN48" -> new DecodeConfigNXDN(TransmissionMode.M4800);
            case "NXDN96" -> new DecodeConfigNXDN(TransmissionMode.M9600);
            case "NXDN Type-D" -> new DecodeConfigNXDN(TransmissionMode.TYPE_D);
            case "dPMR" -> new DecodeConfigDPMR();
            case "YSF" -> new DecodeConfigYSF();
            case "TETRA" -> tetraConfig(TetraMode.TMO);
            case "TETRA DMO" -> tetraConfig(TetraMode.DMO);
            case "EDACS" -> edacsConfig(false);
            case "EDACS ESK" -> edacsConfig(true);
            case "Motorola Type II" -> new DecodeConfigMotorolaTypeII();
            case "MPT-1327" -> mpt1327Config();
            case "LTR" -> ltrConfig();
            case "LTR-Net" -> new DecodeConfigLTRNet();
            case "Passport" -> new DecodeConfigPassport();
            default -> null;
        };
    }

    private static DecodeConfigP25Phase1 p25Phase1(Modulation modulation)
    {
        DecodeConfigP25Phase1 config = new DecodeConfigP25Phase1();
        config.setModulation(modulation);
        return config;
    }

    private static DecodeConfigEDACS edacsConfig(boolean esk)
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setEsk(esk);
        return config;
    }

    private static DecodeConfigMPT1327 mpt1327Config()
    {
        DecodeConfigMPT1327 config = new DecodeConfigMPT1327();
        config.setSync(Sync.NORMAL);
        return config;
    }

    private static DecodeConfigLTRStandard ltrConfig()
    {
        DecodeConfigLTRStandard config = new DecodeConfigLTRStandard();
        config.setMessageDirection(MessageDirection.OSW);
        return config;
    }

    /**
     * TETRA decoder configuration for the mode
     */
    private static DecodeConfigTetra tetraConfig(TetraMode mode)
    {
        DecodeConfigTetra config = new DecodeConfigTetra();
        config.setMode(mode);
        return config;
    }

    /**
     * DMR color code, which the data message slot type carries
     */
    private static void extractDMR(IMessage message, ProtocolDetails details)
    {
        if(message instanceof DataMessage dataMessage && dataMessage.getSlotType() != null)
        {
            details.add("Color Code", String.valueOf(dataMessage.getSlotType().getColorCode()));
        }
    }

    /**
     * P25 Phase 1 network access code, which the message carries apart from its identifiers
     */
    private static void extractP25Phase1(IMessage message, ProtocolDetails details)
    {
        if(message instanceof P25P1Message p25 && p25.getNAC() != null)
        {
            details.add("NAC", p25.getNAC().toString());
        }
    }

    /**
     * Adds the EDACS area and site
     */
    private static void extractEDACS(IMessage message, ProtocolDetails details)
    {
        if(message instanceof SiteId siteId && siteId.isValid())
        {
            details.add("Area", String.valueOf(siteId.getArea()));
            details.add("Site", String.valueOf(siteId.getSite()));
        }
    }

    /**
     * EDACS candidate.  Both ESK settings pass the parity checks of the other setting's messages, but the wrong setting
     * reads nearly every message as an unknown type, so unknown messages aren't evidence.
     */
    private static ProtocolCandidate edacs(String name, boolean esk)
    {
        return new BasebandCandidate(name, 30, () -> new EDACSDecoder(esk), CandidateFactory::extractEDACS)
        {
            @Override
            protected boolean isValid(IMessage message)
            {
                return message.isValid() && !(message instanceof UnknownMessage);
            }
        };
    }
}
