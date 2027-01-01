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

import java.util.stream.Stream;

import org.junit.jupiter.params.provider.Arguments;

/**
 * Shared test data for {@link Base32}, {@link Base32InputStream}, and {@link Base32OutputStream}.
 */
public class Base32TestData {

    static final String STRING_FIXTURE = "Hello World";

    static final String BASE32_FIXTURE = "JBSWY3DPEBLW64TMMQ======\r\n";
//  static final String BASE32HEX_FIXTURE = "91IMOR3F41BMUSJCCG======";

    /**
     * Supplies final blocks of one, three, or six digits before padding or EOF, with and without a preceding complete block.
     * Lenient decoding retains zero, one, or three complete bytes from these blocks, respectively. Strict decoding rejects all three lengths.
     *
     * @return The encoded input, expected lenient output, and a fresh builder for each case.
     */
    static Stream<Arguments> invalidTrailingDigitCountCases() {
        return Stream.of(
                Arguments.of("A", "", Base32.builder()),
                Arguments.of("7=======", "", Base32.builder()),
                Arguments.of("MZXW6YTBA", "fooba", Base32.builder()),
                Arguments.of("MZXW6YTB7=======", "fooba", Base32.builder()),
                Arguments.of("MZX", "f", Base32.builder()),
                Arguments.of("MZX=====", "f", Base32.builder()),
                Arguments.of("MZXW6YTBMZX", "foobaf", Base32.builder()),
                Arguments.of("MZXW6YTBMZX=====", "foobaf", Base32.builder()),
                Arguments.of("MZXW6Y", "foo", Base32.builder()),
                Arguments.of("MZXW6Y==", "foo", Base32.builder()),
                Arguments.of("MZXW6YTBMZXW6Y", "foobafoo", Base32.builder()),
                Arguments.of("MZXW6YTBMZXW6Y==", "foobafoo", Base32.builder()),
                Arguments.of("0=======", "", Base32.builder().setHexEncodeTable(true)),
                Arguments.of("CPNMUOJ1V", "fooba", Base32.builder().setHexEncodeTable(true)),
                Arguments.of("MZXW6YTB!%%%%%%%", "fooba", Base32.builder().setEncodeTable(StringUtils.getBytesUsAscii("!BCDEFGHIJKLMNOPQRSTUVWXYZ234567"))
                        .setPadding((byte) '%')));
    }
}
