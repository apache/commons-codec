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

import java.math.BigInteger;
import java.util.Arrays;
import java.util.function.BiConsumer;

/**
 * Encodes and decodes binary data using Base58.
 *
 * <p>
 * The default alphabet, commonly used in Bitcoin, excludes the easily confused characters {@code 0}, {@code I}, {@code O}, and {@code l}.
 * </p>
 *
 * <pre>
 * 123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz
 * </pre>
 *
 * <p>
 * Encoding and decoding produce results when EOF is signaled. Each leading zero byte is encoded as the first character of the configured alphabet.
 * When decoding, each leading byte that the decode table maps to digit zero produces one zero byte. Both decoding policies reject unmapped bytes.
 * </p>
 *
 * <p>
 * Decoding rejects input longer than a configurable maximum ({@link #DEFAULT_MAX_DECODE_LENGTH} encoded bytes by default, see
 * {@link Builder#setMaxDecodeLength(int)}). Encoding rejects binary input longer than {@link #DEFAULT_MAX_ENCODE_LENGTH} bytes by default. Configure it with
 * {@link Builder#setMaxEncodeLength(int)}. These limits apply to the total input across all chunks in an operation. Even with a higher configured limit,
 * the codec rejects input longer than {@code Integer.MAX_VALUE - 8} bytes. Encoding and {@link #getEncodedLength(byte[])} also require the unsigned input
 * value to fit in {@link Integer#MAX_VALUE} bits.
 * </p>
 *
 * <p>
 * Encoding and decoding take quadratic time in the worst case. Memory usage is proportional to the accumulated input and conversion output. Encoded
 * output can exceed the decode limit, so configure both limits appropriately for larger trusted values.
 * </p>
 *
 * <p>
 * This class is thread-safe for read operations but the Context object used during encoding/decoding should not be shared between threads.
 * </p>
 *
 * @see Base58InputStream
 * @see Base58OutputStream
 * @see <a href="https://datatracker.ietf.org/doc/html/draft-msporny-base58-03">The Base58 Encoding Scheme draft-msporny-base58-03</a>
 * @since 1.22.0
 */
public class Base58 extends BaseNCodec {

    /**
     * Builds {@link Base58} instances with custom configuration.
     *
     * <p>
     * Use {@link #setDecodeTable(byte[])} to customize decoding without changing the encode alphabet. Each unsigned input byte indexes the table.
     * Values from 0 through 57 represent Base58 digits. A value of -1 or an index outside the table marks an invalid input byte.
     * An empty table rejects every input byte. Multiple bytes may map to the same digit, including zero.
     * </p>
     *
     * <p>
     * The builder copies the supplied table. If validation fails, the previous table remains in effect. Passing {@code null} restores the decode table
     * for the current encode alphabet. Calling {@link #setEncodeTable(byte...)} replaces the decode table with one derived from the selected alphabet.
     * </p>
     *
     * <p>
     * Base58 uses neither padding nor line separators. The inherited {@link #setPadding(byte)} and {@link #setLineSeparator(byte...)} settings have
     * no effect on encoding or decoding.
     * </p>
     */
    public static class Builder extends AbstractBuilder<Base58, Builder> {

        private int maxDecodeLength = DEFAULT_MAX_DECODE_LENGTH;
        private int maxEncodeLength = DEFAULT_MAX_ENCODE_LENGTH;

        /**
         * Constructs a new Base58 builder.
         */
        public Builder() {
            super(ENCODE_TABLE);
            if (getClass() == Builder.class) {
                super.setDecodeTableRaw(DECODE_TABLE);
            } else {
                // Preserve the call to subclass overrides without exposing the shared default table.
                setDecodeTable(DECODE_TABLE.clone());
            }
        }

        /**
         * Gets a new Base58 instance with the configured settings.
         *
         * @return A new Base58 codec.
         */
        @Override
        public Base58 get() {
            return new Base58(this);
        }

        int getMaxDecodeLength() {
            return maxDecodeLength;
        }

        int getMaxEncodeLength() {
            return maxEncodeLength;
        }

