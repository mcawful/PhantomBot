# FAQ

## What is PhantomBot?
PhantomBot is an actively developed open source interactive Twitch bot with a vibrant community that provides
entertainment and moderation for your channel, allowing you to focus on what matters the most to you - your game and
your viewers. PhantomBot is a bot powered by Java. PhantomBot has many modern features out of the box such as a built-in
webpanel, enhanced moderation, games, a point system, raffles, custom commands, a music player, and more! PhantomBot
can also be integrated with many services such as [StreamTip](https://streamtip.com/) and [TwitchAlerts](https://twitchalerts.com/)!

## What do I need to run PhantomBot?
PhantomBot requires Java 25 to run. It comes with the bot for 64-bit Windows, 64-bit Linux (x86_64 and ARM), and macOS on Apple
silicon. On other systems, such as 32-bit ones, install Java 25 yourself.


## What do I need to run the Control Panel?
The Control Panel has been tested on Chrome, Firefox, Internet Explorer and Edge. There is no additional software required to use the Control Panel.


## What is the PhantomBot.jsa file?
`PhantomBot.jsa` is a class data sharing archive, which makes the bot start faster. The first time a version of the bot runs, it
makes the archive in the background, half a minute after it starts, from the list of classes in `PhantomBot.classlist`. The
bot uses it from the next start.

The archive is about 120 MB and only works with the Java that made it, so there is no need to copy it when updating or moving
the bot: the new installation makes its own. `PhantomBot.jsa.attempt` records which version it was made for, so it is made
only once, even if Java can not use it.

To stop the bot from making it, set `classdataarchive` to `false` on the Bot Setup page and delete `PhantomBot.jsa`.

The Docker image comes with a newer kind of cache instead, `PhantomBot.aot`. Java can not use it together with some options,
such as `--add-opens`, a debugger or some garbage collectors in `java.opt.custom`; the bot then starts without it, a few
seconds slower.

## Where do I get my APIOauth key?
During setup, you will be provided with links to authorize the bot for both your Twitch account, so that it can act as
a channel editor, and for the bot account. You can authorize the bots on the bots webserver by clicking the **OAuth Setup** link on the homepage

## Unable to execute Restart Commands (Linux)
**Issue:**
When attempting to execute a RestartCmd, the RestartRunner reports that it has failed

**Troubleshooting steps:**
- Ensure the script or executable you are trying to run is executable to the user account the bot is running as

    `chmod +x /path/to/script`
- If the script or executable needs to be run as a different user than the bot is running as, use _chown_ and the SETUID bit

    `chown root:root restartbot-systemv.sh`

    `chmod 4755 restartbot-systemv.sh`
- Ensure the _jspawnhelper_ library, which is included in the Java distribution, is executable

    `chmod 0755 ./java-runtime-linux/lib/jspawnhelper`

## I Get an Illegal Option Error? (OSX)
**Issue:**
When attempting to run the launcher script launch.sh on OS X you get the following error:
readlink: illegal option -- f (and so on)

**Fix:**
Ensure that launch.sh is executable (chmod +x ./launch.sh) and execute that script to start the bot.



## The Bot Posts Responses Multiple Times
**Issue:**
You issue a command to the bot and it responds multiple times, for example:

Broadcaster: !points

Bot: You have 2 points!

Bot: You have 2 points!

Bot: You have 2 points!

**Fix 1:**
Shut down the extra instances of the bot using chat override, this issue is caused by extra instances of the bot running. The easiest way to fix this is to issue the following command in Twitch chat from the user who was selected as the owner during the initial setup (You can check this in botlogin.txt).
!d !exit

This will cause all copies of the bot to shut down. Once this is complete, you can start the bot again, being careful to only launch it once.

It is important to issue this directly from Twitch chat or another IRC client, but NOT from any of the bot consoles.

Using this fix, the bots will save changes, although if they are out of sync only the last bots settings will prevail.

**Fix 2:**
Shut down the extra instances of the bot via Force Quit. This action will destructively shut down the bot (ie. the bot will Force Quit without saving).
**NOTE: ** This process will also kill any other java-based programs running, as it does not provide a way to distinguish between processes.

Windows: Launch the Task Manager via Right-Click on the task bar or press CTRL+ALT+DEL
2. Switch to the Processes tab.
3. For each instance of java.exe, select it and then click End Process, confirming the action in the popup window.

Linux:
If you are using a GUI-based system, open up a command line/terminal window.
1. Issue the command sudo killall -9 java.
2. Enter your root/administrator password when prompted.


## Bot Will Not Respond in Chat:
**Issue:**
When you issue a command to the bot, you see the response in the console, but it never posts the response to chat.

**Fix:**
Ensure that you have made the bot a moderator in chat by typing the following below.
/mod MyBotName
