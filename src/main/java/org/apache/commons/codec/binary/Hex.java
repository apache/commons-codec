/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.commons.codec.binary;

import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;

import org.apache.commons.codec.BinaryDecoder;
import org.apache.commons.codec.BinaryEncoder;
import org.apache.commons.codec.CharEncoding;
import org.apache.commons.codec.Charsets;
import org.apache.commons.codec.DecoderException;
import org.apache.commons.codec.EncoderException;

/**
 * Encodes and decodes hexadecimal data.
 *
 * <p>
 * Instance methods use the configured charset for conversions between bytes and text. The default is {@link #DEFAULT_CHARSET}.
 * </p>
 *
 * <p>
 * Decoding accepts only the ASCII hexadecimal characters {@code 0-9}, {@code A-F}, and {@code a-f}. Non-ASCII Unicode digits and fullwidth letters
 * are rejected.
 * </p>
 *
 * <p>
 * This class is thread-safe.
 * </p>
 *
 * @since 1.1
 */
public class Hex implements BinaryEncoder, BinaryDecoder {

    /**
     * Default charset is {@link StandardCharsets#UTF_8}.
     *
     * @since 1.7
     */
    public static final Charset DEFAULT_CHARSET = StandardCharsets.UTF_8;

    /**
     * Default charset name is {@link CharEncoding#UTF_8}.
     *
     * @since 1.4
     */
    public static final String DEFAULT_CHARSET_NAME = CharEncoding.UTF_8;

    /**
     * Used to build output as hex.
     */
    private static final char[] DIGITS_LOWER = { '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f' };

    /**
     * Used to build output as hex.
     */
    private static final char[] DIGITS_UPPER = { '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F' };

    /**
     * Checks an array range without adding the offset and length, which could overflow.
     *
     * @param arrayLength The array length.
     * @param offset      The starting offset.
     * @param length      The number of elements.
     * @throws ArrayIndexOutOfBoundsException Thrown if the range is outside the array.
     */
    private static void checkRange(final int arrayLength, final int offset, final int length) {
        if (offset < 0 || length < 0 || offset > arrayLength - length) {
            throw new ArrayIndexOutOfBoundsException();
        }
    }

    /**
     * Decodes pairs of hexadecimal digits into bytes.
     *
     * @param data The hexadecimal digits to decode.
     * @return One byte for each pair of digits.
     * @throws DecoderException Thrown if the number of characters is odd or a character is not an ASCII hexadecimal digit.
     */
    public static byte[] decodeHex(final char[] data) throws DecoderException {
        final byte[] out = new byte[data.length >> 1];
        decodeHex(data, out, 0);
        return out;
    }

    /**
     * Decodes pairs of hexadecimal digits into {@code out} starting at {@code outOffset}.
     *
     * <p>
     * The output range is checked before writing any bytes. An invalid digit can leave previously decoded bytes in {@code out}.
     * </p>
     *
     * @param data      The hexadecimal digits to decode.
     * @param out       The destination byte array.
     * @param outOffset The starting offset in {@code out}.
     * @return The number of bytes written, equal to {@code data.length / 2}.
     * @throws NullPointerException Thrown if {@code data} or {@code out} is {@code null}.
     * @throws DecoderException     Thrown if the number of characters is odd, a character is not an ASCII hexadecimal digit, {@code outOffset} is negative,
     *                              or the decoded bytes do not fit in {@code out} at {@code outOffset}.
     * @since 1.15
     */
    public static int decodeHex(final char[] data, final byte[] out, final int outOffset) throws DecoderException {
        final int len = data.length;
        if ((len & 1) != 0) {
            throw new DecoderException("Odd number of characters %,d.", len);
        }
        final int outLen = len >> 1;
        final int capacity = out.length;
        if (outOffset < 0) {
            throw new DecoderException("Negative output offset %,d.", outOffset);
        }
        if (outOffset > capacity - outLen) {
            throw new DecoderException("Output array is not large enough to accommodate decoded data.");
        }
        // two characters form the hex value.
        for (int i = outOffset, j = 0; j < len; i++) {
            int f = toDigit(data[j], j) << 4;
            j++;
            f |= toDigit(data[j], j);
            j++;
            out[i] = (byte) (f & 0xFF);
        }
        return outLen;
    }

