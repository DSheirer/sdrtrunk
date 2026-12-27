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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.edacs.EDACSDecoder;
import io.github.dsheirer.module.decode.edacs.message.EDACSControlMessage;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
import io.github.dsheirer.module.decode.edacs.message.IVoiceChannelGrant;
import io.github.dsheirer.module.decode.edacs.message.ea.Login;
import io.github.dsheirer.module.decode.edacs.message.ea.SiteId;
import io.github.dsheirer.module.decode.edacs.message.ea.SystemInformation;
import io.github.dsheirer.module.decode.edacs.message.ea.TDMAGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.UnknownMessage;
import io.github.dsheirer.module.decode.edacs.message.standard.StandardAdjacentSite;
import io.github.dsheirer.module.decode.edacs.message.standard.StandardCancelDynamicRegroup;
import io.github.dsheirer.module.decode.edacs.message.standard.StandardLogin;
import io.github.dsheirer.module.decode.edacs.message.standard.StandardSiteId;
import io.github.dsheirer.module.decode.edacs.message.standard.StandardUnknownMessage;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * EDACS control channel candidate for one signal rate, which also identifies the addressing (Extended Addressing,
 * Standard or Networked) and EDACS Security Key (ESK) use.
 *
 * Every flavor has the same framing and parity check, so a decoder with any settings receives the frames of all of them.
 * Some message type values mean different things in each flavor, so one message doesn't show the flavor.  Each frame is
 * read as each combination of addressing and ESK.  The reading counts for the combination when it has a known message
 * type and plausible field values.  The combination has to have a site identification message as well, which every site
 * repeats.  The combination with the most plausible messages is the flavor, once it leads those with the other addressing
 * by enough messages.  Until then the addressing isn't reported.
 */
public class EDACSCandidate extends BasebandCandidate
{
    private static final double CONFIDENCE_COUNT = 30;

    /**
     * Least number of messages, and share of all messages, that the best reading leads by to identify the addressing
     */
    private static final int MINIMUM_LEAD = 5;
    private static final double MINIMUM_LEAD_SHARE = 0.05;

    /**
     * Least number of adjacent site messages that show a Networked site
     */
    private static final int MINIMUM_ADJACENT_SITES = 3;

    /**
     * Bits of an Extended Addressing site ID and system information message that carry no field, and that are 0 in the
     * messages captured from a live system
     */
    private static final int[] SITE_ID_UNUSED_BITS = {11, 12};
    private static final int[] SYSTEM_INFORMATION_UNUSED_BITS = {9, 10, 11};

    private final SignalRate mSignalRate;
    private final List<Reading> mReadings = new ArrayList<>();
    private int mMessageCount;

    /**
     * Constructs an instance
     * @param signalRate of the control channel
     */
    public EDACSCandidate(SignalRate signalRate)
    {
        super(new EDACSFlavor(signalRate, null, false, false).getName(), CONFIDENCE_COUNT,
            () -> new EDACSDecoder(Addressing.EXTENDED, signalRate, false), null);
        mSignalRate = signalRate;

        for(Addressing addressing : Addressing.values())
        {
            mReadings.add(new Reading(addressing, false));
            mReadings.add(new Reading(addressing, true));
        }
    }

    @Override
    protected void receiveMessage(IMessage message)
    {
        if(message instanceof EDACSControlMessage control && control.isValid())
        {
            mMessageCount++;
            CorrectedBinaryMessage frame = createFrame(control);

            for(Reading reading : mReadings)
            {
                reading.receive(frame, control.getTimestamp());
            }
        }
    }

    /**
     * Creates the frame of a message, with its three copies of each word, from the two words that the message holds.
     * The decoder doesn't use ESK, so the words are as they were received.
     */
    private static CorrectedBinaryMessage createFrame(EDACSControlMessage message)
    {
        CorrectedBinaryMessage words = message.getMessage();
        CorrectedBinaryMessage frame = new CorrectedBinaryMessage(EDACSControlMessage.FRAME_LENGTH);
        int wordLength = EDACSControlMessage.FRAME_LENGTH / 6;

        for(int x = 0; x < EDACSControlMessage.FRAME_LENGTH; x++)
        {
            int word = x / (wordLength * 3);
            int copy = (x / wordLength) % 3;

            //The second copy is inverted
            if(words.get(word * wordLength + x % wordLength) != (copy == 1))
            {
                frame.set(x);
            }
        }

        return frame;
    }

    /**
     * Reading with the most weight
     */
    private Reading getBest()
    {
        Reading best = mReadings.getFirst();

        for(Reading reading : mReadings)
        {
            if(reading.getWeight() > best.getWeight())
            {
                best = reading;
            }
        }

        return best;
    }

    /**
     * Flavor that the messages show so far
     */
    EDACSFlavor getFlavor()
    {
        Reading best = getBest();
        int other = 0;

        for(Reading reading : mReadings)
        {
            if(reading.mAddressing != best.mAddressing)
            {
                other = Math.max(other, reading.getWeight());
            }
        }

        boolean identified = isIdentified(best, other);
        return new EDACSFlavor(mSignalRate, identified ? best.mAddressing : null,
            identified && best.mAdjacentSites >= MINIMUM_ADJACENT_SITES, best.mEsk);
    }

