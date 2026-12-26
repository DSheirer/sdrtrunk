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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.ysf.identifier.YSFCallsignIdentifier;
import io.github.dsheirer.module.decode.ysf.identifier.YSFDigitalGroupIdentifier;
import io.github.dsheirer.module.decode.ysf.message.DataType;
import io.github.dsheirer.module.decode.ysf.message.FrameIndicator;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData1;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData2;
import io.github.dsheirer.module.decode.ysf.message.callsign.Destination;
import io.github.dsheirer.module.decode.ysf.message.callsign.Downlink;
import io.github.dsheirer.module.decode.ysf.message.callsign.Remarks34;
import io.github.dsheirer.module.decode.ysf.message.callsign.Source;
import io.github.dsheirer.module.decode.ysf.message.data.GPSPosition;
import io.github.dsheirer.protocol.Protocol;
import java.util.Set;
import java.util.TreeSet;

/**
 * YSF conventional (repeater or simplex) decoder state.  Tracks each transmission as a call event from the header or
 * first communications frame through the terminator, with the source callsign (FROM) and the Digital Group ID (TO),
 * and produces a plottable GPS event for each position reported during a call.
 */
public class YSFDecoderState extends DecoderState
{
    private final Set<String> mCallsignsHeard = new TreeSet<>();
    private final Set<String> mRepeatersHeard = new TreeSet<>();
    private final Set<Integer> mDigitalGroupIdsHeard = new TreeSet<>();
    private DecodeEvent mCurrentCallEvent;
    private DataType mCurrentDataType;
    private String mCurrentDownlink;
    private String mCurrentRadioId;
    private boolean mCurrentVoIP;
    private GPSPosition mLastGPSPosition;

    /**
     * Constructs an instance
     */
    public YSFDecoderState()
    {
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.YSF;
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(!(message instanceof YSFMessage ysf))
        {
            return;
        }

        FrameInformation fich = ysf.getFrameInformation();

        if(fich == null || !fich.isValid())
        {
            return;
        }

        switch(fich.getFrameIndicator())
        {
            case HEADER, COMMUNICATION ->
            {
                if(ysf.isValid())
                {
                    processCallsign(ysf);
                }

                updateCall(fich, ysf.getTimestamp());

                if(ysf instanceof GPSPosition gps && gps.isValid() && gps.isPositionValid())
                {
                    processGPS(gps);
                }
            }
            case TERMINATOR ->
            {
                if(ysf.isValid())
                {
                    processCallsign(ysf);
                }

                //Header and terminator frames carry the same callsign data, so only end the call once.
                if(mCurrentCallEvent != null)
                {
                    endCall(ysf.getTimestamp());
                    broadcast(new DecoderStateEvent(this, Event.END, State.IDLE));
                }
            }
            default ->
            {
                //Test frames don't carry call content
            }
        }
    }

    /**
     * Updates the identifiers and details from callsign data messages.
     */
    private void processCallsign(YSFMessage message)
    {
        YSFCallsignIdentifier source = null;
        YSFCallsignIdentifier destination = null;

        if(message instanceof CallsignData1 csd1)
        {
            source = csd1.getSource();
            destination = csd1.getDestination();

            if(csd1.hasRadioIds())
            {
                mCurrentRadioId = csd1.getSourceRadioId();
            }
        }
        else if(message instanceof Source sourceMessage)
        {
            source = sourceMessage.getSource();
        }
        else if(message instanceof Destination destinationMessage)
        {
            destination = destinationMessage.getDestination();

            if(destinationMessage.hasRadioIds())
            {
                mCurrentRadioId = destinationMessage.getSourceRadioId();
            }
        }
        else if(message instanceof CallsignData2 csd2)
        {
            setDownlink(csd2.getDownlinkCallsign());
        }
        else if(message instanceof Downlink downlink)
        {
            setDownlink(downlink.getDownlinkCallsign());
        }
        else if(message instanceof Remarks34 remarks34 && !remarks34.getSourceRadioId().isEmpty())
        {
            mCurrentRadioId = remarks34.getSourceRadioId();
        }

        if(source != null && source.isValid())
        {
            getIdentifierCollection().update(source);
            mCallsignsHeard.add(source.getValue());
        }

        if(destination != null && destination.isValid())
        {
            getIdentifierCollection().update(destination);
        }
    }

    /**
     * Sets the downlink (repeater) callsign
     */
    private void setDownlink(String downlink)
    {
        if(downlink != null && !downlink.isEmpty() && !YSFMessage.isAllStations(downlink))
        {
            mCurrentDownlink = downlink;
            mRepeatersHeard.add(downlink);
        }
    }

