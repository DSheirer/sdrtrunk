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

package io.github.dsheirer.module.decode.tetra.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.cmce.CmceFunctionNotSupported;
import io.github.dsheirer.module.decode.tetra.message.cmce.DAlert;
import io.github.dsheirer.module.decode.tetra.message.cmce.DCallProceeding;
import io.github.dsheirer.module.decode.tetra.message.cmce.DCallRestore;
import io.github.dsheirer.module.decode.tetra.message.cmce.DConnect;
import io.github.dsheirer.module.decode.tetra.message.cmce.DConnectAcknowledge;
import io.github.dsheirer.module.decode.tetra.message.cmce.DDisconnect;
import io.github.dsheirer.module.decode.tetra.message.cmce.DFacility;
import io.github.dsheirer.module.decode.tetra.message.cmce.DInfo;
import io.github.dsheirer.module.decode.tetra.message.cmce.DRelease;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSdsData;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSetup;
import io.github.dsheirer.module.decode.tetra.message.cmce.DStatus;
import io.github.dsheirer.module.decode.tetra.message.cmce.DTxCeased;
import io.github.dsheirer.module.decode.tetra.message.cmce.DTxContinue;
import io.github.dsheirer.module.decode.tetra.message.cmce.DTxGranted;
import io.github.dsheirer.module.decode.tetra.message.cmce.DTxInterrupt;
import io.github.dsheirer.module.decode.tetra.message.cmce.DTxWait;
import io.github.dsheirer.module.decode.tetra.message.cmce.UAlert;
import io.github.dsheirer.module.decode.tetra.message.cmce.UCallRestore;
import io.github.dsheirer.module.decode.tetra.message.cmce.UConnect;
import io.github.dsheirer.module.decode.tetra.message.cmce.UDisconnect;
import io.github.dsheirer.module.decode.tetra.message.cmce.UFacility;
import io.github.dsheirer.module.decode.tetra.message.cmce.UInfo;
import io.github.dsheirer.module.decode.tetra.message.cmce.URelease;
import io.github.dsheirer.module.decode.tetra.message.cmce.USdsData;
import io.github.dsheirer.module.decode.tetra.message.cmce.USetup;
import io.github.dsheirer.module.decode.tetra.message.cmce.UStatus;
import io.github.dsheirer.module.decode.tetra.message.cmce.UTxCeased;
import io.github.dsheirer.module.decode.tetra.message.cmce.UTxDemand;
import io.github.dsheirer.module.decode.tetra.message.mac.AccessAssign;
import io.github.dsheirer.module.decode.tetra.message.mac.AccessAssignFrame18;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacData;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacEnd;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacFrag;
import io.github.dsheirer.module.decode.tetra.message.mac.DmacUSignal;
import io.github.dsheirer.module.decode.tetra.message.mac.MacAccess;
import io.github.dsheirer.module.decode.tetra.message.mac.MacAccessDefine;
import io.github.dsheirer.module.decode.tetra.message.mac.MacDBlck;
import io.github.dsheirer.module.decode.tetra.message.mac.MacData;
import io.github.dsheirer.module.decode.tetra.message.mac.MacEnd;
import io.github.dsheirer.module.decode.tetra.message.mac.MacEndHu;
import io.github.dsheirer.module.decode.tetra.message.mac.MacEndUplink;
import io.github.dsheirer.module.decode.tetra.message.mac.MacFrag;
import io.github.dsheirer.module.decode.tetra.message.mac.MacFragUplink;
import io.github.dsheirer.module.decode.tetra.message.mac.MacMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.MacResource;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSysinfo;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSysinfoDa;
import io.github.dsheirer.module.decode.tetra.message.mac.MacUBlck;
import io.github.dsheirer.module.decode.tetra.message.mac.MacUSignal;
import io.github.dsheirer.module.decode.tetra.message.mle.DChannelResponse;
import io.github.dsheirer.module.decode.tetra.message.mle.DNetworkBroadcast;
import io.github.dsheirer.module.decode.tetra.message.mle.DNetworkBroadcastDa;
import io.github.dsheirer.module.decode.tetra.message.mle.DNetworkBroadcastExtension;
import io.github.dsheirer.module.decode.tetra.message.mle.DNetworkBroadcastRemove;
import io.github.dsheirer.module.decode.tetra.message.mle.DNewCell;
import io.github.dsheirer.module.decode.tetra.message.mle.DPrepareFail;
import io.github.dsheirer.module.decode.tetra.message.mle.DRestoreAck;
import io.github.dsheirer.module.decode.tetra.message.mle.DRestoreFail;
import io.github.dsheirer.module.decode.tetra.message.mle.UChannelClassAdvice;
import io.github.dsheirer.module.decode.tetra.message.mle.UChannelRequest;
import io.github.dsheirer.module.decode.tetra.message.mle.UIrregularChannelAdvice;
import io.github.dsheirer.module.decode.tetra.message.mle.UPrepare;
import io.github.dsheirer.module.decode.tetra.message.mle.UPrepareDa;
import io.github.dsheirer.module.decode.tetra.message.mle.URestore;
import io.github.dsheirer.module.decode.tetra.message.mm.DAttachDetachGroupIdentity;
import io.github.dsheirer.module.decode.tetra.message.mm.DAttachDetachGroupIdentityAcknowledgement;
import io.github.dsheirer.module.decode.tetra.message.mm.DAuthentication;
import io.github.dsheirer.module.decode.tetra.message.mm.DChangeOfDualWatchModeRequest;
import io.github.dsheirer.module.decode.tetra.message.mm.DChangeOfEnergySavingModeRequest;
import io.github.dsheirer.module.decode.tetra.message.mm.DChangeOfEnergySavingModeResponse;
import io.github.dsheirer.module.decode.tetra.message.mm.DCkChangeDemand;
import io.github.dsheirer.module.decode.tetra.message.mm.DDisable;
import io.github.dsheirer.module.decode.tetra.message.mm.DDistanceReportingRequest;
import io.github.dsheirer.module.decode.tetra.message.mm.DDualWatchModeResponse;
import io.github.dsheirer.module.decode.tetra.message.mm.DEnable;
import io.github.dsheirer.module.decode.tetra.message.mm.DLocationUpdateAccept;
import io.github.dsheirer.module.decode.tetra.message.mm.DLocationUpdateCommand;
import io.github.dsheirer.module.decode.tetra.message.mm.DLocationUpdateProceeding;
import io.github.dsheirer.module.decode.tetra.message.mm.DLocationUpdateReject;
import io.github.dsheirer.module.decode.tetra.message.mm.DMmStatus;
import io.github.dsheirer.module.decode.tetra.message.mm.DMsFrequencyBandsRequest;
import io.github.dsheirer.module.decode.tetra.message.mm.DOtar;
import io.github.dsheirer.module.decode.tetra.message.mm.DTerminatingDualWatchModeResponse;
import io.github.dsheirer.module.decode.tetra.message.mm.MmPduNotSupported;
import io.github.dsheirer.module.decode.tetra.message.mm.UAttachDetachGroupIdentity;
import io.github.dsheirer.module.decode.tetra.message.mm.UAttachDetachGroupIdentityAcknowledgement;
import io.github.dsheirer.module.decode.tetra.message.mm.UAuthentication;
import io.github.dsheirer.module.decode.tetra.message.mm.UChangeOfDualWatchModeResponse;
import io.github.dsheirer.module.decode.tetra.message.mm.UChangeOfEnergySavingModeRequest;
import io.github.dsheirer.module.decode.tetra.message.mm.UChangeOfEnergySavingModeResponse;
import io.github.dsheirer.module.decode.tetra.message.mm.UCkChangeResult;
import io.github.dsheirer.module.decode.tetra.message.mm.UDisableStatus;
import io.github.dsheirer.module.decode.tetra.message.mm.UDualWatchModeRequest;
import io.github.dsheirer.module.decode.tetra.message.mm.UInformationProvide;
import io.github.dsheirer.module.decode.tetra.message.mm.UItsiDetach;
import io.github.dsheirer.module.decode.tetra.message.mm.ULocationUpdateDemand;
import io.github.dsheirer.module.decode.tetra.message.mm.UMmStatus;
import io.github.dsheirer.module.decode.tetra.message.mm.UMsFrequencyBands;
import io.github.dsheirer.module.decode.tetra.message.mm.UOtar;
import io.github.dsheirer.module.decode.tetra.message.mm.UStartOfDirectModeOperation;
import io.github.dsheirer.module.decode.tetra.message.mm.UTeiProvide;
import io.github.dsheirer.module.decode.tetra.message.mm.UTerminatingDualWatchModeRequest;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnActivatePdpContextAccept;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnActivatePdpContextDemand;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnActivatePdpContextReject;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnData;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnDataPriorityAcknowledgement;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnDataPriorityInformation;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnDataPriorityRequest;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnDataTransmitRequest;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnDataTransmitResponse;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnDeactivatePdpContextAccept;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnDeactivatePdpContextDemand;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnEndOfData;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnModifyPdpContextAvailability;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnModifyPdpContextRequest;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnModifyPdpContextResponse;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnModifyPdpContextUsage;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnNotSupported;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnPageRequest;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnPageResponse;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnReconnect;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnUnitData;

