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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.concurrent.ConcurrentTaskScheduler;

import tv.phantombot.app.PhantomBotApplication;
import tv.phantombot.config.CaselessCommandLineArguments;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.console.Logger;
import tv.phantombot.event.EventBus;
import tv.phantombot.scheduling.ExecutorService;

/**
 * Lists the bean definitions that come from Spring and Spring Boot rather than from the bot's own classes, and compares them with
 * {@code src/test/resources/contract/spring-beans.txt}
 * <p>
 * The application is prepared as {@link PhantomBotApplication#run(CaselessCommandLineArguments)} does, but the context only reads its bean
 * definitions: no bean of the bot is created and nothing starts. With lazy initialization most of these beans are never created; the
 * list shows what creating every bean at startup would add. Run the tests with {@code -Pupdate.docs} to write the file instead
 *
 * @author mcawful
 */
class SpringBeansTest {

    private static final Path LIST = ScriptSources.PROJECT.resolve("src").resolve("test").resolve("resources").resolve("contract")
            .resolve("spring-beans.txt");

    /**
     * An application context that stops after its bean definitions are complete, before any bean is created
     */
    static final class DefinitionsOnlyContext extends AnnotationConfigApplicationContext {

        @Override
        public void refresh() {
            prepareRefresh();
            ConfigurableListableBeanFactory beanFactory = obtainFreshBeanFactory();
            prepareBeanFactory(beanFactory);
            postProcessBeanFactory(beanFactory);
            invokeBeanFactoryPostProcessors(beanFactory);
            initApplicationEventMulticaster();
        }
    }

    /**
     * Prepares the application and returns the definitions that are not the bot's: those whose class, or the bean whose method creates
     * them, is outside {@code tv.phantombot}
     *
     * @return one line per definition: its name and where it comes from, sorted
     */
    private static Set<String> springDefinitions() {
        String loggingSystem = System.getProperty(LoggingSystem.SYSTEM_PROPERTY);
        System.setProperty(LoggingSystem.SYSTEM_PROPERTY, LoggingSystem.NONE);

        try (ConfigurableApplicationContext context = new SpringApplicationBuilder(PhantomBotApplication.class)
                .contextFactory(type -> new DefinitionsOnlyContext())
                .web(WebApplicationType.NONE)
                .bannerMode(Banner.Mode.OFF)
                .logStartupInfo(false)
                .registerShutdownHook(false)
                .lazyInitialization(true)
                .properties("spring.config.location=optional:classpath:/")
                .initializers(applicationContext -> {
                    ConfigurableListableBeanFactory beanFactory = applicationContext.getBeanFactory();
                    beanFactory.registerSingleton("caselessCommandLineArguments", new CaselessCommandLineArguments());
                    beanFactory.registerSingleton("caselessProperties", CaselessProperties.instance());
                    beanFactory.registerSingleton("eventBus", EventBus.instance());
                    beanFactory.registerSingleton("logger", Logger.instance());
                    beanFactory.registerSingleton("phantomBotExecutor", ExecutorService.executorService());
                    beanFactory.registerSingleton("taskScheduler", new ConcurrentTaskScheduler(ExecutorService.executorService()));
                })
                .run()) {
            ConfigurableListableBeanFactory beanFactory = context.getBeanFactory();
            Set<String> lines = new TreeSet<>();

            for (String name : beanFactory.getBeanDefinitionNames()) {
                BeanDefinition definition = beanFactory.getBeanDefinition(name);
                String source = definition.getFactoryMethodName() != null
                        ? (definition.getFactoryBeanName() != null ? definitionClass(beanFactory, definition.getFactoryBeanName())
                                : definition.getBeanClassName()) + "." + definition.getFactoryMethodName()
                        : definition.getBeanClassName();

                if (source != null && !source.startsWith("tv.phantombot.")) {
                    lines.add(name + " " + source);
                }
            }

            return lines;
        } finally {
            if (loggingSystem == null) {
                System.clearProperty(LoggingSystem.SYSTEM_PROPERTY);
            } else {
                System.setProperty(LoggingSystem.SYSTEM_PROPERTY, loggingSystem);
            }
        }
    }

    /**
     * The class of a bean definition, following a factory method to the class that declares it
     *
     * @param beanFactory the bean factory
     * @param name the bean name
     * @return the class name
     */
    private static String definitionClass(ConfigurableListableBeanFactory beanFactory, String name) {
        BeanDefinition definition = beanFactory.getBeanDefinition(name);
        return definition.getBeanClassName() != null ? definition.getBeanClassName() : definitionClass(beanFactory, definition.getFactoryBeanName());
    }

    /**
     * The definitions from Spring and Spring Boot are the ones listed; the shared task scheduler is the bot's, so Spring Boot's own task
     * executor and scheduler back off
     *
     * @throws IOException if the list can not be read or written
     */
    @Test
    void listsTheSpringBeans() throws IOException {
        Set<String> actual = springDefinitions();

        assertTrue(actual.stream().noneMatch(l -> l.startsWith("taskScheduler ") || l.startsWith("applicationTaskExecutor ")), actual.toString());

        if (Boolean.getBoolean("phantombot.updateDocs")) {
            Files.writeString(LIST, String.join("\n", actual) + "\n", StandardCharsets.UTF_8);
        }

        List<String> expected = Files.readAllLines(LIST, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank()).toList();
        assertEquals(String.join("\n", expected), String.join("\n", actual));
    }
}
