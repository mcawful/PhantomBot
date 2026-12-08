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
package tv.phantombot.config;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.function.Supplier;
import org.apache.commons.lang3.SystemUtils;

import tv.phantombot.RepoVersion;
import tv.phantombot.util.RandomStrings;
import tv.phantombot.web.panel.user.ConfigLogins;

public class ConfigurationManager {

    private static final String BOTLOGIN_TXT_LOCATION = "./config/botlogin.txt";
    private static final String OUAUTH_PREFIX = "oauth:";

    public static final String PROP_ENVOVERRIDE = "ENVOVERRIDE";

    public static final String PROP_BASEPORT = "baseport";
    public static final String PROP_USEHTTPS = "usehttps";
    public static final String PROP_WEBENABLE = "webenable";
    public static final String PROP_MUSICENABLE = "musicenable";
    public static final String PROP_OAUTH = "oauth";
    public static final String PROP_CHANNEL = "channel";
    public static final String PROP_OWNER = "owner";
    public static final String PROP_USER = "user";
    public static final String PROP_DEBUGON = "debugon";
    public static final String PROP_DEBUGLOG = "debuglog";
    public static final String PROP_RELOADSCRIPTS = "reloadscripts";
    public static final String PROP_RHINODEBUGGER = "rhinodebugger";
    public static final String PROP_WEBAUTH = "webauth";
    public static final String PROP_WEBAUTH_RO = "webauthro";
    public static final String PROP_PANEL_USER = "paneluser";
    public static final String PROP_PANEL_PASSWORD = "panelpassword";
    public static final String PROP_YTAUTH = "ytauth";
    public static final String PROP_YTAUTH_RO = "ytauthro";
    public static final String PROP_API_OAUTH = "apioauth";
    public static final String PROP_SILENTSCRIPTSLOAD = "silentscriptsload";
    public static final String ENV_PROP_IS_PTERODACTYL = "P_SERVER_UUID";
    public static final String PROP_IS_PTERODACTYL = "is_pterodactyl";
    public static final String PROP_PTERODACTYL_FIX = "--pterodactyl-fix";
    private static boolean newSetup = false;
    private static boolean setupStarted = false;

    private ConfigurationManager() {
        // private constructor to prevent users from instantiating a pure static class
    }

    /**
     * Loads {@code botlogin.txt}, the environment and the command line into the shared properties, and fills in missing defaults
     *
     * @return the loaded properties
     */
    public static CaselessProperties getConfiguration() {
        return getConfiguration(BOTLOGIN_TXT_LOCATION, System.getenv());
    }

    /**
     * Loads a login file, the given environment and the command line into the shared properties, and fills in missing defaults
     * <p>
     * A changed configuration is still saved to {@code ./config/botlogin.txt}
     *
     * @param location the login file to read
     * @param environment the environment variables
     * @return the loaded properties
     */
    static CaselessProperties getConfiguration(String location, Map<String, String> environment) {
        /* Properties configuration */
        CaselessProperties startProperties = CaselessProperties.instance();
        startProperties.clear();

        /* Indicates that the botlogin.txt file should be overwritten/created. */
        boolean changed = false;

        /* Load up the bot info from the bot login file */
        try {
            if (new File(location).exists()) {
                try (FileInputStream inputStream = new FileInputStream(location)) {
                    startProperties.load(inputStream);
                }
            }
        } catch (IOException ex) {
            tv.phantombot.console.err.printStackTrace(ex);
        }

        /* Load up the bot info from the environment */
        String prefix = "PHANTOMBOT_";
        boolean envOverrides = environment.containsKey(prefix + PROP_ENVOVERRIDE)
                && (environment.get(prefix + PROP_ENVOVERRIDE).equalsIgnoreCase("true")
                        || environment.get(prefix + PROP_ENVOVERRIDE).equals("1"));
        environment.entrySet().forEach((v) -> {
            String key = v.getKey().toUpperCase();
            String value = v.getValue();
            if (key.startsWith(prefix) && prefix.length() < key.length() && !key.equals(prefix + PROP_ENVOVERRIDE)) {
                key = key.substring(prefix.length()).toLowerCase();
                if (envOverrides) {
                    startProperties.setProperty(key, value);
                } else {
                    startProperties.putIfAbsent(key, value);
                }
            }
            if (key.equalsIgnoreCase(ENV_PROP_IS_PTERODACTYL)) {
                startProperties.setProperty(PROP_IS_PTERODACTYL, "1");
            }
        });

        if (RepoVersion.isDocker()) {
            startProperties.putIfAbsent("restartcmd", "/opt/PhantomBot/restartbot-docker.sh");
        }

        changed |= generateDefaultValues(startProperties);

        /* Make a new botlogin with the botName, oauth or channel is not found */
        if (startProperties.getProperty(PROP_CHANNEL, "").isBlank()
                && startProperties.getProperty(PROP_OAUTH, "").isBlank()) {
            newSetup = true;
        }

        changed |= correctCommonErrors(startProperties);

        /*
         * Iterate the properties and delete entries for anything that does not have a
         * value.
         */
        changed = startProperties.stringPropertyNames().stream()
                .map((propertyKey) -> startProperties.remove(propertyKey, ""))
                .reduce(changed, (accumulator, _item) -> accumulator | _item);

        if (!startProperties.getPropertyAsBoolean("allownonascii", false)) {
            for (String propertyKey : startProperties.stringPropertyNames()) {
                String olds = startProperties.getProperty(propertyKey, "");
                String news = olds.codePoints().filter(x -> x >= 32 || x <= 126)
                        .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();

                if (!olds.equals(news)) {
                    startProperties.setProperty(propertyKey, news);
                    changed = true;
                }
            }
        }

        /* Check to see if anything changed */
        if (changed) {
            startProperties.store(false);
        }

        // The fresh setup indicator is not a setting (see newSetup()); older versions saved it in botlogin.txt
        startProperties.remove("newsetup");

        return startProperties;
    }

