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
package tv.phantombot;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.annotation.Bean;

/**
 * The Spring Boot application which runs the bot
 * <p>
 * {@link PhantomBot#main(String[])} checks Java and the command line and loads the configuration, then calls {@link #run()}.
 * The bot is started once the application context is ready
 */
@SpringBootApplication(proxyBeanMethods = false)
public class PhantomBotApplication {

    /**
     * Starts the application context, which then starts the bot
     * <p>
     * Spring's own logging and banner are turned off, since the bot writes its output through {@link com.gmt2001.Console}
     */
    static void run() {
        System.setProperty(LoggingSystem.SYSTEM_PROPERTY, LoggingSystem.NONE);
        new SpringApplicationBuilder(PhantomBotApplication.class)
            .web(WebApplicationType.NONE)
            .bannerMode(Banner.Mode.OFF)
            .logStartupInfo(false)
            .run();
    }

    /**
     * Starts the bot once the application context is ready
     *
     * @return the runner which starts the bot
     */
    @Bean
    ApplicationRunner startPhantomBot() {
        return args -> PhantomBot.start();
    }
}
