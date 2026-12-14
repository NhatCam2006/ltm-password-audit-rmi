package common;

import java.io.Serializable;
import strategy.CrackingStrategy;

public class CrackTask implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String jobId;
    private final String targetHash;
    private final int hashIterations;
    private final int attemptNo;
    private final CrackingStrategy strategy;

    public CrackTask(String jobId, String targetHash, int hashIterations, int attemptNo, CrackingStrategy strategy) {
        this.jobId = jobId;
        this.targetHash = targetHash;
        this.hashIterations = hashIterations;
        this.attemptNo = attemptNo;
        this.strategy = strategy;
    }

    public String getJobId() { return jobId; }
    public String getTargetHash() { return targetHash; }
    public int getHashIterations() { return hashIterations; }
    public int getAttemptNo() { return attemptNo; }
    public CrackingStrategy getStrategy() { return strategy; }
}
