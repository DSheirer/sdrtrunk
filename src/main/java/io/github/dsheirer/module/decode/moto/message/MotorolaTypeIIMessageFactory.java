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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.module.decode.moto.Bandplan;
import io.github.dsheirer.module.decode.moto.type.CallType;

/**
 * Message factory for creating Motorola Type II control channel messages from a queue of outbound signalling words
 * (OSW).
 *
 * A message is one, two or three words and nothing in a word gives the length of its message.  The factory identifies
 * the message from the command, the group flag and the address pattern of the first word and of the words that follow
 * it.  A word with a command that is a channel number of the band plan assigns that channel.
 *
 * The control channel sends a one word idle message when it has nothing else to send, and can send it in the middle
 * of another message.  The factory removes an idle word that separates the words of a message.
 *
 * The order of the tests is from OP25 tk_smartnet.py (boatbod/op25).
 */
public class MotorolaTypeIIMessageFactory
{
    /**
     * Words that the queue must hold before the first is processed: a three word message with two idle words inside
     * it.
     */
    public static final int WORDS_REQUIRED = 5;

    private static final int COMMAND_IDLE = 0x2F8;
    private static final int COMMAND_GROUP_BUSY_QUEUED = 0x300;
    private static final int COMMAND_PRIVATE_CALL_BUSY_QUEUED = 0x302;
    private static final int COMMAND_EMERGENCY_BUSY_QUEUED = 0x303;
    private static final int COMMAND_ANALOG = 0x308;
    private static final int COMMAND_DYNAMIC_REGROUP = 0x30A;
    private static final int COMMAND_EXTENDED_FUNCTION = 0x30B;
    private static final int COMMAND_STATUS = 0x30D;
    private static final int COMMAND_AFFILIATION = 0x310;
    private static final int COMMAND_PREDEFINED_MESSAGE = 0x311;
    private static final int COMMAND_CALL_ALERT = 0x319;
    private static final int COMMAND_CALL_ALERT_ACKNOWLEDGE = 0x31A;
    private static final int COMMAND_OMNILINK_TRESPASS = 0x31B;
    private static final int COMMAND_SYSTEM_INFORMATION = 0x320;
    private static final int COMMAND_DIGITAL = 0x321;
    private static final int COMMAND_DATE_TIME = 0x322;
    private static final int COMMAND_INTERCONNECT_REJECT = 0x324;
    private static final int COMMAND_SEND_AFFILIATION_REQUEST = 0x32A;
    private static final int COMMAND_SYSTEM_ID = 0x32B;
    private static final int COMMAND_ROAMING = 0x32C;
    private static final int COMMAND_EMERGENCY_PTT = 0x32E;
    private static final int COMMAND_PATCH = 0x340;
    private static final int COMMAND_DIAGNOSTIC = 0x3A0;
    private static final int COMMAND_NETWORK_STATUS = 0x3BF;
    private static final int COMMAND_SYSTEM_STATUS = 0x3C0;

    /**
     * Command value that matches no command, for the missed word marker
     */
    private static final int COMMAND_NONE = -1;

    /**
     * Address patterns
     */
    private static final int CONTROL_CHANNEL_BROADCAST_MASK = 0xFF00;
    private static final int CONTROL_CHANNEL_BROADCAST = 0x1F00;
    private static final int EXTENDED_FUNCTION_MASK = 0xFC00;
    private static final int EXTENDED_FUNCTION_CONTROL_CHANNEL = 0x2800;
    private static final int EXTENDED_FUNCTION_ALTERNATE_CONTROL_CHANNEL = 0x6000;
    private static final int EXTENDED_FUNCTION_CHANNEL_MASK = 0x3FF;

