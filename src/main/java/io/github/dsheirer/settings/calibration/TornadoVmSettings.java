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

package io.github.dsheirer.settings.calibration;

import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.AbstractSettings;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.SettingsType;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Settings for optional GPU acceleration through a user-installed TornadoVM SDK.  Off by default.
 *
 * Devices are stored as an excluded list so that a newly installed device is a candidate until the user unchecks it.
 */
public class TornadoVmSettings extends AbstractSettings
{
    public static final boolean DEFAULT_ENABLED = false;
    private static final String DEVICE_SEPARATOR = "\n";

    private Boolean mEnabled;
    private String mSdkPath;
    private Set<String> mExcludedDevices;

    /**
     * Constructs an instance
     * @param updateListener to receive notifications that a setting has been updated
     */
    public TornadoVmSettings(Listener<SettingsType> updateListener)
    {
        super(updateListener);
    }

    @Override
    public SettingsType getSettingsType()
    {
        return SettingsType.TORNADOVM;
    }

    /**
     * Indicates if TornadoVM GPU acceleration is enabled.
     */
    public boolean isEnabled()
    {
        if(mEnabled == null)
        {
            mEnabled = Setting.TORNADOVM_ENABLED.getBoolean(DEFAULT_ENABLED);
        }

        return mEnabled;
    }

    /**
     * Enables or disables TornadoVM GPU acceleration.
     */
    public void setEnabled(boolean enabled)
    {
        Setting.TORNADOVM_ENABLED.putBoolean(enabled);
        mEnabled = enabled;
        notifySettingsUpdated();
    }

    /**
     * Folder of the user-installed TornadoVM SDK, or an empty string when it hasn't been set.
     */
    public String getSdkPath()
    {
        if(mSdkPath == null)
        {
            mSdkPath = Setting.TORNADOVM_SDK_PATH.get("");
        }

        return mSdkPath;
    }

    /**
     * Sets the folder of the user-installed TornadoVM SDK.
     */
    public void setSdkPath(String path)
    {
        String value = path == null ? "" : path.trim();
        Setting.TORNADOVM_SDK_PATH.put(value);
        mSdkPath = value;
        notifySettingsUpdated();
    }

    /**
     * Identifiers of the devices that the user excluded from use.
     */
    public Set<String> getExcludedDevices()
    {
        if(mExcludedDevices == null)
        {
            String stored = Setting.TORNADOVM_EXCLUDED_DEVICES.get("");
            mExcludedDevices = stored.isEmpty() ? new LinkedHashSet<>() :
                new LinkedHashSet<>(Arrays.asList(stored.split(DEVICE_SEPARATOR)));
        }

        return Collections.unmodifiableSet(mExcludedDevices);
    }

    /**
     * Indicates if the device is a candidate for use: it hasn't been excluded by the user.
     */
    public boolean isDeviceSelected(String deviceId)
    {
        return !getExcludedDevices().contains(deviceId);
    }

    /**
     * Includes or excludes a device as a candidate for use.
     */
    public void setDeviceSelected(String deviceId, boolean selected)
    {
        getExcludedDevices();

        boolean changed = selected ? mExcludedDevices.remove(deviceId) : mExcludedDevices.add(deviceId);

        if(changed)
        {
            Setting.TORNADOVM_EXCLUDED_DEVICES.put(mExcludedDevices.stream().collect(Collectors.joining(DEVICE_SEPARATOR)));
            notifySettingsUpdated();
        }
    }
}
