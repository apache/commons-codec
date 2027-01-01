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

import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Supplier;

import org.apache.commons.codec.BinaryDecoder;
import org.apache.commons.codec.BinaryEncoder;
import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.codec.DecoderException;
import org.apache.commons.codec.EncoderException;

/**
 * Abstract superclass for Base-N encoders and decoders.
 *
 * <p>
 * This class is thread-safe.
 * </p>
 * <p>
 * The default decoding policy is lenient except for {@link Base45}, which supports only strict decoding. Strict decoding rejects nonzero unused bits
 * and impossible counts of final characters.
 * </p>
 *
 * <p>
 * For {@link Base32} and {@link Base64}, strict decoding additionally requires the exact canonical form produced by this instance's encoder. Re-encoding
 * successfully decoded input reproduces the input byte for byte. This includes the configured alphabet, padding, line length, and line separator, including
 * the final line separator when chunking is enabled. Whitespace and alphabet aliases are rejected unless the encoder produces them in that position.
 * </p>
 *
 * <p>
 * Lenient decoding can map different encoded values to the same bytes. If an application uses encoded values as identifiers for blocklists, replay caches,
 * or deduplication, validate canonical input before comparing those identifiers, or compare a consistently normalized representation throughout the
 * application. Decoding alone does not authenticate input; signature verification must use the representation required by the signing protocol.
 * </p>
 *
 * <p>
 * For example, select canonical Base32 decoding with:
 * </p>
 *
 * <pre>
 * Base32 base32 = Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
 * </pre>
 *
 * <p>
 * This instance requires the uppercase Base32 alphabet, padding for partial blocks, and no line separators. See {@link Base64} for standard and URL-safe
 * Base64 examples.
 * </p>
 *
 * <p>
 * Strict validation completes only at the end of the input. When decoding streams, consume the input stream to EOF or finish the output stream with
 * {@link BaseNCodecOutputStream#eof()} or {@link BaseNCodecOutputStream#close()}. If decoding fails, the stream discards pending output and cannot
 * resume decoding. Bytes already delivered to the caller or written to the underlying stream cannot be withdrawn.
 * </p>
 */
public abstract class BaseNCodec implements BinaryEncoder, BinaryDecoder {

    /**
     * Builds {@link BaseNCodec} instances.
     *
     * @param <T> The codec type to build.
     * @param <B> The codec builder subtype.
     * @since 1.17.0
     */
    public abstract static class AbstractBuilder<T, B extends AbstractBuilder<T, B>> implements Supplier<T> {

        /**
         * Clones the given array or returns a default array if the array is null.
         *
         * @param array        The array to test and clone if not null.
         * @param defaultArray The default array to return if the array is null.
         * @return A clone of the array or the default array if the array is null.
         */
        static byte[] clone(final byte[] array, final byte[] defaultArray) {
            return array != null ? array.clone() : defaultArray;
        }

        private int unencodedBlockSize;
        private int encodedBlockSize;
        private CodecPolicy decodingPolicy = DECODING_POLICY_DEFAULT;
        private int lineLength;
        private byte[] lineSeparator = CHUNK_SEPARATOR;
        private final byte[] defaultEncodeTable;
        private byte[] encodeTable;
        private byte[] decodeTable;

        /** Padding byte. */
        private byte padding = PAD_DEFAULT;

        /**
         * Constructs a new builder for a codec subclass.
         *
         * @param defaultEncodeTable The alphabet indexed by the values to encode, used initially and as the default by this class's encode-table setters.
         *                           A subclass that passes {@code null} must supply an alphabet before setting a decode table or building the codec.
         *                           The builder retains the array without copying it. The caller must leave it unchanged.
         */
        AbstractBuilder(final byte[] defaultEncodeTable) {
            this.defaultEncodeTable = defaultEncodeTable;
            this.encodeTable = defaultEncodeTable;
        }

        /**
         * Returns this instance typed as the subclass type {@code B}.
         * <p>
         * This is the same as the expression:
         * </p>
         *
         * <pre>
         * (B) this
         * </pre>
         *
         * @return {@code this} instance typed as the subclass type {@code B}.
         */
        @SuppressWarnings("unchecked")
        B asThis() {
            return (B) this;
        }

        byte[] getDecodeTable() {
            return decodeTable;
        }

        CodecPolicy getDecodingPolicy() {
            return decodingPolicy;
        }

        int getEncodedBlockSize() {
            return encodedBlockSize;
        }

        byte[] getEncodeTable() {
            return encodeTable;
        }

        int getLineLength() {
            return lineLength;
        }

        byte[] getLineSeparator() {
            return lineSeparator;
        }

        byte getPadding() {
            return padding;
        }

        int getUnencodedBlockSize() {
            return unencodedBlockSize;
        }

        /**
         * Sets the decode table without changing the encode table.
         *
         * <p>
         * Each unsigned input byte indexes the table. An entry is a digit from zero through one less than the alphabet size, or {@code -1} for an
         * unmapped byte. Bytes outside the table are also unmapped. Multiple bytes may map to the same digit. Strict Base32 and Base64 decoding
         * additionally requires each digit to use the configured encoding alphabet.
         * </p>
         *
         * <p>
         * The builder copies the table and validates it before replacing the previous table. Passing {@code null} restores the decode table for the
         * current encoding alphabet. Setting the encode table also replaces the decode table.
         * </p>
         *
         * @param decodeTable The decode table, or {@code null} to restore the table for the current alphabet.
         * @return {@code this} instance.
         * @throws IllegalArgumentException Thrown if an entry is less than {@code -1} or greater than or equal to the alphabet size.
         * @since 1.20.0
         */
        public B setDecodeTable(final byte[] decodeTable) {
            if (decodeTable == null) {
                return setDecodeTableRaw(null);
            }
            final byte[] copy = decodeTable.clone();
            final int radix = encodeTable.length;
            for (int i = 0; i < copy.length; i++) {
                if (copy[i] < -1 || copy[i] >= radix) {
                    throw new IllegalArgumentException("Invalid Base" + radix + " decode table value at index " + i + ": " + copy[i]);
                }
            }
            return setDecodeTableRaw(copy);
        }

