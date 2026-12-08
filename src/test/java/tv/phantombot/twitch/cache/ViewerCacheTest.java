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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * Checks the viewer flags {@link ViewerCache} sets from the tags of a chat message
 *
 * @author mcawful
 */
class ViewerCacheTest {

    /**
     * Twitch sends the {@code vip} tag only for a VIP
     */
    @Test
    void vipTagMakesAVip() {
        Viewer viewer = new Viewer("1");

        ViewerCache.applyMessageTags(viewer, Map.of("vip", "1"));

        assertTrue(viewer.vip());
    }

    /**
     * A message without the {@code vip} tag is from someone who is not a VIP
     */
    @Test
    void noVipTagIsNotAVip() {
        Viewer viewer = new Viewer("1").vip(true);

        ViewerCache.applyMessageTags(viewer, Map.of("mod", "1", "subscriber", "1"));

        assertFalse(viewer.vip());
        assertTrue(viewer.moderator());
        assertTrue(viewer.subscriber());
    }

    /**
     * The other flags follow their tags
     */
    @Test
    void otherFlags() {
        Viewer viewer = new Viewer("1");

        ViewerCache.applyMessageTags(viewer, Map.of("user-type", "staff", "turbo", "1", "mod", "0", "subscriber", "0"));

        assertTrue(viewer.staff());
        assertFalse(viewer.admin());
        assertTrue(viewer.turbo());
        assertFalse(viewer.moderator());
        assertFalse(viewer.subscriber());
    }
}
