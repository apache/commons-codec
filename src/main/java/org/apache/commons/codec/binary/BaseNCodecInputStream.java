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

import static org.apache.commons.codec.binary.BaseNCodec.EOF;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.commons.codec.binary.BaseNCodec.StreamContext;

/**
 * Decodes or encodes Base-N data read from an input stream.
 *
 * <p>
 * Read to EOF to complete conversion and validation. Reaching EOF leaves the underlying stream open. Calling {@link #close()} closes the underlying
 * stream without reading any remaining input. Subsequent nonempty reads and positive skips throw {@link IOException}, even if output was buffered.
 * </p>
 *
 * <p>
 * If the codec rejects malformed input or an input limit is exceeded, the stream discards pending output. Subsequent nonempty reads and positive
 * skips throw {@link IOException} without reading the underlying stream again. {@link #available()} returns zero. An I/O error from the underlying
 * stream does not by itself prevent further reads.
 * </p>
 *
 * @param <C> A BaseNCodec subclass.
 * @param <T> A BaseNCodecInputStream subclass.
 * @param <B> The builder subclass.
 * @since 1.5
 * @see Base16InputStream
 * @see Base32InputStream
 * @see Base45InputStream
 * @see Base58InputStream
 * @see Base64InputStream
 */
public class BaseNCodecInputStream<C extends BaseNCodec, T extends BaseNCodecInputStream<C, T, B>, B extends BaseNCodecInputStream.AbstracBuilder<T, C, B>>
        extends FilterInputStream {

    /**
     * Builds input stream instances in {@link BaseNCodec} format.
     *
     * @param <T> The input stream type to build.
     * @param <C> A {@link BaseNCodec} subclass.
     * @param <B> The builder subclass.
     * @since 1.20.0
     */
    public abstract static class AbstracBuilder<T, C extends BaseNCodec, B extends AbstractBaseNCodecStreamBuilder<T, C, B>>
        extends AbstractBaseNCodecStreamBuilder<T, C, B> {

        private InputStream inputStream;

        /**
         * Constructs a new instance.
         */
        public AbstracBuilder() {
            // super
        }

        /**
         * Gets the input stream.
         *
         * @return The input stream.
         */
        protected InputStream getInputStream() {
            return inputStream;
        }

        /**
         * Sets the input bytes.
         *
         * @param inputBytes The input bytes.
         * @return {@code this} instance.
         * @since 1.22.0
         */
        public B setByteArray(final byte[] inputBytes) {
            return setInputStream(inputBytes == null ? null : new ByteArrayInputStream(inputBytes));
        }

        /**
         * Sets the input stream.
         *
         * @param inputStream The input stream.
         * @return {@code this} instance.
         */
        public B setInputStream(final InputStream inputStream) {
            this.inputStream = inputStream;
            return asThis();
        }
    }

    private final C baseNCodec;
    private final boolean doEncode;
    private final byte[] singleByte = new byte[1];
    private final byte[] buf;
    private final StreamContext context = new StreamContext();

    /** Ensures only the first caller closes the underlying stream, even if closing fails. */
    private final AtomicBoolean closed = new AtomicBoolean();

    /**
     * Constructs a new instance.
     *
     * @param builder A builder.
     * @since 1.20.0
     */
    @SuppressWarnings("resource") // Caller closes.
    protected BaseNCodecInputStream(final AbstracBuilder<T, C, B> builder) {
        super(builder.getInputStream());
        this.baseNCodec = builder.getBaseNCodec();
        this.doEncode = builder.getEncode();
        this.buf = new byte[doEncode ? 4096 : 8192];
    }

    /**
     * Constructs a new instance.
     *
     * @param inputStream The input stream.
     * @param baseNCodec  The codec.
     * @param doEncode    set to true to perform encoding, else decoding.
     */
    protected BaseNCodecInputStream(final InputStream inputStream, final C baseNCodec, final boolean doEncode) {
        super(inputStream);
        this.doEncode = doEncode;
        this.baseNCodec = baseNCodec;
        this.buf = new byte[doEncode ? 4096 : 8192];
    }

    /**
     * Gets an indicator of whether more output may be available.
     *
     * <p>
     * A value of one does not guarantee a nonblocking read. Buffered output remains available after successful conversion at EOF until the output is consumed
     * or this stream is closed. This method does not read from or query the underlying stream.
     * </p>
     *
     * @return {@code 0} if this stream is closed, the codec rejected the input, or the codec reached EOF and no buffered output remains, {@code 1} otherwise.
     * @throws IOException Thrown if an I/O error occurs.
     * @since 1.7
     */
    @Override
    public int available() throws IOException {
        if (closed.get() || context.hasFailed()) {
            return 0;
        }
        // Report EOF only after all buffered output has been consumed.
        return context.eof && !baseNCodec.hasData(context) ? 0 : 1;
    }

    /**
     * Closes this stream and the underlying stream without reading or validating the remaining input.
     *
     * <p>
     * Subsequent calls have no effect, even if the first call failed. Once closed, nonempty reads and positive skips throw {@link IOException} and
     * {@link #available()} returns zero. Valid zero-length reads and {@code skip(0)} still return zero.
     * </p>
     *
     * @throws IOException Thrown if closing the underlying stream fails.
     * @since 1.23.1
     */
    @Override
    public void close() throws IOException {
        if (closed.compareAndSet(false, true)) {
            super.close();
        }
    }

    /**
     * Reads and processes the next chunk or signals EOF to the codec.
     *
     * @throws IOException Thrown if the source read fails or the codec rejects the input.
     */
    private void fillBuffer() throws IOException {
        final int count = in.read(buf);
        try {
            BaseNCodec.code(doEncode, baseNCodec, buf, 0, count, context);
        } catch (final IOException e) {
            // The source has already advanced and the codec may have partially processed the rejected chunk.
            context.fail(e);
            throw e;
        }
    }

    /**
     * Tests whether decoding behavior is strict.
     *
     * <p>
     * Strict decoding rejects invalid trailing bits and, for Base32 and Base64, noncanonical input. Decoding errors are reported as {@link IOException}.
     * To complete validation, consume this stream to EOF. Decoded bytes can be emitted before a later validation error.
     * </p>
     *
     * @return true if using strict decoding.
     * @since 1.15
     */
    public boolean isStrictDecoding() {
        return baseNCodec.isStrictDecoding();
    }

    /**
     * Marks the current position in this input stream.
     * <p>
     * The {@link #mark} method of {@link BaseNCodecInputStream} does nothing.
     * </p>
     *
     * @param readLimit The maximum limit of bytes that can be read before the mark position becomes invalid.
     * @see #markSupported()
     * @since 1.7
     */
    @Override
    public synchronized void mark(final int readLimit) {
        // noop
    }

    /**
     * {@inheritDoc}
     *
     * @return Always returns {@code false}.
     */
    @Override
    public boolean markSupported() {
        return false; // not an easy job to support marks
    }

    /**
     * Reads one {@code byte} from this input stream.
     *
     * @return The byte as an integer in the range 0 to 255, or {@code -1} if EOF has been reached.
     * @throws IOException Thrown if this stream is closed, the codec has rejected input, or an I/O error occurs.
     */
    @Override
    public int read() throws IOException {
        int r = read(singleByte, 0, 1);
        while (r == 0) {
            r = read(singleByte, 0, 1);
        }
        if (r > 0) {
            final byte b = singleByte[0];
            return b < 0 ? 256 + b : b;
        }
        return EOF;
    }

    /**
     * Reads up to {@code len} bytes into {@code array} starting at {@code offset}.
     *
     * <p>
     * While this stream is open, buffered output remains readable after successful conversion at EOF. Once that output is drained, further nonempty reads
     * return {@code -1} without reading the underlying stream again. After {@link #close()}, only valid zero-length reads succeed.
     * </p>
     *
     * <p>
     * If decoding fails or a {@link Base58InputStream} exceeds its cumulative input limit, this and subsequent nonempty reads throw {@link IOException}.
     * Bytes already copied to the destination array remain there. Valid zero-length reads still return zero.
     * </p>
     *
     * @param array  The destination byte array.
     * @param offset The starting offset in {@code array}.
     * @param len    The maximum number of bytes to read.
     * @return The number of bytes read, {@code 0} if {@code len} is zero, or {@code -1} if the end of the stream has been reached.
     * @throws IOException               Thrown for a nonempty read if the stream is closed, the codec has rejected input, or an I/O error occurs.
     * @throws NullPointerException      Thrown if {@code array} is {@code null}.
     * @throws IndexOutOfBoundsException Thrown if {@code offset} or {@code len} is negative, or if {@code len} exceeds {@code array.length - offset}.
     */
    @Override
    public int read(final byte[] array, final int offset, final int len) throws IOException {
        Objects.requireNonNull(array, "array");
        if (offset < 0 || len < 0 || offset > array.length - len) {
            throw new IndexOutOfBoundsException();
        }
        if (len == 0) {
            return 0;
        }
        if (closed.get()) {
            throw new IOException("Stream closed");
        }
        context.checkFailure();
        int readLen = 0;
        /*
         * Rationale for while-loop on (readLen == 0): ----- Base32.readResults() usually returns > 0 or EOF (-1). In the rare case where it returns 0, we just
         * keep trying.
         *
         * This is essentially an undocumented contract for InputStream implementers that want their code to work properly with java.io.InputStreamReader, since
         * the latter hates it when InputStream.read(byte[]) returns a zero. Unfortunately our readResults() call must return 0 if a large amount of the data
         * being decoded was non-base32, so this while-loop enables proper interop with InputStreamReader for that scenario. ----- This is a fix for CODEC-101
         */
        // Attempt to read the request length
        while (readLen < len) {
            if (!context.eof && !baseNCodec.hasData(context)) {
                fillBuffer();
            }
            final int read = baseNCodec.readResults(array, offset + readLen, len - readLen, context);
            if (read < 0) {
                // Return the amount read or EOF
                return readLen != 0 ? readLen : -1;
            }
            readLen += read;
        }
        return readLen;
    }

    /**
     * Always throws {@link IOException} because this stream does not support resetting.
     *
     * @throws IOException Thrown if this method is invoked.
     * @since 1.7
     */
    @Override
    public synchronized void reset() throws IOException {
        throw new IOException("mark/reset not supported");
    }

    /**
     * Skips up to {@code n} bytes of decoded or encoded output.
     *
     * @param n The number of bytes to skip.
     * @return The number of bytes skipped. Skipping zero bytes returns zero even after {@link #close()}.
     * @throws IllegalArgumentException Thrown if the provided skip length is negative.
     * @throws IOException              Thrown for a positive skip if the stream is closed, the codec has rejected input, or an I/O error occurs.
     * @since 1.7
     */
    @Override
    public long skip(final long n) throws IOException {
        if (n < 0) {
            throw new IllegalArgumentException("Negative skip length: " + n);
        }
        // skip in chunks of 512 bytes
        final byte[] b = new byte[512];
        long todo = n;
        while (todo > 0) {
            int len = (int) Math.min(b.length, todo);
            len = this.read(b, 0, len);
            if (len == EOF) {
                break;
            }
            todo -= len;
        }
        return n - todo;
    }
}
