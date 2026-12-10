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
package tv.phantombot.web.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks which {@code Accept-Encoding} values count as asking for compression: those Netty's compressor answers with gzip or deflate
 *
 * @author mcawful
 */
class AcceptsCompressionTest {

    private static Stream<Arguments> values() {
        return Stream.of(
                Arguments.of(null, false),
                Arguments.of("", false),
                Arguments.of("identity", false),
                Arguments.of("br", false),
                Arguments.of("zstd, br", false),
                Arguments.of("GZIP", false),
                Arguments.of("gzip", true),
                Arguments.of("deflate", true),
                Arguments.of("*", true),
                Arguments.of("br, gzip;q=0.8", true),
                Arguments.of("gzip, deflate, br, zstd", true)
        );
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("values")
    void matchesNetty(String acceptEncoding, boolean expected) {
        assertEquals(expected, HttpServerPageHandler.acceptsCompression(acceptEncoding));
    }
}