/**
 * Creates the individual message class for every TETRA PDU from the MAC, MLE, CMCE, MM and SNDCP layers.  LLC PDUs are
 * created by the LlcMessageFactory, SDS content by the SdsMessageFactory and DMO messages by the DmMessageFactory.
 *
 * Methods return null for reserved PDU types and for PDUs that are too short to contain their mandatory elements.
 * createLayer3() returns a TetraUnknownPdu for a reserved or unknown layer 3 PDU that isn't encrypted.
 */
public class TetraMessageFactory
{
    public static final int PROTOCOL_MM = 1;
    public static final int PROTOCOL_CMCE = 2;
    public static final int PROTOCOL_SNDCP = 4;
    public static final int PROTOCOL_MLE = 5;

    private TetraMessageFactory()
    {
    }

    /**
     * Creates the downlink MAC PDU at the start of the message
     * @param message starting at the first bit of the PDU
     * @param context of reception
     * @param stealingChannel true for the STCH, which changes the meaning of the supplementary PDU type
     */
    public static MacMessage createDownlinkMac(CorrectedBinaryMessage message, TetraContext context,
                                               boolean stealingChannel)
    {
        if(message.size() < 16)
        {
            return null;
        }

        return switch(message.getInt(0, 1))
        {
            case 0 -> new MacResource(message, context);
            case 1 -> message.get(2) ? new MacEnd(message, context) : new MacFrag(message, context);
            case 2 -> createBroadcast(message, context);
            default -> stealingChannel ? new MacUSignal(message, context) :
                (message.get(2) ? null : new MacDBlck(message, context));
        };
    }

