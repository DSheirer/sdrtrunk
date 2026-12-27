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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.module.decode.tetrapol.message.AddressField;
import java.util.ArrayList;
import java.util.List;

/**
 * Field layout of a TSDU from its information elements list (PAS 0001-3-2 4.4), for TSDUs that are decoded generically.
 *
 * The layout follows the CODOP and lists the information elements in order.  Fields that aren't a whole number of
 * octets are packed together and the packed run is right aligned in whole octets, with the unused bits before the run:
 * for example a lone 12-bit CHANNEL_ID occupies the low 12 bits of 2 octets, and a 4-bit ACTIVATION_MODE followed by
 * a 12-bit GROUP_ID fill 2 octets.  Repeated fields that follow a count are packed without leading unused bits.
 * Conditional fields are decoded when the message contains them, and the optional elements (TV and TLV, PAS 0001-3-2
 * 4.2.2) that follow the fixed part are decoded by their identifier (IEI).
 */
public class TsduLayout
{
    /**
     * Value formats of a field
     */
    public enum Format
    {
        DECIMAL, HEX, CAUSE, KEY_REFERENCE, ACTIVATION_MODE, CELL_ID, BCD, BINARY
    }

    private final List<Item> mItems;

    private TsduLayout(List<Item> items)
    {
        mItems = items;
    }

    /**
     * Creates a layout builder
     */
    public static Builder builder()
    {
        return new Builder();
    }

    /**
     * Decodes the fields of the message.
     * @param message containing the TSDU with the CODOP in the first octet
     * @return decoded fields in message order
     */
    public List<DecodedField> decode(BinaryMessage message)
    {
        List<DecodedField> fields = new ArrayList<>();
        Cursor cursor = new Cursor(8);

        for(int x = 0; x < mItems.size(); x++)
        {
            Item item = mItems.get(x);

            if(!item.decode(message, cursor, fields, mItems, x))
            {
                break;
            }
        }

        return fields;
    }

    /**
     * Decoded field
     * @param label of the field
     * @param value as displayed
     * @param number value of a numeric field, or -1
     */
    public record DecodedField(String label, String value, long number)
    {
        @Override
        public String toString()
        {
            return label + ":" + value;
        }
    }

    /**
     * Bit position of the decoder
     */
    private static class Cursor
    {
        private int mOffset;

        Cursor(int offset)
        {
            mOffset = offset;
        }

        void alignToOctet()
        {
            mOffset = (mOffset + 7) / 8 * 8;
        }
    }

    /**
     * Layout item
     */
    private interface Item
    {
        /**
         * Decodes the item at the cursor.
         * @return false to stop decoding
         */
        boolean decode(BinaryMessage message, Cursor cursor, List<DecodedField> fields, List<Item> items, int index);
    }

    /**
     * Fixed length field
     */
    private record Field(String label, int bits, Format format, boolean conditional) implements Item
    {
        @Override
        public boolean decode(BinaryMessage message, Cursor cursor, List<DecodedField> fields, List<Item> items,
                              int index)
        {
            //A run of fields that are not whole octets starts at an octet boundary and is right aligned
            if(bits % 8 != 0 && cursor.mOffset % 8 == 0)
            {
                cursor.mOffset += getLeadingPad(items, index);
            }
            else if(bits % 8 == 0)
            {
                cursor.alignToOctet();
            }

            if(cursor.mOffset + bits > message.size())
            {
                return conditional;
            }

            fields.add(decodeValue(message, cursor.mOffset, bits, label, format));
            cursor.mOffset += bits;
            return true;
        }

        /**
         * Unused bits before the run of non-octet fields that starts at the index.
         */
        private static int getLeadingPad(List<Item> items, int index)
        {
            int total = 0;

            for(int x = index; x < items.size(); x++)
            {
                if(items.get(x) instanceof Field field && field.bits() % 8 != 0)
                {
                    total += field.bits();
                }
                else if(items.get(x) instanceof Repeat)
                {
                    //Repeated fields continue the packing without leading unused bits
                    return 0;
                }
                else
                {
                    break;
                }

                if(total % 8 == 0)
                {
                    return 0;
                }
            }

            return (8 - total % 8) % 8;
        }
    }

