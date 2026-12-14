package strategy;

import java.io.Serializable;
import java.util.concurrent.atomic.AtomicBoolean;

public interface CrackingStrategy extends Serializable {

    @FunctionalInterface
    interface ProgressListener {
        void onProgress(long attemptsCount, long elapsedMs, double speedHps);
    }

    String getName();

    String getDescription();

    StrategyOutcome execute(String targetHash, int iterations, AtomicBoolean cancelled, ProgressListener progress);

    default StrategyOutcome execute(String targetHash, int iterations, AtomicBoolean cancelled) {
        return execute(targetHash, iterations, cancelled, null);
    }
}
