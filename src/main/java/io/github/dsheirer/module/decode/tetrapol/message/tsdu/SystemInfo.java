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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;

/**
 * D_SYSTEM_INFO: cell system information broadcast on the BCH (PAS 0001-3-2 4.4).  The layout depends on the cell state
 * mode: normal mode or one of the disconnected (fallback) modes.
 */
public class SystemInfo extends Tsdu
{
    //Cell state (octet 1)
    private static final IntField CELL_STATE_MODE = IntField.range(8, 10);
    private static final int CELL_STATE_BCH = 11;
    private static final int CELL_STATE_ROAM = 14;
    private static final int CELL_STATE_EXP = 15;
    //Normal mode
    private static final int CELL_CONFIG_ECCH = 16;
    private static final int CELL_CONFIG_ATTA = 17;
    private static final IntField CELL_CONFIG_MUX_TYPE = IntField.range(19, 21);
    private static final int CELL_CONFIG_SIM = 22;
    private static final int CELL_CONFIG_DC = 23;
    private static final IntField COUNTRY_CODE = IntField.length8(24);
    private static final IntField SYSTEM_ID_NETWORK = IntField.length4(32);
    private static final IntField SYSTEM_ID_VERSION = IntField.length4(36);
    private static final IntField LOC_AREA_ID_MODE = IntField.length2(40);
    private static final IntField LOC_AREA_ID = IntField.length6(42);
    private static final IntField BN_ID = IntField.length8(48);
    private static final IntField CELL_ID_TYPE = IntField.length2(56);
    private static final IntField CELL_ID_FORMAT_0_BS_ID = IntField.length6(58);
    private static final IntField CELL_ID_FORMAT_0_RSW_ID = IntField.length4(64);
    private static final IntField CELL_ID_FORMAT_1_RSW_ID = IntField.length6(58);
    private static final IntField CELL_ID_FORMAT_1_BS_ID = IntField.length4(64);
    private static final IntField CELL_BN = IntField.length12(68);
    private static final IntField U_CH_SCRAMBLING = IntField.length8(80);
    private static final IntField TX_MAX = IntField.length3(88);
    private static final IntField RADIO_LINK_TIMEOUT = IntField.length5(91);
    private static final IntField PWR_TX_ADJUST = IntField.length4(96);
    private static final IntField RX_LEV_ACCESS = IntField.length4(100);
    private static final IntField SYSTEM_TIME = IntField.length8(104);
    private static final IntField MIN_REG_CLASS = IntField.length4(112);
    private static final IntField MIN_SERVICE_CLASS = IntField.length4(116);
    private static final IntField SUPERFRAME_CPT = IntField.length12(124);
    //Disconnected modes
    private static final IntField DISC_CELL_ID_TYPE = IntField.length2(16);
    private static final IntField DISC_CELL_ID_FORMAT_0_BS_ID = IntField.length6(18);
    private static final IntField DISC_CELL_ID_FORMAT_0_RSW_ID = IntField.length4(12);
    private static final IntField DISC_CELL_ID_FORMAT_1_RSW_ID = IntField.length6(18);
    private static final IntField DISC_CELL_ID_FORMAT_1_BS_ID = IntField.length4(12);
    private static final IntField DISC_BN_ID = IntField.length8(24);
    private static final IntField DISC_U_CH_SCRAMBLING = IntField.length8(32);
    private static final IntField DISC_TX_MAX = IntField.length3(40);
    private static final IntField DISC_RADIO_LINK_TIMEOUT = IntField.length5(43);
    private static final IntField DISC_PWR_TX_ADJUST = IntField.length4(48);
    private static final IntField DISC_RX_LEV_ACCESS = IntField.length4(52);
    private static final IntField DISC_BAND = IntField.length4(56);
    private static final IntField DISC_CHANNEL_ID = IntField.length12(60);
    public static final int MODE_NORMAL = 0;
    public static final int MUX_TYPE_DEFAULT = 0;
    public static final int MUX_TYPE_2 = 1;

