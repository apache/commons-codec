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
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.codec.binary.BaseNCodec.StreamContext;

/**
 * Decodes or encodes Base-N data read from an input stream.
 *
 * <p>
 * The {@link #read(byte[])} and {@link #read(byte[], int, int)} methods return available output without waiting to fill the caller's buffer.
 * A short read or a zero result from {@link #available()} can be followed by more data or a validation error. {@link Base58InputStream} requires the
 * entire input before it can produce output.
 * </p>
 *
 * <p>
 * If the underlying stream returns zero bytes for a nonempty read, this stream retries once. Two consecutive zero-byte reads cause the current
 * read or skip to throw {@link IOException}. The stream preserves partial codec input so that a later read can continue.
 * </p>
 *
 * <p>
 * Read to EOF to complete conversion and validation. This stream reuses its codec buffer until conversion ends and all output has been read or skipped,
 * then releases it without closing the underlying stream. Calling {@link #close()} discards any unread output and closes the underlying stream without
 * reading any remaining input. Subsequent nonempty reads and positive skips throw {@link IOException}.
 * </p>
 *
 * <p>
 * If the codec rejects the input, including during final conversion at EOF, this stream throws {@link IOException} and discards buffered data.
 * Subsequent nonempty reads and positive skips throw {@link IOException} without reading the underlying stream again. {@link #available()} returns
 * zero. An I/O error from the underlying stream does not by itself prevent further reads.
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

    /**
     * The active codec state, or null once closed. Detaching it atomically lets only one caller close the source and leaves an in-progress
     * conversion's buffer intact.
     */
    private final AtomicReference<StreamContext> context = new AtomicReference<>(new StreamContext());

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
     * Gets the number of encoded or decoded bytes buffered for reading.
     *
     * <p>
     * This method neither reads from nor queries the underlying stream. It returns zero before the first read or skip and whenever the output buffer is
     * empty, even if more input is available. To detect EOF, read until {@link #read()} returns {@code -1}.
     * </p>
     *
     * <p>
     * The count excludes bytes already read or skipped. After the codec reaches EOF, this method continues to count any remaining buffered output.
     * It returns zero if this stream is closed or the codec has rejected the input.
     * </p>
     *
     * @return The number of buffered output bytes that can be read or skipped without blocking.
     * @throws IOException Thrown if an I/O error occurs.
     * @since 1.7
     */
    @Override
    public int available() throws IOException {
        final StreamContext current = context.get();
        if (current == null || current.hasFailed()) {
            return 0;
        }
        return baseNCodec.available(current);
    }

    /**
     * Releases this stream's reference to the codec buffer and closes the underlying stream without reading or validating the remaining input.
     *
     * <p>
     * Closing does not clear a buffer in use by an active conversion. Subsequent nonempty reads and positive skips throw {@link IOException} and
     * {@link #available()} returns zero, even if closing the underlying stream fails. Valid zero-length reads and {@code skip(0)} still return zero.
     * Repeated calls to {@code close()} have no effect.
     * </p>
     *
     * @throws IOException Thrown if closing the underlying stream fails.
     * @since 1.23.1
     */
    @Override
    public void close() throws IOException {
        if (context.getAndSet(null) != null) {
            super.close();
        }
    }

    /**
     * Reads and processes the next chunk or signals EOF to the codec. Retries an isolated zero-byte source read once.
     *
     * @throws IOException Thrown if two consecutive source reads return zero bytes, this stream is closed, the codec rejects input, or an I/O error occurs.
     */
    private void fillBuffer() throws IOException {
        int count = in.read(buf);
        if (count == 0) {
            // The source may have closed this stream during the first read.
            getOpenContext();
            count = in.read(buf);
        }
        final StreamContext current = getOpenContext();
        if (count == 0) {
            throw new IOException("Underlying stream returned zero bytes on two consecutive reads");
        }
        try {
            BaseNCodec.code(doEncode, baseNCodec, buf, 0, count, current);
        } catch (final IOException e) {
            // The source has already advanced and the codec may have partially processed the rejected chunk.
            current.fail(e);
            throw e;
        }
    }

    /**
     * Gets the active codec state.
     *
     * @return The codec state for the current operation.
     * @throws IOException Thrown if the stream is closed.
     */
    private StreamContext getOpenContext() throws IOException {
        final StreamContext current = context.get();
        if (current == null) {
            throw new IOException("Stream closed");
        }
        return current;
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
     * @throws IOException Thrown if the stream is closed, the codec rejects input, two consecutive source reads return zero bytes, or an I/O error occurs.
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
     * A nonempty read returns buffered output without reading the underlying stream again. If no output is buffered, this method may block while
     * reading enough input to produce output or reach EOF. It can return fewer than {@code len} bytes even when more input follows.
     * Reading at least one byte from the source resets the retry limit, even when the codec needs more input before it can produce output.
     * </p>
     *
     * <p>
     * While this stream is open, buffered output remains readable after successful conversion at EOF. Once that output is drained, further nonempty reads
     * return {@code -1} without reading the underlying stream again. After {@link #close()}, only valid zero-length reads succeed.
     * </p>
     *
     * <p>
     * If the codec rejects the input, this and subsequent nonempty reads throw {@link IOException}. This includes decoding errors and input that exceeds
     * the byte or bit limits of {@link Base58InputStream}. Earlier reads may already have returned data. Valid zero-length reads still return zero.
     * </p>
     *
     * @param array  The destination byte array.
     * @param offset The starting offset in {@code array}.
     * @param len    The maximum number of bytes to read.
     * @return The number of bytes read, {@code 0} if {@code len} is zero, or {@code -1} if the end of the stream has been reached.
     * @throws IOException               Thrown for a nonempty read if the stream is closed, the codec has rejected input, two consecutive source reads
     *                                   return zero bytes, or an I/O error occurs.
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
        while (true) {
            final StreamContext current = getOpenContext();
            current.checkFailure();
            // A partial block or ignored input can produce no output (CODEC-101). Once output is ready, another source read could block.
            if (current.eof || baseNCodec.hasData(current)) {
                final int count = baseNCodec.readResults(array, offset, len, current);
                current.releaseBufferIfFinished();
                return count;
            }
            fillBuffer();
        }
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
     * <p>
     * This method follows the same retry policy as {@link #read(byte[], int, int)}. Bytes skipped before an I/O error remain consumed.
     * </p>
     *
     * @param n The number of bytes to skip.
     * @return The number of bytes skipped. Skipping zero bytes returns zero even after {@link #close()}.
     * @throws IllegalArgumentException Thrown if the provided skip length is negative.
     * @throws IOException              Thrown for a positive skip if the stream is closed, the codec has rejected input, two consecutive source reads
     *                                  return zero bytes, or an I/O error occurs.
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
