package coordinator;

import java.util.List;

public interface CoordinatorListener {
    void onLog(String message);

    void onWorkersChanged(List<Object[]> workerRows);

    void onStrategiesChanged(List<Object[]> strategyRows);

    void onJobCompleted(String jobId, String status, String foundPassword, String winningStrategy, long durationMs);
}
