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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.codec.DecoderException;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link Base32}.
 */
class Base32Test {

    private static final Charset CHARSET_UTF8 = StandardCharsets.UTF_8;

    /** RFC 4648. */
    // @formatter:off
    private static final String [][] BASE32_TEST_CASES = {
        { ""       , "" },
        { "f"      , "MY======" },
        { "fo"     , "MZXQ====" },
        { "foo"    , "MZXW6===" },
        { "foob"   , "MZXW6YQ=" },
        { "fooba"  , "MZXW6YTB" },
        { "foobar" , "MZXW6YTBOI======" }
    };
    // @formatter:on

    /**
     * Example test cases with valid characters but impossible combinations of
     * trailing characters (i.e. cannot be created during encoding).
     */
    // @formatter:off
    static final String[] BASE32_IMPOSSIBLE_CASES = {
        "MC======",
        "MZXE====",
        "MZXWB===",
        "MZXW6YB=",
        "MZXW6YTBOC======",
        "AB======"
        };
    // @formatter:on

    // @formatter:off
    private static final String[] BASE32_IMPOSSIBLE_CASES_CHUNKED = {
        "M2======\r\n",
        "MZXE====\r\n",
        "MZXWB===\r\n",
        "MZXW6Y2=\r\n",
        "MZXW6YTBO2======\r\n"
    };
    // @formatter:on

    // @formatter:off
    private static final String[] BASE32HEX_IMPOSSIBLE_CASES = {
        "C2======",
        "CPN4====",
        "CPNM1===",
        "CPNMUO1=",
        "CPNMUOJ1E2======"
    };
    // @formatter:on

    /**
     * Copy of the standard base-32 encoding table. Used to test decoding the final
     * character of encoded bytes.
     */
    private static final byte[] ENCODE_TABLE = StringUtils.getBytesUsAscii(Base32TestData.BASE32_ALPHABET);

    private static final Object[][] BASE32_BINARY_TEST_CASES;

    static {
        final Hex hex = new Hex();
        try {
            BASE32_BINARY_TEST_CASES = new Object[][] {
                    new Object[] { hex.decode("623a01735836e9a126e12fbf95e013ee6892997c"),
                                   "MI5AC42YG3U2CJXBF67ZLYAT5ZUJFGL4" },
                    new Object[] { hex.decode("623a01735836e9a126e12fbf95e013ee6892997c"),
                                   "mi5ac42yg3u2cjxbf67zlyat5zujfgl4" },
                    new Object[] { hex.decode("739ce42108"),
                                   "OOOOIIII" }
            };
        } catch (final DecoderException de) {
            throw new AssertionError(":(", de);
        }
    }

    private static final String BASE32HEX_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUV";

    // @formatter:off
    private static final String [][] BASE32HEX_TEST_CASES = { // RFC 4648
        { ""       , "" },
        { "f"      , "CO======" },
        { "fo"     , "CPNG====" },
        { "foo"    , "CPNMU===" },
        { "foob"   , "CPNMUOG=" },
        { "fooba"  , "CPNMUOJ1" },
        { "foobar" , "CPNMUOJ1E8======" }
    };
    // @formatter:on

    // @formatter:off
    private static final String [][] BASE32_TEST_CASES_CHUNKED = { //Chunked
        { ""       , "" },
        { "f"      , "MY======\r\n" },
        { "fo"     , "MZXQ====\r\n" },
        { "foo"    , "MZXW6===\r\n" },
        { "foob"   , "MZXW6YQ=\r\n" },
        { "fooba"  , "MZXW6YTB\r\n" },
        { "foobar" , "MZXW6YTBOI======\r\n" }
    };
    // @formatter:on

    // @formatter:off
    private static final String [][] BASE32_PAD_TEST_CASES = { // RFC 4648
        { ""       , "" },
        { "f"      , "MY%%%%%%" },
        { "fo"     , "MZXQ%%%%" },
        { "foo"    , "MZXW6%%%" },
        { "foob"   , "MZXW6YQ%" },
        { "fooba"  , "MZXW6YTB" },
        { "foobar" , "MZXW6YTBOI%%%%%%" }
    };
    // @formatter:on

    /**
     * Checks both encoding and decoding against the expected alphabet.
     *
     * @param codec The codec under test.
     * @param samples The plain text and encoded text pairs for the alphabet.
     */
    private static void assertAlphabet(final Base32 codec, final String[][] samples) {
        for (final String[] sample : samples) {
            final byte[] data = sample[0].getBytes(CHARSET_UTF8);
            assertEquals(sample[1], codec.encodeToString(data));
            assertArrayEquals(data, codec.decode(sample[1]));
        }
    }

    /**
     * Test Base32 decoding of the final trailing bits. Trailing encoded bytes
     * cannot fit exactly into 5-bit characters so the last character has a limited
     * alphabet where the final bits are zero. This asserts that illegal final
     * characters throw an exception when decoding.
     *
     * @param nbits The number of trailing bits (must be a factor of 5 and {@code <40})
     */
    private static void assertBase32DecodingOfTrailingBits(final int nbits) {
        // Requires strict decoding
        final Base32 codec = Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        assertTrue(codec.isStrictDecoding());
        assertEquals(CodecPolicy.STRICT, codec.getCodecPolicy());
        // A lenient decoder should not re-encode to the same bytes
        final Base32 defaultCodec = new Base32();
        assertFalse(defaultCodec.isStrictDecoding());
        assertEquals(CodecPolicy.LENIENT, defaultCodec.getCodecPolicy());

        // Create the encoded bytes. The first characters must be valid so fill with 'zero'
        // then pad to the block size.
        final int length = nbits / 5;
        final byte[] encoded = new byte[8];
        Arrays.fill(encoded, 0, length, ENCODE_TABLE[0]);
        Arrays.fill(encoded, length, encoded.length, (byte) '=');
        // Compute how many bits would be discarded from 8-bit bytes
        final int discard = nbits % 8;
        final int emptyBitsMask = (1 << discard) - 1;
        // Special case when an impossible number of trailing characters
        final boolean invalid = length == 1 || length == 3 || length == 6;
        // Enumerate all 32 possible final characters in the last position
        final int last = length - 1;
        for (int i = 0; i < 32; i++) {
            encoded[last] = ENCODE_TABLE[i];
            // If the lower bits are set we expect an exception. This is not a valid
            // final character.
            if (invalid || (i & emptyBitsMask) != 0) {
                assertThrows(IllegalArgumentException.class, () -> codec.decode(encoded), "Final base-32 digit should not be allowed");
                // The default lenient mode should decode this
                final byte[] decoded = defaultCodec.decode(encoded);
                assertEquals(nbits / Byte.SIZE, decoded.length, "Lenient decoding must emit only complete bytes");
                // Re-encoding should not match the original array as it was invalid
                assertFalse(Arrays.equals(encoded, defaultCodec.encode(decoded)));
            } else {
                // Otherwise this should decode
                final byte[] decoded = codec.decode(encoded);
                // Compute the bits that were encoded. This should match the final decoded byte.
                final int bitsEncoded = i >> discard;
                assertEquals(bitsEncoded, decoded[decoded.length - 1], "Invalid decoding of last character");
                // Re-encoding should match the original array (requires the same padding character)
                assertArrayEquals(encoded, codec.encode(decoded));
            }
        }
    }

