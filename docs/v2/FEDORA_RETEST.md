# Fedora retest evidence

## Startup and footprint

The five Fedora launches logged InnerTubeX warmup at 3.860, 3.169, 4.036, 3.443 and 3.300 seconds. Median 3.443 seconds. These are subsystem times. The pasted terminal timestamps do not contain a reliable first-painted-window marker.

One isolated Xvfb launch of the prior combined AppImage took 43.89 seconds from process spawn to the visible Home screen. This includes AppImage extraction and startup in the shared test container. At 30 seconds after that screen, the app process used 358 MiB RSS and 306 MiB PSS. This was an offline synthetic profile, with no audio playing. The workload and runtime differ from Fedora GNOME.

The tested AppImage was 330 MiB compressed and 476 MiB extracted, measured by apparent bytes. The bundled JVM was 120 MiB. Largest packaged components include ONNX Runtime (51.9 MiB), JavaFX WebKit (43.7 MiB), extended Compose Material icons (36.0 MiB), the desktop application jar (35.5 MiB, including 30.7 MiB of uncompressed model data), Skiko native library (28.3 MiB), GraalJS language jar (25.0 MiB) and native FFmpeg (24.3 MiB). The archive and package figures use different compression layers. These sizes do not measure RAM by subsystem.

Low-cost follow-up within the current stack is to measure startup with the built-in milestones and repeat idle PSS after a quiet warm start before moving work. The measured package makes desktop icon subsetting a candidate. AutoMix model delivery remains scheduled after matched installer measurements.

## Audio output and media controls

The Linux watcher compares the kernel card inventory and the full PulseAudio sink output. Its message prints only cards, so two messages can print identical cards when sink state changes. The engine leaves the default device and any still-present selected mixer alone. If a selected mixer disappears or enumeration temporarily returns no match, it falls back to default and schedules reconfiguration. Linux also checks whether a stream needs moving to the selected PulseAudio sink. The pasted log does not identify a mixer reconfiguration or prove physical output continuity.

A private D-Bus session had no owner for `org.mpris.MediaPlayer2.bitchord` before launch. The AppImage then acquired the name and accepted an MPRIS PlayPause call. That smoke had an empty queue and verifies registration and method dispatch. Physical Fedora media keys, and the identity of any process holding the name on the affected Fedora session, remain unverified. On the affected machine, `busctl --user status org.mpris.MediaPlayer2.bitchord` can show the current owner. A competing instance is one possible cause of the registration failure.
