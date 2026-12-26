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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.mle.DMleSysinfo;

/**
 * SYSINFO broadcast PDU: main carrier frequency, access parameters and the D-MLE-SYSINFO
 */
public class MacSysinfo extends MacMessage
{
    private static final IntField MAIN_CARRIER = IntField.range(4, 15);
    private static final IntField FREQUENCY_BAND = IntField.range(16, 19);
    private static final IntField OFFSET = IntField.range(20, 21);
    private static final IntField DUPLEX_SPACING = IntField.range(22, 24);
    private static final int REVERSE_OPERATION = 25;
    private static final IntField SECONDARY_CONTROL_CHANNELS = IntField.range(26, 27);
    private static final IntField MS_TXPWR_MAX_CELL = IntField.range(28, 30);
    private static final IntField RXLEV_ACCESS_MIN = IntField.range(31, 34);
    private static final IntField ACCESS_PARAMETER = IntField.range(35, 38);
    private static final IntField RADIO_DOWNLINK_TIMEOUT = IntField.range(39, 42);
    private static final int CIPHER_KEY_FLAG = 43;
    private static final IntField HYPERFRAME_OR_CIPHER_KEY = IntField.range(44, 59);
    private static final IntField OPTIONAL_FIELD_FLAG = IntField.range(60, 61);
    private static final IntField OPTIONAL_FIELD = IntField.range(62, 81);
    private static final int MLE_START = 82;
    private static final int[] OFFSET_HERTZ = {0, 6250, -6250, 12500};
    private final DMleSysinfo mMleSysinfo;

    public MacSysinfo(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        mMleSysinfo = new DMleSysinfo(getRemainder(MLE_START), context);
    }

    public int getMainCarrier()
    {
        return getInt(MAIN_CARRIER);
    }

    public int getFrequencyBand()
    {
        return getInt(FREQUENCY_BAND);
    }

    public int getOffset()
    {
        return getInt(OFFSET);
    }

    public int getDuplexSpacing()
    {
        return getInt(DUPLEX_SPACING);
    }

    public boolean isReverseOperation()
    {
        return getMessage().get(REVERSE_OPERATION);
    }

    public int getSecondaryControlChannels()
    {
        return getInt(SECONDARY_CONTROL_CHANNELS);
    }

    public int getMsTxPowerMaxCell()
    {
        return getInt(MS_TXPWR_MAX_CELL);
    }

    public int getRxLevelAccessMinimum()
    {
        return getInt(RXLEV_ACCESS_MIN);
    }

    public int getAccessParameter()
    {
        return getInt(ACCESS_PARAMETER);
    }

    public int getRadioDownlinkTimeout()
    {
        return getInt(RADIO_DOWNLINK_TIMEOUT);
    }

    /**
     * Hyperframe number, or -1 when the cipher key identifier is sent instead
     */
    public int getHyperframeNumber()
    {
        return !getMessage().get(CIPHER_KEY_FLAG) ? getInt(HYPERFRAME_OR_CIPHER_KEY) : -1;
    }

    public int getOptionalFieldFlag()
    {
        return getInt(OPTIONAL_FIELD_FLAG);
    }

    public int getOptionalFieldValue()
    {
        return getInt(OPTIONAL_FIELD);
    }

    /**
     * Downlink frequency of a carrier in Hertz.  The frequency band value is the base frequency in units of 100 MHz.
     * @param band frequency band
     * @param carrier number in 25 kHz steps
     * @param offset value
     */
    public static long getDownlinkFrequency(int band, int carrier, int offset)
    {
        return band * 100_000_000L + carrier * 25_000L + OFFSET_HERTZ[offset & 3];
    }

    /**
     * Downlink frequency of the main carrier in Hertz
     */
    public long getDownlinkFrequency()
    {
        return getDownlinkFrequency(getFrequencyBand(), getMainCarrier(), getOffset());
    }

    public DMleSysinfo getMleSysinfo()
    {
        return mMleSysinfo;
    }

    @Override
    public String getPduName()
    {
        return "SYSINFO";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" MAIN CARRIER:").append(getMainCarrier())
            .append(" FREQUENCY:").append(String.format("%.5f", getDownlinkFrequency() / 1E6)).append(" MHz")
            .append(" LA:").append(mMleSysinfo.getLocationArea())
            .append(' ').append(mMleSysinfo.getBsServiceDetails());
    }
}