    /**
     * Address (ADR) information element of variable length (PAS 0001-3-2 5.3.5)
     */
    private record Address(String label, boolean conditional, boolean list) implements Item
    {
        @Override
        public boolean decode(BinaryMessage message, Cursor cursor, List<DecodedField> fields, List<Item> items,
                              int index)
        {
            cursor.alignToOctet();
            int count = 0;

            do
            {
                if(cursor.mOffset + 8 > message.size())
                {
                    return conditional || count > 0;
                }

                int length = AddressField.getLength(message, cursor.mOffset);

                if(length <= 0 || cursor.mOffset + length > message.size())
                {
                    return false;
                }

                fields.add(new DecodedField(label, AddressField.format(message, cursor.mOffset), -1));
                boolean next = AddressField.hasNext(message, cursor.mOffset);
                cursor.mOffset += length;
                count++;

                if(!next)
                {
                    break;
                }
            }
            while(list);

            return true;
        }
    }

    /**
     * Fields repeated by the value of a preceding count field
     */
    private record Repeat(String countLabel, List<Field> fields) implements Item
    {
        @Override
        public boolean decode(BinaryMessage message, Cursor cursor, List<DecodedField> decoded, List<Item> items,
                              int index)
        {
            long count = 0;

            for(DecodedField field : decoded)
            {
                if(field.label().equals(countLabel))
                {
                    count = field.number();
                }
            }

            int length = fields.stream().mapToInt(Field::bits).sum();

            for(int x = 0; x < count && cursor.mOffset + length <= message.size(); x++)
            {
                for(Field field : fields)
                {
                    decoded.add(decodeValue(message, cursor.mOffset, field.bits(), field.label(), field.format()));
                    cursor.mOffset += field.bits();
                }
            }

            cursor.alignToOctet();
            return true;
        }
    }

    /**
     * Remaining octets as data
     */
    private record Data(String label) implements Item
    {
        @Override
        public boolean decode(BinaryMessage message, Cursor cursor, List<DecodedField> fields, List<Item> items,
                              int index)
        {
            cursor.alignToOctet();

            if(cursor.mOffset + 8 <= message.size())
            {
                fields.add(new DecodedField(label, toHex(message, cursor.mOffset, message.size()), -1));
                cursor.mOffset = message.size();
            }

            return true;
        }
    }

    /**
     * List of T_L_V_i information (PAS 0001-3-2 5.3.81): a type octet, a length octet and the value octets.  The value
     * of a group type is a list of 12-bit GROUP_IDs.
     */
    private record InformationList() implements Item
    {
        @Override
        public boolean decode(BinaryMessage message, Cursor cursor, List<DecodedField> fields, List<Item> items,
                              int index)
        {
            cursor.alignToOctet();
            int offset = cursor.mOffset;

            while(offset + 16 <= message.size())
            {
                int type = message.getInt(offset, offset + 7);
                int start = offset + 16;
                int end = start + message.getInt(offset + 8, offset + 15) * 8;

                if(end > message.size())
                {
                    break;
                }

                String label = switch(type)
                {
                    case 0 -> "NOT SIGNIFICANT";
                    case 1 -> "NETWORK OG";
                    case 2 -> "LOCAL OG";
                    case 3 -> "NETWORK TALKGROUP";
                    case 4 -> "LOCAL TALKGROUP";
                    default -> String.format("TYPE %02X", type);
                };

                if(type >= 1 && type <= 4)
                {
                    decodePacked(message, start, end, label, Format.DECIMAL, fields);
                }
                else if(end > start)
                {
                    fields.add(new DecodedField(label, toHex(message, start, end), -1));
                }

                offset = end;
            }

            cursor.mOffset = message.size();
            return true;
        }
    }

    /**
     * Optional information elements in TV or TLV format (PAS 0001-3-2 4.2.2) after the fixed part
     */
    private record OptionalElements() implements Item
    {
        @Override
        public boolean decode(BinaryMessage message, Cursor cursor, List<DecodedField> fields, List<Item> items,
                              int index)
        {
            cursor.alignToOctet();
            decodeOptionalElements(message, cursor.mOffset, fields);
            cursor.mOffset = message.size();
            return true;
        }
    }

