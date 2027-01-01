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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;

import org.apache.commons.codec.CodecPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link Base32OutputStream}.
 */
class Base32OutputStreamTest extends AbstractBaseNOutputStreamTest {

    private static final byte[] CR_LF = {(byte) '\r', (byte) '\n'};

    private static final byte[] LF = {(byte) '\n'};

    /**
     * Creates a strict decoder using the stream constructor that accepts line settings.
     */
    private static Base32OutputStream newStrictDecoder(final OutputStream sink, final int lineLength, final byte[] separator) {
        return new Base32OutputStream(sink, false, lineLength, separator, CodecPolicy.STRICT);
    }

    @Override
    OutputStream newOutputStream() {
        return new Base32OutputStream(new ByteArrayOutputStream());
    }

    private void testBase32EmptyOutputStream(final int chunkSize) throws Exception {
        final byte[] emptyEncoded = {};
        final byte[] emptyDecoded = {};
        testByteByByte(emptyEncoded, emptyDecoded, chunkSize, CR_LF);
        testByChunk(emptyEncoded, emptyDecoded, chunkSize, CR_LF);
    }

    /**
     * Test the Base32OutputStream implementation against empty input.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32EmptyOutputStreamMimeChunkSize() throws Exception {
        testBase32EmptyOutputStream(BaseNCodec.MIME_CHUNK_SIZE);
    }

    /**
     * Test the Base32OutputStream implementation against empty input.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32EmptyOutputStreamPemChunkSize() throws Exception {
        testBase32EmptyOutputStream(BaseNCodec.PEM_CHUNK_SIZE);
    }

    /**
     * Test the Base32OutputStream implementation
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32OutputStreamByChunk() throws Exception {
        // Hello World test.
        byte[] encoded = StringUtils.getBytesUtf8(Base32TestData.BASE32_FIXTURE);
        byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        testByChunk(encoded, decoded, BaseNCodec.MIME_CHUNK_SIZE, CR_LF);

        // test random data of sizes 0 through 150
        final BaseNCodec codec = new Base32();
        for (int i = 0; i <= 150; i++) {
            final byte[][] randomData = BaseNTestData.randomData(codec, i);
            encoded = randomData[1];
            decoded = randomData[0];
            testByChunk(encoded, decoded, 0, LF);
        }
    }

    /**
     * Test the Base32OutputStream implementation
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32OutputStreamByteByByte() throws Exception {
        // Hello World test.
        byte[] encoded = StringUtils.getBytesUtf8(Base32TestData.BASE32_FIXTURE);
        byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        testByteByByte(encoded, decoded, 76, CR_LF);

        // test random data of sizes 0 through 150
        final BaseNCodec codec = new Base32();
        for (int i = 0; i <= 150; i++) {
            final byte[][] randomData = BaseNTestData.randomData(codec, i);
            encoded = randomData[1];
            decoded = randomData[0];
            testByteByByte(encoded, decoded, 0, LF);
        }
    }

    @Test
    void testBuilder() {
        assertNotNull(Base32OutputStream.builder().getBaseNCodec());
    }

    /**
     * Tests encoding, decoding, and round trips through nested streams using bulk writes.
     *
     * @param encoded
     *            Base32 encoded data
     * @param decoded
     *            the data from above, but decoded
     * @param chunkSize
     *            chunk size (line-length) of the Base32 encoded data.
     * @param separator
     *            Line separator in the Base32 encoded data.
     * @throws Exception
     *             Thrown if a bug occurs in the Base32 commons-codec implementation.
     */
    private void testByChunk(final byte[] encoded, final byte[] decoded, final int chunkSize, final byte[] separator) throws Exception {

        // Start with encode.
        ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
        try (OutputStream out = new Base32OutputStream(byteOut, true, chunkSize, separator)) {
            out.write(decoded);
        }
        byte[] output = byteOut.toByteArray();
        assertArrayEquals(encoded, output, "Streaming chunked Base32 encode");

        // Now let's try to decode.
        byteOut = new ByteArrayOutputStream();
        try (OutputStream out = new Base32OutputStream(byteOut, false)) {
            out.write(encoded);
        }
        output = byteOut.toByteArray();
        assertArrayEquals(decoded, output, "Streaming chunked Base32 decode");

        // I always wanted to do this! (wrap encoder with decoder etc.).
        byteOut = new ByteArrayOutputStream();
        OutputStream out = byteOut;
        for (int i = 0; i < 10; i++) {
            out = new Base32OutputStream(out, false);
            out = new Base32OutputStream(out, true, chunkSize, separator);
        }
        out.write(decoded);
        out.close();
        output = byteOut.toByteArray();

        assertArrayEquals(decoded, output, "Streaming chunked Base32 wrap-wrap-wrap!");
    }

