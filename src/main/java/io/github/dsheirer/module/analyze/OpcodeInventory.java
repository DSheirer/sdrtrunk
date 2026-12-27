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
import io.github.dsheirer.module.decode.dmr.message.data.header.DataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.PacketSequenceHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.ProprietaryDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.ResponseDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.StatusDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.UDTHeader;
import io.github.dsheirer.module.decode.dmr.message.type.DataPacketFormat;
import io.github.dsheirer.module.decode.dmr.message.type.ServiceAccessPoint;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastMessage;
import io.github.dsheirer.module.decode.dpmr.message.beacon.SysCastUnknown;
import io.github.dsheirer.module.decode.dpmr.message.broadcast.BroadcastAnnouncement;
import io.github.dsheirer.module.decode.ltrnet.message.isw.IswUnknown;
import io.github.dsheirer.module.decode.ltrnet.message.osw.OswUnknown;
import io.github.dsheirer.module.decode.m17.message.DataType;
import io.github.dsheirer.module.decode.m17.message.LinkSetup;
import io.github.dsheirer.module.decode.m17.message.MetaType;
import io.github.dsheirer.module.decode.m17.message.Packet;
import io.github.dsheirer.module.decode.m17.message.PacketProtocol;
import io.github.dsheirer.module.decode.moto.message.UnknownCommand;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUHeader;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.block.DataBlock;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.packet.PacketHeader;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.packet.PacketMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.umbtc.UMBTCHeader;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.umbtc.UMBTCMessage;
import io.github.dsheirer.module.decode.p25.reference.PDUFormat;
import io.github.dsheirer.module.decode.tetra.message.TetraElement;
import io.github.dsheirer.module.decode.tetra.message.TetraLayer3Message;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraUnknownPdu;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmGatewayOrProprietary;
import io.github.dsheirer.module.decode.ysf.message.UnknownFrame;
import io.github.dsheirer.module.decode.ysf.message.data.GPSPosition;
import io.github.dsheirer.module.decode.ysf.message.data.YaesuRadioModel;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.ProtectedCSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.header.MBCHeader;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.FullLCMessage;
import io.github.dsheirer.module.decode.dmr.message.data.lc.shorty.ShortLCMessage;
import io.github.dsheirer.module.decode.edacs.message.EDACSControlMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.UnknownMessage;
import io.github.dsheirer.module.decode.edacs.message.standard.StandardUnknownMessage;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import io.github.dsheirer.module.decode.moto.message.ExtendedFunction;
import io.github.dsheirer.module.decode.moto.message.GroupExtendedFunction;
import io.github.dsheirer.module.decode.moto.type.ExtendedFunctionType;
import io.github.dsheirer.module.decode.mpt1327.MPT1327Message;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNLayer3Message;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageType;
import io.github.dsheirer.module.decode.nxdn.layer3.proprietary.ProprietaryForm;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWord;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequence;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.PDUSequenceMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.AMBTCHeader;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.AMBTCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDULCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.TSBKMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacStructure;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacStructureVendor;
import io.github.dsheirer.module.decode.p25.reference.Direction;
import io.github.dsheirer.module.decode.p25.reference.Vendor;

/**
 * Opcode inventory of a candidate's valid messages: counts each vendor-specific (non-standard) opcode, whether the
 * decoder recognizes it or not, and each standard opcode that the decoder doesn't recognize.  The survey collects the
 * inventory of each signal so that the meaning of proprietary messages can be worked out from many systems later.
 *
 * Coverage: P25 Phase 1 TSBK, link control (LDU1 and TDULC), AMBTC, UMBTC, reserved PDU formats and packet data SAPs
 * and vendors; P25 Phase 2 MAC; DMR CSBK, full and short link control, reserved data packet formats and SAPs and
 * proprietary data headers; NXDN proprietary forms and unrecognized layer 3 messages; TETRA unknown layer 3 PDUs,
 * proprietary and unrecognized type 3/4 elements and DMO gateway/proprietary messages; MPT-1327, EDACS, LTR-Net and
 * dPMR unrecognized message types; Motorola Type II unrecognized commands and extended functions; YSF unrecognized
 * frames and radio models; M17 reserved packet protocols, data types and metadata types.  Only P25, DMR, NXDN and
 * TETRA proprietary elements carry vendor IDs, so the others only report standard values that aren't recognized.
 */
