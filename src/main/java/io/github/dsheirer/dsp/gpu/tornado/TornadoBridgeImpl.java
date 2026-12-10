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

package io.github.dsheirer.dsp.gpu.tornado;

import io.github.dsheirer.dsp.gpu.GpuBatchInverseFFT;
import io.github.dsheirer.dsp.gpu.GpuBridge;
import io.github.dsheirer.dsp.gpu.GpuDevice;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import uk.ac.manchester.tornado.api.TornadoBackend;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.common.TornadoDevice;

/**
 * TornadoVM implementation of the GPU bridge.  Loaded by reflection from the TornadoVM class loader: keep the public
 * no-argument constructor.
 */
public class TornadoBridgeImpl implements GpuBridge
{
    private final Map<String,TornadoDevice> mDevices = new LinkedHashMap<>();
    private final List<GpuDevice> mDeviceInfos = new ArrayList<>();

    /**
     * Constructs an instance and discovers the devices.  The first use of TornadoVM starts its runtime, which loads
     * the drivers and can take a few seconds.
     */
    public TornadoBridgeImpl()
    {
        Map<String,Integer> occurrences = new HashMap<>();

        for(TornadoBackend backend : TornadoExecutionPlan.getTornadoDeviceMap().getAllBackends())
        {
            for(TornadoDevice device : backend.getAllDevices())
            {
                String name = getName(device);
                String key = backend.getName() + "/" + name;
                int occurrence = occurrences.merge(key, 1, Integer::sum);
                String id = occurrence == 1 ? key : key + "#" + occurrence;
                mDevices.put(id, device);
                mDeviceInfos.add(new GpuDevice(id, name, backend.getName() + " - " + device.getPlatformName(),
                    String.valueOf(device.getDeviceType()).replace("TornadoDeviceType.", ""),
                    device.getMaxGlobalMemory(), device.getMaxAllocMemory(), device.getDeviceLocalMemorySize(),
                    getComputeUnits(device), getVersion(device)));
            }
        }
    }

    private static String getName(TornadoDevice device)
    {
        try
        {
            String name = device.getPhysicalDevice().getDeviceName();

            if(name != null && !name.isBlank())
            {
                return name.trim();
            }
        }
        catch(Exception e)
        {
            //Fall through to the TornadoVM device name
        }

        return device.getDeviceName();
    }

    private static int getComputeUnits(TornadoDevice device)
    {
        try
        {
            return device.getAvailableProcessors();
        }
        catch(Exception e)
        {
            return 0;
        }
    }

    private static String getVersion(TornadoDevice device)
    {
        try
        {
            String version = device.getDeviceOpenCLCVersion();
            return version == null ? "" : version.trim();
        }
        catch(Exception e)
        {
            return "";
        }
    }

    @Override
    public List<GpuDevice> getDevices()
    {
        return Collections.unmodifiableList(mDeviceInfos);
    }

    @Override
    public GpuBatchInverseFFT createInverseFFT(String deviceId, int size, int blocks)
    {
        TornadoDevice device = mDevices.get(deviceId);

        if(device == null)
        {
            throw new IllegalArgumentException("No TornadoVM device [" + deviceId + "]");
        }

        return new TornadoInverseFFT(device, size, blocks);
    }
}
