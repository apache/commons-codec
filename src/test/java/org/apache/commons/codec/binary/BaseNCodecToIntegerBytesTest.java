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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link BaseNCodec#toUnsignedBytes(BigInteger)}.
 */
class BaseNCodecToIntegerBytesTest {

    @ParameterizedTest
    @CsvSource({
            "0, ''",
            "0000, ''",
            "1, 01",
            "100, 64",
            "126, 7e",
            "127, 7f",
            "128, 80",
            "255, ff",
            "256, 0100",
            "32767, 7fff",
            "32768, 8000",
            "65535, ffff",
            "65536, 010000",
            "65537, 010001",
            "2147483647, 7fffffff",
            "2147483648, 80000000",
            "9223372036854775807, 7fffffffffffffff",
            "9223372036854775808, 8000000000000000",
            "18446744073709551616, 010000000000000000",
            "123456789012345678901234567890, 018ee90ff6c373e0ee4e3f0ad2",
            "1234567890123456789012345678901234567890, 03a0c92075c0dbf3b8acbc5f96ce3f0ad2",
            "12345678901234567890123456789012345678901234567890, 08727f6369aaf83ca15026747af8c7f196ce3f0ad2"
    })
    void testToUnsignedBytes(final BigInteger value, final String expectedHex) {
        final byte[] bytes = BaseNCodec.toUnsignedBytes(value);
        assertEquals(expectedHex, Hex.encodeHexString(bytes));
        assertEquals(value, new BigInteger(1, bytes));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "-1", "-127", "-128", "-129", "-255", "-256", "-2147483648",
            "-999999999999999999", "-9223372036854775808", "-1234567890123456789012345678901234567890"
    })
    void testToUnsignedBytesNegative(final BigInteger value) {
        assertThrows(IllegalArgumentException.class, () -> BaseNCodec.toUnsignedBytes(value));
    }

    @Test
    void testToUnsignedBytesNull() {
        assertThrows(NullPointerException.class, () -> BaseNCodec.toUnsignedBytes(null));
    }
}
