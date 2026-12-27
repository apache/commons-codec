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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.ByteBuffer;
import java.util.stream.Stream;

import org.apache.commons.codec.DecoderException;
import org.apache.commons.codec.EncoderException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests array ranges and buffer limits in {@link Hex}.
 */
class HexBoundsTest {

    private static final byte[] DATA = { 0, (byte) 0xab, (byte) 0xcd };

    static Stream<Arguments> invalidInputRanges() {
        return Stream.of(Arguments.of(Integer.MIN_VALUE, 1), Arguments.of(-1, 0), Arguments.of(-1, 1), Arguments.of(0, -1), Arguments.of(0, Integer.MIN_VALUE),
                Arguments.of(DATA.length + 1, 0), Arguments.of(DATA.length, 1), Arguments.of(1, DATA.length),
                Arguments.of(Integer.MAX_VALUE, 1), Arguments.of(1, Integer.MAX_VALUE), Arguments.of(0, 1 << 30));
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MIN_VALUE, -1, 4, Integer.MAX_VALUE })
    void testDecodeHexEmptyInvalidOffset(final int offset) {
        final byte[] out = { 1, 2, 3 };
        assertThrows(DecoderException.class, () -> Hex.decodeHex(new char[0], out, offset));
        assertArrayEquals(new byte[] { 1, 2, 3 }, out);
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MIN_VALUE, -1, 2, 3, 4, Integer.MAX_VALUE })
    void testDecodeHexInvalidOutputRange(final int offset) {
        final byte[] out = { 1, 2, 3 };
        assertThrows(DecoderException.class, () -> Hex.decodeHex("abcd".toCharArray(), out, offset));
        assertArrayEquals(new byte[] { 1, 2, 3 }, out);
    }

    @Test
    void testEmptyRangesAtEnd() throws DecoderException {
        final char[] out = { 'x' };
        assertArrayEquals(new char[0], Hex.encodeHex(DATA, DATA.length, 0, true));
        Hex.encodeHex(DATA, DATA.length, 0, true, out, out.length);
        assertArrayEquals(new char[] { 'x' }, out);
        final byte[] decoded = { 1 };
        assertEquals(0, Hex.decodeHex(new char[0], decoded, decoded.length));
        assertArrayEquals(new byte[] { 1 }, decoded);
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void testEncodeByteBufferAsObject(final boolean direct) throws EncoderException {
        final ByteBuffer buffer = direct ? ByteBuffer.allocateDirect(4) : ByteBuffer.allocate(4);
        buffer.put(DATA);
        buffer.flip();
        buffer.position(1);
        assertArrayEquals("abcd".toCharArray(), (char[]) new Hex().encode((Object) buffer));
        assertEquals(DATA.length, buffer.position());
        assertEquals(0, buffer.remaining());
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, Integer.MAX_VALUE / 2 })
    void testEncodedLength(final int length) {
        assertEquals(2L * length, Hex.getEncodedLength(length));
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MIN_VALUE, -1, 1 << 30, Integer.MAX_VALUE })
    void testEncodedLengthOutOfRange(final int length) {
        assertThrows(IllegalArgumentException.class, () -> Hex.getEncodedLength(length));
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MIN_VALUE, -1, 6, Integer.MAX_VALUE })
    void testEncodeHexEmptyInvalidOutputOffset(final int offset) {
        final char[] out = "-----".toCharArray();
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> Hex.encodeHex(DATA, DATA.length, 0, true, out, offset));
        assertArrayEquals("-----".toCharArray(), out);
    }

    @ParameterizedTest
    @MethodSource("invalidInputRanges")
    void testEncodeHexInvalidInputRange(final int offset, final int length) {
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> Hex.encodeHex(DATA, offset, length, true));
    }

    @ParameterizedTest
    @MethodSource("invalidInputRanges")
    void testEncodeHexInvalidInputRangeToOutput(final int offset, final int length) {
        final char[] out = "------".toCharArray();
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> Hex.encodeHex(DATA, offset, length, false, out, 0));
        assertArrayEquals("------".toCharArray(), out);
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MIN_VALUE, -1, 2, 5, 6, Integer.MAX_VALUE })
    void testEncodeHexInvalidOutputRange(final int offset) {
        final char[] out = "-----".toCharArray();
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> Hex.encodeHex(DATA, 1, 2, true, out, offset));
        assertArrayEquals("-----".toCharArray(), out);
    }

    @Test
    void testEncodeHexOversizedInput() {
        // Reuse one array for all overloads. Leave room for a copy if validation regresses.
        final int length = 1 << 30;
        assumeTrue(BaseNCodecTest.getPresumableFreeMemory() > 2L * length, "Not enough free memory for the test");
        final byte[] data = new byte[length + 1];
        assertThrows(IllegalArgumentException.class, () -> Hex.encodeHex(data));
        assertThrows(IllegalArgumentException.class, () -> Hex.encodeHex(data, 1, length, true));
        assertThrows(IllegalArgumentException.class, () -> Hex.encodeHex(data, 1, length, true, new char[0], 0));
        assertArrayEquals("00".toCharArray(), Hex.encodeHex(data, length, 1, true));

        // A read-only buffer would have to be copied if the encoder read it before checking the length.
        final ByteBuffer buffer = ByteBuffer.wrap(data, 1, length).asReadOnlyBuffer();
        assertThrows(IllegalArgumentException.class, () -> Hex.encodeHex(buffer));
        assertEquals(1, buffer.position());
        assertThrows(IllegalArgumentException.class, () -> new Hex().encode((Object) buffer));
        assertEquals(1, buffer.position());
    }

    @ParameterizedTest
    @ValueSource(booleans = { true, false })
    void testExactFitWithOffsets(final boolean lowerCase) throws DecoderException {
        final String expected = lowerCase ? "abcd" : "ABCD";
        assertArrayEquals(expected.toCharArray(), Hex.encodeHex(DATA, 1, 2, lowerCase));
        final char[] out = "-----".toCharArray();
        Hex.encodeHex(DATA, 1, 2, lowerCase, out, 1);
        assertArrayEquals(("-" + expected).toCharArray(), out);
        final byte[] decoded = { 1, 2, 3 };
        assertEquals(2, Hex.decodeHex(expected.toCharArray(), decoded, 1));
        assertArrayEquals(new byte[] { 1, (byte) 0xab, (byte) 0xcd }, decoded);
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1 })
    void testNullArrays(final int length) {
        assertThrows(NullPointerException.class, () -> Hex.encodeHex(null, 0, length, true));
        assertThrows(NullPointerException.class, () -> Hex.encodeHex(null, 0, length, true, new char[2], 0));
        assertThrows(NullPointerException.class, () -> Hex.encodeHex(DATA, 0, length, true, null, 0));
        assertThrows(NullPointerException.class, () -> Hex.decodeHex(new char[2 * length], null, 0));
    }
}