    /**
     * Decodes pairs of hexadecimal digits in a string into bytes.
     *
     * @param data The hexadecimal digits to decode.
     * @return One byte for each pair of digits.
     * @throws DecoderException Thrown if the number of characters is odd or a character is not an ASCII hexadecimal digit.
     * @since 1.11
     */
    public static byte[] decodeHex(final String data) throws DecoderException {
        return decodeHex(data.toCharArray());
    }

    /**
     * Encodes each byte as two lowercase hexadecimal digits.
     *
     * @param data The bytes to encode.
     * @return The lowercase hexadecimal digits.
     * @throws IllegalArgumentException Thrown if twice the input length exceeds {@link Integer#MAX_VALUE}.
     */
    public static char[] encodeHex(final byte[] data) {
        return encodeHex(data, true);
    }

    /**
     * Encodes each byte as two hexadecimal digits.
     *
     * @param data        The bytes to encode.
     * @param toLowerCase {@code true} converts to lowercase, {@code false} to uppercase.
     * @return The hexadecimal digits in the selected case.
     * @throws IllegalArgumentException Thrown if twice the input length exceeds {@link Integer#MAX_VALUE}.
     * @since 1.4
     */
    public static char[] encodeHex(final byte[] data, final boolean toLowerCase) {
        return encodeHex(data, toAlphabet(toLowerCase));
    }

    /**
     * Encodes each byte as two characters using the supplied alphabet.
     *
     * @param data     The bytes to encode.
     * @param toDigits The output alphabet, which must contain at least 16 characters.
     * @return The encoded characters.
     * @throws IllegalArgumentException Thrown if twice the input length exceeds {@link Integer#MAX_VALUE}.
     * @since 1.4
     */
    protected static char[] encodeHex(final byte[] data, final char[] toDigits) {
        final int dataLength = data.length;
        return encodeHex(data, 0, dataLength, toDigits, new char[getEncodedLength(dataLength)], 0);
    }

    /**
     * Encodes {@code dataLen} bytes from {@code data} starting at {@code dataOffset}.
     *
     * @param data        The source byte array.
     * @param dataOffset  The starting offset in {@code data}.
     * @param dataLen     The number of bytes to encode.
     * @param toLowerCase {@code true} converts to lowercase, {@code false} to uppercase.
     * @return Two hexadecimal digits per byte in the selected case.
     * @throws NullPointerException           Thrown if {@code data} is {@code null}.
     * @throws ArrayIndexOutOfBoundsException Thrown if {@code dataOffset} or {@code dataLen} is negative or the input range extends beyond {@code data}.
     * @throws IllegalArgumentException       Thrown if twice the length of a valid input range exceeds {@link Integer#MAX_VALUE}.
     * @since 1.15
     */
    public static char[] encodeHex(final byte[] data, final int dataOffset, final int dataLen, final boolean toLowerCase) {
        checkRange(data.length, dataOffset, dataLen);
        return encodeHex(data, dataOffset, dataLen, toAlphabet(toLowerCase), new char[getEncodedLength(dataLen)], 0);
    }

