package pl.thelpy.wear.moment

import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * The "Oznacz moment" tile: one large button that opens [MarkMomentActivity] (layout in [MarkMomentTile]). Static
 * content, built synchronously; no stress information, no data from the watch.
 */
internal class MarkMomentTileService : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        ImmediateFuture(MarkMomentTile.tile(this, requestParams))

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> =
        ImmediateFuture(
            ResourceBuilders.Resources
                .Builder()
                .setVersion(MarkMomentTile.RESOURCES_VERSION)
                .build(),
        )
}

/** A completed [ListenableFuture]: the tile is built synchronously, and Guava's helpers are not on the classpath. */
internal class ImmediateFuture<T>(
    private val value: T,
) : ListenableFuture<T> {
    override fun addListener(
        listener: Runnable,
        executor: Executor,
    ) {
        executor.execute(listener)
    }

    override fun cancel(mayInterruptIfRunning: Boolean): Boolean = false

    override fun isCancelled(): Boolean = false

    override fun isDone(): Boolean = true

    override fun get(): T = value

    override fun get(
        timeout: Long,
        unit: TimeUnit,
    ): T = value
}
