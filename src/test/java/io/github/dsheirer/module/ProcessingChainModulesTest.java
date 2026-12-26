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

package io.github.dsheirer.module;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that the list of modules of a processing chain can be iterated while modules are added to or removed from the
 * chain, as happens when the user interface reads the modules of a channel that is starting or being torn down.  The
 * change is made from inside the iteration so that the overlap happens on every run.
 */
class ProcessingChainModulesTest
{
    private ProcessingChain mProcessingChain;
    private Module mModule;

    @BeforeEach
    void createProcessingChain()
    {
        Channel channel = new Channel("T-Test", Channel.ChannelType.TRAFFIC);
        channel.setDecodeConfiguration(new DecodeConfigNBFM());
        mProcessingChain = new ProcessingChain(channel, new AliasModel());
        mModule = new TestModule();
    }

    @Test
    void moduleAddedWhileModulesAreIterated()
    {
        List<Module> modules = mProcessingChain.getModules();

        for(Module module : modules)
        {
            if(!mProcessingChain.getModules().contains(mModule))
            {
                mProcessingChain.addModule(mModule);
            }
        }

        assertFalse(modules.contains(mModule));
        assertTrue(mProcessingChain.getModules().contains(mModule));
    }

    @Test
    void moduleRemovedWhileModulesAreIterated()
    {
        mProcessingChain.addModule(mModule);
        List<Module> modules = mProcessingChain.getModules();

        for(Module module : modules)
        {
            if(mProcessingChain.getModules().contains(mModule))
            {
                mProcessingChain.removeModule(mModule);
            }
        }

        assertTrue(modules.contains(mModule));
        assertFalse(mProcessingChain.getModules().contains(mModule));
    }

    private static class TestModule extends Module
    {
        @Override
        public void reset()
        {
        }

        @Override
        public void start()
        {
        }

        @Override
        public void stop()
        {
        }
    }
}