        /**
         * Sets a trusted decode table without copying it. Builders handle resets here because overriding the public setter can generate a bridge
         * that calls back into a subclass compiled against the inherited setter.
         *
         * @param decodeTable The table, which the caller must not modify after this call, or {@code null} to restore the table for the current alphabet.
         * @return {@code this} instance.
         */
        B setDecodeTableRaw(final byte[] decodeTable) {
            this.decodeTable = decodeTable;
            return asThis();
        }

        /**
         * Sets the decoding policy.
         *
         * @param decodingPolicy The decoding policy, null resets to the default.
         * @return {@code this} instance.
         */
        public B setDecodingPolicy(final CodecPolicy decodingPolicy) {
            this.decodingPolicy = decodingPolicy != null ? decodingPolicy : DECODING_POLICY_DEFAULT;
            return asThis();
        }

        /**
         * Sets the encoded block size, subclasses normally set this on construction.
         *
         * @param encodedBlockSize The encoded block size, subclasses normally set this on construction.
         * @return {@code this} instance.
         */
        B setEncodedBlockSize(final int encodedBlockSize) {
            this.encodedBlockSize = gte0(encodedBlockSize);
            return asThis();
        }

        /**
         * Sets the encode table.
         *
         * @param encodeTable The encode table, null resets to the default.
         * @return {@code this} instance.
         */
        public B setEncodeTable(final byte... encodeTable) {
            this.encodeTable = clone(encodeTable, defaultEncodeTable);
            return asThis();
        }

        /**
         * Sets the encode table.
         *
         * @param encodeTable The encode table, null resets to the default.
         * @return {@code this} instance.
         */
        B setEncodeTableRaw(final byte... encodeTable) {
            this.encodeTable = encodeTable != null ? encodeTable : defaultEncodeTable;
            return asThis();
        }

        /**
         * Sets the line length.
         *
         * @param lineLength The line length, less than 0 resets to the default.
         * @return {@code this} instance.
         */
        public B setLineLength(final int lineLength) {
            this.lineLength = Math.max(0, lineLength);
            return asThis();
        }

        /**
         * Sets the line separator.
         *
         * <p>
         * When building a {@link Base32} or {@link Base64} codec, the separator must exclude the padding byte, every byte in the encoding alphabet,
         * and every byte mapped to a digit by the decode table. Base32 checks the separator only when the requested line length is positive.
         * Base64 checks the separator even when chunking is disabled.
         * </p>
         *
         * @param lineSeparator The line separator, copied before use, or {@code null} to restore the default.
         * @return {@code this} instance.
         */
        public B setLineSeparator(final byte... lineSeparator) {
            this.lineSeparator = clone(lineSeparator, CHUNK_SEPARATOR);
            return asThis();
        }

        /**
         * Sets the padding byte.
         *
         * <p>
         * {@link Base32} and {@link Base64} reject padding bytes in the encoding alphabet when the codec is built. Base32 also rejects whitespace
         * and any byte mapped to a digit by the decode table.
         * </p>
         *
         * @param padding The padding byte.
         * @return {@code this} instance.
         */
        public B setPadding(final byte padding) {
            this.padding = padding;
            return asThis();
        }

        /**
         * Sets the unencoded block size, subclasses normally set this on construction.
         *
         * @param unencodedBlockSize The unencoded block size, subclasses normally set this on construction.
         * @return {@code this} instance.
         */
        B setUnencodedBlockSize(final int unencodedBlockSize) {
            this.unencodedBlockSize = gte0(unencodedBlockSize);
            return asThis();
        }
    }

    /**
     * Holds thread context so classes can be thread-safe.
     *
     * This class is not itself thread-safe; each thread must allocate its own copy.
     */
    static class Context {

        /**
         * Placeholder for the bytes we're dealing with for our based logic. Bitwise operations store and extract the encoding or decoding from this variable.
         */
        int ibitWorkArea;

        /**
         * Placeholder for the bytes we're dealing with for our based logic. Bitwise operations store and extract the encoding or decoding from this variable.
         */
        long lbitWorkArea;

        /**
         * Buffer for streaming.
         */
        byte[] buffer;

        /**
         * Position where next character should be written in the buffer.
         */
        int pos;

        /**
         * Position where next character should be read from the buffer.
         */
        int readPos;

        /**
         * Whether conversion has reached EOF. Buffered output can still be read or written to the destination after EOF.
         */
        boolean eof;

        /**
         * Variable tracks how many characters have been written to or strictly decoded from the current line. We use it to make sure each encoded line never
         * goes beyond lineLength (if lineLength &gt; 0).
         */
        int currentLinePos;

        /**
         * Writes to the buffer only occur after every 3/5 reads when encoding, and every 4/8 reads when decoding. This variable helps track that.
         */
        int modulus;

        /**
         * Number of padding bytes consumed by strict decoding.
         */
        int strictPadding;

        /**
         * Position within the configured line separator during strict decoding.
         */
        int strictSeparatorPos;

        /**
         * Whether strict decoding has encountered a short final line.
         */
        boolean strictFinalLine;

        /**
         * Returns a String useful for debugging (especially within a debugger.)
         *
         * @return A String useful for debugging.
         */
        @Override
        public String toString() {
            return String.format("%s[buffer=%s, currentLinePos=%s, eof=%s, ibitWorkArea=%s, lbitWorkArea=%s, " + "modulus=%s, pos=%s, readPos=%s]",
                    this.getClass().getSimpleName(), Arrays.toString(buffer), currentLinePos, eof, ibitWorkArea, lbitWorkArea, modulus, pos, readPos);
        }
    }