    /**
     * Indicates if this start found no botlogin.txt with a channel and an OAuth token, so the setup instructions are printed; it is not
     * saved
     *
     * @return {@code true} for a new setup
     */
    public static boolean newSetup() {
        return newSetup;
    }

    public static boolean setupStarted() {
        return setupStarted;
    }

    private static boolean generateDefaultValues(CaselessProperties startProperties) {
        boolean changed = false;

        changed |= setDefaultIfMissing(startProperties, PROP_BASEPORT, "25000", "Set default baseport");
        changed |= setDefaultIfMissing(startProperties, PROP_USEHTTPS, "true", "Set default usehttps");
        changed |= setDefaultIfMissing(startProperties, PROP_WEBENABLE, "true", "Set default webenable");
        changed |= setDefaultIfMissing(startProperties, PROP_MUSICENABLE, "true", "Set default musicenable");

        /* Check to see if there's a webOauth set */
        changed |= setDefaultIfMissing(startProperties, PROP_WEBAUTH, ConfigurationManager::generateWebAuth,
                "New webauth key has been generated for " + BOTLOGIN_TXT_LOCATION);
        /* Check to see if there's a webOAuthRO set */
        changed |= setDefaultIfMissing(startProperties, PROP_WEBAUTH_RO, ConfigurationManager::generateWebAuth,
                "New webauth read-only key has been generated for " + BOTLOGIN_TXT_LOCATION);
        /* Check to see if there's a youtubeOAuth set */
        changed |= setDefaultIfMissing(startProperties, PROP_YTAUTH, ConfigurationManager::generateWebAuth,
                "New YouTube websocket key has been generated for " + BOTLOGIN_TXT_LOCATION);
        /* Check to see if there's a youtubeOAuthThro set */
        changed |= setDefaultIfMissing(startProperties, PROP_YTAUTH_RO, ConfigurationManager::generateWebAuth,
                "New YouTube read-only websocket key has been generated for " + BOTLOGIN_TXT_LOCATION);
        return changed;
    }

    private static boolean correctCommonErrors(CaselessProperties startProperties) {
        boolean changed = false;

        /* Make sure the oauth has been set correctly */
        if (startProperties.getProperty(PROP_OAUTH) != null
                && !startProperties.getProperty(PROP_OAUTH).startsWith(OUAUTH_PREFIX)
                && !startProperties.getProperty(PROP_OAUTH).isEmpty()) {
            startProperties.setProperty(PROP_OAUTH, OUAUTH_PREFIX + startProperties.getProperty(PROP_OAUTH));
            changed = true;
        }

        /* Make sure the apiOAuth has been set correctly */
        if (startProperties.getProperty(PROP_API_OAUTH) != null
                && !startProperties.getProperty(PROP_API_OAUTH).startsWith(OUAUTH_PREFIX)
                && !startProperties.getProperty(PROP_API_OAUTH).isEmpty()) {
            startProperties.setProperty(PROP_API_OAUTH, OUAUTH_PREFIX + startProperties.getProperty(PROP_API_OAUTH));
            changed = true;
        }

        /* Make sure the channelName does not have a # */
        if (startProperties.getProperty(PROP_CHANNEL) != null
                && startProperties.getProperty(PROP_CHANNEL).startsWith("#")) {
            startProperties.setProperty(PROP_CHANNEL, startProperties.getProperty(PROP_CHANNEL).substring(1));
            changed = true;
        } else if (startProperties.getProperty(PROP_CHANNEL) != null
                && startProperties.getProperty(PROP_CHANNEL).contains(".tv")) {
            startProperties.setProperty(PROP_CHANNEL, startProperties.getProperty(PROP_CHANNEL)
                    .substring(startProperties.getProperty(PROP_CHANNEL).indexOf(".tv/") + 4).replaceAll("/", ""));
            changed = true;
        }

        /* Check for the owner after the channel check is done. */
        if (startProperties.getProperty(PROP_OWNER) == null && startProperties.getProperty(PROP_CHANNEL) != null
                && !startProperties.getProperty(PROP_CHANNEL).isEmpty()) {
            startProperties.setProperty(PROP_OWNER, startProperties.getProperty(PROP_CHANNEL));
            changed = true;
        }
        return changed;
    }

