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
package tv.phantombot.twitch.tmi;

import java.time.Duration;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.twitch.cache.Viewer;
import tv.phantombot.twitch.cache.ViewerCache;
import tv.phantombot.util.DurationString;

import tv.phantombot.twitch.helix.Helix;

/**
 * Captures and redirects slash commands to Helix
 *
 * @author gmt2001
 */
@Component
public final class TMISlashCommands {

    private final ObjectProvider<ChatConnectionService> chatConnectionServiceProvider;
    private final ObjectProvider<Helix> helixProvider;
    private final ObjectProvider<ViewerCache> viewerCacheProvider;

    /**
     * Constructor
     *
     * @param chatConnectionServiceProvider provides the {@link ChatConnectionService}, for the moderation check of {@code /mods}
     * @param helixProvider provides the {@link Helix}, which runs the commands
     * @param viewerCacheProvider provides the {@link ViewerCache}, which gives the user ids
     */
    TMISlashCommands(ObjectProvider<ChatConnectionService> chatConnectionServiceProvider, ObjectProvider<Helix> helixProvider,
            ObjectProvider<ViewerCache> viewerCacheProvider) {
        this.chatConnectionServiceProvider = chatConnectionServiceProvider;
        this.helixProvider = helixProvider;
        this.viewerCacheProvider = viewerCacheProvider;
    }

    /**
     * Runs a chat message that starts with a known slash command through Helix
     *
     * @param channel the channel
     * @param message the message
     * @return {@code true} if the message was a known command, so it is not sent to chat
     */
    public boolean checkAndProcessCommands(String channel, String message) {
        String cmd = message.toLowerCase().split(" ")[0];
        switch (cmd) {
            case "/mods":
            case ".mods":
                this.chatConnectionServiceProvider.getObject().getSession().getModerationStatus();
                break;
            case "/announce":
            case ".announce":
            case "/announcepurple":
            case ".announcepurple":
            case "/announceblue":
            case ".announceblue":
            case "/announcegreen":
            case ".announcegreen":
            case "/announceorange":
            case ".announceorange":
                announce(channel, message);
                break;
            case "/shoutout":
            case ".shoutout":
                shoutout(channel, message);
                break;
            case "/timeout":
            case ".timeout":
                timeout(channel, message);
                break;
            case "/ban":
            case ".ban":
                ban(channel, message);
                break;
            case "/unban":
            case ".unban":
            case "/untimeout":
            case ".untimeout":
                unban(channel, message);
                break;
            case "/delete":
            case ".delete":
                delete(channel, message);
                break;
            case "/clear":
            case ".clear":
                clear(channel);
                break;
            case "/raid":
            case ".raid":
                raid(channel, message);
                break;
            case "/unraid":
            case ".unraid":
                unraid(channel);
                break;
            case "/followers":
            case ".followers":
                followers(channel, message);
                break;
            case "/followersoff":
            case ".followersoff":
                followersoff(channel);
                break;
            case "/emoteonly":
            case ".emoteonly":
                emoteonly(channel);
                break;
            case "/emoteonlyoff":
            case ".emoteonlyoff":
                emoteonlyoff(channel);
                break;
            case "/shield":
            case ".shield":
                shield(channel);
                break;
            case "/shieldoff":
            case ".shieldoff":
                shieldoff(channel);
                break;
            case "/slow":
            case ".slow":
                slow(channel, message);
                break;
            case "/slowoff":
            case ".slowoff":
                slowoff(channel);
                break;
            case "/subscribers":
            case ".subscribers":
                subscribers(channel);
                break;
            case "/subscribersoff":
            case ".subscribersoff":
                subscribersoff(channel);
                break;
            case "/uniquechat":
            case ".uniquechat":
            case "/r9kbeta":
            case ".r9kbeta":
                uniquechat(channel);
                break;
            case "/uniquechatoff":
            case ".uniquechatoff":
            case "/r9kbetaoff":
            case ".r9kbetaoff":
                uniquechatoff(channel);
                break;
            case "/commercial":
            case ".commercial":
                commercial(channel, message);
                break;
            case "/w":
            case ".w":
                whisper(message);
                break;
            case "/mod":
            case ".mod":
                mod(message);
                break;
            case "/unmod":
            case ".unmod":
                unmod(message);
                break;
            case "/vip":
            case ".vip":
                vip(message);
                break;
            case "/unvip":
            case ".unvip":
                unvip(message);
                break;
            default:
                return false;
        }

        tv.phantombot.console.debug.println("Redirected command " + cmd);

        return true;
    }

