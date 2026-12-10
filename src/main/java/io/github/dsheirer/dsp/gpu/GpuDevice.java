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

/**
 * Description of a compute device that TornadoVM found.
 *
 * @param id that stays the same across restarts: backend, device name and occurrence of that name
 * @param name of the device as reported by the driver
 * @param backend name, e.g. OpenCL, and platform
 * @param type of the device, e.g. GPU, CPU or accelerator
 * @param globalMemory in bytes
 * @param maxAllocation in bytes, the largest single buffer
 * @param localMemory in bytes per work group
 * @param computeUnits reported by the driver, or 0 when unknown
 * @param version of the device language, e.g. OpenCL C 1.2
 */
public record GpuDevice(String id, String name, String backend, String type, long globalMemory, long maxAllocation,
                        long localMemory, int computeUnits, String version)
{
    /**
     * Single line summary of the device capabilities.
     */
    public String summary()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(type).append(" - ").append(backend);

        if(computeUnits > 0)
        {
            sb.append(" - ").append(computeUnits).append(" compute units");
        }

        sb.append(" - ").append(formatBytes(globalMemory)).append(" memory");

        if(version != null && !version.isBlank())
        {
            sb.append(" - ").append(version);
        }

        return sb.toString();
    }

    /**
     * Formats a byte count as MB or GB.
     */
    public static String formatBytes(long bytes)
    {
        if(bytes >= 1024L * 1024L * 1024L)
        {
            return String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0));
        }

        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