    /**
     * Creates the next message from the queue.  The words of the message, and any idle words, are removed from the
     * queue.  A first word that starts no known message is removed and discarded.
     * @param queue of words
     * @param bandplan to identify a command that is a channel number
     * @param timestamp for the message
     * @return message, or null when the queue holds too few words or the words removed are not a message
     */
    public static MotorolaTypeIIMessage create(OswQueue queue, Bandplan bandplan, long timestamp)
    {
        //A message is not assembled across a missed word, and no message starts with one
        queue.removeLeadingMissed();

        if(queue.size() < WORDS_REQUIRED)
        {
            return null;
        }

        OutboundSignallingWord first = queue.remove();
        int command = first.getCommand();

        if(bandplan.isChannel(command))
        {
            if(first.isGroup())
            {
                return new GroupUpdate(timestamp, first);
            }
            else if((first.getAddress() & CONTROL_CHANNEL_BROADCAST_MASK) == CONTROL_CHANNEL_BROADCAST)
            {
                return new ControlChannelBroadcast(timestamp, first);
            }

            return null;
        }

        switch(command)
        {
            case COMMAND_GROUP_BUSY_QUEUED:
                return first.isGroup() ? new GroupBusyQueued(timestamp, first) : null;
            case COMMAND_EMERGENCY_BUSY_QUEUED:
                return first.isGroup() ? new EmergencyBusyQueued(timestamp, first) : null;
            case COMMAND_ANALOG:
                return createAnalog(queue, bandplan, first, timestamp);
            case COMMAND_DIGITAL:
                return createDigital(queue, bandplan, first, timestamp);
            case COMMAND_INTERCONNECT_REJECT:
                return first.isGroup() ? null : new InterconnectReject(timestamp, first);
            case COMMAND_SEND_AFFILIATION_REQUEST:
                return first.isGroup() ? new SendAffiliationRequest(timestamp, first) : null;
            case COMMAND_SYSTEM_ID:
                return first.isGroup() ? null : new SystemId(timestamp, first);
            case COMMAND_ROAMING:
                return first.isGroup() ? null : new Roaming(timestamp, first);
            case COMMAND_DIAGNOSTIC:
                return first.isGroup() ? new Diagnostic(timestamp, first) : null;
            case COMMAND_NETWORK_STATUS:
                return new NetworkStatus(timestamp, first);
            case COMMAND_SYSTEM_STATUS:
                return new SystemStatus(timestamp, first);
            default:
                if(AutomaticMultipleSiteSelect.COMMAND_MINIMUM <= command &&
                    command <= AutomaticMultipleSiteSelect.COMMAND_MAXIMUM)
                {
                    return new AutomaticMultipleSiteSelect(timestamp, first);
                }

                //A command that the decoder doesn't know, or idle or a word that starts no known message
                return isUnknownCommand(command) ? new UnknownCommand(timestamp, first) : null;
        }
    }