    /**
     * Checks that reselecting the current alphabet replaces a custom decode table and leaves the previously built codec unchanged.
     *
     * @param policy The decoding policy.
     * @param useHex Whether to select Base32 Hex.
     * @param setter The alphabet setter to exercise.
     */
    private static void assertReselectAlphabet(final CodecPolicy policy, final boolean useHex, final BiConsumer<Base32.Builder, Boolean> setter) {
        final Base32.Builder builder = Base32.builder().setDecodingPolicy(policy);
        setter.accept(builder, useHex);
        final String lowercase = useHex ? "co======" : "my======";
        final byte alias = (byte) lowercase.charAt(0);
        final byte[] custom = builder.getDecodeTable().clone();
        custom['!'] = 0;
        custom[alias] = -1;
        final Base32 previous = builder.setDecodeTable(custom).get();
        setter.accept(builder, useHex);
        final Base32 reset = builder.get();
        assertTrue(previous.isInAlphabet((byte) '!'));
        assertFalse(previous.isInAlphabet(alias));
        assertFalse(reset.isInAlphabet((byte) '!'));
        assertTrue(reset.isInAlphabet(alias));
        assertAlphabet(reset, useHex ? BASE32HEX_TEST_CASES : BASE32_TEST_CASES);
        if (policy == CodecPolicy.STRICT) {
            assertThrows(IllegalArgumentException.class, () -> reset.decode(lowercase));
        } else {
            assertArrayEquals(new byte[] { 'f' }, reset.decode(lowercase));
        }
    }

    /**
     * Supplies Base32 constructors for an input that encodes to 32 digits followed by a padded block.
     *
     * @return The codec, expected line separator, and exact encoding of {@code 0123456789abcdefghijk}.
     */
    static Stream<Arguments> constructorCases() {
        final String first = "GAYTEMZUGU3DOOBZMFRGGZDFMZTWQ2LK";
        final String last = "NM======";
        final String unchunked = first + last;
        final String mixed = " $\n\r\t";
        return Stream.of(
                Arguments.of(Named.of("default", new Base32()), null, unchunked),
                Arguments.of(Named.of("negative length", new Base32(-1)), null, unchunked),
                Arguments.of(Named.of("negative length, empty separator", new Base32(-1, new byte[0])), null, unchunked),
                // Base32 skips separator validation when the requested line length is negative.
                Arguments.of(Named.of("negative length, alphabet digit", new Base32(-1, new byte[] { 'A' })), null, unchunked),
                Arguments.of(Named.of("null separator", new Base32(32, null)), "", unchunked),
                Arguments.of(Named.of("empty separator", new Base32(32, new byte[0])), "", unchunked),
                Arguments.of(Named.of("rounded length, default CRLF", new Base32(34)), "\r\n", first + "\r\n" + last + "\r\n"),
                Arguments.of(Named.of("single-byte separator", new Base32(32, new byte[] { '$' })), "$", first + "$" + last + "$"),
                Arguments.of(Named.of("mixed separator", new Base32(32, StringUtils.getBytesUsAscii(mixed))), mixed, first + mixed + last + mixed),
                Arguments.of(Named.of("custom padding", new Base32(32, new byte[] { '\n' }, false, (byte) '%')), "\n", first + "\nNM%%%%%%\n"));
    }

    /**
     * Supplies invalid encoding tables under both decoding policies.
     *
     * @return The decoding policy and invalid encoding table.
     */
    static Stream<Arguments> invalidEncodeTableCases() {
        final Stream.Builder<Arguments> cases = Stream.builder();
        for (final CodecPolicy policy : CodecPolicy.values()) {
            final byte[] duplicate = ENCODE_TABLE.clone();
            duplicate[duplicate.length - 1] = duplicate[0];
            cases.add(Arguments.of(policy, Named.of("empty", new byte[0])));
            cases.add(Arguments.of(policy, Named.of("too short", Arrays.copyOf(ENCODE_TABLE, ENCODE_TABLE.length - 1))));
            cases.add(Arguments.of(policy, Named.of("too long", ArrayUtils.add(ENCODE_TABLE, (byte) '8'))));
            cases.add(Arguments.of(policy, Named.of("duplicate digit", duplicate)));
        }
        return cases.build();
    }

    /**
     * Supplies all 32 digits of each built-in alphabet under both decoding policies.
     *
     * @return The decoding policy, Hex selection, canonical digit, and five-bit value.
     */
    static Stream<Arguments> lowercaseDigitCases() {
        final Stream.Builder<Arguments> cases = Stream.builder();
        for (final CodecPolicy policy : CodecPolicy.values()) {
            for (int value = 0; value < 32; value++) {
                cases.add(Arguments.of(policy, false, Base32TestData.BASE32_ALPHABET.charAt(value), value));
                cases.add(Arguments.of(policy, true, BASE32HEX_ALPHABET.charAt(value), value));
            }
        }
        return cases.build();
    }

    static IntStream rangeProvider() {
        return IntStream.range(0, 21);
    }

    @Test
    void testBase32AtBufferEnd() {
        testBase32InBuffer(100, 0);
    }

