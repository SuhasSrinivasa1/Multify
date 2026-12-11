# Application architecture and dependencies

Source snapshot d52edf5edae3c0080af0b2cf4e28a386afb13cd4; paths rooted at app/src/main/java/com/multify/traderpro/ unless noted.

    FixedLiteApp / other Compose screens
       -> TraderViewModel -> TradingRepository / read-only research repositories
       -> StateFlow and local snapshots -> UI
    TradingEngineService / scheduled workers
       -> TradingRepository -> Fixed engine + candidate/history/quote evaluation
       -> Alpha/Beta admission -> GrowwApiFactory -> Groww HTTP
       -> eligible execution -> Alpha broker -> order reconciliation -> GTT/SELL
       -> audit, factor telemetry, market path, recommendation journals
    Public collectors (NSE/BSE/AMFI/index)
       -> EOD / news / institutions -> equity watch / historical lows / portfolio
       -> DailyTopFiveRepository -> immutable day file + separate outcomes
    Room database, SQLite research stores, JSON journals, preferences
       -> diagnostic and research export -> private restore / sanitized replay
    backend/app
       -> separately versioned backend service; not assumed to be active on device

Dependency injection: di/AppModule.kt. Lifecycle: MultifyApp.kt, service/TradingEngineService.kt, worker/*.kt. API: data/network/GrowwApiFactory.kt, GrowwRateLimitInterceptor.kt, AlphaResearchAdmissionGate.kt, BetaReadOnlyInterceptor.kt, GrowwRecoveryGate.kt. Main orchestration: data/repository/TradingRepository.kt. The strategy-lock source map lists policies and exact dependencies; 340 tracked files are pinned. Distinguish configured route from active device settings and actual broker calls. Never merge historical branches solely because version number is higher.
