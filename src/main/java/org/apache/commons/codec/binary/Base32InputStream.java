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

import java.io.InputStream;

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.codec.binary.BaseNCodecInputStream.AbstracBuilder; // NOPMD: Required by ECJ (Eclipse)

/**
 * Decodes or encodes Base32 data read from an input stream.
 *
 * <p>
 * This stream decodes by default. Use {@link Builder#setEncode(boolean) setEncode(true)} to enable encoding. The default encoder uses no line breaks.
 * </p>
 *
 * <p>
 * Lenient decoding (the default) stops at the first padding byte. This stream discards any bytes that follow it in the same read from the underlying
 * stream. Depending on how the input is split across reads, the underlying stream may still contain unread padding or may have advanced past the
 * encoded value.
 * </p>
 *
 * <p>
 * If other data follows the encoded value, wrap the source in a bounded input stream that covers only the encoded value and its padding. Configure
 * the bounded stream to leave the source open when closed. After the decoder reaches EOF, drain any remaining bytes from the bounded stream before
 * reading the next field.
 * </p>
 *
 * <p>
 * Strict decoding checks the configured alphabet, padding, line separators, and trailing bits. Read to EOF to complete validation. If decoding fails,
 * the current and subsequent nonempty reads and positive skips throw {@link java.io.IOException} and {@link #available()} returns zero.
 * </p>
 *
 * <p>
 * Calling {@link #close()} closes the underlying stream without reading or validating any remaining input. Subsequent nonempty reads and positive skips
 * throw {@link java.io.IOException}.
 * </p>
 *
 * @since 1.5
 * @see Base32
 * @see Base32OutputStream
 * @see <a href="https://www.ietf.org/rfc/rfc4648.txt">RFC 4648</a>
 */
public class Base32InputStream extends BaseNCodecInputStream<Base32, Base32InputStream, Base32InputStream.Builder> {

    /**
     * Builds instances of Base32InputStream.
     *
     * @since 1.20.0
     */
    public static class Builder extends AbstracBuilder<Base32InputStream, Base32, Builder> {

        /**
         * Constructs a new instance.
         */
        public Builder() {
            // empty
        }

        @Override
        public Base32InputStream get() {
            return new Base32InputStream(this);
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

    private Base32InputStream(final Builder builder) {
        super(builder);
    }

    /**
     * Constructs a Base32InputStream such that all data read is Base32-decoded from the original provided InputStream.
     *
     * @param inputStream InputStream to wrap.
     */
    public Base32InputStream(final InputStream inputStream) {
        super(builder().setInputStream(inputStream));
    }

    /**
     * Constructs a Base32InputStream such that all data read is either Base32-encoded or Base32-decoded from the original provided InputStream.
     *
     * @param inputStream InputStream to wrap.
     * @param encode    true if we should encode all data read from us, false if we should decode.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32InputStream(final InputStream inputStream, final boolean encode) {
        super(builder().setInputStream(inputStream).setEncode(encode));
    }

    /**
     * Constructs a Base32InputStream such that all data read is either Base32-encoded or Base32-decoded from the original provided InputStream.
     *
     * @param inputStream   InputStream to wrap.
     * @param encode      true if we should encode all data read from us, false if we should decode.
     * @param lineLength    If doEncode is true, each line of encoded data will contain lineLength characters (rounded down to the nearest multiple of 4). If
     *                      lineLength &lt;= 0, the encoded data is not divided into lines. If doEncode is false, lineLength is ignored.
     * @param lineSeparator If doEncode is true, each line of encoded data will be terminated with this byte sequence (for example \r\n). If lineLength &lt;= 0,
     *                      the lineSeparator is not used. If doEncode is false lineSeparator is ignored.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32InputStream(final InputStream inputStream, final boolean encode, final int lineLength, final byte[] lineSeparator) {
        super(builder().setInputStream(inputStream).setEncode(encode)
                .setBaseNCodec(Base32.builder().setLineLength(lineLength).setLineSeparator(lineSeparator).get()));
    }

    /**
     * Constructs a Base32InputStream such that all data read is either Base32-encoded or Base32-decoded from the original provided InputStream.
     *
     * @param inputStream    InputStream to wrap.
     * @param encode       true if we should encode all data read from us, false if we should decode.
     * @param lineLength     If doEncode is true, each line of encoded data will contain lineLength characters (rounded down to the nearest multiple of 4). If
     *                       lineLength &lt;= 0, the encoded data is not divided into lines. If doEncode is false, lineLength is ignored.
     * @param lineSeparator  If doEncode is true, each line of encoded data will be terminated with this byte sequence (for example \r\n). If lineLength &lt;=
     *                       0, the lineSeparator is not used. If doEncode is false lineSeparator is ignored.
     * @param decodingPolicy The decoding policy.
     * @since 1.15
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base32InputStream(final InputStream inputStream, final boolean encode, final int lineLength, final byte[] lineSeparator,
            final CodecPolicy decodingPolicy) {
        super(builder().setInputStream(inputStream).setEncode(encode)
                .setBaseNCodec(Base32.builder().setLineLength(lineLength).setLineSeparator(lineSeparator).setDecodingPolicy(decodingPolicy).get()));
    }
}
