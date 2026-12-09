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
package tv.phantombot.web.overlay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.EventBus;
import tv.phantombot.web.WebSettings;
import tv.phantombot.web.security.CredentialsService;
import tv.phantombot.web.server.WebHandlerRegistry;
import tv.phantombot.web.server.WsSessionRegistry;

/**
 * Checks the frame each public method of {@link WsAlertsPollsHandler} sends to the alerts overlay, so the overlay keeps getting the
 * same frames when the handler's code moves
 *
 * @author mcawful
 */
class AlertsPollsFramesTest {

    private static final Path HOOKS = Path.of("./config/audio-hooks/");
    private static final Path GIFS = Path.of("./config/gif-alerts/");
    private static final List<Path> FILES = List.of(HOOKS.resolve("ithook.mp3"), HOOKS.resolve("ithook.ogg"), GIFS.resolve("itimage.wav"),
            GIFS.resolve("itimage.m4a"));

    private final List<String> frames = new ArrayList<>();
    private WsAlertsPollsHandler handler;

    @BeforeAll
    static void createAudioFiles() throws IOException {
        Files.createDirectories(HOOKS);
        Files.createDirectories(GIFS);
        for (Path file : FILES) {
            Files.writeString(file, "x");
        }
    }

    @AfterAll
    static void deleteAudioFiles() throws IOException {
        for (Path file : FILES) {
            Files.deleteIfExists(file);
        }
    }

    @BeforeEach
    void createHandler() {
        WsSessionRegistry sessions = mock(WsSessionRegistry.class);
        doAnswer(call -> this.frames.add(call.getArgument(1))).when(sessions).broadcast(eq("/ws/alertspolls"), anyString(), eq(true));
        this.handler = new WsAlertsPollsHandler(mock(CredentialsService.class), mock(WebHandlerRegistry.class), sessions,
                new WebSettings(mock(CaselessProperties.class)), mock(EventBus.class));
    }

    private String last() {
        assertEquals(1, this.frames.size(), this.frames.toString());
        String frame = this.frames.get(0);
        this.frames.clear();
        return frame;
    }

    /**
     * Audio hooks: every file of the hook's name with an allowed extension, in the extension order; nothing for an unknown hook
     */
    @Test
    void sendsAudioHooks() {
        this.handler.triggerAudioPanel("ithook");
        assertEquals("{\"audio_panel_hook\":[\"ithook.mp3\",\"ithook.ogg\"],\"audio_panel_volume\":-1,\"ignoreIsPlaying\":false}", this.last());
        this.handler.triggerAudioPanel("ithook.wav, more", true);
        assertEquals("{\"audio_panel_hook\":[\"ithook.mp3\",\"ithook.ogg\"],\"audio_panel_volume\":-1,\"ignoreIsPlaying\":true}", this.last());
        this.handler.triggerAudioPanel("ithook", 0.5f);
        assertEquals("{\"audio_panel_hook\":[\"ithook.mp3\",\"ithook.ogg\"],\"audio_panel_volume\":0.5,\"ignoreIsPlaying\":false}", this.last());
        this.handler.triggerAudioPanel("ithook", 0.25f, true);
        assertEquals("{\"audio_panel_hook\":[\"ithook.mp3\",\"ithook.ogg\"],\"audio_panel_volume\":0.25,\"ignoreIsPlaying\":true}", this.last());
        this.handler.triggerAudioPanel("nosuchhook");
        assertEquals(List.of(), this.frames);
    }

    /**
     * Text alerts in their four forms
     */
    @Test
    void sendsTextAlerts() {
        this.handler.alertText("hi \"there\"");
        assertEquals("{\"text\":\"hi \\\"there\\\"\"}", this.last());
        this.handler.alertText("hi", "color: red");
        assertEquals("{\"text\":\"hi\",\"css\":\"color: red\"}", this.last());
        this.handler.alertText("hi", 2.5f);
        assertEquals("{\"text\":\"hi\",\"duration\":2.5}", this.last());
        this.handler.alertText("hi", "color: red", 3f);
        assertEquals("{\"text\":\"hi\",\"css\":\"color: red\",\"duration\":3}", this.last());
    }

