# Offline scrobbles

**PARTIAL**. The desktop needs a durable queue for Last.fm and ListenBrainz. It now writes finished listens before trying to submit them, retries when the client is available again, and preserves queued listens across restart. It sends only to the matching configured account. A temporary failure on one provider leaves the other provider free to continue. Duplicate callbacks for a single play share the same event identity.

The upstream Android change also queues before sending and warns about a service accepting a submission whose response never reaches the app. The desktop implementation uses its own persistent queue and credentials. Both repositories carry GPLv3. [Upstream implementation](https://github.com/kushagrasinghx/BitChord/commit/8f4b4edf81c962edd32f659bc76a429c0bb9d2c5)

A response can be lost after the server has already accepted the listen. ListenBrainz supplies no client idempotency key for this submission. Retrying protects against lost listens in that case, with a residual risk of a duplicate. Local write failure, a permanently rejecting service and revocation of the associated account can prevent delivery. The queue retains failed submissions. A replaced ListenBrainz token leaves old entries attached to the original token fingerprint.

The fault-injection test covers an offline Last.fm failure while ListenBrainz succeeds, opening the persisted queue again, account isolation and duplicate callbacks.
