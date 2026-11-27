/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.base.plugins;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.exceptions.URITypeNotDefinedException;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.function.Function;

/**
 * <p>CodePluginManager class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public class CodePluginManager {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(CodePluginManager.class);

    private final EnumMap<CodePluginPosition, ArrayList<Function<GameManager, Void>>> codePluginPositionFunctionHashMap =
            new EnumMap<>(CodePluginPosition.class);

    /**
     * <p>Constructor for CodePluginManager.</p>
     */
    public CodePluginManager() {
        for (CodePluginPosition codePluginPosition : CodePluginPosition.values()) {
            this.codePluginPositionFunctionHashMap.put(codePluginPosition, new ArrayList<>(4));
        }
    }


    /**
     * Resolves a reference of the form {@code SimpleFunctionObject:<class>:<field>}.
     * The field must be a non-null static {@code Function<GameManager, Void>} declared by the named class.
     *
     * @param codePluginString the configured function reference
     * @return the function stored in the field
     * @throws URITypeNotDefinedException if the reference is malformed or its function cannot be resolved
     */
    @SuppressWarnings("unchecked")
    public Function<GameManager, Void> getCodePluginFunctionFromString(String codePluginString) {
        String[] parts = codePluginString == null ? null : codePluginString.split(":", -1);
        if (parts == null || parts.length != 3 || !"SimpleFunctionObject".equals(parts[0])
                || parts[1].isBlank() || parts[2].isBlank()) {
            throw new URITypeNotDefinedException("Expected SimpleFunctionObject:<class>:<field>, got "
                    + codePluginString);
        }

        try {
            Field field = Class.forName(parts[1]).getDeclaredField(parts[2]);
            if (field.getType() != Function.class || !Modifier.isStatic(field.getModifiers())) {
                throw new URITypeNotDefinedException("Expected a static Function field in " + codePluginString);
            }
            field.setAccessible(true);
            var function = (Function<GameManager, Void>) field.get(null);
            if (function == null) {
                throw new URITypeNotDefinedException("The code plugin function is null in " + codePluginString);
            }
            return function;
        } catch (ClassNotFoundException | NoSuchFieldException | IllegalAccessException e) {
            LOGGER.error("Cannot resolve code plugin {}", codePluginString, e);
            throw new URITypeNotDefinedException(codePluginString);
        }
    }

    /**
     * Resolves the configured function and registers it for the selected position.
     *
     * @param codePluginPosition the callback position
     * @param codePluginString   the reference accepted by {@link #getCodePluginFunctionFromString(String)}
     * @throws URITypeNotDefinedException if the reference is malformed or its function cannot be resolved
     */
    public void putCodePlugin(CodePluginPosition codePluginPosition, String codePluginString) {
        putCodePlugin(codePluginPosition, getCodePluginFunctionFromString(codePluginString));
    }

    /**
     * <p>putCodePlugin.</p>
     *
     * @param codePluginPosition codePluginPosition
     * @param codePluginFunction codePluginFunction
     */
    public void putCodePlugin(CodePluginPosition codePluginPosition, Function<GameManager, Void> codePluginFunction) {
        codePluginPositionFunctionHashMap.get(codePluginPosition).add(codePluginFunction);
    }

    /**
     * <p>getCodePluginFunctions.</p>
     *
     * @param codePluginPosition codePluginPosition
     * @return return
     */
    public List<Function<GameManager, Void>> getCodePluginFunctions(CodePluginPosition codePluginPosition) {
        return codePluginPositionFunctionHashMap.get(codePluginPosition);
    }

    /**
     * Runs the callbacks registered for the position when this call starts, in registration order.
     *
     * @param gameManager        a {@link com.xenoamess.cyan_potion.base.GameManager} object.
     * @param codePluginPosition codePluginPosition
     */
    public void apply(GameManager gameManager, CodePluginPosition codePluginPosition) {
        List<Function<GameManager, Void>> functions = getCodePluginFunctions(codePluginPosition);
        if (functions.isEmpty()) {
            return;
        }
        if (functions.size() == 1) {
            Function<GameManager, Void> function = functions.get(0);
            function.apply(gameManager);
            return;
        }
        for (Function<GameManager, Void> function : new ArrayList<>(functions)) {
            function.apply(gameManager);
        }
    }
}
