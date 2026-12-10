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
package tv.phantombot.app;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * Checks which of the bot's JVM options are passed on to the archive dump
 *
 * @author mcawful
 */
class ClassDataArchiveServiceTest {

    /**
     * The heap, pointer, object header, garbage collector and module options are kept; the others, such as logging, are dropped
     */
    @Test
    void keepsTheOptionsThatShapeTheArchive() {
        List<String> bot = List.of("--add-exports=java.base/sun.security.x509=ALL-UNNAMED", "-Duser.language=en", "-XX:MaxHeapFreeRatio=10",
                "-XX:+UseG1GC", "-XX:+UseStringDeduplication", "-XX:SharedArchiveFile=PhantomBot.jsa", "--enable-native-access=ALL-UNNAMED",
                "-Xlog:cds=off", "-Xlog:aot=off", "-Xmx2g", "-Xms256m", "-XX:MaxRAMPercentage=50", "-XX:-UseCompressedOops",
                "-XX:ObjectAlignmentInBytes=16", "-XX:+UseCompactObjectHeaders", "-XX:+UseZGC", "--add-opens=java.base/java.lang=ALL-UNNAMED",
                "-Dinteractive");
        assertEquals(List.of("--add-exports=java.base/sun.security.x509=ALL-UNNAMED", "-XX:+UseG1GC", "--enable-native-access=ALL-UNNAMED",
                "-Xmx2g", "-Xms256m", "-XX:MaxRAMPercentage=50", "-XX:-UseCompressedOops", "-XX:ObjectAlignmentInBytes=16",
                "-XX:+UseCompactObjectHeaders", "-XX:+UseZGC", "--add-opens=java.base/java.lang=ALL-UNNAMED"),
                ClassDataArchiveService.layoutOptions(bot));
    }
}
