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
package tv.phantombot.web.oauth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.twitch.TwitchOAuthReauthorizedEvent;
import tv.phantombot.twitch.auth.TwitchAuthorizationCodeFlow;
import tv.phantombot.twitch.auth.TwitchClientCredentialsFlow;
import tv.phantombot.twitch.auth.TwitchTokenEndpoint;
import tv.phantombot.twitch.auth.TwitchValidate;
import tv.phantombot.twitch.tmi.ChatConnectionService;
import tv.phantombot.web.security.CredentialsService;

/**
 * Checks the actions of the OAuth pages with Twitch's answers made up: which forms are refused before Twitch is asked, what Twitch's
 * refusal or an incomplete answer gives, and what a new bot or broadcaster token is stored and passed on as
 *
 * @author mcawful
 */
class TwitchOAuthServiceTest {

    private static final String[] KEYS = { "clientid", "clientsecret", "oauth", "refresh", "oauthexpires", "apioauth", "apirefresh", "apiexpires" };
    private static final String ANSWER = "{\"access_token\":\"madeUpAccess1\",\"refresh_token\":\"madeUpRefresh1\",\"expires_in\":14000}";
    private static final String COMPLETE = "code=madeUpCode1&type=bot&redirect_uri=http%3A%2F%2Flocalhost%3A25000%2Foauth%2F";

    private CredentialsService credentials;
    private TwitchTokenEndpoint tokenEndpoint;
    private TwitchAuthorizationCodeFlow authFlow;
    private TwitchClientCredentialsFlow appFlow;
    private TwitchValidate twitchValidate;
    private ChatConnectionService chatConnection;
    private EventBus eventBus;
    private TwitchOAuthService service;

    @BeforeEach
    void makeService() throws IOException {
        Files.createDirectories(Paths.get("config"));
        this.credentials = mock(CredentialsService.class);
        this.tokenEndpoint = mock(TwitchTokenEndpoint.class);
        this.authFlow = mock(TwitchAuthorizationCodeFlow.class);
        this.appFlow = mock(TwitchClientCredentialsFlow.class);
        this.twitchValidate = mock(TwitchValidate.class);
        this.chatConnection = mock(ChatConnectionService.class);
        this.eventBus = mock(EventBus.class);
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("twitchValidate", this.twitchValidate);
        beans.addBean("chatConnection", this.chatConnection);
        this.service = new TwitchOAuthService(CaselessProperties.instance(), this.credentials, this.tokenEndpoint, this.authFlow, this.appFlow,
                beans.getBeanProvider(TwitchValidate.class), beans.getBeanProvider(ChatConnectionService.class), this.eventBus);
    }

    @AfterEach
    void removeSettings() {
        for (String key : KEYS) {
            CaselessProperties.instance().remove(key);
        }
    }