    /**
     * Creates a message that starts with the analog command (0x308).  The second word identifies the message.
     * @param queue of words that follow the first word
     * @param bandplan to identify a command that is a channel number
     * @param first word, which has been removed from the queue
     * @param timestamp for the message
     * @return message or null
     */
    private static MotorolaTypeIIMessage createAnalog(OswQueue queue, Bandplan bandplan, OutboundSignallingWord first,
                                                      long timestamp)
    {
        OutboundSignallingWord second = queue.remove();
        boolean individuals = !first.isGroup() && !second.isGroup();
        boolean groups = first.isGroup() && second.isGroup();

        if(isChannel(second, bandplan))
        {
            if(!second.isGroup() && (second.getAddress() & CONTROL_CHANNEL_BROADCAST_MASK) == CONTROL_CHANNEL_BROADCAST)
            {
                return new ControlChannel(timestamp, first, second);
            }
            else if(second.getAddress() != 0)
            {
                if(first.getAddress() != 0)
                {
                    return second.isGroup() ? new AnalogGroupGrant(timestamp, first, second) :
                        new AnalogPrivateCall(timestamp, first, second);
                }
                else if(!second.isGroup())
                {
                    return new InterconnectCall(timestamp, first, second);
                }
            }
        }

        switch(getCommand(second))
        {
            case COMMAND_IDLE:
                //This is an idle message of two words, unless the word that follows continues a message.  Then the
                //idle word was inside that message and the first word is processed again with the word that follows.
                if(isAnalogContinuation(getCommand(queue.peek())))
                {
                    queue.addFirst(first);
                }
                return null;
            case COMMAND_GROUP_BUSY_QUEUED:
                if(second.isGroup())
                {
                    return new GroupBusyQueued(timestamp, first, second);
                }
                break;
            case COMMAND_PRIVATE_CALL_BUSY_QUEUED:
                if(!second.isGroup())
                {
                    return new PrivateCallBusyQueued(timestamp, first, second);
                }
                break;
            case COMMAND_EMERGENCY_BUSY_QUEUED:
                if(second.isGroup())
                {
                    return new EmergencyBusyQueued(timestamp, first, second);
                }
                break;
            case COMMAND_ANALOG:
                //When an idle word follows, the first word is an idle message of two words with the second word, the
                //start of another message, between them.
                if(getCommand(queue.peek()) == COMMAND_IDLE)
                {
                    queue.remove();
                    queue.addFirst(second);
                    return null;
                }
                break;
            case COMMAND_DYNAMIC_REGROUP:
                if(individuals)
                {
                    return new DynamicRegroup(timestamp, first, second);
                }
                break;
            case COMMAND_EXTENDED_FUNCTION:
                return createExtendedFunction(queue, bandplan, first, second, timestamp);
            case COMMAND_STATUS:
                if(individuals)
                {
                    return new Status(timestamp, first, second);
                }
                break;
            case COMMAND_AFFILIATION:
                if(individuals)
                {
                    return new Affiliation(timestamp, first, second);
                }
                break;
            case COMMAND_PREDEFINED_MESSAGE:
                if(individuals)
                {
                    return new PredefinedMessage(timestamp, first, second);
                }
                break;
            case PrivateCallRing.COMMAND_ENCRYPTED:
            case PrivateCallRing.COMMAND_CLEAR:
            case PrivateCallRing.COMMAND_ACKNOWLEDGE:
                if(individuals)
                {
                    return new PrivateCallRing(timestamp, first, second);
                }
                break;
            case COMMAND_CALL_ALERT:
                if(individuals)
                {
                    return new CallAlert(timestamp, first, second);
                }
                break;
            case COMMAND_CALL_ALERT_ACKNOWLEDGE:
                if(individuals)
                {
                    return new CallAlertAcknowledge(timestamp, first, second);
                }
                break;
            case COMMAND_OMNILINK_TRESPASS:
                if(individuals)
                {
                    return new OmniLinkTrespass(timestamp, first, second);
                }
                break;
            case COMMAND_SYSTEM_INFORMATION:
                return createSystemInformation(queue, first, second, timestamp);
            case COMMAND_DATE_TIME:
                if(groups)
                {
                    return new DateTime(timestamp, first, second);
                }
                break;
            case COMMAND_EMERGENCY_PTT:
                if(groups)
                {
                    return new EmergencyPushToTalk(timestamp, first, second);
                }
                break;
            case COMMAND_PATCH:
                if(groups && isPatchGroup(first.getAddress()))
                {
                    return new Patch(timestamp, first, second);
                }
                break;
            default:
                break;
        }

        //The first word starts no known message.  The second word may start one.
        queue.addFirst(second);
        return null;
    }