public class OpcodeInventory
{
    private OpcodeInventory()
    {
    }

    /**
     * Name of an enumeration entry, or UNKNOWN when the entry is one of the decoder's unknown entries or an opcode
     * that the standard reserves, e.g. P25 RESERVED_3E
     */
    private static String name(Enum<?> entry)
    {
        return entry == null || entry.name().contains("UNKNOWN") || entry.name().contains("RESERVED") ?
            OpcodeCount.UNKNOWN : entry.name();
    }

    /**
     * Indicates if the P25 vendor (manufacturer ID) is one of the standard values
     */
    private static boolean isStandard(Vendor vendor)
    {
        return vendor == null || vendor == Vendor.STANDARD || vendor == Vendor.STANDARD_V1;
    }

    /**
     * Adds an opcode when its vendor isn't standard or the decoder doesn't recognize it
     */
    private static void add(ProtocolDetails details, String message, boolean standard, String vendor, int vendorId,
                            int opcode, String name)
    {
        if(!standard || OpcodeCount.UNKNOWN.equals(name))
        {
            details.addOpcode(message, standard ? OpcodeCount.STANDARD : vendor, vendorId, opcode, name);
        }
    }

    private static void addP25(ProtocolDetails details, String message, Vendor vendor, int opcode, String name)
    {
        add(details, message, isStandard(vendor), vendor != null ? vendor.getLabel().trim() : OpcodeCount.UNKNOWN,
            vendor != null ? vendor.getValue() : -1, opcode, name);
    }

    /**
     * P25 Phase 1 TSBK, link control and alternate multiple block trunking control (AMBTC) opcodes
     */
    public static void p25Phase1(IMessage message, ProtocolDetails details)
    {
        if(message instanceof TSBKMessage tsbk)
        {
            addP25(details, "TSBK " + direction(tsbk.getDirection()), tsbk.getVendor(), tsbk.getOpcodeNumber(),
                name(tsbk.getOpcode()));
        }
        else if(message instanceof LDU1Message ldu1)
        {
            linkControl(ldu1.getLinkControlWord(), details);
        }
        else if(message instanceof TDULCMessage tdulc)
        {
            linkControl(tdulc.getLinkControlWord(), details);
        }
        else
        {
            PDUSequence sequence = null;

            if(message instanceof AMBTCMessage ambtc)
            {
                sequence = ambtc.getPDUSequence();
            }
            else if(message instanceof PDUSequenceMessage pdu)
            {
                sequence = pdu.getPDUSequence();
            }

            else if(message instanceof UMBTCMessage umbtc)
            {
                sequence = umbtc.getPDUSequence();
            }
            else if(message instanceof PacketMessage packet)
            {
                sequence = packet.getPDUSequence();
            }

            if(sequence != null && sequence.isValid())
            {
                pdu(sequence, details);
            }
        }
    }

