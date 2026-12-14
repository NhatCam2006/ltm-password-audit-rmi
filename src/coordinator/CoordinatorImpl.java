package coordinator;

import common.CoordinatorService;
import common.CrackTask;
import common.LoginResult;
import common.Protocol;
import common.TaskResult;
import common.WorkerCallback;
import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import strategy.CrackingStrategy;
import strategy.KeyboardWalkStrategy;
import strategy.MarkovModelStrategy;
import strategy.MarkovTrainer;
import strategy.PatternComboStrategy;
import strategy.RuleMutationStrategy;
import strategy.TargetedProfileStrategy;

public class CoordinatorImpl extends UnicastRemoteObject implements CoordinatorService {
    private static final long serialVersionUID = 1L;

    private static class WorkerSession {
        final String workerId;
        final String username;
        final String address;
        final String sessionToken;
        final WorkerCallback callback;
        volatile long lastSeenMs;
        volatile String status = "ONLINE";
        volatile String currentStrategy = "-";
        CrackTask activeTask;

        WorkerSession(String workerId, String username, String address, String sessionToken, WorkerCallback callback) {
            this.workerId = workerId;
            this.username = username;
            this.address = address;
            this.sessionToken = sessionToken;
            this.callback = callback;
            this.lastSeenMs = System.currentTimeMillis();
        }
    }

    private static class StrategyState {
        final String strategyName;
        String workerId = "-";
        int attemptNo = 1;
        String status = "PENDING";
        long attemptsCount = 0;
        long durationMs = 0;
        double speedHps = 0;
        boolean finished = false;

        StrategyState(String strategyName) {
            this.strategyName = strategyName;
        }
    }

    private final transient AuditDAO dao = new AuditDAO();
    private final transient Map<String, WorkerSession> workers = new ConcurrentHashMap<>();
    private final transient ConcurrentLinkedQueue<CrackTask> taskQueue = new ConcurrentLinkedQueue<>();
    private final transient Map<String, StrategyState> currentStrategies = new LinkedHashMap<>();
    private final transient AtomicInteger workerSeq = new AtomicInteger(1);

    private transient Registry registry;
    private transient ExecutorService rmiPool;
    private transient ScheduledExecutorService heartbeatMonitor;
    private transient CoordinatorListener listener;
    private transient MarkovTrainer.MarkovModel trainedModel;
    private transient List<String> topLeakedWords = List.of();
    private transient List<String> topAlphaWords = List.of();

    private volatile String currentJobId;
    private volatile boolean currentRunAllMode;
    private volatile boolean currentJobFinished;
    private volatile long jobStartMs;
    private volatile String foundPassword;
    private volatile String winningStrategy;
    private volatile String winningWorkerId;

    public CoordinatorImpl(CoordinatorListener listener) throws RemoteException {
        super(Protocol.COORDINATOR_PORT);
        this.listener = listener;
        this.rmiPool = Executors.newCachedThreadPool();
        this.heartbeatMonitor = Executors.newScheduledThreadPool(1);
    }

    public void start(String bindIp) throws Exception {
        System.setProperty("java.rmi.server.hostname", bindIp);
        DBConnection.ensureDatabaseAndSchema();
        log("PostgreSQL ket noi thanh cong: " + DBConnection.getDbUrl());

        registry = LocateRegistry.createRegistry(Protocol.REGISTRY_PORT);
        registry.rebind(Protocol.SERVICE_NAME, this);
        log("RMI Registry (port " + Protocol.REGISTRY_PORT + ") & Coordinator (port " + Protocol.COORDINATOR_PORT + ") da san sang tai " + bindIp);

        heartbeatMonitor.scheduleAtFixedRate(this::checkHeartbeats, 1000, 1000, TimeUnit.MILLISECONDS);
    }

    public void shutdown() {
        try {
            if (heartbeatMonitor != null) heartbeatMonitor.shutdownNow();
            if (rmiPool != null) rmiPool.shutdownNow();
            if (registry != null) registry.unbind(Protocol.SERVICE_NAME);
            UnicastRemoteObject.unexportObject(this, true);
        } catch (Exception ignored) {
        }
    }

    public void setTrainedModel(MarkovTrainer.MarkovModel model) {
        this.trainedModel = model;
    }

    public void setWordlists(List<String> leakedWords, List<String> alphaWords) {
        this.topLeakedWords = leakedWords != null ? leakedWords : List.of();
        this.topAlphaWords = alphaWords != null ? alphaWords : List.of();
    }

