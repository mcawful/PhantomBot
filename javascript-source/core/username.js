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

/*
 * The methods of the removed $.username and $.usernameCache Java objects, answered from $.viewer.
 * New scripts should use $.viewer.
 */
(function () {
    /*
     * @function hasUser
     *
     * @param {string} userName the login name
     * @returns {boolean} true if the viewer cache knows the login, without asking Twitch
     */
    function hasUser(userName) {
        return $.viewer.loginExists(userName);
    }

    /*
     * @function resolve
     *
     * @param {string} username the login name
     * @param {object} tags the Java map of the message's tags, to take the display name from; optional
     * @returns {string} the display name, asking Twitch if the viewer cache does not know it; the login name in lower
     * case if Twitch does not know it either
     */
    function resolve(username, tags) {
        let lusername = $.javaString(username).toLowerCase();

        if (hasUser(lusername)) {
            return $.viewer.getByLogin(lusername).name();
        }

        if ($.equalsIgnoreCase(username, 'jtv') || $.equalsIgnoreCase(username, 'twitchnotify')) {
            return $.javaString(username);
        }

        if (tags !== undefined && tags !== null && tags.containsKey('display-name')
                && $.equalsIgnoreCase(tags.get('display-name'), lusername)) {
            return tags.get('display-name');
        }

        $.viewer.getByLogin(lusername);
        if (hasUser(lusername)) {
            return $.viewer.getByLogin(lusername).name();
        }

        return lusername;
    }

    /*
     * @function exists
     *
     * @param {string} userName the login name
     * @returns {boolean} true if the viewer cache knows the login, after asking Twitch if it did not
     */
    function exists(userName) {
        if (hasUser(userName)) {
            return true;
        }

        $.viewer.getByLogin(userName);
        return hasUser(userName);
    }

    /*
     * @function get
     *
     * @param {string} userName the login name
     * @returns {string} the display name if the viewer cache knows the login; the login name otherwise
     */
    function get(userName) {
        return hasUser(userName) ? resolve(userName) : $.javaString(userName);
    }

    /*
     * @function getID
     *
     * @param {string} userName the login name
     * @returns {string} the user id, asking Twitch if the viewer cache does not know it; 0 if Twitch does not know it either
     */
    function getID(userName) {
        let viewer = $.viewer.getByLogin(userName);
        return viewer !== null ? viewer.id() : $.javaString('0');
    }

    $.username = { // @deprecated export
        resolve: resolve,
        exists: exists,
        hasUser: hasUser,
        get: get,
        getID: getID
    };

    $.usernameCache = { // @deprecated export
        hasUser: function (username) {
            let chatters = $.viewer.chatters();
            for (let i = 0; i < chatters.size(); i++) {
                if ($.equalsIgnoreCase(chatters.get(i).login(), username)) {
                    return true;
                }
            }
            return false;
        },
        addUser: function () {
        }
    };
})();
