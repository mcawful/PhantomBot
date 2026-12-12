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

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.apache.commons.lang3.SystemUtils;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Service;

import com.sun.management.HotSpotDiagnosticMXBean;

import tv.phantombot.RepoVersion;
import tv.phantombot.app.StopCoordinator.Step;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.util.Reflect;

/**
 * Makes the class data sharing archive that {@code java.opt} names ({@code PhantomBot.jsa}), which makes the bot start faster
 * <p>
 * An archive only works with the Java runtime that made it, so each install makes its own: half a minute after the bot starts,
 * if the JVM is not using an archive, this runs {@code java -Xshare:dump} in the background from the class list that comes with
 * the bot ({@code PhantomBot.classlist}). The next start uses it. Java ignores a missing or outdated archive, and
 * {@code java.opt} turns off its messages about one, so a bot without one starts as before.
 * <p>
 * It is tried once for each jar and Java runtime, so an archive the JVM can not use, for example with {@code -Xshare:off}, is not
 * made again on every start. The Docker image comes with an ahead-of-time cache instead, made when the image is built, so nothing
 * is done there
 *
 * @author mcawful
 */
@Service
public final class ClassDataArchiveService {

    /**
     * The class list that comes with the bot, in the bot folder
     */
    static final String CLASS_LIST = "PhantomBot.classlist";
    private static final Duration DELAY = Duration.ofSeconds(30);
    /**
     * Prefixes of the JVM options that change how the archive must be laid out, and of the module options the archive records;
     * the dump is given the same ones, since Java reports a difference on every start
     */
    private static final List<String> LAYOUT_OPTIONS = List.of("-Xmx", "-Xms", "-XX:MaxHeapSize=", "-XX:InitialHeapSize=", "-XX:MaxRAM",
            "-XX:InitialRAM", "-XX:MinRAM", "-XX:+UseCompressed", "-XX:-UseCompressed", "-XX:ObjectAlignmentInBytes=",
            "-XX:+UseCompactObjectHeaders", "-XX:-UseCompactObjectHeaders", "--add-exports=", "--add-opens=", "--add-modules=",
            "--add-reads=", "--enable-native-access=");
    private static final int OUTPUT_LINES = 20;

    private final CaselessProperties caselessProperties;
    private final TaskScheduler taskScheduler;
    private final StopCoordinator stopCoordinator;
    private volatile Process process;
    private volatile boolean stopped;

    /**
     * Constructor
     *
     * @param caselessProperties the {@link CaselessProperties}, for {@code classdataarchive}
     * @param taskScheduler the {@link TaskScheduler}, which runs the check a while after startup
     * @param stopCoordinator the {@link StopCoordinator}, which stops a dump that is still running when the bot stops
     */
    ClassDataArchiveService(CaselessProperties caselessProperties, TaskScheduler taskScheduler, StopCoordinator stopCoordinator) {
        this.caselessProperties = caselessProperties;
        this.taskScheduler = taskScheduler;
        this.stopCoordinator = stopCoordinator;
    }

    /**
     * Schedules the check, unless it is turned off or the bot runs in Docker
     */
    public void start() {
        if (this.isEnabled() && !RepoVersion.isDocker()) {
            this.taskScheduler.schedule(this::check, Instant.now().plus(DELAY));
        }
    }

    /**
     * Indicates if the bot may make the archive
     *
     * @return {@code true} unless {@code classdataarchive} is {@code false}
     */
    public boolean isEnabled() {
        /**
         * @botproperty classdataarchive - If `true`, the bot makes a class data sharing archive (`PhantomBot.jsa`) in its folder in the background, once for each version of the bot, which makes it start faster. To stop using an existing archive, also delete `PhantomBot.jsa`. Default `true`
         * @botpropertycatsort classdataarchive 300 50 Misc
         */
        return this.caselessProperties.getPropertyAsBoolean("classdataarchive", true);
    }

    /**
     * Stops a dump that is still running when the bot stops; the dump's thread then removes its unfinished file
     */
    private void stop() {
        this.stopped = true;
        Process running = this.process;
        if (running != null && running.isAlive()) {
            running.destroyForcibly();
        }
    }

    /**
     * Starts the dump if the JVM is not using an archive and this jar and Java runtime have not been tried before
     */
    private void check() {
        HotSpotDiagnosticMXBean vm = ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class);
        String archiveName = vm.getVMOption("SharedArchiveFile").getValue();
        List<String> inputArguments = ManagementFactory.getRuntimeMXBean().getInputArguments();
        if (archiveName.isBlank() || System.getProperty("java.vm.info", "").contains("sharing") || inputArguments.contains("-Xshare:off")
                || !this.isEnabled()) {
            return;
        }