    @Test
    void testBase32AtBufferMiddle() {
        testBase32InBuffer(100, 100);
    }

    @Test
    void testBase32AtBufferStart() {
        testBase32InBuffer(0, 100);
    }

    @Test
    void testBase32BinarySamples() {
        final Base32 codec = new Base32();
        for (final Object[] element : BASE32_BINARY_TEST_CASES) {
            final String expected = (String) element[1];
            assertEquals(expected.toUpperCase(Locale.ROOT), codec.encodeAsString((byte[]) element[0]));
        }
    }

    @Test
    void testBase32BinarySamplesReverse() throws Exception {
        final Base32 codec = new Base32();
        for (final Object[] element : BASE32_BINARY_TEST_CASES) {
            assertArrayEquals((byte[]) element[0], codec.decode((String) element[1]));
        }
    }

    @Test
    void testBase32Chunked() throws Exception {
        final Base32 codec = new Base32(20);
        for (final String[] element : BASE32_TEST_CASES_CHUNKED) {
            assertEquals(element[1], codec.encodeAsString(element[0].getBytes(CHARSET_UTF8)));
        }
    }

    @Test
    void testBase32DecodingOfTrailing10Bits() {
        assertBase32DecodingOfTrailingBits(10);
    }

    @Test
    void testBase32DecodingOfTrailing15Bits() {
        assertBase32DecodingOfTrailingBits(15);
    }

    @Test
    void testBase32DecodingOfTrailing20Bits() {
        assertBase32DecodingOfTrailingBits(20);
    }

    @Test
    void testBase32DecodingOfTrailing25Bits() {
        assertBase32DecodingOfTrailingBits(25);
    }

    @Test
    void testBase32DecodingOfTrailing30Bits() {
        assertBase32DecodingOfTrailingBits(30);
    }

    @Test
    void testBase32DecodingOfTrailing35Bits() {
        assertBase32DecodingOfTrailingBits(35);
    }

    @Test
    void testBase32DecodingOfTrailing5Bits() {
        assertBase32DecodingOfTrailingBits(5);
    }

    @Test
    void testBase32HexImpossibleSamples() {
        testImpossibleCases(new Base32(0, null, true, BaseNCodec.PAD_DEFAULT, CodecPolicy.STRICT), BASE32HEX_IMPOSSIBLE_CASES);
        // @formatter:off
        testImpossibleCases(Base32.builder()
                .setHexEncodeTable(true)
                .setDecodingPolicy(CodecPolicy.STRICT)
                .get(), BASE32HEX_IMPOSSIBLE_CASES);
        // @formatter:on
        // overrides, last set wins
        // @formatter:off
        testImpossibleCases(Base32.builder()
                .setHexDecodeTable(false)
                .setHexDecodeTable(true)
                .setHexEncodeTable(false)
                .setHexEncodeTable(true)
                .setDecodingPolicy(CodecPolicy.STRICT)
                .get(), BASE32HEX_IMPOSSIBLE_CASES);
        // @formatter:on
    }

    @Test
    void testBase32HexSamples() throws Exception {
        final Base32 codec = new Base32(true);
        for (final String[] element : BASE32HEX_TEST_CASES) {
            assertEquals(element[1], codec.encodeAsString(element[0].getBytes(CHARSET_UTF8)));
        }
    }

    @Test
    void testBase32HexSamplesReverse() throws Exception {
        final Base32 codec = Base32.builder().setHexEncodeTable(true).get();
        for (final String[] element : BASE32HEX_TEST_CASES) {
            assertEquals(element[0], new String(codec.decode(element[1]), CHARSET_UTF8));
        }
    }

    @Test
    void testBase32HexSamplesReverseLowercase() throws Exception {
        final Base32 codec = Base32.builder().setHexEncodeTable(true).get();
        for (final String[] element : BASE32HEX_TEST_CASES) {
            assertEquals(element[0], new String(codec.decode(element[1].toLowerCase(Locale.ROOT)), CHARSET_UTF8));
        }
    }

    @Test
    void testBase32ImpossibleChunked() {
        testImpossibleCases(new Base32(20, BaseNCodec.CHUNK_SEPARATOR, false, BaseNCodec.PAD_DEFAULT, CodecPolicy.STRICT), BASE32_IMPOSSIBLE_CASES_CHUNKED);
    }

    @Test
    void testBase32ImpossibleSamples() {
        testImpossibleCases(new Base32(0, null, false, BaseNCodec.PAD_DEFAULT, CodecPolicy.STRICT), BASE32_IMPOSSIBLE_CASES);
    }

    private void testBase32InBuffer(final int startPasSize, final int endPadSize) {
        final Base32 codec = new Base32();
        for (final String[] element : BASE32_TEST_CASES) {
            final byte[] bytes = element[0].getBytes(CHARSET_UTF8);
            byte[] buffer = ArrayUtils.addAll(bytes, new byte[endPadSize]);
            buffer = ArrayUtils.addAll(new byte[startPasSize], buffer);
            assertEquals(element[1], StringUtils.newStringUtf8(codec.encode(buffer, startPasSize, bytes.length)));
        }
    }

    @Test
    void testBase32Samples() throws Exception {
        final Base32 codec = new Base32();
        for (final String[] element : BASE32_TEST_CASES) {
            assertEquals(element[1], codec.encodeAsString(element[0].getBytes(CHARSET_UTF8)));
        }
    }

    @Test
    void testBase32SamplesNonDefaultPadding() throws Exception {
        final Base32 codec = new Base32((byte) 0x25); // '%' <=> 0x25

        for (final String[] element : BASE32_PAD_TEST_CASES) {
            assertEquals(element[1], codec.encodeAsString(element[0].getBytes(CHARSET_UTF8)));
        }
    }

