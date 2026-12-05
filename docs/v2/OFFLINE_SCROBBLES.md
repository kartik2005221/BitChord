# Offline scrobbles

**PARTIAL**. The desktop needs a durable queue for Last.fm and ListenBrainz. It now writes finished listens before trying to submit them, retries when the client is available again, and preserves queued listens across restart. It sends only to the matching configured account. A temporary failure on one provider leaves the other provider free to continue. Duplicate callbacks for a single play share the same event identity.

The upstream Android change also queues before sending and warns about a service accepting a submission whose response never reaches the app. The desktop implementation uses its own persistent queue and credentials. Both repositories carry GPLv3. [Upstream implementation](https://github.com/kushagrasinghx/BitChord/commit/8f4b4edf81c962edd32f659bc76a429c0bb9d2c5)

BitChord retries a saved ListenBrainz event with the same account, timestamp, track and artist. The public submission API has no client idempotency key. The upstream storage code deduplicates by user, timestamp and recording MSID, so an identical retry that resolves to the same MSID should yield one stored listen. This is a property of the inspected server code. A live lost-response test and an API guarantee are still missing. [Submission endpoint](https://github.com/metabrainz/listenbrainz-server/blob/f5e1a542145a24b44de89ab4aec53518a8853b4f/listenbrainz/webserver/views/api.py#L54) · [Storage insert](https://github.com/metabrainz/listenbrainz-server/blob/f5e1a542145a24b44de89ab4aec53518a8853b4f/listenbrainz/db/listens.py#L26)

Local write failure, a permanently rejecting service and revocation of the associated account can prevent delivery. The queue retains failed submissions. A replaced ListenBrainz token leaves old entries attached to the original token fingerprint.

The fault-injection test covers an offline Last.fm failure while ListenBrainz succeeds, opening the persisted queue again, account isolation and duplicate callbacks.