        String classPath = System.getProperty("java.class.path", "");
        Path folder = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        Path jar = folder.resolve(classPath);
        Path list = Paths.get(Reflect.GetExecutionPath(), CLASS_LIST);
        if (classPath.contains(File.pathSeparator) || !classPath.endsWith(".jar") || !Files.isRegularFile(jar) || !Files.isRegularFile(list)) {
            tv.phantombot.console.debug.println("No class data archive is made: no class list, or the bot does not run from one jar");
            return;
        }

        Path archive = folder.resolve(archiveName);
        Path attempt = archive.resolveSibling(archive.getFileName() + ".attempt");
        String key;
        try {
            key = attemptKey(jar);
            if (Files.isRegularFile(attempt) && Files.readString(attempt, StandardCharsets.UTF_8).equals(key)) {
                tv.phantombot.console.debug.println("The class data archive was already tried for this jar and Java runtime");
                return;
            }
        } catch (IOException ex) {
            tv.phantombot.console.debug.println("No class data archive is made: " + ex.getMessage());
            return;
        }
        if (!Files.isWritable(archive.getParent())) {
            tv.phantombot.console.debug.println("No class data archive is made, the folder can not be written");
            return;
        }

        List<String> command = new ArrayList<>();
        if (!SystemUtils.IS_OS_WINDOWS && Files.isExecutable(Paths.get("/usr/bin/nice"))) {
            command.addAll(List.of("/usr/bin/nice", "-n", "10"));
        }
        command.add(ProcessHandle.current().info().command().orElse(Paths.get(System.getProperty("java.home"), "bin", "java").toString()));
        command.addAll(layoutOptions(inputArguments));
        Path temporary = archive.resolveSibling(archive.getFileName() + ".tmp");
        command.addAll(List.of("-Xshare:dump", "-XX:SharedClassListFile=" + list, "-XX:SharedArchiveFile=" + temporary, "-cp", classPath));

        this.stopCoordinator.register(Step.CLASS_DATA_ARCHIVE, this::stop);
        Thread thread = new Thread(() -> this.dump(command, folder, temporary, archive, attempt, key), "PhantomBot-ClassDataArchive");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Runs the dump, puts the new archive in place of the old one, and records the attempt, unless the bot stopped it
     */
    private void dump(List<String> command, Path folder, Path temporary, Path archive, Path attempt, String key) {
        Deque<String> output = new ArrayDeque<>();
        try {
            Files.deleteIfExists(temporary);
            tv.phantombot.console.debug.println("Making the class data archive: " + String.join(" ", command));
            this.process = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true).start();
            if (this.stopped) {
                // The bot began to stop while the process was starting
                this.process.destroyForcibly();
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(this.process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (output.size() == OUTPUT_LINES) {
                        output.removeFirst();
                    }
                    output.addLast(line);
                }
            }
            int status = this.process.waitFor();
            if (this.stopped) {
                Files.deleteIfExists(temporary);
                return;
            }
            Files.writeString(attempt, key, StandardCharsets.UTF_8);
            if (status != 0 || !Files.isRegularFile(temporary)) {
                String message = "The class data archive could not be made (exit status " + status + "); the bot starts as before";
                tv.phantombot.console.warn.println(message, message + System.lineSeparator() + String.join(System.lineSeparator(), output));
                Files.deleteIfExists(temporary);
                return;
            }

            // Java writes the archive read-only, which would keep Windows from replacing or deleting it
            temporary.toFile().setWritable(true);
            try {
                Files.move(temporary, archive, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, archive, StandardCopyOption.REPLACE_EXISTING);
            }
            tv.phantombot.console.out.println("Made the class data archive " + archive.getFileName() + "; the bot starts faster from the next start");
        } catch (IOException ex) {
            tv.phantombot.console.warn.println("The class data archive could not be made: " + ex.getMessage());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            this.process = null;
        }
    }

    /**
     * Picks the JVM options that change how the archive must be laid out, such as the heap size and compressed pointers, and
     * the module options
     *
     * @param inputArguments the options this JVM was started with
     * @return the ones the dump must be given too
     */
    static List<String> layoutOptions(List<String> inputArguments) {
        List<String> options = new ArrayList<>();
        for (String argument : inputArguments) {
            if (LAYOUT_OPTIONS.stream().anyMatch(argument::startsWith)
                    || (argument.startsWith("-XX:+Use") && argument.endsWith("GC"))) {
                options.add(argument);
            }
        }
        return options;
    }

    /**
     * Identifies a jar and the Java runtime running it, so the archive is tried once for each pair
     *
     * @param jar the bot's jar
     * @return the key
     * @throws IOException if the jar can not be read
     */
    private static String attemptKey(Path jar) throws IOException {
        return Files.size(jar) + " " + Files.getLastModifiedTime(jar).toMillis() + " " + System.getProperty("java.home") + " "
                + System.getProperty("java.vm.version");
    }
}
