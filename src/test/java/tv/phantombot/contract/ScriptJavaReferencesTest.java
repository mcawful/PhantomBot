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
package tv.phantombot.contract;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import tv.phantombot.app.PhantomBotApplication;

/**
 * Checks that every Java class and member the shipped scripts name through {@code Packages} or a top-level Java package still
 * exists, so a class that is moved or renamed without updating the scripts fails the build, and that the only classes of the bot
 * they name are those on {@code contract/script-java-allowlist.txt}
 *
 * @author mcawful
 */
class ScriptJavaReferencesTest {

    /**
     * A dotted name starting with a package Rhino knows, optionally after {@code Packages.}
     */
    static final Pattern REFERENCE = Pattern.compile(
            "(?<![\\w$.])(Packages\\.)?((?:java|javax|org|com|net|edu|tv|reactor|discord4j)\\.[A-Za-z_]\\w*(?:\\s*\\.\\s*[A-Za-z_$][\\w$]*)*)");

    /**
     * The top-level packages Rhino offers without {@code Packages.}
     */
    static final Set<String> BARE_PACKAGES = Set.of("java", "javax", "org", "com", "net", "edu");

    /**
     * A call right after a reference, and the member read on its result
     */
    private static final Pattern CALL_THEN_MEMBER = Pattern.compile("\\s*\\.\\s*([A-Za-z_$][\\w$]*)");

    /**
     * A local name given to a dotted name, such as {@code let Test = Packages.tv.phantombot.Test;}
     */
    private static final Pattern ALIAS = Pattern.compile("\\b(?:let|const|var)\\s+([A-Za-z_$][\\w$]*)\\s*=\\s*"
            + REFERENCE.pattern() + "\\s*;");

    /**
     * The bot's classes scripts may name
     */
    private static final List<ScriptJavaAllowList.Entry> ALLOWED = ScriptJavaAllowList.entries();

    /**
     * A class found for a dotted name, and the names after it
     *
     * @param type the class
     * @param rest the names that follow the class
     */
    record Resolved(Class<?> type, List<String> rest) {
    }

    /**
     * Every referenced class loads, and every member read on it exists
     */
    @Test
    void scriptsOnlyNameJavaClassesAndMembersThatExist() {
        Set<String> failures = new TreeSet<>();
        int references = 0;
        for (ScriptSources.Script script : ScriptSources.scripts()) {
            Matcher m = REFERENCE.matcher(script.code());
            while (m.find()) {
                List<String> chain = Arrays.stream(m.group(2).split("\\.")).map(String::trim).toList();
                if (m.group(1) == null && !BARE_PACKAGES.contains(chain.get(0))) {
                    continue;
                }
                references++;
                String problem = check(chain, script.code(), m.end());
                if (problem != null) {
                    failures.add(script.at(m.start()) + " " + m.group(2).replaceAll("\\s", "") + ": " + problem);
                }
            }
            checkAliases(script.code()).forEach((at, problem) -> failures.add(script.at(at) + " " + problem));
        }
        assertTrue(references > 250, "Expected more than 250 Java references in the scripts, found " + references);
        assertTrue(failures.isEmpty(), "Scripts name Java classes or members that do not exist:\n" + String.join("\n", failures));
    }

    /**
     * A script naming {@link PhantomBotApplication} is refused
     */
    @Test
    void refusesTheApplicationContext() {
        assertNotNull(check(List.of("tv", "phantombot", "app", "PhantomBotApplication", "publishEvent"), "", 0));
    }

    /**
     * A class of the bot that is not on the list is refused, and one that is on it is not
     */
    @Test
    void refusesBotClassesNotOnTheList() {
        assertNotNull(check(List.of("tv", "phantombot", "twitch", "helix", "Helix", "getChannelId"), "", 0));
        assertNull(check(List.of("tv", "phantombot", "twitch", "helix", "Helix", "PredictionStatus", "LOCKED"), "", 0));
    }

    /**
     * A static member read through a local name given to a class is checked like one read on the dotted name
     */
    @Test
    void followsLocalNamesGivenToClasses() {
        String code = "let T = Packages.tv.phantombot.twitch.eventsub.subscriptions.Test; T.sendTestEvent(a);"
                + " let D = Packages.tv.phantombot.util.DurationString; D.from(b);";
        Map<Integer, String> problems = checkAliases(code);
        assertTrue(problems.values().stream().anyMatch(problem -> problem.startsWith("T.sendTestEvent: ")), problems.toString());
        assertTrue(problems.values().stream().noneMatch(problem -> problem.startsWith("D.")), problems.toString());
    }

    /**
     * Every class named on the list exists
     */
    @Test
    void everyListedClassExists() {
        List<String> missing = ALLOWED.stream().filter(entry -> !entry.isPackage()).filter(entry -> {
            Resolved resolved = resolve(Arrays.asList(entry.name().split("\\.")));
            return resolved == null || !resolved.rest().isEmpty();
        }).map(ScriptJavaAllowList.Entry::name).toList();
        assertTrue(missing.isEmpty(), "Classes on contract/script-java-allowlist.txt that do not exist: " + missing);
    }