    /**
     * Encodes {@code dataLen} bytes from {@code data} into {@code out}, writing two hexadecimal digits per byte.
     *
     * <p>
     * Both array ranges are checked before writing any characters.
     * </p>
     *
     * @param data        The source byte array.
     * @param dataOffset  The starting offset in {@code data}.
     * @param dataLen     The number of bytes to encode.
     * @param toLowerCase {@code true} converts to lowercase, {@code false} to uppercase.
     * @param out         The destination character array.
     * @param outOffset   The starting offset in {@code out}.
     * @throws NullPointerException           Thrown if {@code data} or {@code out} is {@code null}.
     * @throws ArrayIndexOutOfBoundsException Thrown for an invalid input range, or for an invalid output range when the encoded length fits in an {@code int}.
     * @throws IllegalArgumentException       Thrown if twice the length of a valid input range exceeds {@link Integer#MAX_VALUE}.
     * @since 1.15
     */
    public static void encodeHex(final byte[] data, final int dataOffset, final int dataLen, final boolean toLowerCase, final char[] out, final int outOffset) {
        checkRange(data.length, dataOffset, dataLen);
        checkRange(out.length, outOffset, getEncodedLength(dataLen));
        encodeHex(data, dataOffset, dataLen, toAlphabet(toLowerCase), out, outOffset);
    }

    /**
     * Encodes a validated input range into a validated output range.
     *
     * @param data       The source byte array.
     * @param dataOffset The starting offset in {@code data}.
     * @param dataLen    The number of bytes to encode.
     * @param toDigits   The output alphabet, which must contain at least 16 characters.
     * @param out        The destination character array.
     * @param outOffset  The starting offset in {@code out}.
     * @return The destination array.
     */
    private static char[] encodeHex(final byte[] data, final int dataOffset, final int dataLen, final char[] toDigits, final char[] out, final int outOffset) {
        final int end = dataOffset + dataLen;
        for (int i = dataOffset, j = outOffset; i < end; i++) {
            out[j++] = toDigits[(0xF0 & data[i]) >>> 4];
            out[j++] = toDigits[0x0F & data[i]];
        }
        return out;
    }

    /**
     * Encodes each remaining byte in the buffer as two lowercase hexadecimal digits.
     *
     * @param data The input buffer. Encoding advances its position to its limit.
     * @return The lowercase hexadecimal digits.
     * @throws IllegalArgumentException Thrown if twice the number of remaining bytes exceeds {@link Integer#MAX_VALUE}.
     *                                  The buffer position is unchanged in this case.
     * @since 1.11
     */
    public static char[] encodeHex(final ByteBuffer data) {
        return encodeHex(data, true);
    }

    /**
     * Encodes each remaining byte in the buffer as two hexadecimal digits.
     *
     * @param data        The input buffer. Encoding advances its position to its limit.
     * @param toLowerCase {@code true} converts to lowercase, {@code false} to uppercase.
     * @return The hexadecimal digits in the selected case.
     * @throws IllegalArgumentException Thrown if twice the number of remaining bytes exceeds {@link Integer#MAX_VALUE}.
     *                                  The buffer position is unchanged in this case.
     * @since 1.11
     */
    public static char[] encodeHex(final ByteBuffer data, final boolean toLowerCase) {
        return encodeHex(data, toAlphabet(toLowerCase));
    }

    /**
     * Encodes each remaining byte in the buffer as two characters using the supplied alphabet.
     *
     * @param byteBuffer The input buffer. Encoding advances its position to its limit.
     * @param toDigits   The output alphabet, which must contain at least 16 characters.
     * @return The encoded characters.
     * @throws IllegalArgumentException Thrown if twice the number of remaining bytes exceeds {@link Integer#MAX_VALUE}.
     *                                  The buffer position is unchanged in this case.
     * @since 1.11
     */
    protected static char[] encodeHex(final ByteBuffer byteBuffer, final char[] toDigits) {
        final int length = byteBuffer.remaining();
        final char[] out = new char[getEncodedLength(length)];
        return encodeHex(toByteArray(byteBuffer), 0, length, toDigits, out, 0);
    }

    /**
     * Converts an array of bytes into a String representing the hexadecimal values of each byte in order. The returned
     * String will be double the length of the passed array, as it takes two characters to represent any given byte.
     *
     * @param data A byte[] to convert to hexadecimal characters.
     * @return A String containing lower-case hexadecimal characters.
     * @throws IllegalArgumentException Thrown if twice the input length exceeds {@link Integer#MAX_VALUE}.
     * @since 1.4
     */
    public static String encodeHexString(final byte[] data) {
        return new String(encodeHex(data));
    }

