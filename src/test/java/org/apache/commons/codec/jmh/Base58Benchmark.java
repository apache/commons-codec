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

package org.apache.commons.codec.jmh;

import java.math.BigInteger;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.TimeUnit;

import org.apache.commons.codec.binary.Base58;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

/**
 * Benchmarks the byte array operations of {@link Base58}.
 *
 * <p>
 * Run all benchmarks with {@code mvn -Pbenchmark clean test}. To select one method, add {@code -Dbenchmark=Base58Benchmark.getEncodedLength}, for example.
 * Commons Parent writes the results to {@code target/jmh-result.<filter>.json}. The default filter is {@code org.apache}.
 * The benchmark profile skips unit tests. Run {@code mvn clean test checkstyle:check} separately to test the library.
 * </p>
 *
 * <p>
 * The size is the number of binary bytes before encoding, including any leading zeros. Each operation cycles through the same reproducible inputs.
 * Decoding uses the corresponding Base58 bytes prepared during setup.
 * </p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@Fork(value = 2, jvmArgsAppend = { "-Xms256m", "-Xmx256m" })
@Warmup(iterations = 3, time = 300, timeUnit = TimeUnit.MILLISECONDS)
@Measurement(iterations = 5, time = 300, timeUnit = TimeUnit.MILLISECONDS)
@State(Scope.Thread)
public class Base58Benchmark {

    /**
     * Input distributions for the three operations.
     */
    public enum Pattern {
        /**
         * Uniformly distributed bytes.
         */
        RANDOM,

        /**
         * Random bytes with the first half set to zero.
         */
        LEADING_ZEROS,

        /**
         * Values immediately below, at, and above a power of 58.
         */
        POWER_OF_58
    }

    /**
     * A power of two so the cursor can wrap with a bit mask.
     */
    private static final int SAMPLE_COUNT = 64;

    @Param
    private Pattern pattern;

    @Param({ "25", "32", "256", "8192" })
    private int size;

    private final byte[][] binary = new byte[SAMPLE_COUNT][];
    private final byte[][] encoded = new byte[SAMPLE_COUNT][];
    private Base58 codec;
    private int index;

    /**
     * Benchmarks {@link Base58#decode(byte[])}.
     *
     * @return The decoded bytes.
     */
    @Benchmark
    public byte[] decode() {
        return codec.decode(encoded[nextIndex()]);
    }

    /**
     * Benchmarks {@link Base58#encode(byte[])}.
     *
     * @return The Base58 bytes.
     */
    @Benchmark
    public byte[] encode() {
        return codec.encode(binary[nextIndex()]);
    }

    /**
     * Benchmarks {@link Base58#getEncodedLength(byte[])}.
     *
     * @return The encoded length.
     */
    @Benchmark
    public long getEncodedLength() {
        return codec.getEncodedLength(binary[nextIndex()]);
    }

    /**
     * Gets the next sample index, cycling through the precomputed inputs.
     *
     * @return The sample index.
     */
    private int nextIndex() {
        return index++ & (SAMPLE_COUNT - 1);
    }

    /**
     * Prepares and verifies the samples outside the timed operations.
     */
    @Setup
    public void setup() {
        // Encoding an 8192-byte input can exceed the default decode limit.
        codec = Base58.builder().setMaxDecodeLength(2 * size).get();
        final Random random = new Random(58);
        final int exponent = (int) (size * Byte.SIZE * Math.log(2) / Math.log(58));
        final BigInteger power = BigInteger.valueOf(58).pow(exponent);
        for (int i = 0; i < SAMPLE_COUNT; i++) {
            final byte[] input = new byte[size];
            if (pattern == Pattern.POWER_OF_58) {
                // Exercise the exact comparison in getEncodedLength() on both sides of a digit boundary.
                final byte[] magnitude = power.add(BigInteger.valueOf(i % 3 - 1)).toByteArray();
                // Skip the optional sign byte in the positive BigInteger representation.
                final int offset = magnitude[0] == 0 ? 1 : 0;
                final int length = magnitude.length - offset;
                System.arraycopy(magnitude, offset, input, size - length, length);
            } else {
                random.nextBytes(input);
                if (pattern == Pattern.LEADING_ZEROS) {
                    Arrays.fill(input, 0, size / 2, (byte) 0);
                }
            }
            binary[i] = input;
            encoded[i] = codec.encode(input);
            if (codec.getEncodedLength(input) != encoded[i].length || !Arrays.equals(input, codec.decode(encoded[i]))) {
                throw new IllegalStateException("Invalid Base58 sample " + i);
            }
        }
    }
}
