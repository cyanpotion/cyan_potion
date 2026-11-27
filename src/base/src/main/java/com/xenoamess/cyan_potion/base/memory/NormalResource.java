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

package com.xenoamess.cyan_potion.base.memory;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.exceptions.URITypeNotDefinedException;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * <p>Abstract AbstractResource class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public abstract class NormalResource implements AbstractResource {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(NormalResource.class);
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final ResourceManager resourceManager;

    @SuppressWarnings("rawtypes")
    @Getter
    private final ResourceInfo resourceInfo;

    @Getter
    @Setter
    private long memorySize;

    @EqualsAndHashCode.Exclude
    @Getter(value = AccessLevel.PROTECTED)
    private final AtomicBoolean inMemory = new AtomicBoolean(false);

    @EqualsAndHashCode.Exclude
    @Getter
    @Setter
    private volatile long lastUsedFrameIndex;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Preload pendingLoad;

    private final class Preload implements Runnable {
        private Future<?> future;

        @Override
        public void run() {
            synchronized (NormalResource.this) {
                if (pendingLoad != this) {
                    return;
                }
                pendingLoad = null;
                try {
                    loadByLoadTaskOrSelf();
                } catch (RuntimeException failure) {
                    LOGGER.warn("Preload failed for {}", resourceInfo, failure);
                } finally {
                    resourceManager.finishPreload(this);
                }
            }
        }
    }

    /**
     * !!!NOTICE!!!
     * <p>
     * In normal cases, this class shall never build from this constructor directly.
     * You shall always use ResourceManager.fetchResource functions to get this instance.
     *
     * @param resourceManager resource Manager
     * @param resourceInfo    Resource Json
     * @see ResourceManager#fetchResource(Class, ResourceInfo)
     */
    @SuppressWarnings("rawtypes")
    public NormalResource(ResourceManager resourceManager, ResourceInfo resourceInfo) {
        this.resourceManager = resourceManager;
        this.resourceInfo = resourceInfo;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void bind(int sampler) {
        this.load();
    }

    /**
     * Starts loading a resource that is not resident or already queued.
     * Game-managed resources use the game executor. Standalone resources are loaded before this method returns.
     *
     * @return whether loading was queued or completed successfully
     */
    public synchronized boolean startLoad() {
        if (isInMemory() || pendingLoad != null) {
            return false;
        }
        var gameManager = resourceManager.getGameManager();
        if (gameManager == null) {
            return loadByLoadTaskOrSelf();
        }
        Preload preload = new Preload();
        pendingLoad = preload;
        try {
            resourceManager.trackPreload(preload, this);
            preload.future = gameManager.getScheduledExecutorService().submit(preload);
        } catch (RuntimeException | Error failure) {
            pendingLoad = null;
            resourceManager.finishPreload(preload);
            throw failure;
        }
        return true;
    }

    /**
     * will wait until load completed(make sure be loaded).
     *
     * @return after the function, if this Resource loaded correctly and is in memory, then true.
     * otherwise if cannot load correctly, then false.
     */
    @Override
    @SuppressWarnings("UnusedReturnValue")
    public synchronized boolean load() {
        Preload preload = cancelPendingLoad();
        try {
            return loadByLoadTaskOrSelf();
        } finally {
            finishPreload(preload);
        }
    }

    private Preload cancelPendingLoad() {
        Preload preload = pendingLoad;
        pendingLoad = null;
        if (preload != null) {
            preload.future.cancel(false);
        }
        return preload;
    }

    private void finishPreload(Preload preload) {
        if (preload != null) {
            resourceManager.finishPreload(preload);
        }
    }

    /**
     * Loads or touches this resource while its lifecycle monitor is held.
     *
     * @return a boolean.
     */
    protected boolean loadByLoadTaskOrSelf() {
        this.setLastUsedFrameIndex(this.getResourceManager().currentFrameIndex());
        if (this.isInMemory()) {
            return true;
        }
        if (!this.forceLoad()) {
            return false;
        }
        this.getResourceManager().load(this);

        LOGGER.debug("loadResource {}, time {}, memory {}",
                this.getResourceInfo(), this.getLastUsedFrameIndex(),
                this.getMemorySize());
        if (this.getMemorySize() == 0) {
            LOGGER.warn("this.memorySize shows 0 here. potential track error? : {}", this.resourceInfo);
        }
        return true;
    }

    /**
     * <p>reload.</p>
     */
    @Override
    @SuppressWarnings("unused")
    public synchronized void reload() {
        this.close();
        this.load();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void close() {
        finishPreload(cancelPendingLoad());
        if (!this.isInMemory()) {
            return;
        }
        this.forceClose();
        this.getResourceManager().close(this);

        LOGGER.debug("closeResource {}, time {}, memory {}",
                this.getResourceInfo(), this.getLastUsedFrameIndex(),
                this.getMemorySize());
    }

    /**
     * Loads this resource with the loader registered for its implementation class.
     * Falls back to the descriptor class if compatible and no implementation loader is registered.
     *
     * @return a boolean.
     * @see ResourceManager#fetchResource(Class, ResourceInfo)
     */
    @SuppressWarnings("unchecked")
    protected boolean forceLoad() {
        ResourceManager manager = getResourceManager();
        ResourceInfo<?> descriptor = getResourceInfo();
        String type = descriptor.getType();
        Class<? extends NormalResource> implementationClass = getClass();
        Predicate<? extends AbstractResource> loader = manager.getResourceLoader(implementationClass, type);
        if (loader == null) {
            Class<? extends AbstractResource> declaredClass = descriptor.getResourceClass();
            if (declaredClass != null && declaredClass != implementationClass && declaredClass.isInstance(this)) {
                loader = manager.getResourceLoader(declaredClass, type);
            }
        }
        if (loader == null) {
            throw new URITypeNotDefinedException(descriptor);
        }
        return ((Predicate<NormalResource>) loader).test(this);
    }

    /**
     * <p>forceClose.</p>
     */
    protected abstract void forceClose();

    /**
     * <p>isInMemory.</p>
     *
     * @return a boolean.
     */
    @Override
    public boolean isInMemory() {
        return this.getInMemory().get();
    }

    /**
     * <p>Setter for the field <code>inMemory</code>.</p>
     *
     * @param inMemory a boolean.
     */
    @Override
    public void setInMemory(boolean inMemory) {
        this.getInMemory().set(inMemory);
    }
}
