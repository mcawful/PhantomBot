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

import java.awt.GraphicsEnvironment;
import java.util.List;

import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ConcurrentTaskScheduler;
import org.springframework.util.ReflectionUtils;

import tv.phantombot.console.Logger;
import tv.phantombot.console.LoggingSetup;
import tv.phantombot.scheduling.ExecutorService;

import tv.phantombot.PhantomBot;
import tv.phantombot.config.CaselessCommandLineArguments;
import tv.phantombot.config.CaselessProperties;
import tv.phantombot.event.EventBus;
import tv.phantombot.event.Listener;
import tv.phantombot.event.ManualEventRegistration;

/**
 * The Spring Boot application which runs the bot
 * <p>
 * {@link PhantomBot#main(String[])} checks Java and the command line and loads the configuration, then calls {@link #run()}.
 * Before the application context creates its beans, its initializer sets the uncaught exception handler and the logging and prints the
 * banner; Spring then creates every bean at startup. {@link PhantomBot} starts the bot once the application context is ready, and stops it
 * when the context closes
 */
@SpringBootApplication(proxyBeanMethods = false, scanBasePackages = "tv.phantombot")
@EnableScheduling
public class PhantomBotApplication {

    /**
     * The packages scanned for beans, as in {@code scanBasePackages}
     */
    private static final List<String> SCAN_PACKAGES = List.of("tv.phantombot");

    /**
     * The application context, from the moment it is created
     */
    private static volatile ApplicationContext context = null;

    /**
     * Starts the application context, which then starts the bot
     * <p>
     * Spring's own logging and banner are turned off, since the bot writes its output through {@link tv.phantombot.console}. Spring does not read
     * {@code application.properties} or {@code application.yml} files from the bot's folders, and Java decides if it runs headless, as it did
     * before Spring
     *
     * @param arguments the command line arguments, registered as a bean
     */
    public static void run(CaselessCommandLineArguments arguments) {
        System.setProperty(LoggingSystem.SYSTEM_PROPERTY, LoggingSystem.NONE);
        System.setProperty("spring.config.location", "optional:classpath:/");
        new SpringApplicationBuilder(PhantomBotApplication.class)
            .web(WebApplicationType.NONE)
            .headless(GraphicsEnvironment.isHeadless())
            .bannerMode(Banner.Mode.OFF)
            .logStartupInfo(false)
            .initializers(applicationContext -> initialize(applicationContext, arguments))
            .run();
    }

    /**
     * Registers the objects which are made before Spring starts, runs the first steps of the bot, and keeps the application context for
     * {@link #publishEvent(Object)}
     *
     * @param applicationContext the application context, before it is refreshed
     * @param arguments the command line arguments
     */
    private static void initialize(ConfigurableApplicationContext applicationContext, CaselessCommandLineArguments arguments) {
        ConfigurableListableBeanFactory beanFactory = applicationContext.getBeanFactory();
        CaselessProperties caselessProperties = CaselessProperties.instance();
        Logger logger = Logger.instance();
        beanFactory.registerSingleton("caselessCommandLineArguments", arguments);
        beanFactory.registerSingleton("caselessProperties", caselessProperties);
        beanFactory.registerSingleton("eventBus", EventBus.instance());
        beanFactory.registerSingleton("logger", logger);
        registerExecutor(beanFactory);
        logger.updateTimeZone();
        startEarly(beanFactory, caselessProperties, logger);
        PhantomBotApplication.context = applicationContext;
    }

    /**
     * Sets the uncaught exception handler and the logging and prints the banner, before any bean of the bot is created, so that what
     * the beans print while they are created comes after the banner and is logged as set up here
     *
     * @param beanFactory the bean factory, where the exception handler is registered
     * @param caselessProperties the bot's properties
     * @param logger the {@link Logger}
     */
    private static void startEarly(ConfigurableListableBeanFactory beanFactory, CaselessProperties caselessProperties, Logger logger) {
        DebugSettings debugSettings = new DebugSettings(caselessProperties);
        // debuglog turns debug output on as well, sent to the log only
        RuntimeFlags.applyDebugOn(debugSettings.debugOn());

        tv.phantombot.console.debug.println("Set uncaught exception handler");
        UncaughtExceptionHandler uncaughtExceptionHandler = new UncaughtExceptionHandler(debugSettings, logger);
        Thread.setDefaultUncaughtExceptionHandler(uncaughtExceptionHandler);
        beanFactory.registerSingleton("uncaughtExceptionHandler", uncaughtExceptionHandler);

        LoggingSetup loggingSetup = new LoggingSetup(debugSettings);
        loggingSetup.apply();
        BotInfo.printBanner();
        loggingSetup.removePlaceholder();
    }

    /**
     * Registers the shared thread pool of {@link ExecutorService}, which exists before Spring starts, and a {@link ConcurrentTaskScheduler}
     * over it as {@code taskScheduler}
     * <p>
     * The pool is still shut down by {@link PhantomBot#onExit()}, not by Spring. The scheduler passes the exceptions of its tasks on to the
     * pool, which prints them through {@link tv.phantombot.console.err}, so a repeating task that throws stops, as with
     * {@link ExecutorService#scheduleAtFixedRate(Runnable, long, long, java.util.concurrent.TimeUnit)}
     *
     * @param beanFactory the bean factory
     */
    static void registerExecutor(ConfigurableListableBeanFactory beanFactory) {
        ConcurrentTaskScheduler taskScheduler = new ConcurrentTaskScheduler(ExecutorService.executorService());
        taskScheduler.setErrorHandler(ReflectionUtils::rethrowRuntimeException);
        beanFactory.registerSingleton("phantomBotExecutor", ExecutorService.executorService());
        beanFactory.registerSingleton("taskScheduler", taskScheduler);
    }

    /**
     * Keeps Spring from closing the bot's beans when the application context closes, since {@link PhantomBot#onExit()} shuts them down
     *
     * @return the post-processor which removes the inferred destroy methods
     */
    @Bean
    static BeanFactoryPostProcessor noInferredDestroyMethods() {
        return beanFactory -> {
            for (String name : beanFactory.getBeanDefinitionNames()) {
                BeanDefinition beanDefinition = beanFactory.getBeanDefinition(name);
                String className = beanDefinition.getBeanClassName();

                if (className != null && SCAN_PACKAGES.stream().anyMatch(p -> className.startsWith(p + "."))) {
                    beanDefinition.setDestroyMethodName("");
                }
            }
        };
    }

    /**
     * Registers each {@link Listener} bean on the {@link EventBus} when Spring creates it, unless its class has
     * {@link ManualEventRegistration}
     *
     * @return the post-processor which registers the listeners
     */
    @Bean
    static BeanPostProcessor eventBusListenerRegistration() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof Listener listener && !bean.getClass().isAnnotationPresent(ManualEventRegistration.class)) {
                    tv.phantombot.console.debug.println("Register " + bean.getClass().getSimpleName() + " EventBus");
                    EventBus.instance().register(listener);
                }

                return bean;
            }
        };
    }

    /**
     * Publishes an event to the application context, which runs its listeners on this thread before returning
     *
     * @param event the event
     * @throws IllegalStateException if the application context has not been created yet
     */
    public static void publishEvent(Object event) {
        ApplicationContext applicationContext = PhantomBotApplication.context;

        if (applicationContext == null) {
            throw new IllegalStateException("The application context has not been created yet");
        }

        applicationContext.publishEvent(event);
    }
}
