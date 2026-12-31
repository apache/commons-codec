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

import java.io.OutputStream;

/**
 * Encodes or decodes Base58 data written to an output stream.
 *
 * <p>
 * The stream encodes by default. Use {@link Builder#setEncode(boolean) setEncode(false)} to decode instead. Results are available only after EOF.
 * </p>
 *
 * <p>
 * By default, decoding accepts up to {@link Base58#DEFAULT_MAX_DECODE_LENGTH} encoded bytes and encoding accepts up to
 * {@link Base58#DEFAULT_MAX_ENCODE_LENGTH} binary bytes. To change these cumulative limits, pass a codec configured with
 * {@link Base58.Builder#setMaxDecodeLength(int)} or {@link Base58.Builder#setMaxEncodeLength(int)} to the stream builder's
 * {@link Builder#setBaseNCodec setBaseNCodec(Base58)} method.
 * </p>
 *
 * <p>
 * A write that would exceed the cumulative input byte limit throws {@link java.io.IOException} and rejects the entire write. Previously accepted input
 * remains buffered. The caller can write more data within the remaining limit or finish the conversion.
 * </p>
 *
 * <p>
 * When encoding, the unsigned input value must fit in {@link Integer#MAX_VALUE} bits. If it exceeds this limit, the call to {@link #eof()} or
 * {@link #close()} that finishes conversion throws {@link java.io.IOException} with an {@link ArithmeticException} as its cause.
 * </p>
 *
 * <p>
 * If conversion fails at EOF or writing the result to the underlying stream fails, this stream discards the buffered data. Further nonempty writes and
 * calls to {@link #flush()} throw {@link java.io.IOException}. If only the underlying stream's {@code flush()} fails, you can retry {@link #flush()}
 * while this stream is open.
 * </p>
 *
 * <p>
 * This stream accumulates the complete input until EOF and releases the codec buffer when the result is written or the stream is closed.
 * Memory usage is proportional to the accumulated input and conversion output. Configure both input limits appropriately for larger trusted values
 * because encoded output can exceed the decode limit.
 * </p>
 *
 * <p>
 * Close the output stream to complete the conversion, or call {@link #eof()} followed by {@link #flush()} to write the result without closing the stream.
 * After {@link #eof()} or {@link #close()}, nonempty writes throw {@link java.io.IOException}. After {@link #close()}, {@link #flush()} also throws
 * {@link java.io.IOException}.
 * </p>
 *
 * @since 1.22.0
 * @see Base58
 * @see Base58InputStream
 * @see <a href="https://datatracker.ietf.org/doc/html/draft-msporny-base58-03">The Base58 Encoding Scheme draft-msporny-base58-03</a>
 */
public class Base58OutputStream extends BaseNCodecOutputStream<Base58, Base58OutputStream, Base58OutputStream.Builder> {

    /**
     * Builds instances of Base58OutputStream.
     */
    public static class Builder extends BaseNCodecOutputStream.AbstractBuilder<Base58OutputStream, Base58, Builder> {

        /**
         * Constructs a new instance.
         */
        public Builder() {
            setEncode(true);
        }

        /**
         * Gets a new Base58OutputStream instance with the configured settings.
         *
         * @return A new Base58OutputStream.
         */
        @Override
        public Base58OutputStream get() {
            return new Base58OutputStream(this);
        }

        /**
         * Creates a new Base58 codec instance.
         *
         * @return A new Base58 codec.
         */
        @Override
        protected Base58 newBaseNCodec() {
            return new Base58();
        }
    }

    /**
     * Constructs a new Builder.
     *
     * @return A new Builder.
     */
    public static Builder builder() {
        return new Builder();
    }

    private Base58OutputStream(final Builder builder) {
        super(builder);
    }

    /**
     * Constructs a Base58OutputStream such that all data written is Base58-encoded to the original provided OutputStream.
     *
     * @param outputStream OutputStream to wrap.
     */
    public Base58OutputStream(final OutputStream outputStream) {
        this(builder().setOutputStream(outputStream));
    }

}