    /**
     * Sets a default value to a properties object if the requested property does
     * not exist
     *
     * @param properties   the properties object to be modified
     * @param propertyName the name of the property, which should be set if null
     * @param defaultValue the default value, to which the property is set, if the
     *                     property is missing in the properties object
     * @param setMessage   the message which will be printed if the value is set to
     *                     the given default value
     * @return if the value is already present in the properties object
     */
    private static boolean setDefaultIfMissing(CaselessProperties properties, String propertyName, String defaultValue,
            String generatedMessage) {
        return setDefaultIfMissing(properties, propertyName, () -> defaultValue, generatedMessage);
    }

    /**
     * Sets a default value to a properties object if the requested property does
     * not exist
     *
     * @param properties            the properties object to be modified
     * @param propertyName          the name of the property, which should be
     *                              generated if null
     * @param defaultValueGenerator the generating function, which generates the
     *                              default value, if the property is missing in the
     *                              properties object
     * @param generatedMessage      the message which will be printed if the value
     *                              is generated
     * @return if the value is already present in the properties object and does not
     *         have to be generated
     */
    private static boolean setDefaultIfMissing(CaselessProperties properties, String propertyName,
            Supplier<String> defaultValueGenerator, String generatedMessage) {
        boolean changed = false;
        if (properties.getProperty(propertyName) == null) {
            properties.setProperty(propertyName, defaultValueGenerator.get());
            tv.phantombot.console.debug.println(generatedMessage);
            changed = true;
        }
        return changed;
    }

    /**
     * Gets a boolean value from the a properties object and prints a message
     * according to the property name.
     *
     * @param properties   the Properties object to get the boolean value from
     * @param propertyName the name of the property to get
     * @param defaulValue  the default value of the property
     * @return the value of the property. If parsing the value to a boolean fails,
     *         the default value is returned.
     */
    public static boolean getBoolean(CaselessProperties properties, String propertyName, boolean defaulValue) {
        return properties.getPropertyAsBoolean(propertyName, defaulValue);
    }

