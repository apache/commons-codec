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

import java.util.Arrays;

import org.apache.commons.codec.CodecPolicy;

/**
 * Provides Base32 encoding and decoding as defined by <a href="https://www.ietf.org/rfc/rfc4648.txt">RFC 4648</a>.
 *
 * <p>
 * The default encoder uses the Base32 alphabet, {@code '='} padding, and no line breaks. Use {@link Builder} to select Base32 Hex or a custom
 * alphabet. Positive line lengths are rounded down to a multiple of eight. The default line separator is CRLF.
 * </p>
 *
 * <p>
 * Lenient decoding (the default) stops at the first padding byte or the end of the input and discards any bits left over after the last complete byte.
 * A single digit in the final block supplies only five bits, so it produces no output. Strict decoding rejects a final block with a single digit.
 * </p>
 *
 * <p>
 * This class is thread-safe.
 * </p>
 *
 * <p>
 * The following example selects the Base32 Hex alphabet and strict decoding.
 * </p>
 *
 * <pre>
 * Base32 base32 = Base32.builder()
 *     .setHexEncodeTable(true)
 *     .setDecodingPolicy(CodecPolicy.STRICT)
 *     .get();
 * </pre>
 *
 * @see Base32InputStream
 * @see Base32OutputStream
 * @see <a href="https://www.ietf.org/rfc/rfc4648.txt">RFC 4648</a>
 * @since 1.5
 */
public class Base32 extends BaseNCodec {

    /**
     * Builds {@link Base32} instances.
     *
     * <p>
     * Use {@link #setDecodeTable(byte[])} to assign digits from 0 through 31 to input bytes. A value of {@code -1} marks an unmapped byte.
     * Lenient decoding accepts aliases, stops at padding, and ignores other unmapped bytes. Strict decoding requires the configured encoding alphabet.
     * </p>
     *
     * <p>
     * Passing {@code null} to {@link #setDecodeTable(byte[])} restores the decode table for the current alphabet, including case-insensitive decoding
     * for the built-in Base32 and Base32 Hex alphabets in lenient mode. Calling {@link #setEncodeTable(byte...)} replaces any custom decode table.
     * </p>
     *
     * <p>
     * Both {@link #setHexEncodeTable(boolean)} and {@link #setHexDecodeTable(boolean)} replace the encode and decode tables.
     * Passing {@code true} selects Base32 Hex. Passing {@code false} to either method restores standard Base32.
     * </p>
     *
     * @since 1.17.0
     */
    public static class Builder extends AbstractBuilder<Base32, Builder> {

        /**
         * Constructs a new instance using <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32
         * Alphabet</a>.
         */
        public Builder() {
            super(ENCODE_TABLE);
            setDecodeTableRaw(DECODE_TABLE);
            setEncodeTableRaw(ENCODE_TABLE);
            setEncodedBlockSize(BYTES_PER_ENCODED_BLOCK);
            setUnencodedBlockSize(BYTES_PER_UNENCODED_BLOCK);
        }

        /**
         * Builds a Base32 codec with the current settings.
         *
         * @return A new Base32 codec.
         * @throws IllegalArgumentException Thrown if the padding byte is whitespace or a digit in either table, or if the requested line length is
         *                                  positive and the separator contains the padding byte or a digit in either table.
         */
        @Override
        public Base32 get() {
            return new Base32(this);
        }

        @Override
        Builder setDecodeTableRaw(final byte[] decodeTable) {
            return super.setDecodeTableRaw(decodeTable != null ? decodeTable : toDecodeTable(getEncodeTable()));
        }

        /**
         * Sets the encode table and derives the matching decode table.
         * <p>
         * The RFC 4648 Base32 and Base32 Hex tables keep their case-insensitive decoders in lenient mode. Strict decoding requires the encoding alphabet.
         * </p>
         *
         * @param encodeTable The encode table with exactly 32 unique entries, null resets to the default.
         * @return {@code this} instance.
         * @throws IllegalArgumentException Thrown if the encode table does not contain exactly 32 unique entries.
         */
        @Override
        public Builder setEncodeTable(final byte... encodeTable) {
            super.setDecodeTableRaw(toDecodeTable(encodeTable));
            return super.setEncodeTable(encodeTable);
        }

