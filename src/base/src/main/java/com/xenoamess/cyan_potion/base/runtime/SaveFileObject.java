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

package com.xenoamess.cyan_potion.base.runtime;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationConfig;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GamePerformanceProbe;
import com.xenoamess.cyan_potion.base.io.AtomicFile;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.ToString;
import org.apache.commons.lang3.SystemUtils;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.provider.UriParser;
import org.apache.commons.vfs2.provider.local.LocalFileName;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.FileLockInterruptionException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.concurrent.locks.ReentrantLock;

/**
 * SaveFileObject
 * SaveFileObject means a save file.
 * It is a save file from user sight,
 * but actually is a set of FileObjects in a folder.
 * we use several files here for backup,
 * so if user get save file broken we can get a easy repair plan for them.
 * basically path is the path of the folder, and it is with the last / .
 * path+status is a file that contains some infos of this save file.
 * Numbered JSON files and their alternate names contain the generations referenced by the status.
 *
 * @author XenoAmess
 * @version 0.162.3
 * @see SaveFileObjectStatus
 * @see SaveFileContent
 */
@ToString
public class SaveFileObject {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(SaveFileObject.class);

    /**
     * Constant <code>saveFileObjectNum=10</code>
     */
    public static final int SAVE_FILE_OBJECT_NUM = 10;
    static final String STATUS_FILE_NAME = "status";
    private static final String SLOT_LOCK_FILE_NAME = ".save-slot.lock";
    private static final long WINDOWS_LOCK_RETRY_NANOS = TimeUnit.MILLISECONDS.toNanos(1);
    private static final long WINDOWS_FAST_LOCK_WAIT_NANOS = TimeUnit.MILLISECONDS.toNanos(64);
    private static final long WINDOWS_SLOW_LOCK_RETRY_NANOS = TimeUnit.MILLISECONDS.toNanos(8);
    private static final int VALID_ALTERNATE_GENERATION_MASK = (1 << SAVE_FILE_OBJECT_NUM) - 1;
    private static volatile StatusReadConfig statusReadConfig;

    // Keep a monitor only while an operation owns it or is waiting for it.
    private static final List<SlotMonitor> ACTIVE_SLOT_MONITORS = new ArrayList<>();
    private static long slotMonitorRegistrations;

    @Getter(AccessLevel.PROTECTED)
    @ToString.Exclude
    private final SaveManager saveManager;

    @Getter(AccessLevel.PROTECTED)
    private final String path;

    private final Path directory;
    private final Path statusPath;

    /**
     * Opens a local rotating save slot and reads its current metadata.
     *
     * @param saveManager saveManager
     * @param path        path
     */
    public SaveFileObject(SaveManager saveManager, String path) {
        this(saveManager, path, true);
    }

    SaveFileObject(SaveManager saveManager, String path, boolean initialize) {
        this.saveManager = saveManager;
        this.path = path;
        try {
            Path location = resolveLocalSavePath(path);
            directory = (initialize ? Files.createDirectories(location) : location).toRealPath();
            statusPath = directory.resolve(STATUS_FILE_NAME);
            if (!initialize) {
                if (Files.notExists(statusPath)) {
                    requireNoGenerationFiles("Save status is missing");
                }
                return;
            }
            try (var monitor = lockSlotInThisProcess(directory);
                 var channel = openSlotLockForReading();
                 var access = channel == null ? null : channel.lock()) {
                if (channel != null && channel.writable() && needsStatusInitialization()) {
                    initializeEmptyStatus(System.currentTimeMillis());
                } else {
                    readStatus(statusPath);
                }
            }
        } catch (IOException | URISyntaxException failure) {
            throw new IllegalStateException("Cannot open save slot " + path, failure);
        }
    }