    /**
     * Indicates if the best reading leads the readings with the other addressing by enough to be the flavor.
     */
    private boolean isIdentified(Reading best, int other)
    {
        return best.mSiteIdentified && best.getWeight() - other >=
            Math.max(MINIMUM_LEAD, MINIMUM_LEAD_SHARE * mMessageCount);
    }

    @Override
    public double getScore()
    {
        int valid = getBest().mPlausible;
        return getScore(valid, mMessageCount - valid);
    }

    @Override
    public CandidateResult getResult()
    {
        CandidateResult result = super.getResult();
        Reading best = getBest();
        EDACSFlavor flavor = getFlavor();
        ProtocolDetails details = new ProtocolDetails(null);

        if(best.mPlausible > 0)
        {
            //The two addressings have the site in different bits of the message
            if(flavor.addressing() != null)
            {
                details = best.mDetails;
            }

            if(details.getDetailValues().get(ProtocolDetails.CHANNEL_TYPE) == null && best.mSiteIdentified)
            {
                details.add(ProtocolDetails.CHANNEL_TYPE, "Control");
            }
        }

        List<String> lines = details.getDetails();
        return new CandidateResult(flavor.getName(), result.group(), getScore(), best.mPlausible,
            mMessageCount - best.mPlausible, lines.isEmpty() ? null :
            lines.stream().collect(Collectors.joining(" \u00B7 ")), result.status(), details.getDetailValues(),
            best.mDetails.getOpcodes());
    }

    /**
     * Reads the frames as one combination of addressing and ESK, and counts the plausible messages.
     */
    private static class Reading
    {
        private final Addressing mAddressing;
        private final boolean mEsk;
        private final ProtocolDetails mDetails = new ProtocolDetails(null);
        private int mPlausible;
        private int mAdjacentSites;
        private int mRepeatedSiteIds;
        private boolean mSiteIdentified;

        private Reading(Addressing addressing, boolean esk)
        {
            mAddressing = addressing;
            mEsk = esk;
        }

        /**
         * Weight of the reading: its count of plausible messages, adjusted for site ID messages.  The most common message
         * of an ESK site, its site ID, is a plausible Standard group call without ESK.  So a reading that hasn't found
         * a site ID counts for half.  A call from some radio IDs is also a plausible site ID when it's read with the
         * wrong ESK setting, but a site ID is one word that is sent twice and a call is two different words.  So a site ID
         * with matching words counts twice.
         */
        private int getWeight()
        {
            return mSiteIdentified ? mPlausible + mRepeatedSiteIds : mPlausible / 2;
        }

        private void receive(CorrectedBinaryMessage frame, long timestamp)
        {
            EDACSControlMessage message = EDACSMessageFactory.create(frame, mAddressing, mEsk, timestamp);
            OpcodeInventory.edacs(message, mDetails);

            if(!isPlausible(message))
            {
                return;
            }

            mPlausible++;

            if((message instanceof SiteId || message instanceof StandardSiteId) && isRepeated(message))
            {
                mRepeatedSiteIds++;
            }

            if(message instanceof SiteId siteId)
            {
                mSiteIdentified = true;
                mDetails.add("Area", String.valueOf(siteId.getArea()));
                mDetails.add("Site", String.valueOf(siteId.getSite()));
            }
            else if(message instanceof StandardSiteId siteId)
            {
                mSiteIdentified = true;
                mDetails.add("Site", String.valueOf(siteId.getSite()));
            }
            else if(message instanceof StandardAdjacentSite adjacentSite && adjacentSite.getSite() != 0)
            {
                mAdjacentSites++;
            }
        }

        /**
         * Indicates if a message has a known type and field values that a site sends.
         */
        private static boolean isPlausible(EDACSControlMessage message)
        {
            return switch(message)
            {
                case UnknownMessage unknown -> false;
                case StandardUnknownMessage unknown -> false;
                //Never seen on a live system, by DSD-FME
                case TDMAGroupCall call -> false;
                case SiteId siteId -> isClear(message, SITE_ID_UNUSED_BITS);
                case SystemInformation information -> isClear(message, SYSTEM_INFORMATION_UNUSED_BITS);
                case Login login -> login.getSource().getValue() != 0;
                case StandardSiteId siteId -> EDACSControlMessage.isChannel(siteId.getControlChannelLcn());
                case StandardAdjacentSite site -> site.getSite() == 0 ||
                    EDACSControlMessage.isChannel(site.getControlChannelLcn());
                case StandardLogin login -> login.getSource().getValue() != 0;
                //A rare command, and what the system information that an Extended Addressing site repeats reads as
                case StandardCancelDynamicRegroup cancel -> false;
                case IVoiceChannelGrant grant -> grant.getLcn() != 0;
                default -> true;
            };
        }

        /**
         * Indicates if both words of a message are the same.
         */
        private static boolean isRepeated(EDACSControlMessage message)
        {
            int wordLength = EDACSControlMessage.FRAME_LENGTH / 6;

            for(int x = 0; x < wordLength; x++)
            {
                if(message.getMessage().get(x) != message.getMessage().get(wordLength + x))
                {
                    return false;
                }
            }

            return true;
        }

        private static boolean isClear(EDACSControlMessage message, int[] bits)
        {
            for(int bit : bits)
            {
                if(message.getMessage().get(bit))
                {
                    return false;
                }
            }

            return true;
        }
    }
}