    public boolean isModelTrained() {
        return trainedModel != null;
    }

    @Override
    public LoginResult loginAndRegister(String username, String password, String workerName,
                                        String workerAddress, WorkerCallback callback) throws RemoteException {
        try {
            if (!dao.authenticateWorker(username, password)) {
                log("Tu choi dang nhap sai tai khoan/mat khau: " + username);
                return new LoginResult(false, null, null, "Sai tai khoan hoac mat khau!");
            }
        } catch (SQLException e) {
            return new LoginResult(false, null, null, "Loi CSDL: " + e.getMessage());
        }

        // Verify 2-way RMI callback immediately
        try {
            String pong = callback.ping();
            log("Kiem tra ket noi 2 chieu OK voi " + workerAddress + " -> " + pong);
        } catch (RemoteException e) {
            log("LOI ket noi nguoc toi Worker " + workerAddress + ": " + e.getMessage());
            return new LoginResult(false, null, null, "Khong goi nguoc duoc toi Worker (kiem tra IP/Firewall/Host-Only): " + e.getMessage());
        }

        String workerId = workerName + "-" + workerSeq.getAndIncrement();
        String token = UUID.randomUUID().toString();
        WorkerSession session = new WorkerSession(workerId, username, workerAddress, token, callback);
        workers.put(workerId, session);
        log("Worker dang nhap: " + workerId + " (" + username + " @ " + workerAddress + ")");
        notifyWorkersChanged();
        dispatchAvailableTasks();
        return new LoginResult(true, workerId, token, "Dang nhap thanh cong");
    }

    @Override
    public void heartbeat(String workerId, String sessionToken) throws RemoteException {
        WorkerSession s = workers.get(workerId);
        if (s != null && s.sessionToken.equals(sessionToken)) {
            s.lastSeenMs = System.currentTimeMillis();
        }
    }

    @Override
    public void unregister(String workerId, String sessionToken) throws RemoteException {
        WorkerSession s = workers.get(workerId);
        if (s != null && s.sessionToken.equals(sessionToken)) {
            workers.remove(workerId);
            log("Worker da dang xuat: " + workerId);
            if (s.activeTask != null) {
                requeueTask(s.activeTask, workerId);
            }
            notifyWorkersChanged();
        }
    }

    public synchronized String startAuditJob(String plainPassword, List<String> hints,
                                             int iterations, boolean runAllMode) throws Exception {
        if (workers.isEmpty()) {
            throw new IllegalStateException("Chua co May phu nao ket noi!");
        }
        String jobId = "JOB-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String targetHash = Protocol.hashPassword(plainPassword, iterations);

        this.currentJobId = jobId;
        this.currentRunAllMode = runAllMode;
        this.currentJobFinished = false;
        this.jobStartMs = System.currentTimeMillis();
        this.foundPassword = null;
        this.winningStrategy = null;
        this.winningWorkerId = null;

        dao.insertJob(jobId, targetHash, iterations, runAllMode);

        List<CrackingStrategy> strategies = List.of(
            new KeyboardWalkStrategy(),
            new MarkovModelStrategy(trainedModel, hints),
            new PatternComboStrategy(topAlphaWords),
            new TargetedProfileStrategy(hints),
            new RuleMutationStrategy(topLeakedWords)
        );

        taskQueue.clear();
        currentStrategies.clear();
        for (CrackingStrategy st : strategies) {
            currentStrategies.put(st.getName(), new StrategyState(st.getName()));
            taskQueue.add(new CrackTask(jobId, targetHash, iterations, 1, st));
        }

        log("Bat dau " + jobId + " | Hash: " + targetHash.substring(0, 16) + "... | Vong bam: " + iterations);
        notifyStrategiesChanged();
        dispatchAvailableTasks();
        return jobId;
    }

    public void abortCurrentJob() {
        String jobId = currentJobId;
        if (jobId == null || currentJobFinished) return;
        currentJobFinished = true;
        taskQueue.clear();
        broadcastAbort(jobId);
        long totalMs = System.currentTimeMillis() - jobStartMs;
        try {
            dao.updateJobResult(jobId, "ABORTED", null, null, null, totalMs);
        } catch (SQLException ignored) {}
        log("Da gui lenh DUNG KHAN CAP cho " + jobId);
        if (listener != null) {
            listener.onJobCompleted(jobId, "ABORTED", null, null, totalMs);
        }
    }