    /**
     * P25 Phase 1 PDU: a reserved format, the AMBTC or UMBTC opcode, or a packet data vendor or reserved SAP
     */
    private static void pdu(PDUSequence sequence, ProtocolDetails details)
    {
        PDUHeader pduHeader = sequence.getHeader();
        PDUFormat format = pduHeader.getFormat();

        //Reserved formats are named F00 to F31
        if(format == null || format.name().matches("F\\d\\d"))
        {
            details.addOpcode("PDU Format", OpcodeCount.STANDARD, -1,
                format != null ? format.getValue() : -1, OpcodeCount.UNKNOWN);
        }
        else if(pduHeader instanceof AMBTCHeader header)
        {
            addP25(details, "AMBTC " + direction(header.getDirection()), header.getVendor(),
                header.getMessage().getInt(AMBTCHeader.OPCODE), name(header.getOpcode()));
        }
        else if(pduHeader instanceof UMBTCHeader header && !sequence.getDataBlocks().isEmpty())
        {
            DataBlock block = sequence.getDataBlocks().get(0);
            int opcode = block.getMessage().getInt(UMBTCMessage.BLOCK_0_OPCODE);
            addP25(details, "UMBTC " + direction(header.getDirection()), header.getVendor(), opcode,
                name(io.github.dsheirer.module.decode.p25.phase1.message.tsbk.Opcode.fromValue(opcode,
                    header.getDirection(), header.getVendor())));
        }
        else if(pduHeader instanceof PacketHeader header)
        {
            io.github.dsheirer.module.decode.p25.reference.ServiceAccessPoint sap = header.getServiceAccessPoint();
            String name = sap == null || sap.name().startsWith("SAP_") ? OpcodeCount.UNKNOWN : name(sap);
            addP25(details, "Packet SAP", header.getVendor(), header.getMessage().getInt(PacketHeader.SAP_ID), name);
        }
    }

    static void linkControl(LinkControlWord lcw, ProtocolDetails details)
    {
        if(lcw != null && lcw.isValid())
        {
            addP25(details, "LC", lcw.getVendor(), lcw.getOpcodeNumber(), name(lcw.getOpcode()));
        }
    }

    private static String direction(Direction direction)
    {
        return direction == Direction.INBOUND ? "ISP" : "OSP";
    }

    /**
     * P25 Phase 2 MAC opcodes
     */
    public static void p25Phase2(IMessage message, ProtocolDetails details)
    {
        if(message instanceof MacMessage mac && mac.isValid() && mac.getMacStructure() != null)
        {
            MacStructure structure = mac.getMacStructure();
            MacOpcode opcode = structure.getOpcode();

            if(opcode == null)
            {
                return;
            }

            if(structure instanceof MacStructureVendor vendor)
            {
                addP25(details, "MAC", vendor.getVendor(), structure.getOpcodeNumber(), name(opcode));
            }
            else
            {
                addP25(details, "MAC", Vendor.STANDARD, structure.getOpcodeNumber(), name(opcode));
            }
        }
    }

    /**
     * DMR CSBK and link control opcodes, with their feature set IDs (FID)
     */
    public static void dmr(IMessage message, ProtocolDetails details)
    {
        io.github.dsheirer.module.decode.dmr.message.type.Vendor standard =
            io.github.dsheirer.module.decode.dmr.message.type.Vendor.STANDARD;

        if(message instanceof CSBKMessage csbk && csbk.isValid() && !(csbk instanceof ProtectedCSBKMessage))
        {
            //A protected CSBK reports Opcode.UNKNOWN, so it would otherwise be recorded as an unknown opcode for its
            //real (raw) opcode value - the TETRA inventory skips encrypted PDUs for the same reason.
            var vendor = csbk.getVendor();
            add(details, csbk instanceof MBCHeader ? "MBC" : "CSBK", vendor == standard, vendor.getLabel(),
                csbk.getVendorID(), csbk.getOpcodeValue(), name(csbk.getOpcode()));
        }
        else if(message instanceof FullLCMessage lc && lc.isValid())
        {
            var vendor = lc.getVendor();
            add(details, "Full LC", vendor == standard, vendor.getLabel(), lc.getVendorValue(), lc.getOpcodeValue(),
                name(lc.getOpcode()));
        }
        else if(message instanceof DataHeader header && header.isValid())
        {
            dmrData(header, details);
        }
        else if(message instanceof ShortLCMessage lc && lc.isValid())
        {
            //The short link control vendor is only a vendor when it's recognized
            var vendor = lc.getVendor();
            add(details, "Short LC", vendor == standard, vendor.getLabel(), vendor.getValue(), lc.getOpcodeValue(),
                name(lc.getOpcode()));
        }
    }

