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
package tv.phantombot.script;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import tv.phantombot.app.RuntimeFlags;

/**
 * Keeps the loaded scripts, by path
 */
@Component
public class ScriptManager {

    private final Map<String, Script> scripts = new HashMap<>();
    private final ObjectProvider<ScriptFileWatcher> scriptFileWatcherProvider;

    /**
     * Constructor
     *
     * @param scriptFileWatcherProvider provides the {@link ScriptFileWatcher}, which reloads changed scripts when {@code reloadscripts} is on
     */
    ScriptManager(ObjectProvider<ScriptFileWatcher> scriptFileWatcherProvider) {
        this.scriptFileWatcherProvider = scriptFileWatcherProvider;
    }

    /**
     * @param scriptFile
     * @param fileName
     * @throws java.io.IOException
     */
    public void loadScript(File scriptFile, String fileName) throws IOException {
        if (scripts.containsKey(scriptFile.toPath().toString()) && !scripts.get(scriptFile.toPath().toString()).isKilled()) {
            return;
        }

        Script script = new Script(scriptFile, fileName);

        if (RuntimeFlags.isReloadScripts()) {
            try {
                this.scriptFileWatcherProvider.getObject().addScript(script);
            } catch (BeansException ex) {
                tv.phantombot.console.err.printStackTrace(ex);
            }
        }

        scripts.put(scriptFile.toPath().toString(), script);
        script.load();
    }

    /**
     * @param scriptFile
     * @throws java.io.IOException
     */
    public void reloadScript(File scriptFile) throws IOException {
        if (!scripts.containsKey(scriptFile.toPath().toString()) || scripts.get(scriptFile.toPath().toString()).isKilled()) {
            return;
        }

        Script script = scripts.get(scriptFile.toPath().toString());
        script.reload(false);
    }

    /**
     * @param scriptFile
     * @return
     * @throws java.io.IOException
     */
    public Script reloadScriptR(File scriptFile) throws IOException {
        reloadScript(scriptFile);
        return getScript(scriptFile);
    }

    /**
     * @param scriptFile
     * @param fileName
     * @return
     * @throws java.io.IOException
     */
    public Script loadScriptR(File scriptFile, String fileName) throws IOException {
        loadScript(scriptFile, fileName);
        return getScript(scriptFile);
    }

    /**
     * @param scriptFile
     * @return file
     * @throws java.io.IOException
     */
    public Script getScript(File scriptFile) throws IOException {
        if (!scripts.containsKey(scriptFile.toPath().toString())) {
            return null;
        }

        if (scripts.get(scriptFile.toPath().toString()).isKilled()) {
            scripts.remove(scriptFile.toPath().toString());
            return null;
        }

        return scripts.get(scriptFile.toPath().toString());
    }

    /**
     * @return file
     */
    public Map<String, Script> getScripts() {
        return scripts;
    }
}
