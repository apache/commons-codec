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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Arrays;
import java.util.BitSet;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.apache.commons.codec.CodecPolicy;
import org.apache.commons.codec.DecoderException;
import org.apache.commons.codec.binary.BaseNCodec.AbstractBuilder;
import org.apache.commons.codec.binary.BaseNCodec.Context;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class BaseNCodecTest {

    /**
     * Adds a fresh builder for each decoding policy with the original, empty, and sparse decode tables.
     *
     * @param cases The cases to extend.
     * @param name The encoding alphabet.
     * @param factory Creates a builder for this alphabet.
     */
    private static void addSeparatorAndPaddingCases(final Stream.Builder<Arguments> cases, final String name, final Supplier<AbstractBuilder<?, ?>> factory) {
        final byte[] sparse = new byte[256];
        Arrays.fill(sparse, (byte) -1);
        sparse['#'] = 1;
        sparse[254] = 0;
        for (final CodecPolicy policy : CodecPolicy.values()) {
            final String label = name + " " + policy;
            cases.add(Arguments.of(label, factory.get().setDecodingPolicy(policy)));
            cases.add(Arguments.of(label + " empty", factory.get().setDecodingPolicy(policy).setDecodeTable(new byte[0])));
            cases.add(Arguments.of(label + " sparse", factory.get().setDecodingPolicy(policy).setDecodeTable(sparse)));
        }
    }

    /**
     * Collects the expected digit bytes directly from the tables, independently of the codec's membership checks.
     *
     * @param builder The codec builder.
     * @param includeDecodeTable Whether to include bytes mapped only by the decode table.
     * @return The unsigned byte values reserved for digits.
     */
    private static BitSet alphabetBytes(final AbstractBuilder<?, ?> builder, final boolean includeDecodeTable) {
        final BitSet digits = new BitSet(256);
        for (final byte value : builder.getEncodeTable()) {
            digits.set(value & 0xff);
        }
        if (includeDecodeTable) {
            final byte[] table = builder.getDecodeTable();
            for (int i = 0; i < table.length; i++) {
                if (table[i] >= 0) {
                    digits.set(i);
                }
            }
        }
        return digits;
    }

    /**
     * Checks both array modes and the corresponding UTF-8 string check.
     *
     * @param codec             The codec to test.
     * @param input             The string to test.
     * @param digitsOnly        The expected result with {@code allowWhitespacePad} set to {@code false}.
     * @param withWhitespacePad The expected result with {@code allowWhitespacePad} set to {@code true}.
     */
    private static void assertAlphabetMembership(final BaseNCodec codec, final String input, final boolean digitsOnly, final boolean withWhitespacePad) {
        final byte[] bytes = StringUtils.getBytesUtf8(input);
        final String message = Arrays.toString(bytes);
        assertEquals(digitsOnly, codec.isInAlphabet(bytes, false), message);
        assertEquals(withWhitespacePad, codec.isInAlphabet(bytes, true), message);
        assertEquals(withWhitespacePad, codec.isInAlphabet(input), message);
    }

    private static void assertEnsureBufferSizeExpandsToMaxBufferSize(final boolean exceedMaxBufferSize) {
        // This test is memory hungry.
        // By default expansion will double the buffer size.
        // Using a buffer that must be doubled to get close to 2GiB requires at least 3GiB
        // of memory for the test (1GiB existing + 2GiB new).
        // As a compromise we use an empty buffer and rely on the expansion switching
        // to the minimum required capacity if doubling is not enough.

        // To effectively use a full buffer of ~1GiB change the following for: 1 << 30.
        // Setting to zero has the lowest memory footprint for this test.
        final int length = 0;

        final long presumableFreeMemory = getPresumableFreeMemory();
        // 2GiB + 32 KiB + length
        // 2GiB: Buffer to allocate
        // 32KiB: Some headroom
        // length: Existing buffer
        final long estimatedMemory = (1L << 31) + 32 * 1024 + length;
        assumeTrue(presumableFreeMemory > estimatedMemory, "Not enough free memory for the test");

        final int max = Integer.MAX_VALUE - 8;

        // Check the conservative maximum buffer size can actually be exceeded by the VM
        // otherwise the test is not valid.
        if (exceedMaxBufferSize) {
            assumeCanAllocateBufferSize(max + 1);
            // Free-memory.
            // This may not be necessary as the byte[] is now out of scope
            System.gc();
        }

        final BaseNCodec ncodec = new NoOpBaseNCodec();
        final Context context = new Context();

        // Allocate the initial buffer
        context.buffer = new byte[length];
        context.pos = length;
        // Compute the extra to reach or exceed the max buffer size
        int extra = max - length;
        if (exceedMaxBufferSize) {
            extra++;
        }
        ncodec.ensureBufferSize(extra, context);
        assertTrue(context.buffer.length >= length + extra);
    }

    /**
     * Verify this VM can allocate the given size byte array. Otherwise skip the test.
     */
    private static void assumeCanAllocateBufferSize(final int size) {
        byte[] bytes = null;
        try {
            bytes = new byte[size];
        } catch (final OutOfMemoryError ignore) {
            // ignore
        }
        assumeTrue(bytes != null, "Cannot allocate array of size: " + size);
    }

    /**
     * Supplies encoding digits that the configured decode table does not recognize.
     *
     * @return The codec name, builder, and unmapped encoding digit.
     */
    static Stream<Arguments> buildersWithUnmappedDigits() {
        final byte[] decode32 = Base32.builder().getDecodeTable().clone();
        decode32['A'] = -1;
        final byte[] custom32 = Base32.builder().getEncodeTable().clone();
        final byte[] custom64 = Base64.builder().getEncodeTable().clone();
        custom32[31] = (byte) 0xff;
        custom64[63] = (byte) 0x80;
        return Stream.of(
                Arguments.of("Base32", Base32.builder().setDecodeTable(decode32), (byte) 'A'),
                Arguments.of("Base32 Hex", Base32.builder().setHexEncodeTable(true).setDecodeTable(new byte[0]), (byte) '0'),
                Arguments.of("Base32 custom", Base32.builder().setEncodeTable(custom32).setDecodeTable(new byte[0]), (byte) 0xff),
                Arguments.of("Base64", Base64.builder().setDecodeTableFormat(Base64.DecodeTableFormat.URL_SAFE), (byte) '+'),
                Arguments.of("Base64 URL", Base64.builder().setUrlSafe(true).setDecodeTableFormat(Base64.DecodeTableFormat.STANDARD), (byte) '-'),
                Arguments.of("Base64 custom", Base64.builder().setEncodeTable(custom64).setDecodeTable(new byte[0]), (byte) 0x80));
    }

    static Stream<Arguments> decodeTableBuilders() {
        return Stream.of(Arguments.of(16, Base16.builder()), Arguments.of(32, Base32.builder()), Arguments.of(45, Base45.builder()),
                Arguments.of(58, Base58.builder()), Arguments.of(64, Base64.builder()));
    }

    /**
     * Supplies each codec and supported decoding policy with a byte whose first encoded digit is the highest valid digit.
     * Any remaining digits are zero.
     *
     * @return The radix, policy, builder, and input byte for each case.
     */
    static Stream<Arguments> decodeTablePolicies() {
        final Stream.Builder<Arguments> cases = Stream.builder();
        for (final CodecPolicy policy : CodecPolicy.values()) {
            cases.add(Arguments.of(16, policy, Base16.builder(), 0xf0));
            cases.add(Arguments.of(32, policy, Base32.builder(), 0xf8));
            if (policy == CodecPolicy.STRICT) {
                cases.add(Arguments.of(45, policy, Base45.builder(), 44));
            }
            cases.add(Arguments.of(58, policy, Base58.builder(), 57));
            cases.add(Arguments.of(64, policy, Base64.builder(), 0xfc));
        }
        return cases.build();
    }

    /**
     * Supplies one-byte encodings starting with A, B, or C. The second digit Q has value 16, so all unused bits are zero in both codecs.
     *
     * @return The codec name, policy, builder, common suffix, and original byte values for A, B, and C.
     */
    static Stream<Arguments> decodeTableRemappedDigits() {
        final Stream.Builder<Arguments> cases = Stream.builder();
        for (final CodecPolicy policy : CodecPolicy.values()) {
            cases.add(Arguments.of("Base32", policy, Base32.builder(), "Q======", 0x04, 0x0c, 0x14));
            cases.add(Arguments.of("Base64", policy, Base64.builder(), "Q==", 0x01, 0x05, 0x09));
        }
        return cases.build();
    }

    static Stream<Arguments> decodeTableResetAliases() {
        return Stream.of(
                Arguments.of(Base32.builder().setDecodeTable(new byte[0]), "my======", 0x66),
                Arguments.of(Base32.builder().setHexEncodeTable(true).setDecodeTable(new byte[0]), "co======", 0x66),
                Arguments.of(Base64.builder().setDecodeTableFormat(Base64.DecodeTableFormat.STANDARD), "-w==", 0xfb),
                Arguments.of(Base64.builder().setUrlSafe(true).setDecodeTableFormat(Base64.DecodeTableFormat.URL_SAFE), "+w", 0xfb));
    }

    /**
     * Gets the presumed free memory; an estimate of the amount of memory that could be allocated.
     *
     * <p>
     * This performs a garbage clean-up and then obtains the presumed amount of free memory
     * that can be allocated in this VM. This is computed as:
     * </p>
     * <pre>
     * System.gc();
     * long allocatedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
     * long presumableFreeMemory = Runtime.getRuntime().maxMemory() - allocatedMemory;
     * </pre>
     *
     * @return The presumable free memory
     * @see <a href="https://stackoverflow.com/a/18366283">
     *     Christian Fries StackOverflow answer on Java available memory</a>
     */
    static long getPresumableFreeMemory() {
        System.gc();
        final long allocatedMemory = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        return Runtime.getRuntime().maxMemory() - allocatedMemory;
    }

    static Stream<Arguments> lineSeparatorBuilders() {
        return Stream.of(Arguments.of("Base32", Base32.builder(), "AA~~~~~~!\n"), Arguments.of("Base64", Base64.builder(), "AA~~!\n"));
    }

    /**
     * Supplies two-line encodings of {@code foobar!} with a custom separator after both the full line and the final padded block.
     *
     * @return The codec name, decoding policy, builder, and expected encoding.
     */
    static Stream<Arguments> lineSeparatorPolicies() {
        final Stream.Builder<Arguments> cases = Stream.builder();
        for (final CodecPolicy policy : CodecPolicy.values()) {
            cases.add(Arguments.of("Base32", policy, Base32.builder(), "MZXW6YTB!?OIQQ====!?"));
            cases.add(Arguments.of("Base64", policy, Base64.builder(), "Zm9vYmFy!?IQ==!?"));
        }
        return cases.build();
    }

    static Stream<Arguments> separatorAndPaddingBuilders() {
        final byte[] custom32 = Base32.builder().getEncodeTable().clone();
        custom32[0] = (byte) 0xff;
        custom32[31] = 0;
        final byte[] custom64 = Base64.builder().getEncodeTable().clone();
        custom64[0] = (byte) 0x80;
        custom64[63] = 0;
        final Stream.Builder<Arguments> cases = Stream.builder();
        addSeparatorAndPaddingCases(cases, "Base32", Base32::builder);
        addSeparatorAndPaddingCases(cases, "Base32 Hex", () -> Base32.builder().setHexEncodeTable(true));
        addSeparatorAndPaddingCases(cases, "Base32 custom", () -> Base32.builder().setEncodeTable(custom32));
        addSeparatorAndPaddingCases(cases, "Base64", Base64::builder);
        addSeparatorAndPaddingCases(cases, "Base64 URL", () -> Base64.builder().setUrlSafe(true));
        addSeparatorAndPaddingCases(cases, "Base64 custom", () -> Base64.builder().setEncodeTable(custom64));
        for (final CodecPolicy policy : CodecPolicy.values()) {
            final Base64.Builder standard = Base64.builder().setDecodeTableFormat(Base64.DecodeTableFormat.URL_SAFE);
            final Base64.Builder urlSafe = Base64.builder().setUrlSafe(true).setDecodeTableFormat(Base64.DecodeTableFormat.STANDARD);
            cases.add(Arguments.of("Base64 with URL decoding " + policy, standard.setDecodingPolicy(policy)));
            cases.add(Arguments.of("Base64 URL with standard decoding " + policy, urlSafe.setDecodingPolicy(policy)));
        }
        return cases.build();
    }

    /**
     * Supplies complete blocks and the padding, if any, that follows a lone digit in the next block.
     *
     * @return The codec name, builder, encoded block, decoded block, and padding.
     */
    static Stream<Arguments> singleTrailingDigitCases() {
        return Stream.of(
                Arguments.of("Base16", Base16.builder(), "66", "f", ""),
                Arguments.of("Base32", Base32.builder(), "MZXW6YTB", "fooba", ""),
                Arguments.of("Base32 padded", Base32.builder(), "MZXW6YTB", "fooba", "======="),
                Arguments.of("Base64", Base64.builder(), "Zm9v", "foo", ""),
                Arguments.of("Base64 padded", Base64.builder(), "Zm9v", "foo", "==="));
    }

    BaseNCodec codec;

    @BeforeEach
    void setUp() {
        codec = new BaseNCodec(0, 0, 0, 0) {
            @Override
            void decode(final byte[] array, final int i, final int length, final Context context) {
            }

            @Override
            void encode(final byte[] array, final int i, final int length, final Context context) {
            }

            @Override
            protected boolean isInAlphabet(final byte b) {
                return b == 'O' || b == 'K'; // allow OK
            }
        };
    }

    @Test
    void testBaseNCodec() {
        assertNotNull(codec);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("lineSeparatorBuilders")
    void testBuilderAlphabetChangeRestoresValidConfiguration(final String name, final AbstractBuilder<? extends BaseNCodec, ?> builder, final String expected) {
        final byte[] data = { 0 };
        builder.setLineLength(8).setLineSeparator((byte) '!', (byte) '\n').setPadding((byte) '~');
        final BaseNCodec original = builder.get();
        final byte[] alphabet = builder.getEncodeTable().clone();
        alphabet[0] = '!';
        alphabet[1] = '~';
        builder.setDecodeTable(new byte[0]).setLineSeparator((byte) 'A');
        assertThrows(IllegalArgumentException.class, builder::get);
        builder.setLineSeparator((byte) '\n').setPadding((byte) 'B');
        assertThrows(IllegalArgumentException.class, builder::get);
        builder.setLineSeparator((byte) 'A').setEncodeTable(alphabet);
        final BaseNCodec updated = builder.get();
        // Base64 retains the padding byte but omits padding with a custom encoding alphabet.
        assertEquals((byte) 'B', updated.pad);
        final String encoded = builder instanceof Base32.Builder ? "!!BBBBBBA" : "!!A";
        assertEquals(encoded, updated.encodeToString(data));
        assertArrayEquals(data, updated.decode(encoded));
        assertEquals(expected, original.encodeToString(data));
        assertArrayEquals(data, original.decode(expected));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("separatorAndPaddingBuilders")
    void testBuilderLineSeparatorAllBytes(final String name, final AbstractBuilder<?, ?> builder) {
        final BitSet reserved = alphabetBytes(builder, true);
        reserved.set('=');
        for (final int length : new int[] { 0, 1, 8 }) {
            builder.setLineLength(length);
            final boolean validates = length > 0 || builder instanceof Base64.Builder;
            for (int value = 0; value < 256; value++) {
                final String message = "Line length " + length + ", separator byte " + value;
                builder.setLineSeparator((byte) '!', (byte) value, (byte) '!');
                if (validates && reserved.get(value)) {
                    assertThrows(IllegalArgumentException.class, builder::get, message);
                } else {
                    assertDoesNotThrow(builder::get, message);
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("lineSeparatorBuilders")
    void testBuilderLineSeparatorChecksDecodeTableAndPadding(final String name, final AbstractBuilder<? extends BaseNCodec, ?> builder, final String expected) {
        final byte[] table = builder.getDecodeTable().clone();
        table['#'] = 0;
        builder.setDecodeTable(table).setPadding((byte) '~').setLineLength(8);
        for (final CodecPolicy policy : CodecPolicy.values()) {
            builder.setDecodingPolicy(policy).setLineSeparator((byte) '#');
            assertThrows(IllegalArgumentException.class, builder::get);
            builder.setLineSeparator((byte) '~');
            assertThrows(IllegalArgumentException.class, builder::get);
            builder.setLineSeparator((byte) '!', (byte) '\n');
            final BaseNCodec valid = builder.get();
            assertEquals(expected, valid.encodeToString(new byte[] { 0 }));
            assertArrayEquals(new byte[] { 0 }, valid.decode(expected));
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("lineSeparatorPolicies")
    void testBuilderLineSeparatorDefensiveCopy(final String name, final CodecPolicy policy, final AbstractBuilder<? extends BaseNCodec, ?> builder,
            final String expected) {
        final byte[] data = StringUtils.getBytesUtf8("foobar!");
        final byte[] separator = { '!', '?' };
        builder.setDecodingPolicy(policy).setLineLength(8).setLineSeparator(separator);
        separator[0] = '#';
        final BaseNCodec original = builder.get();
        separator[1] = '$';
        assertEquals(expected, original.encodeToString(data));
        assertArrayEquals(data, original.decode(expected));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("lineSeparatorPolicies")
    void testBuilderLineSeparatorNullRestoresDefault(final String name, final CodecPolicy policy, final AbstractBuilder<? extends BaseNCodec, ?> builder,
            final String expected) {
        final byte[] data = StringUtils.getBytesUtf8("foobar!");
        final BaseNCodec original = builder.setDecodingPolicy(policy).setLineLength(8).setLineSeparator((byte) '!', (byte) '?').get();
        assertSame(builder, builder.setLineSeparator(null));
        final BaseNCodec reset = builder.get();
        final String crlf = expected.replace("!?", "\r\n");
        assertEquals(crlf, reset.encodeToString(data));
        assertArrayEquals(data, reset.decode(crlf));
        assertEquals(expected, original.encodeToString(data));
        assertArrayEquals(data, original.decode(expected));
        if (policy == CodecPolicy.STRICT) {
            assertThrows(IllegalArgumentException.class, () -> reset.decode(expected));
            assertThrows(IllegalArgumentException.class, () -> original.decode(crlf));
        } else {
            assertArrayEquals(data, reset.decode(expected));
            assertArrayEquals(data, original.decode(crlf));
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("buildersWithUnmappedDigits")
    void testBuilderLineSeparatorRejectsUnmappedDigit(final String name, final AbstractBuilder<? extends BaseNCodec, ?> builder, final byte digit) {
        builder.setLineLength(8);
        assertFalse(builder.get().isInAlphabet(digit));
        builder.setLineSeparator((byte) '!', digit);
        for (final CodecPolicy policy : CodecPolicy.values()) {
            builder.setDecodingPolicy(policy);
            assertThrows(IllegalArgumentException.class, builder::get, policy.name());
        }
    }

    @Test
    void testBuilderLineSeparatorWithoutChunking() {
        final Base32.Builder base32 = Base32.builder().setDecodeTable(new byte[0]).setLineSeparator((byte) 'A');
        assertEquals("AA======", base32.get().encodeToString(new byte[] { 0 }));
        assertThrows(IllegalArgumentException.class, () -> base32.setLineLength(1).get());
        final Base64.Builder base64 = Base64.builder().setDecodeTable(new byte[0]).setLineSeparator((byte) 'A');
        assertThrows(IllegalArgumentException.class, base64::get);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("separatorAndPaddingBuilders")
    void testBuilderPaddingAllBytes(final String name, final AbstractBuilder<?, ?> builder) {
        final boolean base32 = builder instanceof Base32.Builder;
        final BitSet reserved = alphabetBytes(builder, base32);
        // Test CR and LF as padding bytes without a conflict with the default separator.
        builder.setLineSeparator(new byte[0]);
        for (int value = 0; value < 256; value++) {
            final String message = "Padding byte " + value;
            builder.setPadding((byte) value);
            if (reserved.get(value) || base32 && Character.isWhitespace(value)) {
                assertThrows(IllegalArgumentException.class, builder::get, message);
            } else {
                assertDoesNotThrow(builder::get, message);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("buildersWithUnmappedDigits")
    void testBuilderPaddingRejectsUnmappedDigit(final String name, final AbstractBuilder<? extends BaseNCodec, ?> builder, final byte digit) {
        assertFalse(builder.get().isInAlphabet(digit));
        builder.setPadding(digit);
        for (final CodecPolicy policy : CodecPolicy.values()) {
            builder.setDecodingPolicy(policy);
            assertThrows(IllegalArgumentException.class, builder::get, policy.name());
        }
    }

    @ParameterizedTest(name = "Base{0}")
    @MethodSource("decodeTableBuilders")
    void testBuilderSetDecodeTableAliases(final int radix, final AbstractBuilder<? extends BaseNCodec, ?> builder) {
        final byte[] data = { 0 };
        final byte[] encoded = builder.get().encode(data);
        final byte[] table = new byte[256];
        Arrays.fill(table, (byte) -1);
        table[encoded[0] & 0xff] = 0;
        table[128] = (byte) (radix - 1);
        table[255] = 0;
        assertSame(builder, builder.setDecodeTable(table));
        Arrays.fill(table, (byte) -1);
        final BaseNCodec custom = builder.get();
        assertTrue(custom.isInAlphabet((byte) 128));
        assertFalse(custom.isInAlphabet((byte) 127));
        assertArrayEquals(encoded, custom.encode(data));
        encoded[0] = (byte) 255;
        assertArrayEquals(data, custom.decode(encoded));
    }

    @ParameterizedTest(name = "Base{0} {1}")
    @MethodSource("decodeTablePolicies")
    void testBuilderSetDecodeTableCustomAlphabet(final int radix, final CodecPolicy policy, final AbstractBuilder<? extends BaseNCodec, ?> builder,
            final int value) {
        final byte[] alphabet = builder.getEncodeTable().clone();
        alphabet[radix - 1] = '~';
        builder.setDecodingPolicy(policy).setEncodeTable(alphabet);
        final byte[] data = { (byte) value };
        final byte[] encoded = builder.get().encode(data);
        assertEquals('~', encoded[0]);
        final byte[] table = new byte[128];
        Arrays.fill(table, (byte) -1);
        table[alphabet[0]] = 0;
        table['~'] = (byte) (radix - 1);
        table['#'] = (byte) (radix - 1);
        builder.setDecodeTable(table);
        final BaseNCodec custom = builder.get();
        assertTrue(custom.isInAlphabet((byte) '#'));
        assertArrayEquals(encoded, custom.encode(data));
        assertArrayEquals(data, custom.decode(encoded));
        encoded[0] = '#';
        if (policy == CodecPolicy.STRICT && (radix == 32 || radix == 64)) {
            assertThrows(IllegalArgumentException.class, () -> custom.decode(encoded));
        } else {
            assertArrayEquals(data, custom.decode(encoded));
        }
    }

    @ParameterizedTest(name = "Base{0}")
    @MethodSource("decodeTableBuilders")
    void testBuilderSetDecodeTableNull(final int radix, final AbstractBuilder<? extends BaseNCodec, ?> builder) {
        final byte[] data = { 0 };
        for (final boolean custom : new boolean[] { false, true }) {
            if (custom) {
                final byte[] alphabet = builder.getEncodeTable().clone();
                alphabet[0] = '!';
                builder.setEncodeTable(alphabet);
            }
            final byte[] encoded = builder.get().encode(data);
            builder.setDecodeTable(new byte[0]);
            final BaseNCodec previous = builder.get();
            assertSame(builder, builder.setDecodeTable(null));
            final BaseNCodec reset = builder.get();
            assertArrayEquals(encoded, reset.encode(data));
            assertArrayEquals(data, reset.decode(encoded));
            assertFalse(previous.isInAlphabet(encoded[0]));
        }
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("decodeTableResetAliases")
    void testBuilderSetDecodeTableNullRestoresAliases(final AbstractBuilder<? extends BaseNCodec, ?> builder, final String alias, final int expected) {
        final BaseNCodec previous = builder.get();
        assertFalse(previous.isInAlphabet((byte) alias.charAt(0)));
        builder.setDecodeTable(null);
        assertArrayEquals(new byte[] { (byte) expected }, builder.get().decode(alias));
        builder.setDecodingPolicy(CodecPolicy.STRICT);
        final BaseNCodec strict = builder.get();
        assertThrows(IllegalArgumentException.class, () -> strict.decode(alias));
    }

    @ParameterizedTest(name = "Base{0}")
    @MethodSource("decodeTableBuilders")
    void testBuilderSetDecodeTableRejectsInvalidValues(final int radix, final AbstractBuilder<? extends BaseNCodec, ?> builder) {
        final byte[] previous = { 0, (byte) (radix - 1) };
        builder.setDecodeTable(previous);
        final byte[] table = new byte[256];
        Arrays.fill(table, (byte) -1);
        for (final int digit : new int[] { Byte.MIN_VALUE, -2, radix, Byte.MAX_VALUE }) {
            table[255] = (byte) digit;
            assertThrows(IllegalArgumentException.class, () -> builder.setDecodeTable(table), "Digit " + digit);
            assertArrayEquals(previous, builder.getDecodeTable(), "An invalid table must not replace the previous table");
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("decodeTableRemappedDigits")
    void testBuilderSetDecodeTableRemappedDigits(final String name, final CodecPolicy policy, final AbstractBuilder<? extends BaseNCodec, ?> builder,
            final String suffix, final int valueA, final int valueB, final int valueC) {
        final byte[] table = builder.getDecodeTable().clone();
        table['A'] = 1;
        table['B'] = 0;
        final BaseNCodec codec = builder.setDecodingPolicy(policy).setDecodeTable(table).get();
        final byte[] a = { (byte) valueA };
        final byte[] b = { (byte) valueB };
        assertEquals("A" + suffix, codec.encodeToString(a));
        assertEquals("B" + suffix, codec.encodeToString(b));
        assertArrayEquals(new byte[] { (byte) valueC }, codec.decode("C" + suffix));
        if (policy == CodecPolicy.STRICT) {
            assertThrows(IllegalArgumentException.class, () -> codec.decode("A" + suffix));
            assertThrows(IllegalArgumentException.class, () -> codec.decode("B" + suffix));
        } else {
            assertArrayEquals(b, codec.decode("A" + suffix));
            assertArrayEquals(a, codec.decode("B" + suffix));
        }
    }

    @ParameterizedTest(name = "Base{0} {1}")
    @MethodSource("decodeTablePolicies")
    void testBuilderSetDecodeTableReplacedByAlphabet(final int radix, final CodecPolicy policy, final AbstractBuilder<? extends BaseNCodec, ?> builder,
            final int value) {
        builder.setDecodingPolicy(policy).setDecodeTable(new byte[] { 0 });
        final BaseNCodec previous = builder.get();
        final byte[] alphabet = builder.getEncodeTable().clone();
        alphabet[radix - 1] = '~';
        builder.setEncodeTable(alphabet);
        final BaseNCodec replacement = builder.get();
        final byte[] data = { (byte) value };
        final byte[] encoded = replacement.encode(data);
        assertEquals('~', encoded[0]);
        assertArrayEquals(data, replacement.decode(encoded));
        assertFalse(replacement.isInAlphabet((byte) 0));
        assertTrue(previous.isInAlphabet((byte) 0));
        assertFalse(previous.isInAlphabet((byte) '~'));
    }

    @ParameterizedTest(name = "Base{0} {1}")
    @MethodSource("decodeTablePolicies")
    void testBuilderSetDecodeTableUnmappedBytes(final int radix, final CodecPolicy policy, final AbstractBuilder<? extends BaseNCodec, ?> builder,
            final int value) {
        final byte[] alphabet = builder.getEncodeTable();
        final byte[] table = new byte[128];
        Arrays.fill(table, (byte) -1);
        table[alphabet[0]] = 0;
        table[alphabet[radix - 1]] = (byte) (radix - 1);
        builder.setDecodingPolicy(policy).setDecodeTable(table);
        final BaseNCodec custom = builder.get();
        final byte[] data = { (byte) value };
        final byte[] encoded = custom.encode(data);
        assertArrayEquals(data, custom.decode(encoded));
        final byte[] prefixed = new byte[encoded.length + 1];
        System.arraycopy(encoded, 0, prefixed, 1, encoded.length);
        for (final int unmapped : new int[] { alphabet[1], table.length }) {
            final String message = "Unmapped byte " + unmapped;
            prefixed[0] = (byte) unmapped;
            assertFalse(custom.isInAlphabet(prefixed[0]), message);
            if (policy == CodecPolicy.LENIENT && (radix == 32 || radix == 64)) {
                assertArrayEquals(data, custom.decode(prefixed), message);
            } else {
                assertThrows(IllegalArgumentException.class, () -> custom.decode(prefixed), message);
                // Also replace a digit to keep the encoded length and padding valid.
                encoded[0] = (byte) unmapped;
                assertThrows(IllegalArgumentException.class, () -> custom.decode(encoded), message);
            }
        }
    }

    @Test
    void testContainsAlphabetOrPad() {
        assertFalse(codec.containsAlphabetOrPad(null));
        assertFalse(codec.containsAlphabetOrPad(new byte[]{}));
        assertTrue(codec.containsAlphabetOrPad("OK".getBytes()));
        assertTrue(codec.containsAlphabetOrPad("OK ".getBytes()));
        assertFalse(codec.containsAlphabetOrPad("ok ".getBytes()));
        assertTrue(codec.containsAlphabetOrPad(new byte[]{codec.pad}));
    }

    /**
     * Test the Context string representation has debugging info.
     * This is not part of the API and the test should be changed if the string
     * format is updated.
     */
    @Test
    void testContextToString() {
        final Context context = new Context();
        context.buffer = new byte[3];
        context.currentLinePos = 13;
        context.eof = true;
        context.ibitWorkArea = 777;
        context.lbitWorkArea = 999;
        context.modulus = 5;
        context.pos = 42;
        context.readPos = 981;
        final String text = context.toString();
        assertTrue(text.contains("[0, 0, 0]"));
        assertTrue(text.contains("13"));
        assertTrue(text.contains("true"));
        assertTrue(text.contains("777"));
        assertTrue(text.contains("999"));
        assertTrue(text.contains("5"));
        assertTrue(text.contains("42"));
        assertTrue(text.contains("981"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testDecodeNullAndEmptyInputs(final String name, final BaseNCodec decoder) {
        final byte[] empty = {};
        assertNull(decoder.decode((byte[]) null));
        assertNull(decoder.decode((String) null));
        assertSame(empty, decoder.decode(empty));
        assertArrayEquals(empty, decoder.decode(""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testDecodeNullObject(final String name, final BaseNCodec decoder) {
        assertThrows(DecoderException.class, () -> decoder.decode((Object) null), name);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("singleTrailingDigitCases")
    void testDecodeSingleTrailingDigit(final String name, final AbstractBuilder<? extends BaseNCodec, ?> builder, final String block, final String decoded,
            final String padding) {
        final BaseNCodec lenient = builder.setDecodingPolicy(CodecPolicy.LENIENT).get();
        final BaseNCodec strict = builder.setDecodingPolicy(CodecPolicy.STRICT).get();
        final byte[] expected = StringUtils.getBytesUsAscii(decoded);
        for (final byte digit : builder.getEncodeTable()) {
            final String tail = (char) digit + padding;
            final String input = block + tail;
            assertArrayEquals(BaseNCodec.EMPTY_BYTE_ARRAY, lenient.decode(tail), tail);
            assertArrayEquals(expected, lenient.decode(input), input);
            assertThrows(IllegalArgumentException.class, () -> strict.decode(tail), tail);
            assertThrows(IllegalArgumentException.class, () -> strict.decode(input), input);
        }
    }

    /**
     * Tests that zero-length input preserves buffered output and partial input at every split of an encoded message.
     *
     * @param name    The codec configuration.
     * @param decoder The codec to test.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testDecodeZeroLengthPreservesState(final String name, final BaseNCodec decoder) {
        final byte[] expected = StringUtils.getBytesUsAscii("Hello World");
        final byte[] encoded = decoder.encode(expected);
        final byte[][] buffers = { encoded, BaseNCodec.EMPTY_BYTE_ARRAY };
        for (int split = 0; split <= encoded.length; split++) {
            final String message = name + " at split " + split;
            final Context context = new Context();
            decoder.decode(encoded, 0, split, context);
            final int available = decoder.available(context);
            final boolean eof = context.eof;
            for (final byte[] buffer : buffers) {
                decoder.decode(buffer, 0, 0, context);
                assertEquals(available, decoder.available(context), message);
                assertEquals(eof, context.eof, message);
            }
            decoder.decode(encoded, split, encoded.length - split, context);
            decoder.decode(encoded, 0, BaseNCodec.EOF, context);
            final byte[] actual = new byte[decoder.available(context)];
            assertEquals(expected.length, decoder.readResults(actual, 0, actual.length, context), message);
            assertArrayEquals(expected, actual, message);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testEncodeInvalidRange(final String name, final BaseNCodec encoder) {
        final byte[] data = { 1, 2, 3 };
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, -1, 0));
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, 0, -1));
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, 0, Integer.MIN_VALUE));
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, data.length + 1, 0));
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, data.length, 1));
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, 1, data.length));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testEncodeNullAndEmptyArrays(final String name, final BaseNCodec encoder) {
        final byte[] empty = {};
        assertNull(encoder.encode(null));
        assertNull(encoder.encode(null, 0, 1));
        assertSame(empty, encoder.encode(empty));
        assertSame(empty, encoder.encode(empty, 0, 1));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testEncodeOffsetPlusLengthOverflow(final String name, final BaseNCodec encoder) {
        final byte[] data = { 1, 2, 3 };
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, Integer.MAX_VALUE, 1));
        assertThrowsExactly(IndexOutOfBoundsException.class, () -> encoder.encode(data, 1, Integer.MAX_VALUE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testEncodeValidRanges(final String name, final BaseNCodec encoder) {
        final byte[] data = StringUtils.getBytesUsAscii("Hello World");
        for (int offset = 0; offset <= data.length; offset++) {
            for (int end = offset; end <= data.length; end++) {
                final byte[] expected = encoder.encode(Arrays.copyOfRange(data, offset, end));
                assertArrayEquals(expected, encoder.encode(data, offset, end - offset), name + ", offset=" + offset + ", end=" + end);
            }
        }
    }

    @Test
    void testEnsureBufferSize() {
        final BaseNCodec ncodec = new NoOpBaseNCodec();
        final Context context = new Context();
        assertNull(context.buffer, "Initial buffer should be null");

        // Test initialization
        context.pos = 76979;
        context.readPos = 273;
        ncodec.ensureBufferSize(0, context);
        assertNotNull(context.buffer, "buffer should be initialized");
        assertEquals(ncodec.getDefaultBufferSize(), context.buffer.length, "buffer should be initialized to default size");
        assertEquals(0, context.pos, "context position");
        assertEquals(0, context.readPos, "context read position");

        // Test when no expansion is required
        ncodec.ensureBufferSize(1, context);
        assertEquals(ncodec.getDefaultBufferSize(), context.buffer.length, "buffer should not expand unless required");

        // Test expansion
        int length = context.buffer.length;
        context.pos = length;
        int extra = 1;
        ncodec.ensureBufferSize(extra, context);
        assertTrue(context.buffer.length >= length + extra, "buffer should expand");

        // Test expansion beyond double the buffer size.
        // Hits the edge case where the required capacity is more than the default expansion.
        length = context.buffer.length;
        context.pos = length;
        extra = length * 10;
        ncodec.ensureBufferSize(extra, context);
        assertTrue(context.buffer.length >= length + extra, "buffer should expand beyond double capacity");
    }

    /**
     * Test to expand to beyond the max buffer size.
     *
     * <p>
     * Note: If the buffer is required to expand to above the max buffer size it may not work
     * on all VMs and may have to be annotated with @Ignore.
     * </p>
     */
    @Test
    void testEnsureBufferSizeExpandsToBeyondMaxBufferSize() {
        assertEnsureBufferSizeExpandsToMaxBufferSize(true);
    }

    /**
     * Test to expand to the max buffer size.
     */
    @Test
    void testEnsureBufferSizeExpandsToMaxBufferSize() {
        assertEnsureBufferSizeExpandsToMaxBufferSize(false);
    }

    @Test
    void testEnsureBufferSizeThrowsOnOverflow() {
        final BaseNCodec ncodec = new NoOpBaseNCodec();
        final Context context = new Context();

        final int length = 10;
        context.buffer = new byte[length];
        context.pos = length;
        final int extra = Integer.MAX_VALUE;
        assertThrows(OutOfMemoryError.class, () -> ncodec.ensureBufferSize(extra, context));
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 3, 4, 5, 6, 9, 10, 11 })
    void testGetEncodedLength(final int length) {
        final byte[] input = new byte[length];
        final Base32 base32 = Base32.builder().setLineLength(16).get();
        final Base64 base64 = Base64.builder().setLineLength(8).setLineSeparator((byte) '\n').get();
        assertEquals(base32.encode(input).length, base32.getEncodedLength(input));
        assertEquals(base64.encode(input).length, base64.getEncodedLength(input));
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MAX_VALUE - 4, Integer.MAX_VALUE - 3, Integer.MAX_VALUE - 2, Integer.MAX_VALUE - 1, Integer.MAX_VALUE })
    void testGetEncodedLengthLargeBase32Inputs(final int length) {
        final long blocks = length / 5 + (length % 5 == 0 ? 0 : 1);
        assertEquals(blocks * 8, new Base32().getEncodedLengthWithPadding(length));
        assertEquals(blocks * 10, Base32.builder().setLineLength(8).get().getEncodedLengthWithPadding(length));
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MAX_VALUE - 3, Integer.MAX_VALUE - 2, Integer.MAX_VALUE - 1, Integer.MAX_VALUE })
    void testGetEncodedLengthLargeBase64Inputs(final int length) {
        final long blocks = length / 3 + (length % 3 == 0 ? 0 : 1);
        assertEquals(blocks * 4, new Base64().getEncodedLengthWithPadding(length));
        assertEquals(blocks * 6, Base64.builder().setLineLength(4).get().getEncodedLengthWithPadding(length));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("org.apache.commons.codec.binary.BaseNCodecInputStreamTest#codecs")
    void testGetEncodedLengthNull(final String name, final BaseNCodec encoder) {
        assertThrows(NullPointerException.class, () -> encoder.getEncodedLength(null), name);
    }

    @ParameterizedTest
    @ValueSource(ints = { Integer.MIN_VALUE, -1 })
    void testGetEncodedLengthWithPaddingNegative(final int length) {
        assertThrows(IllegalArgumentException.class, () -> new Base32().getEncodedLengthWithPadding(length));
    }

    //
//    @Test
//    void testEncodeObject() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testEncodeToString() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testDecodeObject() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testDecodeString() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testDecodeByteArray() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testEncodeByteArray() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testEncodeAsString() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testEncodeByteArrayIntInt() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testDecodeByteArrayIntInt() {
//        fail("Not yet implemented");
//    }
//
    @Test
    void testIsInAlphabetByte() {
        assertFalse(codec.isInAlphabet((byte) 0));
        assertFalse(codec.isInAlphabet((byte) 'a'));
        assertTrue(codec.isInAlphabet((byte) 'O'));
        assertTrue(codec.isInAlphabet((byte) 'K'));
    }

    @Test
    void testIsInAlphabetByteArrayBoolean() {
        assertTrue(codec.isInAlphabet(new byte[] {}, false));
        assertTrue(codec.isInAlphabet(new byte[] { 'O' }, false));
        assertFalse(codec.isInAlphabet(new byte[] { 'O', ' ' }, false));
        assertFalse(codec.isInAlphabet(new byte[] { ' ' }, false));
        assertTrue(codec.isInAlphabet(new byte[] {}, true));
        assertTrue(codec.isInAlphabet(new byte[] { 'O' }, true));
        assertTrue(codec.isInAlphabet(new byte[] { 'O', ' ' }, true));
        assertTrue(codec.isInAlphabet(new byte[] { ' ' }, true));
    }

    @ParameterizedTest(name = "Base{0}")
    @MethodSource("decodeTableBuilders")
    void testIsInAlphabetCustomDecodeTable(final int radix, final AbstractBuilder<? extends BaseNCodec, ?> builder) {
        if (radix == 32) {
            // Base32 rejects padding bytes mapped to a digit.
            builder.setPadding((byte) '~');
        }
        final byte[] table = new byte[128];
        Arrays.fill(table, (byte) -1);
        table['='] = 0;
        table['\t'] = 0;
        final BaseNCodec custom = builder.setDecodeTable(table).get();
        assertTrue(custom.isInAlphabet((byte) '='));
        assertAlphabetMembership(custom, "=\t", true, true);
        assertAlphabetMembership(custom, "A", false, false);
    }

    @ParameterizedTest(name = "Base{0}")
    @MethodSource("decodeTableBuilders")
    void testIsInAlphabetCustomPadding(final int radix, final AbstractBuilder<? extends BaseNCodec, ?> builder) {
        if (radix == 45) {
            assertThrows(UnsupportedOperationException.class, () -> builder.setPadding((byte) '~'));
            assertAlphabetMembership(builder.get(), "AA~~", false, false);
        } else {
            final BaseNCodec custom = builder.setPadding((byte) '~').get();
            assertAlphabetMembership(custom, "AA~~", false, true);
            assertAlphabetMembership(custom, "AA==", false, false);
            if (radix == 16 || radix == 58) {
                assertThrows(IllegalArgumentException.class, () -> custom.decode("AA~~"));
            }
        }
    }

    @ParameterizedTest(name = "Base{0} {1}")
    @MethodSource("decodeTablePolicies")
    void testIsInAlphabetDecodingPolicy(final int radix, final CodecPolicy policy, final AbstractBuilder<? extends BaseNCodec, ?> builder, final int value) {
        final BaseNCodec instance = builder.setDecodingPolicy(policy).get();
        assertAlphabetMembership(instance, "", true, true);
        assertAlphabetMembership(instance, "A==A", false, radix != 45);
        assertAlphabetMembership(instance, "A A", radix == 45, true);
        for (char ch = 0; ch < ' '; ch++) {
            assertAlphabetMembership(instance, "A" + ch + "A", false, Character.isWhitespace(ch));
        }
        assertAlphabetMembership(instance, "A!A", false, false);
        if (radix == 16 || radix == 58) {
            assertThrows(IllegalArgumentException.class, () -> instance.decode("A==A"));
        }

        final byte[] data = { (byte) value };
        final String input = "\t" + instance.encodeToString(data);
        assertTrue(instance.isInAlphabet(input));
        if (policy == CodecPolicy.LENIENT && (radix == 32 || radix == 64)) {
            assertArrayEquals(data, instance.decode(input));
        } else {
            assertThrows(IllegalArgumentException.class, () -> instance.decode(input));
        }
    }

    @Test
    void testIsInAlphabetString() {
        assertTrue(codec.isInAlphabet("OK"));
        assertTrue(codec.isInAlphabet("O=K= \t\n\r"));
    }

    @ParameterizedTest(name = "Base{0}")
    @MethodSource("decodeTableBuilders")
    void testIsInAlphabetStringUtf8(final int radix, final AbstractBuilder<? extends BaseNCodec, ?> builder) {
        final byte[] table = new byte[256];
        Arrays.fill(table, (byte) -1);
        table[0xc3] = 0;
        table[0xa9] = 1;
        final BaseNCodec custom = builder.setDecodeTable(table).get();
        assertAlphabetMembership(custom, "\u00e9", true, true); // C3 A9
        assertAlphabetMembership(custom, "\u00e8", false, false); // C3 A8
        assertAlphabetMembership(custom, "\u00a9", false, false); // C2 A9
    }

    //    @Test
//    void testHasData() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testAvail() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testEnsureBufferSize() {
//        fail("Not yet implemented");
//    }
//
//    @Test
//    void testReadResults() {
//        fail("Not yet implemented");
//    }
//
    @Test
    void testProvidePaddingByte() {
        // Given
        codec = new BaseNCodec(0, 0, 0, 0, (byte) 0x25) {
            @Override
            void decode(final byte[] array, final int i, final int length, final Context context) {
                // no-op
            }

            @Override
            void encode(final byte[] array, final int i, final int length, final Context context) {
                // no-op
            }

            @Override
            protected boolean isInAlphabet(final byte b) {
                return b == 'O' || b == 'K'; // allow OK
            }
        };

        // When
        final byte actualPaddingByte = codec.pad;

        // Then
        assertEquals(0x25, actualPaddingByte);
    }
}
