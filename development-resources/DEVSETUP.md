# Development Setup Guide  
This guide is for the people that would like to contribute to PhantomBot and do it well. <3

Please have a read on [CODESTYLE.md](CODESTYLE.md), any code that does not apply to these rules will not get merged.

## General (All other IDE's)
This section is for all IDE's not mentioned in this guide.  
It's very global, so you might need to take some extra steps to get it to work for you.

1. Fork the [PhantomBot repository](https://github.com/PhantomBot/PhantomBot).
2. Check out your fork and open it in your favorite IDE.
2. Set the project Java SDK to [17](http://www.oracle.com/technetwork/java/javase/overview/index.html).
3. Import the folder as a [Gradle](https://gradle.org/) project (`build.gradle.kts`). The Gradle wrapper (`gradlew`, `gradlew.bat`) downloads Gradle itself.
4. Build with `./gradlew dist` (`gradlew.bat dist` on Windows). The bot is built into `dist/PhantomBot-custom`.

DONE! Happy coding <3

## JetBrains IntelliJ  
This section also applies to JetBrains PHPStorm, wich is great for JavaScript, but lacks Java support.
You can get JetBrains IntelliJ [here](https://www.jetbrains.com/idea/).

1. Fork the [PhantomBot repository](https://github.com/PhantomBot/PhantomBot).
2. Open up IntelliJ, so you have the start screen.  
  From there you can check out (Check out from Version Control) your fork and open it up.
3. Open up a file from `./src/main/java/` where IntelliJ will ask you for a project SDK. Use SDK [17](http://www.oracle.com/technetwork/java/javase/overview/index.html).
4. Next up mark the directory `./javascript-source` as "Sources Root".  
  *"Mark Directory As" in the context menu.*
5. Load `build.gradle.kts` as a Gradle project.  
  *IntelliJ might have already asked this of you and you were right in accepting it*

DONE! Happy coding <3

## Netbeans  
You can get Netbeans [here](https://netbeans.org/downloads/).

1. Open up NetBeans. 
2. Clone the repository using Team -> Git -> Clone.
3. Enter the repository url and your GitHub password or select your ssh key.
4. Choose a destination folder. Next page!
5. Select the branches you want. Click Next!
6. Check if everything is okay. Then click Finish!
7. When the clone process is finished, open the cloned folder with File -> Open Project.
  NetBeans opens it as a Gradle project.

DONE! Happy coding <3

## Eclipse  
You can get Eclipse [here](https://www.eclipse.org/downloads/).

1. Open up Eclipse
2. Clone repository using File -> Import
3. Type on filter text **Git**, then select **Projects from Git**. Click **Next**.
4. Select **Clone URI**. Click **Next**.
5. Paste or enter repository url. On **Authentication** column enter your GitHub username and password. **Next** page!
6. Select the branches you want. Click **Next**.
7. Choose a destination folder, default branch and remote name. Click **Next**.
8. When the clone process is finished, use File -> Import again, type on filter text **Gradle** and select **Existing Gradle Project**. Click **Next**.
9. Click **Browse** to select the destination folder. Press **Finish**.
  The dependencies are imported automatically.

## Visual Studio Code - Dev Container
You can get Visual Studio Code [here](https://code.visualstudio.com/).
Using Dev Containers also requires that you have Docker installed, full guide to getting started with Dev Containers is [here](https://code.visualstudio.com/docs/devcontainers/tutorial).

1. Fork the [PhantomBot repository](https://github.com/PhantomBot/PhantomBot).
2. Check out your fork and open it in Visual Studio Code.
3. Run the `Dev Containers: Open Folder in Container...` command from the Command Palette (F1) or quick actions Status bar item.
4. Wait for the container to download and configure.
5. Once the container is running, open up a terminal.
6. Use the command `make build` to build PhantomBot (builds into the folder 'dist/PhantomBot-custom').
7. Use the command `make run` to start your newly built PhantomBot instance. You should be prompted to open up PhantomBot in a browser. If not, open a browser and enter the URL `https://localhost:25000/`.
8. To stop PhantomBot, kill the process in the terminal with the keyboard command 'Ctrl+C'. If your instance of PhantomBot has crashed and is running as a zombie process, open a new terminal in the devcontainer and run the command `make kill`.
9. If you need to quickly rebuild PhantomBot and start the process, the command `make rebuild` will build and run PhantomBot.

DONE! Happy coding <3
