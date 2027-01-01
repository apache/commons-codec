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

    /** Standard Base32 digits in order of their five-bit values. */
    static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    static final String STRING_FIXTURE = "Hello World";

    static final String BASE32_FIXTURE = "JBSWY3DPEBLW64TMMQ======\r\n";
//  static final String BASE32HEX_FIXTURE = "91IMOR3F41BMUSJCCG======";

    /**
     * Varies the final digit of a partial block, keeping only cases with nonzero discarded bits.
     *
     * @param cases The cases to populate.
     * @param prefix The digits before the final digit.
     * @param discardedBits The number of low bits to discard from the final digit.
     * @param decodedWithA The expected bytes when the final digit is {@code A} (zero).
     */
    private static void addInvalidTrailingBits(final Stream.Builder<Arguments> cases, final String prefix, final int discardedBits, final byte[] decodedWithA) {
        final int mask = (1 << discardedBits) - 1;
        final String padding = "========".substring(prefix.length() + 1);
        for (int digit = 0; digit < BASE32_ALPHABET.length(); digit++) {
            if ((digit & mask) != 0) {
                final String encoded = prefix + BASE32_ALPHABET.charAt(digit);
                final byte[] expected = decodedWithA.clone();
                expected[expected.length - 1] |= digit >> discardedBits;
                cases.add(Arguments.of(encoded, expected));
                cases.add(Arguments.of(encoded + padding, expected));
            }
        }
    }

    /**
     * Supplies custom alphabets that replace {@code M} with {@code =}, whitespace, or lowercase {@code a}.
     *
     * @return The codec under each decoding policy, the original bytes, and their expected encoding.
     */
    static Stream<Arguments> customAlphabetDigitCases() {
        final Stream.Builder<Arguments> cases = Stream.builder();
        for (final CodecPolicy policy : CodecPolicy.values()) {
            // The encoding of 'f' starts with the replacement digit. Use '%' for padding so '=' can be a digit.
            for (final char digit : new char[] { '=', ' ', '\t', '\r', '\n' }) {
                final byte[] alphabet = StringUtils.getBytesUsAscii(BASE32_ALPHABET.replace('M', digit));
                final Base32 codec = Base32.builder().setEncodeTable(alphabet).setPadding((byte) '%').setDecodingPolicy(policy).get();
                final byte[] encoded = StringUtils.getBytesUsAscii(digit + "Y%%%%%%");
                cases.add(Arguments.of(Named.of(policy + ", digit=0x" + Integer.toHexString(digit), codec), new byte[] { 'f' }, encoded));
            }
            // 'A' and 'a' represent 0 and 12. Check all four pairs in a padded block and both ends of a full block.
            final byte[] alphabet = StringUtils.getBytesUsAscii(BASE32_ALPHABET.replace('M', 'a'));
            final Base32 mixedCase = Base32.builder().setEncodeTable(alphabet).setDecodingPolicy(policy).get();
            cases.add(Arguments.of(Named.of(policy + ", AA", mixedCase), new byte[] { 0x00 }, StringUtils.getBytesUsAscii("AA======")));
            cases.add(Arguments.of(Named.of(policy + ", Aa", mixedCase), new byte[] { 0x03 }, StringUtils.getBytesUsAscii("Aa======")));
            cases.add(Arguments.of(Named.of(policy + ", aA", mixedCase), new byte[] { 0x60 }, StringUtils.getBytesUsAscii("aA======")));
            cases.add(Arguments.of(Named.of(policy + ", aa", mixedCase), new byte[] { 0x63 }, StringUtils.getBytesUsAscii("aa======")));
            cases.add(Arguments.of(Named.of(policy + ", full block", mixedCase), new byte[] { 0x60, 0, 0, 0, 0x0c }, StringUtils.getBytesUsAscii("aAAAAAAa")));
        }
        return cases.build();
    }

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
     * Supplies canonical encodings with high-bit alphabet digits or line separators and a noncanonical variant of each.
     *
     * @return The strict codec, decoded bytes, canonical encoding, and input that strict decoding must reject.
     */
    static Stream<Arguments> highBitStrictDecodingCases() {
        // The byte 0xf8 encodes as digits 31 and 0. Keep '7' as a decoding alias for digit 31.
        final byte[] alphabet = StringUtils.getBytesUsAscii(BASE32_ALPHABET);
        alphabet[0] = (byte) 0x80;
        alphabet[31] = (byte) 0xff;
        final Base32.Builder builder = Base32.builder().setEncodeTable(alphabet).setDecodingPolicy(CodecPolicy.STRICT);
        final byte[] decodeTable = builder.getDecodeTable().clone();
        decodeTable['7'] = 31;
        final Base32 custom = builder.setDecodeTable(decodeTable).get();
        final byte[] encoded = { (byte) 0xff, (byte) 0x80, '=', '=', '=', '=', '=', '=' };
        final byte[] withAlias = encoded.clone();
        withAlias[0] = '7';

        // The short final line requires recognizing the separator before reaching the configured line length.
        final byte[] separator = { (byte) 0x80, (byte) 0xff };
        final Base32 chunked = Base32.builder().setLineLength(16).setLineSeparator(separator).setDecodingPolicy(CodecPolicy.STRICT).get();
        final byte[] firstLine = ArrayUtils.addAll(StringUtils.getBytesUsAscii("JBSWY3DPEBLW64TM"), separator);
        final byte[] lastLine = ArrayUtils.addAll(StringUtils.getBytesUsAscii("MQ======"), separator);
        final byte[] multiline = ArrayUtils.addAll(firstLine, lastLine);
        final byte[] wrongSeparator = multiline.clone();
        wrongSeparator[wrongSeparator.length - 1] = 0x7f;
        return Stream.of(
                Arguments.of(Named.of("High-bit alphabet", custom), new byte[] { (byte) 0xf8 }, encoded, withAlias),
                Arguments.of(Named.of("High-bit line separator", chunked), StringUtils.getBytesUsAscii(STRING_FIXTURE), multiline, wrongSeparator));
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
     * Supplies every invalid final digit for blocks of two, four, five, and seven digits, terminated by padding or EOF.
     *
     * @return The encoded input and the exact bytes retained by lenient decoding.
     */
    static Stream<Arguments> invalidTrailingBitsCases() {
        final Stream.Builder<Arguments> cases = Stream.builder();
        addInvalidTrailingBits(cases, "M", 2, new byte[] { 0x60 });
        addInvalidTrailingBits(cases, "MZX", 4, new byte[] { 'f', 'n' });
        addInvalidTrailingBits(cases, "MZXW", 1, new byte[] { 'f', 'o', 0x60 });
        addInvalidTrailingBits(cases, "MZXW6Y", 3, new byte[] { 'f', 'o', 'o', 0x60 });
        cases.add(Arguments.of("AB======", new byte[] { 0 }));
        cases.add(Arguments.of("77======", new byte[] { (byte) 0xff }));
        cases.add(Arguments.of("MZXW6YTBOC", StringUtils.getBytesUsAscii("foobap")));
        cases.add(Arguments.of("MZXW6YTBOC======", StringUtils.getBytesUsAscii("foobap")));
        return cases.build();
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
     * Supplies both directions for the stream constructors without line settings.
     *
     * @return The encode flag, input bytes, and expected output bytes.
     */
    static Stream<Arguments> streamConstructorCases() {
        final byte[] plain = StringUtils.getBytesUsAscii("foobar");
        final byte[] encoded = StringUtils.getBytesUsAscii("MZXW6YTBOI======");
        return Stream.of(Arguments.of(true, plain, encoded), Arguments.of(false, encoded, plain));
    }

    /**
     * Supplies both directions for the stream constructors with a line length rounded down to eight.
     * A null separator selects CRLF and an empty separator disables chunking.
     *
     * @return The encode flag, requested line length, separator, input bytes, and expected output bytes.
     */
    static Stream<Arguments> streamConstructorLineCases() {
        final byte[] plain = StringUtils.getBytesUsAscii("foobar");
        final byte[] separator = StringUtils.getBytesUsAscii("!?");
        final byte[] custom = StringUtils.getBytesUsAscii("MZXW6YTB!?OI======!?");
        final byte[] crlf = StringUtils.getBytesUsAscii("MZXW6YTB\r\nOI======\r\n");
        final byte[] unchunked = StringUtils.getBytesUsAscii("MZXW6YTBOI======");
        return Stream.of(
                Arguments.of(true, 10, separator, plain, custom),
                Arguments.of(false, 10, separator, custom, plain),
                Arguments.of(true, 10, null, plain, crlf),
                Arguments.of(false, 10, null, crlf, plain),
                Arguments.of(true, 10, ArrayUtils.EMPTY_BYTE_ARRAY, plain, unchunked),
                Arguments.of(false, 10, ArrayUtils.EMPTY_BYTE_ARRAY, unchunked, plain));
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
