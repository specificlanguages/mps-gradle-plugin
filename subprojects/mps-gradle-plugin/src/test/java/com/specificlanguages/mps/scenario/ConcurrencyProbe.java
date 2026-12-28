package com.specificlanguages.mps.scenario;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * File-based concurrency probe shared across worker, Ant, and custom Gradle task tests. Controlled through optional
 * {@code barrier.count} and {@code hold.ms} files in the probe directory and records the highest observed overlap in
 * {@code peak.txt}.
 */
public final class ConcurrencyProbe {
    private static final Duration BARRIER_TIMEOUT = Duration.ofSeconds(15);

    private ConcurrencyProbe() {}

    @FunctionalInterface
    public interface Action {
        void run() throws Exception;
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException("Expected arguments: <probeDir> <taskLabel>");
        }
        enter(Path.of(args[0]), args[1], () -> {});
    }

    public static void reset(Path probeDir, @Nullable Integer barrierCount, long holdMs) throws IOException {
        Files.createDirectories(probeDir);
        deleteRecursivelyIfPresent(probeDir.resolve("active"));
        deleteRecursivelyIfPresent(probeDir.resolve("arrived"));
        Files.deleteIfExists(probeDir.resolve("peak.txt"));
        Path barrierFile = probeDir.resolve("barrier.count");
        if (barrierCount != null) {
            Files.writeString(barrierFile, Integer.toString(barrierCount));
        } else {
            Files.deleteIfExists(barrierFile);
        }
        Files.writeString(probeDir.resolve("hold.ms"), Long.toString(holdMs));
    }

    public static long readPeak(Path probeDir) throws IOException {
        return Long.parseLong(Files.readString(probeDir.resolve("peak.txt")).trim());
    }

    public static void enter(Path probeDir, String taskLabel, Action onHeld) throws Exception {
        Path activeDir = Files.createDirectories(probeDir.resolve("active"));
        Path arrivedDir = Files.createDirectories(probeDir.resolve("arrived"));
        Path stateLockFile = probeDir.resolve("state.lock");

        String taskKey = taskLabel + "_" + UUID.randomUUID();
        Path activeFile = activeDir.resolve(taskKey);
        Files.createFile(activeFile);
        try {
            recordPeakConcurrency(activeDir, probeDir.resolve("peak.txt"), stateLockFile);
            awaitBarrierIfConfigured(probeDir, arrivedDir, taskKey);
            holdIfConfigured(probeDir);
            recordPeakConcurrency(activeDir, probeDir.resolve("peak.txt"), stateLockFile);
            onHeld.run();
        } finally {
            Files.deleteIfExists(activeFile);
        }
    }

    private static void deleteRecursivelyIfPresent(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path entry : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(entry);
            }
        }
    }

    private static void awaitBarrierIfConfigured(Path probeDir, Path arrivedDir, String taskKey)
            throws IOException, InterruptedException {
        Path barrierFile = probeDir.resolve("barrier.count");
        if (!Files.isRegularFile(barrierFile)) return;
        int expected = Integer.parseInt(Files.readString(barrierFile).trim());
        Files.createFile(arrivedDir.resolve(taskKey));
        long deadlineNanos = System.nanoTime() + BARRIER_TIMEOUT.toNanos();
        while (countEntries(arrivedDir) < expected) {
            if (System.nanoTime() > deadlineNanos) {
                throw new IllegalStateException(
                        "Timed out waiting for " + expected + " concurrent tasks at barrier; arrived="
                                + countEntries(arrivedDir));
            }
            Thread.sleep(20);
        }
    }

    private static void holdIfConfigured(Path probeDir) throws IOException, InterruptedException {
        Path holdFile = probeDir.resolve("hold.ms");
        if (!Files.isRegularFile(holdFile)) return;
        long millis = Long.parseLong(Files.readString(holdFile).trim());
        if (millis > 0) Thread.sleep(millis);
    }

    private static void recordPeakConcurrency(Path activeDir, Path peakFile, Path lockFile) throws IOException {
        try (FileChannel channel = FileChannel.open(lockFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            FileLock lock = channel.lock();
            try {
                long current = countEntries(activeDir);
                long previous = Files.isRegularFile(peakFile) ? Long.parseLong(Files.readString(peakFile).trim()) : 0L;
                if (current > previous) Files.writeString(peakFile, Long.toString(current));
            } finally {
                lock.release();
            }
        }
    }

    private static long countEntries(Path dir) throws IOException {
        try (Stream<Path> entries = Files.list(dir)) {
            return entries.count();
        }
    }
}
