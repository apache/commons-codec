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

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.codec.binary.BaseNCodecOutputStream.AbstractBuilder; // NOPMD: Required by ECJ (Eclipse)

/**
 * Encodes or decodes Base32 data written to an output stream.
 *
 * <p>
 * This stream encodes without line breaks by default. Use {@link Builder#setEncode(boolean) setEncode(false)} to enable decoding.
 * </p>
 *
 * <p>
 * After the last write, call {@link #close()} to finish the final block and close the underlying stream. To keep the underlying stream open, call
 * {@link #eof()} followed by {@link #flush()}. Further nonempty writes throw {@link java.io.IOException}. After {@link #close()}, {@link #flush()}
 * also throws {@link java.io.IOException}.
 * </p>
 *
 * <p>
 * Decoding is lenient by default. The first padding byte ends lenient decoding, and subsequent input is ignored until the caller signals EOF or
 * closes the stream. At padding or EOF, lenient decoding discards a single digit in the final block because five bits cannot form a byte.
 * </p>
 *
 * <p>
 * Strict decoding requires the configured alphabet, padding, and line separators. It rejects invalid trailing bits and a final block with a single digit.
 * Validation can fail with {@link java.io.IOException} during a write or when {@link #eof()} or {@link #close()} finishes decoding.
 * </p>
 *
 * <p>
 * If decoding or a write to the underlying stream fails, this stream discards pending output. Further nonempty writes and calls to {@link #flush()}
 * throw {@link java.io.IOException}. If only the underlying stream's {@code flush()} fails, you can retry {@link #flush()} while this stream is open.
 * </p>
 *
 * @since 1.5
 * @see Base32
 * @see Base32InputStream
 * @see <a href="https://www.ietf.org/rfc/rfc4648.txt">RFC 4648</a>
 */
public class Base32OutputStream extends BaseNCodecOutputStream<Base32, Base32OutputStream, Base32OutputStream.Builder> {

    /**
     * Builds instances of Base32OutputStream.
     *
     * @since 1.20.0
     */
    public static class Builder extends AbstractBuilder<Base32OutputStream, Base32, Builder> {

        /**
         * Constructs a new instance.
         */
        public Builder() {
            setEncode(true);
        }

        @Override
        public Base32OutputStream get() {
            return new Base32OutputStream(this);
        }

        @Override
        protected Base32 newBaseNCodec() {
            return new Base32();
        }
    }

    /**
     * Constructs a new Builder.
     *
     * @return A new Builder.
     * @since 1.20.0
     */
    public static Builder builder() {
        return new Builder();
    }

    private Base32OutputStream(final Builder builder) {
        super(builder);
    }

    /**
     * Constructs a Base32OutputStream such that all data written is Base32-encoded to the original provided OutputStream.
     *
     * @param outputStream OutputStream to wrap.
     */
    public Base32OutputStream(final OutputStream outputStream) {
        this(builder().setOutputStream(outputStream));
    }

    /**
     * Constructs a Base32OutputStream such that all data written is either Base32-encoded or Base32-decoded to the original provided OutputStream.
     *
     * @param outputStream OutputStream to wrap.
     * @param encode     true if we should encode all data written to us, false if we should decode.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32OutputStream(final OutputStream outputStream, final boolean encode) {
        super(builder().setOutputStream(outputStream).setEncode(encode));
    }

    /**
     * Constructs a Base32OutputStream such that all data written is either Base32-encoded or Base32-decoded to the original provided OutputStream.
     *
     * @param outputStream  OutputStream to wrap.
     * @param encode        {@code true} to encode, {@code false} to decode leniently.
     * @param lineLength    Maximum encoded line length, rounded down to a multiple of eight. Values below eight disable chunking.
     * @param lineSeparator The bytes ending each encoded line. A null array selects CRLF and an empty array disables chunking.
     * @throws IllegalArgumentException Thrown if the line length is positive and the separator contains a Base32 digit, a decoding alias, or padding.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32OutputStream(final OutputStream outputStream, final boolean encode, final int lineLength, final byte[] lineSeparator) {
        super(builder().setOutputStream(outputStream).setEncode(encode)
                .setBaseNCodec(Base32.builder().setLineLength(lineLength).setLineSeparator(lineSeparator).get()));
    }

    /**
     * Constructs a Base32OutputStream such that all data written is either Base32-encoded or Base32-decoded to the original provided OutputStream.
     *
     * @param outputStream   OutputStream to wrap.
     * @param encode         {@code true} to encode, {@code false} to decode.
     * @param lineLength     Maximum encoded line length, rounded down to a multiple of eight. Values below eight disable chunking.
     * @param lineSeparator  The bytes ending each encoded line. A null array selects CRLF and an empty array disables chunking.
     * @param decodingPolicy The decoding policy. Strict decoding enforces the configured line length and separators. Lenient decoding ignores them.
     * @throws IllegalArgumentException Thrown if the line length is positive and the separator contains a Base32 digit, a decoding alias, or padding.
     * @since 1.15
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32OutputStream(final OutputStream outputStream, final boolean encode, final int lineLength, final byte[] lineSeparator,
            final CodecPolicy decodingPolicy) {
        super(builder().setOutputStream(outputStream).setEncode(encode)
                .setBaseNCodec(Base32.builder().setLineLength(lineLength).setLineSeparator(lineSeparator).setDecodingPolicy(decodingPolicy).get()));
    }
}