    /**
     * Decodes the optional information elements from the offset to the end of the message.  Type 1 elements (IEI bit 8
     * set) have a 1 octet value.  The TTI element has a 2 octet value without a length (TV 2+1), the ADR element a
     * self-delimiting address (TV 5+1), and the other type 2 and 3 elements have a length octet (TLV).  Decoding stops
     * at a stuffing octet (0x00 or 0x80, the reserved IEIs) or at an element that extends beyond the message.
     */
    public static void decodeOptionalElements(BinaryMessage message, int offset, List<DecodedField> fields)
    {
        while(offset + 16 <= message.size())
        {
            int iei = message.getInt(offset, offset + 7);

            if(iei == 0x00 || iei == 0x80)
            {
                return;
            }

            if((iei & 0x80) != 0)
            {
                int value = message.getInt(offset + 8, offset + 15);
                fields.add(switch(iei)
                {
                    case 0x81 -> new DecodedField("USER PRIORITY", String.valueOf(value & 0x0F), value & 0x0F);
                    case 0x82 -> new DecodedField("COVERAGE", String.valueOf(value), value);
                    case 0x83 -> new DecodedField("KEY", KeyReference.format(value), value);
                    case 0x84 -> new DecodedField("ADD SETUP PARAM", String.format("%02X", value), value);
                    case 0x85 -> new DecodedField("PROFILE", String.valueOf(value), value);
                    default -> new DecodedField(String.format("IEI %02X", iei), String.format("%02X", value), value);
                });
                offset += 16;
                continue;
            }

            if(iei == 0x05)
            {
                if(offset + 24 > message.size())
                {
                    return;
                }

                int y = message.getInt(offset + 9, offset + 11);
                int x = message.getInt(offset + 12, offset + 23);
                fields.add(new DecodedField("TTI", y + "." + String.format("%03X", x), -1));
                offset += 24;
                continue;
            }

            if(iei == 0x06)
            {
                //ADR: TV with a self-delimiting address (TV 5+1 for an RFSI address)
                int addressLength = AddressField.getLength(message, offset + 8);

                if(addressLength <= 0 || offset + 8 + addressLength > message.size())
                {
                    return;
                }

                fields.add(new DecodedField("ADDRESS", AddressField.format(message, offset + 8), -1));
                offset += 8 + addressLength;
                continue;
            }

            int length = message.getInt(offset + 8, offset + 15);
            int start = offset + 16;
            int end = start + length * 8;

            if(end > message.size())
            {
                return;
            }

            switch(iei)
            {
                case 0x01 -> fields.add(length >= 2 ? decodeValue(message, end - 12, 12, "GROUP", Format.DECIMAL) :
                    new DecodedField("GROUP", toHex(message, start, end), -1));
                case 0x02 -> decodePacked(message, start, end, "CELL", Format.CELL_ID, fields);
                case 0x03 -> fields.add(new DecodedField("KEY OF CALL", toHex(message, start, end), -1));
                case 0x04 -> decodePacked(message, start, end, "ADJACENT BN", Format.BCD, fields);
                case 0x08 -> fields.add(new DecodedField("DDCH SUBSCRIPTION", toHex(message, start, end), -1));
                case 0x09 -> fields.add(new DecodedField("LOCATION", toHex(message, start, end), -1));
                default -> fields.add(new DecodedField(String.format("IEI %02X", iei), toHex(message, start, end),
                    -1));
            }

            offset = end;
        }
    }

    /**
     * Decodes the 12-bit values packed in the octets from start to end.
     */
    private static void decodePacked(BinaryMessage message, int start, int end, String label, Format format,
                                     List<DecodedField> fields)
    {
        for(int offset = start; offset + 12 <= end; offset += 12)
        {
            fields.add(decodeValue(message, offset, 12, label, format));
        }
    }

    /**
     * Decodes a field value.
     */
    static DecodedField decodeValue(BinaryMessage message, int offset, int bits, String label, Format format)
    {
        if(bits > 32)
        {
            String hex = toHex(message, offset, offset + bits);
            return new DecodedField(label, format == Format.BCD ? toBcd(message, offset, bits) : hex, -1);
        }

        long value = message.getInt(offset, offset + bits - 1) & 0xFFFFFFFFL;

        String text = switch(format)
        {
            case DECIMAL -> String.valueOf(value);
            case HEX -> String.format("%0" + ((bits + 3) / 4) + "X", value);
            case CAUSE -> Cause.fromValue((int)value) + " (" + String.format("%02X", value) + ")";
            case KEY_REFERENCE -> KeyReference.format((int)value);
            case ACTIVATION_MODE -> KeyReference.formatHook((int)(value >> 2) & 3) + " " +
                KeyReference.formatActivationType((int)value & 3);
            case CELL_ID -> formatCellId((int)value);
            case BCD -> toBcd(message, offset, bits);
            case BINARY -> toBinary(value, bits);
        };

        return new DecodedField(label, text, value);
    }

