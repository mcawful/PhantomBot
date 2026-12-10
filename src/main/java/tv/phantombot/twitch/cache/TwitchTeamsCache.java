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
package tv.phantombot.twitch.cache;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ScheduledFuture;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;

import tv.phantombot.app.StopCoordinator;
import tv.phantombot.twitch.BotIdentity;
import tv.phantombot.twitch.helix.TwitchAPIv5;

/**
 * Keeps the teams of the channel, updated every minute once the bot has joined its channel
 *
 * @author ScaniaTV
 */
@Component
public class TwitchTeamsCache {

    private static final long INTERVAL_MINUTES = 1;
    private static final Map<String, Team> teams = new HashMap<>();
    private final BotIdentity botIdentity;
    private final TwitchAPIv5 twitchApi;
    private final TaskScheduler taskScheduler;
    private final StopCoordinator stopCoordinator;
    private volatile ScheduledFuture<?> update;

    /**
     * Constructor
     *
     * @param botIdentity gives the channel
     * @param twitchApi gets the teams from Twitch
     * @param taskScheduler runs the updates
     * @param stopCoordinator stops the updates when the bot exits
     */
    private TwitchTeamsCache(BotIdentity botIdentity, TwitchAPIv5 twitchApi, TaskScheduler taskScheduler,
            StopCoordinator stopCoordinator) {
        this.botIdentity = botIdentity;
        this.twitchApi = twitchApi;
        this.taskScheduler = taskScheduler;
        this.stopCoordinator = stopCoordinator;
    }

    /**
     * Starts updating the teams now and every minute, and registers the step that stops it. Called once, when the bot joins its
     * channel
     */
    public void start() {
        this.update = this.taskScheduler.scheduleAtFixedRate(this::run, Duration.ofMinutes(INTERVAL_MINUTES));
        this.stopCoordinator.register(StopCoordinator.Step.TEAMS_CACHE, "Terminating the Twitch Team cache...",
                "Kill TwitchTeamsCache", this::kill);
    }

    /**
     * Method that updates the Twitch teams.
     */
    private void run() {
        try {
            updateCache();
        } catch (JSONException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }

    public void kill() {
        if (this.update != null) {
            this.update.cancel(false);
        }
    }

    /**
     * Method that updates the cache.
     */
    private void updateCache() throws JSONException {
        JSONObject teamsObj = this.twitchApi.getChannelTeams(this.botIdentity.getChannelName());

        if (teamsObj.getBoolean("_success") && teamsObj.getInt("_http") == 200) {
            JSONArray teamsArr = teamsObj.getJSONArray("teams");
            for (int i = 0; i < teamsArr.length(); i++) {
                JSONObject team = this.twitchApi.getTeam(teamsArr.getJSONObject(i).getString("name"));

                if (team.getBoolean("_success") && team.getInt("_http") == 200) {
                    teams.put(team.getString("name"), new Team(team));
                }
            }
        }
    }

    /**
     * Method that gets a team from the cache.
     *
     * @param teamName
     * @return
     */
    public Team getTeam(String teamName) {
        return teams.get(teamName);
    }

    /**
     * Private class that holds the teams information.
     */
    public class Team {

        private final JSONObject obj;

        /**
         * Class constructor.
         *
         * @param obj
         */
        public Team(JSONObject obj) {
            this.obj = obj;
        }

        /**
         * Method that returns the display name of the team.
         *
         * @return
         */
        public String getName() throws JSONException {
            return (obj.getString("display_name"));
        }

        /**
         * Method that gets the date the team was created on.
         *
         * @return
         */
        public String getCreatedAt() throws JSONException {
            return (obj.getString("created_at"));
        }

        /**
         * Method that gets the team information.
         *
         * @return
         */
        public String getInfo() throws JSONException {
            return (obj.getString("info"));
        }

        /**
         * Method that returns the team url.
         *
         * @return
         */
        public String getUrl() throws JSONException {
            return ("https://twitch.tv/team/" + obj.getString("name"));
        }

        /**
         * Method that gets the amount of users in the team.
         *
         * @return
         */
        public int getTotalMembers() throws JSONException {
            return (obj.getJSONArray("users").length());
        }

        /**
         * Method that returns a random member from the team.
         *
         * @return
         */
        public String getRandomMember() throws JSONException {
            int random = new Random().nextInt(this.getTotalMembers());

            return obj.getJSONArray("users").getJSONObject(random).getString("name");
        }

        /**
         * Method that returns a team member.
         *
         * @param username
         * @return
         */
        public JSONObject getTeamMember(String username) throws JSONException {
            JSONArray users = obj.getJSONArray("users");
            JSONObject user = null;

            for (int i = 0; i < users.length(); i++) {
                if (users.getJSONObject(i).getString("name").equalsIgnoreCase(username)) {
                    user = users.getJSONObject(i);
                    break;
                }
            }

            return user;
        }

        /**
         * Method that checks if a user is apart of a team.
         *
         * @param username
         * @return
         */
        public boolean hasUser(String username) throws JSONException {
            JSONArray users = obj.getJSONArray("users");
            boolean foundUser = false;

            for (int i = 0; i < users.length(); i++) {
                if (users.getJSONObject(i).getString("name").equalsIgnoreCase(username)) {
                    foundUser = true;
                    break;
                }
            }

            return foundUser;
        }

        /**
         * Method that returns the raw object.
         *
         * @return
         */
        public JSONObject getObject() {
            return obj;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + getEnclosingInstance().hashCode();
            result = prime * result + Objects.hash(obj);
            return result;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj)
                return true;
            if (obj == null)
                return false;
            if (getClass() != obj.getClass())
                return false;
            Team other = (Team) obj;
            if (!getEnclosingInstance().equals(other.getEnclosingInstance()))
                return false;
            return Objects.equals(this.obj, other.obj);
        }

        private TwitchTeamsCache getEnclosingInstance() {
            return TwitchTeamsCache.this;
        }
    }
}
