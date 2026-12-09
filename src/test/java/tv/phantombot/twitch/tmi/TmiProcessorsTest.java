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
package tv.phantombot.twitch.tmi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;

import tv.phantombot.twitch.tmi.processors.AbstractTMIProcessor;

/**
 * Checks that every chat processor is made from a {@link TmiContext}, as {@link TwitchMessageInterface} makes them, and subscribes
 * to the connection the context gives
 *
 * @author mcawful
 */
class TmiProcessorsTest {

    /**
     * The processors in the package, as the bot's class scan finds them
     */
    private static final int PROCESSORS = 16;

    @Test
    void everyProcessorIsMadeFromTheContextAndSubscribes() throws ReflectiveOperationException {
        TwitchMessageInterface tmi = mock(TwitchMessageInterface.class);
        TmiContext context = mock(TmiContext.class);
        when(context.tmi()).thenReturn(tmi);

        List<Class<?>> processors = processorClasses();
        assertEquals(PROCESSORS, processors.size(), processors.toString());

        for (Class<?> type : processors) {
            Constructor<?> constructor = type.getConstructor(TmiContext.class);
            assertNotNull(constructor, type.getName());
            AbstractTMIProcessor processor = (AbstractTMIProcessor) constructor.newInstance(context);
            verify(tmi).subscribe(processor);
        }
    }

    @Test
    void theContextGivesTheSessionAndConnectionOfTheChatConnection() {
        TwitchMessageInterface tmi = mock(TwitchMessageInterface.class);
        TwitchSession session = mock(TwitchSession.class);
        ChatConnectionService chat = mock(ChatConnectionService.class);
        when(chat.getTMI()).thenReturn(tmi);
        when(chat.getSession()).thenReturn(session);
        TmiContext context = new TmiContext(null, Providers.of(chat), null, null, null, null, null, null, null, null, null);

        assertSame(tmi, context.tmi());
        assertSame(session, context.session());
    }

    private static List<Class<?>> processorClasses() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(AbstractTMIProcessor.class));
        List<Class<?>> classes = new ArrayList<>();
        String pkg = AbstractTMIProcessor.class.getPackageName();

        for (BeanDefinition definition : scanner.findCandidateComponents(pkg)) {
            Class<?> type = Class.forName(definition.getBeanClassName());
            if (!Modifier.isAbstract(type.getModifiers())) {
                classes.add(type);
            }
        }

        return classes;
    }
}
