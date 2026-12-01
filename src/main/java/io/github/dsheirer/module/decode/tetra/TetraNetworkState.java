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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.tetra.message.mac.ChannelAllocation;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSysinfo;
import io.github.dsheirer.module.decode.tetra.message.mle.DNetworkBroadcast;
import io.github.dsheirer.module.decode.tetra.message.mle.NeighbourCell;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Network configuration and call tracking shared by the four timeslot decoder states of a channel.  The control channel
 * shares it with its traffic channels, which resolve the calls on their timeslots from the traffic usage markers.
 */
public class TetraNetworkState
{
    //Calls without activity for this period are discarded
    private static final long CALL_EXPIRATION_MILLIS = 60_000;
    private static final int MAX_TRACKED_IDENTIFIERS = 1000;

    private MacSync mSync;
    private MacSysinfo mSysinfo;
    private final Map<Integer,NeighbourCell> mNeighbours = new TreeMap<>();
    private final Map<Integer,TetraCall> mCalls = new TreeMap<>();
    private final Map<Integer,TetraCall> mUsageMarkers = new TreeMap<>();
    private final TreeSet<Integer> mGroups = new TreeSet<>();
    private final TreeSet<Integer> mRadios = new TreeSet<>();

    public synchronized void update(MacSync sync)
    {
        mSync = sync;
    }

    public synchronized void update(MacSysinfo sysinfo)
    {
        mSysinfo = sysinfo;
    }

    public synchronized void update(DNetworkBroadcast broadcast)
    {
        broadcast.getNeighbourCells().forEach(cell -> mNeighbours.put(cell.cellIdentifier(), cell));
    }

    /**
     * Mobile country code of the current cell, or zero
     */
    public synchronized int getMcc()
    {
        return mSync != null ? mSync.getMleSync().getMcc() : 0;
    }

    public synchronized int getMnc()
    {
        return mSync != null ? mSync.getMleSync().getMnc() : 0;
    }

    /**
     * Location area of the current cell, or -1 if unknown
     */
    public synchronized int getLocationArea()
    {
        return mSysinfo != null ? mSysinfo.getMleSysinfo().getLocationArea() : -1;
    }

    /**
     * Main carrier number of the current cell, or -1 if unknown
     */
    public synchronized int getMainCarrier()
    {
        return mSysinfo != null ? mSysinfo.getMainCarrier() : -1;
    }

    /**
     * Carrier of a channel allocation.  The frequency is calculated from the extended carrier numbering of the
     * allocation when present, otherwise from the frequency band and offset of the current cell.
     * @param allocation to resolve
     * @return carrier, with a zero frequency when the frequency band of the cell isn't known yet
     */
    public synchronized TetraChannel getChannel(ChannelAllocation allocation)
    {
        int carrier = allocation.getCarrierNumber();

        if(allocation.hasExtendedCarrierNumbering())
        {
            return new TetraChannel(carrier, MacSysinfo.getDownlinkFrequency(allocation.getFrequencyBand(), carrier,
                allocation.getOffset()));
        }

        if(mSysinfo != null)
        {
            return new TetraChannel(carrier, MacSysinfo.getDownlinkFrequency(mSysinfo.getFrequencyBand(), carrier,
                mSysinfo.getOffset()));
        }

        return new TetraChannel(carrier, 0);
    }

    public synchronized void addGroup(int gssi)
    {
        if(gssi > 0 && mGroups.size() < MAX_TRACKED_IDENTIFIERS)
        {
            mGroups.add(gssi);
        }
    }

    public synchronized void addRadio(int issi)
    {
        if(issi > 0 && mRadios.size() < MAX_TRACKED_IDENTIFIERS)
        {
            mRadios.add(issi);
        }
    }

    public synchronized boolean isKnownGroup(int ssi)
    {
        return mGroups.contains(ssi);
    }

    /**
     * Call for the call identifier, creating it if necessary
     */
    public synchronized TetraCall getCall(int callIdentifier, long timestamp)
    {
        expire(timestamp);
        TetraCall call = mCalls.computeIfAbsent(callIdentifier, key ->
        {
            TetraCall created = new TetraCall(timestamp);
            created.setCallIdentifier(callIdentifier);
            return created;
        });
        call.touch(timestamp);
        return call;
    }

    /**
     * Associates a usage marker with a call.  The usage marker in the access assignment of a traffic slot identifies
     * the call that is using the slot.
     */
    public synchronized void setUsageMarker(int usageMarker, TetraCall call)
    {
        call.setUsageMarker(usageMarker);
        mUsageMarkers.put(usageMarker, call);
    }

    /**
     * Call that was assigned the usage marker, or null
     */
    public synchronized TetraCall getCallForUsageMarker(int usageMarker)
    {
        return mUsageMarkers.get(usageMarker);
    }

    public synchronized void removeCall(int callIdentifier)
    {
        TetraCall call = mCalls.remove(callIdentifier);

        if(call != null)
        {
            mUsageMarkers.values().removeIf(value -> value == call);
        }
    }

    private void expire(long timestamp)
    {
        Iterator<TetraCall> it = mCalls.values().iterator();

        while(it.hasNext())
        {
            TetraCall call = it.next();

            if(timestamp - call.getLastActivity() > CALL_EXPIRATION_MILLIS)
            {
                it.remove();
                mUsageMarkers.values().removeIf(value -> value == call);
            }
        }
    }

    public synchronized void reset()
    {
        mCalls.clear();
        mUsageMarkers.clear();
    }

    public synchronized String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("TETRA");
        summary.section("Network");

        if(mSync != null)
        {
            summary.field("MCC", mSync.getMleSync().getMcc());
            summary.field("MNC", mSync.getMleSync().getMnc());
            summary.field("Colour Code", mSync.getColourCode());
        }
        else
        {
            summary.text(ActivitySummary.UNKNOWN);
        }

        if(mSysinfo != null)
        {
            summary.section("Current Cell");
            summary.field("Location Area", mSysinfo.getMleSysinfo().getLocationArea());
            summary.field("Main Carrier", mSysinfo.getMainCarrier());
            summary.field("Main Carrier Downlink", ActivitySummary.mhz(mSysinfo.getDownlinkFrequency()));
            summary.field("Services",
                String.join(", ", mSysinfo.getMleSysinfo().getBsServiceDetails().getServices()));
        }

        summary.section("Neighbour Cells");

        if(mNeighbours.isEmpty())
        {
            summary.text(ActivitySummary.NONE);
        }
        else
        {
            ActivitySummary.Table table = summary.table("Cell", "Main Carrier", "LA", "Load");
            mNeighbours.values().forEach(cell -> table.row(cell.cellIdentifier(), cell.mainCarrier(),
                cell.locationArea() >= 0 ? cell.locationArea() : "", cell.cellLoad()));
        }

        summary.section("Talkgroups");
        summary.text(mGroups.isEmpty() ? ActivitySummary.NONE : mGroups.toString());
        summary.section("Radios");
        summary.text(mRadios.isEmpty() ? ActivitySummary.NONE : mRadios.toString());
        return summary.toString();
    }
}
