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

import static org.apache.commons.codec.binary.BaseNCodecInputStreamTest.getCodecBuffer;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.io.function.IORunnable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests {@link BaseNCodecOutputStream}.
 */
public class BaseNCodecOutputStreamTest extends AbstractBaseNOutputStreamTest {

    /** Tracks bulk writes, flushes and closes and allows a callback on the first of each operation. */
    private static final class TrackingOutputStream extends ByteArrayOutputStream {

        private int bulkWrites;
        private int closes;
        private int flushes;
        private byte[] lastBuffer;
        private IORunnable onFirstClose = IORunnable.noop();
        private IORunnable onFirstFlush = IORunnable.noop();
        private Runnable onFirstWrite;

        @Override
        public synchronized void close() throws IOException {
            if (++closes == 1) {
                onFirstClose.run();
            }
        }

        @Override
        public synchronized void flush() throws IOException {
            if (closes != 0) {
                throw new AssertionError("A closed codec stream must not flush the underlying stream");
            }
            if (++flushes == 1) {
                onFirstFlush.run();
            }
        }

        @Override
        public synchronized void write(final byte[] data, final int offset, final int length) {
            if (++bulkWrites == 1 && onFirstWrite != null) {
                onFirstWrite.run();
            }
            lastBuffer = data;
            super.write(data, offset, length);
        }
    }

    /** Checks that closing delivered all output exactly once and prevents further writes and flushes. */
    private static void assertClosedOnce(final OutputStream stream, final TrackingOutputStream sink, final byte[] expected) throws IOException {
        assertWritesRejected(stream);
        assertThrows(IOException.class, stream::flush);
        assertEquals(1, sink.flushes);
        assertEquals(1, sink.closes);
        assertArrayEquals(expected, sink.toByteArray());
    }

