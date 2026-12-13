package cn.router.dh.transit

/**
 * Safe default until an authorized national dataset is bundled and verified.
 * It intentionally returns no invented stations or routes.
 */
class UnavailableTransitRepository : TransitDataRepository {
    override val displayName: String = "公交数据源未配置"

    override suspend fun search(query: TransitSearchQuery): TransitSearchOutcome =
        TransitSearchOutcome.DataSourceUnavailable
}