    /**
     * DMR data header: a reserved data packet format, a reserved service access point (SAP) or a proprietary header
     */
    private static void dmrData(DataHeader header, ProtocolDetails details)
    {
        if(header.getDataPacketFormat() == DataPacketFormat.UNKNOWN)
        {
            details.addOpcode("Data Packet Format", OpcodeCount.STANDARD, -1, header.getMessage().getInt(4, 7),
                OpcodeCount.UNKNOWN);
            return;
        }

        if(header instanceof ProprietaryDataHeader proprietary)
        {
            //Every proprietary header is vendor-specific, named when the decoder has a class for it
            int sap = header.getMessage().getInt(0, 3);
            int vendorId = header.getMessage().getInt(8, 15);
            var vendor = proprietary.getVendor();
            String name = proprietary.getClass() == ProprietaryDataHeader.class ? OpcodeCount.UNKNOWN :
                proprietary.getClass().getSimpleName();
            details.addOpcode("Proprietary Header SAP", vendor.getLabel(), vendorId, sap, name);
        }
        else if(header instanceof PacketSequenceHeader || header instanceof ResponseDataHeader ||
                header instanceof StatusDataHeader || header instanceof UDTHeader)
        {
            int value = header.getMessage().getInt(8, 11);
            ServiceAccessPoint sap = ServiceAccessPoint.fromValue(value);

            if(sap == ServiceAccessPoint.UNKNOWN || sap.toString().startsWith("RESERVED"))
            {
                details.addOpcode("SAP", OpcodeCount.STANDARD, -1, value, OpcodeCount.UNKNOWN);
            }
        }
    }

    /**
     * NXDN proprietary form messages, and layer 3 messages with a message type that the decoder doesn't recognize
     */
    public static void nxdn(IMessage message, ProtocolDetails details)
    {
        if(message instanceof ProprietaryForm proprietary && proprietary.isValid())
        {
            int type = ProprietaryForm.getTypeValue(proprietary.getMessage());
            NXDNMessageType messageType = NXDNMessageType.getProprietary(proprietary.getVendor(), type);
            details.addOpcode("Proprietary", proprietary.getVendor().toString(), proprietary.getVendorID(), type,
                messageType == NXDNMessageType.PROPRIETARY_FORM ? OpcodeCount.UNKNOWN : messageType.name());
        }
        else if(message instanceof NXDNLayer3Message layer3 && layer3.isValid() && layer3.getMessageType() != null &&
                OpcodeCount.UNKNOWN.equals(name(layer3.getMessageType())))
        {
            details.addOpcode(layer3.isTypeD() ? "Type-D Layer 3" : "Layer 3", OpcodeCount.STANDARD, -1,
                NXDNLayer3Message.getTypeValue(layer3.getMessage()), OpcodeCount.UNKNOWN);
        }
    }

    /**
     * MPT-1327 address codewords with a message type that the decoder doesn't recognize
     */
    public static void mpt1327(IMessage message, ProtocolDetails details)
    {
        if(message instanceof MPT1327Message mpt && mpt.isValid() &&
           mpt.getMessageType() == MPT1327Message.MPTMessageType.UNKN)
        {
            details.addOpcode("Message Type", OpcodeCount.STANDARD, -1, mpt.getMessageTypeNumber(),
                OpcodeCount.UNKNOWN);
        }
    }

    /**
     * EDACS control channel messages with a message type that the decoder doesn't recognize.  A Standard or Networked
     * message type is MT-A, or MT-B when MT-A is 7, or MT-D when MT-A and MT-B are 7.  An Extended Addressing message
     * type is MT1, or MT2 when MT1 is 1F.
     */
    public static void edacs(EDACSControlMessage message, ProtocolDetails details)
    {
        if(message == null || !message.isValid())
        {
            return;
        }

        if(message instanceof StandardUnknownMessage unknown)
        {
            if(unknown.getMessageTypeA() != 7)
            {
                details.addOpcode("MT-A", OpcodeCount.STANDARD, -1, unknown.getMessageTypeA(), OpcodeCount.UNKNOWN);
            }
            else if(unknown.getMessageTypeB() != 7)
            {
                details.addOpcode("MT-B", OpcodeCount.STANDARD, -1, unknown.getMessageTypeB(), OpcodeCount.UNKNOWN);
            }
            else
            {
                details.addOpcode("MT-D", OpcodeCount.STANDARD, -1, unknown.getMessageTypeD(), OpcodeCount.UNKNOWN);
            }
        }
        else if(message instanceof UnknownMessage unknown)
        {
            if(unknown.getMessageType1() == EDACSMessageType.MT1_EXTENDED)
            {
                details.addOpcode("MT1 1F MT2", OpcodeCount.STANDARD, -1, unknown.getMessageType2(),
                    OpcodeCount.UNKNOWN);
            }
            else
            {
                details.addOpcode("MT1", OpcodeCount.STANDARD, -1, unknown.getMessageType1(), OpcodeCount.UNKNOWN);
            }
        }
    }

