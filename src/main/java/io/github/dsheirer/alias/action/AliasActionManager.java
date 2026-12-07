/*
 *
 *  * ******************************************************************************
 *  * Copyright (C) 2014-2020 Dennis Sheirer
 *  *
 *  * This program is free software: you can redistribute it and/or modify
 *  * it under the terms of the GNU General Public License as published by
 *  * the Free Software Foundation, either version 3 of the License, or
 *  * (at your option) any later version.
 *  *
 *  * This program is distributed in the hope that it will be useful,
 *  * but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  * GNU General Public License for more details.
 *  *
 *  * You should have received a copy of the GNU General Public License
 *  * along with this program.  If not, see <http://www.gnu.org/licenses/>
 *  * *****************************************************************************
 *
 *
 */
package io.github.dsheirer.alias.action;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.identifier.ITimeslotIdentifier;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageListener;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.decode.dmr.channel.DMRChannel;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.motorola.ConnectPlusDataChannelGrant;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.motorola.ConnectPlusVoiceChannelUser;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.standard.grant.ChannelGrant;
import io.github.dsheirer.sample.Listener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Manages all alias action events.  Each received message is interrogated for any identifiers that may be aliasable
 * and have associated alias actions.
 *
 * Each alias action is executed and provided a copy of the source message so that the contents of the message can be
 * used as part of the action.
 */
public class AliasActionManager extends Module implements IMessageListener, Listener<IMessage>
{
    private final static Logger mLog = LoggerFactory.getLogger(AliasActionManager.class);
    private AliasList mAliasList;

    public AliasActionManager(AliasList aliasList)
    {
        mAliasList = aliasList;
    }

    @Override
    public void receive(IMessage message)
    {
        if(mAliasList != null && message.isValid())
        {
            List<Identifier> identifiers = message.getIdentifiers();

            int timeslot = getAliasTimeslot(message);

            for(Identifier identifier: identifiers)
            {
                //Tag DMR talkgroups with the call's timeslot so that aliases limited to a timeslot match
                List<Alias> aliases = mAliasList.getAliases(ITimeslotIdentifier.tag(identifier, timeslot));

                for(Alias alias: aliases)
                {
                    if(alias != null && alias.hasActions())
                    {
                        for(AliasAction action: alias.getAliasActions())
                        {
                            action.execute(alias, message);
                        }
                    }
                }
            }
        }
    }

    @Override
    public void reset()
    {
        //No actions needed
    }

    @Override
    public void start()
    {
        //No actions needed
    }

    @Override
    public void stop()
    {
        //No actions neeeded
    }

    /**
     * IMessageListener interface ... delegates to this class implementation of Listener<Message>
     */
    @Override
    public Listener<IMessage> getMessageListener()
    {
        return this;
    }

    /**
     * Timeslot of the call that the message's talkgroups belong to, for matching aliases limited to a timeslot.  A DMR
     * CSBK is sent on the control channel's timeslot: a channel grant's talkgroup belongs to the granted channel's
     * timeslot, and the other CSBKs aren't tied to a call timeslot, so they match only aliases for any timeslot.
     * @param message with identifiers
     * @return timeslot, or 0 for any timeslot
     */
    private static int getAliasTimeslot(IMessage message)
    {
        if(message instanceof CSBKMessage)
        {
            DMRChannel channel = null;

            if(message instanceof ChannelGrant grant)
            {
                channel = grant.getChannel();
            }
            else if(message instanceof ConnectPlusDataChannelGrant grant)
            {
                channel = grant.getChannel();
            }
            else if(message instanceof ConnectPlusVoiceChannelUser user)
            {
                channel = user.getChannel();
            }

            return channel != null ? channel.getTimeslot() : 0;
        }

        return message.getTimeslot();
    }
}