    /**
     * Prints the setup instructions when the bot was started without a configuration
     *
     * @param webPort the port the web server started on
     */
    public static void doSetup(int webPort) {
        setupStarted = true;
        if (!newSetup) {
            return;
        }

        // Spacers
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
        // Welcome
        tv.phantombot.console.out.println("Welcome to the PhantomBot setup process!");
        tv.phantombot.console.out.println("If you have any issues please join our Discord!");
        tv.phantombot.console.out.println("Discord: https://discord.gg/YKvMd78");
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();

        // OS guide links
        if (RepoVersion.isDocker()) {
            tv.phantombot.console.out.println("PhantomBot has detected that your device is running Docker");
            tv.phantombot.console.out
                    .println("We recommend using our official docker-compose.yml to setup the container:");
            tv.phantombot.console.out
                    .println("    https://github.com/PhantomBot/PhantomBot/blob/master/docker-compose.yml");
            tv.phantombot.console.out.println();
            tv.phantombot.console.out.println("Please see the comments at the top of the file for the command to run it");
            tv.phantombot.console.out.println();
            tv.phantombot.console.out.println("For automatic updates, see the comments at the top of the file");
            tv.phantombot.console.out.println("    for enabling the ouroboros profile");
            tv.phantombot.console.out.println();
            tv.phantombot.console.out
                    .println("To customize the settings within the file, see the comments throughout the file");
        } else if (SystemUtils.IS_OS_WINDOWS) {
            tv.phantombot.console.out.println("PhantomBot has detected that your device is running Windows");
            tv.phantombot.console.out.println("Here's the setup guide for Windows:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/windows");
        } else if (SystemUtils.IS_OS_LINUX) {
            tv.phantombot.console.out.println("PhantomBot has detected that your device is running Linux");
            tv.phantombot.console.out.println("Here's the setup guide for Ubuntu:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/ubuntu");
            tv.phantombot.console.out.println("Here's the setup guide for CentOS:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/centos");
        } else if (SystemUtils.IS_OS_MAC) {
            tv.phantombot.console.out.println("PhantomBot has detected that your device is running macOS");
            tv.phantombot.console.out.println("Here's the setup guide for macOS:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/macos");
        } else if (SystemUtils.IS_OS_FREE_BSD || SystemUtils.IS_OS_NET_BSD || SystemUtils.IS_OS_OPEN_BSD) {
            tv.phantombot.console.out.println("PhantomBot has detected that your device is running BSD");
            tv.phantombot.console.out.println("Sorry, we do not have any setup guides for this OS");
            tv.phantombot.console.out.println("It is probably similar to one of the Linux OSes, but may require tweaks");
            tv.phantombot.console.out.println("Here's the setup guide for Ubuntu:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/ubuntu");
            tv.phantombot.console.out.println("Here's the setup guide for CentOS:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/centos");
            tv.phantombot.console.out.println("If you are having trouble figuring it out, join Discord and someone will");
            tv.phantombot.console.out.println("  try to help");
        } else if (SystemUtils.IS_OS_UNIX) {
            tv.phantombot.console.out.println("PhantomBot has detected that your device is running Unix");
            tv.phantombot.console.out.println("Sorry, we do not have any setup guides for this OS");
            tv.phantombot.console.out.println("It is probably similar to one of the Linux OSes, but may require tweaks");
            tv.phantombot.console.out.println("Here's the setup guide for Ubuntu:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/ubuntu");
            tv.phantombot.console.out.println("Here's the setup guide for CentOS:");
            tv.phantombot.console.out.println("    https://phantombot.dev/guides/#guide=content/setupbot/centos");
            tv.phantombot.console.out.println("If you are having trouble figuring it out, join Discord and someone will");
            tv.phantombot.console.out.println("  try to help");
        } else {
            tv.phantombot.console.out.println("PhantomBot is not able to detect your OS type");
            tv.phantombot.console.out.println("Sorry, we do not have any setup guides for this OS");
            tv.phantombot.console.out.println("If you are having trouble figuring it out, join Discord and someone will");
            tv.phantombot.console.out.println("  try to help");
        }

        // Contribute
        tv.phantombot.console.out.println();
        tv.phantombot.console.out
                .println("See an issue with the setup guide for your OS? We welcome all contributies via GitHub:");
        tv.phantombot.console.out.println("    https://github.com/PhantomBot/PhantomBot");

        // Webserver info
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println("The default URL for the bots webserver is http://localhost:"
                + webPort);
        tv.phantombot.console.out.println();
        tv.phantombot.console.out
                .println("If you are hosting the bot remotely, please substitute \"localhost\" with the");
        tv.phantombot.console.out.println("    appropriate IP address, hostname, or domain name");
        tv.phantombot.console.out
                .println("NOTE: The \":" + webPort
                        + "\" part is still needed at the end");
        tv.phantombot.console.out.println("For example, \"http://coolstreamer.tv:"
                + webPort + "\"");
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
        tv.phantombot.console.out
                .println("NOTE: Due to automatic self-signed SSL being enabled by default, your browser may");
        tv.phantombot.console.out.println("    complain about an insecure connection");
        tv.phantombot.console.out.println("This error appears because a global certificate authority has not verified");
        tv.phantombot.console.out.println("    the self-signed certificate");
        tv.phantombot.console.out.println("It is safe to use the buttons provided by the browser to continue anyway");
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println("On Firefox: ");
        tv.phantombot.console.out.println("    Message title: \"Warning: Potential Security Risk Ahead\"");
        tv.phantombot.console.out
                .println("    To continue: Click \"Advanced...\", then click \"Accept the Risk and Continue\"");
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println("On Chrome/Edge: ");
        tv.phantombot.console.out.println("    Message title: \"Your connection is not private\"");
        tv.phantombot.console.out
                .println("    To continue: Click \"Advanced\", then click \"Proceed to localhost (unsafe)\"");
        tv.phantombot.console.out
                .println("    NOTE: If you are hosting remotely, \"localhost\" in the above proceed link will");
        tv.phantombot.console.out.println("    be substituted with the appropriate IP address, hostname, or domain name");
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println(
                "The current panel username is: " + ConfigLogins.panelUser(CaselessProperties.instance()));
        tv.phantombot.console.out.println(ConfigLogins.passwordLine(CaselessProperties.instance()));
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println(
                "Please open up the homepage from the bots webserver and go to the \"Bot Setup and OAuth\" page to get started");

        // Spacers
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
        tv.phantombot.console.out.println();
    }

    /* gen a oauth */
    private static String generateWebAuth() {
        return RandomStrings.generate(30);
    }
}
