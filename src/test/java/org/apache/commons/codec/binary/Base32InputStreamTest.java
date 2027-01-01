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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests {@link Base32InputStream}.
 */
class Base32InputStreamTest {

    private static final String ENCODED_FOO = "MZXW6===";

    private static final byte[] CRLF = { (byte) '\r', (byte) '\n' };

    private static final byte[] LF = { (byte) '\n' };

    private static final String STRING_FIXTURE = "Hello World";

    /**
     * Checks each unsigned byte returned by {@link InputStream#read()} and verifies that subsequent reads report EOF.
     *
     * @param expected The expected bytes.
     * @param in The stream to read.
     * @throws IOException If a read fails.
     */
    private static void assertSingleByteReads(final byte[] expected, final InputStream in) throws IOException {
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i] & 0xff, in.read(), "Byte at index " + i);
        }
        assertEquals(-1, in.read(), "EOF");
        assertEquals(-1, in.read(), "Still EOF");
    }

    /**
     * Creates a strict decoder using the stream constructor that accepts line settings.
     */
    private static Base32InputStream newStrictDecoder(final byte[] encoded, final int lineLength, final byte[] separator) {
        return new Base32InputStream(new ByteArrayInputStream(encoded), false, lineLength, separator, CodecPolicy.STRICT);
    }

    /**
     * Splits blocks and multibyte separators across source reads.
     */
    private static InputStream oneByteAtATime(final byte[] data) {
        return new ByteArrayInputStream(data) {
            @Override
            public synchronized int read(final byte[] buffer, final int offset, final int length) {
                return super.read(buffer, offset, Math.min(1, length));
            }
        };
    }

    /**
     * Tests availability before the first read and after skipping past the end of the stream.
     *
     * @throws Throwable
     *             Thrown for some failure scenarios.
     */
    @Test
    void testAvailable() throws Throwable {
        final InputStream ins = new ByteArrayInputStream(StringUtils.getBytesIso8859_1(ENCODED_FOO));
        try (Base32InputStream b32stream = new Base32InputStream(ins)) {
            assertEquals(0, b32stream.available());
            assertEquals(3, b32stream.skip(10));
            // End of stream reached
            assertEquals(0, b32stream.available());
            assertEquals(-1, b32stream.read());
            assertEquals(-1, b32stream.read());
            assertEquals(0, b32stream.available());
        }
    }

    private void testBase32EmptyInputStream(final int chunkSize) throws Exception {
        final byte[] emptyEncoded = {};
        final byte[] emptyDecoded = {};
        testByteByByte(emptyEncoded, emptyDecoded, chunkSize, CRLF);
        testByChunk(emptyEncoded, emptyDecoded, chunkSize, CRLF);
    }

    /**
     * Tests the Base32InputStream implementation against empty input.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32EmptyInputStreamMimeChuckSize() throws Exception {
        testBase32EmptyInputStream(BaseNCodec.MIME_CHUNK_SIZE);
    }

    // /**
    // * Test for the CODEC-101 bug: InputStream.read(byte[]) should never return 0
    // * because Java's built-in InputStreamReader hates that.
    // *
    // * @throws Exception Thrown for some failure scenarios.
    // */
    // @Test
    // void testCodec101() throws Exception {
    // byte[] codec101 = StringUtils.getBytesUtf8(Base32TestData.CODEC_101_MULTIPLE_OF_3);
    // ByteArrayInputStream bais = new ByteArrayInputStream(codec101);
    // Base32InputStream in = new Base32InputStream(bais);
    // byte[] result = new byte[8192];
    // int c = in.read(result);
    // assertTrue("Codec101: First read successful [c=" + c + "]", c > 0);
    //
    // c = in.read(result);
    // assertTrue("Codec101: Second read should report end-of-stream [c=" + c + "]", c < 0);
    // }

    /**
     * Another test for the CODEC-101 bug: In commons-codec-1.4 this test shows InputStreamReader explicitly hating an
     * InputStream.read(byte[]) return of 0:
     *
     * java.io.IOException: Underlying input stream returned zero bytes at sun.nio.cs.StreamDecoder.readBytes(StreamDecoder.java:268) at
     * sun.nio.cs.StreamDecoder.implRead(StreamDecoder.java:306) at sun.nio.cs.StreamDecoder.read(StreamDecoder.java:158) at
     * java.io.InputStreamReader.read(InputStreamReader.java:167) at java.io.BufferedReader.fill(BufferedReader.java:136) at
     * java.io.BufferedReader.readLine(BufferedReader.java:299) at java.io.BufferedReader.readLine(BufferedReader.java:362) at
     * org.apache.commons.codec.binary.Base32InputStreamTest.testInputStreamReader(Base32InputStreamTest.java:75)
     *
     * But in commons-codec-1.5 it's fixed. :-)
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    // @Test
    // void testInputStreamReader() throws Exception {
    // byte[] codec101 = StringUtils.getBytesUtf8(Base32TestData.CODEC_101_MULTIPLE_OF_3);
    // ByteArrayInputStream bais = new ByteArrayInputStream(codec101);
    // Base32InputStream in = new Base32InputStream(bais);
    // InputStreamReader isr = new InputStreamReader(in);
    // BufferedReader br = new BufferedReader(isr);
    // String line = br.readLine();
    // assertNotNull("Codec101:  InputStreamReader works!", line);
    // }

    /**
     * Test the Base32InputStream implementation against the special NPE inducing input identified in the CODEC-98 bug.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    // @Test
    // void testCodec98NPE() throws Exception {
    // byte[] codec98 = StringUtils.getBytesUtf8(Base32TestData.CODEC_98_NPE);
    // ByteArrayInputStream data = new ByteArrayInputStream(codec98);
    // Base32InputStream stream = new Base32InputStream(data);
    //
    // // This line causes an NPE in commons-codec-1.4.jar:
    // byte[] decodedBytes = Base32TestData.streamToBytes(stream, new byte[1024]);
    //
    // String decoded = StringUtils.newStringUtf8(decodedBytes);
    // assertEquals(
    // "codec-98 NPE Base32InputStream", Base32TestData.CODEC_98_NPE_DECODED, decoded
    // );
    // }

    /**
     * Tests the Base32InputStream implementation against empty input.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32EmptyInputStreamPemChuckSize() throws Exception {
        testBase32EmptyInputStream(BaseNCodec.PEM_CHUNK_SIZE);
    }

    /**
     * Tests the Base32InputStream implementation.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32InputStreamByChunk() throws Exception {
        // Hello World test.
        byte[] encoded = StringUtils.getBytesUtf8(Base32TestData.BASE32_FIXTURE);
        byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        testByChunk(encoded, decoded, BaseNCodec.MIME_CHUNK_SIZE, CRLF);

        // Single Byte test.
        encoded = StringUtils.getBytesUtf8("AA======\r\n");
        decoded = new byte[] { (byte) 0 };
        testByChunk(encoded, decoded, BaseNCodec.MIME_CHUNK_SIZE, CRLF);

        // // OpenSSL interop test.
        // encoded = StringUtils.getBytesUtf8(Base32TestData.ENCODED_32_CHARS_PER_LINE);
        // decoded = Base32TestData.DECODED;
        // testByChunk(encoded, decoded, Base32.PEM_CHUNK_SIZE, LF);
        //
        // // Single Line test.
        // String singleLine = Base32TestData.ENCODED_32_CHARS_PER_LINE.replaceAll("\n", "");
        // encoded = StringUtils.getBytesUtf8(singleLine);
        // decoded = Base32TestData.DECODED;
        // testByChunk(encoded, decoded, 0, LF);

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
     * Tests the Base32InputStream implementation.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testBase32InputStreamByteByByte() throws Exception {
        // Hello World test.
        byte[] encoded = StringUtils.getBytesUtf8(Base32TestData.BASE32_FIXTURE);
        byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        testByteByByte(encoded, decoded, BaseNCodec.MIME_CHUNK_SIZE, CRLF);

        // Single Byte test.
        encoded = StringUtils.getBytesUtf8("AA======\r\n");
        decoded = new byte[] { (byte) 0 };
        testByteByByte(encoded, decoded, BaseNCodec.MIME_CHUNK_SIZE, CRLF);

        // // Single Line test.
        // String singleLine = Base32TestData.ENCODED_32_CHARS_PER_LINE.replaceAll("\n", "");
        // encoded = StringUtils.getBytesUtf8(singleLine);
        // decoded = Base32TestData.DECODED;
        // testByteByByte(encoded, decoded, 0, LF);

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
        assertNotNull(Base32InputStream.builder().getBaseNCodec());
    }

    /**
     * Tests encoding, decoding, and round trips through nested streams using bulk reads.
     *
     * @param encoded
     *            base32 encoded data
     * @param decoded
     *            the data from above, but decoded
     * @param chunkSize
     *            chunk size (line-length) of the base32 encoded data.
     * @param separator
     *            Line separator in the base32 encoded data.
     * @throws Exception
     *             Thrown if a bug occurs in the Base32 commons-codec implementation.
     */
    private void testByChunk(final byte[] encoded, final byte[] decoded, final int chunkSize, final byte[] separator) throws Exception {
        // Start with encode.
        try (InputStream in = new Base32InputStream(new ByteArrayInputStream(decoded), true, chunkSize, separator)) {
            final byte[] output = IOUtils.toByteArray(in);
            assertEquals(-1, in.read(), "EOF");
            assertEquals(-1, in.read(), "Still EOF");
            assertArrayEquals(encoded, output, "Streaming base32 encode");
        }
        // Now let's try to decode.
        try (InputStream in = new Base32InputStream(new ByteArrayInputStream(encoded))) {
            final byte[] output = IOUtils.toByteArray(in);

            assertEquals(-1, in.read(), "EOF");
            assertEquals(-1, in.read(), "Still EOF");
            assertArrayEquals(decoded, output, "Streaming base32 decode");
        }
        // I always wanted to do this! (wrap encoder with decoder etc.).
        InputStream in = new ByteArrayInputStream(decoded);
        for (int i = 0; i < 10; i++) {
            in = new Base32InputStream(in, true, chunkSize, separator);
            in = new Base32InputStream(in, false);
        }
        final InputStream in1 = in;
        final byte[] output = IOUtils.toByteArray(in1);
        assertEquals(-1, in.read(), "EOF");
        assertEquals(-1, in.read(), "Still EOF");
        assertArrayEquals(decoded, output, "Streaming base32 wrap-wrap-wrap!");
        in.close();
    }

    /**
     * Tests encoding, decoding, and round trips through nested streams using single-byte reads.
     *
     * @param encoded The Base32 encoding.
     * @param decoded The original bytes.
     * @param chunkSize The requested line length.
     * @param separator The line separator.
     * @throws IOException If a stream operation fails.
     */
    private void testByteByByte(final byte[] encoded, final byte[] decoded, final int chunkSize, final byte[] separator) throws IOException {
        final Base32 codec = Base32.builder().setLineLength(chunkSize).setLineSeparator(separator).get();
        final Base32InputStream.Builder encoder = Base32InputStream.builder().setEncode(true).setBaseNCodec(codec);
        try (Base32InputStream in = encoder.setByteArray(decoded).get()) {
            assertSingleByteReads(encoded, in);
        }
        try (Base32InputStream in = Base32InputStream.builder().setByteArray(encoded).get()) {
            assertSingleByteReads(decoded, in);
        }
        InputStream nested = new ByteArrayInputStream(decoded);
        for (int i = 0; i < 10; i++) {
            nested = new Base32InputStream(encoder.setInputStream(nested).get());
        }
        try (InputStream in = nested) {
            assertSingleByteReads(decoded, in);
        }
    }

    /**
     * Tests CODEC-105 by encoding three line feeds supplied one byte at a time.
     */
    @Test
    void testCodec105() throws IOException {
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(new Codec105ErrorInputStream()).setEncode(true).get()) {
            assertSingleByteReads(StringUtils.getBytesUsAscii("BIFAU==="), in);
        }
    }

    /**
     * Tests the problem reported in CODEC-130. Missing / wrong implementation of skip.
     */
    @Test
    void testCodec130() throws IOException {
        final ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (Base32OutputStream base32os = new Base32OutputStream(bos)) {
            base32os.write(StringUtils.getBytesUtf8(STRING_FIXTURE));
        }

        final ByteArrayInputStream bis = new ByteArrayInputStream(bos.toByteArray());
        final Base32InputStream ins = new Base32InputStream(bis);

        // we skip the first character read from the reader
        assertEquals(1, ins.skip(1));
        final byte[] decodedBytes = IOUtils.toByteArray(ins);
        final String str = StringUtils.newStringUtf8(decodedBytes);

        assertEquals(STRING_FIXTURE.substring(1), str);
    }

    /**
     * Tests markSupported.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testMarkSupported() throws Exception {
        final byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        final ByteArrayInputStream bin = new ByteArrayInputStream(decoded);
        try (Base32InputStream in = new Base32InputStream(bin, true, 4, new byte[] { 0, 0, 0 })) {
            // Always returns false for now.
            assertFalse(in.markSupported(), "Base32InputStream.markSupported() is false");
        }
    }

    /**
     * Tests read returning 0
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testRead0() throws Exception {
        final byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        final byte[] buf = new byte[1024];
        int bytesRead = 0;
        final ByteArrayInputStream bin = new ByteArrayInputStream(decoded);
        try (Base32InputStream in = new Base32InputStream(bin, true, 4, new byte[] { 0, 0, 0 })) {
            bytesRead = in.read(buf, 0, 0);
            assertEquals(0, bytesRead, "Base32InputStream.read(buf, 0, 0) returns 0");
        }
    }

    /**
     * Tests read with null.
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testReadNull() throws Exception {
        final byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        final ByteArrayInputStream bin = new ByteArrayInputStream(decoded);
        try (Base32InputStream in = new Base32InputStream(bin, true, 4, new byte[] {0, 0, 0})) {
            assertThrows(NullPointerException.class, () -> in.read(null, 0, 0));
        }
    }

    /**
     * Tests read throwing IndexOutOfBoundsException
     *
     * @throws Exception
     *             Thrown for some failure scenarios.
     */
    @Test
    void testReadOutOfBounds() throws Exception {
        final byte[] decoded = StringUtils.getBytesUtf8(Base32TestData.STRING_FIXTURE);
        final byte[] buf = new byte[1024];
        final ByteArrayInputStream bin = new ByteArrayInputStream(decoded);
        try (Base32InputStream in = new Base32InputStream(bin, true, 4, new byte[] { 0, 0, 0 })) {
            assertThrows(IndexOutOfBoundsException.class, () -> in.read(buf, -1, 0), "Base32InputStream.read(buf, -1, 0)");
            assertThrows(IndexOutOfBoundsException.class, () -> in.read(buf, 0, -1), "Base32InputStream.read(buf, 0, -1)");
            assertThrows(IndexOutOfBoundsException.class, () -> in.read(buf, buf.length + 1, 0), "Base32InputStream.read(buf, buf.length + 1, 0)");
            assertThrows(IndexOutOfBoundsException.class, () -> in.read(buf, buf.length - 1, 2), "Base32InputStream.read(buf, buf.length - 1, 2)");
        }
    }

    /**
     * Tests that decoding {@code 74======} returns 255 before reporting EOF.
     */
    @Test
    void testReadUnsignedByteBeforeEof() throws IOException {
        testByteByByte(StringUtils.getBytesUsAscii("74======"), new byte[] { (byte) 0xff }, 0, null);
    }

    /**
     * Tests skipping across multiple skip buffers and a refill of the encoded input.
     *
     * @throws IOException If a stream operation fails.
     */
    @Test
    void testSkipBig() throws IOException {
        // The first 8192 encoded bytes yield 5120 decoded bytes. Skip one more byte into the final block.
        final int skip = 5121;
        final byte[] expected = { 'f', 'o', 'o' };
        final byte[] encoded = new Base32().encode(ArrayUtils.addAll(new byte[skip], expected));
        try (Base32InputStream in = Base32InputStream.builder().setByteArray(encoded).get()) {
            assertEquals(skip, in.skip(skip));
            assertSingleByteReads(expected, in);
        }
    }

    /**
     * Tests that skipping zero bytes leaves all decoded bytes available to read.
     *
     * @throws IOException If a stream operation fails.
     */
    @Test
    void testSkipNone() throws IOException {
        try (Base32InputStream in = Base32InputStream.builder().setByteArray(StringUtils.getBytesUsAscii(ENCODED_FOO)).get()) {
            final byte[] actual = new byte[6];
            assertEquals(0, in.skip(0));
            assertEquals(3, in.read(actual, 0, actual.length));
            assertArrayEquals(new byte[] { 'f', 'o', 'o', 0, 0, 0 }, actual);
            assertEquals(-1, in.read());
        }
    }

    /**
     * Tests skipping past the end of a stream.
     *
     * @throws Throwable
     *             Thrown for some failure scenarios.
     */
    @Test
    void testSkipPastEnd() throws Throwable {
        final InputStream ins = new ByteArrayInputStream(StringUtils.getBytesIso8859_1(ENCODED_FOO));
        try (Base32InputStream b32stream = new Base32InputStream(ins)) {
            // due to CODEC-130, skip now skips correctly decoded characters rather than encoded
            assertEquals(3, b32stream.skip(10));
            // End of stream reached
            assertEquals(-1, b32stream.read());
            assertEquals(-1, b32stream.read());
        }
}

    /**
     * Tests skipping to the end of a stream.
     *
     * @throws Throwable
     *             Thrown for some failure scenarios.
     */
    @Test
    void testSkipToEnd() throws Throwable {
        final InputStream ins = new ByteArrayInputStream(StringUtils.getBytesIso8859_1(ENCODED_FOO));
        try (Base32InputStream b32stream = new Base32InputStream(ins)) {
            // due to CODEC-130, skip now skips correctly decoded characters rather than encoded
            assertEquals(3, b32stream.skip(3));
            // End of stream reached
            assertEquals(-1, b32stream.read());
            assertEquals(-1, b32stream.read());
        }
    }

    /**
     * Tests if negative arguments to skip are handled correctly.
     *
     * @throws Throwable
     *             Thrown for some failure scenarios.
     */
    @Test
    void testSkipWrongArgument() throws Throwable {
        final InputStream ins = new ByteArrayInputStream(StringUtils.getBytesIso8859_1(ENCODED_FOO));
        try (Base32InputStream b32stream = new Base32InputStream(ins)) {
            assertThrows(IllegalArgumentException.class, () -> b32stream.skip(-10));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#highBitPaddingCases")
    void testHighBitPadding(final Base32.Builder builder, final byte[] decoded, final byte[] encoded, final byte[] withTrailingData) throws IOException {
        final Base32 lenient = builder.get();
        try (Base32InputStream in = Base32InputStream.builder().setByteArray(decoded).setEncode(true).setBaseNCodec(lenient).get()) {
            assertSingleByteReads(encoded, in);
        }
        final InputStream source = oneByteAtATime(withTrailingData);
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(source).setBaseNCodec(lenient).get()) {
            assertSingleByteReads(decoded, in);
            assertEquals(3, withTrailingData.length - source.available(), "Only MY and the first padding byte should be consumed");
        }
        final Base32 strict = builder.setDecodingPolicy(CodecPolicy.STRICT).get();
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(oneByteAtATime(encoded)).setBaseNCodec(strict).get()) {
            assertSingleByteReads(decoded, in);
        }
        try (Base32InputStream in = Base32InputStream.builder().setByteArray(withTrailingData).setBaseNCodec(strict).get()) {
            final IOException ex = assertThrows(IOException.class, () -> IOUtils.toByteArray(in));
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#highBitStrictDecodingCases")
    void testHighBitStrictDecoding(final Base32 strict, final byte[] decoded, final byte[] encoded, final byte[] invalid) throws IOException {
        final Base32InputStream.Builder builder = Base32InputStream.builder().setBaseNCodec(strict);
        try (Base32InputStream in = builder.setInputStream(oneByteAtATime(encoded)).get()) {
            assertSingleByteReads(decoded, in);
        }
        try (Base32InputStream in = builder.setInputStream(oneByteAtATime(invalid)).get()) {
            final IOException ex = assertThrows(IOException.class, () -> IOUtils.toByteArray(in));
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidMultilineCases")
    void testInvalidMultilineStrictDecoding(final String encoded, final int lineLength, final String separator) throws IOException {
        final Base32 strict = Base32TestData.strictCodec(lineLength, separator);
        final InputStream source = oneByteAtATime(StringUtils.getBytesUsAscii(encoded));
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(source).setBaseNCodec(strict).get()) {
            final IOException ex = assertThrows(IOException.class, () -> IOUtils.toByteArray(in));
            assertTrue(ex.getCause() instanceof IllegalArgumentException);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidTrailingBitsCases")
    void testLenientDecodingWithInvalidTrailingBits(final String encoded, final byte[] expected) throws IOException {
        try (Base32InputStream in = new Base32InputStream(oneByteAtATime(StringUtils.getBytesUsAscii(encoded)))) {
            assertSingleByteReads(expected, in);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidTrailingDigitCountCases")
    void testInvalidTrailingDigitCount(final String encoded, final String expected, final Base32.Builder builder) throws IOException {
        final byte[] input = StringUtils.getBytesUsAscii(encoded);
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(new ByteArrayInputStream(input)).setBaseNCodec(builder.get()).get()) {
            assertArrayEquals(StringUtils.getBytesUsAscii(expected), IOUtils.toByteArray(in));
            assertEquals(-1, in.read());
        }
        final Base32 strict = builder.setDecodingPolicy(CodecPolicy.STRICT).get();
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(new ByteArrayInputStream(input)).setBaseNCodec(strict).get()) {
            final IOException ex = assertThrows(IOException.class, () -> IOUtils.toByteArray(in));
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
        try (Base32InputStream in = newStrictDecoder(expected, lineLength, lineSeparator)) {
            assertTrue(in.isStrictDecoding());
            assertArrayEquals(decoded, IOUtils.toByteArray(in));
            assertEquals(-1, in.read());
        }
    }

    @ParameterizedTest(name = "{0}, line length {2}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#multilineCases")
    void testMultilineByteByByte(final String plain, final String encoded, final int lineLength, final String separator) throws IOException {
        final byte[] decoded = StringUtils.getBytesUsAscii(plain);
        final byte[] expected = StringUtils.getBytesUsAscii(encoded);
        final Base32 strict = Base32TestData.strictCodec(lineLength, separator);
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(oneByteAtATime(decoded)).setEncode(true).setBaseNCodec(strict).get()) {
            assertArrayEquals(expected, IOUtils.toByteArray(in));
        }
        try (Base32InputStream in = Base32InputStream.builder().setInputStream(oneByteAtATime(expected)).setBaseNCodec(strict).get()) {
            assertArrayEquals(decoded, IOUtils.toByteArray(in));
        }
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
            final Base32InputStream in = new Base32InputStream(new ByteArrayInputStream(encoded), false);
            // Default is lenient decoding; it should not throw
            assertFalse(in.isStrictDecoding());
            IOUtils.toByteArray(in);
            // Strict decoding should throw
            final Base32InputStream in2 = newStrictDecoder(encoded, 0, null);
            assertTrue(in2.isStrictDecoding());
            IOException ioe = assertThrows(IOException.class, () -> IOUtils.toByteArray(in2));
            assertTrue(ioe.getCause() instanceof IllegalArgumentException);
            // Same with a builder
            try (Base32InputStream in3 = Base32InputStream.builder()
                    .setByteArray(encoded)
                    .setEncode(false)
                    .setBaseNCodec(Base32.builder().setLineLength(0).setLineSeparator(null).setDecodingPolicy(CodecPolicy.STRICT).get())
                    .get()) {
                assertTrue(in3.isStrictDecoding());
                ioe = assertThrows(IOException.class, () -> IOUtils.toByteArray(in3));
                assertTrue(ioe.getCause() instanceof IllegalArgumentException);
            }
        }
    }
}
