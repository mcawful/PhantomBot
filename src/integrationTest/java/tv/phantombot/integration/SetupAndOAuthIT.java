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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tv.phantombot.integration.PanelUsersIT.basic;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

/**
 * Checks the sign-in of the Bot Setup and OAuth pages on a throwaway bot: the setup token printed on the console, replaced after every
 * refused request, the {@code allowpanelusertosetup} setting, the broadcaster page, and the setup token on the remote panel login
 *
 * @author mcawful
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SetupAndOAuthIT {

    private static final String SETUP_LOGIN = "/panel/login/?message=A+login+for+the+Setup+page+is+available+in+the+console&kickback=%2Fsetup%2F";
    private static final String SETUP_LOGIN_DISABLED = "/panel/login/?message=The+panel+login+is+disabled+for+the+Setup+page%0A"
            + "A+login+for+the+Setup+page+is+available+in+the+console&kickback=%2Fsetup%2F";
    private static final Pattern TOKEN_LINE = Pattern.compile("Password for Setup Login: (\\S+)");
    private static final Duration CONSOLE_WAIT = Duration.ofSeconds(10);

    private ThrowawayBot bot;

    @BeforeAll
    void startBot() throws IOException, InterruptedException {
        this.bot = ThrowawayBot.start(Map.of());
    }

    @AfterAll
    void stopBot() throws IOException, InterruptedException {
        if (this.bot != null) {
            this.bot.close();
        }
    }

    /**
     * Sends a GET request
     *
     * @param bot the bot
     * @param path the path
     * @param header a header name, or {@code null} for none
     * @param value the header value
     * @return the response
     */
    private static HttpResponse<Void> get(ThrowawayBot bot, String path, String header, String value) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(bot.uri(path)).timeout(Duration.ofSeconds(10));
        if (header != null) {
            request.header(header, value);
        }
        return bot.client().send(request.build(), HttpResponse.BodyHandlers.discarding());
    }

    /**
     * Sends a GET request that must be refused, and returns the setup token it made the bot print
     *
     * @param bot the bot
     * @param path the path
     * @param header a header name, or {@code null} for none
     * @param value the header value
     * @param location the expected redirect
     * @return the new token
     */
    private static String refuse(ThrowawayBot bot, String path, String header, String value, String location) throws IOException, InterruptedException {
        int before = tokens(bot.console());
        HttpResponse<Void> response = get(bot, path, header, value);
        assertEquals(303, response.statusCode(), path);
        assertEquals(location, response.headers().firstValue("Location").orElse(null), path);

        long deadline = System.nanoTime() + CONSOLE_WAIT.toNanos();
        while (System.nanoTime() < deadline) {
            String console = bot.console();
            if (tokens(console) > before) {
                return lastToken(console);
            }
            Thread.sleep(100);
        }
        throw new IOException("No new setup token was printed\n" + bot.consoleTail());
    }

    private static int tokens(String console) {
        int count = 0;
        Matcher matcher = TOKEN_LINE.matcher(console);
        while (matcher.find()) {
            count++;
        }
        return count;
    }

    private static String lastToken(String console) {
        String token = null;
        Matcher matcher = TOKEN_LINE.matcher(console);
        while (matcher.find()) {
            token = matcher.group(1);
        }
        return token;
    }

    /**
     * A refused Bot Setup request prints a token on the console, which opens Bot Setup and OAuth as Basic credentials or the
     * {@code panellogin} cookie, but not the broadcaster page
     */
    @Test
    void setupTokenOpensSetupAndOAuth() throws IOException, InterruptedException {
        String token = refuse(this.bot, "/setup/", null, null, SETUP_LOGIN);
        String digest = ThrowawayBot.sha256(token);
        String auth = basic("Token", digest);

        assertTrue(this.bot.console().contains("User for Setup Login: Token"));
        assertEquals(200, get(this.bot, "/setup/", "Authorization", auth).statusCode());
        assertEquals(200, get(this.bot, "/setup/", "Authorization", basic("token", digest)).statusCode());
        assertEquals(200, get(this.bot, "/setup/", "Cookie", "panellogin=" + auth.substring(6)).statusCode());
        assertEquals(200, get(this.bot, "/oauth/", "Authorization", auth).statusCode());

        HttpResponse<Void> broadcaster = get(this.bot, "/oauth/broadcaster", "Authorization", auth);
        assertEquals(303, broadcaster.statusCode());
        assertEquals("/panel/login/?kickback=%2Foauth%2Fbroadcaster", broadcaster.headers().firstValue("Location").orElse(null));

        // The token is a login of its own, not a panel login
        assertEquals(303, get(this.bot, "/panel/", "Authorization", auth).statusCode());
        assertEquals(401, get(this.bot, "/authcheck", "Authorization", auth).statusCode());
        // It is checked as the SHA-256 of the token, as the login page sends it
        assertNotEquals(200, get(this.bot, "/setup/", "Authorization", basic("Token", token)).statusCode());
    }

    /**
     * Every refused Bot Setup request replaces the token, so the one printed before no longer works
     */
    @Test
    void refusalReplacesToken() throws IOException, InterruptedException {
        String first = refuse(this.bot, "/setup/", null, null, SETUP_LOGIN);
        String second = refuse(this.bot, "/setup/", "Authorization", basic("Token", "wrong"), SETUP_LOGIN);
        assertNotEquals(first, second);

        String third = refuse(this.bot, "/setup/", "Authorization", basic("Token", ThrowawayBot.sha256(first)), SETUP_LOGIN);
        assertEquals(200, get(this.bot, "/setup/", "Authorization", basic("Token", ThrowawayBot.sha256(third))).statusCode());
        // A refused OAuth request does not replace it
        assertEquals(303, get(this.bot, "/oauth/", null, null).statusCode());
        assertEquals(200, get(this.bot, "/setup/", "Authorization", basic("Token", ThrowawayBot.sha256(third))).statusCode());
    }

    /**
     * The remote panel login takes the setup token, as the SHA-256 of the token
     */
    @Test
    void remoteLoginTakesSetupToken() throws IOException, InterruptedException {
        String token = refuse(this.bot, "/setup/", null, null, SETUP_LOGIN);
        JSONObject login = PasskeyClient.remoteLogin(this.bot, "Token", ThrowawayBot.sha256(token));
        assertEquals("setup/token", login.getString("authtype"), login.toString());
        assertEquals("", login.getString("authtoken"));
        assertEquals("setup/token", PasskeyClient.remoteLogin(this.bot, "token", ThrowawayBot.sha256(token)).getString("authtype"));
        assertTrue(PasskeyClient.remoteLogin(this.bot, "Token", ThrowawayBot.sha256("wrong")).has("errors"));
        assertTrue(PasskeyClient.remoteLogin(this.bot, "Token", token).has("errors"));
    }

    /**
     * With {@code allowpanelusertosetup=false} the panel login is refused on Bot Setup, and the login page says so from the refusal after
     * it on, since the message belongs to the token the next refusal replaces; OAuth still takes the panel login
     */
    @Test
    void panelLoginRefusedOnSetup() throws IOException, InterruptedException {
        try (ThrowawayBot other = ThrowawayBot.start(Map.of("allowpanelusertosetup", "false"))) {
            String password = basic(ThrowawayBot.PANEL_USER, ThrowawayBot.panelPasswordDigest());
            refuse(other, "/setup/", "Authorization", password, SETUP_LOGIN);
            String token = refuse(other, "/setup/", null, null, SETUP_LOGIN_DISABLED);
            refuse(other, "/setup/", "Authorization", basic("Token", "wrong"), SETUP_LOGIN);

            token = refuse(other, "/setup/", "Authorization", password, SETUP_LOGIN);
            assertEquals(200, get(other, "/setup/", "Authorization", basic("Token", ThrowawayBot.sha256(token))).statusCode());
            assertEquals(200, get(other, "/oauth/", "Authorization", password).statusCode());
            assertEquals(200, get(other, "/panel/", "Authorization", password).statusCode());
        }
    }
}
