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
package tv.phantombot.web.panel.actions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import org.json.JSONObject;
import org.json.JSONStringer;
import org.springframework.stereotype.Component;

import tv.phantombot.util.PathValidator;
import tv.phantombot.web.overlay.WsAlertsPollsHandler;

/**
 * Saves the audio hook files uploaded from the panel in chunks
 *
 * @author mcawful
 */
@Component
public class AudioHookUploads {

    private static final long MAX_AUDIO_HOOK_UPLOAD_SIZE = 10L * 1024 * 1024;

    /**
     * Writes a chunk of an audio hook file uploaded from the panel to {@code ./config/audio-hooks}
     * <p>
     * Chunks are written to a {@code .part} file, which is moved into place once the final chunk is received
     * <p>
     * Whitespace in the file name is replaced with underscores, since audio hook names are passed as a single command argument
     *
     * @param params The request params: {@code name}, {@code offset}, {@code data} (base64), {@code final}, and {@code overwrite}
     * @param jsonObject The response to add any errors to
     */
    public void upload(JSONObject params, JSONStringer jsonObject) {
        String name = params.getString("name").replaceAll("\\s", "_");
        long offset = params.getLong("offset");
        boolean overwrite = params.optBoolean("overwrite", false);
        Path target;
        Path part;

        try {
            Path fileName = Paths.get(name).getFileName();
            if (fileName == null || !fileName.toString().equals(name) || name.startsWith(".")) {
                throw new InvalidPathException(name, "Not a plain file name");
            }

            target = Paths.get("./config/audio-hooks", name);
            part = Paths.get("./config/audio-hooks", name + ".part");
        } catch (InvalidPathException ex) {
            RemoteQueryAction.error(jsonObject, "400", "Bad Request", "Invalid file name");
            return;
        }

        int dot = name.lastIndexOf('.');
        String ext = dot > 0 ? name.substring(dot + 1).toLowerCase() : "";
        if (Arrays.stream(WsAlertsPollsHandler.AUDIO_EXTS).noneMatch(e -> e.equals(ext))) {
            RemoteQueryAction.error(jsonObject, "415", "Unsupported Media Type", "Allowed file types: " + String.join(", ", WsAlertsPollsHandler.AUDIO_EXTS));
            return;
        }

        if (!PathValidator.isValidPathShared(target.toString()) || !PathValidator.isValidPathShared(part.toString())) {
            RemoteQueryAction.error(jsonObject, "403", "Forbidden", "Invalid path");
            return;
        }

        if (offset == 0 && !overwrite && Files.exists(target)) {
            RemoteQueryAction.error(jsonObject, "409", "Conflict", "File already exists");
            return;
        }

        byte[] data;
        try {
            data = java.util.Base64.getDecoder().decode(params.getString("data"));
        } catch (IllegalArgumentException ex) {
            RemoteQueryAction.error(jsonObject, "400", "Bad Request", "Invalid file data");
            return;
        }

        if (offset < 0 || offset + data.length > MAX_AUDIO_HOOK_UPLOAD_SIZE) {
            RemoteQueryAction.error(jsonObject, "413", "Payload Too Large", "Audio hooks are limited to " + (MAX_AUDIO_HOOK_UPLOAD_SIZE / 1024 / 1024) + "MB");
            return;
        }

        try {
            if (offset == 0) {
                Files.write(part, data);
            } else if (Files.exists(part) && Files.size(part) == offset) {
                Files.write(part, data, StandardOpenOption.APPEND);
            } else {
                RemoteQueryAction.error(jsonObject, "400", "Bad Request", "Unexpected offset, please retry the upload");
                return;
            }

            if (params.optBoolean("final", false)) {
                if (overwrite) {
                    Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.move(part, target);
                }
            }
        } catch (IOException ex) {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ex2) {
                tv.phantombot.console.err.printStackTrace(ex2);
            }

            RemoteQueryAction.error(jsonObject, "500", "Internal Server Error", "IOException: " + ex.getMessage());
            tv.phantombot.console.err.printStackTrace(ex);
        }
    }
}
