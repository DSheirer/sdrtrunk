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
import io.github.dsheirer.module.decode.dgps.DecodeConfigDGPS;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.dmr.message.data.DataMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.Opcode;
import io.github.dsheirer.module.decode.dmr.message.data.lc.LCMessage;
import io.github.dsheirer.module.decode.dmr.message.voice.VoiceMessage;
import io.github.dsheirer.module.decode.dpmr.DPMRDecoder;
import io.github.dsheirer.module.decode.dpmr.DecodeConfigDPMR;
import io.github.dsheirer.module.decode.dstar.DecodeConfigDSTAR;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.module.decode.fleetsync2.Fleetsync2Decoder;
import io.github.dsheirer.module.decode.lj1200.LJ1200Decoder;
import io.github.dsheirer.module.decode.ltrnet.DecodeConfigLTRNet;
import io.github.dsheirer.module.decode.ltrnet.LTRNetDecoder;
import io.github.dsheirer.module.decode.ltrnet.message.LtrNetMessage;
import io.github.dsheirer.module.decode.ltrnet.message.osw.OswCallEnd;
import io.github.dsheirer.module.decode.ltrnet.message.osw.OswCallStart;
import io.github.dsheirer.module.decode.ltrnet.message.osw.SystemIdle;
import io.github.dsheirer.module.decode.ltrstandard.DecodeConfigLTRStandard;
import io.github.dsheirer.module.decode.ltrstandard.LTRStandardDecoder;
import io.github.dsheirer.module.decode.ltrstandard.message.LTRMessage;
import io.github.dsheirer.module.decode.m17.DecodeConfigM17;
import io.github.dsheirer.module.decode.m17.M17Decoder;
import io.github.dsheirer.module.decode.m17.message.LinkSetup;
import io.github.dsheirer.module.decode.mdc1200.MDCDecoder;
import io.github.dsheirer.module.decode.moto.DecodeConfigMotorolaTypeII;
import io.github.dsheirer.module.decode.moto.MotorolaTypeIIDecoder;
import io.github.dsheirer.module.decode.moto.message.AlternateControlChannel;
import io.github.dsheirer.module.decode.moto.message.ControlChannel;
import io.github.dsheirer.module.decode.moto.message.MotorolaTypeIIMessage;
import io.github.dsheirer.module.decode.moto.message.SystemId;
import io.github.dsheirer.module.decode.moto.message.SystemInformation;
import io.github.dsheirer.module.decode.mpt1327.DecodeConfigMPT1327;
import io.github.dsheirer.module.decode.mpt1327.MPT1327Decoder;
import io.github.dsheirer.module.decode.mpt1327.MPT1327Message;
import io.github.dsheirer.module.decode.mpt1327.Sync;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.tetrapol.DecodeConfigTetrapol;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.nxdn.NXDNDecoder;
import io.github.dsheirer.module.decode.nxdn.NXDNMessage;
import io.github.dsheirer.module.decode.nxdn.layer2.RFChannel;
import io.github.dsheirer.module.decode.nxdn.layer3.proprietary.ProprietaryForm;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
import io.github.dsheirer.module.decode.nxdn.layer3.type.Vendor;
import io.github.dsheirer.module.decode.p25.hvd.DecodeConfigP25HVD;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderC4FM;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderLSM;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.hdu.HDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCRFSSStatusBroadcast;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.AMBTCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.umbtc.UMBTCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDULCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessage;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderHDQPSK;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacStructureVendor;
import io.github.dsheirer.module.decode.p25.phase2.sync.P25P2SoftSyncDetector;
import io.github.dsheirer.module.decode.passport.DecodeConfigPassport;
import io.github.dsheirer.module.decode.passport.PassportDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSDecoder;
import io.github.dsheirer.module.decode.squelch.dcs.DCSMessage;
import io.github.dsheirer.module.decode.tait.Tait1200Decoder;
import io.github.dsheirer.module.decode.tetra.DecodeConfigTetra;
import io.github.dsheirer.module.decode.tetra.TetraDecoder;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSysinfo;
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
    /**
     * Name of the paging signaling candidate
     */
    public static final String PAGER = "Pager (POCSAG/FLEX)";
    /**
     * Channel type of a Motorola Capacity Plus enhanced data revert channel
     */
    public static final String ENHANCED_DATA_REVERT = "Enhanced Data Revert";
    /**
     * TETRA detail labels: mobile country and network codes, colour code and main carrier (control channel) frequency
     */
    public static final String TETRA_MCC = "MCC";
    public static final String TETRA_MNC = "MNC";
    public static final String TETRA_COLOUR_CODE = "Colour Code";
    public static final String TETRA_MAIN_CARRIER = "Main Carrier";

    static final String DMR = "DMR";
    static final String DMR_COLOR_CODE = "DCC";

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
        candidates.add(new P25PSKCandidate("P25 Phase 1 LSM", 4800, 48, 0x5575F5FF77FFL, P25P1DecoderLSM::new,
            CandidateFactory::extractP25Phase1)
            .setVariant("P25 Phase 1", HeuristicResult.Heuristic.PSK));
        candidates.add(new P25PSKCandidate("P25 Phase 2", 6000, 40, P25P2SoftSyncDetector.SYNC_PATTERN,
            () -> new P25P2DecoderHDQPSK(new DecodeConfigP25Phase2()), CandidateFactory::extractP25Phase2));
        candidates.add(new BasebandCandidate(DMR, 20, () -> new DMRDecoder(new DecodeConfigDMR(), false),
            CandidateFactory::extractDMR));
        candidates.add(new BasebandCandidate("NXDN48", 20,
            () -> new NXDNDecoder(new DecodeConfigNXDN(TransmissionMode.M4800)),
            CandidateFactory::extractNXDN));
        candidates.add(new BasebandCandidate("NXDN96", 20,
            () -> new NXDNDecoder(new DecodeConfigNXDN(TransmissionMode.M9600)),
            CandidateFactory::extractNXDN));
        candidates.add(new BasebandCandidate("NXDN Type-D", 20,
            () -> new NXDNDecoder(new DecodeConfigNXDN(TransmissionMode.TYPE_D)),
            CandidateFactory::extractNXDN));
        candidates.add(new BasebandCandidate("dPMR", 20, () -> new DPMRDecoder(new DecodeConfigDPMR()),
            OpcodeInventory::dpmr));
        candidates.add(new BasebandCandidate("YSF", 20, () -> new YSFDecoder(new DecodeConfigYSF()),
            OpcodeInventory::ysf));
        candidates.add(new BasebandCandidate("M17", 20, () -> new M17Decoder(new DecodeConfigM17()),
            CandidateFactory::extractM17));
        candidates.add(new BasebandCandidate("TETRA", 20, () -> new TetraDecoder(tetraConfig(TetraMode.TMO)),
            CandidateFactory::extractTetra));
        candidates.add(new BasebandCandidate("TETRA DMO", 20, () -> new TetraDecoder(tetraConfig(TetraMode.DMO)),
            CandidateFactory::extractTetra));
        candidates.add(new EDACSCandidate(SignalRate.WIDEBAND));
        candidates.add(new EDACSCandidate(SignalRate.NARROWBAND));
        candidates.add(new BasebandCandidate("Motorola Type II", 30,
            () -> new MotorolaTypeIIDecoder(new DecodeConfigMotorolaTypeII()), CandidateFactory::extractMotorolaTypeII));
        //Identified by its frame synchronization, with the TETRAPOL decoder reporting the channel and network details
        candidates.add(new TetrapolCandidate());
        candidates.add(new Fsk4BurstCandidate());
        candidates.add(new HvdSmrCandidate());
        candidates.add(new IdenCandidate());
        candidates.add(new OpenSkyCandidate());
        candidates.add(new DgpsCandidate());

        //Primary protocols that decode the FM demodulated audio
        candidates.add(new AudioCandidate("MPT-1327", CandidateGroup.PROTOCOL, 10,
            () -> new MPT1327Decoder(Sync.NORMAL, true), null, CandidateFactory::extractMPT1327));
        candidates.add(new AudioCandidate("LTR", CandidateGroup.PROTOCOL, 20,
            () -> new LTRStandardDecoder(MessageDirection.OSW), null, CandidateFactory::extractLTR));
        candidates.add(new AudioCandidate("LTR-Net", CandidateGroup.PROTOCOL, 20,
            () -> new LTRNetDecoder(new DecodeConfigLTRNet()), null, CandidateFactory::extractLTRNet));
        candidates.add(new AudioCandidate("Passport", CandidateGroup.PROTOCOL, 20,
            () -> new PassportDecoder(new DecodeConfigPassport()), null, null));

        candidates.add(new PagingCandidate());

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

        //iDEN and OpenSky use a 25 kHz monitor for the raw signal.
        if(IdenCandidate.NAME.equals(candidateName) || OpenSkyCandidate.NAME.equals(candidateName) ||
            DataCandidate.Mode.AIS.label.equals(candidateName) ||
            Fsk4BurstCandidate.NAME.equals(candidateName) || PagingCandidate.matches(candidateName))
        {
            DecodeConfigNBFM fm = new DecodeConfigNBFM();
            fm.setBandwidth(Bandwidth.BW_25_0);
            return fm;
        }

        if(HvdSmrCandidate.NAME.equals(candidateName))
        {
            return new DecodeConfigP25HVD();
        }

        if(DgpsCandidate.NAME.equals(candidateName))
        {
            return new DecodeConfigDGPS();
        }

        if(DataCandidate.Mode.DSTAR.label.equals(candidateName))
        {
            return new DecodeConfigDSTAR();
        }

        if(AFSKMode.isModem(candidateName) || DataCandidate.Mode.matches(candidateName))
        {
            return new DecodeConfigNBFM();
        }

        if(TetrapolCandidate.NAME.equals(candidateName))
        {
            return new DecodeConfigTetrapol();
        }

        EDACSFlavor edacs = EDACSFlavor.parse(candidateName);

        if(edacs != null)
        {
            return edacs.createDecodeConfiguration();
        }

        return switch(candidateName)
        {
            case "P25 Phase 1 C4FM" -> p25Phase1(Modulation.C4FM);
            case "P25 Phase 1 LSM" -> p25Phase1(Modulation.CQPSK);
            //A mixed traffic channel defaults to Phase 2 playback.
            case MixedP25.PHASE_TWO, MixedP25.NAME -> new DecodeConfigP25Phase2();
            case "DMR" -> new DecodeConfigDMR();
            case "NXDN48" -> new DecodeConfigNXDN(TransmissionMode.M4800);
            case "NXDN96" -> new DecodeConfigNXDN(TransmissionMode.M9600);
            case "NXDN Type-D" -> new DecodeConfigNXDN(TransmissionMode.TYPE_D);
            case "dPMR" -> new DecodeConfigDPMR();
            case "YSF" -> new DecodeConfigYSF();
            case "M17" -> new DecodeConfigM17();
            case "TETRA" -> tetraConfig(TetraMode.TMO);
            case "TETRA DMO" -> tetraConfig(TetraMode.DMO);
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
        OpcodeInventory.dmr(message, details);

        if(message instanceof DataMessage dataMessage && dataMessage.getSlotType() != null)
        {
            //Digital color code
            details.add(DMR_COLOR_CODE, "DCC:" + dataMessage.getSlotType().getColorCode());
        }

        io.github.dsheirer.module.decode.dmr.message.type.Vendor vendor = null;

        if(message instanceof CSBKMessage csbk)
        {
            vendor = csbk.getVendor();

            if(csbk.getOpcode() == Opcode.MOTOROLA_CAPPLUS_DATA_WINDOW_ANNOUNCEMENT ||
               csbk.getOpcode() == Opcode.MOTOROLA_CAPPLUS_DATA_WINDOW_GRANT)
            {
                //Capacity Plus data revert channel: its voice and other frames don't make it a voice channel
                details.addDecisive(ProtocolDetails.CHANNEL_TYPE, ENHANCED_DATA_REVERT);
            }
            else if(csbk.getOpcode() != null && csbk.getOpcode().name().endsWith("ALOHA"))
            {
                details.add(ProtocolDetails.CHANNEL_TYPE, "Control");
            }
        }
        else if(message instanceof LCMessage lc)
        {
            vendor = lc.getVendor();
        }
        else if(message instanceof VoiceMessage)
        {
            details.add(ProtocolDetails.CHANNEL_TYPE, "Voice");
        }

        if(vendor != null && vendor != io.github.dsheirer.module.decode.dmr.message.type.Vendor.STANDARD &&
           vendor != io.github.dsheirer.module.decode.dmr.message.type.Vendor.UNKNOWN)
        {
            details.add(ProtocolDetails.VENDOR, vendor.toString());
        }
    }

    /**
     * Adds a P25 vendor (manufacturer ID) when it isn't one of the standard values
     */
    private static void addP25Vendor(io.github.dsheirer.module.decode.p25.reference.Vendor vendor,
                                     ProtocolDetails details)
    {
        if(vendor != null && vendor != io.github.dsheirer.module.decode.p25.reference.Vendor.STANDARD &&
           vendor != io.github.dsheirer.module.decode.p25.reference.Vendor.STANDARD_V1 &&
           vendor != io.github.dsheirer.module.decode.p25.reference.Vendor.VUNK)
        {
            details.add(ProtocolDetails.VENDOR, vendor.toString());
        }
    }

    /**
     * P25 Phase 2 vendor messages.  A phase 2 channel is a TDMA traffic channel.
     */
    private static void extractP25Phase2(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.p25Phase2(message, details);

        if(message instanceof MacMessage mac && mac.isValid())
        {
            details.add(ProtocolDetails.CHANNEL_TYPE, "Traffic");

            if(mac.getMacStructure() instanceof MacStructureVendor vendor)
            {
                addP25Vendor(vendor.getVendor(), details);
            }
        }
    }

    /**
     * NXDN channel type from the link information channel
     */
    private static void extractNXDN(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.nxdn(message, details);

        if(message instanceof NXDNMessage nxdn && nxdn.getLICH() != null)
        {
            RFChannel channel = nxdn.getLICH().getRFChannel();

            String type = switch(channel)
            {
                case RCCH, RTCHC -> "Control";
                case RTCH, RTCH2 -> "Traffic";
                case RDCH -> "Data";
                default -> null;
            };

            if(type != null)
            {
                details.add(ProtocolDetails.CHANNEL_TYPE, type);
            }
        }

        //Radio access number: 0 is none
        if(message instanceof NXDNMessage nxdn && nxdn.isValid() && nxdn.hasRAN())
        {
            details.add("RAN", String.valueOf(nxdn.getRAN()));
        }

        //Vendor proprietary messages, e.g. the JVC Kenwood talker alias
        if(message instanceof ProprietaryForm proprietary && proprietary.isValid())
        {
            Vendor vendor = proprietary.getVendor();
            details.add(ProtocolDetails.VENDOR, vendor != Vendor.UNKNOWN ? vendor.toString() :
                String.format("VENDOR 0x%02X", proprietary.getVendorID()));
        }
    }

    /**
     * P25 Phase 1 network access code, which the message carries apart from its identifiers
     */
    private static void extractP25Phase1(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.p25Phase1(message, details);

        if(message instanceof P25P1Message p25 && p25.getNAC() != null)
        {
            details.add("NAC", p25.getNAC().toString());
        }

        if(message instanceof TSBKMessage tsbk)
        {
            details.add(ProtocolDetails.CHANNEL_TYPE, "Control");
            addP25Vendor(tsbk.getVendor(), details);
        }
        else if(message instanceof AMBTCMessage || message instanceof UMBTCMessage)
        {
            //Multiple block trunking control messages
            details.add(ProtocolDetails.CHANNEL_TYPE, "Control");
        }
        else if(message instanceof LDUMessage || message instanceof HDUMessage || message instanceof TDUMessage ||
                message instanceof TDULCMessage)
        {
            //Voice frames, and the terminators that a voice channel sends at the end of a call and between calls
            details.add(ProtocolDetails.CHANNEL_TYPE, "Voice");

            if(message instanceof LDU1Message ldu1 && ldu1.getLinkControlWord() != null &&
               ldu1.getLinkControlWord().isValid())
            {
                addP25Vendor(ldu1.getLinkControlWord().getVendor(), details);
            }
            else if(message instanceof HDUMessage hdu && hdu.getHeaderData() != null)
            {
                addP25Vendor(hdu.getHeaderData().getVendor(), details);
            }
            else if(message instanceof TDULCMessage tdulc && tdulc.getLinkControlWord() != null &&
                    tdulc.getLinkControlWord().isValid())
            {
                addP25Vendor(tdulc.getLinkControlWord().getVendor(), details);
                //Adjacent site announcements also carry a site identifier. Prefer the serving RFSS status.
                if(tdulc.getLinkControlWord() instanceof LCRFSSStatusBroadcast status)
                {
                    details.addDecisive("Site", status.getSite().toString());
                }
            }
        }
        else if(message instanceof PDUMessage)
        {
            details.add(ProtocolDetails.CHANNEL_TYPE, "Data");
        }
    }

    /**
     * Adds the LTR logical channel number (LCN) of the repeater, which each of its messages carries
     */
    private static void extractLTR(IMessage message, ProtocolDetails details)
    {
        if(message instanceof LTRMessage ltr && ltr.isValid() && ltr.getChannel() >= 1 && ltr.getChannel() <= 20)
        {
            details.add("LCN", String.valueOf(ltr.getChannel()));
        }
    }

    /**
     * Adds the LTR-Net logical channel number (LCN) of the repeater, from the outbound messages that carry it: call
     * start, call end and idle.  Other messages, e.g. channel maps and site IDs, use the field for other values.
     */
    private static void extractLTRNet(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.ltrNet(message, details);

        int lcn = 0;

        if(message instanceof LtrNetMessage ltrNet && ltrNet.isValid())
        {
            if(message instanceof OswCallStart start)
            {
                lcn = start.getChannel();
            }
            else if(message instanceof OswCallEnd end)
            {
                lcn = end.getChannel();
            }
            else if(message instanceof SystemIdle idle)
            {
                lcn = idle.getChannel();
            }
        }

        if(lcn >= 1 && lcn <= 20)
        {
            details.add("LCN", String.valueOf(lcn));
        }
    }

    /**
     * Adds the Motorola Type II system ID, in hex as the decoder shows it, from the control channel messages that carry
     * it
     */
    private static void extractMotorolaTypeII(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.motorolaTypeII(message, details);

        if(!(message instanceof MotorolaTypeIIMessage moto) || !moto.isValid())
        {
            return;
        }

        Integer system = switch(message)
        {
            case SystemId systemId -> systemId.getSystem();
            case ControlChannel controlChannel -> controlChannel.getSystem();
            case AlternateControlChannel alternate -> alternate.getSystem();
            case SystemInformation information -> information.getSystem();
            default -> null;
        };

        if(system != null)
        {
            details.add("System", String.format("%04X", system));
        }
    }

    /**
     * Adds the M17 channel access number and the type of channel
     */
    private static void extractM17(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.m17(message, details);

        if(message instanceof LinkSetup linkSetup && linkSetup.isValid())
        {
            details.add(ProtocolDetails.CHANNEL_TYPE, linkSetup.isVoice() ? "Voice" : "Data");
            details.add("CAN", String.valueOf(linkSetup.getChannelAccessNumber()));
        }
    }

    /**
     * Adds the TETRA network identity: the MCC, MNC and colour code of the synchronization burst that every downlink
     * carrier sends, and the location area and main carrier (control channel) frequency of the system information.  A
     * direct mode synchronization carries the MCC and MNC in its addressing when the terminal sends them.
     */
    private static void extractTetra(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.tetra(message, details);

        if(message instanceof MacSync sync && sync.getMleSync() != null)
        {
            details.add(TETRA_MCC, String.valueOf(sync.getMleSync().getMcc()));
            details.add(TETRA_MNC, String.valueOf(sync.getMleSync().getMnc()));
            details.add(TETRA_COLOUR_CODE, String.valueOf(sync.getColourCode()));
        }
        else if(message instanceof MacSysinfo sysinfo)
        {
            details.add(TETRA_MAIN_CARRIER, formatMHz(sysinfo.getDownlinkFrequency()));

            if(sysinfo.getMleSysinfo() != null)
            {
                details.add("Area", String.valueOf(sysinfo.getMleSysinfo().getLocationArea()));
            }
        }
        else if(message instanceof DmacSync sync && sync.getAddressing() != null && sync.getAddressing().mni() != 0)
        {
            details.add(TETRA_MCC, String.valueOf(sync.getAddressing().mcc()));
            details.add(TETRA_MNC, String.valueOf(sync.getAddressing().mnc()));
        }
    }

    /**
     * Frequency in MHz without trailing zeros, e.g. "390.0125 MHz"
     */
    public static String formatMHz(long frequency)
    {
        return java.math.BigDecimal.valueOf(frequency).movePointLeft(6).stripTrailingZeros().toPlainString() + " MHz";
    }

    /**
     * Frequency in Hertz of a value that formatMHz made, or 0 when it can't be read
     */
    public static long parseMHz(String value)
    {
        try
        {
            return value != null ? new java.math.BigDecimal(value.replace("MHz", "").trim()).movePointRight(6)
                .longValue() : 0;
        }
        catch(NumberFormatException e)
        {
            return 0;
        }
    }

    /**
     * Adds the MPT-1327 system identity code that the control channel's Aloha and broadcast messages carry
     */
    private static void extractMPT1327(IMessage message, ProtocolDetails details)
    {
        OpcodeInventory.mpt1327(message, details);

        if(message instanceof MPT1327Message mpt && mpt.isValid() && mpt.hasSystemID())
        {
            details.add("System", mpt.getSiteID());
        }
    }
}
