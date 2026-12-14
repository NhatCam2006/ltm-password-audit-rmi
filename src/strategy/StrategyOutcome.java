package strategy;

import java.io.Serializable;

public class StrategyOutcome implements Serializable {
    private static final long serialVersionUID = 1L;

    private final boolean found;
    private final String foundPassword;
    private final boolean aborted;
    private final long attemptsCount;
    private final long durationMs;

    public StrategyOutcome(boolean found, String foundPassword, boolean aborted,
                           long attemptsCount, long durationMs) {
        this.found = found;
        this.foundPassword = foundPassword;
        this.aborted = aborted;
        this.attemptsCount = attemptsCount;
        this.durationMs = durationMs;
    }

    public boolean isFound() { return found; }
    public String getFoundPassword() { return foundPassword; }
    public boolean isAborted() { return aborted; }
    public long getAttemptsCount() { return attemptsCount; }
    public long getDurationMs() { return durationMs; }
}
