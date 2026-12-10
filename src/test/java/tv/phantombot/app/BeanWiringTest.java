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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ScheduledExecutorService;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.support.SimpleBeanDefinitionRegistry;
import org.springframework.context.annotation.AnnotationBeanNameGenerator;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.TaskScheduler;

import tv.phantombot.PhantomBot;
import tv.phantombot.config.CaselessCommandLineArguments;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.console.Logger;
import tv.phantombot.event.EventBus;

/**
 * Checks the wiring of the bot's beans without creating any of them: every constructor parameter can be given exactly one bean, the
 * beans do not depend on each other in a circle except through {@link ObjectProvider}, and only the listed parameters are providers
 *
 * @author mcawful
 */
class BeanWiringTest {

    /**
     * The objects registered by hand in {@link PhantomBotApplication}, by bean name
     */
    private static final Map<String, Class<?>> REGISTERED = Map.of(
            "caselessCommandLineArguments", CaselessCommandLineArguments.class,
            "caselessProperties", CaselessProperties.class,
            "eventBus", EventBus.class,
            "logger", Logger.class,
            "phantomBotExecutor", ScheduledExecutorService.class,
            "taskScheduler", TaskScheduler.class,
            "uncaughtExceptionHandler", UncaughtExceptionHandler.class);

    /**
     * The types outside the bot's packages that Spring or Spring Security give to the bot's beans
     */
    private static final Set<String> SPRING_TYPES = Set.of(
            "org.springframework.beans.factory.config.ConfigurableListableBeanFactory",
            "org.springframework.security.config.web.server.ServerHttpSecurity",
            "org.springframework.security.web.server.WebFilterChainProxy");

    private static final Map<String, Bean> BEANS = new LinkedHashMap<>();

    /**
     * One bean: its name, its type, and the constructor or factory method Spring calls to create it
     *
     * @param name the bean name
     * @param type the class, or the return type of the {@code @Bean} method
     * @param creator the constructor or {@code @Bean} method
     * @param factory the bean whose {@code @Bean} method creates it; {@code null} for a class or a static method
     */
    private record Bean(String name, Class<?> type, Executable creator, String factory) {
    }

    /**
     * Finds the bean definitions as {@link PhantomBotApplication} does: the components under {@code tv.phantombot} in the bot's own classes,
     * the {@code @Bean} methods of those classes, and the objects registered by hand
     *
     * @throws Exception if a class can not be loaded
     */
    @BeforeAll
    static void findBeans() throws Exception {
        if (!BEANS.isEmpty()) {
            return;
        }

        CodeSource mainClasses = PhantomBot.class.getProtectionDomain().getCodeSource();
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(true);
        SimpleBeanDefinitionRegistry registry = new SimpleBeanDefinitionRegistry();

        for (BeanDefinition definition : scanner.findCandidateComponents("tv.phantombot")) {
            Class<?> type = Class.forName(definition.getBeanClassName(), false, BeanWiringTest.class.getClassLoader());
            if (!Objects.equals(type.getProtectionDomain().getCodeSource().getLocation(), mainClasses.getLocation())) {
                continue;
            }

            String name = AnnotationBeanNameGenerator.INSTANCE.generateBeanName(definition, registry);
            BEANS.put(name, new Bean(name, type, constructor(type), null));

            for (Method method : type.getDeclaredMethods()) {
                org.springframework.context.annotation.Bean annotation = method.getAnnotation(org.springframework.context.annotation.Bean.class);
                if (annotation != null) {
                    String beanName = annotation.name().length > 0 ? annotation.name()[0] : method.getName();
                    BEANS.put(beanName, new Bean(beanName, method.getReturnType(), method, Modifier.isStatic(method.getModifiers()) ? null : name));
                }
            }
        }

        REGISTERED.forEach((name, type) -> BEANS.put(name, new Bean(name, type, null, null)));
    }

    /**
     * The constructor Spring uses: the only one, or the one marked {@link Autowired}, or the one without parameters
     *
     * @param type the bean class
     * @return the constructor
     */
    private static Constructor<?> constructor(Class<?> type) {
        Constructor<?>[] constructors = type.getDeclaredConstructors();

        if (constructors.length == 1) {
            return constructors[0];
        }

        for (Constructor<?> constructor : constructors) {
            if (constructor.isAnnotationPresent(Autowired.class)) {
                return constructor;
            }
        }

        for (Constructor<?> constructor : constructors) {
            if (constructor.getParameterCount() == 0) {
                return constructor;
            }
        }

        throw new AssertionError(type.getName() + " has several constructors and none for Spring");
    }

    /**
     * The beans that can be given for a type
     *
     * @param type the type asked for
     * @return the beans of that type
     */
    private static List<Bean> candidates(Class<?> type) {
        return BEANS.values().stream().filter(b -> type.isAssignableFrom(b.type())).toList();
    }

    /**
     * The type argument of a generic parameter, such as {@code X} in {@code ObjectProvider<X>}
     *
     * @param parameter the parameter
     * @return the class of the type argument
     */
    private static Class<?> typeArgument(Parameter parameter) {
        Type type = ((ParameterizedType) parameter.getParameterizedType()).getActualTypeArguments()[0];
        return (Class<?>) (type instanceof ParameterizedType parameterized ? parameterized.getRawType() : type);
    }