    /**
     * Constructs an instance
     */
    public SystemInfo(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Cell state mode: 0 normal, 1 - 4 disconnected modes.
     */
    public int getCellStateMode()
    {
        return getIntSafe(CELL_STATE_MODE);
    }

    /**
     * Indicates if the cell operates in normal (connected) mode.
     */
    public boolean isNormalMode()
    {
        return getCellStateMode() == MODE_NORMAL;
    }

    /**
     * Cell state mode description
     */
    public String getCellStateModeDescription()
    {
        return switch(getCellStateMode())
        {
            case 0 -> "NORMAL";
            case 1 -> "DISCONNECTED INTERNAL BN";
            case 2 -> "DISCONNECTED MAIN SWITCH";
            case 3 -> "DISCONNECTED RADIO SWITCH";
            case 4 -> "DISCONNECTED BSC";
            default -> "MODE " + getCellStateMode();
        };
    }

    /**
     * BCH indicator: identifies the BCH position in the superframe (0 for frames 0-3, 1 for frames 100-103).
     */
    public int getBchIndicator()
    {
        return getMessage().get(CELL_STATE_BCH) ? 1 : 0;
    }

    /**
     * Indicates if roaming is restricted to home terminals only.
     */
    public boolean isHomeOnly()
    {
        return getMessage().get(CELL_STATE_ROAM);
    }

    /**
     * Indicates an experimental cell.
     */
    public boolean isExperimental()
    {
        return getMessage().get(CELL_STATE_EXP);
    }

    /**
     * Indicates if an extended control channel (ECCH) is present.
     */
    public boolean isEcchPresent()
    {
        return isNormalMode() && getMessage().get(CELL_CONFIG_ECCH);
    }

    /**
     * Indicates if attachment is supported.
     */
    public boolean isAttachmentSupported()
    {
        return isNormalMode() && getMessage().get(CELL_CONFIG_ATTA);
    }

    /**
     * Control channel multiplexing type: 0 default, 1 type 2 (additional paging frames).
     */
    public int getMuxType()
    {
        return isNormalMode() ? getIntSafe(CELL_CONFIG_MUX_TYPE) : MUX_TYPE_DEFAULT;
    }

    public boolean isSimulcast()
    {
        return isNormalMode() && getMessage().get(CELL_CONFIG_SIM);
    }

    public boolean isDiversity()
    {
        return isNormalMode() && getMessage().get(CELL_CONFIG_DC);
    }

    public int getCountryCode()
    {
        return isNormalMode() ? getIntSafe(COUNTRY_CODE) : 0;
    }

    public int getNetwork()
    {
        return isNormalMode() ? getIntSafe(SYSTEM_ID_NETWORK) : 0;
    }

    public int getSystemVersion()
    {
        return isNormalMode() ? getIntSafe(SYSTEM_ID_VERSION) : 0;
    }

    public int getLocationAreaMode()
    {
        return isNormalMode() ? getIntSafe(LOC_AREA_ID_MODE) : 0;
    }

    public int getLocationArea()
    {
        return isNormalMode() ? getIntSafe(LOC_AREA_ID) : 0;
    }

    /**
     * Base network identifier
     */
    public int getBnId()
    {
        return getIntSafe(isNormalMode() ? BN_ID : DISC_BN_ID);
    }

    /**
     * Radio switch identifier
     */
    public int getRswId()
    {
        if(isNormalMode())
        {
            return getIntSafe(CELL_ID_TYPE) == 0 ? getIntSafe(CELL_ID_FORMAT_0_RSW_ID) :
                getIntSafe(CELL_ID_FORMAT_1_RSW_ID);
        }

        return getIntSafe(DISC_CELL_ID_TYPE) == 0 ? getIntSafe(DISC_CELL_ID_FORMAT_0_RSW_ID) :
            getIntSafe(DISC_CELL_ID_FORMAT_1_RSW_ID);
    }

    /**
     * Base station identifier
     */
    public int getBsId()
    {
        if(isNormalMode())
        {
            return getIntSafe(CELL_ID_TYPE) == 0 ? getIntSafe(CELL_ID_FORMAT_0_BS_ID) :
                getIntSafe(CELL_ID_FORMAT_1_BS_ID);
        }

        return getIntSafe(DISC_CELL_ID_TYPE) == 0 ? getIntSafe(DISC_CELL_ID_FORMAT_0_BS_ID) :
            getIntSafe(DISC_CELL_ID_FORMAT_1_BS_ID);
    }

    /**
     * Cell base network number (3 nibbles) formatted as hexadecimal digits.
     */
    public String getCellBn()
    {
        return isNormalMode() ? String.format("%03X", getIntSafe(CELL_BN)) : "-";
    }

    /**
     * Uplink channel scrambling code
     */
    public int getUplinkScrambling()
    {
        return getIntSafe(isNormalMode() ? U_CH_SCRAMBLING : DISC_U_CH_SCRAMBLING);
    }

    public int getTxMax()
    {
        return getIntSafe(isNormalMode() ? TX_MAX : DISC_TX_MAX);
    }

    public int getRadioLinkTimeout()
    {
        return getIntSafe(isNormalMode() ? RADIO_LINK_TIMEOUT : DISC_RADIO_LINK_TIMEOUT);
    }

    public int getPowerTxAdjust()
    {
        return getIntSafe(isNormalMode() ? PWR_TX_ADJUST : DISC_PWR_TX_ADJUST);
    }

    public int getRxLevelAccess()
    {
        return getIntSafe(isNormalMode() ? RX_LEV_ACCESS : DISC_RX_LEV_ACCESS);
    }

    public int getSystemTime()
    {
        return isNormalMode() ? getIntSafe(SYSTEM_TIME) : 0;
    }

    public int getMinimumRegistrationClass()
    {
        return isNormalMode() ? getIntSafe(MIN_REG_CLASS) : 0;
    }

    public int getMinimumServiceClass()
    {
        return isNormalMode() ? getIntSafe(MIN_SERVICE_CLASS) : 0;
    }

    /**
     * Superframe counter
     */
    public int getSuperframeCounter()
    {
        return isNormalMode() ? getIntSafe(SUPERFRAME_CPT) : 0;
    }

    /**
     * Band (disconnected modes only)
     */
    public int getBand()
    {
        return isNormalMode() ? 0 : getIntSafe(DISC_BAND);
    }

    /**
     * Channel identifier (disconnected modes only)
     */
    public int getChannelId()
    {
        return isNormalMode() ? 0 : getIntSafe(DISC_CHANNEL_ID);
    }

    /**
     * Site description for the decoder state: country, network, base network, radio switch and base station.
     */
    public String getSiteDescription()
    {
        if(isNormalMode())
        {
            return "CC:" + getCountryCode() + " NET:" + getNetwork() + " BN:" + getBnId() + " RSW:" + getRswId() +
                " BS:" + getBsId();
        }

        return "BN:" + getBnId() + " RSW:" + getRswId() + " BS:" + getBsId();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" ").append(getCellStateModeDescription());
        sb.append(" BCH:").append(getBchIndicator());

        if(isNormalMode())
        {
            sb.append(" COUNTRY:").append(getCountryCode());
            sb.append(" NETWORK:").append(getNetwork());
            sb.append(" VERSION:").append(getSystemVersion());
            sb.append(" LOC AREA:").append(getLocationArea());
            sb.append(" BN:").append(getBnId());
            sb.append(" RSW:").append(getRswId());
            sb.append(" BS:").append(getBsId());
            sb.append(" CELL BN:").append(getCellBn());
            sb.append(" UPLINK SCR:").append(getUplinkScrambling());
            sb.append(" MUX TYPE:").append(getMuxType());

            if(isEcchPresent())
            {
                sb.append(" ECCH");
            }

            if(isAttachmentSupported())
            {
                sb.append(" ATTACH");
            }

            if(isSimulcast())
            {
                sb.append(" SIMULCAST");
            }

            if(isHomeOnly())
            {
                sb.append(" HOME ONLY");
            }

            sb.append(" MIN REG CLASS:").append(getMinimumRegistrationClass());
            sb.append(" MIN SVC CLASS:").append(getMinimumServiceClass());
            sb.append(" SUPERFRAME:").append(getSuperframeCounter());
        }
        else
        {
            sb.append(" BN:").append(getBnId());
            sb.append(" RSW:").append(getRswId());
            sb.append(" BS:").append(getBsId());
            sb.append(" UPLINK SCR:").append(getUplinkScrambling());
            sb.append(" BAND:").append(getBand());
            sb.append(" CHANNEL:").append(getChannelId());
        }

        return sb.toString();
    }
}