    /**
     * Manages the stream buffer and tracks terminal codec and destination write failures independently of retryable source read and destination flush errors.
     */
    static final class StreamContext extends Context {

        /** The exact exception reported to the caller when conversion or writing failed. */
        private Throwable failure;

        /** The codec error or destination write failure to report as the cause on subsequent calls. */
        private Throwable retryCause;

        /**
         * Reports a previous failure with a fresh exception to avoid self-suppression.
         *
         * @throws IOException Thrown if conversion cannot continue.
         */
        void checkFailure() throws IOException {
            if (failure != null) {
                throw new IOException(failure.getMessage(), retryCause);
            }
        }

        /**
         * Records a codec failure, preserving the original codec exception as the cause on subsequent calls.
         *
         * @param failure The I/O exception wrapping the codec error.
         */
        void fail(final IOException failure) {
            fail(failure, failure.getCause());
        }

        /**
         * Records a terminal failure and discards any accumulated input or pending output.
         *
         * @param failure The exception reported to the caller.
         * @param retryCause The cause to use on subsequent calls.
         */
        private void fail(final Throwable failure, final Throwable retryCause) {
            this.failure = failure;
            this.retryCause = retryCause;
            releaseBuffer();
        }

        /**
         * Records a failure writing to the destination.
         *
         * @param failure The exception thrown by the destination.
         */
        void failWrite(final Throwable failure) {
            fail(failure, failure);
        }

        /**
         * Tests whether further conversion is prohibited.
         *
         * @return Whether the stream has failed.
         */
        boolean hasFailed() {
            return failure != null;
        }

        /**
         * Tests whether an exception has already been reported as a terminal failure.
         *
         * @param candidate The exception to compare.
         * @return Whether this is the same exception instance.
         */
        boolean isFailure(final Throwable candidate) {
            return failure == candidate;
        }

        /**
         * Releases the buffer and resets its positions without changing EOF or failure state.
         */
        void releaseBuffer() {
            buffer = null;
            pos = readPos = 0;
        }

        /**
         * Releases the buffer once conversion has finished and all output has been consumed.
         */
        void releaseBufferIfFinished() {
            if (eof && readPos == pos) {
                releaseBuffer();
            }
        }
    }

    /**
     * End-of-file marker.
     *
     * @since 1.7
     */
    static final int EOF = -1;

    /**
     * MIME chunk size per RFC 2045 section 6.8.
     *
     * <p>
     * The {@value} character limit does not count the trailing CRLF, but counts all other characters, including any equal signs.
     * </p>
     *
     * @see <a href="https://www.ietf.org/rfc/rfc2045">RFC 2045 section 6.8</a>
     */
    public static final int MIME_CHUNK_SIZE = 76;

    /**
     * PEM chunk size per RFC 1421 section 4.3.2.4.
     *
     * <p>
     * The {@value} character limit does not count the trailing CRLF, but counts all other characters, including any equal signs.
     * </p>
     *
     * @see <a href="https://tools.ietf.org/html/rfc1421">RFC 1421 section 4.3.2.4</a>
     */
    public static final int PEM_CHUNK_SIZE = 64;
    private static final int DEFAULT_BUFFER_RESIZE_FACTOR = 2;

    /**
     * Defines the default buffer size - currently {@value} - must be large enough for at least one encoded block+separator
     */
    private static final int DEFAULT_BUFFER_SIZE = 8192;

    /**
     * The maximum size buffer to allocate.
     *
     * <p>
     * This is set to the same size used in the JDK {@link ArrayList}:
     * </p>
     * <blockquote> Some VMs reserve some header words in an array. Attempts to allocate larger arrays may result in OutOfMemoryError: Requested array size
     * exceeds VM limit. </blockquote>
     */
    private static final int MAX_BUFFER_SIZE = Integer.MAX_VALUE - 8;

    /** Mask used to extract 8 bits, used in decoding bytes */
    protected static final int MASK_8BITS = 0xff;

    /**
     * Byte used to pad output.
     */
    protected static final byte PAD_DEFAULT = '='; // Allow static access to default

    /**
     * The default decoding policy.
     *
     * @since 1.15
     */
    protected static final CodecPolicy DECODING_POLICY_DEFAULT = CodecPolicy.LENIENT;

    /**
     * Chunk separator per RFC 2045 section 2.1.
     *
     * @see <a href="https://www.ietf.org/rfc/rfc2045">RFC 2045 section 2.1</a>
     */
    static final byte[] CHUNK_SEPARATOR = { '\r', '\n' };

    /**
     * The empty byte array.
     */
    static final byte[] EMPTY_BYTE_ARRAY = {};

