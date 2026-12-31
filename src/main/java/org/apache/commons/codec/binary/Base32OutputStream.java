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
 * closes the stream. Strict decoding requires the configured alphabet, padding, and line separators and rejects invalid trailing bits. Validation
 * can fail with {@link java.io.IOException} during a write or when {@link #eof()} or {@link #close()} finishes decoding.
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
     * @param encode      true if we should encode all data written to us, false if we should decode.
     * @param lineLength    If doEncode is true, each line of encoded data will contain lineLength characters (rounded down to the nearest multiple of 4). If
     *                      lineLength &lt;= 0, the encoded data is not divided into lines. If doEncode is false, lineLength is ignored.
     * @param lineSeparator If doEncode is true, each line of encoded data will be terminated with this byte sequence (for example \r\n). If lineLength &lt;= 0,
     *                      the lineSeparator is not used. If doEncode is false lineSeparator is ignored.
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
     * @param encode       true if we should encode all data written to us, false if we should decode.
     * @param lineLength     If doEncode is true, each line of encoded data will contain lineLength characters (rounded down to the nearest multiple of 4). If
     *                       lineLength &lt;= 0, the encoded data is not divided into lines. If doEncode is false, lineLength is ignored.
     * @param lineSeparator  If doEncode is true, each line of encoded data will be terminated with this byte sequence (for example \r\n). If lineLength &lt;=
     *                       0, the lineSeparator is not used. If doEncode is false lineSeparator is ignored.
     * @param decodingPolicy The decoding policy.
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
