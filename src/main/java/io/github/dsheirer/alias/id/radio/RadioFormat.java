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

package io.github.dsheirer.alias.id.radio;

import io.github.dsheirer.protocol.Protocol;

/**
 * Radio ID protocol identifier entry masks and min/max valid ranges and valid range descriptions
 *
 * Note: the getMask() value is intended for use with a MaskFormatter attached to a JFormattedTextField.  The
 * protocol masks that have a dash (-) use the # (any digit) character and the protocol masks that do not have
 * a formatting dash use an asterisk (*).  Within the editor(s) that use this enumeration, the editor must use
 * a setValidCharacters() on the mask formatter whenever it detects the mask containing one or more asterisks.
 */
public enum RadioFormat
{
    APCO25("********", 0, 0xFFFFFF, "0 to 16,777,215",
        "<html>APCO25 valid range is 0 to 16,777,215"),
    DMR("********", 0, 0xFFFFFF, "0 to 16,777,215",
        "<html>DMR unit id valid range is 0 to 16,777,215"),
    EDACS("*******", 1, 0xFFFFF, "1 to 1,048,575",
        "<html>EDACS radio id valid range is 1 to 1,048,575"),
    FLEX("**********", 1, Integer.MAX_VALUE, "1 to 2,147,483,647",
        "<html>FLEX capcode valid range is 1 to 2,147,483,647", Labels.CAPCODE),
    MDC1200("*****", 1, 0xFFFF, "1 to 65,535", "MDC-1200 valid range is 1 to 65,535"),
    MOTOROLA_TYPE_II("*****", 0, 0xFFFF, "0 to 65,535",
        "<html>Motorola Type II radio id valid range is 0 to 65,535"),
    NXDN("*****", 1, 0xFFFF, "1 to 65,535", "NXDN valid range is 1 to 65,535"),
    OPENSKY("*******", 1, 9999999, "1 to 9,999,999",
        "<html>OpenSky radio id valid range is 1 to 9,999,999.  This is the last seven digits of the<br>unit ID " +
        "(ie. 2000376 for unit 214-200-0376)"),
    PASSPORT("********", 0, 0x7FFFFF, "0 to 8,388,607",
        "<html>PASSPORT valid range is 0 to 8,388,607"),
    POCSAG("*******", 0, 0x1FFFFF, "0 to 2,097,151",
        "<html>POCSAG capcode valid range is 0 to 2,097,151", Labels.CAPCODE),
    TETRA("********", 0, 0xFFFFFF, "0 to 16,777,215",
        "<html>TETRA ISSI valid range is 0 to 16,777,215"),
    TETRAPOL("*********", 0, 999999999, "0 to 999,999,999",
        "<html>TETRAPOL RFSI address (RRR-F-SS-III) valid range is 0 to 999,999,999"),
    UNKNOWN("********", 1, 0xFFFFFF, "1 to 16,777,215",
        "<html>Unknown protocol valid value range is 1-16,777,215");

    private String mMask;
    private int mMinimumValue;
    private int mMaximumValue;
    private String mValidRangeDescription;
    private String mValidRangeHelpText;
    private String mIdentifierLabel;

    RadioFormat(String mask, int minimumValue, int maximumValue, String validRangeDescription, String validRangeHelpText)
    {
        this(mask, minimumValue, maximumValue, validRangeDescription, validRangeHelpText, Labels.RADIO_ID);
    }

    RadioFormat(String mask, int minimumValue, int maximumValue, String validRangeDescription, String validRangeHelpText,
                String identifierLabel)
    {
        mIdentifierLabel = identifierLabel;
        mMask = mask;
        mMinimumValue = minimumValue;
        mMaximumValue = maximumValue;
        mValidRangeDescription = validRangeDescription;
        mValidRangeHelpText = validRangeHelpText;
    }

    /**
     * Label for the radio identifier for this protocol, for example 'Radio ID', or 'Capcode' for pagers.
     */
    public String getIdentifierLabel()
    {
        return mIdentifierLabel;
    }

    /**
     * Label for the radio identifier for the protocol, for example 'Radio ID', or 'Capcode' for pagers.
     */
    public static String getIdentifierLabel(Protocol protocol)
    {
        return get(protocol).getIdentifierLabel();
    }

    public String getMask()
    {
        return mMask;
    }

    /**
     * Minimum valid value for the protocol
     */
    public int getMinimumValidValue()
    {
        return mMinimumValue;
    }

    /**
     * Maximum valid value for the protocol
     */
    public int getMaximumValidValue()
    {
        return mMaximumValue;
    }

    /**
     * Indicates if the value is valid for the protocol
     */
    public boolean isValid(int value)
    {
        return getMinimumValidValue() <= value && value <= getMaximumValidValue();
    }

    /**
     * Short description of the valid value range
     */
    public String getValidRangeDescription()
    {
        return mValidRangeDescription;
    }

    /**
     * Help text for valid value ranges
     */
    public String getValidRangeHelpText()
    {
        return mValidRangeHelpText;
    }

    public static RadioFormat get(Protocol protocol)
    {
        if(protocol == null)
        {
            return UNKNOWN;
        }

        switch(protocol)
        {
            case APCO25:
                return APCO25;
            case DMR:
                return DMR;
            case EDACS:
                return EDACS;
            case FLEX:
                return FLEX;
            case MDC1200:
                return MDC1200;
            case MOTOROLA_TYPE_II:
                return MOTOROLA_TYPE_II;
            case NXDN:
                return NXDN;
            case OPENSKY:
                return OPENSKY;
            case PASSPORT:
                return PASSPORT;
            case POCSAG:
                return POCSAG;
            case TETRA:
                return TETRA;
            case TETRAPOL:
                return TETRAPOL;
            default:
                return UNKNOWN;
        }
    }

    /**
     * Identifier labels.  These are in a nested class so that they can be referenced by the enum constructors.
     */
    private static class Labels
    {
        private static final String RADIO_ID = "Radio ID";
        private static final String CAPCODE = "Capcode";
    }
}