    private void dispatchAvailableTasks() {
        List<WorkerSession> idleWorkers = new ArrayList<>();
        synchronized (this) {
            if (currentJobFinished || taskQueue.isEmpty()) return;
            for (WorkerSession s : workers.values()) {
                if ("ONLINE".equals(s.status) && s.activeTask == null) {
                    CrackTask task = taskQueue.poll();
                    if (task == null) break;
                    s.status = "BUSY";
                    s.currentStrategy = task.getStrategy().getName();
                    s.activeTask = task;

                    StrategyState st = currentStrategies.get(task.getStrategy().getName());
                    if (st != null) {
                        st.workerId = s.workerId;
                        st.attemptNo = task.getAttemptNo();
                        st.status = "RUNNING";
                    }
                    idleWorkers.add(s);
                }
            }
        }
        notifyWorkersChanged();
        notifyStrategiesChanged();

        for (WorkerSession s : idleWorkers) {
            final CrackTask taskToSend = s.activeTask;
            rmiPool.submit(() -> {
                try {
                    s.callback.assignTask(taskToSend);
                    log("Da giao [" + taskToSend.getStrategy().getName() + "] (lan " + taskToSend.getAttemptNo() + ") -> " + s.workerId);
                } catch (RemoteException e) {
                    log("Loi giao viec toi " + s.workerId + ": " + e.getMessage());
                    handleWorkerDeath(s);
                }
            });
        }
    }

    @Override
    public void reportProgress(String workerId, String sessionToken, String jobId, String strategyName,
                               int attemptNo, long attemptsCount, long elapsedMs, double speedHps) throws RemoteException {
        WorkerSession s = workers.get(workerId);
        if (s == null || !s.sessionToken.equals(sessionToken)) return;
        boolean updated = false;
        synchronized (this) {
            if (currentJobFinished || !jobId.equals(currentJobId)) return;
            StrategyState st = currentStrategies.get(strategyName);
            if (st != null && !st.finished && st.attemptNo == attemptNo) {
                st.attemptsCount = attemptsCount;
                st.durationMs = elapsedMs;
                st.speedHps = speedHps;
                updated = true;
            }
        }
        if (updated) {
            notifyStrategiesChanged();
        }
    }

    @Override
    public void submitResult(String workerId, String sessionToken, TaskResult result) throws RemoteException {
        WorkerSession s = workers.get(workerId);
        if (s == null || !s.sessionToken.equals(sessionToken)) return;

        boolean shouldBroadcastAbort = false;
        boolean allDone = false;
        String finalJobStatus = null;

        synchronized (this) {
            s.activeTask = null;
            s.status = "ONLINE";
            s.currentStrategy = "-";

            if (!result.getJobId().equals(currentJobId)) {
                notifyWorkersChanged();
                return;
            }
            StrategyState st = currentStrategies.get(result.getStrategyName());
            if (st == null || st.finished || result.getAttemptNo() != st.attemptNo) {
                notifyWorkersChanged();
                return;
            }

            st.attemptsCount = result.getAttemptsCount();
            st.durationMs = result.getDurationMs();
            st.speedHps = result.getSpeedHps();
            st.status = result.getStatus();
            st.finished = true;

            try {
                dao.insertStrategyRun(result.getJobId(), result.getStrategyName(), workerId,
                        result.getAttemptNo(), result.getStatus(), result.getAttemptsCount(),
                        result.getDurationMs(), result.getSpeedHps());
            } catch (SQLException e) {
                log("Loi luu strategy_runs: " + e.getMessage());
            }

            if (TaskResult.STATUS_FOUND.equals(result.getStatus())) {
                if (this.foundPassword == null) {
                    this.foundPassword = result.getFoundPassword();
                    this.winningStrategy = result.getStrategyName();
                    this.winningWorkerId = workerId;
                }
                log("THANH CONG! " + workerId + " [" + result.getStrategyName() + "] tim ra: " + result.getFoundPassword() + " (" + result.getDurationMs() + " ms)");
                if (!currentRunAllMode && !currentJobFinished) {
                    currentJobFinished = true;
                    taskQueue.clear();
                    shouldBroadcastAbort = true;
                    allDone = true;
                    finalJobStatus = "CRACKED";
                }
            }

            if (!allDone) {
                boolean everyFinished = true;
                for (StrategyState item : currentStrategies.values()) {
                    if (!item.finished) {
                        everyFinished = false;
                        break;
                    }
                }
                if (everyFinished) {
                    currentJobFinished = true;
                    allDone = true;
                    finalJobStatus = (this.foundPassword != null) ? "CRACKED" : "NOT_FOUND";
                }
            }
        }

        notifyWorkersChanged();
        notifyStrategiesChanged();

        if (shouldBroadcastAbort) {
            log("Gui lenh DUNG KHAN CAP (abortTask) toi cac May phu con lai...");
            broadcastAbort(result.getJobId());
        }

        if (allDone) {
            long totalMs = System.currentTimeMillis() - jobStartMs;
            try {
                dao.updateJobResult(result.getJobId(), finalJobStatus, foundPassword, winningStrategy, winningWorkerId, totalMs);
            } catch (SQLException ignored) {}
            if (listener != null) {
                listener.onJobCompleted(result.getJobId(), finalJobStatus, foundPassword, winningStrategy, totalMs);
            }
        } else {
            dispatchAvailableTasks();
        }
    }

