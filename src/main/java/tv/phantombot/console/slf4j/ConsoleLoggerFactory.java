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
package tv.phantombot.console.slf4j;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.slf4j.ILoggerFactory;
import org.slf4j.Logger;

/**
 * Makes one {@link ConsoleLogger} per logger name
 *
 * @author mcawful
 */
final class ConsoleLoggerFactory implements ILoggerFactory {

    private final ConcurrentMap<String, ConsoleLogger> loggers = new ConcurrentHashMap<>();

    /**
     * {@inheritDoc}
     */
    @Override
    public Logger getLogger(String name) {
        return this.loggers.computeIfAbsent(name, ConsoleLogger::new);
    }
}
