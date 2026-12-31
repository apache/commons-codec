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
 * Decodes or encodes Base16 data while reading from an input stream.
 *
 * <p>
 * This stream decodes by default. Use {@link Builder#setEncode(boolean) setEncode(true)} to enable encoding.
 * When decoding, read to the end of the stream to complete validation of the final digit.
 * If decoding fails, subsequent nonempty reads and positive skips throw {@link java.io.IOException} and {@link #available()} returns zero.
 * </p>
 *
 * <p>
 * Calling {@link #close()} closes the underlying stream without reading or validating any remaining input. Subsequent nonempty reads and positive skips throw
 * {@link java.io.IOException}.
 * </p>
 *
 * @since 1.15
 * @see Base16
 * @see Base16OutputStream
 */
public class Base16InputStream extends BaseNCodecInputStream<Base16, Base16InputStream, Base16InputStream.Builder> {

    /**
     * Builds {@link Base16InputStream} instances.
     *
     * @since 1.20.0
     */
    public static class Builder extends AbstracBuilder<Base16InputStream, Base16, Builder> {

        /**
         * Constructs a new instance.
         */
        public Builder() {
            // empty
        }

        @Override
        public Base16InputStream get() {
            return new Base16InputStream(this);
        }

        @Override
        protected Base16 newBaseNCodec() {
            return new Base16();
        }
    }

    /**
     * Constructs a new builder.
     *
     * @return A new builder.
     * @since 1.20.0
     */
    public static Builder builder() {
        return new Builder();
    }

    private Base16InputStream(final Builder builder) {
        super(builder);
    }

    /**
     * Constructs a Base16InputStream such that all data read is Base16-decoded from the original provided InputStream.
     *
     * @param inputStream InputStream to wrap.
     */
    public Base16InputStream(final InputStream inputStream) {
        super(builder().setInputStream(inputStream));
    }

    /**
     * Constructs a Base16InputStream such that all data read is either Base16-encoded or Base16-decoded from the original provided InputStream.
     *
     * @param inputStream InputStream to wrap.
     * @param encode      {@code true} to encode, {@code false} to decode.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base16InputStream(final InputStream inputStream, final boolean encode) {
        super(builder().setInputStream(inputStream).setEncode(encode));
    }

    /**
     * Constructs a Base16InputStream such that all data read is either Base16-encoded or Base16-decoded from the original provided InputStream.
     *
     * @param inputStream InputStream to wrap.
     * @param encode      {@code true} to encode, {@code false} to decode.
     * @param lowerCase   {@code true} to use the lower-case Base16 alphabet.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base16InputStream(final InputStream inputStream, final boolean encode, final boolean lowerCase) {
        super(builder().setInputStream(inputStream).setEncode(encode).setBaseNCodec(new Base16(lowerCase)));
    }

    /**
     * Constructs a Base16InputStream such that all data read is either Base16-encoded or Base16-decoded from the original provided InputStream.
     *
     * @param inputStream    InputStream to wrap.
     * @param encode         {@code true} to encode, {@code false} to decode.
     * @param lowerCase      {@code true} to use the lower-case Base16 alphabet.
     * @param decodingPolicy Decoding policy.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base16InputStream(final InputStream inputStream, final boolean encode, final boolean lowerCase, final CodecPolicy decodingPolicy) {
        super(builder().setInputStream(inputStream).setEncode(encode).setBaseNCodec(new Base16(lowerCase, decodingPolicy)));
    }
}
