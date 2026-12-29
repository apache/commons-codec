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

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.commons.codec.binary.BaseNCodec.Context;
import org.apache.commons.codec.binary.BaseNCodecOutputStream.AbstractBuilder;

/**
 * Encodes or decodes Base-N data written to an output stream.
 *
 * <p>
 * Call {@link #close()} after the last write to finish conversion, flush the result, and close the underlying stream. To write the result without
 * closing the underlying stream, call {@link #eof()} followed by {@link #flush()}. Nonempty writes throw {@link IOException} after {@link #eof()}
 * or {@link #close()}. Once the stream is closed, {@link #flush()} also throws {@link IOException}.
 * </p>
 *
 * <p>
 * Multiple threads may call {@link #close()} concurrently. Serialize writes and explicit calls to {@link #eof()} and {@link #flush()}, and complete
 * them before closing the stream.
 * </p>
 *
 * <p>
 * To keep the underlying stream open when closing this stream, wrap the underlying stream in an Apache Commons IO
 * <a href="https://commons.apache.org/proper/commons-io/apidocs/org/apache/commons/io/output/CloseShieldOutputStream.html">CloseShieldOutputStream</a>.
 * </p>
 *
 * @param <C> A BaseNCodec subclass.
 * @param <T> A BaseNCodecOutputStream subclass.
 * @param <B> The builder subclass.
 * @since 1.5
 * @see Base16OutputStream
 * @see Base32OutputStream
 * @see Base45OutputStream
 * @see Base58OutputStream
 * @see Base64OutputStream
 */