        // Overriding the public setter would generate a bridge that can recurse when an existing subclass calls super.setDecodeTable().
        @Override
        Builder setDecodeTableRaw(final byte[] decodeTable) {
            if (decodeTable == null) {
                return super.setDecodeTableRaw(toDecodeTable(getEncodeTable()));
            }
            for (int i = 0; i < decodeTable.length; i++) {
                if (decodeTable[i] < -1 || decodeTable[i] >= ENCODING_TABLE_LENGTH) {
                    throw new IllegalArgumentException("Invalid Base58 decode table value at index " + i + ": " + decodeTable[i]);
                }
            }
            return super.setDecodeTableRaw(decodeTable);
        }

        /**
         * Sets the encode table and derives the matching decode table.
         *
         * <p>
         * The String methods use UTF-8. For alphabets containing non-ASCII bytes, use the byte array or stream methods to preserve the encoded bytes.
         * </p>
         *
         * @param encodeTable 58 unique bytes, or {@code null} to restore the default alphabet.
         * @return {@code this} instance.
         * @throws IllegalArgumentException Thrown if the encode table does not contain exactly 58 unique entries.
         */
        @Override
        public Base58.Builder setEncodeTable(final byte... encodeTable) {
            super.setDecodeTableRaw(toDecodeTable(encodeTable));
            return super.setEncodeTable(encodeTable);
        }

        /**
         * Sets the line length to zero.
         * <p>
         * Base58 does not support line chunking. Zero or a negative value selects unchunked output.
         * </p>
         *
         * @param lineLength The line length; must not be positive.
         * @return {@code this} instance.
         * @throws IllegalArgumentException Thrown if lineLength is positive.
         * @since 1.23.0
         */
        @Override
        public Builder setLineLength(final int lineLength) {
            if (lineLength > 0) {
                throw new IllegalArgumentException("Base58 does not support line chunking.");
            }
            return super.setLineLength(lineLength);
        }

        /**
         * Sets the maximum number of encoded bytes accepted by a single decode operation.
         *
         * <p>
         * Defaults to {@link Base58#DEFAULT_MAX_DECODE_LENGTH}. The input buffer limit of {@code Integer.MAX_VALUE - 8} bytes still applies.
         * </p>
         *
         * @param maxDecodeLength The maximum accepted encoded input length; must be positive.
         * @return {@code this} instance.
         * @throws IllegalArgumentException Thrown if maxDecodeLength is not positive.
         * @since 1.23.0
         */
        public Builder setMaxDecodeLength(final int maxDecodeLength) {
            if (maxDecodeLength <= 0) {
                throw new IllegalArgumentException("maxDecodeLength must be positive.");
            }
            this.maxDecodeLength = maxDecodeLength;
            return this;
        }

        /**
         * Sets the maximum number of binary bytes accepted by a single encode operation.
         *
         * <p>
         * Defaults to {@link Base58#DEFAULT_MAX_ENCODE_LENGTH}. The input buffer limit of {@code Integer.MAX_VALUE - 8} bytes and the limit of
         * {@link Integer#MAX_VALUE} significant bits still apply. {@link Base58#getEncodedLength(byte[])} enforces the same limits as encoding.
         * </p>
         *
         * @param maxEncodeLength The maximum accepted binary input length; must be positive.
         * @return {@code this} instance.
         * @throws IllegalArgumentException Thrown if maxEncodeLength is not positive.
         * @since 1.23.0
         */
        public Builder setMaxEncodeLength(final int maxEncodeLength) {
            if (maxEncodeLength <= 0) {
                throw new IllegalArgumentException("maxEncodeLength must be positive.");
            }
            this.maxEncodeLength = maxEncodeLength;
            return this;
        }

    }
    private static final BigInteger BASE = BigInteger.valueOf(58);

    private static final int DECODING_TABLE_LENGTH = 256;
    private static final int ENCODING_TABLE_LENGTH = 58;

    /**
     * The number of Base58 digits in one group.
     */
    private static final int GROUP_DIGITS = 5;

    /**
     * The radix of each group, 58<sup>5</sup>.
     */
    private static final int GROUP_RADIX = 656_356_768;