        /**
         * Sets the encode and decode tables for Base32 Hex or standard Base32.
         *
         * <p>
         * This method is equivalent to {@link #setHexEncodeTable(boolean)} and replaces any custom encode or decode table.
         * </p>
         *
         * @param useHex {@code true} to select Base32 Hex, {@code false} to restore standard Base32.
         * @return {@code this} instance.
         * @since 1.18.0
         */
        public Builder setHexDecodeTable(final boolean useHex) {
            return setEncodeTable(encodeTable(useHex));
        }

        /**
         * Sets the encode and decode tables for Base32 Hex or standard Base32.
         *
         * <p>
         * This method is equivalent to {@link #setHexDecodeTable(boolean)} and replaces any custom encode or decode table.
         * </p>
         *
         * @param useHex {@code true} to select <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">Base32 Hex (RFC 4648, Section 7)</a>,
         *               {@code false} to restore <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">standard Base32 (RFC 4648, Section 6)</a>.
         * @return {@code this} instance.
         * @since 1.18.0
         */
        public Builder setHexEncodeTable(final boolean useHex) {
            return setEncodeTable(encodeTable(useHex));
        }
    }

    /**
     * BASE32 characters are 5 bits in length. They are formed by taking a block of five octets to form a 40-bit string, which is converted into eight BASE32
     * characters.
     */
    private static final int BITS_PER_ENCODED_BYTE = 5;

    private static final int BYTES_PER_ENCODED_BLOCK = 8;
    private static final int BYTES_PER_UNENCODED_BLOCK = 5;
    private static final int DECODING_TABLE_LENGTH = 256;
    private static final int ENCODING_TABLE_LENGTH = 1 << BITS_PER_ENCODED_BYTE;

    /**
     * This array is a lookup table that translates Unicode characters drawn from the "Base32 Alphabet" (as specified in Table 3 of RFC 4648) into their 5-bit
     * positive integer equivalents. Characters that are not in the Base32 alphabet but fall within the bounds of the array are translated to -1.
     */
    // @formatter:off
    private static final byte[] DECODE_TABLE = {
         //  0   1   2   3   4   5   6   7   8   9   A   B   C   D   E   F
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 00-0f
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 10-1f
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 20-2f
            -1, -1, 26, 27, 28, 29, 30, 31, -1, -1, -1, -1, -1, -1, -1, -1, // 30-3f 2-7
            -1,  0,  1,  2,  3,  4,  5,  6,  7,  8,  9, 10, 11, 12, 13, 14, // 40-4f A-O
            15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25,                     // 50-5a P-Z
                                                        -1, -1, -1, -1, -1, // 5b-5f
            -1,  0,  1,  2,  3,  4,  5,  6,  7,  8,  9, 10, 11, 12, 13, 14, // 60-6f a-o
            15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25,                     // 70-7a p-z
    };
    // @formatter:on

    /**
     * This array is a lookup table that translates 5-bit positive integer index values into their "Base32 Alphabet" equivalents as specified in
     * <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32 Alphabet</a>.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32 Alphabet</a>
     */
    // @formatter:off
    private static final byte[] ENCODE_TABLE = {
            'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M',
            'N', 'O', 'P', 'Q', 'R', 'S', 'T', 'U', 'V', 'W', 'X', 'Y', 'Z',
            '2', '3', '4', '5', '6', '7',
    };
    // @formatter:on