    /**
     * Creates a message that starts with the analog command (0x308) and has the extended function command (0x30B) in
     * the second word.
     * @param queue of words that follow the second word
     * @param bandplan to identify a command that is a channel number
     * @param first word, which has been removed from the queue
     * @param second word, which has been removed from the queue
     * @param timestamp for the message
     * @return message
     */
    private static MotorolaTypeIIMessage createExtendedFunction(OswQueue queue, Bandplan bandplan,
                                                                OutboundSignallingWord first,
                                                                OutboundSignallingWord second, long timestamp)
    {
        removeIdle(queue);
        OutboundSignallingWord third = queue.peek();
        int function = second.getAddress();
        boolean controlChannel = second.isGroup() && (function & EXTENDED_FUNCTION_MASK) == EXTENDED_FUNCTION_CONTROL_CHANNEL;

        if(controlChannel && isChannel(third, bandplan) && !third.isGroup() &&
            (third.getAddress() & CONTROL_CHANNEL_BROADCAST_MASK) == CONTROL_CHANNEL_BROADCAST &&
            (function & EXTENDED_FUNCTION_CHANNEL_MASK) == third.getCommand())
        {
            return new ControlChannel(timestamp, first, second, queue.remove());
        }
        else if(controlChannel)
        {
            return new ControlChannel(timestamp, first, second);
        }
        else if((function & EXTENDED_FUNCTION_MASK) == EXTENDED_FUNCTION_ALTERNATE_CONTROL_CHANNEL)
        {
            return new AlternateControlChannel(timestamp, first, second);
        }
        else if(second.isGroup())
        {
            if(function == PatchCancel.OPCODE && isPatchGroup(first.getAddress()))
            {
                return new PatchCancel(timestamp, first, second);
            }

            return new GroupExtendedFunction(timestamp, first, second);
        }
        else if(function == RadioCheck.OPCODE)
        {
            return new RadioCheck(timestamp, first, second);
        }
        else if(function == Deaffiliation.OPCODE)
        {
            return new Deaffiliation(timestamp, first, second);
        }
        else if(StatusAcknowledge.OPCODE_MINIMUM <= function && function <= StatusAcknowledge.OPCODE_MAXIMUM)
        {
            return new StatusAcknowledge(timestamp, first, second);
        }

        return new ExtendedFunction(timestamp, first, second);
    }

    /**
     * Creates a system information message, which starts with the analog command (0x308) and has the system
     * information command (0x320) in the second word.
     * @param queue of words that follow the second word
     * @param first word, which has been removed from the queue
     * @param second word, which has been removed from the queue
     * @param timestamp for the message
     * @return message, or null when the third word is not the third word of the message
     */
    private static MotorolaTypeIIMessage createSystemInformation(OswQueue queue, OutboundSignallingWord first,
                                                                 OutboundSignallingWord second, long timestamp)
    {
        removeIdle(queue);
        OutboundSignallingWord third = queue.peek();

        if(getCommand(third) == COMMAND_EXTENDED_FUNCTION &&
            (third.getAddress() & EXTENDED_FUNCTION_MASK) == EXTENDED_FUNCTION_ALTERNATE_CONTROL_CHANNEL)
        {
            return new SystemInformation(timestamp, first, second, queue.remove());
        }

        return null;
    }

    /**
     * Creates a message that starts with the digital command (0x321).  The second word identifies the message.
     * @param queue of words that follow the first word
     * @param bandplan to identify a command that is a channel number
     * @param first word, which has been removed from the queue
     * @param timestamp for the message
     * @return message or null
     */
    private static MotorolaTypeIIMessage createDigital(OswQueue queue, Bandplan bandplan, OutboundSignallingWord first,
                                                       long timestamp)
    {
        OutboundSignallingWord second = queue.remove();

        if(isChannel(second, bandplan) && second.getAddress() != 0)
        {
            if(second.isGroup() && first.isGroup())
            {
                return new DigitalGroupGrant(timestamp, first, second);
            }
            else if(!second.isGroup() && first.getAddress() != 0)
            {
                return new DigitalPrivateCall(timestamp, first, second);
            }
        }

        switch(getCommand(second))
        {
            case COMMAND_IDLE:
                //As for an analog message: an idle message of two words, or an idle word inside a ring message
                int next = getCommand(queue.peek());

                if(next == PrivateCallRing.COMMAND_CLEAR || next == PrivateCallRing.COMMAND_ACKNOWLEDGE)
                {
                    queue.addFirst(first);
                }
                return null;
            case PrivateCallRing.COMMAND_ENCRYPTED:
            case PrivateCallRing.COMMAND_CLEAR:
                if(!first.isGroup() && !second.isGroup())
                {
                    return new PrivateCallRing(timestamp, first, second);
                }
                break;
            default:
                break;
        }

        queue.addFirst(second);
        return null;
    }