    /**
     * Resolves one parameter as Spring would, and records the beans it needs at once
     *
     * @param bean the bean being created
     * @param parameter the parameter
     * @param problems collects the parameters that can not be resolved
     * @return the names of the beans created with it; empty for an {@link ObjectProvider} or a {@link Lazy} parameter
     */
    private static Set<String> resolve(Bean bean, Parameter parameter, List<String> problems) {
        Class<?> type = parameter.getType();
        String where = bean.name() + " (" + parameter.getDeclaringExecutable() + ") parameter " + parameter.getName();

        if (ObjectProvider.class.equals(type)) {
            if (candidates(typeArgument(parameter)).isEmpty() && !SPRING_TYPES.contains(typeArgument(parameter).getName())) {
                problems.add(where + ": no bean of type " + typeArgument(parameter).getName());
            }
            return Set.of();
        }

        if (Collection.class.isAssignableFrom(type)) {
            return names(candidates(typeArgument(parameter)));
        }

        if (SPRING_TYPES.contains(type.getName())) {
            return Set.of();
        }

        List<Bean> found = candidates(type);
        if (found.size() > 1) {
            found = found.stream().filter(b -> b.name().equals(parameter.getName())).toList();
        }

        if (found.size() != 1) {
            problems.add(where + ": " + (found.isEmpty() ? "no bean" : "several beans") + " of type " + type.getName()
                    + " for the parameter name" + (parameter.isNamePresent() ? "" : " (compiled without -parameters)"));
            return Set.of();
        }

        return parameter.isAnnotationPresent(Lazy.class) ? Set.of() : names(found);
    }

    private static Set<String> names(List<Bean> beans) {
        Set<String> names = new LinkedHashSet<>();
        beans.forEach(b -> names.add(b.name()));
        return names;
    }

    /**
     * The beans each bean needs created before it, through its constructor or {@code @Bean} method parameters and the bean whose
     * {@code @Bean} method creates it
     *
     * @param problems collects the parameters that can not be resolved
     * @return the dependencies, by bean name
     */
    private static Map<String, Set<String>> dependencies(List<String> problems) {
        Map<String, Set<String>> dependencies = new LinkedHashMap<>();

        for (Bean bean : BEANS.values()) {
            Set<String> needs = new LinkedHashSet<>();
            if (bean.creator() != null) {
                for (Parameter parameter : bean.creator().getParameters()) {
                    needs.addAll(resolve(bean, parameter, problems));
                }
            }
            if (bean.factory() != null) {
                needs.add(bean.factory());
            }
            dependencies.put(bean.name(), needs);
        }

        return dependencies;
    }

    /**
     * Finds the bot's beans, and the main classes were compiled with their parameter names, which Spring uses to choose between beans of the
     * same type
     */
    @Test
    void findsTheBeans() {
        assertTrue(BEANS.size() > 100, BEANS.keySet().toString());
        assertTrue(BEANS.containsKey("phantomBot"));
        assertTrue(BEANS.get("phantomBot").creator().getParameters()[0].isNamePresent(), "compiled without -parameters");
    }

    /**
     * Every constructor and {@code @Bean} method parameter can be given exactly one bean, choosing by parameter name between several, and
     * every {@link ObjectProvider} has a bean to give
     */
    @Test
    void resolvesEveryParameter() {
        List<String> problems = new ArrayList<>();
        dependencies(problems);

        assertEquals(List.of(), problems);
    }

    /**
     * The only {@link ObjectProvider} parameters, as {@code bean parameter}: each breaks a circle of beans that need each other, or
     * keeps the lazy {@link tv.phantombot.discord.DiscordAPI} from being created at startup. Every other bean is given directly
     */
    private static final Set<String> PROVIDERS = Set.of(
            "TMISlashCommands chatConnectionServiceProvider",
            "connectionConsoleCommands discordApiProvider",
            "externalListActions discordProvider",
            "helix twitchAuthServiceProvider",
            "helix viewerCacheProvider",
            "phantomBot discordApiProvider",
            "scriptGlobals discordApiProvider",
            "tmiContext chatConnectionServiceProvider",
            "twitchCache scriptGlobalsProvider",
            "twitchValidate twitchAuthServiceProvider");

    /**
     * Only the parameters in {@link #PROVIDERS} are {@link ObjectProvider}s
     */
    @Test
    void usesOnlyTheListedProviders() {
        Set<String> providers = new TreeSet<>();

        for (Bean bean : BEANS.values()) {
            if (bean.creator() != null) {
                for (Parameter parameter : bean.creator().getParameters()) {
                    if (ObjectProvider.class.equals(parameter.getType())) {
                        providers.add(bean.name() + " " + parameter.getName());
                    }
                }
            }
        }

        assertEquals(new TreeSet<>(PROVIDERS), providers);
    }

    /**
     * The beans created with each other form no circle; Spring Boot refuses circular references, so a circle must go through an
     * {@link ObjectProvider}
     */
    @Test
    void hasNoCircularDependencies() {
        Map<String, Set<String>> dependencies = dependencies(new ArrayList<>());
        Set<String> cycles = new TreeSet<>();
        Map<String, Integer> state = new LinkedHashMap<>();

        for (String name : dependencies.keySet()) {
            visit(name, dependencies, state, new ArrayList<>(), cycles);
        }

        assertEquals(Set.of(), cycles);
    }

    /**
     * Depth-first search that records each circle it finds
     *
     * @param name the bean
     * @param dependencies the dependencies by bean name
     * @param state 1 while a bean is on the path, 2 once it is done
     * @param path the beans on the path
     * @param cycles collects the circles
     */
    private static void visit(String name, Map<String, Set<String>> dependencies, Map<String, Integer> state, List<String> path,
            Set<String> cycles) {
        Integer current = state.get(name);
        if (current != null) {
            if (current == 1) {
                cycles.add(String.join(" -> ", path.subList(path.indexOf(name), path.size())) + " -> " + name);
            }
            return;
        }

        state.put(name, 1);
        path.add(name);
        for (String dependency : dependencies.getOrDefault(name, Set.of())) {
            visit(dependency, dependencies, state, path, cycles);
        }
        path.remove(path.size() - 1);
        state.put(name, 2);
    }
}
