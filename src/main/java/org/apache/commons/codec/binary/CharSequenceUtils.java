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

import java.util.Objects;

/**
 * <p>
 * Operations on {@link CharSequence} that are {@code null} safe.
 * </p>
 * <p>
 * Copied from Apache Commons Lang r1586295 on April 10, 2014 (day of 3.3.2 release).
 * </p>
 *
 * @see CharSequence
 * @since 1.10
 */
public class CharSequenceUtils {

    /**
     * Tests whether two characters match using Unicode case-insensitive comparison, following {@link String#regionMatches(boolean, int, String, int, int)}.
     *
     * @param c1 The first character.
     * @param c2 The second character.
     * @return {@code true} if the characters match ignoring case, {@code false} otherwise.
     */
    static boolean charsMatchIgnoreCase(final char c1, final char c2) {
        final char u1 = Character.toUpperCase(c1);
        final char u2 = Character.toUpperCase(c2);
        if (u1 == u2) {
            return true;
        }
        return Character.toLowerCase(u1) == Character.toLowerCase(u2);
    }

    /**
     * Green implementation of regionMatches.
     *
     * <p>
     * Validates bounds before comparing characters so out-of-range offsets or lengths return {@code false} consistently with {@link String#regionMatches}.
     * </p>
     *
     * @param cs         The {@code CharSequence} to be processed.
     * @param ignoreCase whether or not to be case-insensitive.
     * @param thisStart  The index to start on the {@code cs} CharSequence.
     * @param substring  The {@code CharSequence} to be looked for.
     * @param start      The index to start on the {@code substring} CharSequence.
     * @param length     character length of the region.
     * @return whether the region matched.
     */
    static boolean regionMatches(final CharSequence cs, final boolean ignoreCase, final int thisStart,
            final CharSequence substring, final int start, final int length) {
        Objects.requireNonNull(cs, "cs");
        Objects.requireNonNull(substring, "substring");
        if (cs instanceof String && substring instanceof String) {
            return ((String) cs).regionMatches(ignoreCase, thisStart, (String) substring, start, length);
        }
        if (thisStart < 0 || start < 0 || length < 0) {
            return false;
        }
        if (cs.length() - thisStart < length || substring.length() - start < length) {
            return false;
        }
        int index1 = thisStart;
        int index2 = start;
        int tmpLen = length;
        while (tmpLen-- > 0) {
            final char c1 = cs.charAt(index1++);
            final char c2 = substring.charAt(index2++);
            if (c1 == c2) {
                continue;
            }
            if (!ignoreCase || !charsMatchIgnoreCase(c1, c2)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Consider private.
     *
     * @deprecated Will be private in the next major version.
     */
    @Deprecated
    public CharSequenceUtils() {
        // empty
    }
}