    /**
     * Motorola Type II commands and extended functions that the decoder doesn't recognize
     */
    public static void motorolaTypeII(IMessage message, ProtocolDetails details)
    {
        if(message instanceof UnknownCommand command && command.isValid())
        {
            details.addOpcode("Command", OpcodeCount.STANDARD, -1, command.getCommand(), OpcodeCount.UNKNOWN);
        }
        else if(message instanceof ExtendedFunction function && function.isValid() &&
           function.getExtendedFunctionType() == ExtendedFunctionType.UNKNOWN)
        {
            details.addOpcode("Extended Function", OpcodeCount.STANDARD, -1, function.getOpcode(),
                OpcodeCount.UNKNOWN);
        }
        else if(message instanceof GroupExtendedFunction function && function.isValid())
        {
            //The decoder makes a group extended function message only for an opcode that it doesn't recognize
            details.addOpcode("Group Extended Function", OpcodeCount.STANDARD, -1, function.getOpcode(),
                OpcodeCount.UNKNOWN);
        }
    }

    /**
     * TETRA layer 3 PDUs that the decoder doesn't recognize, the proprietary and unrecognized type 3/4 elements of the
     * PDUs that it does, and DMO gateway, proprietary or reserved messages.  Encrypted PDUs are left out: their content
     * is ciphertext.
     */
    public static void tetra(IMessage message, ProtocolDetails details)
    {
        if(!(message instanceof TetraMessage tetra) || !tetra.isValid() || tetra.getContext().isEncrypted())
        {
            return;
        }

        if(message instanceof TetraUnknownPdu unknown)
        {
            if(unknown.getPduType() < 0)
            {
                details.addOpcode("Protocol Discriminator", OpcodeCount.STANDARD, -1,
                    unknown.getProtocolDiscriminator(), OpcodeCount.UNKNOWN);
            }
            else
            {
                String label = unknown.getProtocolName() + (unknown.isUplink() ? " U" : " D") +
                    (unknown.getPduSubtype() >= 0 ? " " + unknown.getPduType() + " Subtype" : "");
                details.addOpcode(label, OpcodeCount.STANDARD, -1, unknown.getPduSubtype() >= 0 ?
                    unknown.getPduSubtype() : unknown.getPduType(), OpcodeCount.UNKNOWN);
            }
        }
        else if(message instanceof DmGatewayOrProprietary dm)
        {
            details.addOpcode("DM Message Type", OpcodeCount.STANDARD, -1, dm.getAddressing().messageType(),
                OpcodeCount.UNKNOWN);
        }
        else if(message instanceof TetraLayer3Message layer3)
        {
            String pdu = layer3.getPduName();

            for(TetraElement element: layer3.getElements())
            {
                if(element.identifier() == TETRA_PROPRIETARY_ELEMENT)
                {
                    //The proprietary element starts with its owner
                    int owner = element.length() >= 8 ? layer3.getMessage().getInt(element.start(),
                        element.start() + 7) : -1;
                    details.addOpcode("Proprietary Element", "Owner", owner, element.identifier(), pdu);
                }
                else if(layer3.getElementName(element.identifier()).startsWith("ELEMENT "))
                {
                    details.addOpcode(pdu + " Element", OpcodeCount.STANDARD, -1, element.identifier(),
                        OpcodeCount.UNKNOWN);
                }
            }
        }
    }