    static Path resolveLocalSavePath(String path) throws IOException, URISyntaxException {
        if (path.regionMatches(true, 0, "file:", 0, "file:".length())) {
            try {
                return Path.of(new URI(path)).normalize();
            } catch (IllegalArgumentException | URISyntaxException unsupported) {
                return resolveResourcePath(path);
            }
        }
        Path local;
        try {
            local = Path.of(path);
        } catch (InvalidPathException unsupported) {
            return resolveResourcePath(path);
        }
        if (!local.isAbsolute()) {
            if (UriParser.extractScheme(path) != null) {
                return resolveResourcePath(path);
            }
            FileObject base = ResourceManager.getFILE_SYSTEM_MANAGER().getBaseFile();
            if (base == null || !(base.getName() instanceof LocalFileName localBase)) {
                return resolveResourcePath(path);
            }
            local = Path.of(localBase.getRootFile() + localBase.getPathDecoded()).resolve(local);
        }
        local = local.normalize();
        if (path.indexOf('%') >= 0 && Files.notExists(local, LinkOption.NOFOLLOW_LINKS)) {
            Path decoded;
            try {
                decoded = resolveResourcePath(path);
            } catch (IOException | URISyntaxException | InvalidPathException ignored) {
                // A valid native path may contain characters rejected by the old URI parser.
                return local;
            }
            if (hasSaveFiles(decoded) && Files.notExists(local, LinkOption.NOFOLLOW_LINKS)) {
                return decoded;
            }
        }
        return local;
    }

    private static Path resolveResourcePath(String path) throws IOException, URISyntaxException {
        FileObject location = ResourceManager.getFILE_SYSTEM_MANAGER().resolveFile(path);
        if (location == null || !"file".equals(location.getName().getScheme())) {
            throw new IOException("A local save directory is required");
        }
        return Path.of(location.getURL().toURI());
    }

    private boolean needsStatusInitialization() throws IOException {
        try {
            var status = Files.readAttributes(statusPath, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return status.isRegularFile() && status.size() == 0;
        } catch (NoSuchFileException absent) {
            return true;
        }
    }

    private void initializeEmptyStatus(long now) throws IOException {
        requireNoGenerationFiles("Save status is missing or empty");
        SaveFileObjectStatus status = new SaveFileObjectStatus();
        status.setVersion(gameVersion());
        status.setLastSaveTime(now);
        writeJson(statusPath, status);
    }

    private void requireNoGenerationFiles(String statusError) throws IOException {
        int index = firstExistingGenerationFile(directory);
        if (index >= 0) {
            throw new IOException(statusError + " while generation " + index + " exists");
        }
    }

    static boolean hasSaveFiles(Path directory) throws IOException {
        return Files.isDirectory(directory)
                && (generationExists(directory, 0) || hasOtherSaveFiles(directory, true));
    }

    private static boolean hasSaveStatus(Path directory, boolean includeEmptyStatus) {
        Path status = directory.resolve(STATUS_FILE_NAME);
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(status, BasicFileAttributes.class);
        } catch (IOException unavailable) {
            return false;
        }
        if (!attributes.isRegularFile() || (!includeEmptyStatus && attributes.size() == 0)) {
            return false;
        }
        try {
            return readStatus(status).getNowIndex() >= 0;
        } catch (IOException unreadableStatus) {
            // Preserve the legacy path so normal slot opening can report the unreadable metadata.
            return true;
        }
    }

    static int firstExistingGenerationFile(Path directory) {
        return firstExistingGenerationFile(directory, 0);
    }