    /**
     * Tests encoding, decoding, and round trips through nested streams using single-byte writes.
     *
     * @param encoded
     *            Base32 encoded data
     * @param decoded
     *            the data from above, but decoded
     * @param chunkSize
     *            chunk size (line-length) of the Base32 encoded data.
     * @param separator
     *            Line separator in the Base32 encoded data.
     * @throws Exception
     *             Thrown if a bug occurs in the Base32 commons-codec implementation.
     */
    private void testByteByByte(final byte[] encoded, final byte[] decoded, final int chunkSize, final byte[] separator) throws Exception {

        // Start with encode.
        ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
        try (OutputStream out = new Base32OutputStream(byteOut, true, chunkSize, separator)) {
            for (final byte element : decoded) {
                out.write(element);
            }
        }
        byte[] output = byteOut.toByteArray();
        assertArrayEquals(encoded, output, "Streaming byte-by-byte Base32 encode");

        // Now let's try to decode.
        byteOut = new ByteArrayOutputStream();
        try (OutputStream out = new Base32OutputStream(byteOut, false)) {
            for (final byte element : encoded) {
                out.write(element);
            }
        }
        output = byteOut.toByteArray();
        assertArrayEquals(decoded, output, "Streaming byte-by-byte Base32 decode");

        // Now let's try to decode with tonnes of flushes.
        byteOut = new ByteArrayOutputStream();
        try (OutputStream out = new Base32OutputStream(byteOut, false)) {
            for (final byte element : encoded) {
                out.write(element);
                out.flush();
            }
        }
        output = byteOut.toByteArray();
        assertArrayEquals(decoded, output, "Streaming byte-by-byte flush() Base32 decode");

        // I always wanted to do this! (wrap encoder with decoder etc.).
        byteOut = new ByteArrayOutputStream();
        OutputStream out = byteOut;
        for (int i = 0; i < 10; i++) {
            out = new Base32OutputStream(out, false);
            out = new Base32OutputStream(out, true, chunkSize, separator);
        }
        for (final byte element : decoded) {
            out.write(element);
        }
        out.close();
        output = byteOut.toByteArray();

        assertArrayEquals(decoded, output, "Streaming byte-by-byte Base32 wrap-wrap-wrap!");
    }