    /**
     * Converts an array of bytes into a String representing the hexadecimal values of each byte in order. The returned
     * String will be double the length of the passed array, as it takes two characters to represent any given byte.
     *
     * @param data        A byte[] to convert to hexadecimal characters.
     * @param toLowerCase {@code true} converts to lowercase, {@code false} to uppercase.
     * @return A string containing hexadecimal digits in the selected case.
     * @throws IllegalArgumentException Thrown if twice the input length exceeds {@link Integer#MAX_VALUE}.
     * @since 1.11
     */
    public static String encodeHexString(final byte[] data, final boolean toLowerCase) {
        return new String(encodeHex(data, toLowerCase));
    }

    /**
     * Encodes the remaining bytes in the buffer as a lowercase hexadecimal string.
     *
     * @param data The input buffer. Encoding advances its position to its limit.
     * @return A string containing two lowercase hexadecimal digits per byte.
     * @throws IllegalArgumentException Thrown if twice the number of remaining bytes exceeds {@link Integer#MAX_VALUE}.
     *                                  The buffer position is unchanged in this case.
     * @since 1.11
     */
    public static String encodeHexString(final ByteBuffer data) {
        return new String(encodeHex(data));
    }

    /**
     * Encodes the remaining bytes in the buffer as a hexadecimal string.
     *
     * @param data        The input buffer. Encoding advances its position to its limit.
     * @param toLowerCase {@code true} converts to lowercase, {@code false} to uppercase.
     * @return A string containing hexadecimal digits in the selected case.
     * @throws IllegalArgumentException Thrown if twice the number of remaining bytes exceeds {@link Integer#MAX_VALUE}.
     *                                  The buffer position is unchanged in this case.
     * @since 1.11
     */
    public static String encodeHexString(final ByteBuffer data, final boolean toLowerCase) {
        return new String(encodeHex(data, toLowerCase));
    }

    /**
     * Gets the number of characters required to encode the given number of bytes.
     *
     * @param length The number of input bytes.
     * @return Twice the input length.
     * @throws IllegalArgumentException Thrown if the length is negative or the character count exceeds {@link Integer#MAX_VALUE}.
     */
    static int getEncodedLength(final int length) {
        if (length < 0 || length > Integer.MAX_VALUE / 2) {
            throw new IllegalArgumentException("Invalid input length for hexadecimal encoding: " + length);
        }
        return length * 2;
    }

    /**
     * Converts a boolean to an alphabet.
     *
     * @param toLowerCase true for lowercase, false for uppercase.
     * @return An alphabet.
     */
    private static char[] toAlphabet(final boolean toLowerCase) {
        return toLowerCase ? DIGITS_LOWER : DIGITS_UPPER;
    }

    /**
     * Convert the byte buffer to a byte array. All bytes identified by
     * {@link ByteBuffer#remaining()} will be used.
     *
     * @param byteBuffer The byte buffer.
     * @return The byte[].
     */
    private static byte[] toByteArray(final ByteBuffer byteBuffer) {
        final int remaining = byteBuffer.remaining();
        // Use the underlying buffer if possible
        if (byteBuffer.hasArray()) {
            final byte[] byteArray = byteBuffer.array();
            if (remaining == byteArray.length) {
                byteBuffer.position(remaining);
                return byteArray;
            }
        }
        // Copy the bytes
        final byte[] byteArray = new byte[remaining];
        byteBuffer.get(byteArray);
        return byteArray;
    }

