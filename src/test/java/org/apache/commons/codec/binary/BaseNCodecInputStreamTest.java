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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntPredicate;
import java.util.stream.Stream;

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.io.function.IORunnable;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.reflect.FieldUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests bounds checks, EOF handling, closure, availability, and failures shared by all Base-N input streams.
 */
class BaseNCodecInputStreamTest {

    /**
     * Splits the input into bounded chunks and either reports physical EOF once or fails on any attempt to read beyond the supplied data.
     */
    private static final class EofTrackingInputStream extends InputStream {

        private final byte[] data;

        private final int chunkSize;

        private final boolean allowEof;

        private final IOException unexpectedRead = new IOException("Unexpected read beyond the supplied input");

        private int position;

        private int readCalls;

        private int eofReturns;

        private int closeCalls;

        private IOException closeFailure;

        private IORunnable onFirstClose = IORunnable.noop();

        private IORunnable onFirstRead = IORunnable.noop();

        /**
         * Selects the source read calls that return zero without consuming input.
         */
        private IntPredicate returnZero = call -> false;

        EofTrackingInputStream(final byte[] data, final int chunkSize, final boolean allowEof) {
            this.data = data;
            this.chunkSize = chunkSize;
            this.allowEof = allowEof;
        }

        @Override
        public int available() {
            throw new AssertionError("The codec stream must not query the source's availability");
        }

        @Override
        public synchronized void close() throws IOException {
            if (++closeCalls == 1) {
                onFirstClose.run();
            }
            if (closeFailure != null) {
                throw closeFailure;
            }
        }

        @Override
        public int read() throws IOException {
            final byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(final byte[] buffer, final int offset, final int length) throws IOException {
            if (length == 0) {
                return 0;
            }
            if (++readCalls == 1) {
                onFirstRead.run();
            }
            if (returnZero.test(readCalls)) {
                return 0;
            }
            if (position == data.length) {
                if (allowEof && eofReturns == 0) {
                    eofReturns++;
                    return -1;
                }
                throw unexpectedRead;
            }
            final int count = Math.min(Math.min(length, chunkSize), data.length - position);
            System.arraycopy(data, position, buffer, offset, count);
            position += count;
            return count;
        }
    }

    private static final int[] READ_SIZES = { -64, -3, 0, 1, 3, 64 };

    private static void assertAvailable(final int expected, final InputStream stream, final EofTrackingInputStream source) throws IOException {
        final int calls = source.readCalls;
        assertEquals(expected, stream.available());
        assertEquals(expected, stream.available(), "Repeated availability checks must not change stream state");
        assertEquals(calls, source.readCalls, "Availability checks must not read from the source");
        assertEquals(0, source.closeCalls, "Availability checks must not close the source");
    }

    /**
     * Checks how a read or single-byte skip affected the buffered byte count.
     */
    private static void assertAvailableAfterConsumption(final InputStream stream, final EofTrackingInputStream source, final int callsBefore,
            final int availableBefore, final int consumed) throws IOException {
        if (availableBefore == 0) {
            assertTrue(source.readCalls > callsBefore, "An empty buffer requires more input");
        } else {
            assertEquals(callsBefore, source.readCalls, "Consuming buffered output must not read from the source");
            assertAvailable(availableBefore - consumed, stream, source);
        }
    }

    private static void assertAvailableWhileReading(final byte[] expected, final InputStream stream, final EofTrackingInputStream source,
            final int readSize) throws IOException {
        assertAvailable(0, stream, source);
        int position = 0;
        while (position < expected.length) {
            final int available = stream.available();
            assertEquals(0, stream.read(new byte[0]));
            assertEquals(0, stream.skip(0));
            assertAvailable(available, stream, source);
            final int calls = source.readCalls;
            final int count;
            if (readSize == 0) {
                assertEquals(expected[position] & 0xff, stream.read());
                count = 1;
            } else {
                final int capacity = Math.abs(readSize);
                final int offset = readSize < 0 ? 0 : 1;
                final byte[] buffer = new byte[capacity + 2 * offset];
                Arrays.fill(buffer, (byte) 0x5a);
                count = readSize < 0 ? stream.read(buffer) : stream.read(buffer, offset, capacity);
                assertTrue(count > 0 && count <= Math.min(capacity, expected.length - position));
                assertArrayEquals(Arrays.copyOfRange(expected, position, position + count), Arrays.copyOfRange(buffer, offset, offset + count));
                if (offset != 0) {
                    assertEquals(0x5a, buffer[0]);
                    assertEquals(0x5a, buffer[buffer.length - 1]);
                }
            }
            position += count;
            assertAvailableAfterConsumption(stream, source, calls, available, count);
        }
        assertAvailable(0, stream, source);
        assertEquals(-1, stream.read());
        assertFinished(stream, source);
    }