    /**
     * Encodes or decodes input for {@link BaseNCodecInputStream} and {@link BaseNCodecOutputStream}, wrapping codec failures as I/O exceptions.
     *
     * @param doEncode   {@code true} to encode binary data, {@code false} to decode Base-N character data.
     * @param baseNCodec The codec configured for the stream's alphabet, padding, chunking, and decoding policy.
     * @param buf        The input array containing the bytes to process; no bytes are read when {@code len} is {@link #EOF}.
     * @param offset     The zero-based index of the first input byte to process.
     * @param len        The number of input bytes to process, or {@link #EOF} to finish the operation and process any buffered input.
     * @param context    The stream's mutable codec state and buffer; reuse it for successive calls on the same stream, including the final EOF call.
     * @throws IOException Thrown if the codec rejects the input with an {@link IllegalArgumentException} or {@link ArithmeticException}.
     */
    static void code(final boolean doEncode, final BaseNCodec baseNCodec, final byte[] buf, final int offset, final int len, final Context context)
            throws IOException {
        try {
            if (doEncode) {
                baseNCodec.encode(buf, offset, len, context);
            } else {
                baseNCodec.decode(buf, offset, len, context);
            }
        } catch (final IllegalArgumentException | ArithmeticException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * Create a positive capacity at least as large the minimum required capacity. If the minimum capacity is negative then this throws an OutOfMemoryError as
     * no array can be allocated.
     *
     * @param minCapacity The minimum capacity.
     * @return The capacity.
     * @throws OutOfMemoryError Thrown if the {@code minCapacity} is negative.
     */
    private static int createPositiveCapacity(final int minCapacity) {
        if (minCapacity < 0) {
            // overflow
            throw new OutOfMemoryError("Unable to allocate array size: " + (minCapacity & 0xffffffffL));
        }
        // This is called when we require buffer expansion to a very big array.
        // Use the conservative maximum buffer size if possible, otherwise the biggest required.
        //
        // Note: In this situation JDK 1.8 java.util.ArrayList returns Integer.MAX_VALUE.
        // This excludes some VMs that can exceed MAX_BUFFER_SIZE but not allocate a full
        // Integer.MAX_VALUE length array.
        // The result is that we may have to allocate an array of this size more than once if
        // the capacity must be expanded again.
        return Math.max(minCapacity, MAX_BUFFER_SIZE);
    }

    /**
     * Gets a copy of the chunk separator per RFC 2045 section 2.1.
     *
     * @return The chunk separator.
     * @see <a href="https://www.ietf.org/rfc/rfc2045">RFC 2045 section 2.1</a>
     * @since 1.15
     */
    public static byte[] getChunkSeparator() {
        return CHUNK_SEPARATOR.clone();
    }

    /**
     * Validates a nonnegative size.
     *
     * @param value The size to validate in bytes.
     * @return The validated value, unchanged.
     * @throws IllegalArgumentException Thrown if {@code value} is negative.
     */
    private static int gte0(final int value) {
        if (value < 0) {
            throw new IllegalArgumentException("value must be greater than or equal to 0.");
        }
        return value;
    }

    /**
     * Tests if a byte value is whitespace or not.
     *
     * @param byteToCheck The byte to check.
     * @return true if byte is whitespace, false otherwise.
     * @see Character#isWhitespace(int)
     * @deprecated Use {@link Character#isWhitespace(int)}.
     */
    @Deprecated
    protected static boolean isWhiteSpace(final byte byteToCheck) {
        return Character.isWhitespace(byteToCheck);
    }

    /**
     * Increases our buffer by the {@link #DEFAULT_BUFFER_RESIZE_FACTOR}.
     *
     * @param context     The context to be used.
     * @param minCapacity The minimum required capacity.
     * @return The resized byte[] buffer.
     * @throws OutOfMemoryError Thrown if the {@code minCapacity} is negative.
     */
    private static byte[] resizeBuffer(final Context context, final int minCapacity) {
        // Overflow-conscious code treats the min and new capacity as unsigned.
        final int oldCapacity = context.buffer.length;
        int newCapacity = oldCapacity * DEFAULT_BUFFER_RESIZE_FACTOR;
        if (Integer.compareUnsigned(newCapacity, minCapacity) < 0) {
            newCapacity = minCapacity;
        }
        if (Integer.compareUnsigned(newCapacity, MAX_BUFFER_SIZE) > 0) {
            newCapacity = createPositiveCapacity(minCapacity);
        }
        final byte[] b = Arrays.copyOf(context.buffer, newCapacity);
        context.buffer = b;
        return b;
    }

    /**
     * Converts a nonnegative integer to its minimal unsigned, big-endian byte representation.
     *
     * <p>
     * This method omits the leading zero byte that {@link BigInteger#toByteArray()} adds when the high bit of a positive integer's magnitude is set.
     * {@link BigInteger#ZERO} maps to an empty array.
     * </p>
     *
     * @param bigInteger The nonnegative integer to convert.
     * @return The unsigned magnitude without leading zero bytes.
     * @throws NullPointerException     Thrown if {@code bigInteger} is {@code null}.
     * @throws IllegalArgumentException Thrown if {@code bigInteger} is negative.
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc3275#section-4.0.1">RFC 3275, Section 4.0.1, The ds:CryptoBinary Simple Type</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc8017#section-4.1">RFC 8017, Section 4.1, Integer-to-Octet-String Primitive (I2OSP)</a>
     */
    static byte[] toUnsignedBytes(final BigInteger bigInteger) {
        final int signum = Objects.requireNonNull(bigInteger, "bigInteger").signum();
        if (signum < 0) {
            throw new IllegalArgumentException("bigInteger must not be negative.");
        }
        if (signum == 0) {
            return EMPTY_BYTE_ARRAY;
        }
        final byte[] bytes = bigInteger.toByteArray();
        return bytes[0] == 0 ? Arrays.copyOfRange(bytes, 1, bytes.length) : bytes;
    }

    /**
     * Deprecated: Will be removed in 2.0.
     * <p>
     * Instance variable just in case it needs to vary later
     * </p>
     *
     * @deprecated Use {@link #pad}. Will be removed in 2.0.
     */
    @Deprecated
    protected final byte PAD = PAD_DEFAULT;

    /** Pad byte. Instance variable just in case it needs to vary later. */
    protected final byte pad;

    /** Number of bytes in each full block of unencoded data, for example 3 for Base64 and 5 for Base32. */
    private final int unencodedBlockSize;

    /** Number of bytes in each full block of encoded data, for example 4 for Base64 and 8 for Base32. */
    private final int encodedBlockSize;

    /**
     * Chunk size for encoding and strict decoding. A value of zero or less implies no chunking of the encoded data. Rounded down to the nearest multiple of
     * encodedBlockSize.
     */
    protected final int lineLength;

    /**
     * Size of chunk separator. Not used unless {@link #lineLength} &gt; 0.
     */
    private final int chunkSeparatorLength;

    /**
     * Decoding policy, including canonical validation for Base32 and Base64.
     */
    private final CodecPolicy decodingPolicy;

    /**
     * Decode table to use.
     */
    final byte[] decodeTable;

    /**
     * Encode table.
     */
    final byte[] encodeTable;

    /**
     * Constructs a new instance for a subclass.
     *
     * @param builder How to build this portion of the instance.
     * @since 1.20.0
     */
    protected BaseNCodec(final AbstractBuilder<?, ?> builder) {
        this.unencodedBlockSize = gte0(builder.unencodedBlockSize);
        this.encodedBlockSize = gte0(builder.encodedBlockSize);
        final boolean useChunking = builder.lineLength > 0 && builder.lineSeparator.length > 0;
        this.lineLength = useChunking ? builder.lineLength / builder.encodedBlockSize * builder.encodedBlockSize : 0;
        this.chunkSeparatorLength = builder.lineSeparator.length;
        this.pad = builder.padding;
        this.decodingPolicy = Objects.requireNonNull(builder.decodingPolicy, "codecPolicy");
        this.encodeTable = Objects.requireNonNull(builder.getEncodeTable(), "builder.getEncodeTable()");
        this.decodeTable = builder.getDecodeTable();
    }

    /**
     * Constructs a new instance.
     * <p>
     * Note {@code lineLength} is rounded down to the nearest multiple of the encoded block size. If {@code chunkSeparatorLength} is zero, then chunking is
     * disabled.
     * </p>
     *
     * @param unencodedBlockSize   The size of an unencoded block (for example Base64 = 3).
     * @param encodedBlockSize     The size of an encoded block (for example Base64 = 4).
     * @param lineLength           if &gt; 0, use chunking with a length {@code lineLength}.
     * @param chunkSeparatorLength The chunk separator length, if relevant.
     * @deprecated Use {@link BaseNCodec#BaseNCodec(AbstractBuilder)}.
     */
    @Deprecated
    protected BaseNCodec(final int unencodedBlockSize, final int encodedBlockSize, final int lineLength, final int chunkSeparatorLength) {
        this(unencodedBlockSize, encodedBlockSize, lineLength, chunkSeparatorLength, PAD_DEFAULT);
    }

    /**
     * Constructs a new instance.
     * <p>
     * Note {@code lineLength} is rounded down to the nearest multiple of the encoded block size. If {@code chunkSeparatorLength} is zero, then chunking is
     * disabled.
     * </p>
     *
     * @param unencodedBlockSize   The size of an unencoded block (for example Base64 = 3).
     * @param encodedBlockSize     The size of an encoded block (for example Base64 = 4).
     * @param lineLength           if &gt; 0, use chunking with a length {@code lineLength}.
     * @param chunkSeparatorLength The chunk separator length, if relevant.
     * @param pad                  byte used as padding byte.
     * @deprecated Use {@link BaseNCodec#BaseNCodec(AbstractBuilder)}.
     */
    @Deprecated
    protected BaseNCodec(final int unencodedBlockSize, final int encodedBlockSize, final int lineLength, final int chunkSeparatorLength, final byte pad) {
        this(unencodedBlockSize, encodedBlockSize, lineLength, chunkSeparatorLength, pad, DECODING_POLICY_DEFAULT);
    }

    /**
     * Constructs a new instance.
     * <p>
     * Note {@code lineLength} is rounded down to the nearest multiple of the encoded block size. If {@code chunkSeparatorLength} is zero, then chunking is
     * disabled.
     * </p>
     *
     * @param unencodedBlockSize   The size of an unencoded block (for example Base64 = 3).
     * @param encodedBlockSize     The size of an encoded block (for example Base64 = 4).
     * @param lineLength           if &gt; 0, use chunking with a length {@code lineLength}.
     * @param chunkSeparatorLength The chunk separator length, if relevant.
     * @param pad                  byte used as padding byte.
     * @param decodingPolicy       Decoding policy.
     * @since 1.15
     * @deprecated Use {@link BaseNCodec#BaseNCodec(AbstractBuilder)}.
     */
    @Deprecated
    protected BaseNCodec(final int unencodedBlockSize, final int encodedBlockSize, final int lineLength, final int chunkSeparatorLength, final byte pad,
            final CodecPolicy decodingPolicy) {
        this.unencodedBlockSize = unencodedBlockSize;
        this.encodedBlockSize = encodedBlockSize;
        final boolean useChunking = lineLength > 0 && chunkSeparatorLength > 0;
        this.lineLength = useChunking ? lineLength / encodedBlockSize * encodedBlockSize : 0;
        this.chunkSeparatorLength = chunkSeparatorLength;
        this.pad = pad;
        this.decodingPolicy = Objects.requireNonNull(decodingPolicy, "codecPolicy");
        this.encodeTable = null;
        this.decodeTable = null;
    }

    /**
     * Returns the amount of buffered data available for reading.
     *
     * @param context The context to be used.
     * @return The amount of buffered data available for reading.
     */
    int available(final Context context) { // package protected for access from I/O streams
        return hasData(context) ? context.pos - context.readPos : 0;
    }

    /**
     * Tests whether a proposed line separator contains the padding byte, a byte in the encoding alphabet, or a byte mapped to a digit by the decode table.
     *
     * @param arrayOctet The bytes to test, or {@code null}.
     * @return {@code true} if any byte conflicts with the alphabet or padding, {@code false} otherwise.
     */
    protected boolean containsAlphabetOrPad(final byte[] arrayOctet) {
        if (arrayOctet != null) {
            for (final byte element : arrayOctet) {
                if (pad == element || isInAlphabet(element) || isInEncodeTable(element)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Decodes a {@code byte[]} containing characters in the Base-N alphabet.
     *
     * <p>
     * Uses this instance's decoding policy. Lenient decoding can accept multiple representations of the same bytes. For canonical Base32 or Base64 input,
     * configure {@link CodecPolicy#STRICT}; see the class documentation for examples and guidance on comparing encoded values.
     * </p>
     *
     * @param array A byte array containing Base-N character data, or {@code null}.
     * @return The decoded bytes, or {@code array} itself if it is {@code null} or empty.
     * @throws IllegalArgumentException Thrown when a problem is detected processing data.
     */
    @Override
    public byte[] decode(final byte[] array) {
        if (BinaryCodec.isEmpty(array)) {
            return array;
        }
        final Context context = new Context();
        decode(array, 0, array.length, context);
        decode(array, 0, EOF, context); // Notify decoder of EOF.
        final byte[] result = new byte[context.pos];
        readResults(result, 0, result.length, context);
        return result;
    }

    /**
     * Decodes a byte[] containing characters in the Base-N alphabet into a temporary context buffer.
     * <p>
     * This method is package protected for access from I/O streams.
     * </p>
     *
     * @param array   A byte array containing Base-N character data.
     * @param offset  The zero-based index of the first input byte to decode.
     * @param length  The number of input bytes to decode, or {@link #EOF} to finish decoding and process any buffered input. A length of zero preserves the
     *                decoding state and produces no output.
     * @param context The mutable decoding state and output buffer used by the byte-array methods and I/O streams. Use a new context for each operation,
     *                reuse it across input chunks and the final EOF call, and retrieve buffered output with {@link #readResults(byte[], int, int, Context)}.
     * @throws IllegalArgumentException Thrown when a problem is detected processing data.
     */
    abstract void decode(byte[] array, int offset, int length, Context context);

    /**
     * Decodes a {@code byte[]} or {@link String} using this Base-N codec.
     *
     * <p>
     * Uses this instance's decoding policy. Lenient decoding can accept multiple representations of the same bytes. For canonical Base32 or Base64 input,
     * configure {@link CodecPolicy#STRICT}; see the class documentation for examples and guidance on comparing encoded values.
     * </p>
     *
     * @param obj The non-null byte array or string to decode.
     * @return The decoded {@code byte[]}.
     * @throws DecoderException         Thrown if {@code obj} is {@code null} or is neither a {@code byte[]} nor a {@link String}.
     * @throws IllegalArgumentException Thrown if this codec rejects the input.
     */
    @Override
    public Object decode(final Object obj) throws DecoderException {
        if (obj instanceof byte[]) {
            return decode((byte[]) obj);
        }
        if (obj instanceof String) {
            return decode((String) obj);
        }
        throw new DecoderException("Parameter supplied to Base-N decode is not a byte[] or a String");
    }

    /**
     * Decodes a string containing characters in the Base-N alphabet.
     *
     * <p>
     * Uses this instance's decoding policy. Lenient decoding can accept multiple representations of the same bytes. For canonical Base32 or Base64 input,
     * configure {@link CodecPolicy#STRICT}; see the class documentation for examples and guidance on comparing encoded values.
     * </p>
     *
     * @param array A string containing Base-N character data, or {@code null}.
     * @return The decoded bytes, or {@code null} for null input.
     * @throws IllegalArgumentException Thrown when a problem is detected processing data.
     */
    public byte[] decode(final String array) {
        return decode(StringUtils.getBytesUtf8(array));
    }

    /**
     * Encodes the entire byte array using this Base-N codec.
     *
     * @param array The binary data to encode, or {@code null}.
     * @return The encoded bytes, or {@code array} itself if it is {@code null} or empty.
     * @throws IllegalArgumentException Thrown if this codec cannot encode the input.
     */
    @Override
    public byte[] encode(final byte[] array) {
        if (BinaryCodec.isEmpty(array)) {
            return array;
        }
        return encode(array, 0, array.length);
    }

    /**
     * Encodes {@code length} bytes from {@code array} starting at {@code offset}.
     *
     * <p>
     * If {@code array} is {@code null} or empty, this method returns it unchanged without validating {@code offset} or {@code length}.
     * For a nonempty array, a length of zero is valid at any offset from {@code 0} through {@code array.length} and produces an empty array.
     * </p>
     *
     * @param array  The binary data to encode, or {@code null}.
     * @param offset The starting offset in {@code array}.
     * @param length The number of bytes to encode.
     * @return The encoded bytes, or {@code array} itself if it is {@code null} or empty.
     * @throws IndexOutOfBoundsException Thrown for a nonempty array if {@code offset} or {@code length} is negative or if {@code length} exceeds
     *                                   {@code array.length - offset}.
     * @throws IllegalArgumentException  Thrown if this codec cannot encode the requested bytes.
     * @since 1.11
     */
    public byte[] encode(final byte[] array, final int offset, final int length) {
        if (BinaryCodec.isEmpty(array)) {
            return array;
        }
        if (offset < 0 || length < 0 || offset > array.length - length) {
            throw new IndexOutOfBoundsException();
        }
        final Context context = new Context();
        encode(array, offset, length, context);
        encode(array, offset, EOF, context); // Notify encoder of EOF.
        final byte[] buf = new byte[context.pos - context.readPos];
        readResults(buf, 0, buf.length, context);
        return buf;
    }

    /**
     * Encodes a byte[] containing binary data into a temporary context buffer containing characters in the Base-N alphabet.
     * <p>
     * This method is package protected for access from I/O streams.
     * </p>
     *
     * @param array   A byte array containing binary data.
     * @param offset  The zero-based index of the first input byte to encode.
     * @param length  The number of input bytes to encode, or {@link #EOF} to finish encoding and process any buffered input.
     * @param context The mutable encoding state and output buffer used by the byte-array methods and I/O streams. Use a new context for each operation,
     *                reuse it across input chunks and the final EOF call, and retrieve buffered output with {@link #readResults(byte[], int, int, Context)}.
     * @throws IllegalArgumentException Thrown when a problem is detected processing data.
     */
    abstract void encode(byte[] array, int offset, int length, Context context);

    /**
     * Encodes a {@code byte[]} using this Base-N codec.
     *
     * @param obj The byte array to encode.
     * @return The encoded {@code byte[]}.
     * @throws EncoderException         Thrown if the input is not a {@code byte[]}.
     * @throws IllegalArgumentException Thrown if this codec cannot encode the input.
     */
    @Override
    public Object encode(final Object obj) throws EncoderException {
        if (!(obj instanceof byte[])) {
            throw new EncoderException("Parameter supplied to Base-N encode is not a byte[]");
        }
        return encode((byte[]) obj);
    }

    /**
     * Encodes binary data and interprets the encoded bytes as UTF-8, like {@link #encodeToString(byte[])}.
     *
     * <p>
     * Use {@link #encode(byte[])} to preserve the exact bytes if a custom alphabet, padding byte, or line separator can produce invalid UTF-8.
     * </p>
     *
     * @param array The binary data to encode, or {@code null}.
     * @return The encoded string, or {@code null} for null input.
     * @throws IllegalArgumentException Thrown if this codec cannot encode the input.
     * @since 1.5
     */
    public String encodeAsString(final byte[] array) {
        return StringUtils.newStringUtf8(encode(array));
    }

    /**
     * Encodes binary data and interprets the encoded bytes as UTF-8.
     *
     * <p>
     * Use {@link #encode(byte[])} to preserve the exact bytes if a custom alphabet, padding byte, or line separator can produce invalid UTF-8.
     * </p>
     *
     * @param array The binary data to encode, or {@code null}.
     * @return The encoded string, or {@code null} for null input.
     * @throws IllegalArgumentException Thrown if this codec cannot encode the input.
     */
    public String encodeToString(final byte[] array) {
        return StringUtils.newStringUtf8(encode(array));
    }

    /**
     * Ensures that the buffer has room for {@code size} bytes
     *
     * @param size    minimum spare space required.
     * @param context The context to be used.
     * @return The buffer.
     */
    protected byte[] ensureBufferSize(final int size, final Context context) {
        if (context.buffer == null) {
            context.buffer = new byte[Math.max(size, getDefaultBufferSize())];
            context.pos = 0;
            context.readPos = 0;
            // Overflow-conscious:
            // x + y > z == x + y - z > 0
        } else if (context.pos + size - context.buffer.length > 0) {
            return resizeBuffer(context, context.pos + size);
        }
        return context.buffer;
    }

    /**
     * Gets the decoding behavior policy.
     *
     * <p>
     * The default is {@link CodecPolicy#LENIENT} except for {@link Base45}, which supports only {@link CodecPolicy#STRICT}.
     * Strict decoding rejects invalid trailing bits and, for Base32 and Base64, noncanonical input as described in this class.
     * </p>
     *
     * @return The decoding policy.
     * @since 1.15
     */
    public CodecPolicy getCodecPolicy() {
        return decodingPolicy;
    }

    /**
     * Gets the default buffer size. Can be overridden.
     *
     * @return The default buffer size.
     */
    protected int getDefaultBufferSize() {
        return DEFAULT_BUFFER_SIZE;
    }

    /**
     * Gets the number of bytes needed to encode the supplied array.
     *
     * <p>
     * This implementation counts a full encoded block for a partial input block, so it can overestimate the length when the encoder omits padding.
     * When chunking is enabled, it counts a separator after each line, including a final partial line.
     * </p>
     *
     * @param array The input array.
     * @return The encoded length in bytes, which can exceed {@link Integer#MAX_VALUE}.
     * @throws NullPointerException Thrown if {@code array} is {@code null}.
     */
    public long getEncodedLength(final byte[] array) {
        return getEncodedLengthWithPadding(array.length);
    }

    /**
     * Gets the encoded length for a given input size, including padding and line separators.
     *
     * @param inputLength The number of input bytes.
     * @return The padded encoded length in bytes.
     * @throws IllegalArgumentException Thrown if {@code inputLength} is negative.
     */
    long getEncodedLengthWithPadding(final int inputLength) {
        final long length = gte0(inputLength);
        final long blocks = (length + unencodedBlockSize - 1) / unencodedBlockSize;
        final long encodedLength = blocks * encodedBlockSize;
        if (lineLength > 0) {
            final long lines = (encodedLength + lineLength - 1) / lineLength;
            return encodedLength + lines * chunkSeparatorLength;
        }
        return encodedLength;
    }

    /**
     * Tests whether this object has buffered data for reading.
     *
     * @param context The context to be used.
     * @return true if there is data still available for reading.
     */
    boolean hasData(final Context context) { // package protected for access from I/O streams
        return context.pos > context.readPos;
    }

    /**
     * Tests whether the configured decode table maps a byte to a digit.
     *
     * <p>
     * This includes aliases for a digit, even when strict decoding rejects them.
     * </p>
     *
     * @param value The value to test.
     * @return {@code true} if the byte maps to a digit, {@code false} otherwise.
     */
    protected abstract boolean isInAlphabet(byte value);

    /**
     * Tests whether each byte maps to a digit or is allowed by {@code allowWhitespacePad}.
     *
     * <p>
     * With {@code allowWhitespacePad} set to {@code false}, every byte must map to a digit in the configured decode table. With {@code true}, this method
     * also accepts {@link Character#isWhitespace(int) whitespace} and the configured padding byte in any position. {@link Base45} allows whitespace but
     * makes no exception for padding.
     * </p>
     *
     * <p>
     * This check is independent of the decoding policy. A result of {@code true} does not guarantee that {@link #decode(byte[])} will accept the input.
     * For example, a single hexadecimal digit belongs to the Base16 alphabet, but strict Base16 decoding requires an even number of digits.
     * </p>
     *
     * @param arrayOctet         The bytes to test.
     * @param allowWhitespacePad Whether to allow whitespace and padding in addition to mapped digits.
     * @return {@code true} if every byte is allowed or the array is empty, {@code false} otherwise.
     * @see #isInAlphabet(byte)
     */
    public boolean isInAlphabet(final byte[] arrayOctet, final boolean allowWhitespacePad) {
        for (final byte octet : arrayOctet) {
            if (!isInAlphabet(octet) && (!allowWhitespacePad || octet != pad && !Character.isWhitespace(octet))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tests the UTF-8 bytes of a string using {@link #isInAlphabet(byte[], boolean)} with {@code allowWhitespacePad} set to {@code true}.
     *
     * <p>
     * This check accepts whitespace and, except for {@link Base45}, the configured padding byte, regardless of the decoding policy.
     * A result of {@code true} does not guarantee that {@link #decode(String)} will accept the input.
     * </p>
     *
     * @param basen The string to test.
     * @return {@code true} if every byte is allowed or the string is empty, {@code false} otherwise.
     */
    public boolean isInAlphabet(final String basen) {
        return isInAlphabet(StringUtils.getBytesUtf8(basen), true);
    }

    /**
     * Tests whether the encoder can emit a byte as a digit, independently of the decode table.
     *
     * @param value The byte to test.
     * @return {@code true} if the encoding alphabet contains the byte, {@code false} otherwise.
     */
    final boolean isInEncodeTable(final byte value) {
        // The deprecated constructors do not supply an encode table.
        if (encodeTable != null) {
            for (final byte element : encodeTable) {
                if (element == value) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Tests whether decoding behavior is strict.
     *
     * <p>
     * Strict decoding rejects invalid trailing bits and, for Base32 and Base64, noncanonical input as described in this class.
     * </p>
     *
     * @return true if using strict decoding.
     * @since 1.15
     */
    public boolean isStrictDecoding() {
        return decodingPolicy == CodecPolicy.STRICT;
    }

    /**
     * Copies up to {@code available} bytes of buffered output into {@code b} starting at {@code position}.
     *
     * @param b         byte[] array to extract the buffered data into.
     * @param position  position in byte[] array to start extraction at.
     * @param available amount of bytes we're allowed to extract. We may extract fewer (if fewer are available).
     * @param context   The context to be used.
     * @return {@link #EOF} if conversion has finished and no buffered output remains. Otherwise, the number of bytes copied, which can be zero
     *         if more input is needed or no bytes were requested.
     */
    int readResults(final byte[] b, final int position, final int available, final Context context) {
        if (hasData(context)) {
            final int len = Math.min(available(context), available);
            System.arraycopy(context.buffer, context.readPos, b, position, len);
            context.readPos += len;
            if (!hasData(context)) {
                // All data read.
                // Reset position markers but do not set buffer to null to allow its reuse.
                // hasData(context) will still return false, and this method will return 0 until
                // more data is available, or -1 if EOF.
                context.pos = context.readPos = 0;
            }
            return len;
        }
        return context.eof ? EOF : 0;
    }

    /**
     * Validates a byte against the canonical Base32 or Base64 encoding, consuming padding and line separators.
     *
     * @param value The unsigned input byte.
     * @param lineSeparator The configured line separator.
     * @param padded Whether the encoder pads partial blocks.
     * @param context The decoding context, whose modulus counts alphabet characters only.
     * @return Whether the byte is an alphabet character to decode.
     * @throws IllegalArgumentException Thrown if the byte cannot occur in a canonical encoding.
     */
    boolean validateCanonicalByte(final int value, final byte[] lineSeparator, final boolean padded, final Context context) {
        if (lineLength > 0 && (context.strictSeparatorPos > 0 || context.currentLinePos == lineLength ||
                value == (lineSeparator[0] & MASK_8BITS))) {
            if (context.currentLinePos == 0 || value != (lineSeparator[context.strictSeparatorPos] & MASK_8BITS)) {
                throw new IllegalArgumentException("Strict decoding: Invalid line separator or line length.");
            }
            if (context.strictSeparatorPos == 0) {
                validateCanonicalPadding(padded, context);
                context.strictFinalLine = context.currentLinePos < lineLength;
            }
            if (++context.strictSeparatorPos == lineSeparator.length) {
                context.strictSeparatorPos = 0;
                context.currentLinePos = 0;
            }
            return false;
        }
        if (context.strictFinalLine) {
            throw new IllegalArgumentException("Strict decoding: Data follows the final line separator.");
        }
        if (value == (pad & MASK_8BITS)) {
            if (!padded || context.modulus == 0 || context.strictPadding >= encodedBlockSize - context.modulus) {
                throw new IllegalArgumentException("Strict decoding: Unexpected padding.");
            }
            context.strictPadding++;
        } else {
            final int decoded = value < decodeTable.length ? decodeTable[value] : -1;
            if (context.strictPadding != 0 || decoded < 0 || decoded >= encodeTable.length || (encodeTable[decoded] & MASK_8BITS) != value) {
                throw new IllegalArgumentException("Strict decoding: Unexpected character or data after padding.");
            }
        }
        if (lineLength > 0) {
            context.currentLinePos++;
        }
        return value != (pad & MASK_8BITS);
    }

    /**
     * Validates the end of a canonical Base32 or Base64 encoding.
     *
     * @param padded Whether the encoder pads partial blocks.
     * @param context The decoding context.
     * @throws IllegalArgumentException Thrown if padding or the final line separator is incomplete.
     */
    void validateCanonicalEnd(final boolean padded, final Context context) {
        validateCanonicalPadding(padded, context);
        if (context.strictSeparatorPos != 0 || context.currentLinePos != 0) {
            throw new IllegalArgumentException("Strict decoding: Missing or incomplete final line separator.");
        }
    }

    /**
     * Validates the number of padding bytes at the end of a line or input.
     *
     * @param padded Whether the encoder pads partial blocks.
     * @param context The decoding context.
     * @throws IllegalArgumentException Thrown if required padding is missing.
     */
    private void validateCanonicalPadding(final boolean padded, final Context context) {
        if (padded && context.modulus != 0 && context.strictPadding != encodedBlockSize - context.modulus) {
            throw new IllegalArgumentException("Strict decoding: Incorrect padding length.");
        }
    }
}