    @ParameterizedTest(name = "encode={0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#streamConstructorCases")
    void testConstructorWithEncode(final boolean encode, final byte[] input, final byte[] expected) throws IOException {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = new Base32OutputStream(sink, encode)) {
            assertFalse(out.isStrictDecoding());
            out.write(input);
        }
        assertArrayEquals(expected, sink.toByteArray());
    }

    @ParameterizedTest(name = "encode={0}, separator={2}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#streamConstructorLineCases")
    void testConstructorWithLineSettings(final boolean encode, final int lineLength, final byte[] separator, final byte[] input, final byte[] expected)
            throws IOException {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = new Base32OutputStream(sink, encode, lineLength, separator)) {
            assertFalse(out.isStrictDecoding());
            out.write(input);
        }
        assertArrayEquals(expected, sink.toByteArray());
    }

    @ParameterizedTest(name = "encode={0}, separator={2}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#streamConstructorLineCases")
    void testConstructorWithPolicy(final boolean encode, final int lineLength, final byte[] separator, final byte[] input, final byte[] expected)
            throws IOException {
        for (final CodecPolicy policy : CodecPolicy.values()) {
            final ByteArrayOutputStream sink = new ByteArrayOutputStream();
            try (Base32OutputStream out = new Base32OutputStream(sink, encode, lineLength, separator, policy)) {
                assertEquals(policy == CodecPolicy.STRICT, out.isStrictDecoding());
                out.write(input);
            }
            assertArrayEquals(expected, sink.toByteArray());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#customAlphabetDigitCases")
    void testCustomAlphabetDigit(final Base32 codec, final byte[] decoded, final byte[] encoded) throws IOException {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final Base32OutputStream.Builder builder = Base32OutputStream.builder().setOutputStream(sink).setBaseNCodec(codec);
        try (Base32OutputStream out = builder.setEncode(true).get()) {
            out.write(decoded);
        }
        assertArrayEquals(encoded, sink.toByteArray());
        sink.reset();
        try (Base32OutputStream out = builder.setEncode(false).get()) {
            for (final byte value : encoded) {
                out.write(value);
            }
        }
        assertArrayEquals(decoded, sink.toByteArray());
    }

    @ParameterizedTest(name = "useBuilder={0}")
    @ValueSource(booleans = { false, true })
    void testDefaultEncoding(final boolean useBuilder) throws IOException {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = useBuilder ? Base32OutputStream.builder().setOutputStream(sink).get() : new Base32OutputStream(sink)) {
            out.write(StringUtils.getBytesUsAscii("foobar"));
        }
        assertArrayEquals(StringUtils.getBytesUsAscii("MZXW6YTBOI======"), sink.toByteArray());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#highBitPaddingCases")
    void testHighBitPadding(final Base32.Builder builder, final byte[] decoded, final byte[] encoded, final byte[] withTrailingData) throws IOException {
        final Base32 lenient = builder.get();
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setBaseNCodec(lenient).get()) {
            out.write(decoded);
        }
        assertArrayEquals(encoded, sink.toByteArray());
        sink.reset();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setEncode(false).setBaseNCodec(lenient).get()) {
            for (final byte value : withTrailingData) {
                out.write(value);
            }
        }
        assertArrayEquals(decoded, sink.toByteArray());
        final Base32 strict = builder.setDecodingPolicy(CodecPolicy.STRICT).get();
        sink.reset();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setEncode(false).setBaseNCodec(strict).get()) {
            out.write(encoded);
        }
        assertArrayEquals(decoded, sink.toByteArray());
        sink.reset();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setEncode(false).setBaseNCodec(strict).get()) {
            final IOException ex = assertThrows(IOException.class, () -> {
                out.write(withTrailingData);
                out.eof();
            });
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#highBitStrictDecodingCases")
    void testHighBitStrictDecoding(final Base32 strict, final byte[] decoded, final byte[] encoded, final byte[] invalid) throws IOException {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        final Base32OutputStream.Builder builder = Base32OutputStream.builder().setOutputStream(sink).setEncode(false).setBaseNCodec(strict);
        try (Base32OutputStream out = builder.get()) {
            for (final byte value : encoded) {
                out.write(value);
            }
        }
        assertArrayEquals(decoded, sink.toByteArray());
        sink.reset();
        try (Base32OutputStream out = builder.get()) {
            final IOException ex = assertThrows(IOException.class, () -> {
                out.write(invalid);
                out.eof();
            });
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidMultilineCases")
    void testInvalidMultilineStrictDecoding(final String encoded, final int lineLength, final String separator) throws IOException {
        final Base32 strict = Base32TestData.strictCodec(lineLength, separator);
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(new ByteArrayOutputStream()).setEncode(false).setBaseNCodec(strict).get()) {
            final IOException ex = assertThrows(IOException.class, () -> {
                for (final byte value : StringUtils.getBytesUsAscii(encoded)) {
                    out.write(value);
                }
                out.eof();
            });
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidTrailingBitsCases")
    void testLenientDecodingWithInvalidTrailingBits(final String encoded, final byte[] expected) throws IOException {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setEncode(false).get()) {
            for (final byte value : StringUtils.getBytesUsAscii(encoded)) {
                out.write(value);
            }
        }
        assertArrayEquals(expected, sink.toByteArray());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidTrailingDigitCountCases")
    void testInvalidTrailingDigitCount(final String encoded, final String expected, final Base32.Builder builder) throws IOException {
        final byte[] input = StringUtils.getBytesUsAscii(encoded);
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setEncode(false).setBaseNCodec(builder.get()).get()) {
            for (final byte value : input) {
                out.write(value);
            }
        }
        assertArrayEquals(StringUtils.getBytesUsAscii(expected), sink.toByteArray());
        final Base32 strict = builder.setDecodingPolicy(CodecPolicy.STRICT).get();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(new ByteArrayOutputStream()).setEncode(false).setBaseNCodec(strict).get()) {
            out.write(input);
            final IOException ex = assertThrows(IOException.class, out::eof);
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
    }

    @ParameterizedTest(name = "{0}, line length {2}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#multilineCases")
    void testMultilineByChunk(final String plain, final String encoded, final int lineLength, final String separator) throws Exception {
        final byte[] decoded = StringUtils.getBytesUsAscii(plain);
        final byte[] expected = StringUtils.getBytesUsAscii(encoded);
        final byte[] lineSeparator = StringUtils.getBytesUsAscii(separator);
        testByChunk(expected, decoded, lineLength, lineSeparator);
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = newStrictDecoder(sink, lineLength, lineSeparator)) {
            assertTrue(out.isStrictDecoding());
            out.write(expected);
        }
        assertArrayEquals(decoded, sink.toByteArray());
    }

    @ParameterizedTest(name = "{0}, line length {2}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#multilineCases")
    void testMultilineByteByByte(final String plain, final String encoded, final int lineLength, final String separator) throws IOException {
        final byte[] decoded = StringUtils.getBytesUsAscii(plain);
        final byte[] expected = StringUtils.getBytesUsAscii(encoded);
        final Base32 strict = Base32TestData.strictCodec(lineLength, separator);
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setBaseNCodec(strict).get()) {
            for (final byte value : decoded) {
                out.write(value);
            }
        }
        assertArrayEquals(expected, sink.toByteArray());
        sink.reset();
        try (Base32OutputStream out = Base32OutputStream.builder().setOutputStream(sink).setEncode(false).setBaseNCodec(strict).get()) {
            for (final byte value : expected) {
                out.write(value);
            }
        }
        assertArrayEquals(decoded, sink.toByteArray());
    }

    /**
     * Test strict decoding.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testStrictDecoding() throws Exception {
        for (final String s : Base32Test.BASE32_IMPOSSIBLE_CASES) {
            final byte[] encoded = StringUtils.getBytesUtf8(s);
            ByteArrayOutputStream bout = new ByteArrayOutputStream();
            try (Base32OutputStream out = new Base32OutputStream(bout, false)) {
                // Default is lenient decoding; it should not throw
                assertFalse(out.isStrictDecoding());
                out.write(encoded);
                out.close();
                assertTrue(bout.size() > 0);

                // Strict decoding should throw
                bout = new ByteArrayOutputStream();
                try (Base32OutputStream out2 = newStrictDecoder(bout, 0, null)) {
                    assertTrue(out2.isStrictDecoding());
                    final IOException ioe = assertThrows(IOException.class, () -> {
                        out2.write(encoded);
                        out2.eof();
                    });
                    assertTrue(ioe.getCause() instanceof IllegalArgumentException);
                }
                try (Base32OutputStream out2 = Base32OutputStream.builder()
                        .setOutputStream(bout).setEncode(false)
                        .setBaseNCodec(Base32.builder().setLineLength(0).setLineSeparator(null).setDecodingPolicy(CodecPolicy.STRICT).get())
                        .get()) {
                    assertTrue(out2.isStrictDecoding());
                    final IOException ioe = assertThrows(IOException.class, () -> {
                        out2.write(encoded);
                        out2.eof();
                    });
                    assertTrue(ioe.getCause() instanceof IllegalArgumentException);
                }
                try (Base32OutputStream out2 = Base32OutputStream.builder()
                        .setOutputStream(bout).setEncode(false)
                        .setBaseNCodec(Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).get())
                        .get()) {
                    assertTrue(out2.isStrictDecoding());
                    final IOException ioe = assertThrows(IOException.class, () -> {
                        out2.write(encoded);
                        out2.eof();
                    });
                    assertTrue(ioe.getCause() instanceof IllegalArgumentException);
                }
            }
        }
    }

    /**
     * Tests Base32OutputStream.write for expected IndexOutOfBoundsException conditions.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testWriteOutOfBounds() throws Exception {
        final byte[] buf = new byte[1024];
        final ByteArrayOutputStream bout = new ByteArrayOutputStream();
        try (Base32OutputStream out = new Base32OutputStream(bout)) {
            assertThrows(IndexOutOfBoundsException.class, () -> out.write(buf, -1, 1), "Base32OutputStream.write(buf, -1, 1)");
            assertThrows(IndexOutOfBoundsException.class, () -> out.write(buf, 1, -1), "Base32OutputStream.write(buf, 1, -1)");
            assertThrows(IndexOutOfBoundsException.class, () -> out.write(buf, buf.length + 1, 0), "Base32OutputStream.write(buf, buf, buf.length + 1, 0)");
            assertThrows(IndexOutOfBoundsException.class, () -> out.write(buf, buf.length - 1, 2), "Base32OutputStream.write(buf, buf, buf.length - 1, 2)");
        }
    }

    /**
     * Tests Base32OutputStream.write(null).
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testWriteToNullCoverage() throws Exception {
        final ByteArrayOutputStream bout = new ByteArrayOutputStream();
        try (Base32OutputStream out = new Base32OutputStream(bout)) {
            assertThrows(NullPointerException.class, () -> out.write(null, 0, 0));
        }
    }
}
