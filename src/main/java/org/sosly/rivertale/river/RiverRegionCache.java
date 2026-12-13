package org.sosly.rivertale.river;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiFunction;
import javax.annotation.Nullable;
import org.sosly.rivertale.RiverTale;
import org.sosly.rivertale.cell.CellClassifier;
import org.sosly.rivertale.core.RegionPos;

public final class RiverRegionCache {
    private final ThreadPoolExecutor background = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>(), task -> new Thread(task, "RiverTale preparation"));
    private final ReentrantReadWriteLock buildLock = new ReentrantReadWriteLock();
    private final Builder builder;
    @Nullable
    private final RiverRegionFiles files;
    private volatile Generation generation = new Generation(CompletableFuture.completedFuture(null));

    public RiverRegionCache(long meanderSeed, CellClassifier classifier) {
        this(meanderSeed, classifier, null);
    }

    public RiverRegionCache(long meanderSeed, CellClassifier classifier, @Nullable RiverRegionFiles files) {
        this((roots, paths, checkCancelled) -> RiverNetwork.build(roots, paths, checkCancelled, meanderSeed,
            classifier.seaLevel(), classifier::preclassify), files);
    }

    RiverRegionCache(BiFunction<Set<RegionPos>, Runnable, Map<RegionPos, RiverRegion>> builder) {
        this(builder, null);
    }

    RiverRegionCache(BiFunction<Set<RegionPos>, Runnable, Map<RegionPos, RiverRegion>> builder, @Nullable RiverRegionFiles files) {
        this((roots, paths, checkCancelled) -> builder.apply(roots, checkCancelled), files);
    }

    private RiverRegionCache(Builder builder, @Nullable RiverRegionFiles files) {
        this.builder = builder;
        this.files = files;
    }

    public RiverRegion getReady(RegionPos pos) {
        CompletableFuture<Map<RegionPos, RiverRegion>> publication = generation.regions.get(pos);
        if (publication == null) {
            return null;
        }
        try {
            Map<RegionPos, RiverRegion> ready = publication.getNow(null);
            return ready == null ? null : ready.get(pos);
        } catch (CompletionException | CancellationException failure) {
            return null;
        }
    }

    public RiverRegion getOrBuild(RegionPos pos) {
        while (!background.isShutdown()) {
            Generation current = generation;
            try {
                current.reset.join();
                if (current != generation) {
                    continue;
                }
                RiverRegion ready = getOrBuild(current, pos);
                if (current == generation) {
                    return ready;
                }
            } catch (CompletionException | CancellationException failure) {
                if (current == generation) {
                    throw failure;
                }
            }
        }
        throw new CancellationException("River cache is shut down");
    }

    private RiverRegion getOrBuild(Generation current, RegionPos pos) {
        CompletableFuture<Map<RegionPos, RiverRegion>> existing = current.regions.get(pos);
        if (existing != null) {
            return existing.join().get(pos);
        }
        CompletableFuture<Map<RegionPos, RiverRegion>> publication = new CompletableFuture<>();
        existing = current.regions.putIfAbsent(pos, publication);
        if (existing != null) {
            return existing.join().get(pos);
        }
        build(current, new Claim(Set.of(pos), publication));
        return publication.join().get(pos);
    }

    public synchronized void prepareNearby(RegionPos center) {
        Generation current = generation;
        Collection<RegionPos> nearby = center.neighborhood();
        if (!background.isShutdown() && !nearby.stream().allMatch(current.regions::containsKey)) {
            background.execute(() -> prepare(current, center, nearby));
        }
    }

    private void prepare(Generation current, RegionPos center, Collection<RegionPos> nearby) {
        if (current != generation) {
            return;
        }
        try {
            current.reset.join();
            build(current, claim(current, nearby));
        } catch (RuntimeException failure) {
            RiverTale.LOGGER.error("River preparation failed near {}", center, failure);
        }
    }

    public synchronized void rebuild(RegionPos center, Runnable clearCaches) {
        Generation previous = generation;
        Generation next = new Generation(new CompletableFuture<>());
        generation = next;
        previous.reset.complete(null);
        background.getQueue().clear();
        background.execute(() -> resetAndPrepare(next, center, clearCaches));
    }

    private void resetAndPrepare(Generation current, RegionPos center, Runnable clearCaches) {
        try {
            Claim claimed;
            buildLock.writeLock().lock();
            try {
                if (current != generation || background.isShutdown()) {
                    return;
                }
                clearCaches.run();
                claimed = claim(current, center.neighborhood());
                current.reset.complete(null);
            } finally {
                buildLock.writeLock().unlock();
            }
            build(current, claimed);
        } catch (RuntimeException | Error failure) {
            current.reset.completeExceptionally(failure);
            RiverTale.LOGGER.error("River rebuild failed near {}", center, failure);
        }
    }

    private Claim claim(Generation current, Collection<RegionPos> nearby) {
        Set<RegionPos> claimed = new HashSet<>();
        CompletableFuture<Map<RegionPos, RiverRegion>> publication = new CompletableFuture<>();
        for (RegionPos pos : nearby) {
            if (current.regions.putIfAbsent(pos, publication) == null) {
                claimed.add(pos);
            }
        }
        return new Claim(Set.copyOf(claimed), publication);
    }

    private void build(Generation current, Claim claim) {
        if (claim.roots().isEmpty()) {
            return;
        }
        buildLock.readLock().lock();
        try {
            checkCurrent(current);
            Map<RegionPos, RiverRegion> snapshots = loadOrBuild(current, claim.roots());
            checkCurrent(current);
            claim.publication().complete(Map.copyOf(snapshots));
        } catch (CancellationException failure) {
            claim.roots().forEach(pos -> current.regions.remove(pos, claim.publication()));
            claim.publication().cancel(false);
        } catch (RuntimeException | Error failure) {
            claim.roots().forEach(pos -> current.regions.remove(pos, claim.publication()));
            claim.publication().completeExceptionally(failure);
            throw failure;
        } finally {
            buildLock.readLock().unlock();
        }
    }

    private Map<RegionPos, RiverRegion> loadOrBuild(Generation current, Set<RegionPos> roots) {
        Map<RegionPos, RiverRegion> snapshots = new HashMap<>();
        Set<RegionPos> missing = new HashSet<>();
        for (RegionPos pos : roots) {
            checkCurrent(current);
            RiverRegion saved = files == null ? null : files.load(pos);
            if (saved == null) {
                missing.add(pos);
            } else {
                snapshots.put(pos, saved);
            }
        }
        if (missing.isEmpty()) {
            return snapshots;
        }

        Map<RegionPos, RiverRegion> built = builder.build(Set.copyOf(missing), current.paths, () -> checkCurrent(current));
        checkCurrent(current);
        for (RegionPos pos : missing) {
            snapshots.put(pos, Objects.requireNonNull(built.get(pos), "Missing built river region " + pos));
        }
        if (files != null) {
            for (RegionPos pos : missing) {
                checkCurrent(current);
                files.save(pos, snapshots.get(pos));
            }
        }
        return snapshots;
    }

    private void checkCurrent(Generation current) {
        if (current != generation || background.isShutdown()) {
            throw new CancellationException();
        }
    }

    public void shutdown() {
        synchronized (this) {
            background.shutdownNow();
            generation.reset.completeExceptionally(new CancellationException("River cache is shut down"));
        }
        boolean interrupted = false;
        while (!background.isTerminated()) {
            try {
                background.awaitTermination(Long.MAX_VALUE, TimeUnit.NANOSECONDS);
            } catch (InterruptedException failure) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @FunctionalInterface
    private interface Builder {
        Map<RegionPos, RiverRegion> build(Set<RegionPos> roots, FinalizedPaths paths, Runnable checkCancelled);
    }

    private record Claim(Set<RegionPos> roots, CompletableFuture<Map<RegionPos, RiverRegion>> publication) {}

    private static final class Generation {
        private final ConcurrentMap<RegionPos, CompletableFuture<Map<RegionPos, RiverRegion>>> regions = new ConcurrentHashMap<>();
        private final FinalizedPaths paths = new FinalizedPaths();
        private final CompletableFuture<Void> reset;

        private Generation(CompletableFuture<Void> reset) {
            this.reset = reset;
        }
    }
}
