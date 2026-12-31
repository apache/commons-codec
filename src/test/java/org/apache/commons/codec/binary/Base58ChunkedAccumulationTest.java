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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests that chunked Base58 encoding and decoding match one-shot conversion as the accumulation buffer grows.
 * Also tests input limits and failures at EOF in {@link Base58InputStream} and {@link Base58OutputStream}.
 */
class Base58ChunkedAccumulationTest {

    /**
     * Exercises the encoder's significant-bit limit at EOF without allocating 256 MiB of input.
     */
    private static final class OverflowingBase58 extends Base58 {

        /**
         * The context at EOF, used to check that the stream releases the buffer after a failure.
         */
        private Context eofContext;

        @Override
        void encode(final byte[] array, final int offset, final int length, final Context context) {
            super.encode(array, offset, length, context);
            if (length == EOF) {
                eofContext = context;
                // Trigger the real size check with output still pending.
                getEncodeGroupCapacity(Integer.MAX_VALUE / Byte.SIZE + 1, (byte) 0x80);
            }
        }
    }

    private static byte[] drain(final Base58 codec, final BaseNCodec.Context context) {
        final byte[] out = new byte[context.pos];
        codec.readResults(out, 0, out.length, context);
        return out;
    }

    private static byte[] newData() {
        final byte[] data = new byte[1000];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i * 31 + 7);
        }
        return data;
    }

    @Test
    void testChunkedDecodeMatchesOneShot() {
        final byte[] data = newData();
        final Base58 codec = new Base58();
        final byte[] encoded = codec.encode(data);
        final BaseNCodec.Context context = new BaseNCodec.Context();
        for (int i = 0; i < encoded.length; i += 7) {
            codec.decode(encoded, i, Math.min(7, encoded.length - i), context);
        }
        codec.decode(encoded, 0, -1, context);
        assertArrayEquals(data, drain(codec, context));
    }

    @Test
    void testChunkedEncodeMatchesOneShot() {
        final byte[] data = newData();
        final Base58 codec = new Base58();
        final byte[] expected = codec.encode(data);
        final BaseNCodec.Context context = new BaseNCodec.Context();
        for (int i = 0; i < data.length; i += 11) {
            codec.encode(data, i, Math.min(11, data.length - i), context);
        }
        codec.encode(data, 0, -1, context);
        assertArrayEquals(expected, drain(codec, context));
    }

    @Test
    void testEmptyInput() {
        final Base58 codec = new Base58();
        final BaseNCodec.Context context = new BaseNCodec.Context();
        codec.decode(new byte[0], 0, 0, context);
        codec.decode(new byte[0], 0, -1, context);
        assertArrayEquals(new byte[0], drain(codec, context));
    }

    @Test
    void testEncodeLimits() {
        assertThrows(IllegalArgumentException.class, () -> Base58.builder().setMaxEncodeLength(0));
        assertThrows(IllegalArgumentException.class, () -> Base58.builder().setMaxEncodeLength(-1));
        final byte[] input = new byte[Base58.DEFAULT_MAX_ENCODE_LENGTH + 1];
        assertThrows(IllegalArgumentException.class, () -> new Base58().encode(input));
        assertEquals(Base58.DEFAULT_MAX_ENCODE_LENGTH, new Base58().encode(new byte[Base58.DEFAULT_MAX_ENCODE_LENGTH]).length);
        assertEquals(input.length, Base58.builder().setMaxEncodeLength(Integer.MAX_VALUE).get().encode(input).length);
        final Base58 codec = Base58.builder().setMaxEncodeLength(10).get();
        final BaseNCodec.Context context = new BaseNCodec.Context();
        codec.encode(new byte[8], 0, 8, context);
        final byte[] buffer = context.buffer;
        assertThrows(IllegalArgumentException.class, () -> codec.encode(input, 0, Integer.MAX_VALUE, context));
        assertSame(buffer, context.buffer);
        assertEquals(8, context.ibitWorkArea);
    }

    @Test
    void testEncodingInputStreamRejectsBeforeEof() throws IOException {
        final ByteArrayInputStream source = new ByteArrayInputStream(new byte[100]) {
            @Override
            public synchronized int read(final byte[] bytes, final int offset, final int length) {
                return super.read(bytes, offset, Math.min(length, 3));
            }
        };
        try (Base58InputStream stream = Base58InputStream.builder().setInputStream(source).setEncode(true)
                .setBaseNCodec(Base58.builder().setMaxEncodeLength(10).get()).get()) {
            assertThrows(IOException.class, stream::read);
            assertEquals(88, source.available());
        }
    }

    @Test
    void testEncodingOutputStreamRejectsCrossingChunk() throws IOException {
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base58OutputStream stream = Base58OutputStream.builder().setOutputStream(sink)
                .setBaseNCodec(Base58.builder().setMaxEncodeLength(10).get()).get()) {
            for (int i = 0; i < 10; i++) {
                stream.write(0);
            }
            assertThrows(IOException.class, () -> stream.write(0));
            assertEquals(0, sink.size());
        }
        assertArrayEquals(new Base58().encode(new byte[10]), sink.toByteArray());
    }

    @Test
    void testEncodingStreamsAtDefaultLimit() throws IOException {
        final byte[] input = new byte[Base58.DEFAULT_MAX_ENCODE_LENGTH];
        final byte[] expected = new Base58().encode(input);
        try (Base58InputStream stream = Base58InputStream.builder().setByteArray(input).setEncode(true).get()) {
            assertArrayEquals(expected, IOUtils.toByteArray(stream));
        }
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base58OutputStream stream = new Base58OutputStream(sink)) {
            stream.write(input);
        }
        assertArrayEquals(expected, sink.toByteArray());
    }

    @Test
    void testEncodingStreamsRejectDefaultLimit() throws IOException {
        final byte[] input = new byte[Base58.DEFAULT_MAX_ENCODE_LENGTH + 1];
        try (Base58InputStream stream = Base58InputStream.builder().setByteArray(input).setEncode(true).get()) {
            assertThrows(IOException.class, stream::read);
        }
        try (Base58OutputStream stream = new Base58OutputStream(new ByteArrayOutputStream())) {
            assertThrows(IOException.class, () -> stream.write(input));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testGeometricGrowth(final boolean encode) throws IOException {
        final Base58 codec = new Base58();
        final BaseNCodec.Context context = new BaseNCodec.Context();
        final byte[] input = { '1' };
        int copied = 0;
        for (int i = 0; i < 1000; i++) {
            final byte[] previous = context.buffer;
            BaseNCodec.code(encode, codec, input, 0, 1, context);
            if (previous != null && previous != context.buffer) {
                copied += previous.length;
            }
        }
        assertTrue(copied < 2000, "Accumulation copies must grow linearly");
        assertEquals(1000, context.ibitWorkArea);
        final byte[] all = new byte[1000];
        Arrays.fill(all, (byte) '1');
        BaseNCodec.code(encode, codec, input, 0, -1, context);
        assertArrayEquals(encode ? codec.encode(all) : codec.decode(all), drain(codec, context));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testInputStreamEncodingOverflowIsTerminal(final boolean skip) throws IOException {
        final byte[] data = { 1, 2, 3 };
        final OverflowingBase58 codec = new OverflowingBase58();
        try (Base58InputStream stream = Base58InputStream.builder().setBaseNCodec(codec).setEncode(true).setByteArray(data).get()) {
            final IOException failure = skip ? assertThrows(IOException.class, () -> stream.skip(1)) : assertThrows(IOException.class, stream::read);
            assertTrue(failure.getCause() instanceof ArithmeticException);
            assertEquals(failure.getCause().getMessage(), failure.getMessage());
            assertNull(codec.eofContext.buffer);
            assertEquals(0, stream.available());
            final IOException retry = assertThrows(IOException.class, () -> stream.read(data));
            assertNotSame(failure, retry);
            assertSame(failure.getCause(), retry.getCause());
            assertSame(failure.getCause(), assertThrows(IOException.class, stream::read).getCause());
            assertSame(failure.getCause(), assertThrows(IOException.class, () -> stream.skip(1)).getCause());
            assertEquals(0, stream.read(data, 0, 0));
            assertEquals(0, stream.skip(0));
            assertArrayEquals(new byte[] { 1, 2, 3 }, data);
        }
    }

    @ParameterizedTest
    @CsvSource({ "false, 3, 1", "true, 3, 1", "false, 4, 0", "true, 4, 0", "false, 5, 2", "true, 5, 2" })
    void testInputStreamLimitFailureIsTerminal(final boolean encode, final int chunkSize, final int remaining) throws IOException {
        // A retry used to convert "2225" (middle chunk rejected), "2223" (last chunk rejected), or "45" (first chunk rejected).
        final ByteArrayInputStream source = new ByteArrayInputStream(StringUtils.getBytesUsAscii("2223345")) {
            @Override
            public synchronized int read(final byte[] bytes, final int offset, final int length) {
                assertTrue(available() > remaining, "Unexpected source read after the rejected chunk");
                return super.read(bytes, offset, Math.min(length, chunkSize));
            }
        };
        final Base58 codec = Base58.builder().setMaxEncodeLength(4).setMaxDecodeLength(4).get();
        try (Base58InputStream stream = Base58InputStream.builder().setInputStream(source).setEncode(encode).setBaseNCodec(codec).get()) {
            final IOException failure = assertThrows(IOException.class, stream::read);
            assertTrue(failure.getCause() instanceof IllegalArgumentException);
            assertEquals(0, stream.available());
            assertEquals(remaining, source.available());
            final byte[] buffer = { 1, 2, 3 };
            final IOException retry = assertThrows(IOException.class, () -> stream.read(buffer, 1, 1));
            assertEquals(failure.getMessage(), retry.getMessage());
            assertTrue(retry.getCause() instanceof IllegalArgumentException);
            assertEquals(0, stream.available());
            assertEquals(0, stream.read(buffer, buffer.length, 0));
            assertEquals(0, stream.skip(0));
            assertThrows(IndexOutOfBoundsException.class, () -> stream.read(buffer, 1, Integer.MAX_VALUE));
            assertThrows(NullPointerException.class, () -> stream.read(null, 0, 1));
            assertThrows(IOException.class, stream::read);
            assertThrows(IOException.class, () -> stream.read(buffer));
            assertThrows(IOException.class, () -> stream.skip(1));
            assertArrayEquals(new byte[] { 1, 2, 3 }, buffer);
            assertEquals(remaining, source.available());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testIrregularChunksAtLimit(final boolean encode) throws IOException {
        final Base58 codec = Base58.builder().setMaxDecodeLength(10).setMaxEncodeLength(10).get();
        final byte[] input = new byte[10];
        Arrays.fill(input, (byte) 'z');
        final byte[] expected = encode ? codec.encode(input) : codec.decode(input);
        final BaseNCodec.Context context = new BaseNCodec.Context();
        int offset = 0;
        for (final int length : new int[] { 6, 1, 1, 2 }) {
            BaseNCodec.code(encode, codec, input, offset, length, context);
            offset += length;
            assertEquals(offset, context.ibitWorkArea);
            assertTrue(context.buffer.length <= 10);
            assertEquals(0, context.pos);
        }
        final byte[] buffer = context.buffer;
        final IOException exception = assertThrows(IOException.class, () -> BaseNCodec.code(encode, codec, input, 0, 1, context));
        assertTrue(exception.getCause() instanceof IllegalArgumentException);
        assertSame(buffer, context.buffer);
        assertEquals(10, context.ibitWorkArea);
        BaseNCodec.code(encode, codec, input, 0, -1, context);
        assertArrayEquals(expected, drain(codec, context));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testOutputStreamCanContinueAfterLimitFailure(final boolean encode) throws IOException {
        final byte[] data = StringUtils.getBytesUsAscii("2225");
        final Base58 codec = Base58.builder().setMaxEncodeLength(4).setMaxDecodeLength(4).get();
        final ByteArrayOutputStream sink = new ByteArrayOutputStream();
        try (Base58OutputStream stream = Base58OutputStream.builder().setOutputStream(sink).setEncode(encode).setBaseNCodec(codec).get()) {
            stream.write(data, 0, 3);
            assertThrows(IOException.class, () -> stream.write(StringUtils.getBytesUsAscii("334")));
            stream.write(data[3]);
            assertEquals(0, sink.size());
        }
        assertArrayEquals(encode ? codec.encode(data) : codec.decode(data), sink.toByteArray());
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testOutputStreamEncodingOverflowIsTerminal(final boolean explicitEof) throws IOException {
        final IOException closeFailure = new IOException("Close failed");
        final ByteArrayOutputStream sink = new ByteArrayOutputStream() {
            @Override
            public void close() throws IOException {
                throw closeFailure;
            }

            @Override
            public void flush() {
                throw new AssertionError("A failed conversion must not flush the destination");
            }
        };
        final OverflowingBase58 codec = new OverflowingBase58();
        final Base58OutputStream stream = Base58OutputStream.builder().setBaseNCodec(codec).setOutputStream(sink).get();
        stream.write(new byte[] { 1, 2, 3 });
        final IOException failure = explicitEof ? assertThrows(IOException.class, stream::eof) : assertThrows(IOException.class, stream::close);
        assertTrue(failure.getCause() instanceof ArithmeticException);
        assertEquals(failure.getCause().getMessage(), failure.getMessage());
        assertNull(codec.eofContext.buffer);
        if (explicitEof) {
            stream.eof();
            stream.write(new byte[0]);
            assertThrows(IOException.class, () -> stream.write(1));
            final IOException retry = assertThrows(IOException.class, stream::flush);
            assertNotSame(failure, retry);
            assertSame(failure.getCause(), retry.getCause());
            assertSame(closeFailure, assertThrows(IOException.class, stream::close));
        } else {
            assertArrayEquals(new Throwable[] { closeFailure }, failure.getSuppressed());
        }
        stream.eof();
        stream.close();
        assertThrows(IOException.class, () -> stream.write(1));
        assertThrows(IOException.class, stream::flush);
        assertEquals(0, sink.size());
    }
}
