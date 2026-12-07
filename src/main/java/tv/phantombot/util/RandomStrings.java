/*
 * Copyright (C) 2016-2026 phantombot.github.io/PhantomBot
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package tv.phantombot.util;

import java.security.SecureRandom;

/**
 * Makes random strings of letters and digits, such as passwords and tokens
 *
 * @author mcawful
 */
public final class RandomStrings {

    private static final String ALLOWED = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    private static final String SPECIAL = "-._~";

    private RandomStrings() {
    }

    /**
     * Makes a random string of letters and digits
     *
     * @param length the length
     * @return the string
     */
    public static String generate(int length) {
        return generate(length, false);
    }

    /**
     * Makes a random string of letters and digits, and optionally the characters {@code -._~}
     *
     * @param length the length
     * @param allowSpecial {@code true} to also use {@code -._~}
     * @return the string
     */
    public static String generate(int length, boolean allowSpecial) {
        char[] randomChars = (allowSpecial ? ALLOWED + SPECIAL : ALLOWED).toCharArray();
        char[] randomBuffer = new char[length];
        SecureRandom random = new SecureRandom();

        for (int i = 0; i < randomBuffer.length; i++) {
            randomBuffer[i] = randomChars[random.nextInt(randomChars.length)];
        }

        return new String(randomBuffer);
    }
}
