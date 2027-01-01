package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import net.minecraft.server.MinecraftServer;
import org.bukkit.craftbukkit.scheduler.CraftScheduler;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

public class ChunkLoadFuture<T> extends CompletableFuture<T> {
    private static final ChunkLoadFuture<Void> COMPLETED = new ChunkLoadFuture<>();
    static {
        COMPLETED.complete(null);
    }

    private boolean allowTimedWait;

    public static CompletableFuture<Void> allOf(final CompletableFuture<?>... inputs) {
        return guard(CompletableFuture.allOf(inputs), inputs);
    }

    public static CompletableFuture<Object> anyOf(final CompletableFuture<?>... inputs) {
        return guard(CompletableFuture.anyOf(inputs), inputs);
    }

    private static <U> CompletableFuture<U> guard(final CompletableFuture<U> aggregate, final CompletableFuture<?>[] inputs) {
        boolean hasChunk = false;
        boolean pending = false;
        for (final CompletableFuture<?> input : inputs) {
            if (input instanceof ChunkLoadFuture<?> chunk) {
                hasChunk = true;
                if (!chunk.canWait(true)) {
                    pending = true;
                    break;
                }
            }
        }
        if (!hasChunk) return aggregate;
        // A later composition can reintroduce a cold chunk even when every chunk input is ready.
        final ChunkLoadFuture<U> result = aggregate instanceof ChunkLoadFuture<U> guarded
            ? guarded : (ChunkLoadFuture<U>) COMPLETED.thenCompose(ignored -> aggregate);
        result.allowTimedWait = !pending;
        return result;
    }

    private boolean canWait(final boolean timed) {
        return this.isDone() || (timed && this.allowTimedWait);
    }

    private void checkWait(final boolean timed) {
        // The server thread delivers pending completions only after the world ticks have returned.
        if (this.canWait(timed)) return;
        if (TickThread.isServerLevelTickThread()) {
            throw new IllegalStateException("Cannot wait for an incomplete chunk load from a world tick thread");
        }
        final MinecraftServer server = MinecraftServer.getServer();
        if (Thread.currentThread() == server.getRunningThread() && (server.pwt$finishingWorldBatch || server.pwt$deliveringChunkCallbacks)) {
            throw new IllegalStateException("Cannot wait for an incomplete chunk load while delivering chunk callbacks");
        }
    }

    @Override
    public final <U> CompletableFuture<U> newIncompleteFuture() {
        // Even a completed stage can compose or combine with another pending chunk request.
        return new ChunkLoadFuture<>();
    }

    private <U> CompletableFuture<U> mapping(final CompletableFuture<U> stage, final Executor executor) {
        // Only unary stages preserve the dependency; Bukkit's executor still needs a later heartbeat.
        ((ChunkLoadFuture<U>) stage).allowTimedWait = this.canWait(true)
            && !(executor instanceof CraftScheduler.MainThreadExecutor);
        return stage;
    }

    @Override
    public <U> CompletableFuture<U> thenApply(final Function<? super T, ? extends U> fn) {
        return this.mapping(super.thenApply(fn), null);
    }

    @Override
    public CompletableFuture<Void> thenAccept(final Consumer<? super T> action) {
        return this.mapping(super.thenAccept(action), null);
    }

    @Override
    public CompletableFuture<Void> thenRun(final Runnable action) {
        return this.mapping(super.thenRun(action), null);
    }

    @Override
    public <U> CompletableFuture<U> thenApplyAsync(final Function<? super T, ? extends U> fn) {
        return this.thenApplyAsync(fn, this.defaultExecutor());
    }

    @Override
    public <U> CompletableFuture<U> thenApplyAsync(final Function<? super T, ? extends U> fn, final Executor executor) {
        return this.mapping(super.thenApplyAsync(fn, executor), executor);
    }

    @Override
    public CompletableFuture<Void> thenAcceptAsync(final Consumer<? super T> action) {
        return this.thenAcceptAsync(action, this.defaultExecutor());
    }

    @Override
    public CompletableFuture<Void> thenAcceptAsync(final Consumer<? super T> action, final Executor executor) {
        return this.mapping(super.thenAcceptAsync(action, executor), executor);
    }

    @Override
    public CompletableFuture<Void> thenRunAsync(final Runnable action) {
        return this.thenRunAsync(action, this.defaultExecutor());
    }

    @Override
    public CompletableFuture<Void> thenRunAsync(final Runnable action, final Executor executor) {
        return this.mapping(super.thenRunAsync(action, executor), executor);
    }

    @Override
    public CompletableFuture<T> whenComplete(final BiConsumer<? super T, ? super Throwable> action) {
        return this.mapping(super.whenComplete(action), null);
    }

    @Override
    public CompletableFuture<T> whenCompleteAsync(final BiConsumer<? super T, ? super Throwable> action) {
        return this.whenCompleteAsync(action, this.defaultExecutor());
    }

    @Override
    public CompletableFuture<T> whenCompleteAsync(final BiConsumer<? super T, ? super Throwable> action, final Executor executor) {
        return this.mapping(super.whenCompleteAsync(action, executor), executor);
    }

    @Override
    public <U> CompletableFuture<U> handle(final BiFunction<? super T, Throwable, ? extends U> fn) {
        return this.mapping(super.handle(fn), null);
    }

    @Override
    public <U> CompletableFuture<U> handleAsync(final BiFunction<? super T, Throwable, ? extends U> fn) {
        return this.handleAsync(fn, this.defaultExecutor());
    }

    @Override
    public <U> CompletableFuture<U> handleAsync(final BiFunction<? super T, Throwable, ? extends U> fn, final Executor executor) {
        return this.mapping(super.handleAsync(fn, executor), executor);
    }

    @Override
    public CompletableFuture<T> exceptionally(final Function<Throwable, ? extends T> fn) {
        return this.mapping(super.exceptionally(fn), null);
    }

    @Override
    public CompletableFuture<T> exceptionallyAsync(final Function<Throwable, ? extends T> fn) {
        return this.exceptionallyAsync(fn, this.defaultExecutor());
    }

    @Override
    public CompletableFuture<T> exceptionallyAsync(final Function<Throwable, ? extends T> fn, final Executor executor) {
        return this.mapping(super.exceptionallyAsync(fn, executor), executor);
    }

    @Override
    public CompletableFuture<T> copy() {
        return this.mapping(super.copy(), null);
    }

    @Override
    public T join() {
        this.checkWait(false);
        return super.join();
    }

    @Override
    public T get() throws InterruptedException, ExecutionException {
        this.checkWait(false);
        return super.get();
    }

    @Override
    public T get(final long timeout, final TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException {
        if (timeout > 0L) this.checkWait(true);
        return super.get(timeout, unit);
    }
}
