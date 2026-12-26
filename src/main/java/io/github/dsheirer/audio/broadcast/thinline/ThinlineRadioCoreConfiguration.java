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

package io.github.dsheirer.audio.broadcast.thinline;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.audio.broadcast.BroadcastConfiguration;
import io.github.dsheirer.audio.broadcast.BroadcastFormat;
import io.github.dsheirer.audio.broadcast.BroadcastServerType;
import io.github.dsheirer.audio.broadcast.rdioscanner.RdioScannerConfiguration;

/**
 * Thinline Radio Core stream. The API key field stores the site key. There is no upload key.
 *
 * The stream can also report site health (tuners, channels and Thinline Radio streams) to its Thinline Radio server,
 * with the alerts that the server should raise.
 */
public class ThinlineRadioCoreConfiguration extends RdioScannerConfiguration
{
    private boolean mSiteHealth;
    private boolean mAlertTuner = true;
    private boolean mAlertControl = true;
    private boolean mAlertOverflow = true;
    private boolean mAlertOffline = true;
    private boolean mAlertUploader = true;

    public ThinlineRadioCoreConfiguration()
    {
        this(BroadcastFormat.MP3);
    }

    public ThinlineRadioCoreConfiguration(BroadcastFormat format)
    {
        super(format);
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    @Override
    public BroadcastServerType getBroadcastServerType()
    {
        return BroadcastServerType.THINLINE_RADIO_CORE;
    }

    @JsonIgnore
    @Override
    public String getServiceName()
    {
        return "Thinline Radio Core";
    }

    /**
     * Indicates if this stream reports site health to its Thinline Radio server.  Default is false.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "site_health")
    public boolean isSiteHealth()
    {
        return mSiteHealth;
    }

    public void setSiteHealth(boolean siteHealth)
    {
        mSiteHealth = siteHealth;
    }

    /**
     * Server raises an alert for a tuner error.  Default is true.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "alert_tuner")
    public boolean isAlertTuner()
    {
        return mAlertTuner;
    }

    public void setAlertTuner(boolean alert)
    {
        mAlertTuner = alert;
    }

    /**
     * Server raises an alert for a trunking channel that loses its control channel.  Default is true.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "alert_control")
    public boolean isAlertControl()
    {
        return mAlertControl;
    }

    public void setAlertControl(boolean alert)
    {
        mAlertControl = alert;
    }

    /**
     * Server raises an alert for channel sample buffer overflow.  Default is true.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "alert_overflow")
    public boolean isAlertOverflow()
    {
        return mAlertOverflow;
    }

    public void setAlertOverflow(boolean alert)
    {
        mAlertOverflow = alert;
    }

    /**
     * Server raises an alert when the site stops reporting.  Default is true.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "alert_offline")
    public boolean isAlertOffline()
    {
        return mAlertOffline;
    }

    public void setAlertOffline(boolean alert)
    {
        mAlertOffline = alert;
    }

    /**
     * Server raises an alert for a Thinline Radio upload stream error.  Default is true.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "alert_uploader")
    public boolean isAlertUploader()
    {
        return mAlertUploader;
    }

    public void setAlertUploader(boolean alert)
    {
        mAlertUploader = alert;
    }

    @Override
    public BroadcastConfiguration copyOf()
    {
        ThinlineRadioCoreConfiguration copy = new ThinlineRadioCoreConfiguration();
        copy.setName(getName());
        copy.setHost(getHost());
        copy.setSystemID(getSystemID());
        copy.setApiKey(getApiKey());
        copy.setEnabled(isEnabled());
        copy.setMaximumRecordingAge(getMaximumRecordingAge());
        copy.setSiteHealth(isSiteHealth());
        copy.setAlertTuner(isAlertTuner());
        copy.setAlertControl(isAlertControl());
        copy.setAlertOverflow(isAlertOverflow());
        copy.setAlertOffline(isAlertOffline());
        copy.setAlertUploader(isAlertUploader());
        return copy;
    }
}