    private static MacMessage createBroadcast(CorrectedBinaryMessage message, TetraContext context)
    {
        return switch(message.getInt(2, 3))
        {
            case 0 -> message.size() >= 124 ? new MacSysinfo(message, context) : null;
            case 1 -> new MacAccessDefine(message, context);
            case 2 -> message.size() >= 185 ? new MacSysinfoDa(message, context) : null;
            default -> null;
        };
    }

    /**
     * Creates the uplink MAC PDU sent in a full slot or on the uplink stealing channel
     */
    public static MacMessage createUplinkMac(CorrectedBinaryMessage message, TetraContext context,
                                             boolean stealingChannel)
    {
        return switch(message.getInt(0, 1))
        {
            case 0 -> new MacData(message, context);
            case 1 -> message.get(2) ? new MacEndUplink(message, context) : new MacFragUplink(message, context);
            case 3 -> stealingChannel ? new MacUSignal(message, context) :
                (message.get(2) ? null : new MacUBlck(message, context));
            default -> null;
        };
    }

    /**
     * Creates the uplink MAC PDU sent in a subslot (SCH/HU)
     */
    public static MacMessage createUplinkSubslotMac(CorrectedBinaryMessage message, TetraContext context)
    {
        return message.get(0) ? new MacEndHu(message, context) : new MacAccess(message, context);
    }

