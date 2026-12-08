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
package tv.phantombot.web.server;

import java.util.List;

/**
 * A bean that answers paths of the web server, which {@link WebHandlerRegistry#registerRoutes(WebController)} registers
 *
 * @author mcawful
 */
public interface WebController {

    /**
     * Lists the paths this controller answers
     *
     * @return the paths, each with its sign-in check and handler
     */
    List<WebRoute> routes();
}