    /**
     * Removes an idle word from the front of the queue: one that was sent between the last two words of a three word
     * message.
     */
    private static void removeIdle(OswQueue queue)
    {
        OutboundSignallingWord word = queue.peek();

        if(getCommand(word) == COMMAND_IDLE && !word.isGroup())
        {
            queue.remove();
        }
    }

    /**
     * Command of a word, or a value that matches no command for the missed word marker.
     */
    private static int getCommand(OutboundSignallingWord word)
    {
        return word.isValid() ? word.getCommand() : COMMAND_NONE;
    }

    /**
     * Indicates if the command of the word is a channel number.
     */
    private static boolean isChannel(OutboundSignallingWord word, Bandplan bandplan)
    {
        return word.isValid() && bandplan.isChannel(word.getCommand());
    }

    /**
     * Indicates if the talkgroup address has the status bits of a patch or multiselect group.
     */
    private static boolean isPatchGroup(int address)
    {
        CallType callType = CallType.fromAddress(address);
        return callType.isPatch() || callType.isMultiselect();
    }

    /**
     * Indicates if the command is in the command range above the channel numbers of every bandplan, and isn't a
     * command that the decoder knows, in any word of a message.
     */
    static boolean isUnknownCommand(int command)
    {
        if(command < COMMAND_IDLE || command > 0x3FF)
        {
            return false;
        }

        if(AutomaticMultipleSiteSelect.COMMAND_MINIMUM <= command && command <= AutomaticMultipleSiteSelect.COMMAND_MAXIMUM)
        {
            return false;
        }

        return switch(command)
        {
            case COMMAND_IDLE, COMMAND_GROUP_BUSY_QUEUED, COMMAND_PRIVATE_CALL_BUSY_QUEUED,
                 COMMAND_EMERGENCY_BUSY_QUEUED, COMMAND_ANALOG, COMMAND_DYNAMIC_REGROUP, COMMAND_EXTENDED_FUNCTION,
                 COMMAND_STATUS, COMMAND_AFFILIATION, COMMAND_PREDEFINED_MESSAGE, COMMAND_CALL_ALERT,
                 COMMAND_CALL_ALERT_ACKNOWLEDGE, COMMAND_OMNILINK_TRESPASS, COMMAND_SYSTEM_INFORMATION,
                 COMMAND_DIGITAL, COMMAND_DATE_TIME, COMMAND_INTERCONNECT_REJECT, COMMAND_SEND_AFFILIATION_REQUEST,
                 COMMAND_SYSTEM_ID, COMMAND_ROAMING, COMMAND_EMERGENCY_PTT, COMMAND_PATCH, COMMAND_DIAGNOSTIC,
                 COMMAND_NETWORK_STATUS, COMMAND_SYSTEM_STATUS, PrivateCallRing.COMMAND_ENCRYPTED,
                 PrivateCallRing.COMMAND_CLEAR, PrivateCallRing.COMMAND_ACKNOWLEDGE -> false;
            default -> true;
        };
    }

    /**
     * Indicates if the command is one that continues a message that started with the analog command (0x308).
     */
    private static boolean isAnalogContinuation(int command)
    {
        switch(command)
        {
            case COMMAND_DYNAMIC_REGROUP:
            case COMMAND_EXTENDED_FUNCTION:
            case COMMAND_STATUS:
            case COMMAND_AFFILIATION:
            case COMMAND_PREDEFINED_MESSAGE:
            case PrivateCallRing.COMMAND_CLEAR:
            case PrivateCallRing.COMMAND_ACKNOWLEDGE:
            case COMMAND_CALL_ALERT:
            case COMMAND_CALL_ALERT_ACKNOWLEDGE:
            case COMMAND_SYSTEM_INFORMATION:
            case COMMAND_DATE_TIME:
            case COMMAND_EMERGENCY_PTT:
            case COMMAND_PATCH:
                return true;
            default:
                return false;
        }
    }
}