    /** Checks that closing is idempotent and prevents further reads and skips without affecting argument validation or zero-length operations. */
    private static void assertClosed(final InputStream stream, final EofTrackingInputStream source) throws IOException {
        final int calls = source.readCalls;
        final byte[] data = new byte[4];
        assertEquals(1, source.closeCalls);
        assertThrows(IOException.class, stream::read);
        assertThrows(IOException.class, () -> stream.read(data));
        assertThrows(IOException.class, () -> stream.read(data, 1, 2));
        assertThrows(IOException.class, () -> stream.skip(1));
        assertEquals(0, stream.available());
        assertEquals(0, stream.read(new byte[0]));
        assertEquals(0, stream.read(data, data.length, 0));
        assertEquals(0, stream.skip(0));
        assertThrows(NullPointerException.class, () -> stream.read(null, 0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> stream.read(data, 1, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> stream.skip(-1));
        stream.close();
        assertEquals(1, source.closeCalls);
        assertThrows(IOException.class, stream::read);
        assertEquals(calls, source.readCalls, "A closed stream must not read from the source");
    }

    /**
     * EOF must be stable for all read and skip overloads, while zero-length reads and argument validation retain their normal behavior.
     */
    private static void assertFinished(final InputStream stream, final EofTrackingInputStream source) throws IOException {
        final int calls = source.readCalls;
        assertAvailable(0, stream, source);
        assertEquals(-1, stream.read());
        assertEquals(-1, stream.read());
        assertEquals(-1, stream.read(new byte[4]));
        assertEquals(-1, stream.read(new byte[4], 1, 2));
        assertEquals(0, stream.read(new byte[0]));
        assertEquals(0, stream.read(new byte[4], 4, 0));
        assertEquals(0, stream.skip(0));
        assertEquals(0, stream.skip(Long.MAX_VALUE));
        assertThrows(NullPointerException.class, () -> stream.read(null, 0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> stream.read(new byte[1], 2, 0));
        assertThrows(IllegalArgumentException.class, () -> stream.skip(-1));
        assertAvailable(0, stream, source);
        assertEquals(calls, source.readCalls, "EOF operations must not read from the source");
        assertEquals(0, source.closeCalls, "Reaching EOF must not close the source");
    }

    static Stream<Arguments> codecs() {
        final List<Arguments> arguments = new ArrayList<>();
        for (final CodecPolicy policy : CodecPolicy.values()) {
            arguments.add(Arguments.of("Base16 " + policy, Base16.builder().setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base16 lower " + policy, Base16.builder().setLowerCase(true).setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base32 " + policy, Base32.builder().setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base32 hex " + policy, Base32.builder().setHexEncodeTable(true).setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base32 custom pad " + policy, Base32.builder().setPadding((byte) '.').setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base32 chunked " + policy, Base32.builder().setLineLength(16).setDecodingPolicy(policy).get()));
            if (policy == CodecPolicy.STRICT) {
                arguments.add(Arguments.of("Base45 " + policy, Base45.builder().setDecodingPolicy(policy).get()));
            }
            arguments.add(Arguments.of("Base58 " + policy, Base58.builder().setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base64 " + policy, Base64.builder().setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base64 URL " + policy, Base64.builder().setUrlSafe(true).setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base64 custom pad " + policy, Base64.builder().setPadding((byte) '.').setDecodingPolicy(policy).get()));
            arguments.add(Arguments.of("Base64 chunked " + policy, Base64.builder().setLineLength(8).setDecodingPolicy(policy).get()));
        }
        return arguments.stream();
    }

    /** Supplies malformed chunks and final blocks. The last argument indicates whether the decoder rejects the input only at EOF. */
    static Stream<Arguments> decodingFailures() {
        final Base16 base16 = Base16.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        final Base32 base32 = Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        final Base64 base64 = Base64.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        return Stream.of(
                // A complete block before the invalid character leaves buffered output. Padding can also leave a pending final block.
                Arguments.of(new Base16(), "4142!", false),
                Arguments.of(base16, "4142!", false),
                Arguments.of(base32, "MZXW6YTB!", false),
                Arguments.of(base32, "MY======!", false),
                Arguments.of(new Base45(), "BB8!", false),
                Arguments.of(base64, "Zm9v!", false),
                Arguments.of(base64, "Zg==!", false),
                Arguments.of(base16, "A", true),
                Arguments.of(base32, "MZ======", true),
                Arguments.of(new Base45(), "0", true),
                Arguments.of(new Base58(), "0", true),
                Arguments.of(base64, "Zh==", true));
    }

    /**
     * Gets the codec buffer directly so tests can check reuse and release without relying on garbage collection.
     *
     * @param stream The Base-N input or output stream.
     * @return The current codec buffer, or null if none is retained.
     */
    static byte[] getCodecBuffer(final Closeable stream) {
        final Object field = assertDoesNotThrow(() -> FieldUtils.readField(stream, "context", true));
        final BaseNCodec.Context context = (BaseNCodec.Context) (field instanceof AtomicReference<?> ? ((AtomicReference<?>) field).get() : field);
        return context != null ? context.buffer : null;
    }

    /** Supplies codecs that can produce output before the source reaches EOF. */
    static Stream<Arguments> incrementalCodecs() {
        return codecs().filter(arguments -> !(arguments.get()[1] instanceof Base58));
    }

    static Stream<Arguments> largeCodecs() {
        return codecs().map(arguments -> {
            final BaseNCodec codec = (BaseNCodec) arguments.get()[1];
            if (codec instanceof Base58) {
                // Raise the Base58 input limits so these tests can cross the stream's 4096- and 8192-byte buffer boundaries.
                return Arguments.of(arguments.get()[0], Base58.builder().setMaxEncodeLength(16384).setMaxDecodeLength(16384)
                        .setDecodingPolicy(codec.isStrictDecoding() ? CodecPolicy.STRICT : CodecPolicy.LENIENT).get());
            }
            return arguments;
        });
    }

    private static InputStream newStream(final InputStream source, final BaseNCodec codec, final boolean encode) {
        if (codec instanceof Base16) {
            return Base16InputStream.builder().setInputStream(source).setBaseNCodec((Base16) codec).setEncode(encode).get();
        }
        if (codec instanceof Base32) {
            return Base32InputStream.builder().setInputStream(source).setBaseNCodec((Base32) codec).setEncode(encode).get();
        }
        if (codec instanceof Base45) {
            return Base45InputStream.builder().setInputStream(source).setBaseNCodec((Base45) codec).setEncode(encode).get();
        }
        if (codec instanceof Base58) {
            return Base58InputStream.builder().setInputStream(source).setBaseNCodec((Base58) codec).setEncode(encode).get();
        }
        if (codec instanceof Base64) {
            return Base64InputStream.builder().setInputStream(source).setBaseNCodec((Base64) codec).setEncode(encode).get();
        }
        throw new IllegalArgumentException("Unknown codec: " + codec);
    }

    static Stream<Arguments> paddedCodecs() {
        return Stream.of(Arguments.of("Base32", new Base32()), Arguments.of("Base32 hex", Base32.builder().setHexEncodeTable(true).get()),
                Arguments.of("Base32 custom pad", Base32.builder().setPadding((byte) '.').get()), Arguments.of("Base64", new Base64()),
                Arguments.of("Base64 custom pad", Base64.builder().setPadding((byte) '.').get()));
    }

    private static byte[] payload(final int length) {
        final byte[] data = new byte[length];
        for (int i = 0; i < length; i++) {
            data[i] = (byte) (i * 31);
        }
        return data;
    }

    /**
     * Zero selects single-byte reads, negative sizes select read(byte[]), and positive sizes select reads with a nonzero destination offset.
     */
    private static byte[] readAll(final InputStream stream, final int readSize) throws IOException {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (readSize == 0) {
            readSingleBytes(stream, output);
        } else {
            final byte[] buffer = new byte[readSize < 0 ? -readSize : readSize + 2];
            final int offset = readSize < 0 ? 0 : 1;
            while (true) {
                Arrays.fill(buffer, (byte) 0x5a);
                final int count = readSize < 0 ? stream.read(buffer) : stream.read(buffer, offset, readSize);
                if (readSize > 0) {
                    assertEquals(0x5a, buffer[0]);
                    assertEquals(0x5a, buffer[buffer.length - 1]);
                }
                if (count == -1) {
                    break;
                }
                assertTrue(count > 0, "A nonempty read must return data or EOF");
                output.write(buffer, offset, count);
            }
        }
        return output.toByteArray();
    }

    /**
     * Appends bytes one at a time so the caller retains any output produced before a source failure.
     */
    private static void readSingleBytes(final InputStream stream, final ByteArrayOutputStream output) throws IOException {
        int value;
        while ((value = stream.read()) != -1) {
            output.write(value);
        }
    }

    static Stream<Arguments> strictInvalidInputs() {
        final Base64 base64 = Base64.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        final Base32 base32 = Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        return Stream.of(Arguments.of(base64, "Zg==A"), Arguments.of(base64, "Zg==!"), Arguments.of(base64, "Zg==Zw=="),
                Arguments.of(base64, "Zg="), Arguments.of(base64, "Zh=="), Arguments.of(base64, "Zm9vYg==A"),
                Arguments.of(base32, "MY======A"), Arguments.of(base32, "MY======!"), Arguments.of(base32, "MY======M4======"), Arguments.of(base32, "MY====="),
                Arguments.of(base32, "MZ======"), Arguments.of(base32, "MZXW6YTBOI======A"),
                Arguments.of(Base16.builder().setDecodingPolicy(CodecPolicy.STRICT).get(), "0"), Arguments.of(new Base45(), "0"),
                Arguments.of(new Base58(), "0"));
    }

    static Stream<Arguments> strictStreamingCodecs() {
        return codecs().filter(arguments -> {
            final BaseNCodec codec = (BaseNCodec) arguments.get()[1];
            return codec.isStrictDecoding() && (codec instanceof Base32 || codec instanceof Base64);
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("largeCodecs")
    void testAvailableAcrossInternalBufferBoundaries(final String name, final BaseNCodec codec) throws IOException {
        for (final int length : new int[] { 4095, 4096, 4097, 8191, 8192, 8193 }) {
            final byte[] decoded = payload(length);
            final byte[] encoded = codec.encode(decoded);
            for (final boolean encode : new boolean[] { false, true }) {
                for (final int chunkSize : new int[] { 257, 8192 }) {
                    final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, chunkSize, true);
                    try (InputStream stream = newStream(source, codec, encode)) {
                        assertAvailableWhileReading(encode ? encoded : decoded, stream, source, 333);
                    }
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("strictStreamingCodecs")
    void testAvailableIsZeroAfterDrainingOutputBeforeStrictValidation(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(15);
        final byte[] encoded = codec.encode(decoded);
        final EofTrackingInputStream source = new EofTrackingInputStream(encoded, encoded.length, false);
        try (InputStream stream = newStream(source, codec, false)) {
            final byte[] output = new byte[decoded.length];
            assertEquals(output.length, stream.read(output));
            assertArrayEquals(decoded, output);
            assertAvailable(0, stream, source);
            assertEquals(0, source.eofReturns);
            assertSame(source.unexpectedRead, assertThrows(IOException.class, stream::read));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testAvailableDrainsPaddingOutputWithoutReadingTheNextChunk(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        final byte[] input = Arrays.copyOf(encoded, encoded.length + 1);
        input[encoded.length] = '!';
        final EofTrackingInputStream source = new EofTrackingInputStream(input, encoded.length, false);
        try (InputStream stream = newStream(source, codec, false)) {
            assertAvailable(0, stream, source);
            for (int i = 0; i < decoded.length; i++) {
                if (i % 2 == 0) {
                    assertEquals(decoded[i] & 0xff, stream.read());
                } else {
                    assertEquals(1, stream.skip(1));
                }
                assertAvailable(decoded.length - i - 1, stream, source);
            }
            assertNull(getCodecBuffer(stream), "Consuming the last byte after padding must release the buffer without another read");
            assertFinished(stream, source);
            assertEquals(encoded.length, source.position);
            assertEquals(0, source.eofReturns);
            assertEquals('!', source.read());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testAvailableWhileReading(final String name, final BaseNCodec codec) throws IOException {
        for (final boolean encode : new boolean[] { false, true }) {
            for (int length = 0; length <= 11; length++) {
                final byte[] decoded = payload(length);
                final byte[] encoded = codec.encode(decoded);
                for (final int chunkSize : new int[] { 1, 7, 8192 }) {
                    for (final int readSize : READ_SIZES) {
                        final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, chunkSize, true);
                        try (InputStream stream = newStream(source, codec, encode)) {
                            assertAvailableWhileReading(encode ? encoded : decoded, stream, source, readSize);
                        }
                    }
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testAvailableWhileSkipping(final String name, final BaseNCodec codec) throws IOException {
        for (final boolean encode : new boolean[] { false, true }) {
            for (int length = 0; length <= 11; length++) {
                final byte[] decoded = payload(length);
                final byte[] encoded = codec.encode(decoded);
                final byte[] expected = encode ? encoded : decoded;
                for (final int chunkSize : new int[] { 1, 8192 }) {
                    final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, chunkSize, true);
                    try (InputStream stream = newStream(source, codec, encode)) {
                        assertAvailable(0, stream, source);
                        for (int i = 0; i < expected.length; i++) {
                            final int available = stream.available();
                            final int calls = source.readCalls;
                            assertEquals(1, stream.skip(1));
                            assertAvailableAfterConsumption(stream, source, calls, available, 1);
                        }
                        assertAvailable(0, stream, source);
                        assertEquals(0, stream.skip(Long.MAX_VALUE));
                        assertFinished(stream, source);
                    }
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testBufferedReaderReturnsCompleteLineWithoutReadingAhead(final String name, final BaseNCodec codec) throws IOException {
        // Including the newline, 30 bytes form complete blocks for every incremental codec.
        final String line = "This is a complete text line.";
        final byte[] encoded = codec.encode(StringUtils.getBytesUsAscii(line + "\n"));
        final EofTrackingInputStream source = new EofTrackingInputStream(encoded, encoded.length, codec instanceof Base58);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(newStream(source, codec, false), StandardCharsets.US_ASCII))) {
            assertFalse(reader.ready());
            assertEquals(line, reader.readLine());
            assertFalse(reader.ready());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testBufferReleasedAfterEof(final String name, final BaseNCodec codec) throws IOException {
        for (final int length : new int[] { 7, 30 }) {
            final byte[] decoded = payload(length);
            final byte[] encoded = codec.encode(decoded);
            for (final boolean encode : new boolean[] { false, true }) {
                final byte[] expected = encode ? encoded : decoded;
                final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 8192, true);
                try (InputStream stream = newStream(source, codec, encode)) {
                    assertEquals(expected[0] & 0xff, stream.read());
                    assertNotNull(getCodecBuffer(stream));
                    assertEquals(expected.length - 1, stream.skip(expected.length - 1));
                    if (source.eofReturns > 0) {
                        assertNull(getCodecBuffer(stream), "Skipping the last byte of final output must release the buffer");
                    }
                    assertEquals(-1, stream.read());
                    assertNull(getCodecBuffer(stream));
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("incrementalCodecs")
    void testBufferReusedBeforeEof(final String name, final BaseNCodec codec) throws IOException {
        // Each half ends on a complete block and line.
        final byte[] decoded = payload(60);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] input = encode ? decoded : encoded;
            final byte[] expected = encode ? encoded : decoded;
            final EofTrackingInputStream source = new EofTrackingInputStream(input, input.length / 2, true);
            try (InputStream stream = newStream(source, codec, encode)) {
                final byte[] actual = new byte[expected.length];
                final int half = expected.length / 2;
                assertEquals(half, stream.read(actual));
                final byte[] buffer = getCodecBuffer(stream);
                assertNotNull(buffer);
                assertEquals(half, stream.read(actual, half, half));
                assertSame(buffer, getCodecBuffer(stream));
                assertArrayEquals(expected, actual);
                assertEquals(-1, stream.read());
                assertNull(getCodecBuffer(stream));
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testCloseAfterEof(final String name, final BaseNCodec codec) throws IOException {
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(new byte[0], 1, true);
            final InputStream stream = newStream(source, codec, encode);
            assertEquals(-1, stream.read());
            assertFinished(stream, source);
            stream.close();
            assertClosed(stream, source);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testCloseBeforeFirstRead(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : codec.encode(decoded), 1, true);
            final InputStream stream = newStream(source, codec, encode);
            stream.close();
            assertClosed(stream, source);
            assertEquals(0, source.readCalls);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testCloseDiscardsBufferedOutput(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 8192, true);
            final InputStream stream = newStream(source, codec, encode);
            assertEquals((encode ? encoded : decoded)[0] & 0xff, stream.read());
            assertTrue(stream.available() > 0, "Expected buffered output before close");
            final int calls = source.readCalls;
            stream.close();
            assertNull(getCodecBuffer(stream));
            assertClosed(stream, source);
            assertEquals(calls, source.readCalls, "Closing must not drain the source");
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 3 })
    void testCloseDuringConversionPreservesActiveBuffer(final int length) throws IOException {
        final AtomicReference<InputStream> owner = new AtomicReference<>();
        final Base64 codec = new Base64() {
            @Override
            protected byte[] ensureBufferSize(final int size, final Context context) {
                final byte[] buffer = super.ensureBufferSize(size, context);
                // Close after allocation but before the encoder writes into the buffer.
                assertDoesNotThrow(owner.get()::close);
                assertSame(buffer, context.buffer);
                return buffer;
            }
        };
        // A partial block would require another source read. A complete block would already have output to copy.
        final EofTrackingInputStream source = new EofTrackingInputStream(payload(length), length, true);
        final InputStream stream = newStream(source, codec, true);
        owner.set(stream);
        assertThrows(IOException.class, stream::read);
        assertEquals(1, source.readCalls);
        assertNull(getCodecBuffer(stream));
        assertClosed(stream, source);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testCloseDuringSourceReadDoesNotRefillBuffer(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            for (final boolean zero : new boolean[] { false, true }) {
                final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 8192, true);
                final InputStream stream = newStream(source, codec, encode);
                source.onFirstRead = stream::close;
                source.returnZero = call -> zero && call == 1;
                assertThrows(IOException.class, stream::read);
                assertEquals(1, source.readCalls);
                assertNull(getCodecBuffer(stream));
                assertClosed(stream, source);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testCloseFailureIsTerminal(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 8192, true);
            source.closeFailure = new IOException("Close failure");
            final InputStream stream = newStream(source, codec, encode);
            assertEquals((encode ? encoded : decoded)[0] & 0xff, stream.read());
            assertSame(source.closeFailure, assertThrows(IOException.class, stream::close));
            assertNull(getCodecBuffer(stream));
            assertClosed(stream, source);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testConcurrentClose(final String name, final BaseNCodec codec) throws Exception {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            for (final boolean encode : new boolean[] { false, true }) {
                final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 8192, true);
                final InputStream stream = newStream(source, codec, encode);
                assertEquals((encode ? encoded : decoded)[0] & 0xff, stream.read());
                final int calls = source.readCalls;
                final CyclicBarrier start = new CyclicBarrier(2);
                final CountDownLatch closeReturned = new CountDownLatch(1);
                // Keep the first caller inside the source's close() until the other caller returns.
                source.onFirstClose = () -> {
                    try {
                        assertTrue(closeReturned.await(5, TimeUnit.SECONDS), "Concurrent close must return without waiting for the source to close");
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new IOException(e);
                    }
                };
                final Callable<Void> close = () -> {
                    start.await(5, TimeUnit.SECONDS);
                    stream.close();
                    closeReturned.countDown();
                    return null;
                };
                final Future<Void> other = executor.submit(close);
                close.call();
                other.get(5, TimeUnit.SECONDS);
                assertClosed(stream, source);
                assertEquals(calls, source.readCalls, "Closing must not drain the source");
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @ParameterizedTest
    @MethodSource("decodingFailures")
    void testDecodingFailureIsTerminal(final BaseNCodec codec, final String input, final boolean atEof) throws IOException {
        // Leave another chunk in the source when the decoder can reject the first one.
        final byte[] encoded = StringUtils.getBytesUsAscii(atEof ? input : input + "00");
        for (final boolean skip : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encoded, input.length(), atEof);
            try (InputStream stream = newStream(source, codec, false)) {
                final IOException failure = skip ? assertThrows(IOException.class, () -> stream.skip(1)) : assertThrows(IOException.class, stream::read);
                assertTrue(failure.getCause() instanceof IllegalArgumentException);
                assertEquals(atEof ? 1 : 0, source.eofReturns);
                assertEquals(input.length(), source.position);
                final int calls = source.readCalls;
                assertAvailable(0, stream, source);
                final byte[] buffer = { 1, 2, 3 };
                final IOException retry = assertThrows(IOException.class, () -> stream.read(buffer, 1, 1));
                assertNotSame(failure, retry);
                assertSame(failure.getCause(), retry.getCause());
                assertEquals(failure.getMessage(), retry.getMessage());
                assertThrows(IOException.class, stream::read);
                assertThrows(IOException.class, () -> stream.read(buffer));
                assertThrows(IOException.class, () -> stream.skip(1));
                assertEquals(0, stream.read(buffer, buffer.length, 0));
                assertEquals(0, stream.skip(0));
                assertThrows(NullPointerException.class, () -> stream.read(null, 0, 0));
                assertThrows(IndexOutOfBoundsException.class, () -> stream.read(buffer, 1, Integer.MAX_VALUE));
                assertThrows(IllegalArgumentException.class, () -> stream.skip(-1));
                assertArrayEquals(new byte[] { 1, 2, 3 }, buffer);
                assertEquals(calls, source.readCalls);
                assertAvailable(0, stream, source);
            }
            assertEquals(1, source.closeCalls);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testInputStreamSourceFailureCanBeRetried(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(15);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            for (final int failOnRead : new int[] { 1, 2 }) {
                final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 2, true);
                // Match the cause of a codec error to verify that a source failure remains retryable.
                final IOException failure = new IOException("Source failure", new IllegalArgumentException());
                final InputStream input = new FilterInputStream(source) {
                    private int calls;

                    @Override
                    public int read(final byte[] bytes, final int offset, final int length) throws IOException {
                        if (++calls == failOnRead) {
                            throw failure;
                        }
                        return super.read(bytes, offset, length);
                    }
                };
                try (InputStream stream = newStream(input, codec, encode)) {
                    final ByteArrayOutputStream output = new ByteArrayOutputStream();
                    assertSame(failure, assertThrows(IOException.class, () -> readSingleBytes(stream, output)));
                    assertAvailable(0, stream, source);
                    readSingleBytes(stream, output);
                    assertArrayEquals(encode ? encoded : decoded, output.toByteArray());
                    assertFinished(stream, source);
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testLenientPaddingCanFinishWithoutOutput(final String name, final BaseNCodec codec) throws IOException {
        for (final byte[] input : new byte[][] { { codec.pad }, { ' ', '\n', codec.pad } }) {
            for (final int readSize : READ_SIZES) {
                final EofTrackingInputStream source = new EofTrackingInputStream(input, 1, false);
                try (InputStream stream = newStream(source, codec, false)) {
                    assertArrayEquals(new byte[0], readAll(stream, readSize));
                    assertFinished(stream, source);
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testLenientPaddingDiscardsNextValueInSameRead(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 'f' };
        final byte[] input = ArrayUtils.addAll(codec.encode(decoded), codec.encode(new byte[] { 'g' }));
        final EofTrackingInputStream source = new EofTrackingInputStream(input, input.length, false);
        try (InputStream stream = newStream(source, codec, false)) {
            assertArrayEquals(decoded, readAll(stream, 64));
            assertFinished(stream, source);
            assertEquals(1, source.readCalls);
            assertEquals(input.length, source.position, "The source returned both values in the same read");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testLenientPaddingDoesNotConsumeTheNextChunk(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        final byte[] input = Arrays.copyOf(encoded, encoded.length + 1);
        input[encoded.length] = '!';
        final EofTrackingInputStream source = new EofTrackingInputStream(input, encoded.length, false);
        try (InputStream stream = newStream(source, codec, false)) {
            assertArrayEquals(decoded, readAll(stream, 64));
            assertFinished(stream, source);
            assertEquals(encoded.length, source.position);
            assertEquals('!', source.read(), "The next chunk belongs to the caller");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testLenientPaddingDoesNotWaitForPipeToClose(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        try (PipedInputStream source = new PipedInputStream();
                PipedOutputStream writer = new PipedOutputStream(source);
                InputStream stream = newStream(source, codec, false)) {
            writer.write(codec.encode(decoded));
            writer.flush();
            // Keep the writer open until the decoder has returned all its output and EOF.
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
                assertEquals(0, stream.available());
                for (int i = 0; i < decoded.length; i++) {
                    assertEquals(decoded[i] & 0xff, stream.read());
                    assertEquals(decoded.length - i - 1, stream.available());
                }
                assertEquals(-1, stream.read());
            });
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testLenientPaddingLeavesRemainingPaddingUnread(final String name, final BaseNCodec codec) throws IOException {
        // One input byte requires multiple padding bytes in both Base32 and Base64.
        final byte[] decoded = { 'f' };
        final byte[] encoded = codec.encode(decoded);
        final EofTrackingInputStream source = new EofTrackingInputStream(encoded, 1, false);
        try (InputStream stream = newStream(source, codec, false)) {
            assertArrayEquals(decoded, readAll(stream, 64));
            assertFinished(stream, source);
            assertEquals(ArrayUtils.indexOf(encoded, codec.pad) + 1, source.position);
            assertEquals(codec.pad & 0xff, source.read(), "The next padding byte remains in the underlying stream");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testLenientPaddingStopsAtEveryInputBoundary(final String name, final BaseNCodec codec) throws IOException {
        // Cover every Base32 and Base64 partial-block size, with and without preceding complete blocks.
        for (int length = 1; length <= 11; length++) {
            final byte[] decoded = payload(length);
            final byte[] encoded = codec.encode(decoded);
            for (int pad = 0; pad < encoded.length; pad++) {
                if (encoded[pad] != codec.pad) {
                    continue;
                }
                // Lenient decoding ends at the first pad; no physical EOF or remaining padding may be requested.
                final byte[] throughPad = Arrays.copyOf(encoded, pad + 1);
                for (int chunkSize = 1; chunkSize <= throughPad.length; chunkSize++) {
                    for (final int readSize : READ_SIZES) {
                        final EofTrackingInputStream source = new EofTrackingInputStream(throughPad, chunkSize, false);
                        try (InputStream stream = newStream(source, codec, false)) {
                            assertArrayEquals(decoded, readAll(stream, readSize), name + ", length=" + length + ", chunk=" + chunkSize);
                            assertFinished(stream, source);
                            assertEquals(0, source.eofReturns);
                        }
                    }
                }
                break;
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("paddedCodecs")
    void testReadAcrossInternalBufferBoundaries(final String name, final BaseNCodec codec) throws IOException {
        for (final int length : new int[] { 4095, 4096, 4097, 8191, 8192, 8193 }) {
            final byte[] decoded = payload(length);
            final byte[] encoded = codec.encode(decoded);
            for (final boolean encode : new boolean[] { false, true }) {
                final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 8192, true);
                try (InputStream stream = newStream(source, codec, encode)) {
                    assertArrayEquals(encode ? encoded : decoded, readAll(stream, 333), name + ", length=" + length + ", encode=" + encode);
                    assertFinished(stream, source);
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testReadDoesNotRepeatPhysicalEof(final String name, final BaseNCodec codec) throws IOException {
        for (final boolean encode : new boolean[] { false, true }) {
            for (int length = 0; length <= 11; length++) {
                final byte[] decoded = payload(length);
                final byte[] encoded = codec.encode(decoded);
                for (final int chunkSize : new int[] { 1, 7, 8192 }) {
                    for (final int readSize : READ_SIZES) {
                        final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, chunkSize, true);
                        try (InputStream stream = newStream(source, codec, encode)) {
                            assertEquals(0, stream.read(new byte[0]));
                            assertEquals(0, stream.read(new byte[3], 1, 0));
                            assertEquals(0, stream.skip(0));
                            assertEquals(0, source.readCalls);
                            assertArrayEquals(encode ? encoded : decoded, readAll(stream, readSize),
                                    name + ", encode=" + encode + ", length=" + length + ", chunk=" + chunkSize + ", read=" + readSize);
                            assertFinished(stream, source);
                            if (encode || codec.isStrictDecoding()) {
                                assertEquals(1, source.eofReturns, "Encoding and strict decoding must reach physical EOF");
                            }
                        }
                        assertEquals(1, source.closeCalls, "Closing the wrapper must close the source exactly once");
                    }
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("incrementalCodecs")
    void testReadDoesNotWaitForPipeToClose(final String name, final BaseNCodec codec) throws IOException {
        // Thirty bytes form complete blocks and complete lines for the chunked configurations.
        final byte[] decoded = payload(30);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] expected = encode ? encoded : decoded;
            try (PipedInputStream source = new PipedInputStream();
                    PipedOutputStream writer = new PipedOutputStream(source);
                    InputStream stream = newStream(source, codec, encode)) {
                writer.write(encode ? decoded : encoded);
                writer.flush();
                final byte[] buffer = new byte[expected.length + 1];
                assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertEquals(expected.length, stream.read(buffer)));
                assertArrayEquals(expected, Arrays.copyOf(buffer, expected.length));
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testReadOffsetPlusLengthOverflow(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 'A' };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] expected = encode ? encoded : decoded;
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 1, true);
            try (InputStream stream = newStream(source, codec, encode)) {
                final byte[] buffer = new byte[1 + expected.length];
                assertThrowsExactly(IndexOutOfBoundsException.class, () -> stream.read(buffer, 1, Integer.MAX_VALUE));
                assertThrowsExactly(IndexOutOfBoundsException.class, () -> stream.read(buffer, Integer.MAX_VALUE, 1));
                assertEquals(0, source.readCalls);
                assertArrayEquals(new byte[buffer.length], buffer);
                assertEquals(0, stream.read(buffer, buffer.length, 0));
                assertEquals(expected.length, stream.read(buffer, 1, expected.length));
                assertArrayEquals(expected, Arrays.copyOfRange(buffer, 1, buffer.length));
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testReadRetriesIsolatedZeroByteReads(final String name, final BaseNCodec codec) throws IOException {
        // Complete Base32 and Base64 blocks ensure that even lenient decoding must reach physical EOF.
        final byte[] decoded = payload(15);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] input = encode ? decoded : encoded;
            final EofTrackingInputStream source = new EofTrackingInputStream(input, 1, true);
            source.returnZero = call -> call % 2 == 1;
            try (InputStream stream = newStream(source, codec, encode)) {
                assertArrayEquals(encode ? encoded : decoded, readAll(stream, 3));
                assertEquals(2 * (input.length + 1), source.readCalls, "Retry once before each byte and EOF");
                assertFinished(stream, source);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testReadReturnsBufferedOutputWithoutRefilling(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(30);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] input = encode ? decoded : encoded;
            final byte[] expected = encode ? encoded : decoded;
            // Only Base58 needs physical EOF before it can produce the first byte.
            final boolean needsEof = codec instanceof Base58;
            final EofTrackingInputStream source = new EofTrackingInputStream(input, input.length, needsEof);
            try (InputStream stream = newStream(source, codec, encode)) {
                assertAvailable(0, stream, source);
                assertEquals(expected[0] & 0xff, stream.read());
                assertAvailable(expected.length - 1, stream, source);
                assertEquals(needsEof ? 1 : 0, source.eofReturns);
                final int calls = source.readCalls;
                final byte[] buffer = new byte[expected.length + 1];
                Arrays.fill(buffer, (byte) 0x5a);
                assertEquals(expected.length - 1, stream.read(buffer, 1, expected.length));
                assertAvailable(0, stream, source);
                assertEquals(calls, source.readCalls);
                assertEquals(0x5a, buffer[0]);
                assertEquals(0x5a, buffer[expected.length]);
                assertArrayEquals(Arrays.copyOfRange(expected, 1, expected.length), Arrays.copyOfRange(buffer, 1, expected.length));
                if (needsEof) {
                    assertFinished(stream, source);
                } else {
                    assertSame(source.unexpectedRead, assertThrows(IOException.class, stream::read));
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testReentrantClose(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 8192, true);
            final InputStream stream = newStream(source, codec, encode);
            assertEquals((encode ? encoded : decoded)[0] & 0xff, stream.read());
            final int calls = source.readCalls;
            source.onFirstClose = stream::close;
            stream.close();
            assertClosed(stream, source);
            assertEquals(calls, source.readCalls, "Closing must not drain the source");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testRepeatedZeroByteReadsAreRetryable(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 1, true);
            // Keep the sequence finite so a regression cannot hang the test.
            source.returnZero = call -> call <= 6;
            try (InputStream stream = newStream(source, codec, encode)) {
                final byte[] buffer = { 1, 2, 3 };
                assertThrows(IOException.class, stream::read);
                assertEquals(2, source.readCalls);
                assertEquals(0, stream.read(buffer, 1, 0));
                assertEquals(0, stream.skip(0));
                assertThrows(IOException.class, () -> stream.read(buffer, 1, 1));
                assertArrayEquals(new byte[] { 1, 2, 3 }, buffer);
                assertEquals(4, source.readCalls);
                assertThrows(IOException.class, () -> stream.skip(1));
                assertEquals(6, source.readCalls);
                assertEquals(0, source.position);
                assertAvailable(0, stream, source);
                assertArrayEquals(encode ? encoded : decoded, readAll(stream, 3));
                assertFinished(stream, source);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testRepeatedZeroByteReadsPreservePartialInput(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 1, true);
            source.returnZero = call -> call == 2 || call == 3;
            try (InputStream stream = newStream(source, codec, encode)) {
                final ByteArrayOutputStream output = new ByteArrayOutputStream();
                assertThrows(IOException.class, () -> readSingleBytes(stream, output));
                assertEquals(3, source.readCalls);
                assertEquals(1, source.position);
                readSingleBytes(stream, output);
                assertArrayEquals(encode ? encoded : decoded, output.toByteArray());
                assertFinished(stream, source);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testSkipAvailableWithoutRefilling(final String name, final BaseNCodec codec) throws IOException {
        // 600 bytes form complete blocks and lines and exceed the 512-byte buffer used by skip().
        final byte[] decoded = payload(600);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] input = encode ? decoded : encoded;
            final byte[] expected = encode ? encoded : decoded;
            final EofTrackingInputStream source = new EofTrackingInputStream(input, input.length, codec instanceof Base58);
            try (InputStream stream = newStream(source, codec, encode)) {
                assertEquals(expected[0] & 0xff, stream.read());
                final int calls = source.readCalls;
                assertAvailable(expected.length - 1, stream, source);
                assertEquals(expected.length - 1, stream.skip(stream.available()));
                assertAvailable(0, stream, source);
                assertEquals(calls, source.readCalls, "Skipping the available bytes must not read from the source");
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testSkipPastEofDoesNotReadAgain(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = payload(7);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] expected = encode ? encoded : decoded;
            final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 1, true);
            try (InputStream stream = newStream(source, codec, encode)) {
                assertEquals(2, stream.skip(2));
                assertEquals(expected[2] & 0xff, stream.read());
                assertEquals(expected.length - 3, stream.skip(Long.MAX_VALUE));
                assertFinished(stream, source);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testSourceFailureAfterPartialInputIsPropagated(final String name, final BaseNCodec codec) throws IOException {
        // Fifteen bytes form complete Base32 and Base64 blocks, so lenient decoders cannot finish early at padding.
        final byte[] decoded = payload(15);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            for (final int readSize : new int[] { 0, 64 }) {
                final EofTrackingInputStream source = new EofTrackingInputStream(encode ? decoded : encoded, 2, false);
                try (InputStream stream = newStream(source, codec, encode)) {
                    assertSame(source.unexpectedRead, assertThrows(IOException.class, () -> readAll(stream, readSize)));
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("codecs")
    void testSourceFailureBeforeEofIsPropagated(final String name, final BaseNCodec codec) throws IOException {
        for (final boolean encode : new boolean[] { false, true }) {
            final EofTrackingInputStream source = new EofTrackingInputStream(new byte[0], 1, false);
            try (InputStream stream = newStream(source, codec, encode)) {
                assertSame(source.unexpectedRead, assertThrows(IOException.class, stream::read));
            }
        }
    }

    @ParameterizedTest
    @MethodSource("strictInvalidInputs")
    void testStrictDecodingStillRejectsTrailingInput(final BaseNCodec codec, final String input) throws IOException {
        final byte[] encoded = StringUtils.getBytesUsAscii(input);
        for (int chunkSize = 1; chunkSize <= encoded.length; chunkSize++) {
            for (final int readSize : READ_SIZES) {
                final EofTrackingInputStream source = new EofTrackingInputStream(encoded, chunkSize, true);
                try (InputStream stream = newStream(source, codec, false)) {
                    final IOException failure = assertThrows(IOException.class, () -> readAll(stream, readSize), input);
                    assertTrue(failure.getCause() instanceof IllegalArgumentException, "The codec must reject the input, not reread physical EOF");
                    final int calls = source.readCalls;
                    assertAvailable(0, stream, source);
                    assertSame(failure.getCause(), assertThrows(IOException.class, stream::read).getCause());
                    assertEquals(calls, source.readCalls);
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("strictStreamingCodecs")
    void testStrictDecodingStillRequiresPhysicalEof(final String name, final BaseNCodec codec) throws IOException {
        final byte[] encoded = codec.encode(payload(7));
        for (int chunkSize = 1; chunkSize <= encoded.length; chunkSize++) {
            final EofTrackingInputStream source = new EofTrackingInputStream(encoded, chunkSize, false);
            try (InputStream stream = newStream(source, codec, false)) {
                assertSame(source.unexpectedRead, assertThrows(IOException.class, () -> readAll(stream, 64)));
            }
        }
    }
}