    /**
     * Creates the access assignment PDU from the AACH
     */
    public static MacMessage createAccessAssign(CorrectedBinaryMessage message, TetraContext context)
    {
        return context.frame() == 18 ? new AccessAssignFrame18(message, context) : new AccessAssign(message, context);
    }

    /**
     * Creates the DMO MAC PDU from a DM normal burst block
     */
    public static MacMessage createDirectMac(CorrectedBinaryMessage message, TetraContext context)
    {
        return switch(message.getInt(0, 1))
        {
            case 0 -> new DmacData(message, context);
            case 1 -> message.get(2) ? new DmacEnd(message, context) : new DmacFrag(message, context);
            case 3 -> new DmacUSignal(message, context);
            default -> null;
        };
    }

    /**
     * Creates the layer 3 message from a TL-SDU that starts with the MLE protocol discriminator
     * @param tlSdu data
     * @param context of reception
     * @param uplink true for messages sent by a mobile
     * @return message or null
     */
    public static TetraMessage createLayer3(CorrectedBinaryMessage tlSdu, TetraContext context, boolean uplink)
    {
        if(tlSdu.size() < 6)
        {
            return null;
        }

        int discriminator = tlSdu.getInt(0, 2);
        CorrectedBinaryMessage pdu = tlSdu.getSubMessage(3, tlSdu.size());

        TetraMessage message = switch(discriminator)
        {
            case PROTOCOL_MM -> uplink ? createUplinkMm(pdu, context) : createDownlinkMm(pdu, context);
            case PROTOCOL_CMCE -> uplink ? createUplinkCmce(pdu, context) : createDownlinkCmce(pdu, context);
            case PROTOCOL_SNDCP -> createSndcp(pdu, context, uplink);
            case PROTOCOL_MLE -> uplink ? createUplinkMle(pdu, context) : createDownlinkMle(pdu, context);
            default -> null;
        };

        //An encrypted PDU's type is ciphertext
        return message != null || context.isEncrypted() ? message : createUnknown(pdu, context, discriminator, uplink);
    }

    /**
     * Creates the unknown PDU for a layer 3 PDU that no create method recognized: one with a reserved protocol
     * discriminator, PDU type or PDU subtype.  A PDU that is too short to have its type or its mandatory elements isn't
     * an unknown PDU.
     * @return unknown PDU or null
     */
    static TetraUnknownPdu createUnknown(CorrectedBinaryMessage pdu, TetraContext context, int discriminator,
                                         boolean uplink)
    {
        int type = -1;
        int subtype = -1;

        switch(discriminator)
        {
            case PROTOCOL_MM:
                if(pdu.size() < 4)
                {
                    return null;
                }
                type = pdu.getInt(0, 3);
                //Type 12 downlink and 3 uplink have a subtype, and every subtype is a PDU
                if(type == (uplink ? 3 : 12))
                {
                    return null;
                }
                break;
            case PROTOCOL_CMCE:
                if(pdu.size() < 7)
                {
                    return null;
                }
                type = pdu.getInt(0, 4);
                break;
            case PROTOCOL_SNDCP:
                if(pdu.size() < 8)
                {
                    return null;
                }
                type = pdu.getInt(0, 3);
                if(type == 12 || type == 13)
                {
                    subtype = pdu.getInt(4, 7);
                }
                break;
            case PROTOCOL_MLE:
                if(pdu.size() < 3)
                {
                    return null;
                }
                type = pdu.getInt(0, 2);
                if(!uplink && type == 7)
                {
                    if(pdu.size() < 7)
                    {
                        return null;
                    }
                    subtype = pdu.getInt(3, 6);
                }
                break;
            default:
                break;
        }

        return new TetraUnknownPdu(pdu, context, discriminator, uplink, type, subtype);
    }

