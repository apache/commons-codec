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
import java.io.InputStream;

/**
 * Decodes or encodes Base58 data read from an input stream.
 *
 * <p>
 * The stream decodes by default. Use {@link Builder#setEncode(boolean) setEncode(true)} to encode instead. Results are available only after the
 * underlying stream reaches EOF.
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
 * When encoding, the unsigned input value must fit in {@link Integer#MAX_VALUE} bits. If it exceeds this limit, the read or skip that reaches EOF throws
 * {@link IOException} with an {@link ArithmeticException} as its cause.
 * </p>
 *
 * <p>
 * If a chunk would exceed the cumulative byte limit or conversion fails at EOF, the stream throws {@link IOException} and discards the accumulated
 * input. Subsequent nonempty reads and positive skips throw {@link IOException} without reading the underlying stream again. {@link #available()}
 * returns zero. Zero-length reads and {@code skip(0)} still return zero.
 * </p>
 *
 * <p>
 * This stream accumulates the complete input until EOF and releases the codec buffer when all output has been read or skipped, or the stream is closed.
 * Memory usage is proportional to the accumulated input and conversion output. Configure both input limits appropriately for larger trusted values
 * because encoded output can exceed the decode limit.
 * </p>
 *
 * <p>
 * Calling {@link #close()} discards unread output and closes the underlying stream without reading any remaining input. Subsequent nonempty reads
 * and positive skips throw {@link IOException}.
 * </p>
 *
 * @since 1.22.0
 * @see Base58
 * @see Base58OutputStream
 * @see <a href="https://datatracker.ietf.org/doc/html/draft-msporny-base58-03">The Base58 Encoding Scheme draft-msporny-base58-03</a>
 */
public class Base58InputStream extends BaseNCodecInputStream<Base58, Base58InputStream, Base58InputStream.Builder> {

    /**
     * Builds instances of Base58InputStream.
     */
    public static class Builder extends BaseNCodecInputStream.AbstracBuilder<Base58InputStream, Base58, Builder> {

        /**
         * Constructs a new instance.
         */
        public Builder() {
            // empty
        }

        @Override
        public Base58InputStream get() {
            return new Base58InputStream(this);
        }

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

    private Base58InputStream(final Builder builder) {
        super(builder);
    }

    /**
     * Constructs a Base58InputStream such that all data read is Base58-decoded from the original provided InputStream.
     *
     * @param inputStream InputStream to wrap.
     */
    public Base58InputStream(final InputStream inputStream) {
        super(builder().setInputStream(inputStream));
    }
}
