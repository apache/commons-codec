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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests {@link AbstractBaseNCodecStreamBuilder} across all Base-N stream builders.
 */
class AbstractBaseNCodecStreamBuilderTest {

    /**
     * Supplies both directions and the encodings of one zero byte before and after resetting the codec.
     *
     * @return The radix, direction, codec and stream builders, and custom and default encodings.
     */
    static Stream<Arguments> builders() {
        return Stream.of(false, true).flatMap(encode -> Stream.of(
                Arguments.of(16, encode, Base16.builder(), Base16InputStream.builder(), Base16OutputStream.builder(), "!!", "00"),
                Arguments.of(32, encode, Base32.builder(), Base32InputStream.builder(), Base32OutputStream.builder(), "!!======", "AA======"),
                Arguments.of(45, encode, Base45.builder(), Base45InputStream.builder(), Base45OutputStream.builder(), "!!", "00"),
                Arguments.of(58, encode, Base58.builder(), Base58InputStream.builder(), Base58OutputStream.builder(), "!", "1"),
                Arguments.of(64, encode, Base64.builder(), Base64InputStream.builder(), Base64OutputStream.builder(), "!!", "AA==")));
    }

    @ParameterizedTest(name = "Base{0}, encode={1}")
    @MethodSource("builders")
    <C extends BaseNCodec> void testSetBaseNCodecNullRestoresDefault(final int radix, final boolean encode, final BaseNCodec.AbstractBuilder<C, ?> codecBuilder,
            final BaseNCodecInputStream.AbstracBuilder<? extends InputStream, C, ?> inputBuilder,
            final BaseNCodecOutputStream.AbstractBuilder<? extends OutputStream, C, ?> outputBuilder, final String customEncoding, final String defaultEncoding)
            throws IOException {
        final byte[] alphabet = codecBuilder.getEncodeTable().clone();
        alphabet[0] = '!';
        final C custom = codecBuilder.setEncodeTable(alphabet).get();
        final byte[] plain = { 0 };
        final byte[] customBytes = StringUtils.getBytesUsAscii(customEncoding);
        final byte[] defaultBytes = StringUtils.getBytesUsAscii(defaultEncoding);
        final byte[] originalInput = encode ? plain : customBytes;
        final byte[] resetInput = encode ? plain : defaultBytes;
        final byte[] originalExpected = encode ? customBytes : plain;
        final byte[] resetExpected = encode ? defaultBytes : plain;

        inputBuilder.setEncode(encode).setBaseNCodec(custom);
        try (InputStream original = inputBuilder.setByteArray(originalInput).get()) {
            assertSame(inputBuilder, inputBuilder.setBaseNCodec(null));
            try (InputStream reset = inputBuilder.setByteArray(resetInput).get()) {
                assertArrayEquals(originalExpected, IOUtils.toByteArray(original));
                assertArrayEquals(resetExpected, IOUtils.toByteArray(reset));
            }
        }

        final ByteArrayOutputStream originalSink = new ByteArrayOutputStream();
        final ByteArrayOutputStream resetSink = new ByteArrayOutputStream();
        outputBuilder.setEncode(encode).setBaseNCodec(custom);
        try (OutputStream original = outputBuilder.setOutputStream(originalSink).get()) {
            assertSame(outputBuilder, outputBuilder.setBaseNCodec(null));
            try (OutputStream reset = outputBuilder.setOutputStream(resetSink).get()) {
                original.write(originalInput);
                reset.write(resetInput);
            }
        }
        assertArrayEquals(originalExpected, originalSink.toByteArray());
        assertArrayEquals(resetExpected, resetSink.toByteArray());
    }
}
