package common;

import java.io.Serializable;

public class TaskResult implements Serializable {
    private static final long serialVersionUID = 1L;

    public static final String STATUS_FOUND = "FOUND";
    public static final String STATUS_EXHAUSTED = "EXHAUSTED";
    public static final String STATUS_ABORTED = "ABORTED";
    public static final String STATUS_ERROR = "ERROR";

    private final String jobId;
    private final String strategyName;
    private final String workerId;
    private final int attemptNo;
    private final String status;
    private final String foundPassword;
    private final long attemptsCount;
    private final long durationMs;
    private final double speedHps;
    private final String errorMessage;

    public TaskResult(String jobId, String strategyName, String workerId, int attemptNo,
                      String status, String foundPassword, long attemptsCount,
                      long durationMs, double speedHps, String errorMessage) {
        this.jobId = jobId;
        this.strategyName = strategyName;
        this.workerId = workerId;
        this.attemptNo = attemptNo;
        this.status = status;
        this.foundPassword = foundPassword;
        this.attemptsCount = attemptsCount;
        this.durationMs = durationMs;
        this.speedHps = speedHps;
        this.errorMessage = errorMessage;
    }

    public String getJobId() { return jobId; }
    public String getStrategyName() { return strategyName; }
    public String getWorkerId() { return workerId; }
    public int getAttemptNo() { return attemptNo; }
    public String getStatus() { return status; }
    public String getFoundPassword() { return foundPassword; }
    public long getAttemptsCount() { return attemptsCount; }
    public long getDurationMs() { return durationMs; }
    public double getSpeedHps() { return speedHps; }
    public String getErrorMessage() { return errorMessage; }
}
