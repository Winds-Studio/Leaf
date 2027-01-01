package org.dreeam.leaf.async.world;

import ca.spottedleaf.moonrise.common.util.TickThread;
import net.minecraft.server.MinecraftServer;
import org.bukkit.craftbukkit.scheduler.CraftScheduler;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;

public class ChunkLoadFuture<T> extends CompletableFuture<T> {
    private static final ChunkLoadFuture<Void> COMPLETED = new ChunkLoadFuture<>();
    static {
        COMPLETED.complete(null);
    }

    private boolean independentAsyncMapping;

    public static CompletableFuture<Void> allOf(final CompletableFuture<?>... inputs) {
        return guard(CompletableFuture.allOf(inputs), inputs);
    }

    public static CompletableFuture<Object> anyOf(final CompletableFuture<?>... inputs) {
        return guard(CompletableFuture.anyOf(inputs), inputs);
    }

    private static <U> CompletableFuture<U> guard(final CompletableFuture<U> aggregate, final CompletableFuture<?>[] inputs) {
        if (aggregate instanceof ChunkLoadFuture<?>) return aggregate;
        for (final CompletableFuture<?> input : inputs) {
            if (input instanceof ChunkLoadFuture<?> && !input.isDone()) {
                // Let the JDK relay nested completions iteratively rather than recursively calling complete.
                return COMPLETED.thenCompose(ignored -> aggregate);
            }
        }
        return aggregate;
    }

    private void checkWait(final boolean timed) {
        // The server thread delivers pending completions only after the world ticks have returned.
        if (this.isDone() || (timed && this.independentAsyncMapping)) return;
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

    private <U> CompletableFuture<U> asyncMapping(final CompletableFuture<U> stage, final Executor executor) {
        // Bukkit's main executor needs a later scheduler heartbeat even for an already delivered request.
        ((ChunkLoadFuture<U>) stage).independentAsyncMapping = this.isDone()
            && !(executor instanceof CraftScheduler.MainThreadExecutor);
        return stage;
    }

    @Override
    public <U> CompletableFuture<U> thenApplyAsync(final Function<? super T, ? extends U> fn) {
        return this.thenApplyAsync(fn, this.defaultExecutor());
    }

    @Override
    public <U> CompletableFuture<U> thenApplyAsync(final Function<? super T, ? extends U> fn, final Executor executor) {
        return this.asyncMapping(super.thenApplyAsync(fn, executor), executor);
    }

    @Override
    public CompletableFuture<Void> thenAcceptAsync(final Consumer<? super T> action) {
        return this.thenAcceptAsync(action, this.defaultExecutor());
    }

    @Override
    public CompletableFuture<Void> thenAcceptAsync(final Consumer<? super T> action, final Executor executor) {
        return this.asyncMapping(super.thenAcceptAsync(action, executor), executor);
    }

    @Override
    public CompletableFuture<Void> thenRunAsync(final Runnable action) {
        return this.thenRunAsync(action, this.defaultExecutor());
    }

    @Override
    public CompletableFuture<Void> thenRunAsync(final Runnable action, final Executor executor) {
        return this.asyncMapping(super.thenRunAsync(action, executor), executor);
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