    private void broadcastAbort(String jobId) {
        for (WorkerSession s : workers.values()) {
            rmiPool.submit(() -> {
                try {
                    s.callback.abortTask(jobId);
                    synchronized (this) {
                        if (s.activeTask != null && jobId.equals(s.activeTask.getJobId())) {
                            s.activeTask = null;
                            s.status = "ONLINE";
                            s.currentStrategy = "-";
                        }
                    }
                    notifyWorkersChanged();
                } catch (RemoteException ignored) {}
            });
        }
    }

    private void checkHeartbeats() {
        long now = System.currentTimeMillis();
        for (WorkerSession s : workers.values()) {
            if (now - s.lastSeenMs > Protocol.WORKER_TIMEOUT_MS) {
                log("MAT TIN HIEU (Timeout >4s) tu " + s.workerId + " (" + s.address + ")");
                handleWorkerDeath(s);
            }
        }
    }

    private void handleWorkerDeath(WorkerSession s) {
        WorkerSession removed = workers.remove(s.workerId);
        if (removed == null) return;
        CrackTask lostTask = removed.activeTask;
        removed.activeTask = null;
        notifyWorkersChanged();
        if (lostTask != null && !currentJobFinished) {
            requeueTask(lostTask, removed.workerId);
            dispatchAvailableTasks();
        }
    }

    private synchronized void requeueTask(CrackTask lostTask, String deadWorkerId) {
        if (currentJobFinished || !lostTask.getJobId().equals(currentJobId)) return;
        String name = lostTask.getStrategy().getName();
        StrategyState st = currentStrategies.get(name);
        if (st == null || st.finished) return;

        try {
            dao.insertStrategyRun(lostTask.getJobId(), name, deadWorkerId, lostTask.getAttemptNo(),
                    "FAILED_REASSIGNED", 0, 0, 0);
        } catch (SQLException ignored) {}

        int nextAttempt = lostTask.getAttemptNo() + 1;
        st.attemptNo = nextAttempt;
        st.workerId = "Dang cho...";
        st.status = "REASSIGNED";
        taskQueue.add(new CrackTask(lostTask.getJobId(), lostTask.getTargetHash(),
                lostTask.getHashIterations(), nextAttempt, lostTask.getStrategy()));
        log("CHUYEN GIAO [" + name + "] (lan " + nextAttempt + ") sang May phu khac!");
        notifyStrategiesChanged();
    }

    private void notifyWorkersChanged() {
        if (listener == null) return;
        List<Object[]> rows = new ArrayList<>();
        for (WorkerSession s : workers.values()) {
            rows.add(new Object[]{s.workerId, s.username, s.address, s.status, s.currentStrategy});
        }
        listener.onWorkersChanged(rows);
    }

    private void notifyStrategiesChanged() {
        if (listener == null) return;
        List<Object[]> rows = new ArrayList<>();
        synchronized (this) {
            for (StrategyState st : currentStrategies.values()) {
                rows.add(new Object[]{
                    st.strategyName, st.workerId, st.attemptNo, st.status,
                    st.attemptsCount, st.durationMs, String.format("%.0f", st.speedHps)
                });
            }
        }
        listener.onStrategiesChanged(rows);
    }

    private void log(String msg) {
        System.out.println("[COORDINATOR] " + msg);
        if (listener != null) listener.onLog(msg);
    }
}
