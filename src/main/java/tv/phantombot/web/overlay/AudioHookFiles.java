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
package tv.phantombot.web.overlay;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.apache.commons.io.FilenameUtils;

/**
 * The audio files the alerts overlay can play: audio hooks in {@code ./config/audio-hooks/} and the sounds next to image alerts
 *
 * @author mcawful
 */
public final class AudioHookFiles {

    /**
     * The audio file extensions, in the order the overlay tries them
     */
    public static final String[] AUDIO_EXTS = {"mp3", "aac", "ogg", "wav", "m4a"};

    private AudioHookFiles() {
    }

    /**
     * Returns the audio files in a folder with the same base name as a file, in the order of {@link #AUDIO_EXTS}
     *
     * @param name the file name; any folder and extension are ignored
     * @param folder the folder to look in
     * @return the names of the audio files found
     */
    public static List<String> candidates(String name, String folder) {
        String baseName = FilenameUtils.getBaseName(name);
        Path basePath = Path.of(folder);

        List<String> found = new ArrayList<>();
        for (String ext : AUDIO_EXTS) {
            Path candidate = basePath.resolve(baseName + "." + ext);
            if (Files.exists(candidate) && Files.isRegularFile(candidate)) {
                found.add(baseName + "." + ext);
            }
        }
        return found;
    }
}