    /** Checks all write overloads, including argument validation and empty writes. */
    private static void assertWritesRejected(final OutputStream stream) throws IOException {
        final byte[] data = { 'A', 'B' };
        assertThrows(IOException.class, () -> stream.write('A'));
        assertThrows(IOException.class, () -> stream.write(data));
        assertThrows(IOException.class, () -> stream.write(data, 1, 1));
        stream.write(new byte[0]);
        stream.write(data, data.length, 0);
        assertThrows(NullPointerException.class, () -> stream.write(null, 0, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> stream.write(data, 1, Integer.MAX_VALUE));
    }

    /** Fails once after accepting a prefix so that any retries or final bytes written during close are observable. */
    private static OutputStream failWriteAfter(final TrackingOutputStream sink, final int accepted, final IOException failure) {
        return new OutputStream() {
            private boolean failed;

            @Override
            public void close() throws IOException {
                sink.close();
            }

            @Override
            public void flush() throws IOException {
                sink.flush();
            }

            @Override
            public void write(final int b) throws IOException {
                if (!failed && sink.size() == accepted) {
                    failed = true;
                    throw failure;
                }
                sink.write(b);
            }
        };
    }

    @Override
    OutputStream newOutputStream() {
        return new BaseNCodecOutputStream<>(new ByteArrayOutputStream(), new NoOpBaseNCodec(), true);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testBufferReleasedAfterFinalWrite(final String name, final BaseNCodec codec) throws IOException {
        for (final int length : new int[] { 7, 30 }) {
            final byte[] decoded = new byte[length];
            final byte[] encoded = codec.encode(decoded);
            for (final boolean encode : new boolean[] { false, true }) {
                final byte[] expected = encode ? encoded : decoded;
                final TrackingOutputStream sink = new TrackingOutputStream();
                try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                    stream.write(encode ? decoded : encoded);
                    stream.eof();
                    if (sink.size() == expected.length) {
                        assertNull(getCodecBuffer(stream), "EOF without pending output must release the buffer immediately");
                    } else {
                        assertNotNull(getCodecBuffer(stream), "Pending output must survive EOF until flushed");
                    }
                    stream.flush();
                    assertNull(getCodecBuffer(stream));
                    assertArrayEquals(expected, sink.toByteArray());
                }
            }
        }
    }

    @Test
    void testCloseAfterDecodingFailureComparesReportedException() throws IOException {
        for (final boolean sameFailure : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            final Base16OutputStream stream = Base16OutputStream.builder().setOutputStream(sink).setEncode(false).get();
            final IOException failure = assertThrows(IOException.class, () -> stream.write('!'));
            sink.onFirstClose = () -> {
                if (sameFailure) {
                    throw failure;
                }
                throw (IllegalArgumentException) failure.getCause();
            };
            if (sameFailure) {
                stream.close();
            } else {
                assertSame(failure.getCause(), assertThrows(IllegalArgumentException.class, stream::close));
            }
            stream.close();
            assertEquals(1, sink.closes);
            assertEquals(0, sink.flushes);
        }
    }

    @Test
    void testCloseAfterInvalidBase58() throws IOException {
        final TrackingOutputStream sink = new TrackingOutputStream();
        final Base58OutputStream stream = Base58OutputStream.builder().setOutputStream(sink).setEncode(false).get();
        stream.write('0');
        final IOException failure = assertThrows(IOException.class, stream::close);
        assertTrue(failure.getCause() instanceof IllegalArgumentException);
        assertEquals(1, sink.closes);
        assertWritesRejected(stream);
        stream.close();
        assertEquals(1, sink.closes);
        assertEquals(0, sink.flushes);
        assertEquals(0, sink.size());
    }

    @Test
    void testCloseCallsOverriddenFlush() throws IOException {
        final TrackingOutputStream sink = new TrackingOutputStream();
        final IOException failure = new IOException("Overridden flush");
        final Base64OutputStream stream = new Base64OutputStream(sink) {
            @Override
            public void flush() throws IOException {
                super.flush();
                throw failure;
            }
        };
        assertSame(failure, assertThrows(IOException.class, stream::close));
        assertClosedOnce(stream, sink, new byte[0]);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testCloseDoesNotSuppressSameException(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final IOException failure = new IOException("Flush and close failure");
            final TrackingOutputStream sink = new TrackingOutputStream();
            sink.onFirstFlush = () -> {
                throw failure;
            };
            sink.onFirstClose = sink.onFirstFlush;
            final OutputStream stream = new BaseNCodecOutputStream<>(sink, codec, encode);
            stream.write(encode ? decoded : encoded);
            assertSame(failure, assertThrows(IOException.class, stream::close));
            assertEquals(0, failure.getSuppressed().length);
            stream.close();
            assertClosedOnce(stream, sink, encode ? encoded : decoded);
        }
    }

    @Test
    void testCloseFailureAfterSuccessfulConversion() throws IOException {
        final IOException closeFailure = new IOException("close");
        final ByteArrayOutputStream sink = new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
                throw closeFailure;
            }
        };
        final Base58OutputStream stream = new Base58OutputStream(sink);
        stream.write(1);
        assertSame(closeFailure, assertThrows(IOException.class, stream::close));
        assertThrows(IOException.class, stream::flush);
        stream.close();
        assertWritesRejected(stream);
        assertEquals("2", sink.toString("US-ASCII"));
    }

    @Test
    void testCloseFailureSuppressedAfterFlushFailure() throws IOException {
        final IOException flushFailure = new IOException("flush");
        final IOException closeFailure = new IOException("close");
        final ByteArrayOutputStream sink = new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
                throw closeFailure;
            }

            @Override
            public void flush() throws IOException {
                throw flushFailure;
            }
        };
        final Base64OutputStream stream = new Base64OutputStream(sink);
        assertSame(flushFailure, assertThrows(IOException.class, stream::close));
        stream.close();
        assertWritesRejected(stream);
        assertEquals(1, flushFailure.getSuppressed().length);
        assertSame(closeFailure, flushFailure.getSuppressed()[0]);
    }

    @Test
    void testCloseFailureSuppressedAfterInvalidBase58() throws IOException {
        final IOException closeFailure = new IOException("close");
        final ByteArrayOutputStream sink = new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
                throw closeFailure;
            }
        };
        final Base58OutputStream stream = Base58OutputStream.builder().setOutputStream(sink).setEncode(false).get();
        stream.write('0');
        final IOException failure = assertThrows(IOException.class, stream::close);
        assertTrue(failure.getCause() instanceof IllegalArgumentException);
        stream.close();
        assertWritesRejected(stream);
        assertEquals(1, failure.getSuppressed().length);
        assertSame(closeFailure, failure.getSuppressed()[0]);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testCloseIsIdempotent(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            final OutputStream stream = new BaseNCodecOutputStream<>(sink, codec, encode);
            stream.write(encode ? decoded : encoded);
            stream.close();
            assertNull(getCodecBuffer(stream));
            assertWritesRejected(stream);
            stream.close();
            assertClosedOnce(stream, sink, encode ? encoded : decoded);
        }
    }

    @Test
    void testCloseReleasesPendingOutputWhenFlushFails() throws IOException {
        final TrackingOutputStream sink = new TrackingOutputStream();
        final IOException failure = new IOException("Flush failed before writing");
        final Base58OutputStream stream = new Base58OutputStream(sink) {
            @Override
            public void flush() throws IOException {
                throw failure;
            }
        };
        stream.write(1);
        assertSame(failure, assertThrows(IOException.class, stream::close));
        assertNull(getCodecBuffer(stream));
        assertEquals(0, sink.size());
        assertEquals(1, sink.closes);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testConcurrentClose(final String name, final BaseNCodec codec) throws Exception {
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            for (final boolean encode : new boolean[] { false, true }) {
                final TrackingOutputStream sink = new TrackingOutputStream();
                final OutputStream stream = new BaseNCodecOutputStream<>(sink, codec, encode);
                stream.write(encode ? decoded : encoded);
                final CyclicBarrier start = new CyclicBarrier(2);
                final CountDownLatch closeReturned = new CountDownLatch(1);
                // Keep the first close in flush until the other close returns, regardless of which thread gets there first.
                sink.onFirstFlush = () -> {
                    try {
                        assertTrue(closeReturned.await(5, TimeUnit.SECONDS), "Concurrent close must return without waiting for the flush");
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
                assertClosedOnce(stream, sink, encode ? encoded : decoded);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    @ParameterizedTest
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#decodingFailures")
    void testDecodingFailureIsTerminal(final BaseNCodec codec, final String input, final boolean atEof) throws IOException {
        final byte[] encoded = StringUtils.getBytesUsAscii(input);
        final TrackingOutputStream sink = new TrackingOutputStream();
        final BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, false);
        final IOException failure;
        if (atEof) {
            stream.write(encoded);
            failure = assertThrows(IOException.class, stream::eof);
        } else {
            failure = assertThrows(IOException.class, () -> stream.write(encoded));
        }
        assertTrue(failure.getCause() instanceof IllegalArgumentException);
        assertWritesRejected(stream);
        final IOException retry = assertThrows(IOException.class, stream::flush);
        assertNotSame(failure, retry);
        assertSame(failure.getCause(), retry.getCause());
        assertEquals(failure.getMessage(), retry.getMessage());
        if (!atEof) {
            assertSame(failure.getCause(), assertThrows(IOException.class, stream::eof).getCause());
        }
        stream.eof();
        assertThrows(IOException.class, stream::flush);
        assertEquals(0, sink.closes);
        stream.close();
        stream.close();
        assertEquals(1, sink.closes);
        assertEquals(0, sink.flushes);
        assertEquals(0, sink.size());
    }

    @ParameterizedTest
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#decodingFailures")
    void testDecodingFailureWithTryWithResources(final BaseNCodec codec, final String input, final boolean atEof) throws IOException {
        final TrackingOutputStream sink = new TrackingOutputStream();
        final BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, false);
        // Thirty bytes form complete blocks for every incremental decoder. Base58 buffers its entire input until EOF.
        final byte[] prefix = new byte[30];
        final IOException failure = assertThrows(IOException.class, () -> {
            try (OutputStream output = stream) {
                output.write(codec.encode(prefix));
                output.write(StringUtils.getBytesUsAscii(input));
                assertTrue(atEof, "The write should have failed before close");
            }
        });
        assertTrue(failure.getCause() instanceof IllegalArgumentException);
        assertEquals(0, failure.getSuppressed().length);
        stream.eof();
        stream.close();
        assertEquals(1, sink.closes);
        assertEquals(0, sink.flushes);
        assertArrayEquals(codec instanceof Base58 ? new byte[0] : prefix, sink.toByteArray());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testDestinationFlushFailureAfterEofCanBeRetried(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 1 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            final IOException failure = new IOException("Destination flush failed");
            sink.onFirstFlush = () -> {
                throw failure;
            };
            try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                stream.write(encode ? decoded : encoded);
                stream.eof();
                assertSame(failure, assertThrows(IOException.class, stream::flush));
                assertNull(getCodecBuffer(stream));
                assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
                stream.flush();
            }
            assertEquals(3, sink.flushes);
            assertEquals(1, sink.closes);
            assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testDestinationFlushFailureCanBeRetried(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        final TrackingOutputStream sink = new TrackingOutputStream();
        // Match the cause of a decoding error to ensure that the source of the exception determines whether it is terminal.
        final IOException failure = new IOException("Destination failure", new IllegalArgumentException());
        sink.onFirstFlush = () -> {
            throw failure;
        };
        try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, false)) {
            stream.write(encoded, 0, 1);
            assertSame(failure, assertThrows(IOException.class, stream::flush));
            stream.write(encoded, 1, encoded.length - 1);
            stream.eof();
            stream.flush();
            assertArrayEquals(decoded, sink.toByteArray());
        }
        assertEquals(3, sink.flushes);
        assertEquals(1, sink.closes);
        assertArrayEquals(decoded, sink.toByteArray());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testDestinationWriteFailureIsTerminal(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 1, 2, 3, 4, 5, 6, 7 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] input = encode ? decoded : encoded;
            for (final int accepted : new int[] { 0, 1 }) {
                final TrackingOutputStream sink = new TrackingOutputStream();
                final IOException failure = new IOException("Destination write failed");
                final BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(failWriteAfter(sink, accepted, failure), codec, encode);
                if (codec instanceof Base58) {
                    // Base58 writes to the destination only when flushing the result after EOF.
                    stream.write(input);
                    stream.eof();
                    assertSame(failure, assertThrows(IOException.class, stream::flush));
                } else {
                    assertSame(failure, assertThrows(IOException.class, () -> stream.write(input)));
                }
                assertWritesRejected(stream);
                assertSame(failure, assertThrows(IOException.class, stream::flush).getCause());
                if (!(codec instanceof Base58)) {
                    assertSame(failure, assertThrows(IOException.class, stream::eof).getCause());
                }
                stream.eof();
                stream.close();
                stream.close();
                assertEquals(0, sink.flushes);
                assertEquals(1, sink.closes);
                assertArrayEquals(Arrays.copyOf(encode ? encoded : decoded, accepted), sink.toByteArray());
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testDestinationWriteFailureWithTryWithResources(final String name, final BaseNCodec codec) throws IOException {
        // Leave a partial block for Base32, Base45 and Base64. Base58 first writes during close.
        final byte[] input = { 1, 2, 3, 4, 5, 6, 7 };
        for (final boolean sameFailure : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            final IOException writeFailure = new IOException("Destination write failed");
            final IOException closeFailure = sameFailure ? writeFailure : new IOException("Destination close failed");
            sink.onFirstClose = () -> {
                throw closeFailure;
            };
            final BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(failWriteAfter(sink, 1, writeFailure), codec, true);
            assertSame(writeFailure, assertThrows(IOException.class, () -> {
                try (OutputStream output = stream) {
                    output.write(input);
                }
            }));
            assertEquals(sameFailure ? 0 : 1, writeFailure.getSuppressed().length);
            if (!sameFailure) {
                assertSame(closeFailure, writeFailure.getSuppressed()[0]);
            }
            stream.eof();
            stream.close();
            assertEquals(0, sink.flushes);
            assertEquals(1, sink.closes);
            assertArrayEquals(Arrays.copyOf(codec.encode(input), 1), sink.toByteArray());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testEofRejectsWritesAndAllowsFlushUntilClose(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                stream.write(encode ? decoded : encoded);
                final int written = sink.size();
                stream.eof();
                assertWritesRejected(stream);
                stream.eof();
                assertWritesRejected(stream);
                assertEquals(written, sink.size());
                assertEquals(0, sink.flushes);
                stream.flush();
                assertEquals(1, sink.flushes);
                stream.flush();
                assertEquals(2, sink.flushes);
                assertEquals(0, sink.closes);
                assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
                stream.close();
                assertThrows(IOException.class, stream::flush);
            }
            assertEquals(3, sink.flushes);
            assertEquals(1, sink.closes);
            assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
        }
    }

    @Test
    void testFlushAfterFailedCloseDoesNotWriteBufferedOutput() throws IOException {
        final TrackingOutputStream sink = new TrackingOutputStream();
        final Base64 codec = Base64.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        final Base64OutputStream stream = Base64OutputStream.builder().setOutputStream(sink).setBaseNCodec(codec).setEncode(false).get();
        final IOException closeFailure = new IOException("close");
        sink.onFirstClose = () -> {
            throw closeFailure;
        };
        // The first block decodes to "foo" before the invalid character aborts the write. Closing must not retry the incomplete final block.
        assertThrows(IOException.class, () -> stream.write(StringUtils.getBytesUsAscii("Zm9vYg!")));
        assertSame(closeFailure, assertThrows(IOException.class, stream::close));
        stream.eof();
        assertEquals(0, sink.size());
        assertThrows(IOException.class, stream::flush);
        assertEquals(0, sink.size());
        assertEquals(0, sink.flushes);
        assertEquals(1, sink.closes);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#largeCodecs")
    void testFlushLargeOutputOnce(final String name, final BaseNCodec codec) throws IOException {
        // Complete blocks and lines produce all output before EOF except for Base58, which converts only at EOF.
        final byte[] decoded = new byte[9000];
        for (int i = 0; i < decoded.length; i++) {
            decoded[i] = (byte) i;
        }
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] input = encode ? decoded : encoded;
            final byte[] expected = encode ? encoded : decoded;
            final TrackingOutputStream sink = new TrackingOutputStream();
            try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                stream.write(input);
                assertEquals(0, sink.flushes);
                assertEquals(codec instanceof Base58 ? 0 : 1, sink.bulkWrites);
                stream.flush();
                assertEquals(codec instanceof Base58 ? 0 : expected.length, sink.size());
                stream.eof();
                stream.flush();
                stream.flush();
                assertEquals(1, sink.bulkWrites);
                assertArrayEquals(expected, sink.toByteArray());
            }
            assertEquals(1, sink.bulkWrites);
            assertEquals(4, sink.flushes);
            assertEquals(1, sink.closes);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#incrementalCodecs")
    void testFlushReusesBuffer(final String name, final BaseNCodec codec) throws IOException {
        // Both batches end on complete blocks and lines. The shorter second batch must not include stale bytes from the first.
        final byte[] decoded = new byte[90];
        Arrays.fill(decoded, 60, decoded.length, (byte) 1);
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] input = encode ? decoded : encoded;
            final TrackingOutputStream sink = new TrackingOutputStream();
            try (OutputStream stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                final int split = input.length * 2 / 3;
                stream.write(input, 0, split);
                final byte[] firstBuffer = sink.lastBuffer;
                stream.write(input, split, input.length - split);
                assertEquals(2, sink.bulkWrites);
                assertSame(firstBuffer, sink.lastBuffer);
            }
            assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#paddedCodecs")
    void testLenientPaddingStillIgnoresLaterWrites(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 'A' };
        final byte[] encoded = codec.encode(decoded);
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, false)) {
            for (final byte value : encoded) {
                stream.write(value);
            }
            assertNull(getCodecBuffer(stream), "Lenient padding ends conversion before explicit EOF");
            stream.write(encoded);
            stream.eof();
            assertWritesRejected(stream);
        }
        assertArrayEquals(decoded, sink.toByteArray());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testReentrantClose(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            final OutputStream stream = new BaseNCodecOutputStream<>(sink, codec, encode);
            stream.write(encode ? decoded : encoded);
            sink.onFirstFlush = stream::close;
            sink.onFirstClose = stream::close;
            stream.close();
            assertClosedOnce(stream, sink, encode ? encoded : decoded);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testReentrantEofDuringWrite(final String name, final BaseNCodec codec) throws IOException {
        // The destination signals EOF before copying the first batch. Finalizing a partial block must not overwrite that batch.
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                sink.onFirstWrite = () -> assertDoesNotThrow(stream::eof);
                stream.write(encode ? decoded : encoded);
            }
            assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testReentrantFlushDuringWrite(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 0, 1, 2, 3, 4, 5, 6 };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final TrackingOutputStream sink = new TrackingOutputStream();
            try (BaseNCodecOutputStream<?, ?, ?> stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                sink.onFirstWrite = () -> assertDoesNotThrow(stream::flush);
                stream.write(encode ? decoded : encoded);
                stream.eof();
                stream.flush();
            }
            assertEquals(3, sink.flushes);
            assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testWriteOffsetPlusLengthOverflow(final String name, final BaseNCodec codec) throws IOException {
        final byte[] decoded = { 'A', 'B', 'C', 'D', 'E' };
        final byte[] encoded = codec.encode(decoded);
        for (final boolean encode : new boolean[] { false, true }) {
            final byte[] data = encode ? decoded : encoded;
            final byte[] buffer = new byte[1 + data.length];
            System.arraycopy(data, 0, buffer, 1, data.length);
            final ByteArrayOutputStream sink = new ByteArrayOutputStream();
            try (OutputStream stream = new BaseNCodecOutputStream<>(sink, codec, encode)) {
                assertThrowsExactly(IndexOutOfBoundsException.class, () -> stream.write(buffer, 1, Integer.MAX_VALUE));
                assertThrowsExactly(IndexOutOfBoundsException.class, () -> stream.write(buffer, Integer.MAX_VALUE, 1));
                stream.write(buffer, buffer.length, 0);
                assertEquals(0, sink.size());
                stream.write(buffer, 1, data.length);
            }
            assertArrayEquals(encode ? encoded : decoded, sink.toByteArray());
        }
    }
}
