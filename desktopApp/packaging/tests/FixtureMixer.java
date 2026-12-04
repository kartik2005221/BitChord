import java.lang.reflect.Proxy;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.Control;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Line;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.spi.MixerProvider;

/** A clocked audio output for CI hosts without speakers. */
public class FixtureMixer extends MixerProvider {
    private static final Mixer.Info MIXER = new Mixer.Info(
        "BitChord Test Sink", "Fixture", "Clocked in-process test output", "1") {};
    private static final Line.Info OUTPUT = new DataLine.Info(SourceDataLine.class, null);

    @Override
    public Mixer.Info[] getMixerInfo() {
        return new Mixer.Info[] { MIXER };
    }

    @Override
    public Mixer getMixer(Mixer.Info info) {
        if (info != null && info != MIXER) {
            throw new IllegalArgumentException("Unknown test mixer");
        }
        return (Mixer) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] { Mixer.class },
            (proxy, method, args) -> switch (method.getName()) {
                case "getMixerInfo" -> MIXER;
                case "getLineInfo" -> new Line.Info(Mixer.class);
                case "getLine" -> output();
                case "getSourceLineInfo" -> new Line.Info[] { OUTPUT };
                case "getTargetLineInfo" -> new Line.Info[0];
                case "getSourceLines", "getTargetLines" -> new Line[0];
                case "getControls" -> new Control[0];
                case "isLineSupported", "isOpen" -> true;
                case "isControlSupported", "isSynchronizationSupported" -> false;
                case "getMaxLines" -> -1;
                default -> null;
            });
    }

    private SourceDataLine output() {
        var sink = new Output();
        return (SourceDataLine) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] { SourceDataLine.class }, (proxy, method, args) -> switch (method.getName()) {
                case "open" -> {
                    sink.format = (AudioFormat) args[0];
                    if (args.length > 1) {
                        sink.bufferBytes = (int) args[1];
                    }
                    yield null;
                }
                case "start" -> {
                    sink.running = true;
                    sink.deadline = System.nanoTime();
                    yield null;
                }
                case "stop", "close" -> {
                    sink.running = false;
                    yield null;
                }
                case "getFormat" -> sink.format;
                case "getBufferSize", "available" -> sink.bufferBytes;
                case "getFramePosition" -> (int) sink.frames;
                case "getLongFramePosition" -> sink.frames;
                case "getMicrosecondPosition" -> (long) (sink.frames * 1e6 / sink.format.getFrameRate());
                case "isRunning", "isActive" -> sink.running;
                case "isOpen" -> sink.format != null;
                case "getLineInfo" -> OUTPUT;
                case "getControls" -> new Control[0];
                case "isControlSupported" -> false;
                case "getLevel" -> 0f;
                case "write" -> sink.write((int) args[2]);
                default -> null;
            });
    }

    private static final class Output {
        AudioFormat format;
        boolean running;
        int bufferBytes = 16_384;
        long frames;
        long lastReportedSecond;
        long deadline;

        int write(int bytes) {
            long chunkFrames = bytes / format.getFrameSize();
            long chunkNanos = (long) (chunkFrames * 1e9 / format.getFrameRate());
            long now = System.nanoTime();
            deadline = Math.max(now - TimeUnit.MILLISECONDS.toNanos(1), deadline) + chunkNanos;
            LockSupport.parkNanos(Math.max(0L, deadline - System.nanoTime()));
            frames += chunkFrames;
            long seconds = (long) (frames / format.getFrameRate());
            if (seconds >= lastReportedSecond + 5) {
                lastReportedSecond = seconds;
                System.err.println("FIXTURE_SINK_WRITTEN seconds=" + seconds);
            }
            return bytes;
        }
    }
}