    /**
     * This array is a lookup table that translates Unicode characters drawn from the "Base32 Hex Alphabet" (as specified in Table 4 of RFC 4648) into their
     * 5-bit positive integer equivalents. Characters that are not in the Base32 Hex alphabet but fall within the bounds of the array are translated to -1.
     */
    // @formatter:off
    private static final byte[] HEX_DECODE_TABLE = {
         //  0   1   2   3   4   5   6   7   8   9   A   B   C   D   E   F
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 00-0f
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 10-1f
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 20-2f
             0,  1,  2,  3,  4,  5,  6,  7,  8,  9, -1, -1, -1, -1, -1, -1, // 30-3f 0-9
            -1, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, // 40-4f A-O
            25, 26, 27, 28, 29, 30, 31,                                     // 50-56 P-V
                                        -1, -1, -1, -1, -1, -1, -1, -1, -1, // 57-5f
            -1, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, // 60-6f a-o
            25, 26, 27, 28, 29, 30, 31                                      // 70-76 p-v
    };
    // @formatter:on

    /**
     * This array is a lookup table that translates 5-bit positive integer index values into their "Base 32 Encoding with Extended Hex Alphabet" equivalents as
     * specified in <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with Extended Hex
     * Alphabet</a>.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with Extended Hex Alphabet</a>
     */
    // @formatter:off
    private static final byte[] HEX_ENCODE_TABLE = {
            '0', '1', '2', '3', '4', '5', '6', '7', '8', '9',
            'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H', 'I', 'J', 'K', 'L', 'M',
            'N', 'O', 'P', 'Q', 'R', 'S', 'T', 'U', 'V',
    };
    // @formatter:on

    /** Mask used to extract 5 bits, used when encoding Base32 bytes */
    private static final int MASK_5_BITS = 0x1f;

    /** Mask used to extract 4 bits, used when decoding final trailing character. */
    private static final long MASK_4_BITS = 0x0fL;

    /** Mask used to extract 3 bits, used when decoding final trailing character. */
    private static final long MASK_3_BITS = 0x07L;

    /** Mask used to extract 2 bits, used when decoding final trailing character. */
    private static final long MASK_2_BITS = 0x03L;

    /** Mask used to extract 1 bits, used when decoding final trailing character. */
    private static final long MASK_1_BITS = 0x01L;

    // The static final fields above are used for the original static byte[] methods on Base32.
    // The private member fields below are used with the new streaming approach, which requires
    // some state be preserved between calls of encode() and decode().

    /**
     * Creates a new {@link Builder} with the standard Base32 alphabet and lenient decoding.
     *
     * @return A new Builder.
     * @since 1.17.0
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Calculates a decode table for a given encode table.
     *
     * @param encodeTable that is used to determine decode lookup table.
     * @return A new decode table.
     * @throws IllegalArgumentException Thrown if the encode table does not contain exactly 32 unique entries.
     */
    private static byte[] calculateDecodeTable(final byte[] encodeTable) {
        if (encodeTable.length != ENCODING_TABLE_LENGTH) {
            throw new IllegalArgumentException("encodeTable must have exactly 32 entries.");
        }
        final byte[] decodeTable = new byte[DECODING_TABLE_LENGTH];
        Arrays.fill(decodeTable, (byte) -1);
        for (int i = 0; i < encodeTable.length; i++) {
            final int encodedByte = encodeTable[i] & 0xff;
            if (decodeTable[encodedByte] != -1) {
                throw new IllegalArgumentException("encodeTable must not contain duplicate entries.");
            }
            decodeTable[encodedByte] = (byte) i;
        }
        return decodeTable;
    }

    private static byte[] decodeTable(final boolean useHex) {
        return useHex ? HEX_DECODE_TABLE : DECODE_TABLE;
    }

    /**
     * Gets the encoding table that matches {@code useHex}.
     *
     * @param useHex
     *               <ul>
     *               <li>If true, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with
     *               Extended Hex Alphabet</a></li>
     *               <li>If false, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32
     *               Alphabet</a></li>
     *               </ul>
     * @return The encoding table that matches {@code useHex}.
     */
    private static byte[] encodeTable(final boolean useHex) {
        return useHex ? HEX_ENCODE_TABLE : ENCODE_TABLE;
    }