    /**
     * Checks one reference
     *
     * @param chain the dotted name, split at the dots
     * @param code the script, without comments or literal text
     * @param end the position after the dotted name
     * @return a description of the problem, or {@code null} if the reference is fine
     */
    private static String check(List<String> chain, String code, int end) {
        Resolved resolved = resolve(chain);
        if (resolved == null) {
            return "no such class";
        }
        if (resolved.type() == PhantomBotApplication.class) {
            return "scripts do not reach the application context; give them a global instead";
        }
        if (!ScriptJavaAllowList.allows(ALLOWED, resolved.type())) {
            return "not on contract/script-java-allowlist.txt; scripts reach the bot through the $ globals";
        }
        if (resolved.rest().isEmpty()) {
            return null;
        }
        String member = resolved.rest().get(0);
        if (!ScriptSources.hasMember(resolved.type(), member, true)) {
            return "no static member " + member + " on " + resolved.type().getName();
        }
        if (resolved.rest().size() == 1) {
            return checkCallResult(resolved.type(), member, code, end);
        }
        return null;
    }

    /**
     * Checks the static members a script reads through a local name given to a class, such as
     * {@code let Test = Packages.tv.phantombot.Test; Test.member()}; a name given to more than one class in the script is
     * skipped
     *
     * @param code the script, without comments or literal text
     * @return the position and a description of each problem
     */
    static Map<Integer, String> checkAliases(String code) {
        Map<String, Set<Class<?>>> aliases = new HashMap<>();
        Matcher m = ALIAS.matcher(code);
        while (m.find()) {
            List<String> chain = Arrays.stream(m.group(3).split("\\.")).map(String::trim).toList();
            if (m.group(2) == null && !BARE_PACKAGES.contains(chain.get(0))) {
                continue;
            }
            Resolved resolved = resolve(chain);
            if (resolved != null && resolved.rest().isEmpty()) {
                aliases.computeIfAbsent(m.group(1), name -> new HashSet<>()).add(resolved.type());
            }
        }

        Map<Integer, String> problems = new TreeMap<>();
        aliases.forEach((name, types) -> {
            if (types.size() != 1) {
                return;
            }
            Class<?> type = types.iterator().next();
            Matcher use = Pattern.compile("(?<![\\w$.])" + Pattern.quote(name) + "\\s*\\.\\s*([A-Za-z_$][\\w$]*)").matcher(code);
            while (use.find()) {
                String member = use.group(1);
                if (Arrays.stream(type.getClasses()).anyMatch(nested -> nested.getSimpleName().equals(member))) {
                    continue;
                }
                String problem = ScriptSources.hasMember(type, member, true) ? checkCallResult(type, member, code, use.end())
                        : "no static member " + member + " on " + type.getName();
                if (problem != null) {
                    problems.put(use.start(), name + "." + member + ": " + problem);
                }
            }
        });
        return problems;
    }

    /**
     * When the reference ends in a static method that is called, checks the member the script reads on the result
     *
     * @param type the class holding the method
     * @param method the method name
     * @param code the script, without comments or literal text
     * @param end the position after the method name
     * @return a description of the problem, or {@code null} if there is none or the result's type is not known
     */
    private static String checkCallResult(Class<?> type, String method, String code, int end) {
        int close = closingParenthesis(code, end);
        if (close < 0) {
            return null;
        }
        Matcher next = CALL_THEN_MEMBER.matcher(code).region(close + 1, code.length());
        if (!next.lookingAt()) {
            return null;
        }
        String member = next.group(1);
        List<Method> methods = ScriptSources.methods(type, method, true);
        for (Method candidate : methods) {
            Class<?> result = candidate.getReturnType();
            if (result == Object.class || result.isPrimitive() || ScriptSources.hasMember(result, member, false)) {
                return null;
            }
        }
        return methods.isEmpty() ? null : "no member " + member + " on the result of " + type.getName() + "." + method + "()";
    }

    /**
     * Finds the parenthesis closing a call that starts at a position
     *
     * @param code the script, without comments or literal text
     * @param from the position where the call may start
     * @return the position of the closing parenthesis, or -1 if no call starts there
     */
    private static int closingParenthesis(String code, int from) {
        int i = from;
        while (i < code.length() && Character.isWhitespace(code.charAt(i))) {
            i++;
        }
        if (i >= code.length() || code.charAt(i) != '(') {
            return -1;
        }
        int depth = 0;
        for (; i < code.length(); i++) {
            if (code.charAt(i) == '(') {
                depth++;
            } else if (code.charAt(i) == ')' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Finds the longest prefix of a dotted name that is a class, then follows nested classes
     *
     * @param chain the dotted name, split at the dots
     * @return the class and the names after it, or {@code null} if no prefix is a class
     */
    static Resolved resolve(List<String> chain) {
        for (int k = chain.size(); k > 0; k--) {
            Class<?> type = load(String.join(".", chain.subList(0, k)));
            if (type != null) {
                List<String> rest = new ArrayList<>(chain.subList(k, chain.size()));
                Class<?> nested;
                while (!rest.isEmpty() && (nested = load(type.getName() + "$" + rest.get(0))) != null) {
                    type = nested;
                    rest.remove(0);
                }
                return new Resolved(type, rest);
            }
        }
        return null;
    }

    /**
     * Loads a class without initializing it
     *
     * @param name the binary name of the class
     * @return the class, or {@code null} if there is none
     */
    static Class<?> load(String name) {
        try {
            return Class.forName(name, false, ScriptJavaReferencesTest.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError ex) {
            return null;
        }
    }
}
