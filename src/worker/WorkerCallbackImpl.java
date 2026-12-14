package worker;

import common.CoordinatorService;
import common.CrackTask;
import common.TaskResult;
import common.WorkerCallback;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import strategy.StrategyOutcome;

public class WorkerCallbackImpl extends UnicastRemoteObject implements WorkerCallback {
    private static final long serialVersionUID = 1L;

    public interface WorkerUiListener {
        void onWorkerLog(String msg);
        void onActiveStrategyChanged(String strategyName);
    }

    private final transient String workerName;
    private volatile transient String workerId;
    private volatile transient String sessionToken;
    private final transient CoordinatorService coordinator;
    private final transient WorkerUiListener uiListener;
    private final transient ExecutorService exec = Executors.newSingleThreadExecutor();
    private final transient ExecutorService progressExec = Executors.newSingleThreadExecutor();
    private final transient Map<String, AtomicBoolean> cancelledJobs = new ConcurrentHashMap<>();

    public WorkerCallbackImpl(int callbackPort, String workerName, String workerId,
                              String sessionToken, CoordinatorService coordinator,
                              WorkerUiListener uiListener) throws RemoteException {
        super(callbackPort);
        this.workerName = workerName;
        this.workerId = workerId;
        this.sessionToken = sessionToken;
        this.coordinator = coordinator;
        this.uiListener = uiListener;
    }

    public void setCredentials(String workerId, String sessionToken) {
        this.workerId = workerId;
        this.sessionToken = sessionToken;
    }

    @Override
    public String ping() throws RemoteException {
        return "PONG:" + workerName;
    }

    @Override
    public boolean assignTask(CrackTask task) throws RemoteException {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        cancelledJobs.put(task.getJobId(), cancelled);
        exec.submit(() -> runTask(task, cancelled));
        return true;
    }

    @Override
    public void abortTask(String jobId) throws RemoteException {
        AtomicBoolean flag = cancelledJobs.get(jobId);
        if (flag != null) {
            flag.set(true);
            log("Nhan lenh DUNG KHAN CAP cho " + jobId);
        }
    }

    private void runTask(CrackTask task, AtomicBoolean cancelled) {
        String stName = task.getStrategy().getName();
        if (uiListener != null) uiListener.onActiveStrategyChanged(stName);
        log("Dang chay [" + stName + "] cho " + task.getJobId() + " (lan " + task.getAttemptNo() + ")...");

        try {
            final long[] lastReportMs = {0};
            StrategyOutcome out = task.getStrategy().execute(
                    task.getTargetHash(), task.getHashIterations(), cancelled,
                    (attemptsCount, elapsedMs, speedHps) -> {
                        long now = System.currentTimeMillis();
                        if (now - lastReportMs[0] >= 400 && coordinator != null && workerId != null) {
                            lastReportMs[0] = now;
                            progressExec.submit(() -> {
                                try {
                                    coordinator.reportProgress(workerId, sessionToken, task.getJobId(),
                                            stName, task.getAttemptNo(), attemptsCount, elapsedMs, speedHps);
                                } catch (Exception ignored) {}
                            });
                        }
                    });

            String status;
            if (out.isFound()) status = TaskResult.STATUS_FOUND;
            else if (out.isAborted()) status = TaskResult.STATUS_ABORTED;
            else status = TaskResult.STATUS_EXHAUSTED;

            double speed = out.getDurationMs() > 0 ? (out.getAttemptsCount() * 1000.0 / out.getDurationMs()) : out.getAttemptsCount();
            TaskResult res = new TaskResult(
                    task.getJobId(), stName, workerId, task.getAttemptNo(),
                    status, out.getFoundPassword(), out.getAttemptsCount(),
                    out.getDurationMs(), speed, null);

            log("Hoan thanh [" + stName + "] -> " + status + " (" + out.getAttemptsCount() + " thu, " + out.getDurationMs() + " ms)");
            if (coordinator != null && workerId != null) {
                coordinator.submitResult(workerId, sessionToken, res);
            }
        } catch (Exception e) {
            log("Loi thuc thi [" + stName + "]: " + e.getMessage());
        } finally {
            cancelledJobs.remove(task.getJobId());
            if (uiListener != null) uiListener.onActiveStrategyChanged("-");
        }
    }

    public void shutdown() {
        exec.shutdownNow();
        progressExec.shutdownNow();
        try {
            UnicastRemoteObject.unexportObject(this, true);
        } catch (Exception ignored) {}
    }

    private void log(String msg) {
        System.out.println("[" + workerName + "] " + msg);
        if (uiListener != null) uiListener.onWorkerLog(msg);
    }
}
