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

import org.apache.commons.codec.binary.BaseNCodec.StreamContext;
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
 * This stream writes converted bytes directly from a reusable buffer. It releases the buffer when conversion has finished and no output remains,
 * or when the stream closes. An underlying stream that needs to retain the data must copy the specified range before its
 * {@link OutputStream#write(byte[], int, int)} method returns.
 * </p>
 *
 * <p>
 * This stream discards pending output after a decoding error, a conversion error at EOF, or a failed write to the underlying stream.
 * Further nonempty writes and calls to {@link #flush()} throw {@link IOException}. Closing this stream still closes the underlying stream.
 * Bytes already written to it cannot be withdrawn.
 * If a {@link Base58OutputStream} rejects a write that exceeds its input byte limit, the caller can still write data within the remaining limit.
 * </p>
 *
 * <p>
 * A write to the underlying stream can fail during a write, {@link #flush()}, or {@link #close()}. The underlying stream may have accepted
 * some of the bytes, so this stream never retries the write. If only the underlying stream's {@code flush()} fails, the caller can retry
 * {@link #flush()} while this stream remains open.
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
    private final StreamContext context = new StreamContext();

    /** Ensures only one caller starts closing the stream, even if final conversion, flushing, or closing the underlying stream fails. */
    private final AtomicBoolean closed = new AtomicBoolean();

    /** Tracks EOF requested by the caller or by close(), separately from codec EOF, which lenient decoding can reach at padding. */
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
     * After a terminal conversion or destination write failure, this method closes the underlying stream without retrying conversion, flushing pending
     * output, or reporting the same failure again. A distinct close failure is still reported.
     * </p>
     *
     * <p>
     * This method releases the codec buffer and attempts to close the underlying stream even if final conversion or flushing fails.
     * If closing also fails, the original exception is rethrown with the close failure {@link Throwable#addSuppressed(Throwable) suppressed}.
     * If both operations throw the same exception instance, this method rethrows it unchanged.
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
            if (context.hasFailed()) {
                // Leave eof() idempotent without attempting any further conversion or output.
                eofSignaled = true;
            } else {
                eof();
                flush();
            }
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
     * Prevents further flushes, releases the codec buffer, and closes the underlying stream if present.
     *
     * @param stream The underlying stream, which may be null.
     * @throws IOException Thrown if closing the stream fails.
     */
    private void closeUnderlyingStream(final OutputStream stream) throws IOException {
        flushDisabled = true;
        context.releaseBuffer();
        if (stream != null) {
            try {
                stream.close();
            } catch (final Throwable closeFailure) {
                // Rethrowing an already reported failure during try-with-resources would cause self-suppression.
                if (!context.isFailure(closeFailure)) {
                    throw closeFailure;
                }
            }
        }
    }

    /**
     * Processes a chunk or finishes conversion, recording any terminal conversion failure.
     *
     * @param array  The input array.
     * @param offset The input offset.
     * @param len    The number of bytes to process or {@link BaseNCodec#EOF}.
     * @throws IOException Thrown if the codec rejects the input or a previous failure prevents conversion.
     */
    private void code(final byte[] array, final int offset, final int len) throws IOException {
        context.checkFailure();
        try {
            BaseNCodec.code(doEncode, baseNCodec, array, offset, len, context);
            context.releaseBufferIfFinished();
        } catch (final IOException e) {
            // Final conversion failures are terminal. Before EOF, Base58 rejects oversized writes without changing the accumulated input.
            if (len == EOF || !doEncode && !(baseNCodec instanceof Base58)) {
                context.fail(e);
            }
            throw e;
        }
    }

    /**
     * Signals end of input to the codec without flushing or closing the underlying stream.
     *
     * <p>
     * If no output remains, this method releases the codec buffer immediately. Otherwise, call {@link #flush()} to write the final output and release
     * the buffer without closing the stream. Repeated calls and calls after {@link #close()} have no effect, even if the first call failed.
     * Once EOF is signaled, nonempty writes throw {@link IOException}.
     * If final conversion fails, this stream discards buffered data and subsequent calls to {@link #flush()} throw {@link IOException}.
     * </p>
     *
     * @throws IOException Thrown if final conversion fails or a previous decoding or destination write failure prevents conversion.
     * @since 1.11
     */
    public void eof() throws IOException {
        if (!eofSignaled) {
            eofSignaled = true;
            code(singleByte, 0, EOF);
        }
    }

    /**
     * Writes available output directly from the codec buffer and flushes the underlying stream.
     *
     * <p>
     * This method does not signal end of input. It can be called after a successful {@link #eof()}. If writing the available output fails,
     * further flushes and nonempty writes fail. If only the underlying stream's {@code flush()} fails, this method can be retried while the stream is open
     * without writing the same output again.
     * </p>
     *
     * @throws IOException Thrown if this stream is closed, a previous failure prevents flushing, or an I/O error occurs.
     */
    @Override
    public void flush() throws IOException {
        if (flushDisabled) {
            throw new IOException("Stream closed");
        }
        context.checkFailure();
        flush(true);
    }

    /**
     * Writes the unread portion of the codec buffer to the underlying stream. The buffer can be reused if conversion can continue after the write.
     *
     * @param propagate Whether to flush the underlying stream after writing.
     * @throws IOException Thrown if an I/O error occurs.
     */
    private void flush(final boolean propagate) throws IOException {
        final int length = baseNCodec.available(context);
        if (length > 0) {
            final byte[] buffer = context.buffer;
            final int offset = context.readPos;
            // A reentrant flush must not repeat this batch, and a reentrant eof() must not overwrite it during the write.
            context.releaseBuffer();
            try {
                out.write(buffer, offset, length);
            } catch (final Throwable failure) {
                // The destination may have accepted a prefix. Retrying or finishing the conversion could corrupt its output.
                context.failWrite(failure);
                throw failure;
            }
            if (context.buffer == null && !context.eof && !context.hasFailed()) {
                context.buffer = buffer;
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
     * After a decoding failure, a failed write to the underlying stream, {@link #eof()}, or {@link #close()}, nonempty writes fail.
     * A valid zero-length write has no effect.
     * </p>
     *
     * @param array  The source byte array.
     * @param offset The starting offset in {@code array}.
     * @param len    The number of bytes to write.
     * @throws IOException               Thrown if a nonempty write is rejected, conversion fails, or an I/O error occurs.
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
            code(array, offset, len);
            flush(false);
        }
    }

    /**
     * Writes the specified {@code byte} to this output stream.
     *
     * @param i source byte.
     * @throws IOException Thrown after a decoding or destination write failure, {@link #eof()}, or {@link #close()}, or if conversion or I/O fails.
     */
    @Override
    public void write(final int i) throws IOException {
        singleByte[0] = (byte) i;
        write(singleByte, 0, 1);
    }
}
