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
package tv.phantombot.contract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Checks that the {@code @botproperty} documentation of the settings matches the code, in the way
 * {@code development-resources/parse_botproperties.py} reads it to build the Bot Setup page and its guide
 * <p>
 * The generator takes a setting's type from the first read on a line written as
 * {@code CaselessProperties.instance().getPropertyAs...("name"} or {@code caselessProperties.getPropertyAs...("name"}, so every documented
 * setting must be read in that form at least once, or carry a {@code @botpropertytype} tag
 *
 * @author mcawful
 */
class BotPropertiesContractTest {

    private static final Pattern TAG = Pattern.compile("^\\s*\\*\\s*@botproperty\\s+(\\S+)");
    private static final Pattern TYPE_TAG = Pattern.compile("^\\s*\\*\\s*@botpropertytype\\s+(\\S+)");
    /**
     * A read with a literal name, through any receiver
     */
    private static final Pattern READ = Pattern.compile("getProperty(?:As\\w+)?\\(\\s*\"([^\"]+)\"");
    /**
     * The receivers the generator recognizes, right before {@code .getProperty}
     */
    private static final Pattern SEEN_RECEIVER = Pattern.compile("(?:CaselessProperties\\.instance\\(\\)|\\bcaselessProperties)\\.$");
    /**
     * The generator's own pattern
     */
    private static final Pattern GENERATOR_READ = Pattern.compile("(?:CaselessProperties\\.instance\\(\\)|\\bcaselessProperties)\\.getProperty(?:As\\w+)?\\(\\s*\"([^\"]+)\"");
    /**
     * A setting read by name through {@code AbstractTMIProcessor.property}
     */
    private static final Pattern TMI_READ = Pattern.compile("\\bproperty\\(\\s*\"([^\"]+)\"");

    /**
     * Settings documented in more than one block
     */
    private static final Set<String> DOCUMENTED_TWICE = Set.of("mysqlallowpublickeyretrieval");

    /**
     * Documented settings whose type the generator does not find, because they are only read after another read on the same line, so it
     * shows them as text
     */
    private static final Set<String> UNTYPED = Set.of("mysqlpass", "mysqlssl", "mysqluser");

    /**
     * Settings that are read outside the file holding their documentation, with those files
     */
    private static final Map<String, Set<String>> READ_ELSEWHERE = Map.ofEntries(
            Map.entry("baseport", Set.of("tv/phantombot/PhantomBot.java", "tv/phantombot/config/ConfigurationManager.java",
                    "tv/phantombot/web/WebConfigScripts.java", "tv/phantombot/web/panel/PanelLoginBootstrap.java",
                    "tv/phantombot/web/passkeys/PasskeyService.java")),
            Map.entry("channel", Set.of("tv/phantombot/PhantomBot.java", "tv/phantombot/twitch/cache/ViewerCache.java",
                    "tv/phantombot/twitch/tmi/processors/JoinTMIProcessor.java", "tv/phantombot/twitch/tmi/processors/Numeric001TMIProcessor.java",
                    "tv/phantombot/twitch/tmi/processors/Numeric353TMIProcessor.java", "tv/phantombot/twitch/tmi/processors/PartTMIProcessor.java",
                    "tv/phantombot/twitch/tmi/processors/UserStateTMIProcessor.java")),
            Map.entry("clientid", Set.of("tv/phantombot/twitch/auth/TwitchAuthService.java",
                    "tv/phantombot/twitch/auth/TwitchAuthorizationCodeFlow.java", "tv/phantombot/twitch/auth/TwitchClientCredentialsFlow.java",
                    "tv/phantombot/twitch/helix/Helix.java")),
            Map.entry("clientsecret", Set.of("tv/phantombot/twitch/auth/TwitchAuthService.java",
                    "tv/phantombot/twitch/auth/TwitchAuthorizationCodeFlow.java", "tv/phantombot/twitch/auth/TwitchClientCredentialsFlow.java")),
            Map.entry("datastore", Set.of("tv/phantombot/console/commands/DataConsoleCommands.java", "tv/phantombot/datastore/DatastoreBootstrap.java")),
            Map.entry("debugon", Set.of("tv/phantombot/PhantomBot.java")),
            Map.entry("discord_token", Set.of("tv/phantombot/twitch/BotIdentity.java")),
            Map.entry("ircdebug", Set.of("tv/phantombot/twitch/tmi/TMIPingPongSupplierPredicate.java")),
            Map.entry("mysqlhost", Set.of("tv/phantombot/datastore2/MariaDBStore2.java")),
            Map.entry("mysqlname", Set.of("tv/phantombot/datastore2/MariaDBStore2.java")),
            Map.entry("mysqlpass", Set.of("tv/phantombot/datastore2/MariaDBStore2.java")),
            Map.entry("mysqlport", Set.of("tv/phantombot/datastore2/MariaDBStore2.java")),
            Map.entry("mysqlssl", Set.of("tv/phantombot/datastore2/MariaDBStore2.java")),
            Map.entry("mysqluser", Set.of("tv/phantombot/datastore2/MariaDBStore2.java")),
            Map.entry("panelpassword", Set.of("tv/phantombot/web/panel/user/ConfigLogins.java")),
            Map.entry("panelpasswordless", Set.of("tv/phantombot/web/panel/user/ConfigLogins.java")),
            Map.entry("paneluser", Set.of("tv/phantombot/PhantomBot.java", "tv/phantombot/config/ConfigurationManager.java",
                    "tv/phantombot/console/commands/PanelUserConsoleCommands.java", "tv/phantombot/web/panel/user/ConfigLogins.java",
                    "tv/phantombot/web/passkeys/PasskeyService.java", "tv/phantombot/web/security/CredentialsService.java")),
            Map.entry("rhinointerpretmode", Set.of("tv/phantombot/script/RhinoContextFactory.java")),
            Map.entry("usedefaultdnsresolver", Set.of("tv/phantombot/discord/DiscordAPI.java", "tv/phantombot/net/websocket/WSClient.java")),
            Map.entry("usehttps", Set.of("tv/phantombot/web/WebConfigScripts.java", "tv/phantombot/web/passkeys/PasskeyService.java")),
            Map.entry("webenable", Set.of("tv/phantombot/app/UpdateCheckService.java", "tv/phantombot/config/PropertiesReloadListeners.java")),
            Map.entry("wsdebug", Set.of("tv/phantombot/web/overlay/WsAlertsPollsHandler.java")),
            Map.entry("youtubekey", Set.of("tv/phantombot/web/ytplayer/YouTubePlayerService.java")));

    /**
     * Settings that are read but neither documented nor in the generator's ignore list: old names read only as fallbacks
     */
    private static final Set<String> UNDOCUMENTED = Set.of("twitchalertskey", "twitchalertslimit");

    /**
     * A Java source file
     *
     * @param path the path below {@code src/main/java}, with forward slashes
     * @param lines the lines
     */
    private record Source(String path, List<String> lines) {
    }

    private static final List<Source> SOURCES = new ArrayList<>();
    /**
     * The files holding each documented setting's {@code @botproperty} block
     */
    private static final Map<String, List<String>> DOCUMENTED = new TreeMap<>();
    private static final Set<String> TYPE_TAGS = new TreeSet<>();
    /**
     * The files reading each setting in the form the generator recognizes
     */
    private static final Map<String, Set<String>> SEEN_READS = new TreeMap<>();
    /**
     * The settings whose type the generator finds from a read (the first one on a line)
     */
    private static final Set<String> TYPED_BY_READ = new TreeSet<>();
    /**
     * Literal reads of documented settings through any other receiver, as {@code path: name}
     */
    private static final Set<String> UNSEEN_READS = new TreeSet<>();
    /**
     * The files reading each setting through {@code AbstractTMIProcessor.property}
     */
    private static final Map<String, Set<String>> TMI_READS = new TreeMap<>();

    @BeforeAll
    static void readSources() throws IOException {
        try (Stream<Path> files = Files.walk(ScriptSources.JAVA_SOURCES)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                String path = ScriptSources.JAVA_SOURCES.relativize(file).toString().replace('\\', '/');
                SOURCES.add(new Source(path, Files.readAllLines(file, StandardCharsets.UTF_8)));
            }
        }

        for (Source source : SOURCES) {
            for (String line : source.lines()) {
                Matcher tag = TAG.matcher(line);
                if (tag.find()) {
                    DOCUMENTED.computeIfAbsent(tag.group(1).toLowerCase(), k -> new ArrayList<>()).add(source.path());
                }
                Matcher type = TYPE_TAG.matcher(line);
                if (type.find()) {
                    TYPE_TAGS.add(type.group(1).toLowerCase());
                }
                Matcher generator = GENERATOR_READ.matcher(line);
                if (generator.find()) {
                    TYPED_BY_READ.add(generator.group(1).toLowerCase());
                }
                Matcher tmi = TMI_READ.matcher(line);
                while (tmi.find()) {
                    TMI_READS.computeIfAbsent(tmi.group(1).toLowerCase(), k -> new TreeSet<>()).add(source.path());
                }
            }
        }

        for (Source source : SOURCES) {
            String text = String.join("\n", source.lines());
            Matcher read = READ.matcher(text);
            while (read.find()) {
                String name = read.group(1).toLowerCase();
                if (SEEN_RECEIVER.matcher(text.substring(Math.max(0, read.start() - 40), read.start())).find()) {
                    SEEN_READS.computeIfAbsent(name, k -> new TreeSet<>()).add(source.path());
                } else if (DOCUMENTED.containsKey(name)) {
                    UNSEEN_READS.add(source.path() + ": " + name);
                }
            }
        }
    }

    /**
     * Returns the names in the generator's {@code ignoreproperties} list
     *
     * @return the names
     */
    private static Set<String> ignoredByTheGenerator() {
        try {
            String text = Files.readString(ScriptSources.PROJECT.resolve("development-resources").resolve("parse_botproperties.py"), StandardCharsets.UTF_8);
            int start = text.indexOf("ignoreproperties = [");
            String list = text.substring(start, text.indexOf(']', start));
            Set<String> names = new TreeSet<>();
            Matcher name = Pattern.compile("\"(\\w+)\"").matcher(list);
            while (name.find()) {
                names.add(name.group(1));
            }
            return names;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /**
     * The sources were found
     */
    @Test
    void sourcesFound() {
        assertFalse(DOCUMENTED.isEmpty());
        assertFalse(SEEN_READS.isEmpty());
    }

    /**
     * Each setting is documented in one block
     */
    @Test
    void oneBlockPerSetting() {
        Set<String> twice = new TreeSet<>();
        DOCUMENTED.forEach((name, files) -> {
            if (files.size() > 1) {
                twice.add(name);
            }
        });
        assertEquals(new TreeSet<>(DOCUMENTED_TWICE), twice);
    }

    /**
     * Every documented setting gets its type from a read the generator recognizes, or from a {@code @botpropertytype} tag
     */
    @Test
    void everyDocumentedSettingHasAType() {
        Set<String> untyped = new TreeSet<>(DOCUMENTED.keySet());
        untyped.removeAll(TYPED_BY_READ);
        untyped.removeAll(TYPE_TAGS);
        assertEquals(new TreeSet<>(UNTYPED), untyped);
    }

    /**
     * A documented setting is read only in the form the generator recognizes
     */
    @Test
    void documentedSettingsAreReadInTheRecognizedForm() {
        assertEquals(Set.of(), UNSEEN_READS);
    }

    /**
     * A documented setting is read in the file that holds its documentation, apart from the known exceptions
     */
    @Test
    void documentedSettingsAreReadWhereTheyAreDocumented() {
        Map<String, Set<String>> elsewhere = new TreeMap<>();
        DOCUMENTED.forEach((name, files) -> {
            Set<String> readers = new TreeSet<>(SEEN_READS.getOrDefault(name, Set.of()));
            readers.addAll(TMI_READS.getOrDefault(name, Set.of()));
            readers.removeAll(files);
            if (!readers.isEmpty()) {
                elsewhere.put(name, readers);
            }
        });
        Map<String, Set<String>> expected = new TreeMap<>();
        READ_ELSEWHERE.forEach((name, files) -> expected.put(name, new TreeSet<>(files)));
        assertEquals(expected, elsewhere);
    }

    /**
     * Every setting read by name is documented, ignored by the generator, or one of the old fallback names
     */
    @Test
    void everyReadSettingIsKnown() {
        Set<String> read = new TreeSet<>(SEEN_READS.keySet());
        read.addAll(TMI_READS.keySet());
        read.removeAll(DOCUMENTED.keySet());
        read.removeAll(ignoredByTheGenerator());
        assertEquals(new TreeSet<>(UNDOCUMENTED), read);
    }
}