    /**
     * Converts a hexadecimal character to an integer.
     *
     * <p>
     * Only the ASCII characters {@code '0'} to {@code '9'}, {@code 'A'} to {@code 'F'} and {@code 'a'} to {@code 'f'} are accepted. Other Unicode digits,
     * such as fullwidth or Arabic-Indic digits, are rejected even though {@link Character#digit(char, int)} would accept them. These alternate spellings
     * can bypass textual blocklists or replay caches that compare hexadecimal strings without decoding or normalizing them first.
     * </p>
     *
     * @param ch    A character to convert to an integer digit.
     * @param index The index of the character in the source.
     * @return An integer.
     * @throws DecoderException Thrown if ch is an illegal hexadecimal character.
     */
    protected static int toDigit(final char ch, final int index) throws DecoderException {
        final int digit;
        if (ch >= '0' && ch <= '9') {
            digit = ch - '0';
        } else if (ch >= 'A' && ch <= 'F') {
            digit = ch - 'A' + 10;
        } else if (ch >= 'a' && ch <= 'f') {
            digit = ch - 'a' + 10;
        } else {
            digit = -1;
        }
        if (digit == -1) {
            throw new DecoderException("Illegal hexadecimal character 0x%02X at index %,d.", ch & 0xFFFF, index);
        }
        return digit;
    }

    private final Charset charset;

    /**
     * Creates a new codec with the default charset name {@link #DEFAULT_CHARSET}
     */
    public Hex() {
        // use default encoding
        this.charset = DEFAULT_CHARSET;
    }

    /**
     * Creates a new codec with the given Charset.
     *
     * @param charset The charset, or {@code null} to use {@link Charset#defaultCharset()}.
     * @since 1.7
     */
    public Hex(final Charset charset) {
        this.charset = Charsets.toCharset(charset);
    }

    /**
     * Creates a new codec with the given charset name.
     *
     * @param charsetName The charset name, or {@code null} to use {@link Charset#defaultCharset()}.
     * @throws IllegalCharsetNameException Thrown if the given charset name is illegal.
     * @throws UnsupportedCharsetException Thrown if no support for the named charset is available in this instance of the Java virtual machine.
     * @since 1.4
     * @since 1.7 throws UnsupportedCharsetException if the named charset is unavailable
     */
    public Hex(final String charsetName) {
        this(Charsets.toCharset(charsetName));
    }

    /**
     * Converts an array of character bytes representing hexadecimal values into an array of bytes of those same values.
     * The returned array will be half the length of the passed array, as it takes two characters to represent any given
     * byte. An exception is thrown if the passed char array has an odd number of elements.
     *
     * @param array An array of character bytes containing hexadecimal digits.
     * @return A byte array containing binary data decoded from the supplied byte array (representing characters).
     * @throws DecoderException Thrown if an odd number of characters is supplied to this function.
     * @see #decodeHex(char[])
     */
    @Override
    public byte[] decode(final byte[] array) throws DecoderException {
        return decodeHex(new String(array, getCharset()).toCharArray());
    }

    /**
     * Converts a buffer of character bytes representing hexadecimal values into an array of bytes of those same values.
     * The returned array will be half the length of the passed array, as it takes two characters to represent any given
     * byte. An exception is thrown if the passed char array has an odd number of elements.
     *
     * <p>
     * All bytes identified by {@link ByteBuffer#remaining()} will be used; after this method
     * the value {@link ByteBuffer#remaining() remaining()} will be zero.
     * </p>
     *
     * @param buffer An array of character bytes containing hexadecimal digits.
     * @return A byte array containing binary data decoded from the supplied byte array (representing characters).
     * @throws DecoderException Thrown if an odd number of characters is supplied to this function.
     * @see #decodeHex(char[])
     * @since 1.11
     */
    public byte[] decode(final ByteBuffer buffer) throws DecoderException {
        return decodeHex(new String(toByteArray(buffer), getCharset()).toCharArray());
    }