    public static MleMessage createDownlinkMle(CorrectedBinaryMessage message, TetraContext context)
    {
        return switch(message.getInt(0, 2))
        {
            case 0 -> new DNewCell(message, context);
            case 1 -> new DPrepareFail(message, context);
            case 2 -> new DNetworkBroadcast(message, context);
            case 3 -> new DNetworkBroadcastExtension(message, context);
            case 4 -> new DRestoreAck(message, context);
            case 5 -> new DRestoreFail(message, context);
            case 6 -> new DChannelResponse(message, context);
            default -> message.size() < 7 ? null : switch(message.getInt(3, 6))
            {
                case 0 -> new DNetworkBroadcastDa(message, context);
                case 1 -> new DNetworkBroadcastRemove(message, context);
                default -> null;
            };
        };
    }

    public static MleMessage createUplinkMle(CorrectedBinaryMessage message, TetraContext context)
    {
        return switch(message.getInt(0, 2))
        {
            case 0 -> new UPrepare(message, context);
            case 1 -> new UPrepareDa(message, context);
            case 2 -> new UIrregularChannelAdvice(message, context);
            case 3 -> new UChannelClassAdvice(message, context);
            case 4 -> new URestore(message, context);
            case 6 -> new UChannelRequest(message, context);
            default -> null;
        };
    }

    public static CmceMessage createDownlinkCmce(CorrectedBinaryMessage message, TetraContext context)
    {
        if(message.size() < 7)
        {
            return null;
        }

        return switch(message.getInt(0, 4))
        {
            case 0 -> new DAlert(message, context);
            case 1 -> new DCallProceeding(message, context);
            case 2 -> new DConnect(message, context);
            case 3 -> new DConnectAcknowledge(message, context);
            case 4 -> new DDisconnect(message, context);
            case 5 -> new DInfo(message, context);
            case 6 -> new DRelease(message, context);
            case 7 -> new DSetup(message, context);
            case 8 -> new DStatus(message, context);
            case 9 -> new DTxCeased(message, context);
            case 10 -> new DTxContinue(message, context);
            case 11 -> new DTxGranted(message, context);
            case 12 -> new DTxWait(message, context);
            case 13 -> new DTxInterrupt(message, context);
            case 14 -> new DCallRestore(message, context);
            case 15 -> new DSdsData(message, context);
            case 16 -> new DFacility(message, context);
            case 31 -> new CmceFunctionNotSupported(message, context);
            default -> null;
        };
    }

    public static CmceMessage createUplinkCmce(CorrectedBinaryMessage message, TetraContext context)
    {
        if(message.size() < 7)
        {
            return null;
        }

        return switch(message.getInt(0, 4))
        {
            case 0 -> new UAlert(message, context);
            case 2 -> new UConnect(message, context);
            case 4 -> new UDisconnect(message, context);
            case 5 -> new UInfo(message, context);
            case 6 -> new URelease(message, context);
            case 7 -> new USetup(message, context);
            case 8 -> new UStatus(message, context);
            case 9 -> new UTxCeased(message, context);
            case 10 -> new UTxDemand(message, context);
            case 14 -> new UCallRestore(message, context);
            case 15 -> new USdsData(message, context);
            case 16 -> new UFacility(message, context);
            case 31 -> new CmceFunctionNotSupported(message, context);
            default -> null;
        };
    }

