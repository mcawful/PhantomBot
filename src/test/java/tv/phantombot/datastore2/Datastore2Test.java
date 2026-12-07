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
package tv.phantombot.datastore2;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

import tv.phantombot.util.Reflect;

/**
 * Checks where {@link Datastore2} looks for the jar of a custom driver
 *
 * @author mcawful
 */
class Datastore2Test {

    /**
     * The jar is {@code datastores/<className>.jar} in the bot folder, as a file address the class loader can open
     *
     * @throws MalformedURLException if the address can not be built
     * @throws URISyntaxException if the address is not a valid URI
     */
    @Test
    void customDriverJarIsInTheDatastoresFolder() throws MalformedURLException, URISyntaxException {
        URL url = Datastore2.customDriverJar("MyStore");

        assertEquals("file", url.getProtocol());
        assertEquals(Paths.get(Reflect.GetExecutionPath(), "datastores", "MyStore.jar").toAbsolutePath().normalize(),
                Path.of(url.toURI()).toAbsolutePath().normalize());
    }
}