    /**
     * Converts a String or an array of character bytes representing hexadecimal values into an array of bytes of those
     * same values. The returned array will be half the length of the passed String or array, as it takes two characters
     * to represent any given byte. An exception is thrown if the passed char array has an odd number of elements.
     *
     * @param object A String, ByteBuffer, byte[], or an array of character bytes containing hexadecimal digits.
     * @return A byte array containing binary data decoded from the supplied byte array (representing characters).
     * @throws DecoderException Thrown if an odd number of characters is supplied to this function or the object is not
     *                          a String or char[].
     * @see #decodeHex(char[])
     */
    @Override
    public Object decode(final Object object) throws DecoderException {
        if (object instanceof String) {
            return decode(((String) object).toCharArray());
        }
        if (object instanceof byte[]) {
            return decode((byte[]) object);
        }
        if (object instanceof ByteBuffer) {
            return decode((ByteBuffer) object);
        }
        try {
            return decodeHex((char[]) object);
        } catch (final ClassCastException e) {
            throw new DecoderException(e.getMessage(), e);
        }
    }

    /**
     * Encodes each byte as two lowercase hexadecimal digits, then converts the digits to bytes using {@link #getCharset()}.
     *
     * @param array The bytes to encode.
     * @return The hexadecimal digits encoded in the configured charset.
     * @throws IllegalArgumentException Thrown if twice the input length exceeds {@link Integer#MAX_VALUE}.
     * @since 1.7 No longer throws IllegalStateException if the charsetName is invalid.
     * @see #encodeHex(byte[])
     */
    @Override
    public byte[] encode(final byte[] array) {
        return encodeHexString(array).getBytes(getCharset());
    }

    /**
     * Encodes each remaining byte in the buffer as two lowercase hexadecimal digits, then converts the digits to bytes using {@link #getCharset()}.
     *
     * @param array The input buffer. Encoding advances its position to its limit.
     * @return The hexadecimal digits encoded in the configured charset.
     * @throws IllegalArgumentException Thrown if twice the number of remaining bytes exceeds {@link Integer#MAX_VALUE}.
     *                                  The buffer position is unchanged in this case.
     * @since 1.11
     * @see #encodeHex(ByteBuffer)
     */
    public byte[] encode(final ByteBuffer array) {
        return encodeHexString(array).getBytes(getCharset());
    }

    /**
     * Encodes a string, byte array, or byte buffer as lowercase hexadecimal digits.
     *
     * <p>
     * Strings are converted to bytes using {@link #getCharset()}. For a {@link ByteBuffer}, encoding consumes the remaining bytes and advances the
     * position to the limit. If the encoded length exceeds {@link Integer#MAX_VALUE}, the buffer position is unchanged.
     * </p>
     *
     * @param object A {@link String}, {@code byte[]}, or {@link ByteBuffer} to encode.
     * @return A {@code char[]} containing two lowercase hexadecimal digits per input byte.
     * @throws EncoderException         Thrown if the input type is unsupported.
     * @throws IllegalArgumentException Thrown if twice the number of input bytes exceeds {@link Integer#MAX_VALUE}.
     * @see #encodeHex(byte[])
     * @see #encodeHex(ByteBuffer)
     */
    @Override
    public Object encode(final Object object) throws EncoderException {
        final byte[] byteArray;
        if (object instanceof String) {
            byteArray = ((String) object).getBytes(getCharset());
        } else if (object instanceof ByteBuffer) {
            return encodeHex((ByteBuffer) object);
        } else {
            try {
                byteArray = (byte[]) object;
            } catch (final ClassCastException e) {
                throw new EncoderException(e.getMessage(), e);
            }
        }
        return encodeHex(byteArray);
    }

    /**
     * Gets the charset.
     *
     * @return The charset.
     * @since 1.7
     */
    public Charset getCharset() {
        return this.charset;
    }

    /**
     * Gets the charset name.
     *
     * @return The charset name.
     * @since 1.4
     */
    public String getCharsetName() {
        return this.charset.name();
    }

    /**
     * Returns a string representation of the object, which includes the charset name.
     *
     * @return A string representation of the object.
     */
    @Override
    public String toString() {
        return super.toString() + "[charsetName=" + this.charset + "]";
    }
}
