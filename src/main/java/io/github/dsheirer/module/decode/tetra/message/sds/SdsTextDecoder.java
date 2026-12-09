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

package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Decodes SDS text according to the text coding scheme (EN 300 392-2 clause 29.5.4)
 */
public class SdsTextDecoder
{
    private static final String GSM_ALPHABET =
        "@£$¥èéùìòÇ\nØø\rÅå" +
        "Δ_ΦΓΛΩΠΨΣΘΞ ÆæßÉ" +
        " !\"#¤%&'()*+,-./0123456789:;<=>?" +
        "¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§" +
        "¿abcdefghijklmnopqrstuvwxyzäöñüà";
    private static final String[] CODE_PAGES = {"IBM437", "IBM737", "IBM850", "IBM852", "IBM855", "IBM857", "IBM860",
        "IBM861", "IBM863", "IBM865", "IBM866", "IBM869"};

    private SdsTextDecoder()
    {
    }

    /**
     * Decodes the text
     * @param message containing the text
     * @param start bit index of the text
     * @param codingScheme text coding scheme value
     * @return decoded text
     */
    public static String decode(CorrectedBinaryMessage message, int start, int codingScheme)
    {
        return decodeRaw(message, start, codingScheme).replace("\u0000", "");
    }

    /**
     * Decodes the text when it is readable.  Some services send binary data with a text protocol identifier, and
     * that data decodes to control characters, so text that has a control character (other than tab, line feed and
     * carriage return) before its trailing NUL padding isn't text.
     * @param message containing the text
     * @param start bit index of the text
     * @param codingScheme text coding scheme value
     * @return decoded text, or null if the content isn't readable text
     */
    public static String decodeReadable(CorrectedBinaryMessage message, int start, int codingScheme)
    {
        String text = decodeRaw(message, start, codingScheme);
        int end = text.length();

        while(end > 0 && text.charAt(end - 1) == '\u0000')
        {
            end--;
        }

        for(int x = 0; x < end; x++)
        {
            char c = text.charAt(x);

            if(Character.isISOControl(c) && c != '\t' && c != '\n' && c != '\r')
            {
                return null;
            }
        }

        return text.substring(0, end);
    }

    private static String decodeRaw(CorrectedBinaryMessage message, int start, int codingScheme)
    {
        int octets = Math.max(0, (message.size() - start) / 8);
        byte[] data = new byte[octets];

        for(int x = 0; x < octets; x++)
        {
            data[x] = (byte)message.getInt(start + x * 8, start + x * 8 + 7);
        }

        if(codingScheme == 0)
        {
            return decodeSevenBit(data);
        }

        return new String(data, getCharset(codingScheme));
    }

    private static Charset getCharset(int codingScheme)
    {
        String name = null;

        if(codingScheme >= 1 && codingScheme <= 10)
        {
            name = "ISO-8859-" + codingScheme;
        }
        else if(codingScheme >= 11 && codingScheme <= 13)
        {
            //Parts 13, 14 and 15
            name = "ISO-8859-" + (codingScheme + 2);
        }
        else if(codingScheme >= 14 && codingScheme <= 25)
        {
            name = CODE_PAGES[codingScheme - 14];
        }
        else if(codingScheme == 26)
        {
            return StandardCharsets.UTF_16BE;
        }

        return name != null && Charset.isSupported(name) ? Charset.forName(name) : StandardCharsets.ISO_8859_1;
    }

    /**
     * Decodes the GSM 7-bit default alphabet with septets packed into octets, least significant bit first
     */
    private static String decodeSevenBit(byte[] data)
    {
        StringBuilder sb = new StringBuilder();
        int count = data.length * 8 / 7;

        for(int x = 0; x < count; x++)
        {
            int bit = x * 7;
            int index = bit / 8;
            int value = (data[index] & 0xFF) >> (bit % 8);

            if(bit % 8 > 1 && index + 1 < data.length)
            {
                value |= (data[index + 1] & 0xFF) << (8 - bit % 8);
            }

            value &= 0x7F;

            //A final zero septet is padding
            if(!(value == 0 && x == count - 1))
            {
                sb.append(GSM_ALPHABET.charAt(value));
            }
        }

        return sb.toString();
    }
}