    public static MmMessage createDownlinkMm(CorrectedBinaryMessage message, TetraContext context)
    {
        return switch(message.getInt(0, 3))
        {
            case 0 -> new DOtar(message, context);
            case 1 -> new DAuthentication(message, context);
            case 2 -> new DCkChangeDemand(message, context);
            case 3 -> new DDisable(message, context);
            case 4 -> new DEnable(message, context);
            case 5 -> new DLocationUpdateAccept(message, context);
            case 6 -> new DLocationUpdateCommand(message, context);
            case 7 -> new DLocationUpdateReject(message, context);
            case 9 -> new DLocationUpdateProceeding(message, context);
            case 10 -> new DAttachDetachGroupIdentity(message, context);
            case 11 -> new DAttachDetachGroupIdentityAcknowledgement(message, context);
            case 12 -> message.size() < 10 ? null : switch(message.getInt(4, 9))
            {
                case 1 -> new DChangeOfEnergySavingModeRequest(message, context);
                case 2 -> new DChangeOfEnergySavingModeResponse(message, context);
                case 3 -> new DDualWatchModeResponse(message, context);
                case 4 -> new DTerminatingDualWatchModeResponse(message, context);
                case 5 -> new DChangeOfDualWatchModeRequest(message, context);
                case 7 -> new DMsFrequencyBandsRequest(message, context);
                case 8 -> new DDistanceReportingRequest(message, context);
                default -> new DMmStatus(message, context);
            };
            case 15 -> new MmPduNotSupported(message, context);
            default -> null;
        };
    }

    public static MmMessage createUplinkMm(CorrectedBinaryMessage message, TetraContext context)
    {
        return switch(message.getInt(0, 3))
        {
            case 0 -> new UAuthentication(message, context);
            case 1 -> new UItsiDetach(message, context);
            case 2 -> new ULocationUpdateDemand(message, context);
            case 3 -> message.size() < 10 ? null : switch(message.getInt(4, 9))
            {
                case 1 -> new UChangeOfEnergySavingModeRequest(message, context);
                case 2 -> new UChangeOfEnergySavingModeResponse(message, context);
                case 3 -> new UDualWatchModeRequest(message, context);
                case 4 -> new UTerminatingDualWatchModeRequest(message, context);
                case 5 -> new UChangeOfDualWatchModeResponse(message, context);
                case 6 -> new UStartOfDirectModeOperation(message, context);
                case 7 -> new UMsFrequencyBands(message, context);
                default -> new UMmStatus(message, context);
            };
            case 4 -> new UCkChangeResult(message, context);
            case 5 -> new UOtar(message, context);
            case 6 -> new UInformationProvide(message, context);
            case 7 -> new UAttachDetachGroupIdentity(message, context);
            case 8 -> new UAttachDetachGroupIdentityAcknowledgement(message, context);
            case 9 -> new UTeiProvide(message, context);
            case 11 -> new UDisableStatus(message, context);
            case 15 -> new MmPduNotSupported(message, context);
            default -> null;
        };
    }

    public static SndcpMessage createSndcp(CorrectedBinaryMessage message, TetraContext context, boolean uplink)
    {
        if(message.size() < 8)
        {
            return null;
        }

        return switch(message.getInt(0, 3))
        {
            case 0 -> uplink ? new SnActivatePdpContextDemand(message, context) :
                new SnActivatePdpContextAccept(message, context);
            case 1 -> new SnDeactivatePdpContextAccept(message, context);
            case 2 -> new SnDeactivatePdpContextDemand(message, context);
            case 3 -> new SnActivatePdpContextReject(message, context);
            case 4 -> new SnUnitData(message, context);
            case 5 -> new SnData(message, context);
            case 6 -> new SnDataTransmitRequest(message, context);
            case 7 -> new SnDataTransmitResponse(message, context);
            case 8 -> new SnEndOfData(message, context);
            case 9 -> new SnReconnect(message, context);
            case 10 -> uplink ? new SnPageResponse(message, context) : new SnPageRequest(message, context);
            case 11 -> new SnNotSupported(message, context);
            case 12 -> switch(message.getInt(4, 7))
            {
                case 0 -> new SnDataPriorityAcknowledgement(message, context);
                case 1 -> new SnDataPriorityInformation(message, context);
                case 2 -> new SnDataPriorityRequest(message, context);
                default -> null;
            };
            case 13 -> switch(message.getInt(4, 7))
            {
                case 0 -> new SnModifyPdpContextRequest(message, context);
                case 1 -> new SnModifyPdpContextResponse(message, context);
                case 3 -> new SnModifyPdpContextAvailability(message, context);
                case 4 -> new SnModifyPdpContextUsage(message, context);
                default -> null;
            };
            default -> null;
        };
    }
}