public class BaseNCodecOutputStream<C extends BaseNCodec, T extends BaseNCodecOutputStream<C, T, B>, B extends AbstractBuilder<T, C, B>>
        extends FilterOutputStream {

    /**
     * Builds output stream instances in {@link BaseNCodec} format.
     *
     * @param <T> The output stream type to build.
     * @param <C> A {@link BaseNCodec} subclass.
     * @param <B> The builder subclass.
     * @since 1.20.0
     */
    public abstract static class AbstractBuilder<T, C extends BaseNCodec, B extends AbstractBuilder<T, C, B>>
        extends AbstractBaseNCodecStreamBuilder<T, C, B> {

        private OutputStream outputStream;

        /**
         * Constructs a new instance.
         */
        public AbstractBuilder() {
            // super
        }

        /**
         * Gets the output stream.
         *
         * @return The output stream.
         */
        protected OutputStream getOutputStream() {
            return outputStream;
        }

        /**
         * Sets the output stream.
         *
         * @param outputStream The output stream.
         * @return {@code this} instance.
         */
        public B setOutputStream(final OutputStream outputStream) {
            this.outputStream = outputStream;
            return asThis();
        }
    }

    private final boolean doEncode;
    private final C baseNCodec;
    private final byte[] singleByte = new byte[1];
    private final Context context = new Context();

    /** Ensures only one caller starts closing the stream, even if final conversion, flushing, or closing the underlying stream fails. */
    private final AtomicBoolean closed = new AtomicBoolean();

    /** Tracks explicit EOF separately from codec EOF, which lenient decoding can reach at padding. */
    private volatile boolean eofSignaled;

    /** Set just before closing the underlying stream so {@link #close()} can call an overridden {@link #flush()} after it starts rejecting writes. */
    private volatile boolean flushDisabled;

    /**
     * Constructs a new instance.
     *
     * @param builder A builder.
     * @since 1.20.0
     */
    @SuppressWarnings("resource") // Caller closes.
    protected BaseNCodecOutputStream(final AbstractBuilder<T, C, B> builder) {
        super(builder.getOutputStream());
        this.baseNCodec = builder.getBaseNCodec();
        this.doEncode = builder.getEncode();
    }

    /**
     * Constructs a new instance.
     *
     * TODO should this be protected?
     *
     * @param outputStream The underlying output or null.
     * @param basedCodec   A BaseNCodec.
     * @param doEncode     true to encode, false to decode, TODO should be an enum?.
     */
    public BaseNCodecOutputStream(final OutputStream outputStream, final C basedCodec, final boolean doEncode) {
        super(outputStream);
        this.baseNCodec = basedCodec;
        this.doEncode = doEncode;
    }

    /**
     * Finishes conversion, flushes the result, and closes the underlying stream.
     *
     * <p>
     * Only the first call performs these operations. Concurrent and reentrant calls return without waiting for the first call to finish.
     * Subsequent calls have no effect. After the first call completes, {@link #flush()} and nonempty writes throw {@link IOException}, even if closing failed.
     * </p>
     *
     * <p>
     * This method attempts to close the underlying stream even if final conversion or flushing fails. If closing also fails, the original exception is
     * rethrown with the close failure {@link Throwable#addSuppressed(Throwable) suppressed}. If both operations throw the same exception instance,
     * this method rethrows it unchanged.
     * </p>
     *
     * @throws IOException Thrown if final conversion, flushing, or closing the underlying stream fails.
     * @see #eof()
     */
    @Override
    public void close() throws IOException {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        final OutputStream outputStream = out;
        try {
            eof();
            flush();
        } catch (final Throwable failure) {
            try {
                closeUnderlyingStream(outputStream);
            } catch (final Throwable closeFailure) {
                if (closeFailure != failure) {
                    failure.addSuppressed(closeFailure);
                }
            }
            throw failure;
        }
        closeUnderlyingStream(outputStream);
    }

    /**
     * Prevents further flushes and closes the underlying stream if present.
     *
     * @param stream The underlying stream, which may be null.
     * @throws IOException Thrown if closing the stream fails.
     */
    private void closeUnderlyingStream(final OutputStream stream) throws IOException {
        flushDisabled = true;
        if (stream != null) {
            stream.close();
        }
    }

    /**
     * Signals end of input to the codec without flushing or closing the underlying stream.
     *
     * <p>
     * Call {@link #flush()} to write any final output without closing the stream. Repeated calls to this method have no effect. Once EOF is signaled,
     * nonempty writes throw {@link IOException}, even if final conversion failed.
     * </p>
     *
     * @throws IOException Thrown when a problem is detected processing data.
     * @since 1.11
     */
    public void eof() throws IOException {
        if (!eofSignaled) {
            eofSignaled = true;
            BaseNCodec.code(doEncode, baseNCodec, singleByte, 0, EOF, context);
        }
    }

    /**
     * Writes available output and flushes the underlying stream.
     *
     * <p>
     * This method does not signal end of input. It can be called repeatedly after {@link #eof()} until the stream is closed.
     * </p>
     *
     * @throws IOException Thrown if this stream is closed or an I/O error occurs.
     */
    @Override
    public void flush() throws IOException {
        if (flushDisabled) {
            throw new IOException("Stream closed");
        }
        flush(true);
    }

    /**
     * Flushes this output stream and forces any buffered output bytes to be written out to the stream. If propagate is true, the wrapped stream will also be
     * flushed.
     *
     * @param propagate boolean flag to indicate whether the wrapped OutputStream should also be flushed.
     * @throws IOException Thrown if an I/O error occurs.
     */
    private void flush(final boolean propagate) throws IOException {
        final int avail = baseNCodec.available(context);
        if (avail > 0) {
            final byte[] buf = new byte[avail];
            final int c = baseNCodec.readResults(buf, 0, avail, context);
            if (c > 0) {
                out.write(buf, 0, c);
            }
        }
        if (propagate) {
            out.flush();
        }
    }

    /**
     * Tests whether decoding behavior is strict.
     *
     * <p>
     * Strict decoding rejects invalid trailing bits and, for Base32 and Base64, noncanonical input. Decoding errors are reported as {@link IOException}.
     * To complete validation, call {@link #eof()} or {@link #close()}. Decoded bytes can be emitted before a later validation error.
     * </p>
     *
     * @return true if using strict decoding.
     * @since 1.15
     */
    public boolean isStrictDecoding() {
        return baseNCodec.isStrictDecoding();
    }

    /**
     * Writes {@code len} bytes from {@code array} starting at {@code offset} to this output stream.
     *
     * <p>
     * After {@link #eof()} or {@link #close()}, nonempty writes fail. A valid zero-length write has no effect.
     * </p>
     *
     * @param array  The source byte array.
     * @param offset The starting offset in {@code array}.
     * @param len    The number of bytes to write.
     * @throws IOException               Thrown for a nonempty write after {@link #eof()} or {@link #close()}, or if an I/O error occurs.
     * @throws NullPointerException      Thrown if {@code array} is {@code null}.
     * @throws IndexOutOfBoundsException Thrown if {@code offset} or {@code len} is negative, or if {@code len} exceeds {@code array.length - offset}.
     */
    @Override
    public void write(final byte[] array, final int offset, final int len) throws IOException {
        Objects.requireNonNull(array, "array");
        if (offset < 0 || len < 0 || offset > array.length - len) {
            throw new IndexOutOfBoundsException();
        }
        if (len > 0) {
            if (closed.get() || eofSignaled) {
                throw new IOException("Cannot write after EOF or close");
            }
            BaseNCodec.code(doEncode, baseNCodec, array, offset, len, context);
            flush(false);
        }
    }

    /**
     * Writes the specified {@code byte} to this output stream.
     *
     * @param i source byte.
     * @throws IOException Thrown after {@link #eof()} or {@link #close()}, or if an I/O error occurs.
     */
    @Override
    public void write(final int i) throws IOException {
        singleByte[0] = (byte) i;
        write(singleByte, 0, 1);
    }
}
