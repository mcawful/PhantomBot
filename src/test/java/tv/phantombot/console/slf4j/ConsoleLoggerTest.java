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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Optional;

import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.netty.util.internal.logging.InternalLoggerFactory;
import tv.phantombot.config.CaselessProperties;

/**
 * Checks where {@link ConsoleLogger} writes the log lines of the libraries, and which it drops
 *
 * @author mcawful
 */
class ConsoleLoggerTest {

    private PrintStream oldOut;
    private PrintStream oldErr;
    private ByteArrayOutputStream out;
    private ByteArrayOutputStream err;

    /**
     * Captures the console
     */
    @BeforeEach
    void captureConsole() {
        this.oldOut = System.out;
        this.oldErr = System.err;
        this.out = new ByteArrayOutputStream();
        this.err = new ByteArrayOutputStream();
        System.setOut(new PrintStream(this.out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(this.err, true, StandardCharsets.UTF_8));
    }

    /**
     * Puts the console back and turns library debug output off
     */
    @AfterEach
    void restoreConsole() {
        System.setOut(this.oldOut);
        System.setErr(this.oldErr);
        ConsoleServiceProvider.setDebugEnabled(false);
        CaselessProperties.instance().remove("webauth");
    }

    private String out() {
        return this.out.toString(StandardCharsets.UTF_8);
    }

    private String err() {
        return this.err.toString(StandardCharsets.UTF_8);
    }

    /**
     * SLF4J uses this provider
     */
    @Test
    void isTheProvider() {
        assertInstanceOf(ConsoleLoggerFactory.class, LoggerFactory.getILoggerFactory());
    }

    /**
     * Errors go to the error output, warnings to the warning output, info is dropped, and debug only when turned on
     */
    @Test
    void mapsTheLevels() {
        Logger logger = LoggerFactory.getLogger("test.library.levels");
        logger.error("broken {}", 1);
        logger.warn("careful {}", 2);
        logger.info("informed {}", 3);
        logger.debug("detail {}", 4);
        logger.trace("trace {}", 5);

        assertTrue(this.err().contains("[ERROR]") && this.err().contains("[test.library.levels] broken 1"), this.err());
        assertTrue(this.out().contains("[WARN]") && this.out().contains("[test.library.levels] careful 2"), this.out());
        assertFalse(this.out().contains("informed") || this.err().contains("informed"));
        assertFalse(this.out().contains("detail") || this.out().contains("trace 5"));

        ConsoleServiceProvider.setDebugEnabled(true);
        logger.info("informed again");
        logger.debug("detail {}", 6);
        logger.trace("trace {}", 7);

        assertFalse(this.out().contains("informed again"));
        assertTrue(this.out().contains("[DEBUG]") && this.out().contains("[test.library.levels] detail 6"), this.out());
        assertTrue(this.out().contains("[test.library.levels] trace 7"), this.out());
    }

    /**
     * jOOQ's debug output and its statement log are never written, even with library debug output on; its warnings are
     */
    @Test
    void neverWritesJooqDebug() throws Exception {
        ConsoleServiceProvider.setDebugEnabled(true);
        assertFalse(LoggerFactory.getLogger("org.jooq.tools.LoggerListener").isDebugEnabled());
        assertFalse(LoggerFactory.getLogger("org.jooq.tools.LoggerListener").isWarnEnabled());
        assertFalse(LoggerFactory.getLogger("org.jooq.impl.DefaultExecuteContext").isDebugEnabled());
        assertFalse(LoggerFactory.getLogger("org.jooq.Constants").isTraceEnabled());
        assertTrue(LoggerFactory.getLogger("org.jooq.impl.DefaultExecuteContext").isWarnEnabled());

        try (Connection connection = DriverManager.getConnection("jdbc:h2:mem:consoleloggertest")) {
            DSLContext dsl = DSL.using(connection, SQLDialect.H2);
            dsl.execute("CREATE TABLE secrets (v VARCHAR(100))");
            dsl.insertInto(DSL.table("secrets"), DSL.field("v")).values("madeUpStoredValue42").execute();
            assertEquals("madeUpStoredValue42", dsl.fetchValue("SELECT v FROM secrets"));
        }

        assertFalse(this.out().contains("madeUpStoredValue42") || this.err().contains("madeUpStoredValue42"), this.out() + this.err());
        assertFalse(this.out().contains("secrets") || this.err().contains("secrets"), this.out() + this.err());
    }

    /**
     * The Netty DNS resolver logger is never written
     */
    @Test
    void dropsTheDnsResolverLogger() {
        Logger logger = LoggerFactory.getLogger("io.netty.resolver.dns.DefaultDnsServerAddressStreamProvider");
        logger.warn("Default DNS servers");
        logger.error("Default DNS servers");

        assertFalse(this.out().contains("Default DNS servers") || this.err().contains("Default DNS servers"));
    }

    /**
     * Secret values in a line are hidden, on the console as in the log
     */
    @Test
    void filtersSecrets() {
        CaselessProperties.instance().setProperty("webauth", "madeUpLibraryToken");
        LoggerFactory.getLogger("test.library.secrets").warn("sent {}", "madeUpLibraryToken");

        assertFalse(this.out().contains("madeUpLibraryToken"), this.out());
        assertTrue(this.out().contains("[test.library.secrets] sent ***"), this.out());
    }

    /**
     * A log call made while a line is written is dropped instead of writing again
     */
    @Test
    void dropsCallsMadeWhileWriting() {
        Logger logger = LoggerFactory.getLogger("test.library.recursion");
        Object argument = new Object() {
            @Override
            public String toString() {
                logger.warn("inner line");
                return "outer value";
            }
        };
        logger.warn("line with {}", argument);
        logger.warn("next line");

        assertTrue(this.out().contains("line with outer value"), this.out());
        assertFalse(this.out().contains("inner line"), this.out());
        assertTrue(this.out().contains("next line"), this.out());
    }

    /**
     * The line names the method that logged, not SLF4J or the adapter a library logs through
     * <p>
     * This test is in a console package, which the caller search skips, so the calls are made from {@link Optional#ifPresent}
     */
    @Test
    void namesTheCaller() {
        Optional.of(LoggerFactory.getLogger("test.library.caller")).ifPresent(l -> l.warn("direct"));
        Optional.of(InternalLoggerFactory.getInstance("test.library.netty")).ifPresent(l -> l.warn("through netty"));

        int lines = 0;
        for (String line : this.out().split("\\R")) {
            if (line.contains("direct") || line.contains("through netty")) {
                assertTrue(line.contains("[ifPresent()@Optional.java:"), line);
                lines++;
            }
        }
        assertEquals(2, lines, this.out());
        assertTrue(this.out().contains("[test.library.netty] through netty"), this.out());
    }

    /**
     * Without debug output, the console gets only the class and message of an exception and the log the whole stack trace
     */
    @Test
    void shortensExceptionsOnTheConsole() {
        LoggerFactory.getLogger("test.library.exception").error("failed", new IllegalStateException("madeUpReason"));

        assertTrue(this.err().contains("[test.library.exception] failed (java.lang.IllegalStateException: madeUpReason)"), this.err());
        assertFalse(this.err().contains("\tat "), this.err());
    }
}
