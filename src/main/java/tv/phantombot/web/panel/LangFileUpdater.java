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
package tv.phantombot.web.panel;

import org.json.JSONException;
import org.json.JSONStringer;

import tv.phantombot.app.PhantomBotApplication;

/**
 * Bridges to the custom language files, for scripts and addons
 *
 * @deprecated Inject {@link LangFileService}
 */
@Deprecated
public final class LangFileUpdater {

    private LangFileUpdater() {
    }

    /**
     * Gets a custom language file, with the missing entries filled in from the bot's language and from English
     *
     * @param langFile the file, below the language folder
     * @return the entries as a JSON array
     * @deprecated Inject {@link LangFileService} and use {@link LangFileService#getCustomLang(String)}
     */
    @Deprecated
    public static String getCustomLang(String langFile) throws JSONException {
        return PhantomBotApplication.getBean(LangFileService.class).getCustomLang(langFile);
    }

    /**
     * Saves a custom language file
     *
     * @param stringArray the entries as a JSON array
     * @param langFile the file, below the language folder
     * @param jso the reply, which gets any errors and the result
     * @deprecated Inject {@link LangFileService} and use {@link LangFileService#updateCustomLang(String, String, JSONStringer)}
     */
    @Deprecated
    public static void updateCustomLang(String stringArray, String langFile, JSONStringer jso) throws JSONException {
        PhantomBotApplication.getBean(LangFileService.class).updateCustomLang(stringArray, langFile, jso);
    }

    /**
     * Lists the English language files
     *
     * @return the files, below the language folder
     * @deprecated Inject {@link LangFileService} and use {@link LangFileService#getLangFiles()}
     */
    @Deprecated
    public static String[] getLangFiles() {
        return PhantomBotApplication.getBean(LangFileService.class).getLangFiles();
    }
}
