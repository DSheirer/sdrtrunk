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

package io.github.dsheirer.dsp.gpu;

import java.net.URL;
import java.net.URLClassLoader;

/**
 * Class loader for the user's TornadoVM SDK jars and the sdrtrunk classes that use TornadoVM.
 *
 * TornadoVM finds its runtime with Class.forName() from the API classes, so the API, the runtime and the sdrtrunk
 * classes that call the API must all be defined by this loader.  It loads those packages itself, child first, and
 * delegates every other class to the application class loader, so the bridge shares the {@link GpuBridge} interfaces
 * with the rest of sdrtrunk.
 */
public class TornadoClassLoader extends URLClassLoader
{
    static
    {
        registerAsParallelCapable();
    }

    private static final String TORNADO_PACKAGE = "uk.ac.manchester.";
    static final String BRIDGE_PACKAGE = "io.github.dsheirer.dsp.gpu.tornado.";

    /**
     * Constructs an instance
     * @param urls of the TornadoVM SDK jars and the location of the sdrtrunk classes
     * @param parent class loader for all other classes
     */
    public TornadoClassLoader(URL[] urls, ClassLoader parent)
    {
        super("tornadovm", urls, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException
    {
        if(!name.startsWith(TORNADO_PACKAGE) && !name.startsWith(BRIDGE_PACKAGE))
        {
            return super.loadClass(name, resolve);
        }

        synchronized(getClassLoadingLock(name))
        {
            Class<?> loaded = findLoadedClass(name);

            if(loaded == null)
            {
                loaded = findClass(name);
            }

            if(resolve)
            {
                resolveClass(loaded);
            }

            return loaded;
        }
    }
}