    /**
     * Starts or continues the call event for the transmission.
     */
    private void updateCall(FrameInformation fich, long timestamp)
    {
        //A new transmission can follow without a terminator (ie terminator not received).  The digital group ID
        //changing ends the previous call.
        YSFDigitalGroupIdentifier digitalGroup = YSFDigitalGroupIdentifier.createTo(fich.getDigitalGroupId());

        if(mCurrentCallEvent != null && !digitalGroup.equals(getIdentifierCollection()
            .getIdentifier(IdentifierClass.USER, Form.TALKGROUP, Role.TO)))
        {
            endCall(timestamp);
        }

        getIdentifierCollection().update(digitalGroup);
        mDigitalGroupIdsHeard.add(fich.getDigitalGroupId());
        mCurrentVoIP = fich.isVoIP();

        //The voice full rate sub header frame and header frames don't identify the transmission data type (voice or
        //data), so keep the previous data type for the details.
        if(fich.getFrameIndicator() == FrameIndicator.COMMUNICATION)
        {
            mCurrentDataType = fich.getDataType();
        }

        boolean data = mCurrentDataType == DataType.DATA_FULL_RATE;

        if(mCurrentCallEvent == null)
        {
            mCurrentCallEvent = DecodeEvent.builder(data ? DecodeEventType.DATA_CALL : DecodeEventType.CALL, timestamp)
                .channel(getCurrentChannel())
                .identifiers(getIdentifierCollection().copyOf())
                .protocol(Protocol.YSF)
                .details(getDetails())
                .build();
        }
        else
        {
            mCurrentCallEvent.setDecodeEventType(data ? DecodeEventType.DATA_CALL : DecodeEventType.CALL);
            mCurrentCallEvent.setIdentifierCollection(getIdentifierCollection().copyOf());
            mCurrentCallEvent.setDetails(getDetails());
            mCurrentCallEvent.update(timestamp);
        }

        broadcast(mCurrentCallEvent);
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, data ? State.DATA : State.CALL));
    }

    /**
     * Details for the current call event.
     */
    private String getDetails()
    {
        StringBuilder sb = new StringBuilder();

        if(mCurrentDataType != null)
        {
            sb.append(switch(mCurrentDataType)
            {
                case VD_MODE_1 -> "VOICE+DATA MODE 1";
                case VD_MODE_2 -> "VOICE+DATA MODE 2 (DN)";
                case DATA_FULL_RATE -> "DATA FULL RATE";
                case VOICE_FULL_RATE -> "VOICE FULL RATE (VW)";
            });
        }

        if(mCurrentDownlink != null)
        {
            sb.append(sb.isEmpty() ? "" : " ").append("REPEATER:").append(mCurrentDownlink);
        }

        if(mCurrentRadioId != null && !mCurrentRadioId.isEmpty())
        {
            sb.append(sb.isEmpty() ? "" : " ").append("RADIO ID:").append(mCurrentRadioId);
        }

        if(mCurrentVoIP)
        {
            sb.append(sb.isEmpty() ? "" : " ").append("VOIP (WIRES-X)");
        }

        return sb.toString();
    }

    /**
     * Creates a plottable GPS event, once per position per call.
     */
    private void processGPS(GPSPosition gps)
    {
        if(mLastGPSPosition != null && mLastGPSPosition.getLatitude() == gps.getLatitude() &&
            mLastGPSPosition.getLongitude() == gps.getLongitude())
        {
            return;
        }

        mLastGPSPosition = gps;

        PlottableDecodeEvent event = PlottableDecodeEvent.plottableBuilder(DecodeEventType.GPS, gps.getTimestamp())
            .channel(getCurrentChannel())
            .identifiers(getIdentifierCollection().copyOf())
            .protocol(Protocol.YSF)
            .details(gps.getLocationFormatted() + " HDG:" + gps.getHeading() + " SPD:" + gps.getSpeedKnots() +
                " KTS RADIO:" + gps.getRadioModel())
            .location(gps.getLocation())
            .heading(gps.getHeading())
            .speed(gps.getSpeed())
            .build();
        broadcast(event);
    }

    /**
     * Ends the current call event and clears the call identifiers.
     */
    private void endCall(long timestamp)
    {
        if(mCurrentCallEvent != null)
        {
            mCurrentCallEvent.end(timestamp);
            broadcast(mCurrentCallEvent);
            mCurrentCallEvent = null;
        }

        getIdentifierCollection().remove(IdentifierClass.USER);
        mCurrentDataType = null;
        mCurrentDownlink = null;
        mCurrentRadioId = null;
        mCurrentVoIP = false;
        mLastGPSPosition = null;
    }

    @Override
    public void reset()
    {
        super.reset();
        mCallsignsHeard.clear();
        mRepeatersHeard.clear();
        mDigitalGroupIdsHeard.clear();
        resetState();
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        endCall(System.currentTimeMillis());
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
        if(event.getEvent() == Event.REQUEST_RESET)
        {
            resetState();
        }
    }

    @Override
    public String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("Yaesu System Fusion (YSF)");
        summary.section("Repeaters");
        summary.text(mRepeatersHeard.isEmpty() ? "None" : String.join(", ", mRepeatersHeard));
        summary.section("Digital Group IDs");
        summary.text(mDigitalGroupIdsHeard.isEmpty() ? "None" : mDigitalGroupIdsHeard.toString());
        summary.section("Callsigns");

        for(String callsign : mCallsignsHeard)
        {
            summary.text(callsign);
        }

        return summary.toString();
    }
}