    static boolean hasSaveFilesForLegacyUri(Path directory) throws IOException {
        return generationExists(directory, 0)
                || (!Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)
                && hasOtherSaveFiles(directory, false));
    }

    private static boolean hasOtherSaveFiles(Path directory, boolean includeEmptyStatus) throws IOException {
        Path lockPath = directory.resolve(SLOT_LOCK_FILE_NAME);
        if (Files.notExists(lockPath, LinkOption.NOFOLLOW_LINKS)) {
            return hasSaveStatus(directory, includeEmptyStatus) || firstExistingGenerationFile(directory, 1) >= 0;
        }
        if (Files.notExists(directory.resolve(STATUS_FILE_NAME), LinkOption.NOFOLLOW_LINKS)
                && firstExistingGenerationFile(directory, 1) >= 0) {
            return true;
        }
        // A writer may still be publishing the first generation of an apparently empty legacy slot.
        try (var monitor = lockSlotInThisProcess(directory);
             var channel = monitor.lock.getHoldCount() == 1 ? openExistingSlotLock(lockPath) : null;
             var access = channel == null ? null : channel.lock()) {
            return hasSaveStatus(directory, includeEmptyStatus) || firstExistingGenerationFile(directory) >= 0;
        }
    }

    private static int firstExistingGenerationFile(Path directory, int firstIndex) {
        for (int index = firstIndex; index < SAVE_FILE_OBJECT_NUM; index++) {
            if (generationExists(directory, index)) {
                return index;
            }
        }
        return -1;
    }

    private static boolean generationExists(Path directory, int index) {
        return Files.exists(generationPath(directory, index, false), LinkOption.NOFOLLOW_LINKS)
                || Files.exists(generationPath(directory, index, true), LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Loads the currently published generation of the save.
     *
     * @return loaded RuntimeVariableStructList
     */
    public List<RuntimeVariableStruct> load() {
        return load(false);
    }

    List<RuntimeVariableStruct> load(boolean requirePublished) {
        Class<?>[] registeredTypes = saveManager.getGameManager().getRuntimeManager().registeredRuntimeTypeSnapshot();
        try {
            PublishedGeneration generation = openPublishedGeneration(requirePublished);
            if (generation == null) {
                if (requirePublished) {
                    throw new IllegalStateException("Cannot load unpublished save slot " + path);
                }
                LOGGER.error("cannot load SaveFileContent : index==-1 means save file is empty : {}", getPath());
                return new ArrayList<>();
            }
            SaveFileContent content;
            try (InputStream input = generation.input()) {
                content = SaveFileContent.readGeneration(input, registeredTypes);
            }
            if (content == null || content.getRuntimeVariableStructList().stream().anyMatch(Objects::isNull)) {
                throw new IOException("Invalid runtime data in save");
            }
            if (generation.updateLoadTime()) {
                recordLastLoadTime();
            }
            return content.getRuntimeVariableStructList();
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read save slot " + path, failure);
        }
    }

    private PublishedGeneration openPublishedGeneration(boolean requirePublished) throws IOException {
        try (var monitor = lockSlotInThisProcess(directory)) {
            // A failed indexed load of an old empty slot must leave its on-disk state alone.
            if (requirePublished && Files.notExists(directory.resolve(SLOT_LOCK_FILE_NAME), LinkOption.NOFOLLOW_LINKS)
                    && readStatus(statusPath).getNowIndex() == -1) {
                return null;
            }
            InputStream input = null;
            try (var channel = openSlotLockForReading();
                 var access = channel == null ? null : channel.lock()) {
                Path contentPath = currentGenerationPath(readStatus(statusPath));
                if (contentPath == null) {
                    return null;
                }
                // This stream retains the selected generation when the slot locks are released.
                input = Files.newInputStream(contentPath);
                return new PublishedGeneration(input, channel != null && channel.writable());
            } catch (IOException | RuntimeException | Error failure) {
                if (input != null) {
                    try {
                        input.close();
                    } catch (IOException closingFailure) {
                        failure.addSuppressed(closingFailure);
                    }
                }
                throw failure;
            }
        }
    }

    private record PublishedGeneration(InputStream input, boolean updateLoadTime) {
    }

    private void recordLastLoadTime() {
        try (var monitor = lockSlotInThisProcess(directory);
             var channel = openSlotLockChannel();
             var access = lockSlotFile(channel, false)) {
            // A newer generation may have been published while this one was being decoded.
            SaveFileObjectStatus current = readStatus(statusPath);
            current.setLastLoadTime(System.currentTimeMillis());
            writeJson(statusPath, current);
        } catch (IOException failure) {
            LOGGER.warn("Cannot record the last load time for {}", statusPath, failure);
        }
    }

    /**
     * Writes the next generation before publishing its index.
     *
     * @param runtimeVariableStructList list of runtimeVariableStruct to save.
     * @throws IllegalStateException if called from a runtime restore callback for the owning game
     */
    public void save(List<RuntimeVariableStruct> runtimeVariableStructList) {
        Objects.requireNonNull(runtimeVariableStructList);
        saveManager.getGameManager().getRuntimeManager().requireNoRestoreOnCurrentThread();
        SaveFileContent saveFileContent = new SaveFileContent();
        saveFileContent.getRuntimeVariableStructList().addAll(runtimeVariableStructList);
        if (saveFileContent.getRuntimeVariableStructList().stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("A save cannot contain a missing runtime variable");
        }
        try {
            long createStarted = GamePerformanceProbe.beginWork();
            AtomicFile.StagedOutput staged;
            try {
                staged = AtomicFile.openTemporary(directory);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SAVE_STAGE_CREATE, createStarted);
            }
            try {
                // Serialization can call back into a save. Pick the generation only after it finishes.
                long stageStarted = GamePerformanceProbe.beginWork();
                try (var stream = staged.stream()) {
                    saveFileContent.setSaveTime(System.currentTimeMillis());
                    var mapper = DataCenter.getObjectMapper();
                    try (var output = new SaveGenerationOutput(stream);
                         var generator = mapper.createGenerator(output)) {
                        try {
                            // The generator flushes on close after a successful write.
                            mapper.writer().without(SerializationFeature.FLUSH_AFTER_WRITE_VALUE)
                                    .writeValue(generator, saveFileContent);
                        } catch (IOException | RuntimeException | Error failure) {
                            output.discardPendingWrites();
                            generator.disable(JsonGenerator.Feature.AUTO_CLOSE_JSON_CONTENT);
                            throw failure;
                        }
                    }
                } finally {
                    GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SAVE_STAGE_WRITE, stageStarted);
                }
                String version = gameVersion();
                long lockStarted = GamePerformanceProbe.beginWork();
                try (var monitor = lockSlotInThisProcess(directory);
                     var channel = openSlotLockChannel();
                     var access = lockSlotFile(channel, false)) {
                    GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SAVE_SLOT_LOCK, lockStarted);
                    lockStarted = 0;
                    publish(staged.path(), version);
                } finally {
                    GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SAVE_SLOT_LOCK_FAILURE, lockStarted);
                }
            } catch (IOException | RuntimeException | Error failure) {
                discard(staged.path());
                throw failure;
            }
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot publish save slot " + path, failure);
        }
    }

    private void publish(Path staged, String version) throws IOException {
        SaveFileObjectStatus next = readStatus(statusPath);
        if (!next.hasGenerationIndex()) {
            requireNoGenerationFiles("Save status has no generation index");
        }
        int index = (next.getNowIndex() + 1) % SAVE_FILE_OBJECT_NUM;
        int bit = 1 << index;
        int alternateMask = next.getAlternateGenerationMask();
        boolean previousAlternate = (alternateMask & bit) != 0;
        Path previous = generationPath(index, previousAlternate);
        // A populated generation has to remain readable until the new status is published.
        boolean alternate = !previousAlternate && Files.isRegularFile(previous);
        Path destination = generationPath(index, alternate);
        next.setAlternateGenerationMask(alternate ? alternateMask | bit : alternateMask & ~bit);
        next.setVersion(version);
        next.setNowIndex(index);
        long moveStarted = GamePerformanceProbe.beginWork();
        try {
            Files.move(staged, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SAVE_GENERATION_MOVE, moveStarted);
        }
        try {
            next.setLastSaveTime(System.currentTimeMillis());
            writeJson(statusPath, next);
        } catch (IOException | RuntimeException | Error failure) {
            discard(destination);
            throw failure;
        }
        if (!previous.equals(destination)) {
            long deleteStarted = GamePerformanceProbe.beginWork();
            try {
                discard(previous);
            } finally {
                GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SAVE_GENERATION_DELETE, deleteStarted);
            }
        }
    }

    private Path generationPath(int index, boolean alternate) {
        return generationPath(directory, index, alternate);
    }

    private static Path generationPath(Path directory, int index, boolean alternate) {
        return directory.resolve(alternate ? index + ".alternate" : Integer.toString(index));
    }

    private Path currentGenerationPath(SaveFileObjectStatus status) {
        int index = status.getNowIndex();
        return index == -1 ? null : generationPath(index, (status.getAlternateGenerationMask() & (1 << index)) != 0);
    }

    private static void discard(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException failure) {
            LOGGER.warn("Cannot remove obsolete save file {}", file, failure);
        }
    }

    private static SlotMonitor lockSlotInThisProcess(Path directory) throws FileLockInterruptionException {
        SlotMonitor monitor = reserveSlotMonitor(directory);
        if (SystemUtils.IS_OS_WINDOWS) {
            try {
                monitor.lock.lockInterruptibly();
            } catch (InterruptedException interrupted) {
                monitor.releaseReference();
                Thread.currentThread().interrupt();
                var failure = new FileLockInterruptionException();
                failure.initCause(interrupted);
                throw failure;
            }
        } else {
            monitor.lock.lock();
        }
        return monitor;
    }

    private static SlotMonitor reserveSlotMonitor(Path directory) {
        long checkedThrough = 0;
        while (true) {
            SlotMonitor[] candidates;
            synchronized (ACTIVE_SLOT_MONITORS) {
                int firstUnchecked = 0;
                int size = ACTIVE_SLOT_MONITORS.size();
                for (int index = 0; index < size; index++) {
                    SlotMonitor active = ACTIVE_SLOT_MONITORS.get(index);
                    if (directory.equals(active.directory)) {
                        active.users++;
                        return active;
                    }
                    if (active.registration <= checkedThrough) firstUnchecked = index + 1;
                }
                if (firstUnchecked == size) return registerSlotMonitor(directory);
                candidates = ACTIVE_SLOT_MONITORS.subList(firstUnchecked, size).toArray(SlotMonitor[]::new);
                checkedThrough = slotMonitorRegistrations;
            }

            // File identity checks can block. Only compare newly registered monitors on a retry.
            for (SlotMonitor active : candidates) {
                if (!active.matches(directory)) continue;
                synchronized (ACTIVE_SLOT_MONITORS) {
                    if (active.users > 0) {
                        active.users++;
                        return active;
                    }
                }
            }
        }
    }

    private static SlotMonitor registerSlotMonitor(Path directory) {
        var monitor = new SlotMonitor(directory, ++slotMonitorRegistrations);
        monitor.users = 1;
        ACTIVE_SLOT_MONITORS.add(monitor);
        return monitor;
    }

    private static final class SlotMonitor implements AutoCloseable {
        private final Path directory;
        private final long registration;
        private final ReentrantLock lock = new ReentrantLock();
        private int users;

        private SlotMonitor(Path directory, long registration) {
            this.directory = directory;
            this.registration = registration;
        }

        private boolean matches(Path other) {
            try {
                return Files.isSameFile(directory.resolve(SLOT_LOCK_FILE_NAME), other.resolve(SLOT_LOCK_FILE_NAME));
            } catch (IOException unresolvedLock) {
                // A slot being initialized can still lack a lock file.
                try {
                    return Files.isSameFile(directory, other);
                } catch (IOException unresolvedDirectory) {
                    return false;
                }
            }
        }

        @Override
        public void close() {
            lock.unlock();
            releaseReference();
        }

        private void releaseReference() {
            synchronized (ACTIVE_SLOT_MONITORS) {
                if (--users == 0) {
                    ACTIVE_SLOT_MONITORS.remove(this);
                }
            }
        }
    }

    private static FileLock lockSlotFile(FileChannel channel, boolean shared) throws IOException {
        if (!SystemUtils.IS_OS_WINDOWS) {
            return channel.lock(0, Long.MAX_VALUE, shared);
        }
        // A blocking Windows file lock can also block the thread that interrupts its waiter.
        long firstMissAt = 0;
        while (!Thread.currentThread().isInterrupted()) {
            FileLock access = channel.tryLock(0, Long.MAX_VALUE, shared);
            if (access != null) {
                if (!Thread.currentThread().isInterrupted()) return access;
                // The enclosing resource closes the channel and releases a lock won during interruption.
                break;
            }
            long now = System.nanoTime();
            if (firstMissAt == 0) firstMissAt = now;
            LockSupport.parkNanos(now - firstMissAt < WINDOWS_FAST_LOCK_WAIT_NANOS
                    ? WINDOWS_LOCK_RETRY_NANOS : WINDOWS_SLOW_LOCK_RETRY_NANOS);
        }
        throw new FileLockInterruptionException();
    }

    private FileChannel openSlotLockChannel() throws IOException {
        return FileChannel.open(directory.resolve(SLOT_LOCK_FILE_NAME), StandardOpenOption.CREATE,
                StandardOpenOption.WRITE);
    }

    private static SlotLockChannel openExistingSlotLock(Path lockPath) throws IOException {
        try {
            return new SlotLockChannel(FileChannel.open(lockPath, StandardOpenOption.READ), false);
        } catch (NoSuchFileException absent) {
            return null;
        } catch (IOException readFailure) {
            try {
                return new SlotLockChannel(FileChannel.open(lockPath, StandardOpenOption.WRITE), true);
            } catch (NoSuchFileException absent) {
                return null;
            } catch (IOException writeFailure) {
                readFailure.addSuppressed(writeFailure);
                throw readFailure;
            }
        }
    }

    private SlotLockChannel openSlotLockForReading() throws IOException {
        try {
            return new SlotLockChannel(openSlotLockChannel(), true);
        } catch (IOException failure) {
            Path lockPath = directory.resolve(SLOT_LOCK_FILE_NAME);
            if (Files.isRegularFile(lockPath)) {
                try {
                    return new SlotLockChannel(FileChannel.open(lockPath, StandardOpenOption.READ), false);
                } catch (IOException readFailure) {
                    failure.addSuppressed(readFailure);
                }
            } else if (Files.notExists(lockPath, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isWritable(directory) && Files.isRegularFile(statusPath)) {
                return null;
            }
            throw failure;
        }
    }

    private record SlotLockChannel(FileChannel channel, boolean writable) implements AutoCloseable {
        private FileLock lock() throws IOException {
            return lockSlotFile(channel, !writable);
        }

        @Override
        public void close() throws IOException {
            channel.close();
        }
    }

    private record StatusReadConfig(DeserializationConfig source, DeserializationConfig strict) {
    }

    private static SaveFileObjectStatus readStatus(Path path) throws IOException {
        long started = GamePerformanceProbe.beginWork();
        try (InputStream input = Files.newInputStream(path)) {
            var reader = DataCenter.getObjectMapper().readerFor(SaveFileObjectStatus.class);
            var configuration = reader.getConfig();
            var cached = statusReadConfig;
            if (cached == null || cached.source() != configuration) {
                var strict = configuration.with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                                DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                        .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
                cached = new StatusReadConfig(configuration, strict);
                statusReadConfig = cached;
            }
            SaveFileObjectStatus status = reader.with(cached.strict()).readValue(input);
            if (status == null || status.getNowIndex() < -1 || status.getNowIndex() >= SAVE_FILE_OBJECT_NUM
                    || (status.getAlternateGenerationMask() & ~VALID_ALTERNATE_GENERATION_MASK) != 0) {
                throw new IOException("Invalid rotating save index");
            }
            if (status.getNowIndex() == -1 && status.getAlternateGenerationMask() != 0) {
                throw new IOException("An empty save status cannot select alternate generations");
            }
            return status;
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.SAVE_STATUS_READ, started);
        }
    }

    private String gameVersion() {
        return saveManager.getGameManager().getDataCenter().getGameSettings().getGameVersion();
    }

    private static void writeJson(Path destination, Object value) throws IOException {
        AtomicFile.replace(destination, output -> DataCenter.getObjectMapper().writeValue(output, value));
    }

    /**
     * Reads the current status for this slot.
     *
     * @return a detached snapshot of the published status
     */
    protected SaveFileObjectStatus getSaveFileObjectStatus() {
        try (var monitor = lockSlotInThisProcess(directory)) {
            return readStatus(statusPath);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read save status " + statusPath, failure);
        }
    }

    /**
     * @return the current generation index, or -1 for an empty slot
     */
    protected int getNowIndex() {
        return this.getSaveFileObjectStatus().getNowIndex();
    }

    /**
     * Checks whether the current published generation has a readable regular file.
     *
     * @return whether the published file is available
     */
    public boolean exist() {
        try (var monitor = lockSlotInThisProcess(directory);
             var channel = openSlotLockForReading();
             var access = channel == null ? null : channel.lock()) {
            Path contentPath = currentGenerationPath(readStatus(statusPath));
            return contentPath != null && Files.isRegularFile(contentPath) && Files.isReadable(contentPath);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot check save slot " + path, failure);
        }
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        return object instanceof SaveFileObject other
                && other.canEqual(this)
                && saveManager == other.saveManager
                && directory.equals(other.directory);
    }

    @Override
    public int hashCode() {
        return 31 * System.identityHashCode(saveManager) + directory.hashCode();
    }

    protected boolean canEqual(Object other) {
        return other instanceof SaveFileObject;
    }

}
