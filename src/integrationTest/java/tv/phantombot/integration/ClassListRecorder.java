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
package tv.phantombot.integration;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.json.JSONObject;

/**
 * Records the classes the bot loads while it starts, for the class data sharing archive: starts the built bot in a temporary
 * folder as the integration tests do, with {@code -XX:DumpLoadedClassList}, loads the pages a person opens first, then stops it
 * <p>
 * Usage: {@code ClassListRecorder <output file>}, with the {@code phantombot.jar} and {@code phantombot.lib} system properties
 * that the integration tests use
 *
 * @author mcawful
 */
public final class ClassListRecorder {

    /**
     * The pages loaded while recording, with their extra request headers
     */
    private static final List<Map.Entry<String, Map<String, String>>> PAGES = List.of(
            Map.entry("/presence", Map.of()),
            Map.entry("/panel/login/", Map.of()),
            Map.entry("/panel/vendors/jquery/jquery.min.js", Map.of()),
            Map.entry("/panel/", Map.of("Cookie", "panellogin=" + Base64.getEncoder().encodeToString(
                    (ThrowawayBot.PANEL_USER + ":" + ThrowawayBot.panelPasswordDigest()).getBytes(StandardCharsets.UTF_8)))),
            Map.entry("/authcheck", Map.of("webauth", ThrowawayBot.WEBAUTH)));

    private ClassListRecorder() {
    }

    /**
     * Records the class list
     *
     * @param args the output file
     * @throws IOException if the bot can not be started or the list can not be written
     * @throws InterruptedException if interrupted while waiting for the bot
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        Path output = Paths.get(args[0]).toAbsolutePath();
        Files.createDirectories(output.getParent());
        try (ThrowawayBot bot = ThrowawayBot.prepare(Map.of())) {
            Path list = bot.folder().resolve("PhantomBot.classlist");
            Files.writeString(bot.folder().resolve("java.opt"), System.lineSeparator() + "-XX:DumpLoadedClassList=" + list + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.APPEND);
            bot.start();
            for (Map.Entry<String, Map<String, String>> page : PAGES) {
                HttpRequest.Builder request = HttpRequest.newBuilder(bot.uri(page.getKey())).timeout(Duration.ofSeconds(20));
                page.getValue().forEach(request::header);
                HttpResponse<Void> response = bot.client().send(request.build(), HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() != 200) {
                    throw new IOException(page.getKey() + " answered " + response.statusCode());
                }
            }
            try (PanelSocket socket = PanelSocket.open(bot, ThrowawayBot.WEBAUTH)) {
                JSONObject answer = socket.send(new JSONObject().put("version", "classlist"), Duration.ofSeconds(20));
                if (answer == null || !answer.has("version-data")) {
                    throw new IOException("The panel socket did not answer the version request: " + answer);
                }
            }
            if (bot.stop() != 0) {
                throw new IOException("The bot did not stop cleanly:" + System.lineSeparator() + bot.consoleTail());
            }
            Files.copy(list, output, StandardCopyOption.REPLACE_EXISTING);
            System.out.println("Recorded " + Files.readAllLines(list, StandardCharsets.UTF_8).size() + " classes to " + output);
        }
    }
}