    /**
     * The number of whole bits that always fit in a group, since 2<sup>29</sup> &lt; 58<sup>5</sup> &lt; 2<sup>30</sup>.
     */
    private static final int GROUP_BITS = 29;

    /**
     * The base-58 logarithm of 2 multiplied by 2<sup>32</sup> and rounded down.
     */
    private static final long SCALED_LOG_58_2 = 733_182_183L;

    /**
     * Maximum number of input bytes the codec can accumulate in a single operation.
     */
    private static final int MAX_INPUT_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * The default maximum number of encoded bytes accepted by a single decode operation: {@value}.
     * <p>
     * Use {@link Builder#setMaxDecodeLength(int)} to raise the limit for trusted input.
     * </p>
     *
     * @since 1.23.0
     */
    public static final int DEFAULT_MAX_DECODE_LENGTH = 8192;

    /**
     * The default maximum number of binary bytes accepted by a single encode operation: {@value}.
     * <p>
     * Use {@link Builder#setMaxEncodeLength(int)} to raise the limit for trusted input.
     * </p>
     *
     * @since 1.23.0
     */
    public static final int DEFAULT_MAX_ENCODE_LENGTH = 8192;

    /**
     * Base58 alphabet: 123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz
     * (excludes: 0, I, O, l).
     */
    private static final byte[] ENCODE_TABLE = {
            '1', '2', '3', '4', '5', '6', '7', '8', '9', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H',
            'J', 'K', 'L', 'M', 'N', 'P', 'Q', 'R', 'S', 'T', 'U', 'V', 'W', 'X', 'Y', 'Z', 'a',
            'b', 'c', 'd', 'e', 'f', 'g', 'h', 'i', 'j', 'k', 'm', 'n', 'o', 'p', 'q', 'r', 's',
            't', 'u', 'v', 'w', 'x', 'y', 'z'
    };
    /**
     * This array is a lookup table that translates Unicode characters drawn from the "Base58 Alphabet"
     * into their numeric equivalents (0-57). Characters that are not in the Base58 alphabet are marked
     * with -1.
     */
    // @formatter:off
    private static final byte[] DECODE_TABLE = {
         //  0   1   2   3   4   5   6   7   8   9   A   B   C   D   E   F
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 00-0f
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 10-1f
            -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, -1, // 20-2f
            -1, 0, 1, 2, 3, 4, 5, 6, 7, 8, -1, -1, -1, -1, -1, -1,          // 30-3f '1'-'9' -> 0-8
            -1, 9, 10, 11, 12, 13, 14, 15, 16, -1, 17, 18, 19, 20, 21, -1,  // 40-4f 'A'-'N', 'P'-'Z' (skip 'I' and 'O')
            22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32,                     // 50-5a 'P'-'Z'
            -1, -1, -1, -1, -1,                                             // 5b-5f
            -1, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, -1, 44, 45, 46, // 60-6f 'a'-'k', 'm'-'o' (skip 'l')
            47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57,                     // 70-7a 'p'-'z'
    };
    // @formatter:on

    /**
     * Creates a new Builder.
     *
     * <p>
     * The following example limits the binary input to 4096 bytes.
     * </p>
     *
     * <pre>
     * Base58 base58 = Base58.builder()
     *   .setMaxEncodeLength(4096)
     *   .get();
     * </pre>
     *
     * @return A new Builder.
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Calculates a decode table for a given encode table.
     *
     * @param encodeTable that is used to determine decode lookup table.
     * @return A new decode table.
     * @throws IllegalArgumentException Thrown if the encode table does not contain exactly 58 unique entries.
     */
    private static byte[] calculateDecodeTable(final byte[] encodeTable) {
        if (encodeTable.length != ENCODING_TABLE_LENGTH) {
            throw new IllegalArgumentException("encodeTable must have exactly 58 entries.");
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

    /**
     * Checks the total input size against the configured limit and the input buffer limit.
     *
     * @param length            The number of new input bytes.
     * @param accumulatedLength The number of input bytes already buffered.
     * @param maximum           The configured input limit in bytes.
     * @param operation         The operation name for the exception message.
     * @throws IllegalArgumentException Thrown if the total input size exceeds either limit.
     */
    static void checkLength(final int length, final int accumulatedLength, final int maximum, final String operation) {
        if (length > maximum - accumulatedLength) {
            throw new IllegalArgumentException("Base58 input exceeds the maximum " + operation + " length of " + maximum + " bytes.");
        }
        if (length > MAX_INPUT_LENGTH - accumulatedLength) {
            throw new IllegalArgumentException("Base58 input too large to accumulate: " + ((long) accumulatedLength + length) + " bytes.");
        }
    }

    /**
     * Counts the leading zero bytes, each of which contributes one encoded character.
     *
     * @param array The input bytes.
     * @return The number of leading zero bytes.
     */
    private static int countLeadingZeros(final byte[] array) {
        int zeros = 0;
        while (zeros < array.length && array[zeros] == 0) {
            zeros++;
        }
        return zeros;
    }

    /**
     * Gets the number of significant bits after skipping leading zero bytes.
     *
     * @param length The number of significant bytes.
     * @param firstByte The first nonzero byte.
     * @return The bit length of the unsigned input.
     * @throws ArithmeticException Thrown if the input needs more than {@link Integer#MAX_VALUE} bits.
     */
    private static int getBitLength(final int length, final byte firstByte) {
        final long bits = (length - 1L) * Byte.SIZE + Integer.SIZE - Integer.numberOfLeadingZeros(firstByte & 0xff);
        if (bits > Integer.MAX_VALUE) {
            throw new ArithmeticException("BigInteger would overflow supported range");
        }
        return (int) bits;
    }

    /**
     * Gets the output size for a nonzero value represented by groups of Base58 digits.
     *
     * @param leadingZeros The number of leading zero bytes.
     * @param groupCount The number of groups in use.
     * @param topGroup The most significant group, which contributes one to five digits.
     * @return The number of bytes in the encoded result.
     * @throws OutOfMemoryError Thrown if the result exceeds {@link Integer#MAX_VALUE} bytes.
     */
    static int getEncodedBufferSize(final int leadingZeros, final int groupCount, final int topGroup) {
        long size = leadingZeros + (long) (groupCount - 1) * GROUP_DIGITS + 1;
        for (int top = topGroup; top >= ENCODING_TABLE_LENGTH; top /= ENCODING_TABLE_LENGTH) {
            size++;
        }
        if (size > Integer.MAX_VALUE) {
            throw new OutOfMemoryError("Unable to allocate array size: " + size);
        }
        return (int) size;
    }

    /**
     * Gets an upper bound on the number of groups needed to encode a nonzero unsigned value.
     *
     * @param length The number of bytes after skipping leading zeros.
     * @param firstByte The first nonzero byte.
     * @return The required work array capacity in groups.
     * @throws ArithmeticException Thrown if the magnitude exceeds the bit length supported by {@link #getEncodedLength(byte[])}.
     */
    static int getEncodeGroupCapacity(final int length, final byte firstByte) {
        final long bits = getBitLength(length, firstByte);
        return (int) ((bits + GROUP_BITS - 1) / GROUP_BITS);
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
        return calculateDecodeTable(table);
    }

    /**
     * The maximum number of encoded bytes accepted by a single decode operation.
     */
    private final int maxDecodeLength;

    /**
     * The maximum number of binary bytes accepted by a single encode operation.
     */
    private final int maxEncodeLength;

    /**
     * Constructs a Base58 codec used for encoding and decoding.
     */
    public Base58() {
        this(new Builder());
    }

    /**
     * Constructs a Base58 codec used for encoding and decoding with custom configuration.
     *
     * @param builder The builder with custom configuration.
     */
    public Base58(final Builder builder) {
        super(builder);
        this.maxDecodeLength = builder.getMaxDecodeLength();
        this.maxEncodeLength = builder.getMaxEncodeLength();
    }

    private void code(final byte[] array, final int offset, final int length, final Context context, final int maximum, final String operation,
            final BiConsumer<byte[], Context> consumer) {
        if (context.eof) {
            return;
        }
        // Base58 needs the complete input before it can convert, so input is accumulated in context.buffer. The number of accumulated bytes
        // is tracked in context.ibitWorkArea (otherwise unused by this codec) so the buffer can grow geometrically; reallocating an
        // exact-size buffer per chunk would copy the whole accumulation on every chunk, making streaming quadratic in the input length.
        if (length < 0) {
            context.eof = true;
            final byte[] accumulate = context.buffer = context.buffer == null ? EMPTY_BYTE_ARRAY :
                    context.buffer.length == context.ibitWorkArea ? context.buffer : Arrays.copyOf(context.buffer, context.ibitWorkArea);
            if (accumulate.length > 0) {
                consumer.accept(accumulate, context);
            }
            return;
        }
        final int accumulated = context.ibitWorkArea;
        checkLength(length, accumulated, maximum, operation);
        final int required = accumulated + length;
        byte[] buffer = context.buffer != null ? context.buffer : EMPTY_BYTE_ARRAY;
        if (required > buffer.length) {
            // Grow geometrically to amortize copying across chunks.
            buffer = Arrays.copyOf(buffer, (int) Math.min(Math.max((long) buffer.length * 2, required), Math.min(maximum, MAX_INPUT_LENGTH)));
        }
        System.arraycopy(array, offset, buffer, accumulated, length);
        context.buffer = buffer;
        context.ibitWorkArea = required;
    }

    /**
     * Converts Base58 encoded data to binary.
     * <p>
     * Uses 32-bit word arithmetic ({@code int[]} with {@code long} carry) to convert the Base58 string to binary data, avoiding {@link BigInteger} and its
     * per-digit object allocation. Each Base58 digit is processed left-to-right using Horner's scheme: {@code value = value * 58 + digit}. An
     * {@code wordsStart} cursor tracks the leftmost word that contains data, so the inner loop only touches the active portion of the work buffer. The active
     * range grows linearly with the number of digits, so total conversion work is quadratic in the input length.
     * </p>
     * <p>
     * At each word position the carry satisfies {@code carry &le; 57 + 58 &times; (2³²&minus;1) &lt; 2⁴⁰}, which fits in a Java {@code long}.
     * </p>
     * <p>
     * Each leading input byte mapped to digit zero by the decode table represents a leading zero byte in the output.
     * </p>
     *
     * @param base58  The Base58 encoded data.
     * @param context The context for this decoding operation.
     * @throws IllegalArgumentException Thrown if the Base58 data contains invalid characters or exceeds an input limit.
     */
    private void convertFromBase58(final byte[] base58, final Context context) {
        checkLength(base58.length, 0, maxDecodeLength, "decode");
        // Horner's scheme uses 32-bit words and a long carry, avoiding per-digit BigInteger allocation.
        // wordsStart tracks the active word range, which grows linearly with the number of digits.
        // Traversing this range for each digit makes conversion quadratic in the input length.
        // At each word, carry <= 57 + 58 * (2^32 - 1) < 2^40, which fits in a long.
        //
        // Work buffer of 32-bit words, big-endian, right-aligned.
        // Upper bound on decoded bytes is base58.length, so (base58.length+3)/4 words suffice.
        final int numWords = base58.length + 3 >>> 2;
        final int[] words = new int[numWords];
        int wordsStart = numWords; // grows leftward as the value increases
        int leadingZeros = 0;
        for (int i = 0; i < base58.length; i++) {
            final int b = base58[i] & 0xff;
            final int digit = b < decodeTable.length ? decodeTable[b] : -1;
            if (digit < 0) {
                throw new IllegalArgumentException(String.format("Invalid character in Base58 string: 0x%02x", b));
            }
            // Only zero digits before the first nonzero digit represent extra output bytes.
            if (digit == 0 && i == leadingZeros) {
                leadingZeros++;
                continue;
            }
            // value = value * 58 + digit (Horner's scheme over 32-bit words)
            long carry = digit;
            for (int j = numWords - 1; j >= wordsStart; j--) {
                carry += 58L * (words[j] & 0xFFFFFFFFL);
                words[j] = (int) carry;
                carry >>>= 32;
            }
            while (carry != 0) {
                words[--wordsStart] = (int) carry;
                carry >>>= 32;
            }
        }
        // Expand active words to bytes (big-endian), then skip leading zero bytes.
        final int activeWords = numWords - wordsStart;
        final byte[] raw = new byte[activeWords * 4];
        for (int i = 0; i < activeWords; i++) {
            final int w = words[wordsStart + i];
            raw[i * 4] = (byte) (w >>> 24);
            raw[i * 4 + 1] = (byte) (w >>> 16);
            raw[i * 4 + 2] = (byte) (w >>> 8);
            raw[i * 4 + 3] = (byte) w;
        }
        int rawStart = 0;
        while (rawStart < raw.length && raw[rawStart] == 0) {
            rawStart++;
        }
        // Assemble result: leadingZeros zero bytes followed by the decoded value.
        final int decodedLength = raw.length - rawStart;
        final byte[] result = new byte[leadingZeros + decodedLength];
        System.arraycopy(raw, rawStart, result, leadingZeros, decodedLength);
        final byte[] buffer = ensureBufferSize(result.length, context);
        System.arraycopy(result, 0, buffer, context.pos, result.length);
        context.pos += result.length;
    }

    /**
     * Converts accumulated binary data to Base58 at EOF.
     *
     * <p>
     * The encoder skips leading zero bytes and reads the input as unsigned 32-bit words, most significant word first. For each word, it multiplies the
     * accumulated value by 2<sup>32</sup> and adds the word. The work array stores groups of five Base58 digits, least significant group first.
     * Each intermediate value is less than 58<sup>5</sup> times 2<sup>32</sup>, so it fits in a signed {@code long}.
     * </p>
     *
     * <p>
     * Writes the digits directly into the context buffer from right to left. Each leading zero byte contributes one copy of the first alphabet character.
     * </p>
     *
     * @param accumulate The binary data to encode.
     * @param context    The context for this encoding operation.
     * @throws ArithmeticException Thrown if the input magnitude exceeds the supported bit length.
     * @throws OutOfMemoryError Thrown if the encoded result cannot fit in a byte array.
     */
    private void convertToBase58(final byte[] accumulate, final Context context) {
        final int zeros = countLeadingZeros(accumulate);
        if (zeros == accumulate.length) {
            // The accumulated input is already in the context buffer and has exactly the required size.
            Arrays.fill(accumulate, encodeTable[0]);
            context.pos = zeros;
            return;
        }
        final int length = accumulate.length - zeros;
        final int[] groups = new int[getEncodeGroupCapacity(length, accumulate[zeros])];
        int used = 0;
        // Only the first input word can have fewer than four bytes.
        int wordSize = (length - 1) % Integer.BYTES + 1;
        for (int i = zeros; i < accumulate.length;) {
            final int end = i + wordSize;
            long carry = 0;
            while (i < end) {
                carry = carry << Byte.SIZE | (accumulate[i++] & 0xff);
            }
            wordSize = Integer.BYTES;
            for (int j = 0; j < used; j++) {
                final long value = (long) groups[j] << Integer.SIZE | carry;
                groups[j] = (int) (value % GROUP_RADIX);
                carry = value / GROUP_RADIX;
            }
            while (carry != 0) {
                groups[used++] = (int) (carry % GROUP_RADIX);
                carry /= GROUP_RADIX;
            }
        }
        final int size = getEncodedBufferSize(zeros, used, groups[used - 1]);
        final byte[] buffer = ensureBufferSize(size, context);
        final int firstDigit = context.pos + zeros;
        int pos = context.pos + size;
        for (int i = 0; i < used; i++) {
            int group = groups[i];
            final int digits = Math.min(GROUP_DIGITS, pos - firstDigit);
            for (int j = 0; j < digits; j++) {
                buffer[--pos] = encodeTable[group % ENCODING_TABLE_LENGTH];
                group /= ENCODING_TABLE_LENGTH;
            }
        }
        Arrays.fill(buffer, context.pos, firstDigit, encodeTable[0]);
        context.pos += size;
    }

    /**
     * Decodes the given Base58 encoded data.
     * <p>
     * This implementation accumulates data internally. When length is less than 0 (EOF), the accumulated data is converted from Base58 to binary.
     * </p>
     *
     * @param array   The byte array containing Base58 encoded data.
     * @param offset  The offset in the array to start from.
     * @param length  The number of bytes to decode, or negative to signal EOF.
     * @param context The context for this decoding operation.
     * @throws IllegalArgumentException Thrown when a problem is detected processing data.
     */
    @Override
    void decode(final byte[] array, final int offset, final int length, final Context context) {
        code(array, offset, length, context, maxDecodeLength, "decode", this::convertFromBase58);
    }

    /**
     * Encodes the given binary data as Base58.
     * <p>
     * This implementation accumulates data internally. When length is less than 0 (EOF), the accumulated data is converted to Base58.
     * </p>
     *
     * @param array   The byte array containing binary data to encode.
     * @param offset  The offset in the array to start from.
     * @param length  The number of bytes to encode, or negative to signal EOF.
     * @param context The context for this encoding operation.
     * @throws IllegalArgumentException Thrown if the accumulated input exceeds an input size limit.
     * @throws ArithmeticException Thrown if the unsigned input value requires more than {@link Integer#MAX_VALUE} bits.
     */
    @Override
    void encode(final byte[] array, final int offset, final int length, final Context context) {
        code(array, offset, length, context, maxEncodeLength, "encode", this::convertToBase58);
    }

    /**
     * Gets the number of Base58 characters needed to encode the supplied array.
     *
     * <p>
     * The length depends on the unsigned value of the input. Each leading zero byte contributes one additional character. This method checks the same
     * input limits as {@link #encode(byte[])} and computes the exact length without constructing the encoded representation.
     * </p>
     *
     * <p>
     * For a nonzero input, the method computes lower and upper bounds on the digit count from the bit length of the unsigned value. If the bounds differ,
     * it uses {@link BigInteger} to compare the value with the power of 58 that separates the two digit counts.
     * </p>
     *
     * @param array The binary input to encode.
     * @return The exact number of Base58 characters, which can exceed {@link Integer#MAX_VALUE}.
     * @throws NullPointerException     Thrown if {@code array} is {@code null}.
     * @throws IllegalArgumentException Thrown if the input exceeds the configured maximum encode length or {@code Integer.MAX_VALUE - 8} bytes.
     * @throws ArithmeticException      Thrown if the unsigned input value requires more than {@link Integer#MAX_VALUE} bits.
     * @since 1.23.0
     */
    @Override
    public long getEncodedLength(final byte[] array) {
        checkLength(array.length, 0, maxEncodeLength, "encode");
        final int zeros = countLeadingZeros(array);
        if (zeros == array.length) {
            return zeros;
        }
        final int bits = getBitLength(array.length - zeros, array[zeros]);
        // For a positive b-bit value, the base-2 logarithm lies in [b - 1, b). Round the conversion factor down for the lower bound and up for the upper.
        // The resulting base-58 interval has width (SCALED_LOG_58_2 + b) / 2^32 < 1 for any positive int b, so it can cross at most one digit boundary.
        final int minDigits = 1 + (int) ((bits - 1) * SCALED_LOG_58_2 >>> Integer.SIZE);
        final int maxDigits = 1 + (int) (bits * (SCALED_LOG_58_2 + 1) >>> Integer.SIZE);
        if (minDigits == maxDigits) {
            return (long) zeros + minDigits;
        }
        final BigInteger value = new BigInteger(1, array);
        return (long) zeros + (value.compareTo(BASE.pow(minDigits)) >= 0 ? maxDigits : minDigits);
    }

    /**
     * Tests whether the decode table maps the given byte to a Base58 digit.
     *
     * @param value The value to test.
     * @return {@code true} if the byte maps to a Base58 digit, {@code false} otherwise.
     */
    @Override
    protected boolean isInAlphabet(final byte value) {
        final int octet = value & 0xff;
        return octet < decodeTable.length && decodeTable[octet] >= 0;
    }
}
