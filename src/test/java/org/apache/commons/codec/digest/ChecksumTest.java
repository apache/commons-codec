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

package org.apache.commons.codec.digest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import java.util.zip.Checksum;

import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests array bounds and incremental updates across the {@link Checksum} implementations.
 */
class ChecksumTest {

    private static final byte[] DATA = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.US_ASCII);

    private static void assertRejectedUpdate(final Checksum checksum, final int offset, final int length) {
        final long before = checksum.getValue();
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> checksum.update(DATA, offset, length));
        assertEquals(before, checksum.getValue());
    }

    static Stream<Named<Checksum>> checksums() {
        return Stream.of(Crc16.arc(), new PureJavaCrc32(), new PureJavaCrc32C(), new XXHash32())
                .map(checksum -> Named.of(checksum.getClass().getSimpleName(), checksum));
    }

    @Test
    void testCrc16AndPureJavaCrc32ValidateNonPositiveLengths() {
        for (final Checksum checksum : new Checksum[] { Crc16.arc(), new PureJavaCrc32() }) {
            assertRejectedUpdate(checksum, 0, -1);
            assertRejectedUpdate(checksum, 0, Integer.MIN_VALUE);
            assertRejectedUpdate(checksum, DATA.length + 1, 0);
            assertThrows(NullPointerException.class, () -> checksum.update(null, 0, 0));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("checksums")
    void testUpdateInvalidRangePreservesState(final Checksum checksum) {
        checksum.update(DATA, 0, 3);
        final long before = checksum.getValue();
        assertThrows(NullPointerException.class, () -> checksum.update(null, 0, 1));
        assertEquals(before, checksum.getValue());
        assertRejectedUpdate(checksum, -1, 1);
        assertRejectedUpdate(checksum, 1, DATA.length);
        assertRejectedUpdate(checksum, DATA.length, 1);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("checksums")
    void testUpdateOffsetPlusLengthOverflow(final Checksum checksum) {
        // Offset 17 makes both the end index and the block limit in XXHash32 negative when the end index overflows.
        assertRejectedUpdate(checksum, 17, Integer.MAX_VALUE);
        checksum.update(DATA, 0, 3);
        assertRejectedUpdate(checksum, 17, Integer.MAX_VALUE);
        assertRejectedUpdate(checksum, Integer.MAX_VALUE, 1);
        checksum.update(DATA, 3, DATA.length - 3);
        final long actual = checksum.getValue();
        checksum.reset();
        checksum.update(DATA, 0, DATA.length);
        assertEquals(checksum.getValue(), actual);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("checksums")
    void testUpdateValidBoundaries(final Checksum checksum) {
        checksum.update(DATA, 0, 1);
        final long before = checksum.getValue();
        checksum.update(DATA, DATA.length, 0);
        checksum.update(new byte[0], 0, 0);
        assertEquals(before, checksum.getValue());
        checksum.update(DATA, 1, DATA.length - 1);
        final long actual = checksum.getValue();
        checksum.reset();
        for (final byte value : DATA) {
            checksum.update(value);
        }
        assertEquals(checksum.getValue(), actual);
    }

    @Test
    void testXXHash32IgnoresNonPositiveLengths() {
        final XXHash32 checksum = new XXHash32();
        checksum.update(DATA, 0, 3);
        final long before = checksum.getValue();
        checksum.update(null, -1, 0);
        checksum.update(null, -1, -1);
        assertEquals(before, checksum.getValue());
    }
}