    /**
     * Stopping media, images with and without their audio files, and videos
     */
    @Test
    void sendsMedia() {
        this.handler.stopMedia();
        assertEquals("{\"stopMedia\":\"all\"}", this.last());
        this.handler.stopMedia("video");
        assertEquals("{\"stopMedia\":\"video\"}", this.last());
        this.handler.alertImage("itimage.gif, 5, 0.8");
        assertEquals("{\"alert_image\":\"itimage.gif, 5, 0.8\",\"ignoreIsPlaying\":false,\"audioCandidates\":[\"itimage.wav\",\"itimage.m4a\"]}", this.last());
        this.handler.alertImage("other.gif");
        assertEquals("{\"alert_image\":\"other.gif\",\"ignoreIsPlaying\":false}", this.last());
        this.handler.alertImage("ithook.gif", "./config/audio-hooks/", true, true);
        assertEquals("{\"alert_image\":\"ithook.gif\",\"ignoreIsPlaying\":true,\"audioCandidates\":[\"ithook.mp3\",\"ithook.ogg\"]}", this.last());
        this.handler.alertImage("itimage.gif", null, false, false);
        assertEquals("{\"alert_image\":\"itimage.gif\",\"ignoreIsPlaying\":false}", this.last());
        this.handler.playVideo("clip.mp4");
        assertEquals("{\"type\":\"playVideoClip\",\"filename\":\"clip.mp4\",\"duration\":-1,\"fullscreen\":false}", this.last());
        this.handler.playVideo("clip.mp4", 5000);
        assertEquals("{\"type\":\"playVideoClip\",\"filename\":\"clip.mp4\",\"duration\":5000,\"fullscreen\":false}", this.last());
        this.handler.playVideo("clip.mp4", true);
        assertEquals("{\"type\":\"playVideoClip\",\"filename\":\"clip.mp4\",\"duration\":-1,\"fullscreen\":true}", this.last());
        this.handler.playVideo("clip.mp4", 100, true);
        assertEquals("{\"type\":\"playVideoClip\",\"filename\":\"clip.mp4\",\"duration\":100,\"fullscreen\":true}", this.last());
    }

    /**
     * Emotes in every form, emote animations and macros
     */
    @Test
    void sendsEmotes() {
        this.handler.triggerEmote("Kappa");
        assertEquals("{\"emoteId\":\"Kappa\",\"amount\":1,\"provider\":\"twitch\",\"emoteCode\":\"Kappa\",\"ignoreSleep\":false}", this.last());
        this.handler.triggerEmote("Kappa", 3);
        assertEquals("{\"emoteId\":\"Kappa\",\"amount\":3,\"provider\":\"twitch\",\"emoteCode\":\"Kappa\",\"ignoreSleep\":false}", this.last());
        this.handler.triggerEmote("12", "bttv");
        assertEquals("{\"emoteId\":\"12\",\"amount\":1,\"provider\":\"bttv\",\"emoteCode\":\"12\",\"ignoreSleep\":false}", this.last());
        this.handler.triggerEmote("12", 2, "ffz");
        assertEquals("{\"emoteId\":\"12\",\"amount\":2,\"provider\":\"ffz\",\"emoteCode\":\"12\",\"ignoreSleep\":false}", this.last());
        this.handler.triggerEmote("12", 2, "ffz", "Code");
        assertEquals("{\"emoteId\":\"12\",\"amount\":2,\"provider\":\"ffz\",\"emoteCode\":\"Code\",\"ignoreSleep\":false}", this.last());
        this.handler.triggerEmote("12", 2, "ffz", true);
        assertEquals("{\"emoteId\":\"12\",\"amount\":2,\"provider\":\"ffz\",\"emoteCode\":\"12\",\"ignoreSleep\":true}", this.last());
        this.handler.triggerEmote("12", 2, "ffz", "Code", true);
        assertEquals("{\"emoteId\":\"12\",\"amount\":2,\"provider\":\"ffz\",\"emoteCode\":\"Code\",\"ignoreSleep\":true}", this.last());
        this.handler.triggerEmotes(new String[]{"a", "b"}, "7tv");
        assertEquals(List.of("{\"emoteId\":\"a\",\"amount\":1,\"provider\":\"7tv\",\"emoteCode\":\"a\",\"ignoreSleep\":false}",
                "{\"emoteId\":\"b\",\"amount\":1,\"provider\":\"7tv\",\"emoteCode\":\"b\",\"ignoreSleep\":false}"), this.frames);
        this.frames.clear();
        this.handler.triggerEmotes("425618;0-2,4-6,8-10/145315;12-24");
        assertEquals(Set.of("{\"emoteId\":\"425618\",\"amount\":3,\"provider\":\"twitch\",\"emoteCode\":\"425618\",\"ignoreSleep\":false}",
                "{\"emoteId\":\"145315\",\"amount\":1,\"provider\":\"twitch\",\"emoteCode\":\"145315\",\"ignoreSleep\":false}"), Set.copyOf(this.frames));
        this.frames.clear();
        this.handler.triggerEmoteAnimation("12", 4, "twitch", "spin", 1500, true);
        assertEquals("{\"emoteId\":\"12\",\"amount\":4,\"provider\":\"twitch\",\"duration\":1500,\"animationName\":\"spin\",\"ignoreSleep\":true}", this.last());
        this.handler.sendMacro("{\"macro\":[1,2]}");
        assertEquals("{\"macro\":[1,2]}", this.last());
        this.handler.sendJSONToAll("raw");
        assertEquals("raw", this.last());
    }
}