    /**
     * Gets the decode table that matches the given encode table.
     *
     * @param encodeTable that is used to determine decode lookup table.
     * @return The matching decode table.
     */
    private static byte[] toDecodeTable(final byte[] encodeTable) {
        final byte[] table = encodeTable != null ? encodeTable : ENCODE_TABLE;
        if (Arrays.equals(table, ENCODE_TABLE)) {
            return DECODE_TABLE;
        }
        if (Arrays.equals(table, HEX_ENCODE_TABLE)) {
            return HEX_DECODE_TABLE;
        }
        return calculateDecodeTable(table);
    }

    /**
     * Number of bytes to reserve for an encoded block, including any line separator.
     */
    private final int encodeSize;

    /**
     * Line separator for encoding and strict decoding. Only used if lineLength &gt; 0.
     */
    private final byte[] lineSeparator;

    /**
     * Constructs a Base32 codec used for decoding and encoding.
     * <p>
     * When encoding the line length is 0 (no chunking).
     * </p>
     */
    public Base32() {
        this(false);
    }

    /**
     * Constructs a Base32 codec used for decoding and encoding.
     * <p>
     * When encoding the line length is 0 (no chunking).
     * </p>
     *
     * @param useHex
     *               <ul>
     *               <li>If true, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with
     *               Extended Hex Alphabet</a></li>
     *               <li>If false, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32
     *               Alphabet</a></li>
     *               </ul>
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final boolean useHex) {
        this(0, null, useHex, PAD_DEFAULT);
    }

    /**
     * Constructs a Base32 codec used for decoding and encoding.
     * <p>
     * When encoding the line length is 0 (no chunking).
     * </p>
     *
     * @param useHex
     *               <ul>
     *               <li>If true, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with
     *               Extended Hex Alphabet</a></li>
     *               <li>If false, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32
     *               Alphabet</a></li>
     *               </ul>
     * @param padding The padding byte.
     * @throws IllegalArgumentException Thrown if the padding byte is whitespace, a Base32 digit, or a decoding alias.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final boolean useHex, final byte padding) {
        this(0, null, useHex, padding);
    }

    private Base32(final Builder builder) {
        super(builder);
        if (builder.getLineLength() > 0) {
            final byte[] lineSeparator = builder.getLineSeparator();
            // Must be done after initializing the tables
            if (containsAlphabetOrPad(lineSeparator)) {
                final String sep = StringUtils.newStringUtf8(lineSeparator);
                throw new IllegalArgumentException("lineSeparator must not contain Base32 characters: [" + sep + "]");
            }
            this.encodeSize = BYTES_PER_ENCODED_BLOCK + lineSeparator.length;
            this.lineSeparator = lineSeparator;
        } else {
            this.encodeSize = BYTES_PER_ENCODED_BLOCK;
            this.lineSeparator = null;
        }
        if (isInAlphabet(pad) || isInEncodeTable(pad) || Character.isWhitespace(pad)) {
            throw new IllegalArgumentException("pad must not be in alphabet or whitespace");
        }
    }

    /**
     * Constructs a Base32 codec used for decoding and encoding.
     * <p>
     * When encoding the line length is 0 (no chunking).
     * </p>
     *
     * @param pad The padding byte.
     * @throws IllegalArgumentException Thrown if the padding byte is whitespace, a Base32 digit, or a decoding alias.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final byte pad) {
        this(false, pad);
    }

    /**
     * Constructs a Base32 codec used for decoding and encoding.
     * <p>
     * When encoding the line length is given in the constructor, the line separator is CRLF.
     * </p>
     *
     * @param lineLength Each line of encoded data will be at most of the given length (rounded down to the nearest multiple of 8). If lineLength &lt;= 0, then
     *                   the output will not be divided into lines (chunks). Ignored when decoding leniently.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final int lineLength) {
        this(lineLength, CHUNK_SEPARATOR);
    }

    /**
     * Constructs a Base32 codec used for decoding and encoding.
     * <p>
     * When encoding the line length and line separator are given in the constructor.
     * </p>
     * <p>
     * Line lengths that aren't multiples of 8 will still essentially end up being multiples of 8 in the encoded data.
     * </p>
     *
     * @param lineLength    Each line of encoded data will be at most of the given length (rounded down to the nearest multiple of 8). If lineLength &lt;= 0,
     *                      then the output will not be divided into lines (chunks). Ignored when decoding leniently.
     * @param lineSeparator The bytes ending each line. A null or empty array disables chunking.
     * @throws IllegalArgumentException Thrown if the line length is positive and the separator contains a Base32 digit, a decoding alias, or padding.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final int lineLength, final byte[] lineSeparator) {
        this(lineLength, lineSeparator, false, PAD_DEFAULT);
    }

    /**
     * Constructs a Base32 / Base32 Hex codec used for decoding and encoding.
     * <p>
     * When encoding the line length and line separator are given in the constructor.
     * </p>
     * <p>
     * Line lengths that aren't multiples of 8 will still essentially end up being multiples of 8 in the encoded data.
     * </p>
     *
     * @param lineLength    Each line of encoded data will be at most of the given length (rounded down to the nearest multiple of 8). If lineLength &lt;= 0,
     *                      then the output will not be divided into lines (chunks). Ignored when decoding leniently.
     * @param lineSeparator The bytes ending each line. A null or empty array disables chunking.
     * @param useHex
     *               <ul>
     *               <li>If true, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with
     *               Extended Hex Alphabet</a></li>
     *               <li>If false, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32
     *               Alphabet</a></li>
     *               </ul>
     * @throws IllegalArgumentException Thrown if the line length is positive and the separator contains a Base32 digit, a decoding alias, or padding.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final int lineLength, final byte[] lineSeparator, final boolean useHex) {
        this(lineLength, lineSeparator, useHex, PAD_DEFAULT);
    }

    /**
     * Constructs a Base32 / Base32 Hex codec used for decoding and encoding.
     * <p>
     * When encoding the line length and line separator are given in the constructor.
     * </p>
     * <p>
     * Line lengths that aren't multiples of 8 will still essentially end up being multiples of 8 in the encoded data.
     * </p>
     *
     * @param lineLength    Each line of encoded data will be at most of the given length (rounded down to the nearest multiple of 8). If lineLength &lt;= 0,
     *                      then the output will not be divided into lines (chunks). Ignored when decoding leniently.
     * @param lineSeparator The bytes ending each line. A null or empty array disables chunking.
     * @param useHex
     *               <ul>
     *               <li>If true, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with
     *               Extended Hex Alphabet</a></li>
     *               <li>If false, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32
     *               Alphabet</a></li>
     *               </ul>
     * @param padding       The padding byte.
     * @throws IllegalArgumentException Thrown if the padding byte is whitespace, a Base32 digit, or a decoding alias, or if the line length is positive
     *                                  and the separator contains a Base32 digit, a decoding alias, or the padding byte.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final int lineLength, final byte[] lineSeparator, final boolean useHex, final byte padding) {
        this(lineLength, lineSeparator, useHex, padding, DECODING_POLICY_DEFAULT);
    }

    /**
     * Constructs a Base32 / Base32 Hex codec used for decoding and encoding.
     * <p>
     * When encoding the line length and line separator are given in the constructor.
     * </p>
     * <p>
     * Line lengths that aren't multiples of 8 will still essentially end up being multiples of 8 in the encoded data.
     * </p>
     *
     * @param lineLength     Each line of encoded data will be at most of the given length (rounded down to the nearest multiple of 8). If lineLength &lt;= 0,
     *                       then the output will not be divided into lines (chunks). Ignored when decoding leniently.
     * @param lineSeparator  The bytes ending each line. A null or empty array disables chunking.
     * @param useHex
     *               <ul>
     *               <li>If true, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-7">RFC 4648 Section 7, Table 4: Base 32 Encoding with
     *               Extended Hex Alphabet</a></li>
     *               <li>If false, then use <a href="https://datatracker.ietf.org/doc/html/rfc4648#section-6">RFC 4648 Section 6, Table 3: The Base 32
     *               Alphabet</a></li>
     *               </ul>
     * @param padding        The padding byte.
     * @param decodingPolicy The decoding policy.
     * @throws IllegalArgumentException Thrown if the padding byte is whitespace, a Base32 digit, or a decoding alias, or if the line length is positive
     *                                  and the separator contains a Base32 digit, a decoding alias, or the padding byte.
     * @since 1.15
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32(final int lineLength, final byte[] lineSeparator, final boolean useHex, final byte padding, final CodecPolicy decodingPolicy) {
        // @formatter:off
        this(builder()
                .setLineLength(lineLength)
                .setLineSeparator(lineSeparator != null ? lineSeparator : EMPTY_BYTE_ARRAY)
                .setDecodeTableRaw(decodeTable(useHex))
                .setEncodeTableRaw(encodeTable(useHex))
                .setPadding(padding)
                .setDecodingPolicy(decodingPolicy));
        // @formatter:on
    }

    /**
     * Decodes Base32 input into the context buffer.
     *
     * <p>
     * Lenient decoding ignores unmapped bytes other than padding and emits only complete bytes at the first padding byte or EOF.
     * Strict decoding requires the canonical alphabet, padding, and line separators produced by this encoder and validates the final block at EOF.
     * </p>
     *
     * @param input   The Base32 data to decode.
     * @param inPos   Position to start reading data from.
     * @param inAvail Number of input bytes to decode, or {@link #EOF} to finish decoding.
     * @param context The context to be used.
     * @throws IllegalArgumentException Thrown when a problem is detected processing data.
     */
    @Override
    void decode(final byte[] input, int inPos, final int inAvail, final Context context) {
        // package protected for access from I/O streams
        if (context.eof) {
            return;
        }
        if (inAvail < 0) {
            context.eof = true;
            if (isStrictDecoding()) {
                validateCanonicalEnd(true, context);
            }
        }
        for (int i = 0; i < inAvail; i++) {
            final int b = input[inPos++] & 0xff;
            if (isStrictDecoding()) {
                if (!validateCanonicalByte(b, lineSeparator, true, context)) {
                    continue;
                }
            } else if (b == (pad & 0xff)) {
                // We're done.
                context.eof = true;
                break;
            }
            if (b < this.decodeTable.length) {
                final int result = this.decodeTable[b];
                if (result >= 0) {
                    context.modulus = (context.modulus + 1) % BYTES_PER_ENCODED_BLOCK;
                    // collect decoded bytes
                    context.lbitWorkArea = (context.lbitWorkArea << BITS_PER_ENCODED_BYTE) + result;
                    if (context.modulus == 0) { // we can output the 5 bytes
                        final byte[] buffer = ensureBufferSize(BYTES_PER_UNENCODED_BLOCK, context);
                        buffer[context.pos++] = (byte) (context.lbitWorkArea >> 32 & MASK_8BITS);
                        buffer[context.pos++] = (byte) (context.lbitWorkArea >> 24 & MASK_8BITS);
                        buffer[context.pos++] = (byte) (context.lbitWorkArea >> 16 & MASK_8BITS);
                        buffer[context.pos++] = (byte) (context.lbitWorkArea >> 8 & MASK_8BITS);
                        buffer[context.pos++] = (byte) (context.lbitWorkArea & MASK_8BITS);
                    }
                }
            }
        }
        // Strict decoding waits for physical EOF to validate the complete input.
        // Lenient decoding also treats the first padding byte as EOF.
        if (context.eof && context.modulus > 0) { // if modulus == 0, nothing to do
            final byte[] buffer;
            // Only 2, 4, 5 or 7 digits can form a valid partial block. Lenient decoding keeps all complete bytes.
            switch (context.modulus) {
            case 1: // Five bits cannot form a byte.
                validateTrailingCharacters();
                break;
            case 2: // 10 bits, drop 2 and output one byte
                validateCharacter(MASK_2_BITS, context);
                buffer = ensureBufferSize(1, context);
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 2 & MASK_8BITS);
                break;
            case 3: // 15 bits, drop 7 and output 1 byte, or raise an exception
                validateTrailingCharacters();
                // Not possible from a valid encoding but decode anyway
                buffer = ensureBufferSize(1, context);
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 7 & MASK_8BITS);
                break;
            case 4: // 20 bits = 2*8 + 4
                validateCharacter(MASK_4_BITS, context);
                buffer = ensureBufferSize(2, context);
                context.lbitWorkArea = context.lbitWorkArea >> 4; // drop 4 bits
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 8 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea & MASK_8BITS);
                break;
            case 5: // 25 bits = 3*8 + 1
                validateCharacter(MASK_1_BITS, context);
                buffer = ensureBufferSize(3, context);
                context.lbitWorkArea = context.lbitWorkArea >> 1;
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 16 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 8 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea & MASK_8BITS);
                break;
            case 6: // 30 bits = 3*8 + 6, or raise an exception
                validateTrailingCharacters();
                // Not possible from a valid encoding but decode anyway
                buffer = ensureBufferSize(3, context);
                context.lbitWorkArea = context.lbitWorkArea >> 6;
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 16 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 8 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea & MASK_8BITS);
                break;
            case 7: // 35 bits = 4*8 +3
                validateCharacter(MASK_3_BITS, context);
                buffer = ensureBufferSize(4, context);
                context.lbitWorkArea = context.lbitWorkArea >> 3;
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 24 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 16 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea >> 8 & MASK_8BITS);
                buffer[context.pos++] = (byte) (context.lbitWorkArea & MASK_8BITS);
                break;
            default:
                throw new IllegalStateException("Impossible modulus " + context.modulus);
            }
        }
    }

    /**
     * <p>
     * Encodes all of the provided data, starting at inPos, for inAvail bytes. Must be called at least twice: once with the data to encode, and once with
     * inAvail set to "-1" to alert encoder that EOF has been reached, so flush last remaining bytes (if not multiple of 5).
     * </p>
     *
     * @param input   byte[] array of binary data to Base32 encode.
     * @param inPos   Position to start reading data from.
     * @param inAvail Amount of bytes available from input for encoding.
     * @param context The context to be used.
     * @throws IllegalArgumentException Thrown when a problem is detected processing data.
     */
    @Override
    void encode(final byte[] input, int inPos, final int inAvail, final Context context) {
        // package protected for access from I/O streams
        if (context.eof) {
            return;
        }
        // inAvail < 0 is how we're informed of EOF in the underlying data we're
        // encoding.
        if (inAvail < 0) {
            context.eof = true;
            if (0 == context.modulus && lineLength == 0) {
                return; // no leftovers to process and not using chunking
            }
            final byte[] buffer = ensureBufferSize(encodeSize, context);
            final int savedPos = context.pos;
            switch (context.modulus) { // % 5
            case 0:
                break;
            case 1: // Only 1 octet; take top 5 bits then remainder
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 3) & MASK_5_BITS]; // 8-1*5 = 3
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea << 2) & MASK_5_BITS]; // 5-3=2
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                break;
            case 2: // 2 octets = 16 bits to use
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 11) & MASK_5_BITS]; // 16-1*5 = 11
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 6) & MASK_5_BITS]; // 16-2*5 = 6
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 1) & MASK_5_BITS]; // 16-3*5 = 1
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea << 4) & MASK_5_BITS]; // 5-1 = 4
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                break;
            case 3: // 3 octets = 24 bits to use
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 19) & MASK_5_BITS]; // 24-1*5 = 19
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 14) & MASK_5_BITS]; // 24-2*5 = 14
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 9) & MASK_5_BITS]; // 24-3*5 = 9
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 4) & MASK_5_BITS]; // 24-4*5 = 4
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea << 1) & MASK_5_BITS]; // 5-4 = 1
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                buffer[context.pos++] = pad;
                break;
            case 4: // 4 octets = 32 bits to use
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 27) & MASK_5_BITS]; // 32-1*5 = 27
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 22) & MASK_5_BITS]; // 32-2*5 = 22
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 17) & MASK_5_BITS]; // 32-3*5 = 17
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 12) & MASK_5_BITS]; // 32-4*5 = 12
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 7) & MASK_5_BITS]; // 32-5*5 = 7
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 2) & MASK_5_BITS]; // 32-6*5 = 2
                buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea << 3) & MASK_5_BITS]; // 5-2 = 3
                buffer[context.pos++] = pad;
                break;
            default:
                throw new IllegalStateException("Impossible modulus " + context.modulus);
            }
            context.currentLinePos += context.pos - savedPos; // keep track of current line position
            // if currentPos == 0 we are at the start of a line, so don't add CRLF
            if (lineLength > 0 && context.currentLinePos > 0) { // add chunk separator if required
                System.arraycopy(lineSeparator, 0, buffer, context.pos, lineSeparator.length);
                context.pos += lineSeparator.length;
            }
        } else {
            for (int i = 0; i < inAvail; i++) {
                final byte[] buffer = ensureBufferSize(encodeSize, context);
                context.modulus = (context.modulus + 1) % BYTES_PER_UNENCODED_BLOCK;
                int b = input[inPos++];
                if (b < 0) {
                    b += 256;
                }
                context.lbitWorkArea = (context.lbitWorkArea << 8) + b; // BITS_PER_BYTE
                if (0 == context.modulus) { // we have enough bytes to create our output
                    buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 35) & MASK_5_BITS];
                    buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 30) & MASK_5_BITS];
                    buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 25) & MASK_5_BITS];
                    buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 20) & MASK_5_BITS];
                    buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 15) & MASK_5_BITS];
                    buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 10) & MASK_5_BITS];
                    buffer[context.pos++] = encodeTable[(int) (context.lbitWorkArea >> 5) & MASK_5_BITS];
                    buffer[context.pos++] = encodeTable[(int) context.lbitWorkArea & MASK_5_BITS];
                    context.currentLinePos += BYTES_PER_ENCODED_BLOCK;
                    if (lineLength > 0 && lineLength <= context.currentLinePos) {
                        System.arraycopy(lineSeparator, 0, buffer, context.pos, lineSeparator.length);
                        context.pos += lineSeparator.length;
                        context.currentLinePos = 0;
                    }
                }
            }
        }
    }

    /**
     * Gets the line separator (for testing only).
     *
     * @return The line separator.
     */
    byte[] getLineSeparator() {
        return lineSeparator;
    }

    /**
     * Tests whether the {@code octet} is in the Base32 alphabet.
     *
     * @param octet The value to test.
     * @return {@code true} if the value is defined in the Base32 alphabet {@code false} otherwise.
     */
    @Override
    public boolean isInAlphabet(final byte octet) {
        final int value = octet & 0xff;
        return value < decodeTable.length && decodeTable[value] != -1;
    }

    /**
     * Validates whether decoding the final trailing character is possible in the context of the set of possible Base32 values.
     * <p>
     * The character is valid if the lower bits within the provided mask are zero. This is used to test the final trailing base-32 digit is zero in the bits
     * that will be discarded.
     * </p>
     *
     * @param emptyBitsMask The mask of the lower bits that should be empty.
     * @param context       The context to be used.
     * @throws IllegalArgumentException Thrown if the bits being checked contain any non-zero value.
     */
    private void validateCharacter(final long emptyBitsMask, final Context context) {
        // Use the long bit work area
        if (isStrictDecoding() && (context.lbitWorkArea & emptyBitsMask) != 0) {
            throw new IllegalArgumentException("Strict decoding: Last encoded character (before the paddings if any) is a valid " +
                    "Base32 alphabet but not a possible encoding. Expected the discarded bits from the character to be zero.");
        }
    }

    /**
     * Validates whether decoding allows final trailing characters that cannot be created during encoding.
     *
     * @throws IllegalArgumentException Thrown if strict decoding is enabled.
     */
    private void validateTrailingCharacters() {
        if (isStrictDecoding()) {
            throw new IllegalArgumentException("Strict decoding: Last encoded character(s) (before the paddings if any) are valid " +
                    "Base32 alphabet but not a possible encoding. Decoding requires either 2, 4, 5, or 7 trailing 5-bit characters to create bytes.");
        }
    }
}
