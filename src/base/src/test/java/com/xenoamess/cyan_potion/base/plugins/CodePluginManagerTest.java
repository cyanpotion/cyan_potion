package com.xenoamess.cyan_potion.base.plugins;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.exceptions.URITypeNotDefinedException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeGameWindowInit;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeUpdate;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CodePluginManagerTest {
    private static final Function<GameManager, Void> CALLBACK = manager -> null;
    private static final Function<GameManager, Void> NULL_CALLBACK = null;
    private static final String TEXT_FIELD = "not a function";
    private final Function<GameManager, Void> instanceCallback = manager -> null;

    @Test
    void rejectsMalformedReferences() {
        var plugins = new CodePluginManager();
        String[] references = {null, "", ":", "SimpleFunctionObject", "SimpleFunctionObject:Example",
                "SimpleFunctionObject:Example:", "SimpleFunctionObject::CALLBACK", "Unknown:Example:CALLBACK"};
        for (String reference : references) {
            var failure = assertThrows(URITypeNotDefinedException.class,
                    () -> plugins.getCodePluginFunctionFromString(reference), String.valueOf(reference));
            assertTrue(failure.getMessage().contains("SimpleFunctionObject:<class>:<field>"));
        }
    }

    @Test
    void rejectsInvalidReferencesWithoutRegisteringAFunction() {
        var plugins = new CodePluginManager();
        for (String field : List.of("CALLBACK:", "CALLBACK:extra", "instanceCallback", "NULL_CALLBACK", "TEXT_FIELD")) {
            assertThrows(URITypeNotDefinedException.class,
                    () -> plugins.putCodePlugin(rightBeforeGameWindowInit, referenceTo(field)), field);
            assertTrue(plugins.getCodePluginFunctions(rightBeforeGameWindowInit).isEmpty());
        }
    }

    @Test
    void resolvesAndRegistersTheDeclaredStaticFunction() {
        var plugins = new CodePluginManager();
        String reference = referenceTo("CALLBACK");
        assertSame(CALLBACK, plugins.getCodePluginFunctionFromString(reference));

        plugins.putCodePlugin(rightBeforeGameWindowInit, reference);
        assertEquals(List.of(CALLBACK), plugins.getCodePluginFunctions(rightBeforeGameWindowInit));
    }

    @Test
    void replacingTheOnlyCallbackTakesEffectOnTheNextApply() {
        try (var manager = new GameManager()) {
            var plugins = manager.getCodePluginManager();
            var registered = plugins.getCodePluginFunctions(rightBeforeUpdate);
            var calls = new ArrayList<String>();
            plugins.putCodePlugin(rightBeforeUpdate, game -> {
                calls.add("original");
                var current = registered.iterator();
                current.next();
                current.remove();
                registered.add(later -> {
                    calls.add("replacement");
                    return null;
                });
                return null;
            });

            plugins.apply(manager, rightBeforeUpdate);
            assertEquals(List.of("original"), calls);
            assertEquals(1, registered.size());

            plugins.apply(manager, rightBeforeUpdate);
            assertEquals(List.of("original", "replacement"), calls);
        }
    }

    private static String referenceTo(String field) {
        return "SimpleFunctionObject:" + CodePluginManagerTest.class.getName() + ":" + field;
    }
}
