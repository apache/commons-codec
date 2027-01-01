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

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.params.provider.Arguments;

/**
 * Shared test data for {@link Base32}, {@link Base32InputStream}, and {@link Base32OutputStream}.
 */
public class Base32TestData {

    static final String STRING_FIXTURE = "Hello World";

    static final String BASE32_FIXTURE = "JBSWY3DPEBLW64TMMQ======\r\n";
//  static final String BASE32HEX_FIXTURE = "91IMOR3F41BMUSJCCG======";

    /**
     * Supplies the encoding of {@code f} with a high-bit padding byte, both alone and followed by the unpadded encoding of {@code fooba}.
     *
     * @return A fresh builder, the original byte, the padded block, and the block with trailing data.
     */
    static Stream<Arguments> highBitPaddingCases() {
        return Stream.of(0x80, 0xff).map(value -> {
            final byte pad = value.byteValue();
            final byte[] encoded = { 'M', 'Y', pad, pad, pad, pad, pad, pad };
            final byte[] withTrailingData = ArrayUtils.addAll(encoded, StringUtils.getBytesUsAscii("MZXW6YTB"));
            return Arguments.of(Named.of("0x" + Integer.toHexString(value), Base32.builder().setPadding(pad)), new byte[] { 'f' }, encoded, withTrailingData);
        });
    }

    /**
     * Supplies otherwise valid Base32 data with missing, misplaced, or incorrect line separators.
     *
     * @return The malformed input, requested line length, and expected separator.
     */
    static Stream<Arguments> invalidMultilineCases() {
        return Stream.of(
                Arguments.of(Named.of("Missing interior separator", "MZXW6YTBOI======\n"), 10, "\n"),
                Arguments.of(Named.of("Missing final separator", "MZXW6YTB\nOI======"), 10, "\n"),
                Arguments.of(Named.of("Extra separator", "MZXW6YTB\n\nOI======\n"), 10, "\n"),
                Arguments.of(Named.of("Wrong separator", "MZXW6YTB\r\nOI======\n"), 10, "\n"),
                Arguments.of(Named.of("Short nonfinal line", "JBSWY3DP!?EBLW64TM!?MQ======!?"), 16, "!?"),
                Arguments.of(Named.of("Wrong second separator byte", "JBSWY3DPEBLW64TM!!MQ======!?"), 16, "!?"),
                Arguments.of(Named.of("Incomplete final separator", "JBSWY3DPEBLW64TM!?MQ======!"), 16, "!?"));
    }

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

    /**
     * Supplies exact multiline encodings with full and partial final lines, including line lengths rounded down to a multiple of eight.
     *
     * @return The plain text, encoded text, requested line length, and separator. A null separator selects CRLF.
     */
    static Stream<Arguments> multilineCases() {
        return Stream.of(
                Arguments.of("0123456789", "GAYTEMZU\r\nGU3DOOBZ\r\n", 8, "\r\n"),
                Arguments.of("foobar", "MZXW6YTB\nOI======\n", 10, "\n"),
                Arguments.of(STRING_FIXTURE, "JBSWY3DP\r\nEBLW64TM\r\nMQ======\r\n", 8, null),
                Arguments.of(STRING_FIXTURE, "JBSWY3DPEBLW64TM!?MQ======!?", 16, "!?"),
                Arguments.of("abcdefghijklmno", "MFRGGZDFMZTWQ2LK!?NNWG23TP!?", 17, "!?"));
    }

    /**
     * Builds a strict codec with the line settings from a multiline test case.
     *
     * @param lineLength The requested line length.
     * @param separator The line separator, or null for CRLF.
     * @return The configured codec.
     */
    static Base32 strictCodec(final int lineLength, final String separator) {
        return Base32.builder().setLineLength(lineLength).setLineSeparator(StringUtils.getBytesUsAscii(separator)).setDecodingPolicy(CodecPolicy.STRICT).get();
    }
}
