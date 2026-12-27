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

import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

/**
 * GNU libc crypt(3) compatible hash method.
 * <p>
 * See {@link #crypt(String, String)} for further details.
 * </p>
 * <p>
 * This class is immutable and thread-safe.
 * </p>
 *
 * @since 1.7
 */
public class Crypt {

    /**
     * Encrypts a password in a crypt(3) compatible way.
     * <p>
     * A random salt and the default algorithm (currently SHA-512) are used. See {@link #crypt(String, String)} for details.
     * </p>
     * <p>
     * A salt is generated for you using {@link SecureRandom}.
     * </p>
     *
     * @param keyBytes The plaintext password.
     * @return The hash value.
     * @throws IllegalArgumentException Thrown if a {@link NoSuchAlgorithmException} is caught.
     */
    public static String crypt(final byte[] keyBytes) {
        return crypt(keyBytes, null);
    }

    /**
     * Hashes a password using the algorithm selected by the salt.
     *
     * <p>
     * If no salt is provided, a random salt and the default algorithm (currently SHA-512) will be used. See {@link #crypt(String, String)} for details.
     * </p>
     *
     * @param keyBytes The plaintext password.
     * @param salt     The salt or complete hash as described in {@link #crypt(String, String)}, or {@code null} to generate a salt for SHA-512.
     * @return The complete hash including the salt.
     * @throws IllegalArgumentException Thrown if the salt does not match the allowed pattern.
     * @throws IllegalArgumentException Thrown if a {@link NoSuchAlgorithmException} is caught.
     */
    public static String crypt(final byte[] keyBytes, final String salt) {
        if (salt == null) {
            return Sha2Crypt.sha512Crypt(keyBytes);
        }
        if (salt.startsWith(Sha2Crypt.SHA512_PREFIX)) {
            return Sha2Crypt.sha512Crypt(keyBytes, salt);
        }
        if (salt.startsWith(Sha2Crypt.SHA256_PREFIX)) {
            return Sha2Crypt.sha256Crypt(keyBytes, salt);
        }
        if (salt.startsWith(Md5Crypt.MD5_PREFIX)) {
            return Md5Crypt.md5Crypt(keyBytes, salt);
        }
        return UnixCrypt.crypt(keyBytes, salt);
    }

    /**
     * Calculates the digest using the strongest crypt(3) algorithm.
     * <p>
     * A random salt and the default algorithm (currently SHA-512) are used.
     * </p>
     * <p>
     * A salt is generated for you using {@link SecureRandom}.
     * </p>
     *
     * @see #crypt(String, String)
     * @param key The plaintext password.
     * @return The hash value.
     * @throws IllegalArgumentException Thrown if a {@link NoSuchAlgorithmException} is caught.
     */
    public static String crypt(final String key) {
        return crypt(key, null);
    }

    /**
     * Hashes a password using the algorithm selected by the salt.
     *
     * <p>
     * The lengths below apply to the salt field, excluding the prefix and any {@code rounds=} setting.
     * </p>
     * <ul>
     * <li>SHA-512 uses the {@code $6$} prefix and up to 16 salt characters.</li>
     * <li>SHA-256 uses the {@code $5$} prefix and up to 16 salt characters.</li>
     * <li>MD5 uses the {@code $1$} prefix and up to 8 salt characters.</li>
     * <li>An unprefixed salt selects traditional DES crypt, which uses the first two salt characters and the first eight password bytes.</li>
     * </ul>
     *
     * <p>
     * This method does not recognize the prefixes {@code $apr1$} and {@code $2a$}.
     * </p>
     *
     * <p>
     * For SHA-256 and SHA-512, an optional {@code rounds=N$} setting may immediately follow the prefix, as in {@code $5$rounds=10000$abcd}.
     * The salt field uses characters from {@code [a-zA-Z0-9./]}. In a prefixed hash, a {@code $} separates the salt field from the hash value.
     * You can supply a complete hash as the salt to verify a password.
     * </p>
     *
     * <pre>
     * storedPwd.equals(crypt(enteredPwd, storedPwd))
     * </pre>
     *
     * <p>
     * Treat a complete crypt string as untrusted input when verifying passwords. {@link Sha2Crypt} limits caller-supplied work factors to 1,000,000 rounds
     * by default. Applications that deliberately need a higher limit can set the {@code org.apache.commons.codec.digest.Sha2Crypt.roundsMax} system property,
     * up to the crypt specification maximum, and should apply their own authentication timeouts and resource controls.
     * </p>
     *
     * <p>
     * SHA-256 and SHA-512 plaintext is limited to 4096 bytes by default because SHA-crypt has a quadratic input-length step. Applications that deliberately need a
     * higher limit can set the {@code org.apache.commons.codec.digest.Sha2Crypt.keyMax} system property. This property is intended for trusted JVM configuration only.
     * </p>
     *
     * <p>
     * The result contains the algorithm prefix, the effective round count if specified, the salt, a {@code $} separator, and the hash value.
     * DES results contain only the salt and hash value. The following lengths assume a maximum-length salt and no explicit round count.
     * </p>
     * <ul>
     * <li>SHA-512: 106 chars</li>
     * <li>SHA-256: 63 chars</li>
     * <li>MD5: 34 chars</li>
     * <li>DES: 13 chars</li>
     * </ul>
     * <p>
     * Example:
     * </p>
     *
     * <pre>
     *      crypt("secret", "$1$xxxx") =&gt; "$1$xxxx$aMkevjfEIpa35Bh3G4bAc."
     *      crypt("secret", "xx") =&gt; "xxWAum7tHdIUw"
     * </pre>
     * <p>
     * This method comes in a variation that accepts a byte[] array to support input strings that are not encoded in UTF-8 but for example in ISO-8859-1 where
     * equal characters result in different byte values.
     * </p>
     *
     * @param key  The plaintext password.
     * @param salt The salt or complete hash in one of the formats above, or {@code null} to generate a salt for SHA-512 using {@link SecureRandom}.
     * @return The complete hash including the salt.
     * @throws IllegalArgumentException Thrown if the salt does not match the allowed pattern.
     * @throws IllegalArgumentException Thrown if a {@link NoSuchAlgorithmException} is caught.
     * @see "The man page of the libc crypt (3) function."
     */
    public static String crypt(final String key, final String salt) {
        return crypt(key.getBytes(StandardCharsets.UTF_8), salt);
    }

    /**
     * TODO Make private in 2.0.
     *
     * @deprecated TODO Make private in 2.0.
     */
    @Deprecated
    public Crypt() {
        // empty
    }
}