    @Test
    void testBuilderCodecPolicy() {
        assertEquals(CodecPolicy.LENIENT, Base32.builder().get().getCodecPolicy());
        assertEquals(CodecPolicy.LENIENT, Base32.builder().setDecodingPolicy(CodecPolicy.LENIENT).get().getCodecPolicy());
        assertEquals(CodecPolicy.STRICT, Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).get().getCodecPolicy());
        assertEquals(CodecPolicy.LENIENT, Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).setDecodingPolicy(null).get().getCodecPolicy());
        assertEquals(CodecPolicy.LENIENT, Base32.builder().setDecodingPolicy(null).get().getCodecPolicy());
    }

    @Test
    void testBuilderCustomEncodeTableAffectsDecodeTable() {
        final byte[] encodeTable = ENCODE_TABLE.clone();
        final byte temp = encodeTable[0];
        encodeTable[0] = encodeTable[1];
        encodeTable[1] = temp;
        final Base32 base32 = Base32.builder().setEncodeTable(encodeTable).setLineLength(0).get();
        final byte[] data = { 0 };
        final byte[] encoded = base32.encode(data);
        assertEquals("BB======", new String(encoded, StandardCharsets.US_ASCII));
        assertArrayEquals(data, base32.decode(encoded));
    }

    @Test
    void testBuilderCustomEncodeTableRejectsDuplicateEntries() {
        final byte[] encodeTable = ENCODE_TABLE.clone();
        encodeTable[1] = encodeTable[0];
        assertThrows(IllegalArgumentException.class, () -> Base32.builder().setEncodeTable(encodeTable));
    }

    @Test
    void testBuilderCustomEncodeTableRejectsInvalidLength() {
        assertThrows(IllegalArgumentException.class, () -> Base32.builder().setEncodeTable(Arrays.copyOf(ENCODE_TABLE, ENCODE_TABLE.length - 1)));
    }

    @Test
    void testBuilderCustomEncodeTableWithNonAsciiBytes() {
        final byte[] encodeTable = new byte[32];
        for (int i = 0; i < encodeTable.length; i++) {
            encodeTable[i] = (byte) (0x80 + i);
        }
        final Base32 base32 = Base32.builder().setEncodeTable(encodeTable).setLineLength(0).get();
        final byte[] data = { 0 };
        final byte[] encoded = base32.encode(data);
        assertArrayEquals(new byte[] { (byte) 0x80, (byte) 0x80, '=', '=', '=', '=', '=', '=' }, encoded);
        assertTrue(base32.isInAlphabet((byte) 0x80));
        assertArrayEquals(data, base32.decode(encoded));
    }

    @Test
    void testBuilderLineAttributes() {
        assertNull(Base32.builder().get().getLineSeparator());
        assertNull(Base32.builder().setLineSeparator(BaseNCodec.CHUNK_SEPARATOR).get().getLineSeparator());
        assertArrayEquals(BaseNCodec.CHUNK_SEPARATOR, Base32.builder().setLineLength(4).setLineSeparator(BaseNCodec.CHUNK_SEPARATOR).get().getLineSeparator());
        assertArrayEquals(BaseNCodec.CHUNK_SEPARATOR, Base32.builder().setLineLength(4).setLineSeparator(null).get().getLineSeparator());
        assertArrayEquals(BaseNCodec.CHUNK_SEPARATOR, Base32.builder().setLineLength(10).setLineSeparator(null).get().getLineSeparator());
        assertNull(Base32.builder().setLineLength(-1).setLineSeparator(null).get().getLineSeparator());
        assertNull(Base32.builder().setLineLength(0).setLineSeparator(null).get().getLineSeparator());
        assertArrayEquals(new byte[] { 1 }, Base32.builder().setLineLength(4).setLineSeparator((byte) 1).get().getLineSeparator());
        assertEquals("MZXXQ===", Base32.builder().setLineLength(4).get().encodeToString("fox".getBytes(CHARSET_UTF8)));
    }

    @ParameterizedTest
    @EnumSource(CodecPolicy.class)
    void testBuilderPaddingByte(final CodecPolicy policy) {
        final Base32 codec = Base32.builder().setPadding((byte) '_').setDecodingPolicy(policy).get();
        final byte[] data = "fox".getBytes(CHARSET_UTF8);
        final String encoded = codec.encodeToString(data);
        assertEquals("MZXXQ___", encoded);
        assertArrayEquals(data, codec.decode(encoded));
    }

    @ParameterizedTest
    @EnumSource(CodecPolicy.class)
    void testBuilderPaddingRejectsDecodeAliasAndWhitespace(final CodecPolicy policy) {
        final Base32.Builder builder = Base32.builder().setDecodingPolicy(policy);
        final byte[] table = builder.getDecodeTable().clone();
        table['#'] = 0;
        builder.setDecodeTable(table).setPadding((byte) '#');
        assertThrows(IllegalArgumentException.class, builder::get);
        builder.setPadding((byte) ' ');
        assertThrows(IllegalArgumentException.class, builder::get);
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testBuilderSetDecodeTableCopiesCustomTable(final boolean useHex) {
        final Base32.Builder builder = Base32.builder().setHexEncodeTable(useHex);
        final byte[] builtIn = builder.getDecodeTable();
        final byte[] custom = builtIn.clone();
        custom['!'] = 0;
        final Base32 codec = builder.setDecodeTable(custom).get();
        custom['!'] = -1;
        assertArrayEquals(new byte[] { 0 }, codec.decode("!!======"));
        final Base32 reset = builder.setDecodeTable(null).get();
        assertSame(builtIn, reset.decodeTable);
        assertFalse(reset.isInAlphabet((byte) '!'));
    }

    @ParameterizedTest(name = "{0}, useHex={1}")
    @CsvSource({ "LENIENT, false", "LENIENT, true", "STRICT, false", "STRICT, true" })
    void testBuilderSetEncodeTableBuiltInAlphabetCopy(final CodecPolicy policy, final boolean useHex) {
        final String alphabet = useHex ? BASE32HEX_ALPHABET : Base32TestData.BASE32_ALPHABET;
        final Base32 codec = Base32.builder().setDecodingPolicy(policy).setEncodeTable(StringUtils.getBytesUsAscii(alphabet)).get();
        assertAlphabet(codec, useHex ? BASE32HEX_TEST_CASES : BASE32_TEST_CASES);
        final String lowercase = alphabet.toLowerCase(Locale.ROOT);
        assertTrue(codec.isInAlphabet(lowercase));
        if (policy == CodecPolicy.STRICT) {
            assertThrows(IllegalArgumentException.class, () -> codec.decode(lowercase));
        } else {
            assertArrayEquals(codec.decode(alphabet), codec.decode(lowercase));
        }
    }

    @ParameterizedTest
    @EnumSource(CodecPolicy.class)
    void testBuilderSetEncodeTableCopiesCustomTable(final CodecPolicy policy) {
        final byte[] custom = ENCODE_TABLE.clone();
        custom[0] = '!';
        custom[1] = '#';
        final Base32.Builder builder = Base32.builder().setDecodingPolicy(policy).setEncodeTable(custom);
        // Change one digit before building the codec and the other afterward.
        custom[0] = 'A';
        final Base32 codec = builder.get();
        custom[1] = 'B';
        final byte[] data = { 8 }; // Digits 1 and 0.
        assertEquals("#!======", codec.encodeToString(data));
        assertArrayEquals(data, codec.decode("#!======"));
    }

    @ParameterizedTest
    @CsvSource({ "LENIENT, false", "LENIENT, true", "STRICT, false", "STRICT, true" })
    void testBuilderSetEncodeTableNullRestoresStandardAlphabet(final CodecPolicy policy, final boolean useHex) {
        final Base32.Builder builder = Base32.builder().setDecodingPolicy(policy);
        final byte[] custom = ENCODE_TABLE.clone();
        custom[0] = '!';
        final Base32 previous = useHex ? builder.setHexEncodeTable(true).get() : builder.setEncodeTable(custom).get();
        final Base32 reset = builder.setEncodeTable((byte[]) null).get();
        final byte[] data = { 0 };
        final String previousEncoding = useHex ? "00======" : "!!======";
        assertEquals(previousEncoding, previous.encodeToString(data));
        assertArrayEquals(data, previous.decode(previousEncoding));
        assertFalse(reset.isInAlphabet((byte) previousEncoding.charAt(0)));
        assertEquals("AA======", reset.encodeToString(data));
        assertArrayEquals(data, reset.decode("AA======"));
        if (policy == CodecPolicy.STRICT) {
            assertThrows(IllegalArgumentException.class, () -> reset.decode("aa======"));
        } else {
            assertArrayEquals(data, reset.decode("aa======"));
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("invalidEncodeTableCases")
    void testBuilderSetEncodeTablePreservesStateOnFailure(final CodecPolicy policy, final byte[] invalid) {
        final Base32.Builder builder = Base32.builder().setDecodingPolicy(policy).setHexEncodeTable(true);
        final byte[] encodeTable = builder.getEncodeTable().clone();
        final byte[] decodeTable = builder.getDecodeTable().clone();
        decodeTable['!'] = decodeTable['C'];
        builder.setDecodeTable(decodeTable);
        assertThrows(IllegalArgumentException.class, () -> builder.setEncodeTable(invalid));
        assertArrayEquals(encodeTable, builder.getEncodeTable());
        assertArrayEquals(decodeTable, builder.getDecodeTable());
        final Base32 codec = builder.get();
        assertEquals(policy, codec.getCodecPolicy());
        assertAlphabet(codec, BASE32HEX_TEST_CASES);
        if (policy == CodecPolicy.STRICT) {
            assertThrows(IllegalArgumentException.class, () -> codec.decode("!O======"));
        } else {
            assertArrayEquals(new byte[] { 'f' }, codec.decode("!O======"));
        }
    }

    @Test
    void testBuilderSetHexDecodeTableDecodesOwnOutput() {
        final Base32 base32 = Base32.builder().setHexDecodeTable(true).setLineLength(0).get();
        final byte[] data = { 0 };
        final byte[] encoded = base32.encode(data);
        assertEquals("00======", new String(encoded, StandardCharsets.US_ASCII));
        assertArrayEquals(data, base32.decode(encoded));
    }

    @ParameterizedTest(name = "{0}, useHex={1}")
    @CsvSource({ "LENIENT, false", "LENIENT, true", "STRICT, false", "STRICT, true" })
    void testBuilderSetHexDecodeTableReselectsAlphabet(final CodecPolicy policy, final boolean useHex) {
        assertReselectAlphabet(policy, useHex, Base32.Builder::setHexDecodeTable);
    }

    @ParameterizedTest
    @EnumSource(CodecPolicy.class)
    void testBuilderSetHexDecodeTableRestoresStandardAlphabet(final CodecPolicy policy) {
        final Base32.Builder builder = Base32.builder().setDecodingPolicy(policy);
        assertAlphabet(builder.setHexEncodeTable(true).get(), BASE32HEX_TEST_CASES);
        final Base32 standard = builder.setHexDecodeTable(false).get();
        assertAlphabet(standard, BASE32_TEST_CASES);
        assertFalse(standard.isInAlphabet((byte) '0'));
    }

    @ParameterizedTest(name = "{0}, useHex={1}")
    @CsvSource({ "LENIENT, false", "LENIENT, true", "STRICT, false", "STRICT, true" })
    void testBuilderSetHexEncodeTableReselectsAlphabet(final CodecPolicy policy, final boolean useHex) {
        assertReselectAlphabet(policy, useHex, Base32.Builder::setHexEncodeTable);
    }

    @ParameterizedTest
    @EnumSource(CodecPolicy.class)
    void testBuilderSetHexEncodeTableRestoresStandardAlphabet(final CodecPolicy policy) {
        final Base32.Builder builder = Base32.builder().setDecodingPolicy(policy);
        assertAlphabet(builder.setHexDecodeTable(true).get(), BASE32HEX_TEST_CASES);
        final Base32 standard = builder.setHexEncodeTable(false).get();
        assertAlphabet(standard, BASE32_TEST_CASES);
        assertFalse(standard.isInAlphabet((byte) '0'));
    }

    @Test
    void testCodec200() {
        // 'W' is a standard Base32 digit, but the Base32 Hex alphabet ends at 'V'.
        final Base32 codec = new Base32(true, (byte) 'W');
        final byte[] data = { 'f' };
        final String encoded = codec.encodeToString(data);
        assertEquals("COWWWWWW", encoded);
        assertArrayEquals(data, codec.decode(encoded));
        assertArrayEquals(data, codec.decode(encoded + encoded), "Decoding must stop at the first 'W'");
    }

    @ParameterizedTest(name = "useHex={0}, lineLength={1}, separator={2}")
    @CsvSource(nullValues = "null", value = {
            "false,  0, !?, MZXW6YTBOI======",
            "true,   0, !?, CPNMUOJ1E8======",
            "false, 10, !?, MZXW6YTB!?OI======!?",
            "true,  10, !?, CPNMUOJ1!?E8======!?",
            "false, 16, !?, MZXW6YTBOI======!?",
            "true,  16, !?, CPNMUOJ1E8======!?",
            "false, 32, null, MZXW6YTBOI======",
            "true,  32, null, CPNMUOJ1E8======",
            "false, 32, '', MZXW6YTBOI======",
            "true,  32, '', CPNMUOJ1E8======"
    })
    void testConstructorAlphabetAndChunking(final boolean useHex, final int lineLength, final String separator, final String expected) {
        final Base32 codec = new Base32(lineLength, StringUtils.getBytesUsAscii(separator), useHex);
        final byte[] input = StringUtils.getBytesUsAscii("foobar");
        final byte[] encoded = StringUtils.getBytesUsAscii(expected);
        assertArrayEquals(encoded, codec.encode(input));
        assertArrayEquals(input, codec.decode(encoded));
        assertEquals(encoded.length, codec.getEncodedLength(input));
    }

    @Test
    void testConstructorRejectsInvalidSeparatorOrPadding() {
        assertThrows(IllegalArgumentException.class, () -> new Base32(32, new byte[] { 'A' }), "'A' as a line separator");
        assertThrows(IllegalArgumentException.class, () -> new Base32(32, new byte[] { '=' }), "'=' as a line separator");
        assertThrows(IllegalArgumentException.class, () -> new Base32(32, new byte[] { 'A', '$' }), "'A$' as a line separator");
        assertThrows(IllegalArgumentException.class, () -> new Base32(32, new byte[] { '\n' }, false, (byte) 'A'), "'A' as padding");
        assertThrows(IllegalArgumentException.class, () -> new Base32(32, new byte[] { '\n' }, false, (byte) ' '), "' ' as padding");
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testConstructorReusesBuiltInDecodeTable(final boolean useHex) {
        final Base32 codec = useHex ? new Base32(true) : new Base32();
        final Base32 built = Base32.builder().setHexEncodeTable(useHex).get();
        assertSame(built.decodeTable, codec.decodeTable);
        assertAlphabet(codec, useHex ? BASE32HEX_TEST_CASES : BASE32_TEST_CASES);
    }

    @ParameterizedTest(name = "{0}, useHex={1}")
    @CsvSource({ "LENIENT, false", "LENIENT, true", "STRICT, false", "STRICT, true" })
    void testConstructorWithDecodingPolicy(final CodecPolicy policy, final boolean useHex) {
        final String separator = "!?";
        final Base32 codec = new Base32(10, StringUtils.getBytesUsAscii(separator), useHex, (byte) '%', policy);
        final byte[] input = StringUtils.getBytesUsAscii("foobar");
        // The requested line length rounds down to eight, placing each block on its own line.
        final String first = useHex ? "CPNMUOJ1" : "MZXW6YTB";
        final String last = useHex ? "E8%%%%%%" : "OI%%%%%%";
        final String expected = first + separator + last + separator;
        assertEquals(policy, codec.getCodecPolicy());
        assertEquals(expected, codec.encodeToString(input));
        assertEquals(expected.length(), codec.getEncodedLength(input));
        assertArrayEquals(input, codec.decode(expected));

        // Omit each separator independently, then append a complete line after the padded block.
        for (final String encoded : new String[] { first + last + separator, first + separator + last, expected + first + separator }) {
            if (policy == CodecPolicy.STRICT) {
                assertThrows(IllegalArgumentException.class, () -> codec.decode(encoded), encoded);
            } else {
                assertArrayEquals(input, codec.decode(encoded), encoded);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("constructorCases")
    void testConstructors(final Base32 codec, final String separator, final String expected) {
        final byte[] input = StringUtils.getBytesUsAscii("0123456789abcdefghijk");
        final byte[] encoded = StringUtils.getBytesUsAscii(expected);
        assertArrayEquals(StringUtils.getBytesUsAscii(separator), codec.getLineSeparator());
        assertArrayEquals(encoded, codec.encode(input));
        assertArrayEquals(input, codec.decode(encoded));
        assertEquals(encoded.length, codec.getEncodedLength(input));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#customAlphabetDigitCases")
    void testCustomAlphabetDigit(final Base32 codec, final byte[] decoded, final byte[] encoded) {
        assertTrue(codec.isInAlphabet(encoded[0]));
        assertFalse(codec.isInAlphabet((byte) 'M'));
        assertArrayEquals(encoded, codec.encode(decoded));
        assertArrayEquals(decoded, codec.decode(encoded));
    }

    /**
     * Test encode and decode of empty byte array.
     */
    @Test
    void testEmptyBase32() {
        byte[] empty = {};
        byte[] result = new Base32().encode(empty);
        assertEquals(0, result.length, "empty Base32 encode");
        assertNull(new Base32().encode(null), "empty Base32 encode");
        result = new Base32().encode(empty, 0, 1);
        assertEquals(0, result.length, "empty Base32 encode with offset");
        assertNull(new Base32().encode(null, 0, 1), "empty Base32 encode with offset");

        empty = new byte[0];
        result = new Base32().decode(empty);
        assertEquals(0, result.length, "empty Base32 decode");
        assertNull(new Base32().decode((byte[]) null), "empty Base32 decode");
    }

    private void testImpossibleCases(final Base32 codec, final String[] impossible_cases) {
        for (final String impossible : impossible_cases) {
            assertThrows(IllegalArgumentException.class, () -> codec.decode(impossible));
        }
    }

    @ParameterizedTest
    @CsvSource({ "LENIENT, 0", "LENIENT, 16", "STRICT, 0", "STRICT, 16" })
    void testDecodeBufferGrowth(final CodecPolicy policy, final int lineLength) {
        final Base32 codec = Base32.builder().setDecodingPolicy(policy).setLineLength(lineLength).get();
        final int capacity = codec.getDefaultBufferSize();
        // Start at the last complete five-byte block and continue through the first byte that requires growth.
        for (int length = capacity - capacity % 5; length <= capacity + 1; length++) {
            final byte[] data = new byte[length];
            Arrays.fill(data, (byte) 0xa5);
            final byte[] encoded = codec.encode(data);
            final BaseNCodec.Context context = new BaseNCodec.Context();
            codec.decode(encoded, 0, encoded.length, context);
            codec.decode(encoded, 0, BaseNCodec.EOF, context);
            assertEquals(length, context.pos);
            if (length <= capacity) {
                assertEquals(capacity, context.buffer.length, "Decoded length " + length);
            }
            assertArrayEquals(data, Arrays.copyOf(context.buffer, context.pos));
        }
    }

    @ParameterizedTest(name = "{0}, useHex={1}, digit={2}, value={3}")
    @MethodSource("lowercaseDigitCases")
    void testDecodeLowercaseDigit(final CodecPolicy policy, final boolean useHex, final char digit, final int value) {
        final Base32 codec = Base32.builder().setHexEncodeTable(useHex).setDecodingPolicy(policy).get();
        // Keep the second digit canonical and zero so only the first digit contributes to the decoded byte.
        final String suffix = useHex ? "0======" : "A======";
        final byte[] expected = { (byte) (value << 3) };
        assertArrayEquals(expected, codec.decode(digit + suffix));
        if (Character.isLetter(digit)) {
            final String lowercase = Character.toLowerCase(digit) + suffix;
            if (policy == CodecPolicy.STRICT) {
                assertThrows(IllegalArgumentException.class, () -> codec.decode(lowercase));
            } else {
                assertArrayEquals(expected, codec.decode(lowercase));
            }
        }
    }

    @ParameterizedTest
    @CsvSource({ "MY, f", "MZX, f", "MZXQ, fo", "MZXW6, foo", "MZXW6Y, foo", "MZXW6YQ, foob", "MZXW6YTB, fooba" })
    void testDecodeReusesExactSizeBuffer(final String encoded, final String expected) {
        final Base32 codec = new Base32();
        final byte[] input = StringUtils.getBytesUsAscii(encoded);
        final byte[] buffer = new byte[expected.length()];
        final BaseNCodec.Context context = new BaseNCodec.Context();
        context.buffer = buffer;
        codec.decode(input, 0, input.length, context);
        codec.decode(input, 0, BaseNCodec.EOF, context);
        assertSame(buffer, context.buffer);
        assertEquals(expected.length(), context.pos);
        assertArrayEquals(StringUtils.getBytesUsAscii(expected), buffer);
    }

    @ParameterizedTest
    @ValueSource(strings = { "!", "A", "A=======" })
    void testDecodeSkipsAllocationForEmptyOutput(final String encoded) {
        final Base32 codec = new Base32();
        final byte[] input = StringUtils.getBytesUsAscii(encoded);
        final BaseNCodec.Context context = new BaseNCodec.Context();
        codec.decode(input, 0, input.length, context);
        codec.decode(input, 0, BaseNCodec.EOF, context);
        assertNull(context.buffer);
        assertEquals(0, codec.available(context));
    }

    @ParameterizedTest
    @ValueSource(strings = { "A=======", "MC======", "MZX=====", "MZXE====", "MZXWB===", "MZXW6Y==", "MZXW6YB=" })
    void testDecodeStrictInvalidFinalBlockDoesNotAllocateBuffer(final String encoded) {
        final Base32 codec = Base32.builder().setDecodingPolicy(CodecPolicy.STRICT).get();
        final byte[] input = StringUtils.getBytesUsAscii(encoded);
        final BaseNCodec.Context context = new BaseNCodec.Context();
        codec.decode(input, 0, input.length, context);
        assertThrows(IllegalArgumentException.class, () -> codec.decode(input, 0, BaseNCodec.EOF, context));
        assertNull(context.buffer);
    }

    @ParameterizedTest
    @CsvSource({ "8, 4095", "76, 4980" })
    void testEncodeBufferGrowth(final int lineLength, final int inputLength) {
        final Base32 codec = Base32.builder().setLineLength(lineLength).setDecodingPolicy(CodecPolicy.STRICT).get();
        // Both inputs encode to 8190 bytes. The first ends on a line boundary, the second needs a final CRLF.
        for (int length = inputLength; length <= inputLength + 1; length++) {
            final byte[] input = new byte[length];
            Arrays.fill(input, (byte) 0xa5);
            final BaseNCodec.Context context = new BaseNCodec.Context();
            codec.encode(input, 0, length, context);
            codec.encode(input, 0, BaseNCodec.EOF, context);
            assertEquals(codec.getEncodedLength(input), context.pos);
            if (length == inputLength) {
                assertEquals(codec.getDefaultBufferSize(), context.buffer.length);
            }
            assertArrayEquals(input, codec.decode(Arrays.copyOf(context.buffer, context.pos)));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 3, 4 })
    void testEncodeDefersAllocationUntilEof(final int length) {
        final Base32 codec = Base32.builder().setLineLength(8).get();
        final byte[] input = StringUtils.getBytesUsAscii(BASE32_TEST_CASES_CHUNKED[length][0]);
        final byte[] expected = StringUtils.getBytesUsAscii(BASE32_TEST_CASES_CHUNKED[length][1]);
        final BaseNCodec.Context context = new BaseNCodec.Context();
        codec.encode(input, 0, input.length, context);
        assertNull(context.buffer);
        codec.encode(input, 0, BaseNCodec.EOF, context);
        assertEquals(expected.length, context.pos);
        if (length == 0) {
            assertNull(context.buffer);
        } else {
            assertArrayEquals(expected, Arrays.copyOf(context.buffer, context.pos));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 4, 16 })
    void testEncodeReusesExactSizeBufferForFullBlock(final int lineLength) {
        final Base32 codec = Base32.builder().setLineLength(lineLength).get();
        final byte[] input = StringUtils.getBytesUsAscii("fooba");
        final byte[] buffer = new byte[8];
        final BaseNCodec.Context context = new BaseNCodec.Context();
        context.buffer = buffer;
        codec.encode(input, 0, input.length, context);
        assertSame(buffer, context.buffer);
        assertArrayEquals(StringUtils.getBytesUsAscii("MZXW6YTB"), buffer);
        codec.encode(input, 0, BaseNCodec.EOF, context);
        final String expected = lineLength == 16 ? "MZXW6YTB\r\n" : "MZXW6YTB";
        assertEquals(expected.length(), context.pos);
        assertArrayEquals(StringUtils.getBytesUsAscii(expected), Arrays.copyOf(context.buffer, context.pos));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#highBitPaddingCases")
    void testHighBitPadding(final Base32.Builder builder, final byte[] decoded, final byte[] encoded, final byte[] withTrailingData) {
        final Base32 lenient = builder.get();
        assertArrayEquals(encoded, lenient.encode(decoded));
        assertArrayEquals(decoded, lenient.decode(encoded));
        assertArrayEquals(decoded, lenient.decode(withTrailingData));
        final Base32 strict = builder.setDecodingPolicy(CodecPolicy.STRICT).get();
        assertArrayEquals(decoded, strict.decode(encoded));
        assertThrows(IllegalArgumentException.class, () -> strict.decode(withTrailingData));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#highBitStrictDecodingCases")
    void testHighBitStrictDecoding(final Base32 strict, final byte[] decoded, final byte[] encoded, final byte[] invalid) {
        assertArrayEquals(encoded, strict.encode(decoded));
        assertArrayEquals(decoded, strict.decode(encoded));
        assertThrows(IllegalArgumentException.class, () -> strict.decode(invalid));
    }

    @Test
    void testIsInAlphabet() {
        // invalid bounds
        Base32 b32 = new Base32(true);
        assertFalse(b32.isInAlphabet((byte) 0));
        assertFalse(b32.isInAlphabet((byte) 1));
        assertFalse(b32.isInAlphabet((byte) -1));
        assertFalse(b32.isInAlphabet((byte) -15));
        assertFalse(b32.isInAlphabet((byte) -32));
        assertFalse(b32.isInAlphabet((byte) 127));
        assertFalse(b32.isInAlphabet((byte) 128));
        assertFalse(b32.isInAlphabet((byte) 255));

        // default table
        b32 = new Base32(false);
        for (char c = '2'; c <= '7'; c++) {
            assertTrue(b32.isInAlphabet((byte) c));
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            assertTrue(b32.isInAlphabet((byte) c));
        }
        for (char c = 'a'; c <= 'z'; c++) {
            assertTrue(b32.isInAlphabet((byte) c));
        }
        assertFalse(b32.isInAlphabet((byte) '1'));
        assertFalse(b32.isInAlphabet((byte) '8'));
        assertFalse(b32.isInAlphabet((byte) ('A' - 1)));
        assertFalse(b32.isInAlphabet((byte) ('Z' + 1)));

        // hex table
        b32 = new Base32(true);
        for (char c = '0'; c <= '9'; c++) {
            assertTrue(b32.isInAlphabet((byte) c), String.valueOf(c));
        }
        for (char c = 'A'; c <= 'V'; c++) {
            assertTrue(b32.isInAlphabet((byte) c));
        }
        for (char c = 'a'; c <= 'v'; c++) {
            assertTrue(b32.isInAlphabet((byte) c));
        }
        assertFalse(b32.isInAlphabet((byte) ('0' - 1)));
        assertFalse(b32.isInAlphabet((byte) ('9' + 1)));
        assertFalse(b32.isInAlphabet((byte) ('A' - 1)));
        assertFalse(b32.isInAlphabet((byte) ('V' + 1)));
        assertFalse(b32.isInAlphabet((byte) ('a' - 1)));
        assertFalse(b32.isInAlphabet((byte) ('v' + 1)));
    }

    @ParameterizedTest
    @MethodSource("rangeProvider")
    void testRandomBytes(final int i) {
        final Base32 codec = new Base32();
        final byte[][] b = BaseNTestData.randomData(codec, i);
        assertEquals(b[1].length, codec.getEncodedLength(b[0]), i + " " + codec.lineLength);
        assertArrayEquals(b[0], codec.decode(b[1]));
    }

    @ParameterizedTest
    @MethodSource("rangeProvider")
    void testRandomBytesChunked(final int i) {
        final Base32 codec = Base32.builder().setLineLength(10).get();
        final byte[][] b = BaseNTestData.randomData(codec, i);
        assertEquals(b[1].length, codec.getEncodedLength(b[0]), i + " " + codec.lineLength);
        assertArrayEquals(b[0], codec.decode(b[1]));
    }

    @ParameterizedTest
    @MethodSource("rangeProvider")
    void testRandomBytesHex(final int i) {
        final Base32 codec = Base32.builder().setHexEncodeTable(true).get();
        final byte[][] b = BaseNTestData.randomData(codec, i);
        assertEquals(b[1].length, codec.getEncodedLength(b[0]), i + " " + codec.lineLength);
        assertArrayEquals(b[0], codec.decode(b[1]));
    }

    @ParameterizedTest
    @MethodSource("rangeProvider")
    void testSingleCharEncoding(final int length) {
        final Base32 codec = new Base32();
        final byte[] unencoded = Arrays.copyOf(BaseNTestData.DECODED, length);
        final byte[] allInOne = codec.encode(unencoded);
        final BaseNCodec.Context context = new BaseNCodec.Context();
        for (int offset = 0; offset < length; offset++) {
            codec.encode(unencoded, offset, 1, context);
        }
        codec.encode(unencoded, 0, BaseNCodec.EOF, context);
        final byte[] singly = new byte[allInOne.length];
        assertEquals(length == 0 ? BaseNCodec.EOF : allInOne.length, codec.readResults(singly, 0, singly.length, context));
        assertArrayEquals(allInOne, singly);
        assertEquals(BaseNCodec.EOF, codec.readResults(singly, 0, singly.length, context));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidTrailingBitsCases")
    void testLenientDecodingWithInvalidTrailingBits(final String encoded, final byte[] expected) {
        assertArrayEquals(expected, new Base32().decode(encoded));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.Base32TestData#invalidTrailingDigitCountCases")
    void testInvalidTrailingDigitCount(final String encoded, final String expected, final Base32.Builder builder) {
        assertArrayEquals(StringUtils.getBytesUsAscii(expected), builder.get().decode(encoded));
        final Base32 strict = builder.setDecodingPolicy(CodecPolicy.STRICT).get();
        assertThrows(IllegalArgumentException.class, () -> strict.decode(encoded));
    }
}
