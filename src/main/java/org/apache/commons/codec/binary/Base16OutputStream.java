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
 * Encodes or decodes Base16 data while writing to an output stream.
 *
 * <p>
 * This stream encodes by default. Use {@link Builder#setEncode(boolean) setEncode(false)} to enable decoding.
 * </p>
 *
 * <p>
 * After the last write, call {@link #eof()} or {@link #close()}. This completes validation of the final digit when decoding.
 * Further nonempty writes throw {@link java.io.IOException}. You can call {@link #flush()} after a successful {@link #eof()}.
 * </p>
 *
 * <p>
 * After a decoding failure, a failed write to the underlying stream, or {@link #close()}, nonempty writes and calls to {@link #flush()} throw
 * {@link java.io.IOException}. If only the underlying stream's {@code flush()} fails, you can retry {@link #flush()} while this stream is open.
 * </p>
 *
 * @since 1.15
 * @see Base16
 * @see Base16InputStream
 */
public class Base16OutputStream extends BaseNCodecOutputStream<Base16, Base16OutputStream, Base16OutputStream.Builder> {

    /**
     * Builds {@link Base16OutputStream} instances.
     *
     * @since 1.20.0
     */
    public static class Builder extends AbstractBuilder<Base16OutputStream, Base16, Builder> {

        /**
         * Constructs a new instance.
         */
        public Builder() {
            setEncode(true);
        }

        @Override
        public Base16OutputStream get() {
            return new Base16OutputStream(this);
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

    private Base16OutputStream(final Builder builder) {
        super(builder);
    }

    /**
     * Constructs a Base16OutputStream such that all data written is Base16-encoded to the original provided OutputStream.
     *
     * @param outputStream OutputStream to wrap.
     */
    public Base16OutputStream(final OutputStream outputStream) {
        super(builder().setOutputStream(outputStream));
    }

    /**
     * Constructs a Base16OutputStream such that all data written is either Base16-encoded or Base16-decoded to the original provided OutputStream.
     *
     * @param outputStream OutputStream to wrap.
     * @param encode       {@code true} to encode, {@code false} to decode.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base16OutputStream(final OutputStream outputStream, final boolean encode) {
        super(builder().setOutputStream(outputStream).setEncode(encode));
    }

    /**
     * Constructs a Base16OutputStream such that all data written is either Base16-encoded or Base16-decoded to the original provided OutputStream.
     *
     * @param outputStream OutputStream to wrap.
     * @param encode       {@code true} to encode, {@code false} to decode.
     * @param lowerCase    {@code true} to use the lower-case Base16 alphabet.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base16OutputStream(final OutputStream outputStream, final boolean encode, final boolean lowerCase) {
        super(builder().setOutputStream(outputStream).setEncode(encode).setBaseNCodec(new Base16(lowerCase)));
    }

    /**
     * Constructs a Base16OutputStream such that all data written is either Base16-encoded or Base16-decoded to the original provided OutputStream.
     *
     * @param outputStream   OutputStream to wrap.
     * @param encode         {@code true} to encode, {@code false} to decode.
     * @param lowerCase      {@code true} to use the lower-case Base16 alphabet.
     * @param decodingPolicy Decoding policy.
     * @deprecated Use {@link #builder()} and {@link Builder}.
     */
    @Deprecated
    public Base16OutputStream(final OutputStream outputStream, final boolean encode, final boolean lowerCase, final CodecPolicy decodingPolicy) {
        super(builder().setOutputStream(outputStream).setEncode(encode).setBaseNCodec(new Base16(lowerCase, decodingPolicy)));
    }
}
