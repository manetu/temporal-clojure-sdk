# Changelog

## Unreleased

### Temporal Java SDK 1.40.0 → 1.42.0

Bumped `io.temporal/temporal-shaded` and `temporal-opentracing` to 1.42.0.

**Post-quantum TLS (important caveat)**

- 1.42 upgrades gRPC Java to 1.86, whose bundled BoringSSL prefers the hybrid `X25519MLKEM768` key-exchange group.  **That path is not active through `temporal-shaded`:** it relocates netty to `io.temporal.shaded.io.grpc.netty.shaded.*` but ships the tcnative natives under their unrelocated names, so `OpenSsl/isAvailable` is false (same in 1.40) and TLS uses the JDK provider.  Hybrid ML-KEM key exchange is therefore provided by the JDK's JSSE (a default named group as of JDK 27; `temporal.test.tls-test` asserts it).  This is key exchange only, not post-quantum certificates.
- Applications that must negotiate PQC on older JDKs should run on JDK 27+, or supply their own `:ssl-context` / channel built on an unshaded `grpc-netty-shaded` 1.86 with working BoringSSL natives.

**Breaking changes reviewed (no action required)**

- New methods on `WorkflowOutboundCallsInterceptor` (1.41, 1.42) only affect custom implementations; this library implements none.
- `@TemporalOperation` / Nexus handler changes and the `temporal-spring-ai` BOM removal are not used here.
- 1.42 adds a `worker_commands` label to RPC metrics; update Prometheus queries that match exact label sets.
- Since 1.41, workers retryably fail tasks whose payloads exceed the namespace size limit (opt-out: `:disable-payload-error-limit`).

**New (now wrapped)**

- `temporal.workflow/sleep` and timed `await` accept a `{:summary ...}` timer options map (1.41).
- `temporal.workflow/await-async`: non-blocking `await` returning a promise (1.41).
- Worker option `:disable-payload-error-limit`; worker-factory option `:logger-tag-prefix` (1.41).
- `temporal.testing.env/start-local`: test environment backed by the real dev server, no longer experimental (1.41).  Needs `org.apache.commons/commons-compress` on the classpath.

**Fixed upstream (picked up automatically)**

- Schedule action headers survive describe/update; `ActivityClient` sends the `temporal-namespace` header (standalone activities with Cloud API keys); test-server retry-deadline fix; 1.41.1 fixes updates hanging on the time-skipping test server.

**Deliberately not wrapped (experimental, tracked only)**

- Event Groups, child-workflow `VersioningOverride`, `GetVersionOptions`/`UpsertMemoOptions`, `PayloadLimitsOptions`, external storage (incl. GCS driver), `TransferTypeConverter`, `Copyable`, client config extensions.

### promesa 11.0.678 → 12.0.1

Bumped `funcool/promesa` to 12.0.1.

**Breaking change handled**

- promesa 12 routes `p/join`, `p/await` and `p/await!` through the new `IJoinable` protocol instead of `IAwaitable`.  `PromiseAdapter` is also a `CompletionStage`, so it was dispatching to promesa's built-in `CompletionStage` impl, which fails on `.toCompletableFuture`.  `PromiseAdapter` now implements `IJoinable` directly (and `IAwaitable` delegates to it).

**Deprecations (no action required)**

- Upstream deprecated `p/await!` (use `p/join` or `p/await`) and the `!`-suffixed `run!`, `cancel!`, `resolve!`, `reject!` and `do!` in favor of `p/run`, `p/cancel`, `p/resolve`, `p/reject` and `p/do`.  The old names remain as aliases.

### Temporal Java SDK 1.38.0 → 1.40.0

Bumped `io.temporal/temporal-shaded` and `temporal-opentracing` to 1.40.0.

**Breaking change handled**

- `StartActivityOptions.Builder.setStaticSummary` was renamed `setSummary` upstream (1.39).  The `:static-summary` option key on [[temporal.client.activity]] is unchanged.

**Newly generally available**

- Standalone Activities (`temporal.client.activity`) are GA as of 1.39; upstream removed `@Experimental`.  Documentation updated accordingly.

**Behavior changes verified (no action required)**

- SDK flags `CANCEL_AWAIT_TIMER_ON_CONDITION` and `VERSION_WAIT_FOR_MARKER` are on by default (1.40).  Histories recorded under 1.38 still replay; a regression test pins this.
- `ActivitySerializationContext.getActivityType()/getActivityTaskQueue()` are now `@Nullable` (1.40), `ActivityStub` gained `ActivityInvocationOptions` overloads, and `ActivityInput`/`LocalActivityInput` constructors are deprecated (1.40).  This wrapper does not use them.
- Nexus input deserialization failures and `PayloadValidationError` are now non-retryable `BAD_REQUEST` (1.39); local-activity unbounded timeout failure chain fixed (1.39); the test server now propagates headers on signals (1.40).

**Deliberately not wrapped (tracked only)**

- External Storage (large-payload offload, Public Preview), `ActivityInvocationOptions`, `NexusSerializationContext`, and other `@Experimental` APIs.

### Temporal Java SDK 1.36.0 → 1.38.0

- `ActivityCancellationToken` replaced upstream by `io.temporal.common.CancellationToken` (transparent to callers).
- New options: `:disable-eager-execution`, `:max-eager-activity-reservations-per-workflow-task`, `:static-summary`/`:static-details` on workflows and child workflows, `:summary` on activity options.
- New functions: `temporal.workflow/new-timer`, `set-current-details`, `get-current-details`; `temporal.client.activity/get-handle`.

### Temporal Java SDK 1.32.1 → 1.36.0

- TLS auto-enabled when an API key is provided (1.33); search attributes carried over on continue-as-new (1.33); GZIP gRPC compression on by default (1.36, opt out via `:grpc-compression`).
- New: Plugin API (`:plugins`), `get-cancellation-token`, additional continue-as-new versioning intents, and shutdown-related worker options.