    /**
     * Type 3/4 element identifier of the proprietary element of the CMCE and MM PDUs
     */
    private static final int TETRA_PROPRIETARY_ELEMENT = 15;

    /**
     * dPMR messages with a reserved message, broadcast, announcement or SysCast type
     */
    public static void dpmr(IMessage message, ProtocolDetails details)
    {
        if(!(message instanceof DPMRMessage dpmr) || !dpmr.isValid())
        {
            return;
        }

        if(message instanceof io.github.dsheirer.module.decode.dpmr.message.UnknownMessage unknown &&
           unknown.getKind() != null)
        {
            details.addOpcode(unknown.getKind(), OpcodeCount.STANDARD, -1, unknown.getValue(), OpcodeCount.UNKNOWN);
        }
        else if(message instanceof SysCastUnknown sysCast)
        {
            details.addOpcode("SysCast Type", OpcodeCount.STANDARD, -1,
                SysCastMessage.getSysCastType(sysCast.getMessage()), OpcodeCount.UNKNOWN);
        }
        else if(message.getClass() == BroadcastAnnouncement.class)
        {
            //The decoder makes a plain announcement only for an announcement type that it doesn't recognize
            details.addOpcode("Announcement Type", OpcodeCount.STANDARD, -1,
                ((BroadcastAnnouncement)message).getAnnouncementType(), OpcodeCount.UNKNOWN);
        }
    }

    /**
     * YSF frames that the decoder doesn't recognize, and position reports from a radio model that it doesn't know
     */
    public static void ysf(IMessage message, ProtocolDetails details)
    {
        if(message instanceof UnknownFrame frame && frame.isValid() && frame.getFrameInformation() != null)
        {
            details.addOpcode("Frame " + frame.getFrameInformation().getFrameIndicator().getLabel() + " " +
                frame.getFrameInformation().getDataType().getShortLabel(), OpcodeCount.STANDARD, -1, -1,
                OpcodeCount.UNKNOWN);
        }
        else if(message instanceof GPSPosition position && position.isValid() &&
                position.getRadioModel() == YaesuRadioModel.UNKNOWN)
        {
            details.addOpcode("Radio Model", OpcodeCount.STANDARD, -1, position.getRadioModelValue(),
                OpcodeCount.UNKNOWN);
        }
    }

    /**
     * M17 reserved packet protocols, data types and metadata types
     */
    public static void m17(IMessage message, ProtocolDetails details)
    {
        if(message instanceof Packet packet && packet.isValid() &&
           packet.getPacketProtocol() == PacketProtocol.UNKNOWN)
        {
            details.addOpcode("Packet Protocol", OpcodeCount.STANDARD, -1, packet.getProtocolIdentifier(),
                OpcodeCount.UNKNOWN);
        }
        else if(message instanceof LinkSetup linkSetup && linkSetup.isValid())
        {
            if(linkSetup.getDataType() == DataType.RESERVED)
            {
                details.addOpcode("Data Type", OpcodeCount.STANDARD, -1, linkSetup.getDataTypeValue(),
                    OpcodeCount.UNKNOWN);
            }

            if(!linkSetup.isEncrypted() && linkSetup.getMetaType() == MetaType.RESERVED)
            {
                details.addOpcode("Meta Type", OpcodeCount.STANDARD, -1, 3, OpcodeCount.UNKNOWN);
            }
        }
    }

    /**
     * LTR-Net inbound and outbound words that the decoder doesn't recognize, by their channel field
     */
    public static void ltrNet(IMessage message, ProtocolDetails details)
    {
        if(message instanceof IswUnknown unknown && unknown.isValid())
        {
            details.addOpcode("ISW Channel", OpcodeCount.STANDARD, -1, unknown.getChannel(),
                OpcodeCount.UNKNOWN);
        }
        else if(message instanceof OswUnknown unknown && unknown.isValid())
        {
            details.addOpcode("OSW Channel", OpcodeCount.STANDARD, -1, unknown.getChannel(),
                OpcodeCount.UNKNOWN);
        }
    }
}
