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
package tv.phantombot.app;

import tv.phantombot.RepoVersion;

/**
 * The bot's version texts and the banner it prints at startup
 *
 * @author mcawful
 */
public final class BotInfo {

    private BotInfo() {
    }

    /**
     * Returns the version line, such as {@code PhantomBot Version: 3.24.2.0 (stable, Docker)}
     *
     * @return the version line
     */
    public static String version() {
        return "PhantomBot Version: " + RepoVersion.getPhantomBotVersion() + " (" + RepoVersion.getBuildType() + (RepoVersion.isDocker() ? ", Docker" : "") + ")";
    }

    /**
     * Returns the build revision line
     *
     * @return the build revision line
     */
    public static String revision() {
        return "Build Revision: " + RepoVersion.getRepoVersion();
    }

    /**
     * Returns the version line with the revision, shown on the panel's information tab
     *
     * @return the version and revision
     */
    public static String info() {
        return version() + " (Revision: " + RepoVersion.getRepoVersion() + ")";
    }

    /**
     * Returns the Java and OS versions with the bot's version, for the console
     *
     * @return the text, starting and ending with a line break
     */
    public static String systemInfo() {
        return "\r\nJava Version: " + System.getProperty("java.runtime.version") + "\r\nOS Version: " + System.getProperty("os.name") + " "
                + System.getProperty("os.version") + " (" + System.getProperty("os.arch") + ")\r\n" + info() + "\r\n\r\n";
    }

    /**
     * Indicates if the build is a nightly
     *
     * @return {@code true} for a nightly build
     */
    public static boolean isNightly() {
        return RepoVersion.isNightlyBuild();
    }

    /**
     * Indicates if the build is a pre-release
     *
     * @return {@code true} for a pre-release build
     * @deprecated This build type is not used
     */
    @Deprecated(since = "3.8.0.0", forRemoval = true)
    public static boolean isPrerelease() {
        return RepoVersion.isPrereleaseBuild();
    }

    /**
     * Returns the suffix of the release download for this system, such as {@code -win} or {@code -arm64}
     *
     * @return the suffix; {@code -bot_only} if there is no download for this system
     */
    public static String osSuffix() {
        String os = "";
        String osname = System.getProperty("os.name").toLowerCase();

        if (osname.contains("win")) {
            os = "-win";
        } else if (osname.contains("bsd")) {
            os = "-bot_only";
        } else if (System.getProperty("os.arch").equalsIgnoreCase("arm64") || System.getProperty("os.arch").equalsIgnoreCase("aarch64")) {
            os = "-arm64";
        } else if (System.getProperty("os.arch").toLowerCase().startsWith("arm")) {
            os = "-arm32";
        } else if (osname.contains("mac")) {
            os = "-mac";
        } else if (osname.contains("nix") || osname.contains("nux") || osname.contains("aix")) {
            os = "-lin";
        }

        if (os.isEmpty()) {
            os = "-bot_only";
        }

        return os;
    }

    /**
     * Prints the version, the authors and the website at startup
     */
    public static void printBanner() {
        tv.phantombot.console.out.println("");
        tv.phantombot.console.out.println(version());
        tv.phantombot.console.out.println(revision());
        tv.phantombot.console.out.println("Creator: mast3rplan");
        tv.phantombot.console.out.println("Developers: gmt2001, Kojitsari, ScaniaTV, & IllusionaryOne");
        tv.phantombot.console.out.println("https://phantombot.dev/");
        tv.phantombot.console.out.println("");
        if (RepoVersion.isStressTest()) {
            tv.phantombot.console.out.println("----------------");
            tv.phantombot.console.out.println("Stress Test Mode");
            tv.phantombot.console.out.println("----------------");
            tv.phantombot.console.out.println("");
        }
    }
}
