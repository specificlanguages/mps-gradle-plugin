package com.specificlanguages.mps.scenario;

import com.specificlanguages.mps.internal.worker.protocol.MakeRequest;
import com.specificlanguages.mps.internal.worker.protocol.MakeResult;
import com.specificlanguages.mps.internal.worker.protocol.MakeWorker;
import com.specificlanguages.mps.internal.worker.protocol.WorkerIdentity;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A {@link MakeWorker} for tests of parallel worker execution, concurrency caps, worker reuse, JVM heap options, and
 * isolated worker directories. Controlled through files in the directory passed via the {@code probe.dir} path variable.
 */
public final class ProbeMakeWorker implements MakeWorker {
    private static final Duration BARRIER_TIMEOUT = Duration.ofSeconds(15);
    private final FakeMakeWorker delegate = new FakeMakeWorker();

    @Override
    public MakeResult make(WorkerIdentity identity, MakeRequest request) throws Exception {
        String probeDirPath = identity.pathVariables().get("probe.dir");
        if (probeDirPath == null) {
            throw new IllegalStateException("Missing 'probe.dir' path variable in " + identity.pathVariables());
        }
        Path probeDir = Path.of(probeDirPath);
        Path activeDir = Files.createDirectories(probeDir.resolve("active"));
        Path arrivedDir = Files.createDirectories(probeDir.resolve("arrived"));
        Path recordsDir = Files.createDirectories(probeDir.resolve("records"));
        Path stateLockFile = probeDir.resolve("state.lock");

        String taskKey = String.join("_", request.moduleIds()) + "_" + UUID.randomUUID();
        Path activeFile = activeDir.resolve(taskKey);
        Files.createFile(activeFile);
        try {
            recordPeakConcurrency(activeDir, probeDir.resolve("peak.txt"), stateLockFile);
            awaitBarrierIfConfigured(probeDir, arrivedDir, taskKey);
            holdIfConfigured(probeDir);
            recordPeakConcurrency(activeDir, probeDir.resolve("peak.txt"), stateLockFile);
            writeRecord(recordsDir.resolve(taskKey + ".properties"), request.moduleIds());
        } finally {
            Files.deleteIfExists(activeFile);
        }
        return delegate.make(identity, request);
    }

    @Override
    public String logFile() {
        String systemPath = System.getProperty("idea.system.path");
        return systemPath != null ? Path.of(systemPath, "log", "idea.log").toString() : delegate.logFile();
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
                        "Timed out waiting for " + expected + " concurrent make workers at barrier; arrived="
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

    private static void writeRecord(Path recordFile, List<String> moduleIds) throws IOException {
        Properties props = new Properties();
        props.setProperty("moduleIds", String.join(",", moduleIds));
        props.setProperty("pid", Long.toString(ProcessHandle.current().pid()));
        String configPath = System.getProperty("idea.config.path");
        String systemPath = System.getProperty("idea.system.path");
        props.setProperty("ideaConfigPath", configPath != null ? configPath : "");
        props.setProperty("ideaSystemPath", systemPath != null ? systemPath : "");
        String xmxArgs = ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(arg -> arg.startsWith("-Xmx"))
                .collect(Collectors.joining(","));
        props.setProperty("xmxArgs", xmxArgs);
        try (var out = Files.newOutputStream(recordFile)) {
            props.store(out, null);
        }
    }
}