    private static byte[] form(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static void saveIdAndSecret() {
        CaselessProperties.instance().setProperty("clientid", "madeUpId1");
        CaselessProperties.instance().setProperty("clientsecret", "madeUpSecret1");
    }

    /**
     * Without the Client ID or the Secret the answer is {@code false}, with both the Client ID
     */
    @Test
    void checkIdSecretNeedsBoth() {
        assertEquals("false", this.service.checkIdSecret());
        CaselessProperties.instance().setProperty("clientid", "madeUpId1");
        assertEquals("false", this.service.checkIdSecret());
        CaselessProperties.instance().setProperty("clientsecret", " ");
        assertEquals("false", this.service.checkIdSecret());
        CaselessProperties.instance().setProperty("clientsecret", "madeUpSecret1");
        assertEquals("madeUpId1", this.service.checkIdSecret());
    }

    /**
     * The Secret is saved without what comes before a dot or from {@code New} on, both trimmed, and the timers are started with them
     */
    @Test
    void saveIdSecretCleansTheSecretAndStartsTheTimers() {
        assertEquals(" madeUpId1 ", this.service.saveIdSecret(form("clientid=+madeUpId1+&clientsecret=abc.madeUpSecret1+New+Tail")));

        assertEquals("madeUpId1", CaselessProperties.instance().getProperty("clientid"));
        assertEquals("madeUpSecret1", CaselessProperties.instance().getProperty("clientsecret"));
        verify(this.authFlow).start("madeUpId1", "madeUpSecret1");
        verify(this.appFlow).start("madeUpId1", "madeUpSecret1");
    }

    /**
     * A field missing or blank saves nothing and starts nothing
     */
    @Test
    void saveIdSecretRefusesIncompleteForms() {
        for (String body : new String[] { "", "clientid=madeUpId1", "clientsecret=madeUpSecret1", "clientid=%20&clientsecret=madeUpSecret1",
                "clientid=madeUpId1&clientsecret=" }) {
            assertEquals("false", this.service.saveIdSecret(form(body)), body);
        }

        assertNull(CaselessProperties.instance().getProperty("clientid"));
        verifyNoInteractions(this.authFlow, this.appFlow);
    }

    /**
     * An incomplete form, a type other than {@code bot} or {@code broadcaster}, the bot on the broadcaster page, or no saved Client ID and
     * Secret are refused without asking Twitch
     */
    @Test
    void authorizeRefusesInvalidInput() {
        assertEquals("false|invalid input", this.service.authorize(form(COMPLETE), false));

        saveIdAndSecret();
        for (String body : new String[] { "", "code=c&type=bot", "code=&type=bot&redirect_uri=x", "code=c&type=bot&redirect_uri=",
                "code=c&type=other&redirect_uri=x", "type=bot&redirect_uri=x" }) {
            assertEquals("false|invalid input", this.service.authorize(form(body), false), body);
        }
        assertEquals("false|invalid input", this.service.authorize(form(COMPLETE), true));

        verifyNoInteractions(this.tokenEndpoint, this.twitchValidate, this.chatConnection, this.eventBus);
    }

    /**
     * Twitch's refusal gives its message; nothing is stored or passed on
     */
    @Test
    void authorizeGivesTwitchsMessage() {
        saveIdAndSecret();
        when(this.tokenEndpoint.authorizationCode(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new JSONObject().put("error", "Internal").put("message", "No \"answer\"").put("status", 0));

        assertEquals("false|No \"answer\"", this.service.authorize(form(COMPLETE), false));

        assertNull(CaselessProperties.instance().getProperty("oauth"));
        verifyNoInteractions(this.twitchValidate, this.chatConnection, this.eventBus);
    }

    /**
     * An answer without both tokens is shown with its fields, but without the token it does hold
     */
    @Test
    void authorizeHidesTokensOfIncompleteAnswer() {
        saveIdAndSecret();
        when(this.tokenEndpoint.authorizationCode(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(new JSONObject().put("access_token", "madeUpAccess1").put("status", 200));

        String reply = this.service.authorize(form(COMPLETE), false);

        assertTrue(reply.startsWith("false|invalidJSONResponse{"), reply);
        assertTrue(reply.contains("\"status\":200"), reply);
        assertFalse(reply.contains("madeUpAccess1"), reply);
        assertNull(CaselessProperties.instance().getProperty("oauth"));
    }

    /**
     * A new bot token is stored with its refresh token and expiry, given to the validator, the chat connection is opened again and the
     * event says it was the bot; the broadcaster token stays
     */
    @Test
    void authorizeStoresTheBotToken() {
        saveIdAndSecret();
        when(this.tokenEndpoint.authorizationCode("madeUpId1", "madeUpSecret1", "madeUpCode1", "http://localhost:25000/oauth/"))
                .thenReturn(new JSONObject(ANSWER));
        long before = System.currentTimeMillis();

        assertEquals("madeUpId1", this.service.authorize(form(COMPLETE), false));

        assertEquals("oauth:madeUpAccess1", CaselessProperties.instance().getProperty("oauth"));
        assertEquals("madeUpRefresh1", CaselessProperties.instance().getProperty("refresh"));
        long expires = Long.parseLong(CaselessProperties.instance().getProperty("oauthexpires"));
        assertTrue(expires >= before + 14000000L && expires <= System.currentTimeMillis() + 14000000L, Long.toString(expires));
        assertNull(CaselessProperties.instance().getProperty("apioauth"));
        verify(this.twitchValidate).updateChatToken("oauth:madeUpAccess1");
        verify(this.chatConnection).reconnect();
        verify(this.credentials, never()).rotateBroadcasterToken();
        ArgumentCaptor<TwitchOAuthReauthorizedEvent> event = ArgumentCaptor.forClass(TwitchOAuthReauthorizedEvent.class);
        verify(this.eventBus).postAsync(event.capture());
        assertFalse(event.getValue().isAPI());
    }

    /**
     * A new broadcaster token is stored as the API token and replaces the broadcaster token of the broadcaster page
     */
    @Test
    void authorizeStoresTheBroadcasterToken() {
        saveIdAndSecret();
        when(this.tokenEndpoint.authorizationCode(anyString(), anyString(), anyString(), anyString())).thenReturn(new JSONObject(ANSWER));

        assertEquals("madeUpId1", this.service.authorize(form(COMPLETE.replace("type=bot", "type=broadcaster")), true));

        assertEquals("oauth:madeUpAccess1", CaselessProperties.instance().getProperty("apioauth"));
        assertEquals("madeUpRefresh1", CaselessProperties.instance().getProperty("apirefresh"));
        assertNull(CaselessProperties.instance().getProperty("oauth"));
        verify(this.twitchValidate).updateAPIToken("oauth:madeUpAccess1");
        verify(this.credentials).rotateBroadcasterToken();
        ArgumentCaptor<TwitchOAuthReauthorizedEvent> event = ArgumentCaptor.forClass(TwitchOAuthReauthorizedEvent.class);
        verify(this.eventBus).postAsync(event.capture());
        assertTrue(event.getValue().isAPI());
        verify(this.eventBus).postAsync(any(TwitchOAuthReauthorizedEvent.class));
    }
}