    private void announce(String channel, String message) {
        String[] params = message.split(" ", 2);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /announce due to missing param");
            return;
        }

        String color = "";
        if (params[0].length() > 9) {
            color = params[0].substring(9);
        }

        this.helixProvider.getObject().sendChatAnnouncementAsync(this.viewerCacheProvider.getObject().broadcaster().id(), params[1], color)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to send an /announce: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void shoutout(String channel, String message) {
        String[] params = message.split(" ", 2);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /shoutout due to missing param");
            return;
        }

        String from_user_id = this.viewerCacheProvider.getObject().broadcaster().id();

        if (from_user_id == null || from_user_id.equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + channel + ", can not /shoutout");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /shoutout");
            return;
        }

        String to_user_id = user.id();

        this.helixProvider.getObject().sendShoutoutAsync(from_user_id, to_user_id)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") == 429) {
                        tv.phantombot.console.err.println("Failed to /shoutout " + params[1]
                                + " due to rate limit (2/min, 60 min cooldown for same target): " + jso.toString());
                    } else if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /shoutout " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void timeout(String channel, String message) {
        String[] params = message.split(" ", 4);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /timeout due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /timeout");
            return;
        }

        String user_id = user.id();

        int duration;
        if (params.length < 3) {
            duration = 600;
        } else {
            try {
                duration = Integer.parseInt(params[2]);
            } catch (NumberFormatException ex) {
                Duration d = DurationString.from(params[2]);
                if (!d.isZero() && !d.isNegative()) {
                    duration = (int) d.getSeconds();
                } else {
                    tv.phantombot.console.err.println(
                            "Failed to convert " + params[2] + " to an integer, using default /timeout duration");
                    tv.phantombot.console.err.printStackTrace(ex, false, true);
                    duration = 600;
                }
            }
        }

        this.helixProvider.getObject()
                .banUserAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id,
                        params.length > 3 ? params[3] : null, duration)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /timeout " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void ban(String channel, String message) {
        String[] params = message.split(" ", 3);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /ban due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /ban");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject()
                .banUserAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id,
                        params.length > 2 ? params[2] : null, 0)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /ban " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void unban(String channel, String message) {
        String[] params = message.split(" ", 2);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /unban due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /unban");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject().unbanUserAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /unban " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void delete(String channel, String message) {
        String[] params = message.split(" ", 2);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /delete due to missing param");
            return;
        }

        this.helixProvider.getObject().deleteChatMessagesAsync(this.viewerCacheProvider.getObject().broadcaster().id(), params[1])
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /delete " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void clear(String channel) {
        this.helixProvider.getObject().deleteChatMessagesAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /clear: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void raid(String channel, String message) {
        String[] params = message.split(" ", 2);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /raid due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /raid");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject().startRaidAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /raid " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void unraid(String channel) {
        this.helixProvider.getObject().cancelRaidAsync(this.viewerCacheProvider.getObject().broadcaster().id())
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /unraid: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void followers(String channel, String message) {
        String[] params = message.split(" ", 2);

        int duration;
        if (params.length < 2) {
            duration = 0;
        } else {
            try {
                duration = Integer.parseInt(params[1]);
            } catch (NumberFormatException ex) {
                tv.phantombot.console.err.println(
                        "Failed to convert " + params[1] + " to an integer, using default /followers duration");
                tv.phantombot.console.err.printStackTrace(ex, false, true);
                duration = 0;
            }
        }

        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, true, duration, null,
                        null, null, null, null, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /followers: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void followersoff(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, false, null, null, null,
                        null, null, null, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /followersoff: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void emoteonly(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), true, null, null, null, null,
                        null, null, null, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /emoteonly: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void emoteonlyoff(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), false, null, null, null, null,
                        null, null, null, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /emoteonlyoff: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void shield(String channel) {
        this.helixProvider.getObject().updateShieldModeStatusAsync(this.viewerCacheProvider.getObject().broadcaster().id(), true)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /shield: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void shieldoff(String channel) {
        this.helixProvider.getObject().updateShieldModeStatusAsync(this.viewerCacheProvider.getObject().broadcaster().id(), false)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /shieldoff: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void slow(String channel, String message) {
        String[] params = message.split(" ", 2);

        int duration;
        if (params.length < 2) {
            duration = 30;
        } else {
            try {
                duration = Integer.parseInt(params[1]);
            } catch (NumberFormatException ex) {
                tv.phantombot.console.err
                        .println("Failed to convert " + params[1] + " to an integer, using default /slow duration");
                tv.phantombot.console.err.printStackTrace(ex, false, true);
                duration = 30;
            }
        }

        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, null, null, null, null,
                        true, duration, null, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /slow: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void slowoff(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, null, null, null, null,
                        false, null, null, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /slowoff: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void subscribers(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, null, null, null, null,
                        null, null, true, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /subscribers: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void subscribersoff(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, null, null, null, null,
                        null, null, false, null)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /subscribersoff: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void uniquechat(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, null, null, null, null,
                        null, null, null, true)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /uniquechat: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void uniquechatoff(String channel) {
        this.helixProvider.getObject()
                .updateChatSettingsAsync(this.viewerCacheProvider.getObject().broadcaster().id(), null, null, null, null, null,
                        null, null, null, false)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /uniquechatoff: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void commercial(String channel, String message) {
        String[] params = message.split(" ", 2);

        int duration;
        if (params.length < 2) {
            duration = 30;
        } else {
            try {
                duration = Integer.parseInt(params[1]);
            } catch (NumberFormatException ex) {
                tv.phantombot.console.err.println(
                        "Failed to convert " + params[1] + " to an integer, using default /commercial duration");
                tv.phantombot.console.err.printStackTrace(ex, false, true);
                duration = 30;
            }
        }

        this.helixProvider.getObject().startCommercialAsync(this.viewerCacheProvider.getObject().broadcaster().id(), duration)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 200) {
                        tv.phantombot.console.err.println("Failed to /commercial: " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void whisper(String message) {
        String[] params = message.split(" ", 3);

        if (params.length < 3) {
            tv.phantombot.console.err.println("Failed to /w due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /w");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject().sendWhisperAsync(user_id, params[2])
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /w " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void mod(String message) {
        String[] params = message.split(" ", 3);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /mod due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /mod");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject()
                .addChannelModeratorAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /mod " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void unmod(String message) {
        String[] params = message.split(" ", 3);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /unmod due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /unmod");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject()
                .removeChannelModeratorAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /unmod " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void vip(String message) {
        String[] params = message.split(" ", 3);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /vip due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /vip");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject()
                .addChannelVIPAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /vip " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }

    private void unvip(String message) {
        String[] params = message.split(" ", 3);

        if (params.length < 2) {
            tv.phantombot.console.err.println("Failed to /unvip due to missing param");
            return;
        }

        Viewer user = this.viewerCacheProvider.getObject().getByLogin(params[1]);

        if (user == null || user.id().equals("0")) {
            tv.phantombot.console.err.println("Failed to get user id for " + params[1] + ", can not /unvip");
            return;
        }

        String user_id = user.id();

        this.helixProvider.getObject()
                .removeChannelVIPAsync(this.viewerCacheProvider.getObject().broadcaster().id(), user_id)
                .doOnSuccess(jso -> {
                    if (jso.getInt("_http") != 204) {
                        tv.phantombot.console.err.println("Failed to /unvip " + params[1] + ": " + jso.toString());
                    }
                })
                .doOnError(e -> tv.phantombot.console.err.printStackTrace(e)).subscribe();
    }
}