    /**
     * Formats a 12-bit CELL_ID (PAS 0001-3-2 5.3.21): format 0 has a 6-bit base station and a 4-bit radio switch, and
     * format 1 a 6-bit radio switch and a 4-bit base station.
     */
    static String formatCellId(int value)
    {
        int type = (value >> 10) & 3;
        int first = (value >> 4) & 0x3F;
        int second = value & 0x0F;

        return switch(type)
        {
            case 0 -> "RSW:" + second + " BS:" + first;
            case 1 -> "RSW:" + first + " BS:" + second;
            default -> String.format("%03X", value);
        };
    }

    private static String toBinary(long value, int bits)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = bits - 1; x >= 0; x--)
        {
            sb.append((value >> x) & 1);
        }

        return sb.toString();
    }

    /**
     * Formats the quartets as digits, with F as a filler that ends the digits.
     */
    private static String toBcd(BinaryMessage message, int offset, int bits)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = offset; x + 4 <= offset + bits; x += 4)
        {
            int digit = message.getInt(x, x + 3);

            if(digit == 0x0F)
            {
                break;
            }

            sb.append(digit < 10 ? (char)('0' + digit) : (char)('A' + digit - 10));
        }

        return sb.toString();
    }

    /**
     * Formats the octets from start to end (bit offsets) as hexadecimal.
     */
    static String toHex(BinaryMessage message, int start, int end)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = start; x + 8 <= end && x + 8 <= message.size(); x += 8)
        {
            sb.append(String.format("%02X", message.getInt(x, x + 7)));
        }

        int remainder = Math.min(end, message.size()) - start;

        if(remainder % 8 != 0 && remainder > 0)
        {
            int x = start + remainder / 8 * 8;
            sb.append(String.format("%X", message.getInt(x, x + remainder % 8 - 1)));
        }

        return sb.toString();
    }

    /**
     * Layout builder
     */
    public static class Builder
    {
        private final List<Item> mItems = new ArrayList<>();

        /**
         * Adds a mandatory field.
         */
        public Builder field(String label, int bits, Format format)
        {
            mItems.add(new Field(label, bits, format, false));
            return this;
        }

        /**
         * Adds a mandatory decimal field.
         */
        public Builder field(String label, int bits)
        {
            return field(label, bits, Format.DECIMAL);
        }

        /**
         * Adds a conditional field, decoded when the message contains it.
         */
        public Builder conditional(String label, int bits, Format format)
        {
            mItems.add(new Field(label, bits, format, true));
            return this;
        }

        /**
         * Adds a mandatory address (ADR) information element.
         */
        public Builder address(String label)
        {
            mItems.add(new Address(label, false, false));
            return this;
        }

        /**
         * Adds a conditional address information element, decoded when the message contains it.
         */
        public Builder conditionalAddress(String label)
        {
            mItems.add(new Address(label, true, false));
            return this;
        }

        /**
         * Adds a list of addresses, linked by the address list indicator (LI) bit.
         */
        public Builder addressList(String label)
        {
            mItems.add(new Address(label, false, true));
            return this;
        }

        /**
         * Adds fields repeated by the value of the count field.
         * @param countLabel of a preceding field with the count
         * @param fields repeated, with label, bits and format in groups of 3: String, Integer, Format
         */
        public Builder repeat(String countLabel, Object... fields)
        {
            List<Field> repeated = new ArrayList<>();

            for(int x = 0; x + 2 < fields.length; x += 3)
            {
                repeated.add(new Field((String)fields[x], (Integer)fields[x + 1], (Format)fields[x + 2], true));
            }

            mItems.add(new Repeat(countLabel, repeated));
            return this;
        }

        /**
         * Adds the remaining octets as data.
         */
        public Builder data(String label)
        {
            mItems.add(new Data(label));
            return this;
        }

        /**
         * Adds the list of T_L_V_i information that fills the rest of the TSDU.
         */
        public Builder informationList()
        {
            mItems.add(new InformationList());
            return this;
        }

        /**
         * Adds the optional information elements (TV and TLV) that follow the fixed part.
         */
        public Builder optional()
        {
            mItems.add(new OptionalElements());
            return this;
        }

        public TsduLayout build()
        {
            return new TsduLayout(List.copyOf(mItems));
        }
    }
}
